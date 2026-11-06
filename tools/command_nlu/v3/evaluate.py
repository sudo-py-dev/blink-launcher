"""One-time frozen quantized-model evaluation. No training/policy tuning here."""
import base64,hashlib,json,subprocess
from pathlib import Path
import numpy as np
import fasttext
from common import ROOT,read,encode,INTENTS
from training_utils import vocabulary
from inference import lite,aggregate
from decisions import proposals,measure,softmax,wilson_upper

def classification(rows,logits):
    truth=np.array([INTENTS.index(r['intent']) for r in rows]);pred=logits.argmax(-1);per={}
    for c,label in enumerate(INTENTS):
        tp=int(((truth==c)&(pred==c)).sum());fp=int(((truth!=c)&(pred==c)).sum());fn=int(((truth==c)&(pred!=c)).sum());per[label]={'precision':tp/max(tp+fp,1),'recall':tp/max(tp+fn,1),'f1':2*tp/max(2*tp+fp+fn,1),'support':int((truth==c).sum())}
    return {'count':len(rows),'accuracy':float((truth==pred).mean()),'macro_f1':float(np.mean([r['f1'] for r in per.values()])),'per_intent':per,'false_action_rate_on_unknown':float((pred[truth==8]!=8).mean()) if (truth==8).any() else None}

def groups(rows,decisions,config):
    result={}
    for key,field in [('language','language'),('risk','risks')]:
        values=sorted({v for r in rows for v in r[field]}) if field=='risks' else sorted({r[field] for r in rows})
        result[key]={}
        for value in values:
            indices=[i for i,r in enumerate(rows) if (value in r[field] if field=='risks' else r[field]==value)]
            result[key][value]=measure([rows[i] for i in indices],[decisions[i] for i in indices],config['quality_threshold'],config['risk_limit'],config['support_min'])
    result['provenance']={}
    for name,synthetic in [('synthetic',True),('MASSIVE_automatic_unknown_mapping',False)]:
        indices=[i for i,r in enumerate(rows) if r['synthetic']==synthetic]
        result['provenance'][name]=measure([rows[i] for i in indices],[decisions[i] for i in indices],config['quality_threshold'],config['risk_limit'],config['support_min'])
    return result

if __name__=='__main__':
    target=ROOT/'evaluation.json'
    if target.exists():raise SystemExit('Frozen test already exposed. Do not tune on its results.')
    config=json.loads((ROOT/'bundle/config.json').read_text());calibration=json.loads((ROOT/'calibration.json').read_text());vocab=vocabulary()
    # Fit reference baseline using training only, before reading frozen test labels.
    training=read('train');path=ROOT/'work/fasttext-train.txt';by_intent={k:[r for r in training if r['intent']==k] for k in INTENTS};count=max(len(v) for v in by_intent.values())
    path.write_text(''.join('__label__'+label+' '+rows[i%len(rows)]['text'].replace('\n',' ')+'\n' for label,rows in by_intent.items() for i in range(count)))
    baseline=fasttext.train_supervised(input=str(path),epoch=20,dim=64,wordNgrams=2,bucket=20000,thread=1,verbose=0)
    rows=read('test');x,_,_,_,_=encode(rows,vocab);outputs=[lite(ROOT/'bundle'/name,x) for name in config['models']];prediction=aggregate(outputs);decisions=proposals(rows,prediction,config['temperature'])
    selected=measure(rows,decisions,config['quality_threshold'],config['risk_limit'],config['support_min'])
    selected['accepted_error_wilson_upper']=wilson_upper(selected['accepted_wrong_command_count'],selected['accepted_count'])
    selected['unknown_acceptance_wilson_upper']=wilson_upper(selected['false_action_proposal_count'],selected['unknown_count'])
    raw=measure(rows,decisions)
    result={'test_sha256':hashlib.sha256((ROOT/'data/test.jsonl').read_bytes()).hexdigest(),'config_sha256':hashlib.sha256((ROOT/'bundle/config.json').read_bytes()).hexdigest(),'independently_human_reviewed_blink_labels':False,'model':config['models'],'raw_intent':classification(rows,prediction['intent']),'raw_structured':raw,'selected_policy':selected,'calibration_criteria_met':calibration['criteria_met'],'groups':groups(rows,decisions,config),'phone_verified':False,'deployment_approved':False}
    logits=np.full((len(rows),9),-30.,np.float32)
    for i,r in enumerate(rows):
        labels,p=baseline.predict(r['text'].replace('\n',' '),k=9)
        for label,prob in zip(labels,p):logits[i,INTENTS.index(label.removeprefix('__label__'))]=np.log(max(prob,1e-12))
    result['fasttext_raw_intent']=classification(rows,logits)
    # Previous actual neural model, same fresh test, original rejection threshold.
    from train import lite_infer as old_infer,metrics as old_metrics
    old=ROOT.parent/'v2/run6';old_vocab=json.loads((old/'vocabulary.json').read_text());ox,_,_,_,_=encode(rows,old_vocab);oi,os=old_infer(old/'model.tflite',ox);old_config=json.loads((old/'config.json').read_text())
    result['previous_neural_raw_intent']=classification(rows,oi);result['previous_neural_raw_structured']=old_metrics(rows,oi,os)
    probability=softmax(oi,old_config['temperature']);accepted=(probability.argmax(-1)!=8)&(probability.max(-1)>=old_config['threshold']);known=np.array([r['intent']!='unknown' for r in rows]);result['previous_neural_original_policy']={'supported_acceptance_coverage':float(accepted[known].mean()),'accepted_count':int(accepted.sum()),'false_action_rate_on_unknown':float(accepted[~known].mean())}
    # Actual JVM parser, not a Python reimplementation.
    java=ROOT/'work/ParserBaseline.java';java.write_text('''import java.io.*;import java.util.*;import com.blink.launcher.core.prediction.voice.VoiceCommands;
public class ParserBaseline {public static void main(String[] args)throws Exception {BufferedReader r=new BufferedReader(new InputStreamReader(System.in));String line;while((line=r.readLine())!=null){String text=new String(Base64.getDecoder().decode(line),java.nio.charset.StandardCharsets.UTF_8);System.out.println(VoiceCommands.INSTANCE.parse(text).getClass().getSimpleName());}}}''')
    repo=ROOT.parents[2];jars=list(Path('/home/eliezer/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib').glob('**/kotlin-stdlib-*.jar'));cp=':'.join(map(str,[repo/'core/prediction/build/classes/kotlin/main',repo/'core/model/build/classes/kotlin/main',*jars]));subprocess.run(['javac','-cp',cp,str(java)],check=True)
    output=subprocess.run(['java','-cp',str(ROOT/'work')+':'+cp,'ParserBaseline'],input=''.join(base64.b64encode(r['text'].encode()).decode()+'\n' for r in rows),text=True,capture_output=True,check=True)
    mapping={'Open':'open_app','Setting':'open_setting','DeviceSettings':'open_setting','LauncherSettings':'open_launcher_settings','Call':'call_contact','Message':'message_contact','Search':'search_web','Home':'home','Help':'help','Unknown':'unknown'}
    names=output.stdout.splitlines();assert len(names)==len(rows);logits=np.full((len(rows),9),-30.,np.float32)
    for i,name in enumerate(names):logits[i,INTENTS.index(mapping[name])]=0
    result['existing_parser_raw_intent']=classification(rows,logits)
    np.savez_compressed(ROOT/'work/frozen-test-predictions.npz',**prediction)
    target.write_text(json.dumps(result,ensure_ascii=False,indent=2,allow_nan=False)+'\n')
    print(json.dumps({key:result[key] for key in ['model','raw_intent','selected_policy','previous_neural_original_policy']},indent=2))
