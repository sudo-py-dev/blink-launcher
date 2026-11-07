"""One-time evaluation on the v10 test set (half of v9's calibration fold by phrasing family: older
and newer intents neither model trained on), after calibration: the shipped v7 bundle vs the v10
bundle, each at its own beta policy. v7 chose its threshold on part of these rows."""
import json

import numpy as np

from common import ROOT, V7, INTENTS, KINDS, RISKS, LENGTH, read, encode
from decisions import proposals, measure
from calibrate import lite

KEYS = ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1', 'accepted_count',
        'false_action_proposal_count', 'accepted_wrong_command_count']


def run(bundle, rows):
    config = json.loads((bundle / 'config.json').read_text())
    policy = config['beta_policy']
    vocab = json.loads((bundle / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    infer = lite
    decisions = proposals(rows, infer(bundle / policy['model'], x, g), policy['temperature'])
    gate = (policy['quality_threshold'], policy['risk_limit'], policy['support_min'])
    languages = {}
    for lang in sorted({r['language'] for r in rows}):
        idx = [i for i, r in enumerate(rows) if r['language'] == lang]
        languages[lang] = measure([rows[i] for i in idx], [decisions[i] for i in idx], *gate)
    return {'policy': policy, 'beta': measure(rows, decisions, *gate), 'raw': measure(rows, decisions), 'by_language': languages}


if __name__ == '__main__':
    target = ROOT / 'evaluation.json'
    if target.exists():
        raise SystemExit('Test set already used; do not tune on it.')
    rows = read('test')
    result = {'test_rows': len(rows), 'v7': run(V7 / 'bundle', rows), 'v10': run(ROOT / 'bundle', rows),
              'synthetic': True, 'human_reviewed': False, 'phone_verified': False}
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    for name in ['v7', 'v10']:
        r = result[name]
        print(name, json.dumps({k: r['beta'][k] for k in KEYS}))
        print('  raw', json.dumps({k: r['raw'][k] for k in KEYS}))
        print('  recall', json.dumps({k: round(v['recall'], 3) for k, v in r['beta']['per_intent'].items()}))
        print('  coverage by language', json.dumps({k: round(v['correct_supported_coverage'] or 0, 3) for k, v in r['by_language'].items()}))
        print('  precision by language', json.dumps({k: round(v['accepted_command_precision'] or 0, 3) for k, v in r['by_language'].items()}))
