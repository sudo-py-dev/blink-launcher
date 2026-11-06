"""REJECTED EXPERIMENT (2026-11-06): overfits development (AUC .90) and ranks worse than
the raw neural score on the calibration fold (AUC .61 vs .74). Not used by calibrate/evaluate.
Development-fitted full-command correctness estimator, separate from calibration.
Uses agreement of independently supervised BIO/pointer heads, uncertainty and OOV
control words. This never infers an intent or executes an action.
"""
import json
import numpy as np
from common import ROOT,INTENTS,KINDS,SLOTS,tokens,encode
from decisions import softmax,sigmoid,proposals

def features(rows,output,decisions,vocab):
    probabilities=softmax(output['intent']);bio=softmax(output['slots']);all_features=[]
    for index,(row,proposal) in enumerate(zip(rows,decisions)):
        ts=tokens(row['text']);n=len(ts);label=proposal['intent'];p=probabilities[index];expected=np.zeros(n,np.int32);inside=np.zeros(n,bool)
        for kind,a,b in proposal['spans']:
            for j,(_,start,end) in enumerate(ts):
                if start>=a and end<=b:expected[j]=SLOTS.index(('B-' if start==a else 'I-')+kind);inside[j]=True
        token_p=bio[index,1:n+1];chosen=token_p[np.arange(n),expected] if n else np.array([1.])
        entities=chosen[inside] if inside.any() else np.array([1.]);agreement=float((token_p.argmax(-1)[inside]==expected[inside]).mean()) if inside.any() else 1.
        outside=~inside;unexpected=float((1-token_p[outside,0]).mean()) if outside.any() else 0.
        unknown=float(np.mean([w not in vocab for j,(w,_,_) in enumerate(ts) if outside[j]])) if outside.any() else 0.
        risk=np.array(proposal['risk']);support=proposal['support'];boundary=proposal['boundary_confidence'];ordered=np.sort(p)
        script=np.zeros(4)
        for ch in row['text']:
            cp=ord(ch)
            for k,condition in enumerate([0x590<=cp<=0x5ff,0x400<=cp<=0x52f,0x3400<=cp<=0x9fff,('a'<=ch.lower()<='z')]):
                script[k]+=condition
        script/=max(float(script.sum()),1.)
        raw_score=float(p[label]*support*(1-risk.max())*boundary) if proposal['valid'] and label!=8 else 0.
        values=[float(p[label]),float(ordered[-1]-ordered[-2]),float(-np.sum(p*np.log(p+1e-12))/np.log(9)),support,*risk.tolist(),raw_score,boundary,float(-np.log(entities+1e-12).mean()),float(entities.min()),agreement,unexpected,float(chosen.mean()),float(inside.mean()) if n else 0.,n/64,unknown,len(proposal['spans'])/2,*script.tolist(),*np.eye(9)[label].tolist()]
        all_features.append(values)
    return np.asarray(all_features,np.float64)

def fit(rows,output,vocab):
    decisions=proposals(rows,output);x=features(rows,output,decisions,vocab);keep=np.array([d['intent']!=8 and d['valid'] for d in decisions]);y=np.array([d['intent']==INTENTS.index(r['intent']) and d['spans']=={(s['label'],s['start'],s['end']) for s in r['spans']} for r,d in zip(rows,decisions)],np.float64)
    x=x[keep];y=y[keep];mean=x.mean(0);scale=np.maximum(x.std(0),.05);x=(x-mean)/scale;weights=np.zeros(x.shape[1]);bias=float(np.log((y.sum()+1)/(len(y)-y.sum()+1)))
    for _ in range(1800):
        probability=sigmoid(x@weights+bias);error=probability-y;weights-=.03*(x.T@error/len(y)+.015*weights);bias-=.03*float(error.mean())
    return {'version':1,'feature_spec':'BIO-pointer-agreement-v1','mean':mean.tolist(),'scale':scale.tolist(),'weights':weights.tolist(),'bias':bias,'development_candidate_count':len(y),'development_correct_fraction':float(y.mean()),'l2_penalty':.015,'training_iterations':1800,'training_split':'development only','calibration_used_for_fitting':False,'test_used_for_fitting':False}

def attach(rows,output,decisions,vocab,model):
    x=features(rows,output,decisions,vocab);score=sigmoid(((x-np.array(model['mean']))/np.array(model['scale']))@np.array(model['weights'])+model['bias'])
    for d,p in zip(decisions,score):d['base_neural_score']=d['score'];d['score']=float(p) if d['valid'] and d['intent']!=8 else 0.
    return decisions
if __name__=='__main__':
    from training_utils import validation_rows,vocabulary
    from inference import lite,aggregate
    rows,indices=validation_rows('development');vocab=vocabulary();x,_,_,_,_=encode(rows,vocab);names=['student-a','student-b'];raw={name:lite(ROOT/name/'model.tflite',x) for name in names}
    for selection in [[name] for name in names]+[names]:
        label='+'.join(selection);output=aggregate([raw[name] for name in selection]);result=fit(rows,output,vocab)
        (ROOT/'work'/('quality-'+label+'.json')).write_text(json.dumps(result,indent=2)+'\n')
        print(label,result['development_candidate_count'],result['development_correct_fraction'],flush=True)
