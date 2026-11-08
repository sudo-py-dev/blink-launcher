"""Adds a version's new phrasings to the dataset (training and validation; never the test set).

    python addintents.py trainspec_v12.py

The spec (see trainspec_v12.py) gives CORES (new phrasings per language and intent), RELABEL
(earlier "not a command" rows that now belong to an intent), GREETINGS (said before a real
command, which keeps its label) and NEAR_MISS (stay unknown). New words used at least twice join
vocabulary.json; the phrasings join templates.txt so no test reuses them. Add the intents to
common.INTENTS first. Run before freshtest.py, which then builds the version's fresh test.
"""
import hashlib
import json
import random
import re
import sys
from collections import Counter

from common import DATA, INTENTS, LENGTH, ROOT, read, tokens, vocabulary
from freshtest import PADDING, load

LONG = ['en', 'he']
PER_TEMPLATE = {'train': 16, 'development': 6, 'calibration': 6}
WITH_GREETING = {'train': 1500, 'development': 60, 'calibration': 60}
_PAD = '|'.join(re.escape(p.strip().lower()) for before, after in PADDING.values() for p in before + after)


def bare(text):
    """The text without spoken padding ("hey Blink … please") or punctuation."""
    t = re.sub(r'[^\w\s’\']', ' ', text.lower())
    t = re.sub(r'\s+', ' ', t).strip()
    changed = True
    while changed:
        changed = False
        for p in _PAD.split('|'):
            if t.startswith(p + ' ') or t.endswith(' ' + p):
                t = t[len(p) + 1:] if t.startswith(p + ' ') else t[:-(len(p) + 1)]
                changed = True
    return t.strip()


def split_of(lang, items, i):
    if lang in LONG:
        n = len(items)
        return 'calibration' if i >= n - 2 else 'development' if i >= n - 4 else 'train'
    if i < len(items) - 1:
        return 'train'
    return 'development' if int(hashlib.sha256(items[i].encode()).hexdigest(), 16) % 2 else 'calibration'


def padding(lang, split, rng):
    if lang not in PADDING or rng.random() < .45:
        return '', ''
    index = {'train': range(0, 7), 'development': [7], 'calibration': [8]}[split]
    before, after = PADDING[lang]
    return (before[rng.choice(list(index))] if rng.random() < .6 else ''), (after[rng.choice(list(index))] if rng.random() < .6 else '')


def row(text, intent, spans, lang, family, risks, fold=None):
    r = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent, 'spans': spans, 'language': lang,
         'family': family, 'risks': risks, 'synthetic': True}
    if fold:
        r['fold'] = fold
    return r


def aligned(text, spans):
    ts = tokens(text)
    return len(ts) + 1 <= LENGTH and all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans)


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    spec = load(sys.argv[1])
    missing = [i for i in spec.NEW_INTENTS if i not in INTENTS]
    if missing:
        raise SystemExit(f'Add {missing} to common.INTENTS first.')
    train, validation, test = read('train'), read('validation'), read('test')
    seen = {r['text'] for r in train + validation + test}
    rng = random.Random(sum(map(ord, sys.argv[1])))
    # 1. Earlier rows that are exactly a new intent's phrase.
    relabel = {bare(p): intent for intent, phrases in spec.RELABEL.items() for p in phrases}
    moved = Counter()
    for r in train + validation:
        intent = relabel.get(bare(r['text']))
        if intent and r['intent'] == 'unknown':
            r['intent'], r['risks'] = intent, []
            moved[intent] += 1
    # 2. New phrasings with spoken padding.
    added = {'train': [], 'development': [], 'calibration': []}
    phrasings = []
    for lang, intents in spec.CORES.items():
        for intent, joined in intents.items():
            items = joined.split('|')
            phrasings += items
            for i, template in enumerate(items):
                split = split_of(lang, items, i)
                for _ in range(PER_TEMPLATE[split] if lang in LONG else PER_TEMPLATE[split] // 2):
                    before, after = padding(lang, split, rng)
                    text = re.sub(r'\s+', ' ', before + template + after).strip()
                    if text not in seen and aligned(text, []):
                        seen.add(text)
                        added[split].append(row(text, intent, [], lang, f'add:{lang}:{intent}:{i}', [], None if split == 'train' else split))
    # 3. A greeting before a real command: still that command.
    for split, count in WITH_GREETING.items():
        pool = [r for r in (train if split == 'train' else validation) if r['intent'] != 'unknown' and r['language'] in spec.GREETINGS
                and (split == 'train' or r.get('fold') == split)]
        for r in rng.sample(pool, min(count * 2, len(pool))):
            if sum(1 for x in added[split] if x['family'].startswith('greeting+')) >= count:
                break
            g = rng.choice(spec.GREETINGS[r['language']])
            text = g + r['text']
            spans = [dict(s, start=s['start'] + len(g), end=s['end'] + len(g)) for s in r['spans']]
            if text not in seen and aligned(text, spans):
                seen.add(text)
                added[split].append(row(text, r['intent'], spans, r['language'], 'greeting+' + r['family'], r['risks'],
                                        None if split == 'train' else split))
    # 4. Near misses: positions 0-7 train, 8-9 development, 10-11 calibration.
    for lang, items in spec.NEAR_MISS.items():
        phrasings += items
        for i, template in enumerate(items):
            split = 'train' if i < 8 else 'development' if i < 10 else 'calibration'
            for _ in range(4):
                before, after = padding(lang, split, rng)
                text = re.sub(r'\s+', ' ', before + template + after).strip()
                if text not in seen and aligned(text, []):
                    seen.add(text)
                    added[split].append(row(text, 'unknown', [], lang, f'add:{lang}:near-miss:{i}', ['unsupported'],
                                            None if split == 'train' else split))
    train += added['train']
    validation += added['development'] + added['calibration']
    # 5. Vocabulary: new words seen at least twice in the new training rows.
    vocab = vocabulary()
    counts = Counter(w for r in added['train'] for w, _, _ in tokens(r['text']))
    new_words = [w for w, n in sorted(counts.items(), key=lambda t: (-t[1], t[0])) if n >= 2 and w not in vocab]
    for w in new_words:
        vocab[w] = max(vocab.values()) + 1
    (ROOT / 'vocabulary.json').write_text(json.dumps(vocab, ensure_ascii=False, sort_keys=True) + '\n')
    info = json.loads((DATA / 'manifest.json').read_text())
    for name, rows in [('train', train), ('validation', validation)]:
        random.Random(len(rows)).shuffle(rows)
        (DATA / (name + '.jsonl')).write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in rows))
        info[name] = {'count': len(rows), 'intents': dict(Counter(r['intent'] for r in rows)),
                      'languages': dict(Counter(r['language'] for r in rows))}
    info['intents'] = INTENTS
    (DATA / 'manifest.json').write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n')
    with open(ROOT / 'templates.txt', 'a') as f:
        f.write(''.join(t.strip() + '\n' for t in phrasings))
    print('relabelled', dict(moved), '| added', {k: len(v) for k, v in added.items()}, '| new words', len(new_words))
    print('train', info['train']['count'], {i: info['train']['intents'].get(i) for i in spec.NEW_INTENTS + ['help', 'unknown']})
