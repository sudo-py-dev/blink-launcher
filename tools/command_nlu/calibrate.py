"""Chooses the app's operating point for a trained run on the calibration fold (never the test
set) and writes bundle/: config.json, the model file, vocabulary and the MASSIVE licence.

    python calibrate.py <run> <version>      e.g. python calibrate.py v12-b 12

The rule (unchanged since v4): the threshold that decides the most commands while keeping
accepted precision >= 85% and actions on non-commands <= 1%."""
import argparse
import hashlib
import json
import shutil

import numpy as np
import tensorflow as tf

from common import DATA, ROOT, RUNS, BUNDLE, INTENTS, KINDS, RISKS, LENGTH, GRAM_BUCKETS, GRAMS_PER_TOKEN, read, encode, vocabulary, manifest
from decisions import softmax, proposals, measure, wilson_upper
from control import calibration_candidates



def lite(path, x, g, intents=None):
    """Runs a model file; [intents] are its own intent names (from its config) when they differ
    from common.INTENTS: its scores are placed by name, and intents it lacks can never win."""
    intents = intents or INTENTS
    engine = tf.lite.Interpreter(model_path=str(path), num_threads=4)
    engine.allocate_tensors()
    inputs = {len(d['shape']): d['index'] for d in engine.get_input_details()}
    names = {(len(intents),): 'intent', (len(RISKS),): 'risks', (1,): 'support', (LENGTH, 1 + 2 * len(KINDS)): 'slots',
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
    if list(intents) != INTENTS:
        full = np.full((len(x), len(INTENTS)), -30., np.float32)
        for i, name in enumerate(intents):
            full[:, INTENTS.index(name)] = out['intent'][:, i]
        out['intent'] = full
    return out


def sweep(rows, decisions):
    table = []
    for threshold in np.round(np.arange(.2, .985, .02), 2):
        m = measure(rows, decisions, float(threshold), .5, .5)
        table.append({'threshold': float(threshold), 'accepted': m['accepted_count'], 'precision': m['accepted_command_precision'],
                      'coverage': m['correct_supported_coverage'], 'false_actions_on_unknown': m['false_action_proposal_count'],
                      'unknown_count': m['unknown_count'], 'action_precision': m['accepted_action_precision'],
                      'action_count': m['accepted_action_count'], 'wrong_actions': m['wrong_action_count'],
                      'actions_on_unknown': m['actions_on_unknown'], 'small_talk_recall': m['small_talk_recall'],
                      'error_wilson_upper': wilson_upper(m['accepted_wrong_command_count'], m['accepted_count']),
                      'unknown_wilson_upper': wilson_upper(m['false_action_proposal_count'], m['unknown_count'])})
    return table


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('run')
    parser.add_argument('version', type=int)
    a = parser.parse_args()
    info = manifest()
    if a.version != info['version']:
        raise SystemExit('Calibration version must match the prepared dataset version.')
    if info.get('test_used'):
        raise SystemExit('The test set was already used: make a fresh one first (freshtest.py).')
    student = RUNS / a.run
    if a.version >= 13:
        training = json.loads((student / 'training.json').read_text())
        if training['arguments'].get('limit'):
            raise SystemExit('Smoke-test weights cannot be calibrated or deployed.')
        digest = hashlib.sha256((DATA / 'train.jsonl').read_bytes()).hexdigest()
        if training.get('train_sha256') != digest:
            raise SystemExit('Training data does not match this run; do not calibrate stale weights.')
    model_file = f'command-v{a.version}.tflite'
    vocab = vocabulary()
    rows = [r for r in read('validation') if r['fold'] == 'calibration']
    x, g, y, *_ = encode(rows, vocab)
    out = lite(student / 'model.tflite', x, g)
    temperature = float(min(np.linspace(.6, 2.5, 20), key=lambda t: -np.log(softmax(out['intent'], t)[np.arange(len(y)), y] + 1e-12).mean()))
    decisions = proposals(rows, out, temperature)
    table = sweep(rows, decisions)
    gate = [t for t in table if t['accepted'] >= 80 and t['error_wilson_upper'] <= .05 and t['unknown_wilson_upper'] <= .01]
    # Beta operating point (as v4-v11): most correct commands with ≥85% accepted precision and ≤1% actions on
    # unrelated phrases (people are still confirmed by a tap before anything is called or sent).
    usable = [t for t in table if (t["precision"] or 0) >= .85 and t['false_actions_on_unknown'] <= .01 * t['unknown_count']]
    if a.version >= 13:
        # Never silently fall back to the old 85% beta target in controlled runs.
        usable = calibration_candidates(table)
        if not usable:
            (student / 'calibration-failed.json').write_text(json.dumps({
                'run': a.run, 'version': a.version, 'reason': 'No controlled operating point',
                'minimum_precision': .95, 'maximum_unknown_acceptance': .01,
                'minimum_accepted': 80, 'minimum_action_precision': .95, 'minimum_actions': 40, 'sweep': table}, indent=2) + '\n')
            raise SystemExit('No controlled operating point (overall/action precision >=95%, unknown acceptance <=1%, accepted >=80, actions >=40). '
                             'No bundle written; inspect calibration-failed.json. Do not use the test to tune thresholds.')
    if a.version >= 13:
        gate = [t for t in gate if t in usable]
    beta = max(usable, key=lambda t: t['coverage']) if usable else max(table, key=lambda t: (t['precision'] or 0))
    chosen = max(gate, key=lambda t: t['coverage']) if gate else beta
    bundle = BUNDLE
    bundle.mkdir(exist_ok=True)
    config = {
        'version': a.version, 'max_length': LENGTH, 'max_input_utf16': 4096, 'intents': INTENTS, 'entity_kinds': KINDS, 'risk_labels': RISKS,
        'tokenizer': 'hebrew-word-v3', 'grams': {'buckets': GRAM_BUCKETS, 'per_token': GRAMS_PER_TOKEN, 'hash': 'fnv1a-utf16'},
        'pad_id': 0, 'unknown_id': 1, 'cls_id': 2, 'temperature': temperature,
        'calibration_criteria_met': bool(gate), 'deployment_approved': False,
        'beta_policy': {'model': model_file, 'temperature': temperature, 'quality_threshold': chosen['threshold'], 'risk_limit': .5,
                        'support_min': .5, 'risk_veto': True, 'veto_risks': ['negation', 'cancellation', 'multi_action'],
                        'parser_fallback': False},
    }
    (bundle / 'config.json').write_text(json.dumps(config, ensure_ascii=False, indent=2) + '\n')
    for old in bundle.glob('command-v*.tflite'):
        old.unlink()
    shutil.copy2(student / 'model.tflite', bundle / model_file)
    shutil.copy2(ROOT / 'vocabulary.json', bundle / 'vocabulary.json')
    shutil.copy2(ROOT / 'MASSIVE-LICENSE.txt', bundle / 'MASSIVE-LICENSE.txt')
    report = {'run': a.run, 'version': a.version, 'calibration_rows': len(rows), 'temperature': temperature, 'gate_met': bool(gate), 'chosen': chosen, 'beta_candidate': beta,
              'sweep': table, 'raw': measure(rows, decisions)}
    (RUNS / a.run / 'calibration.json').write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps({k: report[k] for k in ['temperature', 'gate_met', 'chosen']}, indent=1))
    for t in table:
        print(t)
