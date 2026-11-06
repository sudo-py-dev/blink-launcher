"""Schema-constrained span decoding from neural logits. No lexical matching rules.
A required span must improve the independent-token log score over all-O.
Span types come from executable intent schemas; person choices remain dynamic.
"""
import numpy as np
from corpus import SLOTS,tokens
REQUIRED={'open_app':['app'],'open_setting':['setting'],'call_contact':['contact','phone'],'message_contact':['contact','phone'],'search_web':['query']}

def best_span(logits,kind,n,exclude=None):
    b=SLOTS.index('B-'+kind);i=SLOTS.index('I-'+kind);best=(0.,None)
    for start in range(1,n+1):
        score=float(logits[start,b]-logits[start,0])
        for end in range(start,n+1):
            if end>start:score+=float(logits[end,i]-logits[end,0])
            if exclude is not None and start<=exclude[1] and end>=exclude[0]:continue
            if score>best[0]:best=(score,(start,end,kind))
    return best

def decode(row,logits,intent):
    ts=tokens(row['text']);n=len(ts)
    if intent not in REQUIRED:return set(),True
    choices=[best_span(logits,kind,n) for kind in REQUIRED[intent]]
    score,person=max(choices,key=lambda t:t[0])
    if person is None:return set(),False
    selected=[person]
    if intent=='message_contact':
        _,messenger=best_span(logits,'messenger',n,exclude=person[:2])
        if messenger is not None:selected.append(messenger)
    return {(kind,ts[start-1][1],ts[end-1][2]) for start,end,kind in selected},True
