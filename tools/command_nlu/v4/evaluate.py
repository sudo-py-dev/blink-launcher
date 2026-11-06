"""One-time evaluation on the fresh v4 test set, after calibration: v4 (shipped policy) vs the
v3 model and the fixed-grammar parser. Old-intent comparisons use rows both systems can do."""
import base64
import json
import subprocess
import sys
from collections import Counter
from pathlib import Path

import numpy as np

from common import ROOT, V3, INTENTS, V3_INTENTS, read, encode, tokens
from decisions import proposals, measure
from calibrate import lite

if __name__ == '__main__':
    target = ROOT / 'evaluation.json'
    if target.exists():
        raise SystemExit('Test set already used; do not tune on it.')
    config = json.loads((ROOT / 'bundle/config.json').read_text())
    policy = config['beta_policy']
    rows = read('test')
    vocab = json.loads((ROOT / 'vocabulary.json').read_text())
    x, g, *_ = encode(rows, vocab)
    out = lite(ROOT / 'bundle' / policy['model'], x, g)
    decisions = proposals(rows, out, policy['temperature'])
    v4 = measure(rows, decisions, policy['quality_threshold'], policy['risk_limit'], policy['support_min'])
    raw = measure(rows, decisions)
    by_language = {}
    for lang in sorted({r['language'] for r in rows}):
        idx = [i for i, r in enumerate(rows) if r['language'] == lang]
        by_language[lang] = measure([rows[i] for i in idx], [decisions[i] for i in idx], policy['quality_threshold'], policy['risk_limit'], policy['support_min'])
    # v3 vs v4 on rows v3 can express (old intents + unknown that stays unknown).
    old_idx = [i for i, r in enumerate(rows) if r['intent'] in V3_INTENTS]
    sys.path.insert(0, str(V3))
    v3_vocab = json.loads((V3 / 'vocabulary.json').read_text())
    v3_x = np.zeros((len(old_idx), 64), np.int32)
    for k, i in enumerate(old_idx):
        v3_x[k, 0] = 2
        for j, (w, _, _) in enumerate(tokens(rows[i]['text']), 1):
            v3_x[k, j] = v3_vocab.get(w, 1)
    import tensorflow as tf
    engine = tf.lite.Interpreter(model_path=str(V3 / 'student-a/model.tflite'), num_threads=4)
    engine.allocate_tensors()
    shapes = {(9,): 'intent', (5,): 'risks', (1,): 'support', (64, 13): 'slots', (6, 2, 64): 'boundaries'}
    v3_out = {k: [] for k in shapes.values()}
    for k in range(len(old_idx)):
        engine.set_tensor(engine.get_input_details()[0]['index'], v3_x[k:k + 1])
        engine.invoke()
        for d in engine.get_output_details():
            value = engine.get_tensor(d['index'])
            v3_out[shapes[tuple(value.shape[1:])]].append(value[0])
    v3_out = {k: np.asarray(v) for k, v in v3_out.items()}
    # Re-index v3's 9 intents into v4's 16 so the shared decoder applies.
    full = np.full((len(old_idx), len(INTENTS)), -30., np.float32)
    for i, name in enumerate(V3_INTENTS):
        full[:, INTENTS.index(name)] = v3_out['intent'][:, i]
    bounds = np.full((len(old_idx), 8, 2, 64), -1e4, np.float32)
    bounds[:, :6] = v3_out['boundaries']
    v3_out = {**v3_out, 'intent': full, 'boundaries': bounds}
    old_rows = [rows[i] for i in old_idx]
    v3_decisions = proposals(old_rows, v3_out, 1.5)
    v3_cfg = json.loads((V3 / 'bundle/config.json').read_text())['beta_policy']
    comparison = {
        'rows': len(old_idx),
        'v3_beta_policy': measure(old_rows, v3_decisions, v3_cfg['quality_threshold'], .5, .5),
        'v4_beta_policy': measure(old_rows, [decisions[i] for i in old_idx], policy['quality_threshold'], policy['risk_limit'], policy['support_min']),
    }
    # The fixed-grammar parser (the app's fallback), run through the real Kotlin classes.
    repo = ROOT.parents[2]
    scratch = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'work'
    jars = list(Path.home().glob('.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/**/kotlin-stdlib-*.jar'))
    cp = ':'.join(map(str, [repo / 'core/prediction/build/classes/kotlin/main', repo / 'core/model/build/classes/kotlin/main', *jars]))
    parsed = subprocess.run(['java', '-cp', str(scratch) + ':' + cp, 'ParserDump'], text=True, capture_output=True, check=True,
                            input=''.join(base64.b64encode(r['text'].encode()).decode() + '\n' for r in rows)).stdout.splitlines()
    mapping = {'Open': 'open_app', 'Setting': 'open_setting', 'DeviceSettings': 'open_setting', 'LauncherSettings': 'open_launcher_settings',
               'Call': 'call_contact', 'Message': 'message_contact', 'Search': 'search_web', 'Home': 'home', 'Help': 'help', 'Unknown': 'unknown',
               'Activity': None}
    parser_intent = [mapping[line.split('\t')[0]] for line in parsed]
    gold = [r['intent'] for r in rows]
    known = [i for i in old_idx if gold[i] != 'unknown']
    unknown = [i for i in old_idx if gold[i] == 'unknown']
    parser = {'intent_accuracy_on_supported_old_intents': float(np.mean([parser_intent[i] == gold[i] for i in known])),
              'acts_on_unknown': int(sum(parser_intent[i] not in ('unknown', None) for i in unknown)), 'unknown_count': len(unknown)}
    result = {'test_rows': len(rows), 'intents': dict(Counter(gold)), 'policy': policy, 'v4_policy': v4, 'v4_raw': raw,
              'v4_by_language': by_language, 'old_intents_v3_vs_v4': comparison, 'parser_baseline': parser,
              'synthetic_majority': True, 'human_reviewed': False, 'phone_verified': False}
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    summary = {
        'v4': {k: v4[k] for k in ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection', 'macro_f1']},
        'old_intents_v3': {k: comparison['v3_beta_policy'][k] for k in ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection']},
        'old_intents_v4': {k: comparison['v4_beta_policy'][k] for k in ['accepted_command_precision', 'correct_supported_coverage', 'unknown_rejection']},
        'parser': parser,
        'per_intent_recall': {k: round(v['recall'], 3) for k, v in v4['per_intent'].items()},
        'by_language_coverage': {k: round(v['correct_supported_coverage'] or 0, 3) for k, v in by_language.items()},
    }
    print(json.dumps(summary, indent=1))
