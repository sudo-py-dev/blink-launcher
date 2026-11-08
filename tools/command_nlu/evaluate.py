"""One-time evaluation on the fresh test set, after calibration: what the app ships now
(feature/.../assets/command_nlu) against the new bundle/, each at its own policy. Afterwards the
test set is marked used; the next version needs a fresh one (freshtest.py).

    python evaluate.py <run>          the one-time comparison; writes runs/<run>/evaluation.json
    python evaluate.py --check        recompute without using up the test (writes nothing)
"""
import argparse
import json

from common import APP_ASSETS, BUNDLE, DATA, RUNS, read, encode, manifest
from decisions import proposals, measure
from calibrate import lite

KEYS = ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1', 'accepted_count',
        'false_action_proposal_count', 'accepted_wrong_command_count']


def run(bundle, rows):
    config = json.loads((bundle / 'config.json').read_text())
    policy = config['beta_policy']
    vocab = json.loads((bundle / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    decisions = proposals(rows, lite(bundle / policy['model'], x, g), policy['temperature'])
    gate = (policy['quality_threshold'], policy['risk_limit'], policy['support_min'])
    languages = {}
    for lang in sorted({r['language'] for r in rows}):
        idx = [i for i, r in enumerate(rows) if r['language'] == lang]
        languages[lang] = measure([rows[i] for i in idx], [decisions[i] for i in idx], *gate)
    return {'version': config['version'], 'policy': policy, 'beta': measure(rows, decisions, *gate), 'raw': measure(rows, decisions),
            'by_language': languages}


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('run', nargs='?')
    parser.add_argument('--check', action='store_true')
    a = parser.parse_args()
    info = manifest()
    if not a.check and (info.get('test_used') or not a.run):
        raise SystemExit('Give the run name; the test set must be fresh (freshtest.py). --check recomputes without using it.')
    rows = read('test')
    result = {'test_rows': len(rows), 'shipped': run(APP_ASSETS, rows), 'new': run(BUNDLE, rows), 'synthetic': True}
    for name in ['shipped', 'new']:
        r = result[name]
        print(f"{name} v{r['version']}", json.dumps({k: r['beta'][k] for k in KEYS}))
        print('  recall', json.dumps({k: round(v['recall'], 3) for k, v in r['beta']['per_intent'].items()}))
        print('  coverage by language', json.dumps({k: round(v['correct_supported_coverage'] or 0, 3) for k, v in r['by_language'].items()}))
    if not a.check:
        (RUNS / a.run / 'evaluation.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
        info['test_used'] = True
        (DATA / 'manifest.json').write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n')
