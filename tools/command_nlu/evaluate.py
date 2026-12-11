"""One-time evaluation on the fresh test set, after calibration: what the app ships now
(feature/.../assets/command_nlu) against the new bundle/, each at its own policy. Afterwards the
test set is marked used; the next version needs a fresh one (freshtest.py).

    python evaluate.py <run>          the one-time comparison; writes runs/<run>/evaluation.json
    python evaluate.py --check        recompute without using up the test (writes nothing)
"""
import argparse
import json
import hashlib

from common import APP_ASSETS, BUNDLE, DATA, RUNS, read, encode, manifest
from decisions import proposals, measure
from calibrate import lite

KEYS = ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1', 'accepted_count',
        'false_action_proposal_count', 'accepted_wrong_command_count', 'accepted_action_precision',
        'wrong_action_count', 'actions_on_unknown', 'small_talk_recall']


def run(bundle, rows):
    config = json.loads((bundle / 'config.json').read_text())
    policy = config['beta_policy']
    vocab = json.loads((bundle / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    decisions = proposals(rows, lite(bundle / policy['model'], x, g, config['intents']), policy['temperature'])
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
    if info['version'] >= 13:
        candidate = json.loads((BUNDLE / 'config.json').read_text())
        if candidate['version'] != info['version']:
            raise SystemExit('Bundle version does not match the fresh test version; calibrate successfully first.')
        if a.check and not info.get('test_used'):
            raise SystemExit('The first evaluation must use the run name and mark the test used; --check is for later audit only.')
        if not a.check:
            calibration = json.loads((RUNS / a.run / 'calibration.json').read_text())
            if calibration['run'] != a.run or calibration['version'] != info['version']:
                raise SystemExit('Calibration report does not match this run/version.')
            model = BUNDLE / candidate['beta_policy']['model']
            if hashlib.sha256(model.read_bytes()).digest() != hashlib.sha256((RUNS / a.run / 'model.tflite').read_bytes()).digest():
                raise SystemExit('Bundle weights do not match the selected run.')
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
