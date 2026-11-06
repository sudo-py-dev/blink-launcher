import json
from collections import Counter,defaultdict
import numpy as np
import tensorflow as tf
from common import ROOT,INTENTS,RISKS,LENGTH,read,encode,tokens
from decisions import proposals,measure

def vocabulary():
    path=ROOT/'vocabulary.json'
    if path.exists():return json.loads(path.read_text())
    previous=json.loads((ROOT.parent/'v2/run6/vocabulary.json').read_text());v=dict(previous)
    counts=Counter(w for r in read('train') for w,_,_ in tokens(r['text']))
    for word,n in sorted(counts.items(),key=lambda t:(-t[1],t[0])):
        if word not in v and len(v)<7997 and n>=2:v[word]=len(v)+3
    path.write_text(json.dumps(v,ensure_ascii=False,sort_keys=True)+'\n');return v

def validation_rows(kind='development'):
    allrows=read('validation');idx=np.array(json.loads((ROOT/'data/validation-partition.json').read_text())['indices'][kind],np.int32)
    return [allrows[i] for i in idx],idx

def sampler(rows,rng):
    groups=defaultdict(list)
    for i,r in enumerate(rows):groups[(r['intent'],r['language'],r['risks'][0] if r['risks'] else '')].append(i)
    keys=list(groups);prob=[]
    for intent,lang,risk in keys:
        languages={l for label,l,rr in keys if label==intent and rr==risk}
        language_weight=(2 if lang=='he' else 1.5 if lang=='en' else 1)
        normalization=sum(2 if l=='he' else 1.5 if l=='en' else 1 for l in languages)
        prob.append((4/5 if intent=='unknown' else 1)*language_weight/normalization)
    prob=np.array(prob);prob/=prob.sum()
    def sample(n):
        chosen=rng.choice(len(keys),size=n,p=prob);return np.array([rng.choice(groups[keys[k]]) for k in chosen])
    return sample

def loss(output,y,z,bounds,risk,x):
    intent=tf.reduce_mean(tf.nn.softmax_cross_entropy_with_logits(labels=tf.one_hot(y,9)*.98+.02/9,logits=output['intent']))
    mask=tf.cast(x!=0,tf.float32)*tf.cast(tf.range(LENGTH)[None,:]>0,tf.float32)
    weights=mask*tf.where(z==0,.3,1.)
    bio=tf.nn.sparse_softmax_cross_entropy_with_logits(labels=z,logits=output['slots']);bio=tf.reduce_sum(bio*weights)/tf.maximum(tf.reduce_sum(weights),1.)
    pointer=tf.nn.sparse_softmax_cross_entropy_with_logits(labels=bounds,logits=output['boundaries'])
    pointer_weight=tf.where(bounds==0,.15,1.);pointer=tf.reduce_sum(pointer*pointer_weight)/tf.reduce_sum(pointer_weight)
    hazards=tf.reduce_mean(tf.nn.weighted_cross_entropy_with_logits(labels=risk,logits=output['risks'],pos_weight=4.))
    supported=tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=tf.cast(y!=8,tf.float32)[:,None],logits=output['support']))
    # Outlier exposure flattens supported-class predictions on unsafe inputs.
    logp=tf.nn.log_softmax(output['intent'][:,:8]);unknown=tf.cast(y==8,tf.float32)
    exposure=tf.reduce_sum((-tf.reduce_mean(logp,-1)-tf.math.log(8.))*unknown)/tf.maximum(tf.reduce_sum(unknown),1.)
    total=intent+.4*bio+pointer+.5*hazards+.5*supported+.1*exposure
    return total

def cached(split):
    meta=ROOT/'work'/f'{split}-features.json';assert meta.exists(),'Feature cache not complete'
    features=np.load(ROOT/'work'/f'{split}-features.npy',mmap_mode='r');pooled=np.load(ROOT/'work'/f'{split}-pooled.npy',mmap_mode='r')
    return features,pooled

def float_predict(model,x,features=None,pooled=None,indices=None,batch=32):
    out=defaultdict(list)
    for start in range(0,len(x),batch):
        if features is None:r=model(x[start:start+batch],False)
        else:
            idx=indices[start:start+batch] if indices is not None else np.arange(start,min(start+batch,len(x)))
            r=model(x[start:start+batch],np.asarray(features[idx],np.float32),np.asarray(pooled[idx],np.float32),False)
        for k,v in r.items():out[k].append(v.numpy())
    return {k:np.concatenate(v) for k,v in out.items()}

def development_score(rows,output):
    p=proposals(rows,output);m=measure(rows,p,threshold=.05,risk_limit=.7,support_min=.3)
    return .35*m['macro_f1']+.45*m['correct_supported_coverage']+.2*m['unknown_rejection'],m
