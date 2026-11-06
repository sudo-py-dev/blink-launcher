"""One-time frozen test evaluation AFTER validation-only model/threshold selection."""
import argparse,hashlib,json,subprocess
from pathlib import Path
import numpy as np
import fasttext
from corpus import INTENTS,LENGTH
from train import ROOT,read,encode,metrics,lite_infer

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--run',default='run6');args=parser.parse_args()
    out=ROOT/args.run
    if (out/'test-results.json').exists():raise SystemExit('Test already evaluated. Do not tune on exposed results; reserve a fresh test for further work.')
    config=json.loads((out/'config.json').read_text());training=json.loads((out/'training.json').read_text())
    import corpus
    corpus.TOKENIZER=config.get('tokenizer_version','character-v2')
    vocab=json.loads((out/'vocabulary.json').read_text())
    # Train the reference classifier BEFORE reading test labels.
    train=read('train');path=out/'fasttext-train.txt'
    # Balance intent classes by repetition; all copies remain inside training.
    groups={name:[r for r in train if r['intent']==name] for name in INTENTS}
    maximum=max(map(len,groups.values()))
    path.write_text(''.join('__label__'+name+' '+group[i%len(group)]['text']+'\n' for name,group in groups.items() for i in range(maximum)))
    baseline=fasttext.train_supervised(input=str(path),epoch=30,dim=64,wordNgrams=2,bucket=20000,thread=1,verbose=0)
    test=read('test');x,y,z=encode(test,vocab);intent,slots=lite_infer(out/'model.tflite',x)
    result={'data_sha256':hashlib.sha256((ROOT/'data/test.jsonl').read_bytes()).hexdigest(),'model_sha256':hashlib.sha256((out/'model.tflite').read_bytes()).hexdigest(),'synthetic_only':True,'human_reviewed':False,'phone_verified':False,
            'neural_raw':metrics(test,intent,slots),
            'neural_calibrated':metrics(test,intent,slots,config['temperature'],config['threshold'],decoder=config.get('decoder','raw'))}
    logits=np.full((len(test),9),-30.,np.float32)
    for i,r in enumerate(test):
        labels,p=baseline.predict(r['text'],k=9)
        for label,prob in zip(labels,p):logits[i,INTENTS.index(label.removeprefix('__label__'))]=np.log(max(prob,1e-12))
    result['fasttext_intent_only']=metrics(test,logits,np.zeros_like(slots))
    for key in ['entity_span_f1','whole_command_exact_match','macro_command_exact_match']:
        result['fasttext_intent_only'][key]=None
    for lang in result['fasttext_intent_only']['per_language']:result['fasttext_intent_only']['per_language'][lang]['whole_command_exact_match']=None
    # Invoke the actual compiled Kotlin parser, without reimplementing its grammar.
    repo=ROOT.parents[2];java=out/'ParserBaseline.java'
    java.write_text('''import java.io.*;import java.util.*;
import com.blink.launcher.core.prediction.voice.VoiceCommands;
public class ParserBaseline { public static void main(String[] args)throws Exception {
BufferedReader r=new BufferedReader(new InputStreamReader(System.in));String line;
while((line=r.readLine())!=null){String text=new String(Base64.getDecoder().decode(line),java.nio.charset.StandardCharsets.UTF_8);
System.out.println(VoiceCommands.INSTANCE.parse(text).getClass().getSimpleName());}}}''')
    jars=list(Path('/home/eliezer/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib').glob('**/kotlin-stdlib-*.jar'))
    cp=':'.join(map(str,[repo/'core/prediction/build/classes/kotlin/main',repo/'core/model/build/classes/kotlin/main',*jars]))
    import base64
    subprocess.run(['javac','-cp',cp,str(java)],check=True)
    parsed=subprocess.run(['java','-cp',str(out)+':'+cp,'ParserBaseline'],input=''.join(base64.b64encode(r['text'].encode()).decode()+'\n' for r in test),text=True,capture_output=True,check=True)
    mapping={'Open':'open_app','Setting':'open_setting','DeviceSettings':'open_setting','LauncherSettings':'open_launcher_settings','Call':'call_contact','Message':'message_contact','Search':'search_web','Home':'home','Help':'help','Unknown':'unknown'}
    lines=parsed.stdout.splitlines();assert len(lines)==len(test)
    logits=np.full((len(test),9),-30.,np.float32)
    for i,name in enumerate(lines):logits[i,INTENTS.index(mapping[name])]=0
    result['existing_parser_intent_only']=metrics(test,logits,np.zeros_like(slots))
    for key in ['entity_span_f1','whole_command_exact_match','macro_command_exact_match']:result['existing_parser_intent_only'][key]=None
    for lang in result['existing_parser_intent_only']['per_language']:result['existing_parser_intent_only']['per_language'][lang]['whole_command_exact_match']=None
    (out/'test-results.json').write_text(json.dumps(result,indent=2)+'\n')
    np.savez_compressed(out/'frozen-test-predictions.npz',intent_logits=intent,slot_logits=slots)
    for name in ['neural_raw','neural_calibrated','fasttext_intent_only','existing_parser_intent_only']:
        m=result[name];print(name,json.dumps({k:m[k] for k in ['accuracy','macro_f1','whole_command_exact_match','false_action_rate_on_unknown']}))
