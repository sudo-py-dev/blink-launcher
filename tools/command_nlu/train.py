"""Trains the phone model (the v11 recipe) from scratch into runs/<name>/.

- R-Drop consistency, EMA weights, outlier exposure on non-commands, whole-entity masking and
  balanced intent/language sampling;
- knowledge distillation when teacher/train_logits.npy exists (teacher.py): the intent head also
  learns the teacher's softened judgments (--teacher-alpha, --teacher-temp; v11 used 1.0 and 3);
- checkpoint averaging of the best --average epochs, kept only if it scores better.
Epochs are selected on the development fold; calibration and test are never read here.
Runs in minutes on Colab (python colab.py), or ~40 minutes on this PC's CPU."""
import argparse
import hashlib
import json
import time
from collections import Counter, defaultdict

import numpy as np
import tensorflow as tf

from common import ROOT, RUNS, INTENTS, UNKNOWN, LENGTH, read, encode, vocabulary
from decisions import proposals, measure
from model import Student, save, load, export
from control import ACTION_IDS, CHAT, REPLIES, select
from conversation import quality, macro_recall

def sampler(rows, rng, hard_negative_weight=1., chat_weight=1.):
    groups = defaultdict(list)
    for i, r in enumerate(rows):
        groups[(r['intent'], r['language'], r['risks'][0] if r['risks'] else '')].append(i)
    keys = list(groups)
    weight = {'he': 2., 'en': 1.5}
    prob = []
    for intent, lang, risk in keys:
        languages = {l for label, l, rr in keys if label == intent and rr == risk}
        norm = sum(weight.get(l, 1.) for l in languages)
        hard = hard_negative_weight if intent == 'unknown' and risk else 1.
        prob.append((.8 if intent == 'unknown' else 1.) * hard * (chat_weight if intent in CHAT else 1.) * weight.get(lang, 1.) / norm)
    prob = np.array(prob) / sum(prob)

    def sample(n):
        chosen = rng.choice(len(keys), size=n, p=prob)
        return np.array([rng.choice(groups[keys[k]]) for k in chosen])
    return sample


def loss(output, y, z, bounds, risk, x, control_weight=0.):
    k = len(INTENTS)
    intent = tf.reduce_mean(tf.nn.softmax_cross_entropy_with_logits(labels=tf.one_hot(y, k) * .98 + .02 / k, logits=output['intent']))
    mask = tf.cast(x != 0, tf.float32) * tf.cast(tf.range(LENGTH)[None, :] > 0, tf.float32)
    weights = mask * tf.where(z == 0, .3, 1.)
    bio = tf.nn.sparse_softmax_cross_entropy_with_logits(labels=z, logits=output['slots'])
    bio = tf.reduce_sum(bio * weights) / tf.maximum(tf.reduce_sum(weights), 1.)
    pointer = tf.nn.sparse_softmax_cross_entropy_with_logits(labels=bounds, logits=output['boundaries'])
    pointer_weight = tf.where(bounds == 0, .3 if control_weight > 0 else .15, 1.)
    pointer = tf.reduce_sum(pointer * pointer_weight) / tf.reduce_sum(pointer_weight)
    hazards = tf.reduce_mean(tf.nn.weighted_cross_entropy_with_logits(labels=risk, logits=output['risks'], pos_weight=4.))
    supported = tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=tf.cast(y != UNKNOWN, tf.float32)[:, None], logits=output['support']))
    # Outlier exposure: flat over supported intents on unknown inputs.
    known = [i for i in range(k) if i != UNKNOWN]
    logp = tf.nn.log_softmax(tf.gather(output['intent'], known, axis=1))
    unknown = tf.cast(y == UNKNOWN, tf.float32)
    exposure = tf.reduce_sum((-tf.reduce_mean(logp, -1) - tf.math.log(float(len(known)))) * unknown) / tf.maximum(tf.reduce_sum(unknown), 1.)
    # Penalise confident WRONG actions even on supported small talk or another command.
    # Unlike a blanket action penalty, the correct action is never penalised.
    action_logits = tf.gather(output['intent'], ACTION_IDS, axis=1)
    correct = tf.equal(y[:, None], tf.constant(ACTION_IDS)[None, :])
    wrong_action = tf.reduce_logsumexp(tf.where(correct, -1e4, action_logits), axis=1)
    gold = tf.gather(output['intent'], y, axis=1, batch_dims=1)
    margin = tf.reduce_mean(tf.nn.softplus(wrong_action - gold + 1.))
    # Correct intent with a wrong person/query/time is still a wrong command.
    pointer_gold = tf.gather(output['boundaries'], bounds, axis=3, batch_dims=3)
    pointer_wrong = tf.reduce_logsumexp(tf.where(tf.one_hot(bounds, LENGTH) > 0, -1e4, output['boundaries']), axis=3)
    boundary_margin = tf.nn.softplus(pointer_wrong - pointer_gold + .5)
    boundary_margin = tf.reduce_sum(boundary_margin * pointer_weight) / tf.reduce_sum(pointer_weight)
    unknown_support = tf.reduce_sum(tf.nn.softplus(output['support'][:, 0]) * unknown) / tf.maximum(tf.reduce_sum(unknown), 1.)
    return intent + .4 * bio + pointer + .5 * hazards + .5 * supported + .1 * exposure + control_weight * (margin + unknown_support + .5 * boundary_margin)


def kl(a, b):
    p = tf.nn.softmax(a)
    return tf.reduce_sum(p * (tf.nn.log_softmax(a) - tf.nn.log_softmax(b)), -1)


def predict(model, x, g, batch=256):
    out = defaultdict(list)
    for s in range(0, len(x), batch):
        for key, value in model(x[s:s + batch], g[s:s + batch], False).items():
            out[key].append(value.numpy())
    return {k: np.concatenate(v) for k, v in out.items()}


def score(rows, output, controlled=False, conversation=False):
    if controlled:
        return select(rows, output)
    # Old and new intents together, both as v7 selected (low threshold) and as the app acts (high).
    low = measure(rows, proposals(rows, output), threshold=.05, risk_limit=.7, support_min=.3)
    m = measure(rows, proposals(rows, output, 1.4), threshold=.8, risk_limit=.5, support_min=.5)
    value = (.3 * low['macro_f1'] + .3 * low['correct_supported_coverage'] + .25 * m['correct_supported_coverage'] +
             .15 * m['unknown_rejection'])
    m['small_talk_macro_recall'] = macro_recall(m, CHAT)
    m['command_macro_recall'] = macro_recall(m, set(INTENTS) - REPLIES - {'unknown'})
    return (quality(low, m) if conversation else value), m


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--name', default='student')
    parser.add_argument('--seed', type=int, default=20261106)
    parser.add_argument('--epochs', type=int, default=30)
    parser.add_argument('--steps', type=int, default=400)
    parser.add_argument('--batch', type=int, default=128)
    parser.add_argument('--learning-rate', type=float, default=.001)
    parser.add_argument('--teacher-alpha', type=float, default=1.)
    parser.add_argument('--teacher-temp', type=float, default=3.)
    parser.add_argument('--average', type=int, default=3, help='average the best N epochs (1: off)')
    parser.add_argument('--limit', type=int, default=0, help='small training/development smoke test; teacher must be disabled')
    parser.add_argument('--conversation', action='store_true', help='joint command/conversation development selection and filtered distillation')
    parser.add_argument('--chat-weight', type=float, default=1., help='relative small-talk sampling weight; command groups are retained')
    parser.add_argument('--controlled', action='store_true', help='precision-first development selection and teacher filtering')
    parser.add_argument('--control-weight', type=float, default=0.)
    parser.add_argument('--hard-negative-weight', type=float, default=1.)
    a = parser.parse_args()
    if a.control_weight < 0 or a.hard_negative_weight <= 0 or not 1 <= a.chat_weight <= 2:
        parser.error('control weight must be nonnegative, hard-negative weight positive, chat weight in [1, 2]')
    out = RUNS / a.name
    out.mkdir(parents=True, exist_ok=True)
    if (out / 'best.npz').exists():
        raise SystemExit('Keep earlier weights; pick a new --name.')
    tf.random.set_seed(a.seed)
    rng = np.random.default_rng(a.seed)
    vocab = vocabulary()
    training = read('train')
    dev = [r for r in read('validation') if r['fold'] == 'development']
    if a.limit:
        if a.teacher_alpha > 0:
            parser.error('--limit requires --teacher-alpha 0')
        training, dev = training[:a.limit], dev[:max(64, a.limit // 4)]
    x, g, y, z, b, r = encode(training, vocab)
    teacher_path = ROOT / 'teacher' / 'train_logits.npy'
    use_teacher = a.teacher_alpha > 0 and teacher_path.exists()
    if (a.controlled or a.conversation) and a.teacher_alpha > 0:
        if not teacher_path.exists():
            raise SystemExit('Teacher logits missing: run teacher.py first or set --teacher-alpha 0.')
        report = json.loads((ROOT / 'teacher/report.json').read_text())
        digest = hashlib.sha256((ROOT / 'data/train.jsonl').read_bytes()).hexdigest()
        if report.get('train_sha256') != digest or report.get('intents') != INTENTS:
            raise SystemExit('Teacher logits belong to different training data or intents; rerun teacher.py.')
    teacher = np.load(teacher_path).astype(np.float32) if use_teacher else np.zeros((len(training), len(INTENTS)), np.float32)
    assert teacher.shape == (len(training), len(INTENTS)), teacher.shape
    print(json.dumps({'teacher': use_teacher, 'rows': len(training)}), flush=True)
    alpha = tf.constant(a.teacher_alpha if use_teacher else 0., tf.float32)
    temp = tf.constant(a.teacher_temp, tf.float32)
    vx, vg, *_ = encode(dev, vocab)
    model = Student(max(vocab.values()) + 1)
    total = a.epochs * a.steps
    schedule = tf.keras.optimizers.schedules.CosineDecay(a.learning_rate * .1, total, alpha=.05, warmup_target=a.learning_rate, warmup_steps=total // 20)
    optimizer = tf.keras.optimizers.AdamW(schedule, weight_decay=.0001)
    ema = [tf.Variable(v.numpy(), trainable=False) for v in model.trainable_variables]
    steps = tf.Variable(0., trainable=False)

    @tf.function
    def step(tokens_, grams_, labels, bio, bounds, risk, soft):
        pair = lambda v: tf.concat([v, v], 0)  # noqa: E731
        with tf.GradientTape() as tape:
            output = model(pair(tokens_), pair(grams_), True)
            n = tf.shape(tokens_)[0]
            first = {k: v[:n] for k, v in output.items()}
            second = {k: v[n:] for k, v in output.items()}
            supervised = loss(output, pair(labels), pair(bio), pair(bounds), pair(risk), pair(tokens_), a.control_weight)
            agreement = tf.reduce_mean(kl(first['intent'], second['intent']) + kl(second['intent'], first['intent'])) / 2
            # Distillation: KL(teacher || student) on temperature-softened intents, scaled by T².
            teacher_correct = tf.equal(tf.argmax(soft, axis=1, output_type=tf.int32), labels)
            teacher_confident = tf.reduce_max(tf.nn.softmax(soft), axis=1) >= .7
            teacher_ok = tf.cast(teacher_correct & teacher_confident, tf.float32)
            if not (a.controlled or a.conversation):
                teacher_ok = tf.ones_like(teacher_ok)
            # Never distil a teacher's incorrect intent over the known gold label.
            distillation = kl(pair(soft) / temp, output['intent'] / temp)
            distilled = tf.reduce_sum(distillation * pair(teacher_ok)) / tf.maximum(tf.reduce_sum(pair(teacher_ok)), 1.) * temp * temp
            objective = supervised + .2 * agreement + alpha * distilled
        gradient = tape.gradient(objective, model.trainable_variables)
        gradient, _ = tf.clip_by_global_norm(gradient, 1.)
        optimizer.apply_gradients(zip(gradient, model.trainable_variables))
        steps.assign_add(1.)
        decay = tf.minimum(.998, (steps + 1) / (steps + 10))
        for average, variable in zip(ema, model.trainable_variables):
            average.assign(decay * average + (1 - decay) * variable)
        return objective

    sample = sampler(training, rng, a.hard_negative_weight, a.chat_weight)
    history, best, best_epoch, start = [], -float('inf'), 0, time.monotonic()
    snapshots = []  # (score, EMA weights) per epoch, for checkpoint averaging
    for epoch in range(a.epochs):
        objectives = []
        for _ in range(a.steps):
            idx = sample(a.batch)
            tok, grm = x[idx].copy(), g[idx].copy()
            # Whole entities hidden 30% of the time: the model must use context, not memorised names.
            for row in range(len(idx)):
                for s in np.flatnonzero((z[idx[row]] > 0) & (z[idx[row]] % 2 == 1)):
                    if rng.random() < .3:
                        e = s + 1
                        while e < LENGTH and z[idx[row], e] == z[idx[row], s] + 1:
                            e += 1
                        tok[row, s:e] = 1
                        if rng.random() < .5:
                            grm[row, s:e] = 0
            objectives.append(float(step(tok, grm, y[idx], z[idx], b[idx], r[idx], teacher[idx])))
        current = [v.numpy() for v in model.trainable_variables]
        for v, average in zip(model.trainable_variables, ema):
            v.assign(average)
        s, m = score(dev, predict(model, vx, vg), a.controlled, a.conversation)
        snapshots.append((s, [v.numpy() for v in model.trainable_variables]))
        record = {'epoch': epoch + 1, 'loss': float(np.mean(objectives)), 'score': s, 'macro_f1': m['macro_f1'],
                  'command_exact': m['whole_command_exact_match'], 'known_correct_coverage': m['correct_supported_coverage'],
                  'unknown_rejection': m['unknown_rejection'], 'accepted_precision': m['accepted_command_precision'],
                  'wrong_accepted': m['accepted_wrong_command_count'], 'false_proposals_on_unknown': m['false_action_proposal_count'],
                  'development_threshold': m.get('development_threshold'),
                  'small_talk_recall': m['small_talk_recall'], 'small_talk_macro_recall': macro_recall(m, CHAT),
                  'command_macro_recall': m.get('command_macro_recall'),
                  'action_precision': m['accepted_action_precision'], 'wrong_actions': m['wrong_action_count'],
                  'actions_on_unknown': m['actions_on_unknown'],
                  'seconds': round(time.monotonic() - start)}
        history.append(record)
        print(json.dumps(record), flush=True)
        if s > best + .001:
            best, best_epoch = s, epoch + 1
            save(model, out / 'best.npz')
        for v, value in zip(model.trainable_variables, current):
            v.assign(value)
        (out / 'history.json').write_text(json.dumps(history, indent=2) + '\n')
        if epoch + 1 - best_epoch >= 6:
            break
    load(model, out / 'best.npz')
    averaged = None
    top = sorted(snapshots, key=lambda t: -t[0])[:a.average]
    if len(top) > 1:
        for v, values in zip(model.trainable_variables, zip(*[w for _, w in top])):
            v.assign(np.mean(values, axis=0))
        averaged, _ = score(dev, predict(model, vx, vg), a.controlled, a.conversation)
        print(json.dumps({'averaged_epochs': len(top), 'averaged_score': averaged, 'best_single': best}), flush=True)
        if averaged > best:
            save(model, out / 'best.npz')
        else:
            load(model, out / 'best.npz')
    _, selected_metrics = score(dev, predict(model, vx, vg), a.controlled, a.conversation)
    report = export(model, out / 'model.tflite')
    (out / 'training.json').write_text(json.dumps({'arguments': vars(a), 'best_epoch': best_epoch, 'epochs_run': len(history),
                                                    'training_examples': len(training), 'seconds': round(time.monotonic() - start),
                                                    'export': report, 'initialised_from': 'scratch', 'development': selected_metrics,
                                                    'teacher': use_teacher, 'best_single_score': best,
                                                    'averaged_score': averaged, 'kept': 'averaged' if averaged is not None and averaged > best else 'single',
                                                    'selection': 'controlled development utility' if a.controlled else 'joint command/conversation development score' if a.conversation else 'development fold only', 'calibration_used': False,
                                                    'test_used': False, 'tensorflow_version': tf.__version__, 'numpy_version': np.__version__,
                                                    'train_sha256': hashlib.sha256((ROOT / 'data/train.jsonl').read_bytes()).hexdigest()}, indent=2) + '\n')
    print('TRAINING_DONE', json.dumps(report), flush=True)
