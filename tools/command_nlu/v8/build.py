"""Builds v8 data: v7's rows plus new phrasings for the seven v7 intents.

- train      = v7 train + v7 test (used once for v7, now retired into training) + v8 train phrasings
- validation = v7 validation (same development/calibration folds) + v8 held-out phrasings
- test       = v8 test phrasings, entity values and near misses only (fresh for v7 and v8)

Held-out v8 phrasings may not reuse the wording of any v4-v8 training template, nor any v7
template at all (v7's held-out templates are training data now).
"""
import hashlib
import importlib.util
import json
import random
import re
from collections import Counter

from common import ROOT, V4, V5, V6, V7, INTENTS, ACTIONS, LENGTH, tokens, legacy
import spec

_b = importlib.util.spec_from_file_location('v5_build', V5 / 'build.py')
V5B = importlib.util.module_from_spec(_b)
_b.loader.exec_module(V5B)
V5B.spec = spec.V7.V5  # its cores() must read v5's phrasings
_b6 = importlib.util.spec_from_file_location('v6_spec', V6 / 'spec.py')
V6S = importlib.util.module_from_spec(_b6)
_b6.loader.exec_module(V6S)

SEED = 20261110
SPLITS = ['test', 'calibration', 'development', 'train']
PER_CORE = {'train': 60, 'development': 16, 'calibration': 16, 'test': 20}
WRAPPED = {'train': 1200, 'development': 80, 'calibration': 100, 'test': 120}
NEAR = {'train': 4, 'development': 4, 'calibration': 4, 'test': 6}
LONG = ['en', 'he']
OFFSET = {'train': 0, 'development': 5, 'calibration': 7, 'test': 9}


def section(items, split):
    return [(OFFSET[split] + i, t) for i, t in enumerate(spec.split_long(items)[split])]


def cores(lang, split):
    return {intent: section(joined.split('|'), split) for intent, joined in spec.CORES[lang].items()}


def entity_values(lang, split, intent, rng):
    v = V5B.values(lang, split, rng)
    if intent in spec.POOLS:
        v['query'] = rng.choice(spec.POOLS[intent][V5B.pool_split(split)][lang])
    if intent in spec.APPS:
        v['app'] = rng.choice(spec.APPS[intent][lang])
    return v


def leakage():
    carrier = V5B.carrier
    trained = {carrier(t) for lang in spec.CORES for ts in cores(lang, 'train').values() for _, t in ts}
    trained |= {carrier(t) for lang in V5B.spec.CORES for ts in V5B.cores(lang, 'train').values() for _, t in ts}
    trained |= {carrier(t) for lang in V5B.V4S.NEW for joined in V5B.V4S.NEW[lang].values() for t in joined.split('|')}
    trained |= {carrier(t) for lang in V6S.CORES for joined in V6S.CORES[lang].values() for t in joined.split('|')}
    trained |= {carrier(t) for lang in spec.V7.CORES for joined in spec.V7.CORES[lang].values() for t in joined.split('|')}
    clashes = []
    for split in ['development', 'calibration', 'test']:
        for lang in spec.CORES:
            for intent, ts in cores(lang, split).items():
                clashes += [(split, lang, intent, t) for _, t in ts if carrier(t) in trained]
    return clashes


def v7_rows(file):
    return [json.loads(line) for line in (V7 / 'data' / (file + '.jsonl')).read_text().splitlines()]


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v8 data already frozen; make a new version instead of overwriting it.')
    clashes = leakage()
    if clashes:
        raise SystemExit('Held-out phrasings repeat training wording: ' + json.dumps(clashes, ensure_ascii=False))
    directory.mkdir(exist_ok=True)
    seen = set()
    manifest = {'version': 8, 'seed': SEED, 'intents': INTENTS, 'focus': ACTIONS,
                'base': 'v7 train + retired v7 test as training; v7 validation as validation',
                'held_out': 'v8 phrasings, entity values and near misses by position in spec.py', 'synthetic': True,
                'human_reviewed': False}
    out = {'train': {}, 'validation': {}, 'test': {}}
    base = {'test': [], 'validation': v7_rows('validation'), 'train': v7_rows('train') + v7_rows('test')}
    for si, split in enumerate(SPLITS):
        rng = random.Random(SEED + si)
        file = 'validation' if split in ('development', 'calibration') else split
        rows = out[file]

        def add(text, intent, spans, lang, family, risks, **extra):
            text = re.sub(r'\s+', ' ', text).strip()
            if not text or text in seen or text in rows or len(tokens(text)) + 1 > LENGTH:
                return False
            ts = tokens(text)
            if not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans):
                return False
            if file == 'validation':
                extra['fold'] = split
            rows[text] = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent, 'spans': spans,
                          'language': lang, 'family': family, 'risks': risks, 'synthetic': True, **extra}
            return True

        # 1. Earlier rows in their own split (and fold).
        for r in base[file]:
            if file == 'validation' and r.get('fold') != split:
                continue
            if r['text'] not in seen and r['text'] not in rows:
                rows[r['text']] = r
        # 2. New phrasings with fresh entities and v5 padding.
        bare = []
        for lang in spec.CORES:
            for intent, items in cores(lang, split).items():
                for family, template in items:
                    count = PER_CORE[split] if '{' in template else max(6, PER_CORE[split] // 3)
                    for _ in range(count):
                        v = entity_values(lang, split, intent, rng)
                        before, after = V5B.padding(lang, split, rng)
                        text, spans = legacy.render(before + template + after, v)
                        if add(text, intent, spans, lang, f'v8:{lang}:{intent}:{family}', []):
                            bare.append((legacy.render(template, v)[0], lang, intent))
        # 3. Negated, cancelled or two-at-once versions stay unknown.
        wrap_index = {'train': {8: range(0, 5)}, 'development': {8: [5]}, 'calibration': {8: [6]}, 'test': {8: [7]}}[split]
        by_lang = {lang: [c for c in bare if c[1] == lang] for lang in LONG}
        wrapped = 0
        for _ in range(WRAPPED[split] * 4):
            if wrapped >= WRAPPED[split]:
                break
            lang = rng.choice(LONG)
            if not by_lang[lang]:
                continue
            command, _, intent = rng.choice(by_lang[lang])
            category = rng.choice(['negation', 'cancellation', 'multi_action'])
            options = spec.WRAPPERS[lang][category]
            w = rng.choice(list(wrap_index[len(options)]))
            if category == 'negation' and lang == 'he' and w != 6 and not command.startswith('ת'):
                continue
            if category == 'negation' and lang == 'en' and (not command[0].islower() or command.startswith('can ')):
                continue
            different = [c for c in by_lang[lang] if c[2] != intent]
            if not different:
                continue
            text = options[w].format(command=command, other=rng.choice(different)[0])
            wrapped += add(text, 'unknown', [], lang, f'v8:wrap:{lang}:{category}:{w}:{intent}', [category])
        # 4. Near misses.
        for lang, joined in spec.NEAR_MISS.items():
            for family, template in section(joined.split('|'), split):
                for _ in range(NEAR[split]):
                    before, after = V5B.padding(lang, split, rng)
                    text, _ = legacy.render(before + template + after, V5B.values(lang, split, rng))
                    add(text, 'unknown', [], lang, f'v8:{lang}:near-miss:{family}', ['unsupported'])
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
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: manifest[k]['count'] for k in out}, indent=1))


if __name__ == '__main__':
    build()
