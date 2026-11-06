"""Correct switched-language metadata only; assert text/intents/spans are unchanged."""
import hashlib,json,re
from pathlib import Path
from corpus import MESSENGERS
ROOT=Path(__file__).parent

def content_hash(rows):
    return hashlib.sha256(''.join(json.dumps({k:r[k] for k in ['id','text','intent','spans','family']},sort_keys=True,ensure_ascii=False)+'\n' for r in rows).encode()).hexdigest()
def audit():
    manifest=json.loads((ROOT/'data/manifest.json').read_text());log={}
    for split in ['train','validation','test']:
        path=ROOT/'data'/(split+'.jsonl');rows=[json.loads(s) for s in path.read_text().splitlines()]
        before=content_hash(rows);changed=0
        for r in rows:
            lang=r['template_language'];actual=lang
            if lang=='en' and re.search('[א-ת]',r['text']):actual='mixed'
            elif lang=='he':
                text=r['text']
                for messenger in sorted(MESSENGERS,key=len,reverse=True):text=text.replace(messenger,'')
                if re.search('[A-Za-z]',text):actual='mixed'
            changed+=r['language']!=actual;r['language']=actual
        assert content_hash(rows)==before
        path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in rows))
        manifest[split]['sha256']=hashlib.sha256(path.read_bytes()).hexdigest()
        log[split]={'metadata_rows_corrected':changed,'text_intent_span_family_sha256':before}
    manifest['language_metadata_audit']=log
    (ROOT/'data/manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n');print(json.dumps(log,indent=2))
if __name__=='__main__':audit()
