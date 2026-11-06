"""Trainable pre-norm transformer, joint intent/BIO heads, builtin-only LiteRT export."""
import os
os.environ.setdefault('TF_NUM_INTRAOP_THREADS','3');os.environ.setdefault('TF_NUM_INTEROP_THREADS','1')
import numpy as np
import tensorflow as tf
from pathlib import Path
from corpus import LENGTH
class Encoder(tf.Module):
    def __init__(self,vocab,width=128,layers=3,heads=4):
        super().__init__();self.width=width;self.heads=heads
        def w(shape):return tf.Variable(tf.random.normal(shape,stddev=.02))
        def z(n):return tf.Variable(tf.zeros([n]))
        def norm():return [tf.Variable(tf.ones([width])),z(width)]
        self.embedding=w([vocab,width]);self.position=w([LENGTH,width]);self.blocks=[]
        for _ in range(layers):
            self.blocks.append({'q':w([width,width]),'k':w([width,width]),'v':w([width,width]),'o':w([width,width]),'f':w([width,width*4]),'g':w([width*4,width]),'fb':z(width*4),'gb':z(width),'n1':norm(),'n2':norm()})
        self.last_norm=norm();self.intent=w([width*2,9]);self.ib=z(9);self.slot=w([width,13]);self.sb=z(13)
    def norm(self,x,weights):
        mean=tf.reduce_mean(x,-1,keepdims=True);var=tf.reduce_mean(tf.square(x-mean),-1,keepdims=True)
        return (x-mean)*tf.math.rsqrt(var+1e-5)*weights[0]+weights[1]
    def __call__(self,tokens,training=False):
        mask=tf.cast(tokens!=0,tf.float32);x=tf.gather(self.embedding,tokens)+self.position
        def drop(x):return tf.nn.dropout(x,rate=.12) if training else x
        x=drop(x)
        for b in self.blocks:
            h=self.norm(x,b['n1'])
            def heads(w):return tf.transpose(tf.reshape(h@w,[-1,LENGTH,self.heads,self.width//self.heads]),[0,2,1,3])
            q,k,v=heads(b['q']),heads(b['k']),heads(b['v'])
            a=tf.nn.softmax(tf.matmul(q,k,transpose_b=True)/(self.width//self.heads)**.5+(1-mask[:,None,None,:])*-10000.)
            y=tf.reshape(tf.transpose(drop(a)@v,[0,2,1,3]),[-1,LENGTH,self.width])
            x=x+drop(y@b['o']);h=self.norm(x,b['n2'])
            x=x+drop(drop(tf.nn.relu(h@b['f']+b['fb']))@b['g']+b['gb'])
        x=self.norm(x,self.last_norm)
        pooled=tf.reduce_sum(x*mask[:,:,None],1)/tf.maximum(tf.reduce_sum(mask,1,keepdims=True),1.)
        return {'intent':tf.concat([x[:,0],pooled],-1)@self.intent+self.ib,'slots':x@self.slot+self.sb}

def export(model,path):
    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2
    trace=tf.function(lambda tokens:model(tokens,False),input_signature=[tf.TensorSpec([None,LENGTH],tf.int32,name='tokens')]).get_concrete_function()
    frozen=convert_variables_to_constants_v2(trace)
    converter=tf.lite.TFLiteConverter.from_concrete_functions([frozen]);converter.optimizations=[tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_ops=[tf.lite.OpsSet.TFLITE_BUILTINS]
    data=converter.convert();Path(path).write_bytes(data)
    i=tf.lite.Interpreter(model_content=data,num_threads=3);i.allocate_tensors()
    a=np.array([[2,3,4]+[0]*(LENGTH-3)],np.int32);i.set_tensor(i.get_input_details()[0]['index'],a);i.invoke()
    outputs=[i.get_tensor(d['index']) for d in i.get_output_details()]
    assert len(outputs)==2 and sorted(o.shape[-1] for o in outputs)==[9,13]
    assert all(np.isfinite(o).all() for o in outputs)
    ops=sorted({o['op_name'] for o in i._get_ops_details()});assert not any(o=='CUSTOM' or o.startswith('Flex') for o in ops)
    n=sum(d['dtype']==np.int8 for d in i.get_tensor_details());assert n>0
    assert len(data)<10_000_000
    return {'bytes':len(data),'parameters':sum(int(tf.size(v)) for v in model.trainable_variables),'ops':ops,'int8_tensor_count':n,'tensorflow':tf.__version__,'android_verified':False}
if __name__=='__main__':
    tf.random.set_seed(20261107)
    print(export(Encoder(8000),'/tmp/blink-nlu-v2-random-smoke.tflite'))
