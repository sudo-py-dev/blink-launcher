"""Add licensed MASSIVE examples from clearly unsupported domains before any fitting.
Original source partitions/parallel IDs are retained. Blink labels are automatic,
not independently reviewed. No private/user contacts are read or transmitted.
"""
import hashlib,json,random,re,tarfile,urllib.request
from pathlib import Path
from collections import Counter
from common import ROOT,tokens,LENGTH
URL='https://amazon-massive-nlu-dataset.s3.amazonaws.com/amazon-massive-dataset-1.0.tar.gz'
LOCALES={'en-US':'en','he-IL':'he','ru-RU':'ru','fr-FR':'fr','zh-CN':'zh'}
DOMAINS={'general_joke','general_quirky','iot_wemo_on','iot_wemo_off','iot_hue_lighton','iot_hue_lightoff','iot_hue_lightdim','iot_hue_lightchange','iot_hue_lightup','iot_cleaning','takeaway_order','transport_ticket','transport_taxi','transport_query','transport_traffic','cooking_recipe','cooking_query','calendar_set','calendar_remove','calendar_query','email_addcontact','email_sendemail','lists_createoradd','lists_remove','social_post','news_query','weather_query','qa_factoid','qa_currency','qa_definition','qa_maths','qa_stock','alarm_set','alarm_remove','alarm_query'}
ACTION=re.compile(r'\b(open|launch|search|look up|call|dial|text|message)\b|פתח|תפתח|התקשר|חייג|חפש|הודעה|открой|запусти|позвони|набери|поищи|найди|сообщен|ouvre|lance|recherche|cherche|appelle|message|texto|打开|启动|搜索|打电话|发消息|短信',re.I)
if __name__=='__main__':
    manifest_path=ROOT/'data/manifest.json';manifest=json.loads(manifest_path.read_text())
    if manifest.get('massive'):raise SystemExit('Outliers already frozen.')
    if list((ROOT/'work').glob('*features*')):raise SystemExit('Refusing dataset edits after teacher feature generation.')
    work=ROOT/'work/massive';work.mkdir(parents=True,exist_ok=True);archive=work/'massive-1.0.tar.gz'
    if not archive.exists():
        with urllib.request.urlopen(URL,timeout=60) as source,archive.open('wb') as target:
            while block:=source.read(2**20):target.write(block)
    imported={s:[] for s in ['train','validation','test']};original={};source_metadata={}
    for split in imported:original[split]=[json.loads(s) for s in (ROOT/'data'/(split+'.jsonl')).read_text().splitlines()]
    seen={r['text'] for rows in original.values() for r in rows}
    with tarfile.open(archive,'r:gz') as tar:
        license_member=next(m for m in tar.getmembers() if Path(m.name).name=='LICENSE')
        license_text=tar.extractfile(license_member).read().decode();assert 'Attribution 4.0' in license_text
        (ROOT/'MASSIVE-LICENSE.txt').write_text(license_text)
        for locale,language in LOCALES.items():
            member=next(m for m in tar.getmembers() if Path(m.name).name==locale+'.jsonl')
            lines=tar.extractfile(member).read().decode().splitlines();by_split={s:[] for s in imported}
            for line in lines:
                row=json.loads(line);intent=row['intent'];text=row['utt'];annotation=row['annot_utt']
                split={'train':'train','dev':'validation','test':'test'}[row['partition']]
                if intent not in DOMAINS or ACTION.search(text):continue
                if re.search(r'\[(person|contact|relation|email_address|email_contact)\s*:',annotation,re.I):continue
                if '@' in text or re.search(r'\d[\d\s-]{6,}\d',text):continue
                if len(tokens(text))+1>LENGTH or text in seen:continue
                by_split[split].append(row)
            for split,limit in [('train',1500),('validation',300),('test',300)]:
                rows=sorted(by_split[split],key=lambda r:hashlib.sha256((str(r['id'])+':20261112').encode()).hexdigest())
                for row in rows:
                    if len([r for r in imported[split] if r['language']==language])>=limit:break
                    text=row['utt']
                    if text in seen:continue
                    seen.add(text);imported[split].append({'id':f'massive-1.0:{locale}:{row["id"]}','text':text,'intent':'unknown','spans':[],'language':language,'family':'massive:'+str(row['id']),'risks':['unsupported'],'synthetic':False,'human_reviewed':False,'source_human_localized':True,'source':'MASSIVE 1.0','source_intent':row['intent'],'source_partition':row['partition'],'source_locale':locale,'license':'CC-BY-4.0','mapping':'automatically mapped unsupported domain; Blink task mapping not human reviewed'})
                print(locale,split,sum(r['language']==language for r in imported[split]),flush=True)
    (ROOT/'data/synthetic-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
    for split,rows in original.items():
        rows+=imported[split];random.Random(20261112).shuffle(rows)
        path=ROOT/'data'/(split+'.jsonl');path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in rows))
        manifest[split]={'count':len(rows),'families':len({r['family'] for r in rows}),'intents':dict(Counter(r['intent'] for r in rows)),'risks':dict(Counter(k for r in rows for k in r['risks'])),'outlier_count':len(imported[split]),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
    manifest['massive']={'url':URL,'archive_sha256':hashlib.sha256(archive.read_bytes()).hexdigest(),'license':'CC-BY-4.0','attribution':'Jack FitzGerald et al., MASSIVE: A 1M-Example Multilingual Natural Language Understanding Dataset with 51 Typologically-Diverse Languages (2022), Amazon Science; https://github.com/alexa/massive; https://arxiv.org/abs/2204.08582','changes':'Subsampled five locales, filtered unsupported domains and potential contact/email data; remapped to Blink unknown/unsupported; source partitions retained. Blink mappings are NOT independently human reviewed.'}
    manifest['synthetic']=False;manifest['mixed_provenance']=True
    manifest_path.write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n');print('DATA_FROZEN',[(s,manifest[s]['count']) for s in imported],flush=True)
