"""Select raw vs schema span decoder, temperature and threshold on validation ONLY."""
import argparse,json
import numpy as np
import corpus
from train import ROOT,read,encode,lite_infer,metrics,softmax
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',default='run6');a=p.parse_args();out=ROOT/a.run
    if (out/'test-results.json').exists():raise SystemExit('Refusing to tune after test exposure.')
    config=json.loads((out/'config.json').read_text());corpus.TOKENIZER=config.get('tokenizer_version','character-v2')
    vocab=json.loads((out/'vocabulary.json').read_text());validation=read('validation');x,y,z=encode(validation,vocab);i,s=lite_infer(out/'model.tflite',x)
    temperature=float(min(np.linspace(.5,3.,26),key=lambda t:float(-np.log(softmax(i,t)[np.arange(len(y)),y]+1e-12).mean())))
    # Decode once per unthresholded intent. Threshold affects only acceptance, not spans.
    # Cache per-row structured decisions by calling metrics on filtered scores below.
    choices=[]
    for decoder in ['raw','schema-span-v1']:
        cache={}
        for threshold in np.linspace(.35,1.,66):
            m=metrics(validation,i,s,temperature,float(threshold),decoder=decoder,decoded_cache=cache)
            if m['false_action_rate_on_unknown']<=.02:
                score=(m['macro_f1']+m['macro_command_exact_match'])/2
                choices.append((score,decoder,float(threshold),m))
    _,decoder,threshold,selected=max(choices,key=lambda t:(t[0],t[2]))
    before={mode:metrics(validation,i,s,temperature,0.,decoder=mode) for mode in ['raw','schema-span-v1']}
    config.update(temperature=temperature,threshold=threshold,decoder=decoder)
    (out/'config.json').write_text(json.dumps(config,ensure_ascii=False,indent=2)+'\n')
    report={'selection_data':'validation only','unknown_false_action_constraint':.02,'temperature':temperature,'threshold':threshold,'decoder':decoder,'before_threshold':before,'selected':selected}
    (out/'calibration.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps({k:report[k] for k in ['decoder','temperature','threshold']}));print(json.dumps({k:selected[k] for k in ['accuracy','macro_f1','whole_command_exact_match','false_action_rate_on_unknown']}))
