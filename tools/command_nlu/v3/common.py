"""Shared offset-preserving tokenization and action schema; no execution APIs."""
import sys,json
from pathlib import Path
ROOT=Path(__file__).resolve().parent
sys.path.append(str(ROOT.parent/'v2'))
import corpus as legacy
legacy.TOKENIZER='hebrew-word-v3'
INTENTS=legacy.INTENTS;SLOTS=legacy.SLOTS;KINDS=legacy.KINDS;LENGTH=64;tokens=legacy.tokens
RISKS=['negation','cancellation','multi_action','unsupported','ambiguous']
def read(split):return [json.loads(s) for s in (ROOT/'data'/(split+'.jsonl')).read_text().splitlines()]
def encode(rows,vocab):
    import numpy as np
    x=np.zeros((len(rows),LENGTH),np.int32);y=np.zeros(len(rows),np.int32);z=np.zeros_like(x);bound=np.zeros((len(rows),6,2),np.int32);risk=np.zeros((len(rows),5),np.float32)
    for i,r in enumerate(rows):
        ts=tokens(r['text']);assert len(ts)+1<=LENGTH,r['text'];x[i,0]=2;y[i]=INTENTS.index(r['intent'])
        for k in r.get('risks',[]):risk[i,RISKS.index(k)]=1
        for j,(w,a,b) in enumerate(ts,1):
            x[i,j]=vocab.get(w,1)
            for span in r['spans']:
                if a>=span['start'] and b<=span['end']:z[i,j]=SLOTS.index(('B-' if a==span['start'] else 'I-')+span['label'])
        for span in r['spans']:
            a=next(j for j,(_,a,b) in enumerate(ts,1) if a==span['start']);b=next(j for j,(_,a,b) in enumerate(ts,1) if b==span['end'])
            bound[i,KINDS.index(span['label'])]=[a,b]
    return x,y,z,bound,risk
