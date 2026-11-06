"""Small actual training experiment; output is quarantined from Android assets."""
import json
import random
import time
from collections import Counter
from pathlib import Path
import numpy as np
import tensorflow as tf
from dataset import INTENTS, SLOTS, tokens
from smoke import Encoder, export

ROOT=Path(__file__).parent
OUT=ROOT/'experiment'

def read(split):
    return [json.loads(line) for line in (ROOT/'data'/(split+'.jsonl')).read_text().splitlines()]

def encode(rows, vocab):
    x=np.zeros((len(rows),64),np.int32); y=np.zeros(len(rows),np.int32); z=np.zeros_like(x)
    for i,r in enumerate(rows):
        ts=tokens(r['text'])
        if len(ts)>64: raise ValueError('Truncation would lose spans')
        y[i]=INTENTS.index(r['intent'])
        for j,(word,a,b) in enumerate(ts):
            x[i,j]=vocab.get(word,1)
            for span in r['spans']:
                if a>=span['start'] and b<=span['end']:
                    z[i,j]=SLOTS.index(('B-' if a==span['start'] else 'I-')+span['label'])
    return x,y,z

def softmax(x,t=1.):
    x=x/t; x=x-x.max(-1,keepdims=True); e=np.exp(x);return e/e.sum(-1,keepdims=True)

def spans_from_tags(row, tags):
    found=[];current=None
    for (_,a,b),tag in zip(tokens(row['text']),tags):
        label=SLOTS[int(tag)]
        if label=='O': current=None;continue
        bio,kind=label.split('-',1)
        if bio=='I' and current is not None and current[0]==kind:
            current[2]=b
        else:
            current=[kind,a,b];found.append(current)
    return {tuple(s) for s in found}

def metrics(rows, logits, slots, temperature, threshold):
    probabilities=softmax(logits,temperature)
    predicted=probabilities.argmax(-1);confidence=probabilities.max(-1)
    predicted[confidence<threshold]=8
    gold=np.array([INTENTS.index(r['intent']) for r in rows])
    tags=slots.argmax(-1)
    per={}; fs=[]
    for i,label in enumerate(INTENTS):
        tp=int(((gold==i)&(predicted==i)).sum()); fp=int(((gold!=i)&(predicted==i)).sum());fn=int(((gold==i)&(predicted!=i)).sum())
        p=tp/max(tp+fp,1);r=tp/max(tp+fn,1);f=2*p*r/max(p+r,1e-12)
        per[label]={'precision':p,'recall':r,'f1':f,'support':int((gold==i).sum())};fs.append(f)
    tp=fp=fn=exact=0
    for i,r in enumerate(rows):
        actual={(s['label'],s['start'],s['end']) for s in r['spans']}
        extracted=spans_from_tags(r,tags[i]) if predicted[i]!=8 else set()
        tp+=len(actual&extracted);fp+=len(extracted-actual);fn+=len(actual-extracted)
        exact+=int(predicted[i]==gold[i] and actual==extracted)
    languages={}
    for lang in ['en','he','mixed']:
        idx=[i for i,r in enumerate(rows) if r['language']==lang]
        if idx:
            f=[]
            for c in range(9):
                a=sum(gold[i]==c and predicted[i]==c for i in idx)
                b=sum(predicted[i]==c for i in idx);d=sum(gold[i]==c for i in idx)
                f.append(2*a/max(b+d,1))
            languages[lang]={'macro_f1':sum(f)/9,'count':len(idx)}
    return {'macro_f1':sum(fs)/9,'per_intent':per,'per_language':languages,
            'entity_span_f1':2*tp/max(2*tp+fp+fn,1),'whole_command_exact_match':exact/len(rows),
            'unknown_rejection':float((predicted[gold==8]==8).mean()) if (gold==8).any() else None,
            'false_action_rate_on_unknown':float((predicted[gold==8]!=8).mean()) if (gold==8).any() else None,
            'count':len(rows)}

if __name__=='__main__':
    random.seed(20261106);np.random.seed(20261106);tf.random.set_seed(20261106)
    tf.config.threading.set_intra_op_parallelism_threads(2)
    tf.config.threading.set_inter_op_parallelism_threads(1)
    OUT.mkdir(exist_ok=True)
    training,validation=read('train'),read('validation')
    counts=Counter(w for r in training for w,_,_ in tokens(r['text']))
    vocab={w:i+2 for i,(w,_) in enumerate(sorted(counts.items(), key=lambda t:(-t[1],t[0])))}
    x,y,z=encode(training,vocab);vx,vy,vz=encode(validation,vocab)
    model=Encoder(vocab=max(len(vocab)+2,32),width=96,layers=2)
    optimizer=tf.optimizers.Adam(learning_rate=.0005)
    @tf.function
    def step(a,b,c):
        with tf.GradientTape() as tape:
            result=model(a)
            mask=tf.cast(a!=0,tf.float32)
            il=tf.nn.sparse_softmax_cross_entropy_with_logits(labels=b,logits=result['intent'])
            sl=tf.nn.sparse_softmax_cross_entropy_with_logits(labels=c,logits=result['slots'])
            loss=tf.reduce_mean(il)+tf.reduce_sum(sl*mask)/tf.reduce_sum(mask)
        optimizer.apply_gradients(zip(tape.gradient(loss,model.trainable_variables),model.trainable_variables))
        return loss
    history=[];start=time.monotonic()
    for epoch in range(12):
        order=np.random.permutation(len(x));losses=[]
        for start_idx in range(0,len(x),16):
            ids=order[start_idx:start_idx+16]
            a=x[ids].copy();a[(np.random.rand(*a.shape)<.08)&(a!=0)]=1
            losses.append(float(step(a,y[ids],z[ids])))
        history.append(float(np.mean(losses)));print('epoch',epoch+1,'loss',history[-1],flush=True)
    checkpoint=tf.train.Checkpoint(model=model)
    checkpoint.write(str(OUT/'checkpoint'))
    export_report=export(model,OUT/'pilot.tflite');export_report['trained']=True
    # Calibration uses quantized validation inference; test data is read only AFTER selection.
    interpreter=tf.lite.Interpreter(model_path=str(OUT/'pilot.tflite'),num_threads=2);interpreter.allocate_tensors()
    def infer(a):
        intents=[];slots=[]
        for row in a:
            interpreter.set_tensor(interpreter.get_input_details()[0]['index'],row[None]);interpreter.invoke()
            outputs=[interpreter.get_tensor(d['index']) for d in interpreter.get_output_details()]
            intents.append(next(o[0] for o in outputs if o.ndim==2));slots.append(next(o[0] for o in outputs if o.ndim==3))
        return np.array(intents),np.array(slots)
    vi,vs=infer(vx)
    candidates=[.5,.75,1.,1.5,2.,3.,5.]
    temperature=min(candidates,key=lambda t:float(-np.log(softmax(vi,t)[np.arange(len(vy)),vy]+1e-12).mean()))
    # Conservative: no accepted unknown validation example. This tiny set cannot prove safety.
    threshold=1.01
    for t in np.linspace(.5,1.,51):
        p=softmax(vi,temperature);pred=p.argmax(-1);conf=p.max(-1)
        if not np.any((vy==8)&(pred!=8)&(conf>=t)):
            threshold=float(t);break
    test=read('test');tx,ty,tz=encode(test,vocab);ti,ts=infer(tx)
    report={'deployment_approved':False,'synthetic_only':True,'human_reviewed':False,
            'architecture':{'layers':2,'width':96,'heads':3,'length':64,'vocab':len(vocab)+2},
            'export':export_report,'training_seconds':time.monotonic()-start,'loss_history':history,
            'temperature':temperature,'threshold':threshold,
            'validation':metrics(validation,vi,vs,temperature,threshold),
            'test':metrics(test,ti,ts,temperature,threshold),
            'phone_latency_ms':None,'phone_peak_ram_bytes':None,'runtime_apk_overhead_bytes':None}
    (OUT/'vocabulary.json').write_text(json.dumps(vocab,ensure_ascii=False,sort_keys=True)+'\n')
    (OUT/'config.json').write_text(json.dumps({'intents':INTENTS,'slots':SLOTS,'temperature':temperature,'threshold':threshold,'max_length':64})+'\n')
    report['all_model_asset_bytes']=sum((OUT/f).stat().st_size for f in ['pilot.tflite','vocabulary.json','config.json'])
    assert report['all_model_asset_bytes']<=10_000_000
    (OUT/'metrics.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report,indent=2))
