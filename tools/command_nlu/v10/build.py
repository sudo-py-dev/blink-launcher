"""Builds v10 data from v9's frozen splits, with a held-out test that mixes old and new intents.

- train      = v9 train + v9 test (used once for v7 vs v9, now retired into training)
- validation = v9 development fold, and half of v9's calibration fold (by phrasing family)
- test       = the other half of v9's calibration fold: older and newer intents that neither
               v7 nor v10 trains on (v7 chose its threshold on part of it, which favours v7)
No new phrasings: v10 changes how the model is trained (from scratch).
"""
import hashlib
import json
import random
from collections import Counter

from common import ROOT, V9, INTENTS

SEED = 20261112


def half(family):
    """Whole phrasing families stay on one side, so the test measures unseen phrasings."""
    return 'test' if int(hashlib.sha256(('v10:' + family).encode()).hexdigest(), 16) % 2 else 'calibration'


def read(file):
    return [json.loads(line) for line in (V9 / 'data' / (file + '.jsonl')).read_text().splitlines()]


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v10 data already frozen; make a new version instead of overwriting it.')
    directory.mkdir(exist_ok=True)
    out = {'train': read('train') + read('test'), 'validation': [], 'test': []}
    for r in read('validation'):
        if r['fold'] == 'calibration' and half(r['family']) == 'test':
            r = {k: v for k, v in r.items() if k != 'fold'}
            out['test'].append(r)
        else:
            out['validation'].append(r)
    manifest = {'version': 10, 'seed': SEED, 'intents': INTENTS, 'base': 'v9 splits; v9 test retired into train',
                'held_out': 'half of v9 calibration fold by family hash', 'synthetic': True, 'human_reviewed': False}
    for file, rows in out.items():
        random.Random(SEED).shuffle(rows)
        path = directory / (file + '.jsonl')
        path.write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in rows))
        manifest[file] = {'count': len(rows), 'intents': dict(Counter(r['intent'] for r in rows)),
                          'languages': dict(Counter(r['language'] for r in rows)),
                          'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
        if file == 'validation':
            manifest[file]['folds'] = dict(Counter(r['fold'] for r in rows))
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({k: manifest[k]['count'] for k in out}), manifest['validation']['folds'])
    print('test intents', manifest['test']['intents'])


if __name__ == '__main__':
    build()
