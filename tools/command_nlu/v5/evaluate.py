"""One-time evaluation on the fresh v5 test set, after calibration: the shipped v4 bundle vs
the v5 bundle, each at its own beta policy. Neither model trained on these phrasings,
entity values or padding."""
import json

import numpy as np

from common import ROOT, V4, INTENTS, V4_INTENTS, KINDS, RISKS, LENGTH, read, encode
from decisions import proposals, measure
from calibrate import lite

KEYS = ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1', 'accepted_count',
        'false_action_proposal_count', 'accepted_wrong_command_count']


def v4_outputs(path, x, g):
    """v4 has 16 intents: run it with its own output names, then place its logits into v5's 17
    (no open_device_settings column, so v4 can never pick it)."""
    import tensorflow as tf
    engine = tf.lite.Interpreter(model_path=str(path), num_threads=4)
    engine.allocate_tensors()
    inputs = {len(d['shape']): d['index'] for d in engine.get_input_details()}
    names = {(len(V4_INTENTS),): 'intent', (len(RISKS),): 'risks', (1,): 'support', (LENGTH, 1 + 2 * len(KINDS)): 'slots',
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
    for i, name in enumerate(V4_INTENTS):
        full[:, INTENTS.index(name)] = out['intent'][:, i]
    out['intent'] = full
    return out


def run(bundle, rows):
    config = json.loads((bundle / 'config.json').read_text())
    policy = config['beta_policy']
    vocab = json.loads((bundle / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    infer = v4_outputs if len(config['intents']) == len(V4_INTENTS) else lite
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
    result = {'test_rows': len(rows), 'v4': run(V4 / 'bundle', rows), 'v5': run(ROOT / 'bundle', rows),
              'synthetic': True, 'human_reviewed': False, 'phone_verified': False}
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    for name in ['v4', 'v5']:
        r = result[name]
        print(name, json.dumps({k: r['beta'][k] for k in KEYS}))
        print('  raw', json.dumps({k: r['raw'][k] for k in KEYS}))
        print('  recall', json.dumps({k: round(v['recall'], 3) for k, v in r['beta']['per_intent'].items()}))
        print('  coverage by language', json.dumps({k: round(v['correct_supported_coverage'] or 0, 3) for k, v in r['by_language'].items()}))
        print('  precision by language', json.dumps({k: round(v['accepted_command_precision'] or 0, 3) for k, v in r['by_language'].items()}))
