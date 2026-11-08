"""Builds v11 data.

- train      = v10 train + v10 test (used once for v7 vs v10, now retired into training)
- validation = v10 validation (development and calibration folds, as they were)
- test       = fresh rows from spec.py only: new phrasings for all 27 commands in Hebrew and
               English, new entity values, negated/cancelled/two-at-once versions and new near
               misses. A phrasing whose wording matches any earlier template is refused.
"""
import hashlib
import importlib.util
import json
import random
import re
from collections import Counter

from common import ROOT, V5, V10, INTENTS, LENGTH, tokens, legacy
import spec

_b = importlib.util.spec_from_file_location('v5_build', V5 / 'build.py')
V5B = importlib.util.module_from_spec(_b)
_b.loader.exec_module(V5B)
V5B.spec = spec.V5

SEED = 20261113
PER_TEMPLATE = 6
WRAPS = 160


def rows(file):
    return [json.loads(line) for line in (V10 / 'data' / (file + '.jsonl')).read_text().splitlines()]


def leakage():
    prior = {V5B.carrier(t) for t in spec.prior_templates()}
    return [(lang, intent, t) for lang in spec.TEST for intent, joined in spec.TEST[lang].items() for t in joined.split('|')
            if V5B.carrier(t) in prior]


def values(lang, intent, rng):
    v = {kind: rng.choice(pool[lang]) for kind, pool in spec.VALUES.items()}
    v['phone'] = V5B.phone(rng)
    for kind, pool in spec.INTENT_VALUES.get(intent, {}).items():
        v[kind] = rng.choice(pool[lang])
    return v


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v11 data already frozen; make a new version instead of overwriting it.')
    clashes = leakage()
    if clashes:
        raise SystemExit('Test phrasings repeat earlier wording: ' + json.dumps(clashes, ensure_ascii=False))
    directory.mkdir(exist_ok=True)
    train = rows('train') + rows('test')
    validation = rows('validation')
    seen = {r['text'] for r in train + validation}
    rng = random.Random(SEED)
    test = {}

    def add(text, intent, spans, lang, family, risks):
        text = re.sub(r'\s+', ' ', text).strip()
        if not text or text in seen or text in test or len(tokens(text)) + 1 > LENGTH:
            return False
        ts = tokens(text)
        if not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans):
            return False
        test[text] = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent, 'spans': spans,
                      'language': lang, 'family': family, 'risks': risks, 'synthetic': True}
        return True

    bare = []
    for lang, intents in spec.TEST.items():
        for intent, joined in intents.items():
            for family, template in enumerate(joined.split('|')):
                for _ in range(PER_TEMPLATE if '{' in template else 3):
                    v = values(lang, intent, rng)
                    before, after = V5B.padding(lang, 'test', rng)
                    text, spans = legacy.render(before + template + after, v)
                    if add(text, intent, spans, lang, f'v11:{lang}:{intent}:{family}', []):
                        bare.append((legacy.render(template, v)[0], lang, intent))
    wrapped = 0
    for _ in range(WRAPS * 4):
        if wrapped >= WRAPS:
            break
        lang = rng.choice(['he', 'en'])
        command, _, intent = rng.choice([c for c in bare if c[1] == lang])
        category = rng.choice(['negation', 'cancellation', 'multi_action'])
        options = spec.WRAPPERS[lang][category]
        w = rng.randrange(len(options))
        if category == 'negation' and lang == 'he' and w != 6 and not command.startswith('ת'):
            continue
        if category == 'negation' and lang == 'en' and (not command[0].islower() or command.startswith('can ')):
            continue
        other = rng.choice([c for c in bare if c[1] == lang and c[2] != intent])[0]
        wrapped += add(options[w].format(command=command, other=other), 'unknown', [], lang, f'v11:wrap:{lang}:{category}:{intent}',
                       [category])
    for lang, items in spec.NEAR_MISS.items():
        for family, text in enumerate(items):
            for _ in range(2):
                before, after = V5B.padding(lang, 'test', rng)
                add(before + text + after, 'unknown', [], lang, f'v11:{lang}:near-miss:{family}', ['unsupported'])
    out = {'train': train, 'validation': validation, 'test': list(test.values())}
    manifest = {'version': 11, 'seed': SEED, 'intents': INTENTS, 'base': 'v10 train + retired v10 test; v10 validation',
                'held_out': 'fresh v11 phrasings, values and near misses (spec.py)', 'synthetic': True, 'human_reviewed': False}
    for file, items in out.items():
        random.Random(SEED).shuffle(items)
        path = directory / (file + '.jsonl')
        path.write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in items))
        manifest[file] = {'count': len(items), 'intents': dict(Counter(r['intent'] for r in items)),
                          'languages': dict(Counter(r['language'] for r in items)),
                          'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print({k: manifest[k]['count'] for k in out}, manifest['test']['intents'])


if __name__ == '__main__':
    build()
