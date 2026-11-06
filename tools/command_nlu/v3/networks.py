"""Multitask teacher heads and compact student with explicit risks and span pointers."""
import os
os.environ.setdefault('TF_NUM_INTRAOP_THREADS','3');os.environ.setdefault('TF_NUM_INTEROP_THREADS','1')
import numpy as np
import tensorflow as tf
from pathlib import Path
from common import ROOT,LENGTH
from model import Encoder as Core

def w(shape):return tf.Variable(tf.random.normal(shape,stddev=.02))
def z(n):return tf.Variable(tf.zeros([n]))
def dense(x,weight,bias):return x@weight+bias
class Teacher(tf.Module):
    def __init__(self,vocab):
        super().__init__();self.word=w([vocab,128]);self.position=w([LENGTH,16]);self.global_w=w([896,256]);self.global_b=z(256)
        self.local_w=w([784,128]);self.local_b=z(128)
        self.intent=w([256,9]);self.ib=z(9);self.risk=w([256,5]);self.rb=z(5);self.support=w([256,1]);self.ub=z(1)
        self.bio=w([128,13]);self.bb=z(13);self.pointer=w([128,12]);self.pb=z(12)
    def __call__(self,tokens,features,pooled,training=False,include_features=False):
        word=tf.gather(self.word,tokens);mask=tf.cast(tokens!=0,tf.float32)
        mean=tf.reduce_sum(word*mask[:,:,None],1)/tf.maximum(tf.reduce_sum(mask,1,keepdims=True),1.)
        h=tf.nn.relu(dense(tf.concat([pooled,mean],-1),self.global_w,self.global_b))
        if training:h=tf.nn.dropout(h,rate=.15)
        n=tf.shape(tokens)[0]
        local=tf.nn.relu(dense(tf.concat([features,word,tf.broadcast_to(self.position,[n,LENGTH,16]),tf.broadcast_to(h[:,None,:],[n,LENGTH,256])],-1),self.local_w,self.local_b))
        if training:local=tf.nn.dropout(local,rate=.1)
        pointers=tf.reshape(dense(local,self.pointer,self.pb),[-1,LENGTH,6,2]);pointers=tf.transpose(pointers,[0,2,3,1])+(1-mask[:,None,None,:])*-10000.
        result={'intent':dense(h,self.intent,self.ib),'risks':dense(h,self.risk,self.rb),'support':dense(h,self.support,self.ub),'slots':dense(local,self.bio,self.bb),'boundaries':pointers}
        if include_features:result['features']=local
        return result
class Student(tf.Module):
    def __init__(self,vocab):
        super().__init__();self.core=Core(vocab);self.risk=w([256,5]);self.rb=z(5);self.support=w([256,1]);self.ub=z(1);self.pointer=w([128,12]);self.pb=z(12)
    def __call__(self,tokens,training=False,include_features=False):
        c=self.core;mask=tf.cast(tokens!=0,tf.float32);x=tf.gather(c.embedding,tokens)+c.position
        def drop(x):return tf.nn.dropout(x,rate=.12) if training else x
        x=drop(x)
        for b in c.blocks:
            h=c.norm(x,b['n1'])
            def heads(weight):return tf.transpose(tf.reshape(h@weight,[-1,LENGTH,4,32]),[0,2,1,3])
            q,k,v=heads(b['q']),heads(b['k']),heads(b['v']);attention=tf.nn.softmax(tf.matmul(q,k,transpose_b=True)/32**.5+(1-mask[:,None,None,:])*-10000.)
            y=tf.reshape(tf.transpose(drop(attention)@v,[0,2,1,3]),[-1,LENGTH,128]);x=x+drop(y@b['o']);h=c.norm(x,b['n2']);x=x+drop(drop(tf.nn.relu(h@b['f']+b['fb']))@b['g']+b['gb'])
        x=c.norm(x,c.last_norm);mean=tf.reduce_sum(x*mask[:,:,None],1)/tf.maximum(tf.reduce_sum(mask,1,keepdims=True),1.);h=tf.concat([x[:,0],mean],-1)
        pointer=tf.transpose(tf.reshape(dense(x,self.pointer,self.pb),[-1,LENGTH,6,2]),[0,2,3,1])+(1-mask[:,None,None,:])*-10000.
        result={'intent':dense(h,c.intent,c.ib),'slots':dense(x,c.slot,c.sb),'risks':dense(h,self.risk,self.rb),'support':dense(h,self.support,self.ub),'boundaries':pointer}
        if include_features:result['features']=x
        return result

def initialise_core(student,old_path):
    import json
    parent=Path(old_path);vocab=json.loads((parent/'vocabulary.json').read_text());old=Core(len(vocab)+3);values=np.load(parent/'best-weights.npz')
    for i,variable in enumerate(old.trainable_variables):variable.assign(values[f'arr_{i}'])
    for new,source in zip(student.core.trainable_variables,old.trainable_variables):
        if new is student.core.embedding:
            a=new.numpy();a[:source.shape[0]]=source.numpy();new.assign(a)
        else:new.assign(source)

def save_weights(model,path):np.savez(path,*[v.numpy() for v in model.trainable_variables])
def load_weights(model,path):
    weights=np.load(path);assert len(weights.files)==len(model.trainable_variables)
    for i,v in enumerate(model.trainable_variables):v.assign(weights[f'arr_{i}'])
def export(model,path):
    from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2
    function=tf.function(lambda tokens:model(tokens,False),input_signature=[tf.TensorSpec([None,LENGTH],tf.int32,name='tokens')]).get_concrete_function()
    frozen=convert_variables_to_constants_v2(function);converter=tf.lite.TFLiteConverter.from_concrete_functions([frozen]);converter.optimizations=[tf.lite.Optimize.DEFAULT];converter.target_spec.supported_ops=[tf.lite.OpsSet.TFLITE_BUILTINS]
    data=converter.convert();Path(path).write_bytes(data);i=tf.lite.Interpreter(model_content=data,num_threads=3);i.allocate_tensors();a=np.array([[2,3,4]+[0]*(LENGTH-3)],np.int32);i.set_tensor(i.get_input_details()[0]['index'],a);i.invoke()
    outputs=[i.get_tensor(d['index']) for d in i.get_output_details()];assert len(outputs)==5 and all(np.isfinite(v).all() for v in outputs)
    assert sorted([tuple(v.shape[1:]) for v in outputs])==sorted([(9,),(5,),(1,),(LENGTH,13),(6,2,LENGTH)])
    ops=sorted({o['op_name'] for o in i._get_ops_details()});assert not any(o=='CUSTOM' or o.startswith('Flex') for o in ops)
    count=sum(d['dtype']==np.int8 for d in i.get_tensor_details());assert count>0 and len(data)<10_000_000
    return {'bytes':len(data),'parameters':sum(int(tf.size(v)) for v in model.trainable_variables),'int8_tensor_count':count,'ops':ops,'android_verified':False}
if __name__=='__main__':
    tf.random.set_seed(20261112);print(export(Student(8000),'/tmp/blink-nlu-v3-random-smoke.tflite'))
