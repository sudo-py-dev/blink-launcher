"""Stratified curriculum, entity dropout, AdamW warmup/cosine, clipped joint loss.
Checkpoint/temperature/threshold selection uses validation only. Test is read once
by evaluate.py after training. Review candidates are never loaded.
"""
import argparse,json,math,random,time
from collections import Counter,defaultdict
from pathlib import Path
import numpy as np
import tensorflow as tf
from corpus import INTENTS,SLOTS,LENGTH,tokens
from model import Encoder,export
ROOT=Path(__file__).parent
DATA_DIR=ROOT/'data'

def read(split):return [json.loads(s) for s in (DATA_DIR/(split+'.jsonl')).read_text().splitlines()]
def encode(rows,vocab):
    x=np.zeros((len(rows),LENGTH),np.int32);y=np.zeros(len(rows),np.int32);z=np.zeros_like(x)
    for i,r in enumerate(rows):
        ts=tokens(r['text']);assert len(ts)+1<=LENGTH
        x[i,0]=2;y[i]=INTENTS.index(r['intent'])
        for j,(w,a,b) in enumerate(ts,1):
            x[i,j]=vocab.get(w,1)
            for s in r['spans']:
                if a>=s['start'] and b<=s['end']:z[i,j]=SLOTS.index(('B-' if a==s['start'] else 'I-')+s['label'])
    return x,y,z

def softmax(x,t=1):
    a=x/t;a=a-a.max(-1,keepdims=True);a=np.exp(a);return a/a.sum(-1,keepdims=True)
def spans(row,tags):
    found=[];current=None
    for (_,a,b),idx in zip(tokens(row['text']),tags[1:]):
        tag=SLOTS[int(idx)]
        if tag=='O':current=None;continue
        bio,kind=tag.split('-',1)
        if bio=='I' and current is not None and current[0]==kind:current[2]=b
        else:current=[kind,a,b];found.append(current)
    return {tuple(s) for s in found}
def metrics(rows,intent,slots,temperature=1,threshold=0,decoder='raw',decoded_cache=None):
    p=softmax(intent,temperature);pred=p.argmax(-1);pred[p.max(-1)<threshold]=8
    gold=np.array([INTENTS.index(r['intent']) for r in rows]);tags=slots.argmax(-1)
    extracted_all=[]
    for i,r in enumerate(rows):
        if pred[i]==8:extracted_all.append(set());continue
        if decoder=='schema-span-v1':
            from decoder import decode
            if decoded_cache is not None and i in decoded_cache:extracted,valid=decoded_cache[i]
            else:
                extracted,valid=decode(r,slots[i],INTENTS[pred[i]])
                if decoded_cache is not None:decoded_cache[i]=(extracted,valid)
            if not valid:pred[i]=8;extracted=set()
        else:extracted=spans(r,tags[i])
        extracted_all.append(extracted)
    def classification(indices):
        a=gold[indices];b=pred[indices];per={}
        for c,name in enumerate(INTENTS):
            tp=int(((a==c)&(b==c)).sum());fp=int(((a!=c)&(b==c)).sum());fn=int(((a==c)&(b!=c)).sum())
            per[name]={'precision':tp/max(tp+fp,1),'recall':tp/max(tp+fn,1),'f1':2*tp/max(2*tp+fp+fn,1),'support':int((a==c).sum())}
        return {'macro_f1':sum(v['f1'] for v in per.values())/9,'accuracy':float((a==b).mean()),'count':len(a),'per_intent':per}
    result=classification(np.arange(len(rows)));tp=fp=fn=exact=0;class_exact=defaultdict(list);language_exact=defaultdict(list)
    for i,r in enumerate(rows):
        actual={(s['label'],s['start'],s['end']) for s in r['spans']};extracted=extracted_all[i]
        tp+=len(actual&extracted);fp+=len(extracted-actual);fn+=len(actual-extracted)
        match=int(pred[i]==gold[i] and actual==extracted);exact+=match;class_exact[r['intent']].append(match);language_exact[r['language']].append(match)
    result.update(entity_span_f1=2*tp/max(2*tp+fp+fn,1),whole_command_exact_match=exact/len(rows),macro_command_exact_match=float(np.mean([np.mean(v) for v in class_exact.values()])),unknown_rejection=float((pred[gold==8]==8).mean()),false_action_rate_on_unknown=float((pred[gold==8]!=8).mean()),accepted_action_coverage=float((pred!=8).mean()),per_language={})
    for lang in sorted({r['language'] for r in rows}):
        idx=np.array([i for i,r in enumerate(rows) if r['language']==lang]);result['per_language'][lang]=classification(idx)
        result['per_language'][lang]['whole_command_exact_match']=float(np.mean(language_exact[lang]))
    raw_correct=(p.argmax(-1)==gold);confidence=p.max(-1);ece=0.
    for lower,upper in zip(np.linspace(0,1,16)[:-1],np.linspace(0,1,16)[1:]):
        selected=(confidence>=lower)&(confidence<(upper if upper<1 else 1.000001))
        if selected.any():ece+=float(selected.mean())*abs(float(raw_correct[selected].mean())-float(confidence[selected].mean()))
    result['raw_intent_probability_ece_15_bins']=ece
    result['raw_intent_probability_nll']=float(-np.log(p[np.arange(len(gold)),gold]+1e-12).mean())
    return result

def float_infer(model,x):
    out=[model(x[i:i+32],False) for i in range(0,len(x),32)]
    return np.concatenate([r['intent'].numpy() for r in out]),np.concatenate([r['slots'].numpy() for r in out])
def lite_infer(path,x):
    interpreter=tf.lite.Interpreter(model_path=str(path),num_threads=3);interpreter.allocate_tensors();inp=interpreter.get_input_details()[0]['index']
    intents=[];slots=[]
    for a in x:
        interpreter.set_tensor(inp,a[None]);interpreter.invoke()
        out=[interpreter.get_tensor(d['index']) for d in interpreter.get_output_details()]
        intents.append(next(v[0] for v in out if v.ndim==2));slots.append(next(v[0] for v in out if v.ndim==3))
    return np.array(intents),np.array(slots)

class Schedule(tf.keras.optimizers.schedules.LearningRateSchedule):
    def __init__(self,steps,peak=.0008):self.steps=steps;self.peak=peak
    def __call__(self,step):
        s=tf.cast(step+1,tf.float32);warm=tf.minimum(1.,s/100.)
        decay=.5*(1+tf.cos(tf.minimum(s/self.steps,1.)*math.pi))
        return self.peak*warm*(.1+.9*decay)

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--epochs',type=int,default=18);parser.add_argument('--steps',type=int,default=150);parser.add_argument('--output',default='run1');parser.add_argument('--initialize');parser.add_argument('--vocabulary');parser.add_argument('--whole-entity-mask',action='store_true');parser.add_argument('--sampling',choices=['uniform','sqrt'],default='uniform');parser.add_argument('--peak-lr',type=float,default=.0008);parser.add_argument('--data-dir');parser.add_argument('--length',type=int,default=64);parser.add_argument('--stop-after',type=int);parser.add_argument('--tokenizer',choices=['character-v2','hebrew-word-v3'],default='character-v2');parser.add_argument('--hebrew-weight',type=float,default=2.);parser.add_argument('--selection',choices=['balanced','priority'],default='balanced');args=parser.parse_args()
    DATA_DIR=Path(args.data_dir) if args.data_dir else ROOT/'data'
    LENGTH=args.length
    import model as network
    network.LENGTH=LENGTH
    import corpus
    corpus.TOKENIZER=args.tokenizer
    out=ROOT/args.output
    if (out/'best-weights.npz').exists():raise SystemExit('Choose a new output directory to preserve existing trained weights.')
    out.mkdir(exist_ok=True,parents=True)
    random.seed(20261107);np.random.seed(20261107);tf.random.set_seed(20261107)
    training=read('train');validation=read('validation')
    (out/'data-manifest.json').write_text((DATA_DIR/'manifest.json').read_text())
    counts=Counter(w for r in training for w,_,_ in tokens(r['text']))
    vocab={w:i+3 for i,(w,n) in enumerate(sorted([(w,n) for w,n in counts.items() if n>=2],key=lambda t:(-t[1],t[0]))[:7997])}
    if args.vocabulary:
        previous=json.loads(Path(args.vocabulary).read_text());new_vocab=dict(previous)
        for word in vocab:
            if word not in new_vocab and len(new_vocab)<7997:new_vocab[word]=len(new_vocab)+3
        vocab=new_vocab
    (out/'vocabulary.json').write_text(json.dumps(vocab,ensure_ascii=False,sort_keys=True)+'\n')
    x,y,z=encode(training,vocab);vx,vy,vz=encode(validation,vocab)
    groups=defaultdict(list)
    for i,r in enumerate(training):groups[(r['intent'],r['language'])].append(i)
    keys=list(groups);prob=np.array([args.hebrew_weight if lang=='he' else (2. if lang=='en' else 1.) for _,lang in keys]);prob*=np.array([len(groups[k])**.5 for k in keys]) if args.sampling=='sqrt' else 1.;prob/=prob.sum()
    model=Encoder(len(vocab)+3)
    if args.initialize:
        initial=np.load(args.initialize)
        for i,v in enumerate(model.trainable_variables):
            a=initial[f'arr_{i}']
            if tuple(a.shape)!=tuple(v.shape):
                if v is model.embedding:
                    assert a.shape[1]==v.shape[1] and a.shape[0]<=v.shape[0]
                    expanded=v.numpy();expanded[:a.shape[0]]=a;a=expanded
                else:
                    assert a.ndim==2 and a.shape[0]==96 and tuple(v.shape)==(LENGTH,a.shape[1]), (a.shape,v.shape)
                    a=a[:LENGTH]
            v.assign(a)
    optimizer=tf.keras.optimizers.AdamW(learning_rate=Schedule(args.epochs*args.steps,args.peak_lr),weight_decay=.0001)
    @tf.function
    def step(a,b,c):
        with tf.GradientTape() as tape:
            res=model(a,True);one=tf.one_hot(b,9)*.96+.04/9
            il=tf.nn.softmax_cross_entropy_with_logits(labels=one,logits=res['intent'])
            sl=tf.nn.sparse_softmax_cross_entropy_with_logits(labels=c,logits=res['slots'])
            mask=tf.cast(a>0,tf.float32)*tf.cast(tf.range(LENGTH)[None,:]>0,tf.float32)
            weights=tf.where(c==0,.4,1.)*mask
            loss=tf.reduce_mean(il)+tf.reduce_sum(sl*weights)/tf.maximum(tf.reduce_sum(weights),1.)
        gradients=tape.gradient(loss,model.trainable_variables);gradients,norm=tf.clip_by_global_norm(gradients,1.)
        optimizer.apply_gradients(zip(gradients,model.trainable_variables));return loss,norm
    start=time.monotonic();history=[];best=-1.;best_epoch=0
    for epoch in range(args.epochs):
        losses=[]
        for _ in range(args.steps):
            chosen=np.random.choice(len(keys),size=32,p=prob)
            idx=np.array([np.random.choice(groups[keys[k]]) for k in chosen]);a=x[idx].copy();c=z[idx]
            # Train to identify unseen entity names structurally, not memorize the catalogue.
            entity_drop=(c>0)&(np.random.rand(*a.shape)<.45)
            if args.whole_entity_mask:
                entity_drop=np.zeros_like(a,dtype=bool)
                for row_index in range(len(a)):
                    for token_index in np.flatnonzero((c[row_index]%2==1)&(c[row_index]>0)):
                        if np.random.rand()<.5:
                            end=token_index+1
                            while end<LENGTH and c[row_index,end]==c[row_index,token_index]+1:end+=1
                            entity_drop[row_index,token_index:end]=True
            ordinary_drop=(a>2)&(np.random.rand(*a.shape)<.015)
            a[entity_drop|ordinary_drop]=1
            loss,norm=step(a,y[idx],c);losses.append(float(loss))
        vi,vs=float_infer(model,vx);m=metrics(validation,vi,vs)
        score=(m['macro_f1']+m['macro_command_exact_match'])/2
        if args.selection=='priority':
            main=[v['macro_f1'] for k,v in m['per_language'].items() if k!='mixed']
            score=.4*m['macro_f1']+.3*m['macro_command_exact_match']+.3*min(main)
        row={'epoch':epoch+1,'loss':float(np.mean(losses)),'validation_macro_f1':m['macro_f1'],'validation_command_exact':m['whole_command_exact_match'],'validation_macro_command_exact':m['macro_command_exact_match'],'selection_score':score,'elapsed_seconds':time.monotonic()-start}
        history.append(row);print(json.dumps(row),flush=True)
        if score>best+.001:
            best=score;best_epoch=epoch+1;np.savez(out/'best-weights.npz',*[v.numpy() for v in model.trainable_variables])
        (out/'history.json').write_text(json.dumps(history,indent=2)+'\n')
        if epoch+1-best_epoch>=5 or (args.stop_after and epoch+1>=args.stop_after):break
    weights=np.load(out/'best-weights.npz')
    for i,v in enumerate(model.trainable_variables):v.assign(weights[f'arr_{i}'])
    report=export(model,out/'model.tflite');vi,vs=lite_infer(out/'model.tflite',vx)
    temperature=min(np.linspace(.5,3.,26),key=lambda t:float(-np.log(softmax(vi,t)[np.arange(len(vy)),vy]+1e-12).mean()))
    candidates=[]
    for t in np.linspace(.35,1.,66):
        m=metrics(validation,vi,vs,float(temperature),float(t))
        if m['false_action_rate_on_unknown']<=.02:candidates.append(((m['macro_f1']+m['macro_command_exact_match'])/2,float(t),m))
    if not candidates:raise RuntimeError('No safe validation acceptance threshold')
    _,threshold,calibrated=max(candidates,key=lambda r:(r[0],r[1]))
    config={'version':2,'max_length':LENGTH,'width':128,'layers':3,'heads':4,'vocab_size':len(vocab)+3,'intents':INTENTS,'slots':SLOTS,'temperature':float(temperature),'threshold':threshold,'tokenizer_version':args.tokenizer,'tokenizer':'Unicode lexemes with Hebrew/Han code points; corpus.TOKEN; Python codepoint offsets, convert to UTF16 for Android','tokenizer_regex':__import__('corpus').TOKEN.pattern,'pad_id':0,'unknown_id':1,'cls_id':2,'seed':20261107,'deployment_approved':False}
    (out/'config.json').write_text(json.dumps(config,ensure_ascii=False,indent=2)+'\n')
    import hashlib
    files=['model.tflite','vocabulary.json','config.json']
    assets={f:{'bytes':(out/f).stat().st_size,'sha256':hashlib.sha256((out/f).read_bytes()).hexdigest()} for f in files}
    assert sum(v['bytes'] for v in assets.values())<=10_000_000
    training_report={'seed':20261107,'warm_start':args.initialize,'arguments':vars(args),'best_epoch':best_epoch,'epochs_run':len(history),'steps_per_epoch':args.steps,'training_examples':len(training),'training_seconds':time.monotonic()-start,'techniques':[(args.sampling+' intent/language stratified sampling; Hebrew weight '+str(args.hebrew_weight)+', English weight 2'),('50% whole-entity masking' if args.whole_entity_mask else '45% independent entity token dropout'),'12% transformer dropout','AdamW with warmup/cosine decay','global gradient norm clipping 1.0','4% intent label smoothing','weighted BIO loss',('best checkpoint selected by '+args.selection+' validation intent/command/language scores'),'temperature and safety threshold selected on quantized validation outputs'],'export':report,'assets':assets,'all_model_asset_bytes':sum(v['bytes'] for v in assets.values()),'validation_raw':metrics(validation,vi,vs),'validation_calibrated':calibrated,'test_evaluated':False,'human_reviewed':False,'deployment_approved':False}
    (out/'training.json').write_text(json.dumps(training_report,indent=2)+'\n');print('TRAINING_DONE',out,flush=True)
