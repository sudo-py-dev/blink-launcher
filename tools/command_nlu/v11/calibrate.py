"""Chooses the app's operating point on the v11 calibration fold (never the test set) and writes
the bundle the app ships: config.json, model, vocabulary, MASSIVE licence."""
import json
import shutil

import numpy as np
import tensorflow as tf

from common import ROOT, V3, INTENTS, KINDS, RISKS, LENGTH, GRAM_BUCKETS, GRAMS_PER_TOKEN, read, encode
from decisions import softmax, proposals, measure, wilson_upper

MODEL_FILE = 'command-v11.tflite'
STUDENT = ROOT / 'student-v11'


def lite(path, x, g):
    engine = tf.lite.Interpreter(model_path=str(path), num_threads=4)
    engine.allocate_tensors()
    inputs = {len(d['shape']): d['index'] for d in engine.get_input_details()}
    names = {(len(INTENTS),): 'intent', (len(RISKS),): 'risks', (1,): 'support', (LENGTH, 1 + 2 * len(KINDS)): 'slots',
             (len(KINDS), 2, LENGTH): 'boundaries'}
    out = {k: [] for k in names.values()}
    for i in range(len(x)):
        engine.set_tensor(inputs[2], x[i:i + 1])
        engine.set_tensor(inputs[3], g[i:i + 1])
        engine.invoke()
        for d in engine.get_output_details():
            value = engine.get_tensor(d['index'])
            out[names[tuple(value.shape[1:])]].append(value[0])
    return {k: np.asarray(v) for k, v in out.items()}


def sweep(rows, decisions):
    table = []
    for threshold in np.round(np.arange(.2, .985, .02), 2):
        m = measure(rows, decisions, float(threshold), .5, .5)
        table.append({'threshold': float(threshold), 'accepted': m['accepted_count'], 'precision': m['accepted_command_precision'],
                      'coverage': m['correct_supported_coverage'], 'false_actions_on_unknown': m['false_action_proposal_count'],
                      'unknown_count': m['unknown_count'],
                      'error_wilson_upper': wilson_upper(m['accepted_wrong_command_count'], m['accepted_count']),
                      'unknown_wilson_upper': wilson_upper(m['false_action_proposal_count'], m['unknown_count'])})
    return table


if __name__ == '__main__':
    if (ROOT / 'evaluation.json').exists():
        raise SystemExit('Refusing calibration after the test set was used.')
    vocab = json.loads((ROOT / 'vocabulary.json').read_text())
    rows = [r for r in read('validation') if r['fold'] == 'calibration']
    x, g, y, *_ = encode(rows, vocab)
    out = lite(STUDENT / 'model.tflite', x, g)
    temperature = float(min(np.linspace(.6, 2.5, 20), key=lambda t: -np.log(softmax(out['intent'], t)[np.arange(len(y)), y] + 1e-12).mean()))
    decisions = proposals(rows, out, temperature)
    table = sweep(rows, decisions)
    gate = [t for t in table if t['accepted'] >= 80 and t['error_wilson_upper'] <= .05 and t['unknown_wilson_upper'] <= .01]
    # Beta operating point (as v4-v10): most correct commands with ≥85% accepted precision and ≤1% actions on
    # unrelated phrases (people are still confirmed by a tap before anything is called or sent).
    usable = [t for t in table if (t["precision"] or 0) >= .85 and t['false_actions_on_unknown'] <= .01 * t['unknown_count']]
    beta = max(usable, key=lambda t: t['coverage']) if usable else max(table, key=lambda t: (t['precision'] or 0))
    chosen = max(gate, key=lambda t: t['coverage']) if gate else beta
    bundle = ROOT / 'bundle'
    bundle.mkdir(exist_ok=True)
    config = {
        'version': 11, 'max_length': LENGTH, 'max_input_utf16': 4096, 'intents': INTENTS, 'entity_kinds': KINDS, 'risk_labels': RISKS,
        'tokenizer': 'hebrew-word-v3', 'grams': {'buckets': GRAM_BUCKETS, 'per_token': GRAMS_PER_TOKEN, 'hash': 'fnv1a-utf16'},
        'pad_id': 0, 'unknown_id': 1, 'cls_id': 2, 'temperature': temperature,
        'calibration_criteria_met': bool(gate), 'deployment_approved': False,
        'beta_policy': {'model': MODEL_FILE, 'temperature': temperature, 'quality_threshold': chosen['threshold'], 'risk_limit': .5,
                        'support_min': .5, 'risk_veto': True, 'veto_risks': ['negation', 'cancellation', 'multi_action'],
                        'parser_fallback': True},
    }
    (bundle / 'config.json').write_text(json.dumps(config, ensure_ascii=False, indent=2) + '\n')
    shutil.copy2(STUDENT / 'model.tflite', bundle / MODEL_FILE)
    shutil.copy2(ROOT / 'vocabulary.json', bundle / 'vocabulary.json')
    shutil.copy2(V3 / 'MASSIVE-LICENSE.txt', bundle / 'MASSIVE-LICENSE.txt')
    report = {'calibration_rows': len(rows), 'temperature': temperature, 'gate_met': bool(gate), 'chosen': chosen, 'beta_candidate': beta,
              'sweep': table, 'raw': measure(rows, decisions)}
    (ROOT / 'calibration.json').write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps({k: report[k] for k in ['temperature', 'gate_met', 'chosen']}, indent=1))
    for t in table:
        print(t)
