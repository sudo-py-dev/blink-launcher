"""Supervised v7 training, warm-started from the v6 student (same architecture; vocabulary
extended with new training words): R-Drop consistency, EMA weights, outlier
exposure, whole-entity masking, balanced intent/language sampling. Model selection uses the
development fold only; calibration and test are never read here."""
import argparse
import json
import time
from collections import Counter, defaultdict

import numpy as np
import tensorflow as tf

from common import ROOT, V6, INTENTS, V6_INTENTS, UNKNOWN, LENGTH, read, encode, tokens
from decisions import proposals, measure
from model import Student, save, load, export

VOCABULARY_CAP = 12000


def vocabulary():
    path = ROOT / 'vocabulary.json'
    if path.exists():
        return json.loads(path.read_text())
    v = dict(json.loads((V6 / 'vocabulary.json').read_text()))
    counts = Counter(w for r in read('train') for w, _, _ in tokens(r['text']))
    for word, n in sorted(counts.items(), key=lambda t: (-t[1], t[0])):
        if word not in v and len(v) < VOCABULARY_CAP and n >= 2:
            v[word] = max(v.values()) + 1
    path.write_text(json.dumps(v, ensure_ascii=False, sort_keys=True) + '\n')
    return v


# Each new intent column starts from the closest v6 intent.
START = {'play_media': 'search_web', 'weather': 'search_web', 'navigate': 'open_app', 'find_nearby': 'search_web',
         'volume_up': 'flashlight_on', 'volume_down': 'flashlight_off', 'volume_mute': 'flashlight_off'}


def from_v6(model, path, v6_rows):
    """Copies every v6 weight; new vocabulary rows keep their small random init. The intent
    head gains seven columns, each started from the closest v6 intent (START)."""
    weights = np.load(path)
    assert len(weights.files) == len(model.trainable_variables)
    source = [V6_INTENTS.index(name if name in V6_INTENTS else START[name]) for name in INTENTS]
    for i, v in enumerate(model.trainable_variables):
        value = weights[f'arr_{i}']
        if v is model.intent or v is model.ib:
            value = value[..., source]
        elif v is model.embedding:
            assert value.shape[0] == v6_rows, value.shape
            e = v.numpy()
            e[:v6_rows] = value
            value = e
        v.assign(value)


def sampler(rows, rng):
    groups = defaultdict(list)
    for i, r in enumerate(rows):
        groups[(r['intent'], r['language'], r['risks'][0] if r['risks'] else '')].append(i)
    keys = list(groups)
    weight = {'he': 2., 'en': 1.5}
    prob = []
    for intent, lang, risk in keys:
        languages = {l for label, l, rr in keys if label == intent and rr == risk}
        norm = sum(weight.get(l, 1.) for l in languages)
        prob.append((.8 if intent == 'unknown' else 1.) * weight.get(lang, 1.) / norm)
    prob = np.array(prob) / sum(prob)

    def sample(n):
        chosen = rng.choice(len(keys), size=n, p=prob)
        return np.array([rng.choice(groups[keys[k]]) for k in chosen])
    return sample


def loss(output, y, z, bounds, risk, x):
    k = len(INTENTS)
    intent = tf.reduce_mean(tf.nn.softmax_cross_entropy_with_logits(labels=tf.one_hot(y, k) * .98 + .02 / k, logits=output['intent']))
    mask = tf.cast(x != 0, tf.float32) * tf.cast(tf.range(LENGTH)[None, :] > 0, tf.float32)
    weights = mask * tf.where(z == 0, .3, 1.)
    bio = tf.nn.sparse_softmax_cross_entropy_with_logits(labels=z, logits=output['slots'])
    bio = tf.reduce_sum(bio * weights) / tf.maximum(tf.reduce_sum(weights), 1.)
    pointer = tf.nn.sparse_softmax_cross_entropy_with_logits(labels=bounds, logits=output['boundaries'])
    pointer_weight = tf.where(bounds == 0, .15, 1.)
    pointer = tf.reduce_sum(pointer * pointer_weight) / tf.reduce_sum(pointer_weight)
    hazards = tf.reduce_mean(tf.nn.weighted_cross_entropy_with_logits(labels=risk, logits=output['risks'], pos_weight=4.))
    supported = tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=tf.cast(y != UNKNOWN, tf.float32)[:, None], logits=output['support']))
    # Outlier exposure: flat over supported intents on unknown inputs.
    known = [i for i in range(k) if i != UNKNOWN]
    logp = tf.nn.log_softmax(tf.gather(output['intent'], known, axis=1))
    unknown = tf.cast(y == UNKNOWN, tf.float32)
    exposure = tf.reduce_sum((-tf.reduce_mean(logp, -1) - tf.math.log(float(len(known)))) * unknown) / tf.maximum(tf.reduce_sum(unknown), 1.)
    return intent + .4 * bio + pointer + .5 * hazards + .5 * supported + .1 * exposure


def kl(a, b):
    p = tf.nn.softmax(a)
    return tf.reduce_sum(p * (tf.nn.log_softmax(a) - tf.nn.log_softmax(b)), -1)


def predict(model, x, g, batch=256):
    out = defaultdict(list)
    for s in range(0, len(x), batch):
        for key, value in model(x[s:s + batch], g[s:s + batch], False).items():
            out[key].append(value.numpy())
    return {k: np.concatenate(v) for k, v in out.items()}


def score(rows, output):
    m = measure(rows, proposals(rows, output), threshold=.05, risk_limit=.7, support_min=.3)
    return .35 * m['macro_f1'] + .45 * m['correct_supported_coverage'] + .2 * m['unknown_rejection'], m


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--name', default='student')
    parser.add_argument('--seed', type=int, default=20261106)
    parser.add_argument('--epochs', type=int, default=14)
    parser.add_argument('--steps', type=int, default=400)
    parser.add_argument('--batch', type=int, default=64)
    parser.add_argument('--learning-rate', type=float, default=.0004)
    a = parser.parse_args()
    out = ROOT / a.name
    out.mkdir(exist_ok=True)
    if (out / 'best.npz').exists():
        raise SystemExit('Keep earlier weights; pick a new --name.')
    tf.random.set_seed(a.seed)
    rng = np.random.default_rng(a.seed)
    vocab = vocabulary()
    training = read('train')
    dev = [r for r in read('validation') if r['fold'] == 'development']
    x, g, y, z, b, r = encode(training, vocab)
    vx, vg, *_ = encode(dev, vocab)
    model = Student(max(vocab.values()) + 1)
    from_v6(model, V6 / 'student-v6/best.npz', len(json.loads((V6 / 'vocabulary.json').read_text())) + 3)
    total = a.epochs * a.steps
    schedule = tf.keras.optimizers.schedules.CosineDecay(a.learning_rate * .1, total, alpha=.05, warmup_target=a.learning_rate, warmup_steps=total // 20)
    optimizer = tf.keras.optimizers.AdamW(schedule, weight_decay=.0001)
    ema = [tf.Variable(v.numpy(), trainable=False) for v in model.trainable_variables]
    steps = tf.Variable(0., trainable=False)

    @tf.function
    def step(tokens_, grams_, labels, bio, bounds, risk):
        pair = lambda v: tf.concat([v, v], 0)  # noqa: E731
        with tf.GradientTape() as tape:
            output = model(pair(tokens_), pair(grams_), True)
            n = tf.shape(tokens_)[0]
            first = {k: v[:n] for k, v in output.items()}
            second = {k: v[n:] for k, v in output.items()}
            supervised = loss(output, pair(labels), pair(bio), pair(bounds), pair(risk), pair(tokens_))
            agreement = tf.reduce_mean(kl(first['intent'], second['intent']) + kl(second['intent'], first['intent'])) / 2
            objective = supervised + .2 * agreement
        gradient = tape.gradient(objective, model.trainable_variables)
        gradient, _ = tf.clip_by_global_norm(gradient, 1.)
        optimizer.apply_gradients(zip(gradient, model.trainable_variables))
        steps.assign_add(1.)
        decay = tf.minimum(.998, (steps + 1) / (steps + 10))
        for average, variable in zip(ema, model.trainable_variables):
            average.assign(decay * average + (1 - decay) * variable)
        return objective

    sample = sampler(training, rng)
    history, best, best_epoch, start = [], -1., 0, time.monotonic()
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
            objectives.append(float(step(tok, grm, y[idx], z[idx], b[idx], r[idx])))
        current = [v.numpy() for v in model.trainable_variables]
        for v, average in zip(model.trainable_variables, ema):
            v.assign(average)
        s, m = score(dev, predict(model, vx, vg))
        record = {'epoch': epoch + 1, 'loss': float(np.mean(objectives)), 'score': s, 'macro_f1': m['macro_f1'],
                  'command_exact': m['whole_command_exact_match'], 'known_correct_coverage': m['correct_supported_coverage'],
                  'unknown_rejection': m['unknown_rejection'], 'accepted_precision': m['accepted_command_precision'],
                  'seconds': round(time.monotonic() - start)}
        history.append(record)
        print(json.dumps(record), flush=True)
        if s > best + .001:
            best, best_epoch = s, epoch + 1
            save(model, out / 'best.npz')
        for v, value in zip(model.trainable_variables, current):
            v.assign(value)
        (out / 'history.json').write_text(json.dumps(history, indent=2) + '\n')
        if epoch + 1 - best_epoch >= 4:
            break
    load(model, out / 'best.npz')
    report = export(model, out / 'model.tflite')
    (out / 'training.json').write_text(json.dumps({'arguments': vars(a), 'best_epoch': best_epoch, 'epochs_run': len(history),
                                                    'training_examples': len(training), 'seconds': round(time.monotonic() - start),
                                                    'export': report, 'initialised_from': 'v6 student-v6',
                                                    'selection': 'development fold only', 'calibration_used': False,
                                                    'test_used': False}, indent=2) + '\n')
    print('TRAINING_DONE', json.dumps(report), flush=True)
