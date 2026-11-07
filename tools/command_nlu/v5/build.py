"""Builds v5 data. Training = every v4 row (train, validation and the already-used v4 test)
plus new rows from spec.py. Validation and test come only from v5 phrasings, entities and
padding that training never sees. Test is built first and wins any text collision; a carrier
check refuses test phrasings whose wording also occurs in training templates.
"""
import hashlib
import json
import random
import re
import sys
from collections import Counter

from common import ROOT, V4, INTENTS, LENGTH, tokens, legacy
import spec

sys.path.append(str(V4.parent / 'v3'))
import dataset as v3data  # noqa: E402  (fictional name/app pools per split)
from data_spec import QUERIES as V3_QUERIES  # noqa: E402

SEED = 20261107
SPLITS = ['test', 'calibration', 'development', 'train']
PER_CORE = {'train': 36, 'development': 14, 'calibration': 14, 'test': 18}
PER_SHORT = {'train': 30, 'validation': 14, 'test': 18}
WRAPPED = {'train': 7000, 'development': 500, 'calibration': 700, 'test': 900}
NEAR = {'train': 12, 'development': 8, 'calibration': 8, 'test': 10}
LONG = ['en', 'he']
SHORT = ['ru', 'fr', 'zh']


def _v4_spec():
    import importlib.util
    s = importlib.util.spec_from_file_location('v4_spec', V4 / 'spec.py')
    m = importlib.util.module_from_spec(s)
    s.loader.exec_module(m)
    return m


V4S = _v4_spec()


def pool_split(split):
    return 'train' if split == 'train' else 'test' if split == 'test' else 'validation'


def spelling_noise(value, rng):
    """Speech adds or drops the Hebrew vowel letters י/ו ('אשתי' → 'אישתי')."""
    words = value.split(' ')
    i = rng.randrange(len(words))
    w = words[i]
    if len(w) < 3 or not re.search('[א-ת]', w):
        return value
    inner = [k for k in range(1, len(w) - 1) if w[k] in 'יו']
    if inner and rng.random() < .5:
        k = rng.choice(inner)
        w = w[:k] + w[k + 1:]
    elif w[1] not in 'יו':
        w = w[0] + rng.choice('יו') + w[1:]
    words[i] = w
    return ' '.join(words)


def phone(rng):
    d = lambda n: ''.join(rng.choice('0123456789') for _ in range(n))  # noqa: E731
    return rng.choice([f'05{rng.randrange(10)}{d(7)}', f'05{rng.randrange(10)} {d(3)} {d(4)}', f'+972 5{rng.randrange(10)} {d(3)} {d(4)}',
                       f'+1 202 555 {d(4)}', f'05{rng.randrange(10)}-{d(7)}'])


def hebrew(text):
    return bool(re.search('[א-ת]', text))


def values(lang, split, rng):
    ps = pool_split(split)
    if lang in LONG:
        roll = rng.random()
        if roll < .35:
            contact = rng.choice(spec.RELATIONS[lang])
        elif roll < .8:
            contact = rng.choice(spec.NAMES[ps][lang])
        else:
            contact = rng.choice(v3data.entities(lang, 'contact', ps))
        apps = [a for a in spec.APPS[ps] if hebrew(a) == (lang == 'he')] if lang == 'en' or rng.random() < .6 else spec.APPS[ps]
        app = rng.choice(apps) if rng.random() < .7 else rng.choice(v3data.entities(lang, 'app', ps))
        v = {'contact': contact, 'app': app, 'messenger': rng.choice(spec.MESSENGERS[lang]), 'setting': rng.choice(spec.SETTINGS[ps][lang]),
             'query': rng.choice(spec.QUERIES[ps][lang]), 'time': rng.choice(spec.TIMES[ps][lang]),
             'duration': rng.choice(spec.DURATIONS[ps][lang]), 'phone': phone(rng)}
        if lang == 'he':
            for key in ['contact', 'app']:
                if rng.random() < .25:
                    v[key] = spelling_noise(v[key], rng)
        return v
    latin = [a for a in spec.APPS[ps] if not hebrew(a)]
    return {'contact': rng.choice(v3data.entities(lang, 'contact', ps)),
            'app': rng.choice(latin) if rng.random() < .5 else rng.choice(v3data.entities(lang, 'app', ps)),
            'messenger': rng.choice(legacy.MESSENGERS), 'setting': rng.choice(legacy.SETTINGS[lang]), 'query': rng.choice(V3_QUERIES[lang]),
            'time': rng.choice(V4S.TIMES[lang]), 'duration': rng.choice(V4S.DURATIONS[lang]), 'phone': phone(rng)}


def padding(lang, split, rng):
    if lang not in spec.PADDING or rng.random() < .45:
        return '', ''
    index = {'train': range(0, 7), 'development': [7], 'calibration': [8], 'test': [9]}[split]
    before, after = spec.PADDING[lang]
    b = before[rng.choice(list(index))] if rng.random() < .6 else ''
    a = after[rng.choice(list(index))] if rng.random() < .6 else ''
    return b, a


def cores(lang, split):
    """[(family index, template)] of this language's cores for the split, per intent."""
    out = {}
    for intent, joined in spec.CORES[lang].items():
        items = joined.split('|')
        if lang in LONG:
            parts = spec.split_long(items)
            chosen = parts[split]
            offset = {'train': 0, 'development': len(items) - 7, 'calibration': len(items) - 5, 'test': len(items) - 3}[split]
        else:
            parts = spec.split_short(items)
            if split in ('development', 'calibration'):
                chosen = [t for t in parts['validation'] if fold_for(f'v5:{lang}:{intent}:3') == split]
                offset = 3
            else:
                chosen = parts[split]
                offset = 0 if split == 'train' else 4
        out[intent] = [(offset + i, t) for i, t in enumerate(chosen)]
    return out


def fold_for(family):
    return 'development' if int(hashlib.sha256(family.encode()).hexdigest(), 16) % 2 == 0 else 'calibration'


def carrier(template):
    return re.sub(r'\s+', ' ', re.sub(r'\{\w+\}', ' ', template)).strip().lower()


def leakage():
    """Test/validation phrasings must not reuse a training template's wording."""
    trained = {carrier(t) for lang in spec.CORES for ts in cores(lang, 'train').values() for _, t in ts}
    trained |= {carrier(t) for lang in V4S.NEW for joined in V4S.NEW[lang].values() for t in joined.split('|')}
    clashes = []
    for split in ['development', 'calibration', 'test']:
        for lang in spec.CORES:
            for intent, ts in cores(lang, split).items():
                clashes += [(split, lang, intent, t) for _, t in ts if carrier(t) in trained]
    return clashes


def v4_rows():
    rows = []
    for split in ['test', 'validation', 'train']:
        for line in (V4 / 'data' / (split + '.jsonl')).read_text().splitlines():
            r = json.loads(line)
            r.pop('fold', None)
            r['v4_split'] = split
            rows.append(r)
    return rows


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v5 data already frozen; make a new version instead of overwriting it.')
    clashes = leakage()
    if clashes:
        raise SystemExit('Held-out phrasings repeat training wording: ' + json.dumps(clashes, ensure_ascii=False))
    directory.mkdir(exist_ok=True)
    seen = set()
    manifest = {'version': 5, 'seed': SEED, 'intents': INTENTS, 'base': 'all v4 rows (train, validation, used test) + v5 families',
                'held_out': 'v5 phrasings, entity values and padding by position in spec.py', 'synthetic': True, 'human_reviewed': False}
    out = {'train': {}, 'validation': {}, 'test': {}}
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

        bare = []
        # 1. Commands: each core rendered with fresh entities and padding.
        for lang in spec.CORES:
            for intent, items in cores(lang, split).items():
                for family, template in items:
                    count = (PER_CORE if lang in LONG else PER_SHORT)[split if lang in LONG or split in ('train', 'test') else 'validation']
                    if '{' not in template:
                        count = max(4, count // 3)
                    for _ in range(count):
                        v = values(lang, split, rng)
                        before, after = padding(lang, split, rng)
                        text, spans = legacy.render(before + template + after, v)
                        if add(text, intent, spans, lang, f'v5:{lang}:{intent}:{family}', []):
                            command, _ = legacy.render(template, v)
                            bare.append((command, lang, intent))
        # 2. Negated / cancelled / two-at-once versions stay unknown.
        wrap_index = {'train': {8: range(0, 5), 5: range(0, 3)}, 'development': {8: [5], 5: [3]},
                      'calibration': {8: [6], 5: [3]}, 'test': {8: [7], 5: [4]}}[split]
        by_lang = {lang: [c for c in bare if c[1] == lang and c[2] not in ('home', 'help')] for lang in spec.WRAPPERS}
        wrapped = 0
        for _ in range(WRAPPED[split] * 3):
            if wrapped >= WRAPPED[split]:
                break
            lang = rng.choice(['he', 'he', 'en', 'en', 'ru', 'fr', 'zh'])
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
            others = [c for c in by_lang[lang] if c[2] != intent]
            other = rng.choice(others)[0]
            text = options[w].format(command=command, other=other)
            before, after = padding(lang, split, rng) if category != 'cancellation' else ('', '')
            wrapped += add(before + text + after, 'unknown', [], lang, f'v5:wrap:{lang}:{category}:{w}:{intent}', [category])
        # 3. Near misses.
        for lang, joined in spec.NEAR_MISS.items():
            items = joined.split('|')
            if lang in LONG:
                parts = spec.split_long(items)
                chosen = parts[split]
                offset = {'train': 0, 'development': len(items) - 7, 'calibration': len(items) - 5, 'test': len(items) - 3}[split]
            else:
                parts = spec.split_short(items)
                chosen = parts['validation' if split in ('development', 'calibration') else split]
                offset = 0 if split == 'train' else 3 if split != 'test' else 4
                if split in ('development', 'calibration') and fold_for(f'v5:{lang}:near') != split:
                    chosen = []
            for i, template in enumerate(chosen):
                for _ in range(NEAR[split] if '{' in template else 2):
                    before, after = padding(lang, split, rng)
                    text, _ = legacy.render(before + template + after, values(lang, split, rng))
                    add(text, 'unknown', [], lang, f'v5:{lang}:near-miss:{offset + i}', ['unsupported'])
        seen.update(rows)
        # 4. Every v4 row trains v5 (the v4 test set was already used once and is retired).
        if split == 'train':
            for r in v4_rows():
                text = r['text']
                if text in seen or text in rows:
                    continue
                rows[text] = r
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
