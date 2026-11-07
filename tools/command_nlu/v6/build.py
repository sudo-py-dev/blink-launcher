"""Builds v6 data from v5's frozen splits plus the four question intents.

- train      = v5 train + v6 train phrasings
- validation = v5 validation (same development/calibration folds) + v6 held-out phrasings
- test       = v5 test (used once for v5, never trained on) + v6 test phrasings, so v5 and v6
               can be compared on the same commands.

Rows v5 labelled unknown because the questions were unsupported ("what time is it", MASSIVE's
alarm_query) contradict the new labels and are dropped. Held-out v6 phrasings must not reuse
the wording of any training template.
"""
import hashlib
import importlib.util
import json
import random
import re
import sys
from collections import Counter
from pathlib import Path

from common import ROOT, V4, V5, INTENTS, QUESTIONS, LENGTH, tokens, legacy
import spec

_b = importlib.util.spec_from_file_location('v5_build', V5 / 'build.py')
V5B = importlib.util.module_from_spec(_b)
_b.loader.exec_module(V5B)
V5B.spec = spec.V5  # its cores() must read v5's phrasings, not v6's

SEED = 20261108
SPLITS = ['test', 'calibration', 'development', 'train']
PER_CORE = {'train': 40, 'development': 16, 'calibration': 16, 'test': 20}
PER_SHORT = {'train': 30, 'validation': 14, 'test': 18}
WRAPPED = {'train': 900, 'development': 60, 'calibration': 80, 'test': 100}
NEAR = {'train': 10, 'development': 6, 'calibration': 6, 'test': 8}
LONG = ['en', 'he']

# Now answerable: v5's unknown rows that ask exactly these questions.
NOW_SUPPORTED = re.compile(
    r'what time is it(?! in)|what’s the time|how much battery|battery left|is my alarm set|when is my alarm|what day is it|'
    r'what’s the date|מה השעה(?! ב)|כמה סוללה|השעון המעורר מכוון|מתי השעון המעורר|מה התאריך|איזה יום היום|'
    r'который час(?! в)|сколько заряда|какое сегодня число|quelle heure est il(?! à)|combien de batterie|quel jour|'
    r'现在几点|还剩多少电|今天几号|星期几', re.I)


def dropped(row):
    if row['intent'] != 'unknown':
        return False
    if row.get('source_intent') == 'alarm_query':
        return True
    return 'unsupported' in row['risks'] and bool(NOW_SUPPORTED.search(row['text']))


def section(items, lang, split, intent_key):
    """[(family index, template)] for one '|' list and split."""
    if lang in LONG:
        offset = {'train': 0, 'development': len(items) - 7, 'calibration': len(items) - 5, 'test': len(items) - 3}[split]
        return [(offset + i, t) for i, t in enumerate(split_long(items)[split])]
    parts = split_short(items)
    if split in ('development', 'calibration'):
        return [(3, t) for t in parts['validation'] if fold_for(f'v6:{lang}:{intent_key}:3') == split]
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
    trained |= {carrier(t) for lang in V5B.V4S.NEW for joined in V5B.V4S.NEW[lang].values() for t in joined.split('|')}
    clashes = []
    for split in ['development', 'calibration', 'test']:
        for lang in spec.CORES:
            for intent, ts in cores(lang, split).items():
                clashes += [(split, lang, intent, t) for _, t in ts if carrier(t) in trained]
    return clashes


def v5_rows(file):
    return [json.loads(line) for line in (V5 / 'data' / (file + '.jsonl')).read_text().splitlines()]


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v6 data already frozen; make a new version instead of overwriting it.')
    clashes = leakage()
    if clashes:
        raise SystemExit('Held-out phrasings repeat training wording: ' + json.dumps(clashes, ensure_ascii=False))
    directory.mkdir(exist_ok=True)
    seen = set()
    removed = Counter()
    manifest = {'version': 6, 'seed': SEED, 'intents': INTENTS, 'new_intents': QUESTIONS,
                'base': 'v5 splits kept as they were, minus unknown rows that ask the new questions',
                'held_out': 'v6 phrasings by position in spec.py; v5 validation/test rows stay held out', 'synthetic': True,
                'human_reviewed': False}
    out = {'train': {}, 'validation': {}, 'test': {}}
    base = {'test': v5_rows('test'), 'validation': v5_rows('validation'), 'train': v5_rows('train')}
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

        # 1. v5 rows stay in their own split (and fold).
        for r in base[file]:
            if file == 'validation' and r.get('fold') != split:
                continue
            if dropped(r):
                removed[(file, r['language'])] += 1
                continue
            if r['text'] not in seen and r['text'] not in rows:
                rows[r['text']] = r
        # 2. The questions, rendered with v5 padding (no entities).
        bare = []
        for lang in spec.CORES:
            for intent, items in cores(lang, split).items():
                for family, template in items:
                    count = (PER_CORE if lang in LONG else PER_SHORT)[split if lang in LONG or split in ('train', 'test') else 'validation']
                    count = max(4, count // 3)
                    for _ in range(count):
                        before, after = V5B.padding(lang, split, rng)
                        text, spans = legacy.render(before + template + after, V5B.values(lang, split, rng))
                        if add(text, intent, spans, lang, f'v6:{lang}:{intent}:{family}', []):
                            bare.append((template, lang, intent))
        # 3. Cancelled or two-at-once questions stay unknown (negated questions are not natural speech).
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
            category = rng.choice(['cancellation', 'multi_action'])
            options = spec.WRAPPERS[lang][category]
            w = rng.choice(list(wrap_index[len(options)]))
            different = [c for c in others if c[2] != intent]
            if not different:
                continue
            text = options[w].format(command=command, other=rng.choice(different)[0])
            wrapped += add(text, 'unknown', [], lang, f'v6:wrap:{lang}:{category}:{w}:{intent}', [category])
        # 4. Near misses: about time, dates, battery or alarms, but not something Blink answers.
        for lang, joined in spec.NEAR_MISS.items():
            for family, template in section(joined.split('|'), lang, split, 'near'):
                for _ in range(NEAR[split] if '{' in template else 3):
                    before, after = V5B.padding(lang, split, rng)
                    text, _ = legacy.render(before + template + after, V5B.values(lang, split, rng))
                    add(text, 'unknown', [], lang, f'v6:{lang}:near-miss:{family}', ['unsupported'])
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
    manifest['dropped_v5_rows'] = {f'{f}:{lang}': n for (f, lang), n in sorted(removed.items())}
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: manifest[k]['count'] for k in out}, indent=1))
    print('dropped', manifest['dropped_v5_rows'])


if __name__ == '__main__':
    build()
