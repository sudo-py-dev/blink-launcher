"""Export compatibility gate. Random weights are NEVER deployment artifacts."""
import json
import os
from pathlib import Path
os.environ.setdefault('TF_NUM_INTRAOP_THREADS', '2')
os.environ.setdefault('TF_NUM_INTEROP_THREADS', '1')
import numpy as np
import tensorflow as tf

class Encoder(tf.Module):
    def __init__(self, vocab=8000, width=192, layers=4, length=64):
        super().__init__()
        self.width, self.length = width, length
        def weight(shape):
            return tf.Variable(tf.random.normal(shape, stddev=.02))
        self.embedding = weight([vocab, width])
        self.position = weight([length, width])
        self.blocks = [dict(q=weight([width, width]), k=weight([width, width]),
                            v=weight([width, width]), o=weight([width, width]),
                            f=weight([width, width*4]), g=weight([width*4, width]))
                       for _ in range(layers)]
        self.intent = weight([width, 9])
        self.entities = weight([width, 13])

    def norm(self, x):
        mean = tf.reduce_mean(x, -1, keepdims=True)
        return (x-mean)*tf.math.rsqrt(tf.reduce_mean(tf.square(x-mean), -1, keepdims=True)+1e-5)

    @tf.function(input_signature=[tf.TensorSpec([None, 64], tf.int32, name='tokens')])
    def __call__(self, tokens):
        x = tf.gather(self.embedding, tokens) + self.position
        mask = tf.cast(tokens != 0, tf.float32)
        for b in self.blocks:
            def heads(w):
                return tf.transpose(tf.reshape(x @ w, [-1, 64, 3, self.width//3]), [0, 2, 1, 3])
            q, k, v = heads(b['q']), heads(b['k']), heads(b['v'])
            a = tf.nn.softmax(tf.matmul(q, k, transpose_b=True)/(self.width//3)**.5 + (1-mask[:,None,None,:])*-10000)
            y = tf.reshape(tf.transpose(a @ v, [0,2,1,3]), [-1,64,self.width])
            x = self.norm(x + y @ b['o'])
            x = self.norm(x + tf.nn.relu(x @ b['f']) @ b['g'])
        pooled = tf.reduce_sum(x*mask[:,:,None], 1)/tf.maximum(tf.reduce_sum(mask,1,keepdims=True),1.)
        return {'intent': pooled @ self.intent, 'slots': x @ self.entities}


def export(model, target):
    # A fresh inference trace avoids GradientTape's captured intermediate outputs.
    inference = tf.function(model.__call__.python_function, input_signature=[tf.TensorSpec([None,64],tf.int32,name='tokens')])
    concrete = inference.get_concrete_function()
    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2
    frozen = convert_variables_to_constants_v2(concrete)
    converter = tf.lite.TFLiteConverter.from_concrete_functions([frozen])
    converter.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS]
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    data = converter.convert()
    Path(target).write_bytes(data)
    interpreter = tf.lite.Interpreter(model_content=data, num_threads=2)
    interpreter.allocate_tensors()
    sample = np.array([[2,3,4]+[0]*61], dtype=np.int32)
    interpreter.set_tensor(interpreter.get_input_details()[0]['index'], sample)
    interpreter.invoke()
    outputs = [interpreter.get_tensor(d['index']) for d in interpreter.get_output_details()]
    assert len(outputs) == 2
    assert sorted(o.shape[-1] for o in outputs) == [9,13]
    assert all(np.isfinite(o).all() for o in outputs)
    ops = sorted({o['op_name'] for o in interpreter._get_ops_details()})
    assert not any(o.startswith('Flex') or o == 'CUSTOM' for o in ops), ops
    assert len(data) <= 10_000_000
    quantized_tensors = sum(d['dtype'] == np.int8 for d in interpreter.get_tensor_details())
    assert quantized_tensors > 0, 'Optimization did not produce any int8 tensors'
    expected = model(sample)
    errors = [float(np.max(np.abs(o - expected['intent' if o.ndim == 2 else 'slots'].numpy()))) for o in outputs]
    return {'int8_tensor_count': quantized_tensors, 'smoke_max_abs_logit_error': max(errors), 'bytes':len(data), 'ops':ops, 'parameters':sum(int(tf.size(v)) for v in model.trainable_variables),
            'tensorflow':tf.__version__, 'trained':False, 'android_verified':False}

if __name__ == '__main__':
    tf.random.set_seed(20261106)
    output = Path('/tmp/blink-nlu-smoke'); output.mkdir(exist_ok=True)
    report = export(Encoder(), output/'random-smoke.tflite')
    (output/'report.json').write_text(json.dumps(report, indent=2)+'\n')
    print(json.dumps(report, indent=2))
