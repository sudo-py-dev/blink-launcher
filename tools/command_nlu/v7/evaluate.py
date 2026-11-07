"""One-time evaluation on the v7 test set (v6's test plus fresh media/weather/navigation/nearby/
volume phrasings), after calibration: the shipped v6 bundle vs the v7 bundle, each at its own
beta policy. Neither model trained on these rows; v6 cannot choose the seven new intents."""
import json

import numpy as np

from common import ROOT, V6, INTENTS, V6_INTENTS, KINDS, RISKS, LENGTH, read, encode
from decisions import proposals, measure
from calibrate import lite

KEYS = ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1', 'accepted_count',
        'false_action_proposal_count', 'accepted_wrong_command_count']


def v6_outputs(path, x, g):
    """v6 has 21 intents: run it with its own output names, then place its logits into v7's 28
    (no columns for the new intents, so v6 can never pick them)."""
    import tensorflow as tf
    engine = tf.lite.Interpreter(model_path=str(path), num_threads=4)
    engine.allocate_tensors()
    inputs = {len(d['shape']): d['index'] for d in engine.get_input_details()}
    names = {(len(V6_INTENTS),): 'intent', (len(RISKS),): 'risks', (1,): 'support', (LENGTH, 1 + 2 * len(KINDS)): 'slots',
             (len(KINDS), 2, LENGTH): 'boundaries'}
    out = {k: [] for k in names.values()}
    for i in range(len(x)):
        engine.set_tensor(inputs[2], x[i:i + 1])
        engine.set_tensor(inputs[3], g[i:i + 1])
        engine.invoke()
        for d in engine.get_output_details():
            value = engine.get_tensor(d['index'])
            out[names[tuple(value.shape[1:])]].append(value[0])
    out = {k: np.asarray(v) for k, v in out.items()}
    full = np.full((len(x), len(INTENTS)), -30., np.float32)
    for i, name in enumerate(V6_INTENTS):
        full[:, INTENTS.index(name)] = out['intent'][:, i]
    out['intent'] = full
    return out


def run(bundle, rows):
    config = json.loads((bundle / 'config.json').read_text())
    policy = config['beta_policy']
    vocab = json.loads((bundle / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    infer = v6_outputs if len(config['intents']) == len(V6_INTENTS) else lite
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
    result = {'test_rows': len(rows), 'v6': run(V6 / 'bundle', rows), 'v7': run(ROOT / 'bundle', rows),
              'synthetic': True, 'human_reviewed': False, 'phone_verified': False}
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    for name in ['v6', 'v7']:
        r = result[name]
        print(name, json.dumps({k: r['beta'][k] for k in KEYS}))
        print('  raw', json.dumps({k: r['raw'][k] for k in KEYS}))
        print('  recall', json.dumps({k: round(v['recall'], 3) for k, v in r['beta']['per_intent'].items()}))
        print('  coverage by language', json.dumps({k: round(v['correct_supported_coverage'] or 0, 3) for k, v in r['by_language'].items()}))
        print('  precision by language', json.dumps({k: round(v['accepted_command_precision'] or 0, 3) for k, v in r['by_language'].items()}))
