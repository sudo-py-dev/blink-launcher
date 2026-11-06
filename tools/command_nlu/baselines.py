"""Intent-only fastText and actual compiled Blink parser baselines on pilot splits."""
import base64
import json
import subprocess
from pathlib import Path
import fasttext
import numpy as np
from dataset import INTENTS
from train_pilot import read,metrics,OUT

ROOT=Path(__file__).resolve().parents[2]

def intent_metrics(rows, logits):
    result=metrics(rows,logits,np.zeros((len(rows),64,13)),1.,0.)
    for k in ['entity_span_f1','whole_command_exact_match']:result[k]=None
    return result

if __name__=='__main__':
    train=read('train'); validation=read('validation')
    path=OUT/'fasttext-training.txt'
    path.write_text(''.join('__label__'+r['intent']+' '+r['text']+'\n' for r in train))
    # fastText has no exposed supervised seed option; one thread avoids worker scheduling variation.
    model=fasttext.train_supervised(input=str(path),dim=32,epoch=30,wordNgrams=2,bucket=10000,thread=1,verbose=0)
    # No threshold tuning is reported for this raw intent-only comparison.
    test=read('test'); scores=np.full((len(test),9),-30.,np.float32)
    for i,r in enumerate(test):
        labels,prob=model.predict(r['text'],k=9)
        for label,p in zip(labels,prob):scores[i,INTENTS.index(label.removeprefix('__label__'))]=np.log(max(p,1e-12))
    report={'fasttext':intent_metrics(test,scores),'evaluation':'raw intent only; no span extraction, no calibrated abstention'}
    java=OUT/'ParserBaseline.java'
    java.write_text('''import java.io.*;import java.util.*;
import com.blink.launcher.core.prediction.voice.VoiceCommands;
public class ParserBaseline { public static void main(String[] args)throws Exception {
BufferedReader r=new BufferedReader(new InputStreamReader(System.in));String line;
while((line=r.readLine())!=null){String text=new String(Base64.getDecoder().decode(line),java.nio.charset.StandardCharsets.UTF_8);
System.out.println(VoiceCommands.INSTANCE.parse(text).getClass().getSimpleName());}}}''')
    jars=list(Path('/home/eliezer/.gradle/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib').glob('**/kotlin-stdlib-*.jar'))
    cp=':'.join(map(str,[ROOT/'core/prediction/build/classes/kotlin/main',ROOT/'core/model/build/classes/kotlin/main',*jars]))
    subprocess.run(['javac','-cp',cp,str(java)],check=True)
    parsed=subprocess.run(['java','-cp',str(OUT)+':'+cp,'ParserBaseline'],input=''.join(base64.b64encode(r['text'].encode()).decode()+'\n' for r in test),text=True,capture_output=True,check=True)
    mapping={'Open':'open_app','Setting':'open_setting','DeviceSettings':'open_setting','LauncherSettings':'open_launcher_settings','Call':'call_contact','Message':'message_contact','Search':'search_web','Home':'home','Help':'help','Unknown':'unknown'}
    scores=np.full((len(test),9),-30.,np.float32)
    lines=parsed.stdout.splitlines();assert len(lines)==len(test)
    for i,name in enumerate(lines):scores[i,INTENTS.index(mapping[name])]=0
    report['existing_parser']=intent_metrics(test,scores)
    (OUT/'baselines.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps({name:value.get('macro_f1') for name,value in report.items() if isinstance(value,dict)}))
