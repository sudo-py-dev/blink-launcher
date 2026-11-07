"""Builds v7 data from v6's frozen splits plus seven intents (media, weather, navigation,
nearby places, volume).

- train      = v6 train + v7 train phrasings
- validation = v6 validation (same development/calibration folds) + v7 held-out phrasings
- test       = v6 test (used once for v6, never trained on) + v7 test phrasings

Rows labelled unknown because these requests were unsupported ("what's the weather like",
"play some music", "navigate to work", MASSIVE weather_query) contradict the new labels and are
dropped. Held-out v7 phrasings must not reuse the wording of any v4-v7 training template.
"""
import hashlib
import importlib.util
import json
import random
import re
import sys
from collections import Counter
from pathlib import Path

from common import ROOT, V5, V6, INTENTS, ACTIONS, LENGTH, tokens, legacy
import spec

_b = importlib.util.spec_from_file_location('v5_build', V5 / 'build.py')
V5B = importlib.util.module_from_spec(_b)
_b.loader.exec_module(V5B)
V5B.spec = spec.V5  # its cores() must read v5's phrasings, not v7's
_b6 = importlib.util.spec_from_file_location('v6_spec', V6 / 'spec.py')
V6S = importlib.util.module_from_spec(_b6)
_b6.loader.exec_module(V6S)

SEED = 20261109
SPLITS = ['test', 'calibration', 'development', 'train']
PER_CORE = {'train': 40, 'development': 16, 'calibration': 16, 'test': 20}
PER_SHORT = {'train': 30, 'validation': 14, 'test': 18}
WRAPPED = {'train': 1800, 'development': 120, 'calibration': 160, 'test': 200}
NEAR = {'train': 10, 'development': 6, 'calibration': 6, 'test': 8}
LONG = ['en', 'he']

# Now supported: earlier unknown rows that ask for exactly these things.
NOW_SUPPORTED = re.compile(
    r'weather|forecast|play (some )?music|navigate to|directions to|near me|nearby|volume|louder|quieter|\bmute\b|'
    r'מזג (ה)?אוויר|תחזית|תנגן|תשמיע|נווט|בסביבה|קרוב אליי|ווליום|תגביר|תנמיך|תשתיק|'
    r'погод|громк|météo|quel temps|le son|天气|导航|附近|音量|静音', re.I)


def dropped(row):
    if row['intent'] != 'unknown':
        return False
    if row.get('source_intent') == 'weather_query':
        return True
    return 'unsupported' in row['risks'] and bool(NOW_SUPPORTED.search(row['text']))


def entity_values(lang, split, intent, rng):
    """v5 entity values, with {query}/{app} drawn from the intent's own pools."""
    v = V5B.values(lang, split, rng)
    pools = spec.POOLS.get(intent)
    if pools:
        v['query'] = rng.choice(pools[V5B.pool_split(split)][lang] if lang in LONG else pools[lang])
    if intent in spec.APPS:
        v['app'] = rng.choice(spec.APPS[intent][lang])
    return v


def section(items, lang, split, intent_key):
    """[(family index, template)] for one '|' list and split."""
    if lang in LONG:
        offset = {'train': 0, 'development': len(items) - 7, 'calibration': len(items) - 5, 'test': len(items) - 3}[split]
        return [(offset + i, t) for i, t in enumerate(split_long(items)[split])]
    parts = split_short(items)
    if split in ('development', 'calibration'):
        return [(3, t) for t in parts['validation'] if fold_for(f'v7:{lang}:{intent_key}:3') == split]
    return [((0 if split == 'train' else 4) + i, t) for i, t in enumerate(parts[split])]


split_long, split_short = spec.split_long, spec.split_short


def fold_for(family):
    return 'development' if int(hashlib.sha256(family.encode()).hexdigest(), 16) % 2 == 0 else 'calibration'


def cores(lang, split):
    return {intent: section(joined.split('|'), lang, split, intent) for intent, joined in spec.CORES[lang].items()}


def leakage():
    carrier = V5B.carrier
    trained = {carrier(t) for lang in spec.CORES for ts in cores(lang, 'train').values() for _, t in ts}
    trained |= {carrier(t) for lang in V5B.spec.CORES for ts in V5B.cores(lang, 'train').values() for _, t in ts}
    trained |= {carrier(t) for lang in V6S.CORES for joined in V6S.CORES[lang].values()
                for t in (V6S.split_long(joined.split('|'))['train'] if lang in LONG else V6S.split_short(joined.split('|'))['train'])}
    trained |= {carrier(t) for lang in V5B.V4S.NEW for joined in V5B.V4S.NEW[lang].values() for t in joined.split('|')}
    clashes = []
    for split in ['development', 'calibration', 'test']:
        for lang in spec.CORES:
            for intent, ts in cores(lang, split).items():
                clashes += [(split, lang, intent, t) for _, t in ts if carrier(t) in trained]
    return clashes


def v6_rows(file):
    return [json.loads(line) for line in (V6 / 'data' / (file + '.jsonl')).read_text().splitlines()]


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v7 data already frozen; make a new version instead of overwriting it.')
    clashes = leakage()
    if clashes:
        raise SystemExit('Held-out phrasings repeat training wording: ' + json.dumps(clashes, ensure_ascii=False))
    directory.mkdir(exist_ok=True)
    seen = set()
    removed = Counter()
    manifest = {'version': 7, 'seed': SEED, 'intents': INTENTS, 'new_intents': ACTIONS,
                'base': 'v6 splits kept as they were, minus unknown rows that ask for the new actions',
                'held_out': 'v7 phrasings and entity values by position in spec.py; v6 validation/test rows stay held out', 'synthetic': True,
                'human_reviewed': False}
    out = {'train': {}, 'validation': {}, 'test': {}}
    base = {'test': v6_rows('test'), 'validation': v6_rows('validation'), 'train': v6_rows('train')}
    for si, split in enumerate(SPLITS):
        rng = random.Random(SEED + si)
        file = 'validation' if split in ('development', 'calibration') else split
        rows = out[file]

        def add(text, intent, spans, lang, family, risks, **extra):
            text = re.sub(r'\s+', ' ', text).strip()
            if not text or text in seen or text in rows or len(tokens(text)) + 1 > LENGTH:
                return False
            if file == 'validation':
                extra['fold'] = split
            rows[text] = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent, 'spans': spans,
                          'language': lang, 'family': family, 'risks': risks, 'synthetic': True, **extra}
            return True

        # 1. v6 rows stay in their own split (and fold).
        for r in base[file]:
            if file == 'validation' and r.get('fold') != split:
                continue
            if dropped(r):
                removed[(file, r['language'])] += 1
                continue
            if r['text'] not in seen and r['text'] not in rows:
                rows[r['text']] = r
        # 2. The new commands, with intent-specific entities and v5 padding.
        bare = []
        for lang in spec.CORES:
            for intent, items in cores(lang, split).items():
                for family, template in items:
                    count = (PER_CORE if lang in LONG else PER_SHORT)[split if lang in LONG or split in ('train', 'test') else 'validation']
                    if '{' not in template:
                        count = max(4, count // 3)
                    for _ in range(count):
                        v = entity_values(lang, split, intent, rng)
                        before, after = V5B.padding(lang, split, rng)
                        text, spans = legacy.render(before + template + after, v)
                        if add(text, intent, spans, lang, f'v7:{lang}:{intent}:{family}', []):
                            bare.append((legacy.render(template, v)[0], lang, intent))
        # 3. Negated, cancelled or two-at-once commands stay unknown.
        wrap_index = {'train': {8: range(0, 5), 5: range(0, 3)}, 'development': {8: [5], 5: [3]},
                      'calibration': {8: [6], 5: [3]}, 'test': {8: [7], 5: [4]}}[split]
        by_lang = {lang: [c for c in bare if c[1] == lang] for lang in spec.WRAPPERS}
        wrapped = 0
        for _ in range(WRAPPED[split] * 4):
            if wrapped >= WRAPPED[split]:
                break
            lang = rng.choice(['he', 'he', 'en', 'en', 'ru', 'fr', 'zh'])
            others = by_lang[lang]
            if not others:
                continue
            command, _, intent = rng.choice(others)
            category = rng.choice(['negation', 'cancellation', 'multi_action'])
            options = spec.WRAPPERS[lang][category]
            w = rng.choice(list(wrap_index[len(options)]))
            if category == 'negation' and lang == 'he' and w != 6 and not command.startswith('ת'):
                continue
            if category == 'negation' and lang == 'en' and (not command[0].islower() or command.startswith('can ')):
                continue
            different = [c for c in others if c[2] != intent]
            if not different:
                continue
            text = options[w].format(command=command, other=rng.choice(different)[0])
            wrapped += add(text, 'unknown', [], lang, f'v7:wrap:{lang}:{category}:{w}:{intent}', [category])
        # 4. Near misses: music, maps or places, but not something Blink does.
        for lang, joined in spec.NEAR_MISS.items():
            for family, template in section(joined.split('|'), lang, split, 'near'):
                for _ in range(NEAR[split] if '{' in template else 3):
                    before, after = V5B.padding(lang, split, rng)
                    text, _ = legacy.render(before + template + after, V5B.values(lang, split, rng))
                    add(text, 'unknown', [], lang, f'v7:{lang}:near-miss:{family}', ['unsupported'])
        seen.update(rows)
        print(split, len(rows), flush=True)
    for file, rows in out.items():
        ordered = list(rows.values())
        random.Random(SEED).shuffle(ordered)
        path = directory / (file + '.jsonl')
        path.write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in ordered))
        manifest[file] = {'count': len(ordered), 'intents': dict(Counter(r['intent'] for r in ordered)),
                          'languages': dict(Counter(r['language'] for r in ordered)),
                          'risks': dict(Counter(k for r in ordered for k in r['risks'])),
                          'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
        if file == 'validation':
            manifest[file]['folds'] = dict(Counter(r['fold'] for r in ordered))
    manifest['dropped_v6_rows'] = {f'{f}:{lang}': n for (f, lang), n in sorted(removed.items())}
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: manifest[k]['count'] for k in out}, indent=1))
    print('dropped', manifest['dropped_v6_rows'])


if __name__ == '__main__':
    build()
