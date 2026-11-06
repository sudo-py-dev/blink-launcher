"""Training-only entity-shape coverage; preserve held-out text/families/names.
The first generator held out character inventories as well as whole names.
This expands training script coverage while keeping all held-out names disjoint.
"""
import hashlib,json,random
from pathlib import Path
from collections import Counter
from corpus import HE,ZH,pool,tokens,LENGTH
from augment_training import CANCEL
ROOT=Path(__file__).parent

def augment():
    p=ROOT/'data/train.jsonl';rows=[json.loads(s) for s in p.read_text().splitlines()];rows=[r for r in rows if not r.get('script_curriculum')]
    rng=random.Random(20261109);additional=[]
    for lang,count,inventories in [('he',3600,HE),('zh',1800,ZH)]:
        alphabet=sum(inventories,[])
        reserved=set()
        for split in [1,2]:
            for kind in ['app','contact']:reserved.update(pool(split,lang,kind))
        candidates=[r for r in rows if r['template_language']==lang and any(s['label'] in ['app','contact'] for s in r['spans'])]
        for i in range(count):
            r=rng.choice(candidates);text='';spans=[];pos=0
            for s in r['spans']:
                text+=r['text'][pos:s['start']];a=len(text);value=s['text']
                if s['label'] in ['app','contact']:
                    while True:
                        value=''.join(rng.choices(alphabet,k=rng.randrange(3,7)))
                        if lang=='he':value+=' '+''.join(rng.choices(alphabet,k=rng.randrange(3,7)))
                        if value not in reserved:break
                text+=value;spans.append({'label':s['label'],'start':a,'end':len(text),'text':value});pos=s['end']
            text+=r['text'][pos:]
            assert len(tokens(text))+1<=LENGTH
            row={**r,'id':hashlib.sha256(text.encode()).hexdigest()[:20],'text':text,'spans':spans,'script_curriculum':True}
            additional.append(row)
            if i%3==0:
                text+=CANCEL[lang]
                if len(tokens(text))+1>LENGTH:continue
                additional.append({**row,'id':hashlib.sha256(text.encode()).hexdigest()[:20],'text':text,'spans':[],'intent':'unknown','family':row['family']+':cancelled-script'})
    unique={r['text']:r for r in rows+additional};ordered=list(unique.values());rng.shuffle(ordered)
    p.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in ordered))
    manifest=json.loads((ROOT/'data/manifest.json').read_text());manifest['script_curriculum_version']=1
    manifest['train']={'count':len(ordered),'per_intent':dict(Counter(r['intent'] for r in ordered)),'sha256':hashlib.sha256(p.read_bytes()).hexdigest()}
    (ROOT/'data/manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n');print(manifest['train'])
if __name__=='__main__':augment()
