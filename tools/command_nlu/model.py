"""The phone model: a 3-block pre-norm transformer over word ids plus hashed character n-gram
embeddings, with heads for the 28 intents, entity slots (BIO + span pointers), 5 risks and a
supportedness score. Two int32 inputs, builtin LiteRT ops only, int8 dynamic-range weights."""
import os

os.environ.setdefault('TF_NUM_INTRAOP_THREADS', '6')
os.environ.setdefault('TF_NUM_INTEROP_THREADS', '2')
import numpy as np  # noqa: E402
import tensorflow as tf  # noqa: E402
from pathlib import Path  # noqa: E402

from common import LENGTH, INTENTS, KINDS, SLOTS, RISKS, GRAM_BUCKETS, GRAMS_PER_TOKEN  # noqa: E402

WIDTH, HEADS, LAYERS = 128, 4, 3


def w(shape, scale=.02):
    return tf.Variable(tf.random.normal(shape, stddev=scale))


def z(n):
    return tf.Variable(tf.zeros([n]))


class Student(tf.Module):
    def __init__(self, vocab):
        super().__init__()
        self.embedding = w([vocab, WIDTH])
        self.grams = w([GRAM_BUCKETS, WIDTH], .01)
        self.position = w([LENGTH, WIDTH])
        self.blocks = []
        for _ in range(LAYERS):
            self.blocks.append({'q': w([WIDTH, WIDTH]), 'k': w([WIDTH, WIDTH]), 'v': w([WIDTH, WIDTH]), 'o': w([WIDTH, WIDTH]),
                                'f': w([WIDTH, WIDTH * 4]), 'g': w([WIDTH * 4, WIDTH]), 'fb': z(WIDTH * 4), 'gb': z(WIDTH),
                                'n1': [tf.Variable(tf.ones([WIDTH])), z(WIDTH)], 'n2': [tf.Variable(tf.ones([WIDTH])), z(WIDTH)]})
        self.last_norm = [tf.Variable(tf.ones([WIDTH])), z(WIDTH)]
        self.intent, self.ib = w([WIDTH * 2, len(INTENTS)]), z(len(INTENTS))
        self.slot, self.sb = w([WIDTH, len(SLOTS)]), z(len(SLOTS))
        self.risk, self.rb = w([WIDTH * 2, len(RISKS)]), z(len(RISKS))
        self.support, self.ub = w([WIDTH * 2, 1]), z(1)
        self.pointer, self.pb = w([WIDTH, len(KINDS) * 2]), z(len(KINDS) * 2)

    @staticmethod
    def norm(x, weights):
        mean = tf.reduce_mean(x, -1, keepdims=True)
        var = tf.reduce_mean(tf.square(x - mean), -1, keepdims=True)
        return (x - mean) * tf.math.rsqrt(var + 1e-5) * weights[0] + weights[1]

    def __call__(self, tokens, grams, training=False, rate=.12):
        mask = tf.cast(tokens != 0, tf.float32)
        gram_mask = tf.cast(grams > 0, tf.float32)
        # Mean of a token's n-gram vectors: spelling variants and unseen words still share most of them.
        gram_vectors = tf.reduce_sum(tf.gather(self.grams, grams) * gram_mask[..., None], 2)
        gram_vectors /= tf.maximum(tf.reduce_sum(gram_mask, 2, keepdims=True), 1.)
        x = tf.gather(self.embedding, tokens) + gram_vectors + self.position

        def drop(v):
            return tf.nn.dropout(v, rate=rate) if training else v

        x = drop(x)
        for b in self.blocks:
            h = self.norm(x, b['n1'])

            def heads(weight):
                return tf.transpose(tf.reshape(h @ weight, [-1, LENGTH, HEADS, WIDTH // HEADS]), [0, 2, 1, 3])

            q, k, v = heads(b['q']), heads(b['k']), heads(b['v'])
            attention = tf.nn.softmax(tf.matmul(q, k, transpose_b=True) / (WIDTH // HEADS) ** .5 + (1 - mask[:, None, None, :]) * -10000.)
            y = tf.reshape(tf.transpose(drop(attention) @ v, [0, 2, 1, 3]), [-1, LENGTH, WIDTH])
            x = x + drop(y @ b['o'])
            h = self.norm(x, b['n2'])
            x = x + drop(drop(tf.nn.relu(h @ b['f'] + b['fb'])) @ b['g'] + b['gb'])
        x = self.norm(x, self.last_norm)
        mean = tf.reduce_sum(x * mask[:, :, None], 1) / tf.maximum(tf.reduce_sum(mask, 1, keepdims=True), 1.)
        pooled = tf.concat([x[:, 0], mean], -1)
        pointer = tf.transpose(tf.reshape(x @ self.pointer + self.pb, [-1, LENGTH, len(KINDS), 2]), [0, 2, 3, 1])
        pointer += (1 - mask[:, None, None, :]) * -10000.
        return {'intent': pooled @ self.intent + self.ib, 'slots': x @ self.slot + self.sb, 'risks': pooled @ self.risk + self.rb,
                'support': pooled @ self.support + self.ub, 'boundaries': pointer}


def save(model, path):
    np.savez(path, *[v.numpy() for v in model.trainable_variables])


def load(model, path):
    weights = np.load(path)
    assert len(weights.files) == len(model.trainable_variables)
    for i, v in enumerate(model.trainable_variables):
        v.assign(weights[f'arr_{i}'])


def export(model, path):
    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2
    function = tf.function(lambda tokens, grams: model(tokens, grams, False), input_signature=[
        tf.TensorSpec([None, LENGTH], tf.int32, name='tokens'),
        tf.TensorSpec([None, LENGTH, GRAMS_PER_TOKEN], tf.int32, name='grams')]).get_concrete_function()
    frozen = convert_variables_to_constants_v2(function)
    converter = tf.lite.TFLiteConverter.from_concrete_functions([frozen])
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS]
    data = converter.convert()
    Path(path).write_bytes(data)
    i = tf.lite.Interpreter(model_content=data, num_threads=3)
    i.allocate_tensors()
    ops = sorted({o['op_name'] for o in i._get_ops_details()})
    assert not any(o == 'CUSTOM' or o.startswith('Flex') for o in ops)
    shapes = sorted(tuple(d['shape'][1:]) for d in i.get_output_details())
    assert shapes == sorted([(len(INTENTS),), (len(RISKS),), (1,), (LENGTH, len(SLOTS)), (len(KINDS), 2, LENGTH)]), shapes
    assert len(data) < 10_000_000
    return {'bytes': len(data), 'parameters': int(sum(int(tf.size(v)) for v in model.trainable_variables)), 'ops': ops,
            'inputs': [(d['name'], [int(s) for s in d['shape']]) for d in i.get_input_details()]}
