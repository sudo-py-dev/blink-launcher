"""Versioned synthetic task/rejection curriculum, with new frozen held-out families."""
import hashlib,json,random,re
from collections import Counter
from pathlib import Path
from common import ROOT,INTENTS,RISKS,LENGTH,tokens,legacy
from data_spec import POS,WRAP,OOD,AMB,QUERIES
NAMES={
'en':(['Rina','Matan','Tali','Shay','Neri','Omer','Dalia','Yaron','Gali','Sivan'],['Westbrook','Ashford','Oakley','Fairmont','Stonefield','Riverbend','Meadow','Pinewood','Hillcrest','Lakeshore']),
'he':(['רינה','מתן','טלי','שי','נרי','עומר','דליה','ירון','גלי','סיוון'],['רימון','שקד','אורן','ברוש','תאנה','זית','נחל','עמק','הר','חורשה']),
'ru':(['Марина','Олег','Инна','Роман','Лев','Алла','Зоя','Игорь','Нина','Юрий'],['Луговой','Озерный','Сосновый','Речной','Лесной','Горный','Береговой','Степной','Ясный','Полевой']),
'fr':(['Amélie','René','Lucie','Hugo','Maëlle','Pascal','Céline','Émile','Aline','Rémi'],['Després','Lavigne','Delorme','Lacombe','Dupré','Rivière','Fontaine','Desbois','Leroux','Valmont']),
'zh':(['安宁','小溪','若云','清禾','子墨','雨桐','书岚','明远','星澜','晓川'],['顾','苏','林','沈','许','周','叶','唐','白','陆'])}
APPS={
'en':(['Quiet','Bright','Rapid','Gentle','Fresh','Golden','Clear','Green','Autumn','Summer'],['Ledger','Radio','Reader','Canvas','Planner','Gallery','Journal','Timer','Sketch','Post']),
'he':(['שקט','בהיר','מהיר','עדין','רענן','זהוב','צלול','ירוק','סתווי','קיצי'],['פנקס','רדיו','קורא','לוח','מתכנן','גלריה','יומן','טיימר','ציור','דואר']),
'ru':(['Тихий','Светлый','Быстрый','Мягкий','Свежий','Золотой','Ясный','Зелёный','Осенний','Летний'],['Блокнот','Радио','Читатель','Холст','Планер','Альбом','Журнал','Таймер','Эскиз','Почтальон']),
'fr':(['Calme','Clair','Rapide','Doux','Frais','Doré','Net','Vert','Automnal','Estival'],['Carnet','Radio','Lecteur','Toile','Agenda','Galerie','Journal','Minuteur','Croquis','Courrier']),
'zh':(['静谧','明亮','迅捷','温柔','清新','金色','清澈','翠绿','秋日','夏日'],['账本','电台','阅读','画布','计划','相册','日记','计时','速写','信箱'])}
SPLITS={'train':(0,2,0,60),'validation':(2,4,60,80),'test':(4,6,80,100)}

def entities(lang,kind,split):
    first,last=(NAMES if kind=='contact' else APPS)[lang]
    values=[(b+a if lang=='zh' and kind=='contact' else a+b if lang=='zh' else a+' '+b) for a in first for b in last]
    random.Random(48610+(0 if kind=='contact' else 100)).shuffle(values)
    _,_,a,b=SPLITS[split];return values[a:b]
def values(lang,split,rng,mixed=False):
    app_lang=contact_lang=lang
    if mixed and lang in ['he','en']:app_lang=contact_lang='en' if lang=='he' else 'he'
    return {'app':rng.choice(entities(app_lang,'app',split)),'contact':rng.choice(entities(contact_lang,'contact',split)),
            'messenger':rng.choice(legacy.MESSENGERS),'setting':rng.choice(legacy.SETTINGS[lang]),'query':rng.choice(QUERIES[lang]),
            'phone':f'+1 202 555 01{rng.randrange(0 if split=="train" else 60 if split=="validation" else 80,60 if split=="train" else 80 if split=="validation" else 100):02d}'}
def rendered(template,v):return legacy.render(template,v)
def risks_for_old(r):
    if r['intent']!='unknown':return []
    f=r['family']
    if 'cancelled' in f:return ['cancellation']
    if 'negated' in f:return ['negation']
    i=int(f.split(':')[2]);return [{0:'negation',1:'cancellation',2:'negation',3:'multi_action',4:'unsupported',5:'unsupported'}[i]]
def build():
    directory=ROOT/'data'
    if (directory/'manifest.json').exists():raise SystemExit('Dataset already frozen; use a new version instead of overwriting it.')
    directory.mkdir(exist_ok=True);manifest={'version':3,'seed':20261112,'synthetic':True,'human_reviewed':False,'offset_unit':'Unicode codepoint; end exclusive','base':'v2 training only; v2 validation/test/review are not training sources','split_policy':'new authored family ranges and disjoint complete entity-name combinations fixed before expansion','limitations':['Assistant-authored synthetic data, not an independent human benchmark','Entity name combinations held out; many component words shared','Related semantic vocabulary shared across families','Russian contact grammar and fictional names require human review','Chinese means Simplified Mandarin only']}
    seen=set();allrows={}
    for split in SPLITS:
        rng=random.Random(20261112+list(SPLITS).index(split));rows={};a,b,_,_=SPLITS[split]
        def add(text,intent,spans,lang,family,risks,**extra):
            if len(tokens(text))+1>LENGTH:return
            if text in rows:return
            if text in seen:raise ValueError('Cross-split text: '+text)
            rows[text]={'id':hashlib.sha256(text.encode()).hexdigest()[:20],'text':text,'intent':intent,'spans':spans,'language':lang,'family':family,'risks':risks,'synthetic':True,'human_reviewed':False,**extra}
        if split=='train':
            for line in (ROOT.parent/'v2/data/train.jsonl').read_text().splitlines():
                r=json.loads(line);add(r['text'],r['intent'],r['spans'],r['language'],'legacy:'+r['family'],risks_for_old(r),source='v2_train')
        positive=[]
        for lang in POS:
            for intent,phrases in POS[lang].items():
                for family in range(a,b):
                    template=phrases.split('|')[family]
                    for i in range(64 if split=='train' else 24):
                        mixed=i%5==0 and lang in ['en','he'] and '{' in template
                        v=values(lang,split,rng,mixed);text,spans=rendered(template,v)
                        label_lang='mixed' if mixed and any(s['label'] in ['app','contact'] for s in spans) else lang
                        add(text,intent,spans,label_lang,f'{lang}:{intent}:new-{family}',[],template_language=lang)
                        positive.append((text,lang,label_lang,intent,f'{lang}:{intent}:new-{family}'))
                    # Same family, direct phone entity variant for calls/messages.
                    if intent in ['call_contact','message_contact'] and '{contact}' in template:
                        for _ in range(12):
                            v=values(lang,split,rng);text,spans=rendered(template.replace('{contact}','{phone}'),v)
                            add(text,intent,spans,lang,f'{lang}:{intent}:new-{family}',[],template_language=lang)
            for category in ['negation','cancellation','multi_action']:
                for family in range(a,b):
                    wrap=WRAP[lang][category][family]
                    for i in range(100 if split=='train' else 40):
                        intent=rng.choice(list(POS[lang]));other_intent=rng.choice([j for j in POS[lang] if j!=intent])
                        base=rng.randrange(a,b);other_base=rng.randrange(a,b)
                        c,_=rendered(POS[lang][intent].split('|')[base],values(lang,split,rng))
                        other,_=rendered(POS[lang][other_intent].split('|')[other_base],values(lang,split,rng))
                        text=wrap.format(command=c,other=other)
                        add(text,'unknown',[],lang,f'{lang}:risk:{category}:{family}:base{base}:other{other_base}',[category],template_language=lang)
            # Distinct unsupported/ambiguous semantic request families across splits.
            for category,source in [('unsupported',OOD),('ambiguous',AMB)]:
                for family in range(a*2,b*2):
                    text=source[lang][family]
                    add(text,'unknown',[],lang,f'{lang}:risk:{category}:direct-{family}',[category],template_language=lang)
        if split=='train':
            # Contrastive minimal pairs use training positive families exclusively.
            base=[r for r in list(rows.values()) if r['intent']!='unknown']
            for _ in range(6000):
                r=rng.choice(base);lang=r.get('template_language') or ('he' if re.search('[א-ת]',r['text']) else r['language'])
                if lang=='mixed':lang='he' if re.search('[א-ת]',r['text']) else 'en'
                if lang not in WRAP:continue
                category=rng.choice(['negation','cancellation']);family=rng.randrange(2)
                text=WRAP[lang][category][family].format(command=r['text'])
                add(text,'unknown',[],r['language'],r['family']+':risk-pair:'+category,[category],template_language=lang)
        ordered=list(rows.values());rng.shuffle(ordered);allrows[split]=ordered;seen.update(rows)
        path=directory/(split+'.jsonl');path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in ordered))
        manifest[split]={'count':len(ordered),'families':len({r['family'] for r in ordered}),'intents':dict(Counter(r['intent'] for r in ordered)),'risks':dict(Counter(k for r in ordered for k in r['risks'])),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
    # Full entity labels and family IDs are disjoint, even after minimal-pair augmentation.
    for x,y in [('train','validation'),('train','test'),('validation','test')]:
        names=lambda split:{s['text'] for r in allrows[split] for s in r['spans'] if s['label'] in ['app','contact']}
        assert not names(x)&names(y)
        assert not {r['family'] for r in allrows[x]}&{r['family'] for r in allrows[y]}
    review=ROOT.parent/'review/candidates.jsonl';manifest['human_review_candidates_sha256']=hashlib.sha256(review.read_bytes()).hexdigest()
    (directory/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n');print(json.dumps(manifest,indent=2))
if __name__=='__main__':build()
