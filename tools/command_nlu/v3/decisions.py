"""Joint neural intent/span/risk decoding and useful-coverage reliability metrics."""
import numpy as np
from common import INTENTS,KINDS,RISKS,tokens
REQUIRED={'open_app':['app'],'open_setting':['setting'],'call_contact':['contact','phone'],'message_contact':['contact','phone'],'search_web':['query']}
def softmax(x,temperature=1):
    z=x/temperature;z=z-z.max(-1,keepdims=True);z=np.exp(z);return z/z.sum(-1,keepdims=True)
def sigmoid(x):return 1/(1+np.exp(-np.clip(x,-60,60)))
def pointer(logits,n,exclude=None):
    a,b=logits;score=a[:,None]+b[None,:];mask=np.triu(np.ones((n+1,n+1),bool));mask[0,:]=False;mask[:,0]=False
    if exclude is not None:
        begin,end=exclude;starts=np.arange(n+1)[:,None];ends=np.arange(n+1)[None,:];mask&=~((starts<=end)&(ends>=begin))
    best=np.where(mask,score[:n+1,:n+1],-np.inf);start,end=np.unravel_index(best.argmax(),best.shape)
    gap=float(best[start,end]-(a[0]+b[0]))
    if gap<=0:return None,0.,gap
    p=softmax(logits);certainty=float(np.sqrt(p[0,start]*p[1,end]));return (int(start),int(end)),certainty,gap

def proposals(rows,outputs,temperature=1):
    probability=softmax(outputs['intent'],temperature);risk=sigmoid(outputs['risks']);supported=sigmoid(outputs['support'][:,0]);results=[]
    for index,row in enumerate(rows):
        label=int(probability[index].argmax());intent=INTENTS[label];ts=tokens(row['text']);n=len(ts);extracted=set();certainty=1.;valid=True
        if intent in REQUIRED:
            choices=[]
            for kind in REQUIRED[intent]:
                span,p,gap=pointer(outputs['boundaries'][index,KINDS.index(kind)],n);choices.append((gap,kind,span,p))
            _,kind,span,certainty=max(choices,key=lambda t:t[0])
            if span is None:valid=False
            else:
                begin,end=span;extracted.add((kind,ts[begin-1][1],ts[end-1][2]))
                if intent=='message_contact':
                    messenger,p,_=pointer(outputs['boundaries'][index,KINDS.index('messenger')],n,exclude=span)
                    if messenger is not None:
                        a,b=messenger;extracted.add(('messenger',ts[a-1][1],ts[b-1][2]));certainty=min(certainty,p)
        if intent=='unknown':extracted=set()
        score=float(probability[index,label]*supported[index]*(1-risk[index].max())*certainty) if valid and label!=8 else 0.
        results.append({'intent':label,'spans':extracted,'valid':valid,'score':score,'risk':risk[index].tolist(),'support':float(supported[index]),'intent_confidence':float(probability[index,label]),'boundary_confidence':certainty})
    return results

def measure(rows,results,threshold=0.,risk_limit=1.,support_min=0.):
    gold=np.array([INTENTS.index(r['intent']) for r in rows]);pred=np.array([r['intent'] for r in results]);accepted=np.array([r['intent']!=8 and r['valid'] and r['score']>=threshold and max(r['risk'])<risk_limit and r['support']>=support_min for r in results]);pred[~accepted]=8
    exact=[];tp=fp=fn=0
    for r,p,proposal,keep in zip(rows,pred,results,accepted):
        true={(s['label'],s['start'],s['end']) for s in r['spans']};actual=proposal['spans'] if keep else set();tp+=len(actual&true);fp+=len(actual-true);fn+=len(true-actual);exact.append(int(p==INTENTS.index(r['intent']) and actual==true))
    exact=np.array(exact);per={}
    for i,label in enumerate(INTENTS):
        hit=int(((gold==i)&(pred==i)).sum());false=int(((gold!=i)&(pred==i)).sum());miss=int(((gold==i)&(pred!=i)).sum());per[label]={'precision':hit/max(hit+false,1),'recall':hit/max(hit+miss,1),'f1':2*hit/max(2*hit+false+miss,1),'support':int((gold==i).sum())}
    known=gold!=8;unknown=~known
    result={'count':len(rows),'accuracy':float((pred==gold).mean()),'macro_f1':float(np.mean([r['f1'] for r in per.values()])),'per_intent':per,'whole_command_exact_match':float(exact.mean()),'entity_span_f1':2*tp/max(2*tp+fp+fn,1),'accepted_count':int(accepted.sum()),'correct_accepted_count':int(exact[accepted].sum()),'accepted_command_precision':float(exact[accepted].mean()) if accepted.any() else None,'supported_count':int(known.sum()),'supported_acceptance_coverage':float(accepted[known].mean()) if known.any() else None,'correct_supported_coverage':float((exact&accepted)[known].mean()) if known.any() else None,'unknown_count':int(unknown.sum()),'false_action_proposal_count':int(accepted[unknown].sum()),'false_action_rate_on_unknown':float(accepted[unknown].mean()) if unknown.any() else None,'unknown_rejection':1-float(accepted[unknown].mean()) if unknown.any() else None,'accepted_wrong_command_count':int((accepted&~exact.astype(bool)).sum())}
    return result

def wilson_upper(errors,total,z=1.96):
    if total==0:return 1.
    p=errors/total;denom=1+z*z/total;return float((p+z*z/(2*total)+z*np.sqrt(p*(1-p)/total+z*z/(4*total*total)))/denom)
