"""Offline CPU diagnostic inference. Produces proposals only; never executes actions."""
import argparse,json
from pathlib import Path
from corpus import INTENTS,SLOTS,tokens
from train import ROOT,encode,lite_infer,softmax,spans

def predict(text,run='run4'):
    out=ROOT/run;config=json.loads((out/'config.json').read_text());vocab=json.loads((out/'vocabulary.json').read_text())
    import corpus
    corpus.TOKENIZER=config.get('tokenizer_version','character-v2')
    if len(tokens(text))+1>config['max_length']:
        return {'text':text,'intent':'unknown','abstained':True,'reason':'sequence_overflow','spans':[],'offset_unit':'utf16','execution_enabled':False}
    row={'text':text,'intent':'unknown','spans':[]};x,_,_=encode([row],vocab);i,s=lite_infer(out/'model.tflite',x)
    probability=softmax(i,config['temperature'])[0];raw=int(probability.argmax());confidence=float(probability[raw]);rejected=raw==8 or confidence<config['threshold']
    extracted=[]
    selected=spans(row,s[0].argmax(-1))
    if not rejected and config.get('decoder')=='schema-span-v1':
        from decoder import decode
        selected,valid=decode(row,s[0],INTENTS[raw])
        if not valid:rejected=True
    if not rejected:
        for kind,a,b in sorted(selected,key=lambda t:t[1]):
            extracted.append({'label':kind,'start':len(text[:a].encode('utf-16-le'))//2,'end':len(text[:b].encode('utf-16-le'))//2,'text':text[a:b]})
    return {'text':text,'intent':'unknown' if rejected else INTENTS[raw],'raw_intent':INTENTS[raw],
            'calibrated_raw_intent_confidence':confidence,'abstained':rejected,
            'reason':'below_threshold' if confidence<config['threshold'] else ('model_unknown' if raw==8 else 'model_proposal'),
            'spans':extracted,'offset_unit':'utf16','execution_enabled':False}
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('text');p.add_argument('--run',default='run6');a=p.parse_args()
    print(json.dumps(predict(a.text,a.run),ensure_ascii=False,indent=2))
