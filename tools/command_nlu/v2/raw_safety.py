"""Unthresholded diagnostic of the frozen model; no fitting or threshold changes."""
import argparse,json
import numpy as np
import corpus
from train import ROOT,encode,lite_infer
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',default='run6');a=p.parse_args();out=ROOT/a.run
    config=json.loads((out/'config.json').read_text());corpus.TOKENIZER=config.get('tokenizer_version','character-v2');vocab=json.loads((out/'vocabulary.json').read_text())
    rows=[json.loads(s) for s in (ROOT/'data/safety.jsonl').read_text().splitlines()];x,_,_=encode(rows,vocab);i,s=lite_infer(out/'model.tflite',x);proposed=i.argmax(-1)!=8
    def rate(idx):return {'count':len(idx),'false_action_proposal_count':int(proposed[idx].sum()),'false_action_proposal_rate':float(proposed[idx].mean())}
    result={'unthresholded':True,'synthetic_only':True,'human_reviewed':False,'all':rate(list(range(len(rows)))),'by_category':{},'by_language':{}}
    for key,field in [('by_category','category'),('by_language','language')]:
        for value in sorted({r[field] for r in rows}):result[key][value]=rate([index for index,r in enumerate(rows) if r[field]==value])
    (out/'raw-safety-results.json').write_text(json.dumps(result,indent=2)+'\n');np.savez_compressed(out/'safety-predictions.npz',intent_logits=i,slot_logits=s)
    print(json.dumps(result['all']))
