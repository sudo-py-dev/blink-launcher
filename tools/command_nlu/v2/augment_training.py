"""Training-only contrastive negative curriculum. Never touches validation/test/review."""
import hashlib,json,random
from pathlib import Path
from corpus import TEXT,PREFIX,SETTINGS,MESSENGERS,pool,render,tokens,LENGTH
ROOT=Path(__file__).parent
EXTRA={
'en':{
'open_app':['could you bring {app} up','I need to use the app {app}','would you launch the application {app}'],
'open_setting':['bring up the settings page for {setting}','I would like to see the {setting} panel','find the {setting} controls in settings'],
'call_contact':['could you place a call to {contact}','I need to phone {contact}','please make a phone call to {contact}'],
'message_contact':['could you message {contact} via {messenger}','I need to text {contact} using {messenger}','please open a message to {contact} on {messenger}'],
'search_web':['could you find web information on {query}','I need to look up {query} on the web','please find search results for {query}']},
'he':{
'open_app':['אפשר שתפתח לי את {app}','אני צריך להשתמש באפליקציה {app}','בבקשה תציג את היישום {app}'],
'open_setting':['תפתחי את אפשרויות ההגדרות של {setting}','אני צריך את לוח ההגדרות של {setting}','אפשר לראות את מסך ההגדרות של {setting}'],
'call_contact':['אפשר לחייג ל{contact}','אני צריך להתקשר אל {contact}','תתקשרי בבקשה אל {contact}'],
'message_contact':['אפשר לכתוב ל{contact} ב{messenger}','אני צריך לשלוח מסרון ל{contact}','בבקשה תפתח שיחת הודעות עם {contact} דרך {messenger}'],
'search_web':['אפשר למצוא ברשת מידע על {query}','אני צריך לחפש מידע על {query}','בבקשה תציגי תוצאות מהאינטרנט עבור {query}']},
'ru':{
'open_app':['мне нужно использовать {app}','пожалуйста перейди в приложение {app}'],
'open_setting':['мне нужно посмотреть параметры {setting}','открой пожалуйста панель параметров {setting}'],
'call_contact':['мне нужно позвонить {contact}','пожалуйста начни телефонный звонок {contact}'],
'message_contact':['мне нужно написать {contact} в {messenger}','пожалуйста создай сообщение для {contact} через {messenger}'],
'search_web':['мне нужно найти {query} в интернете','пожалуйста покажи веб результаты для {query}']},
'fr':{
'open_app':['j’ai besoin d’utiliser {app}','je voudrais lancer l’application {app}'],
'open_setting':['j’ai besoin de voir les options de {setting}','je voudrais afficher le panneau {setting}'],
'call_contact':['j’ai besoin de téléphoner à {contact}','je voudrais passer un appel à {contact}'],
'message_contact':['j’ai besoin d’écrire à {contact} via {messenger}','je voudrais envoyer un texto à {contact} avec {messenger}'],
'search_web':['j’ai besoin de rechercher {query} sur le web','je voudrais trouver des résultats internet sur {query}']},
'zh':{
'open_app':['我需要使用应用{app}','帮忙进入{app}'],
'open_setting':['我需要查看{setting}的选项','帮忙打开{setting}设置面板'],
'call_contact':['我需要呼叫{contact}','帮忙打电话给{contact}'],
'message_contact':['我需要通过{messenger}联系{contact}','帮忙给{contact}发送消息'],
'search_web':['我需要在网络上查询{query}','帮忙找出{query}的搜索结果']}}
NEGATE={'en':{'open':'do not open','call':'do not call','message':'do not message','search the web for':'do not search the web for'},'he':{'פתח את':'אל תפתח את','התקשר ל':'אל תתקשר ל','שלח הודעה ל':'אל תשלח הודעה ל','חפש באינטרנט':'אל תחפש באינטרנט'},'ru':{'открой':'не открывай','позвони':'не звони','напиши':'не пиши','найди в интернете':'не ищи в интернете'},'fr':{'ouvre':'n’ouvre pas','appelle':'n’appelle pas','écris à':'n’écris pas à','cherche sur internet':'ne cherche pas sur internet'},'zh':{'打开':'不要打开','给':'不要给','上网搜索':'不要上网搜索'}}
CANCEL={'en':' actually stop and cancel this request','he':' רגע תעצור ותבטל את הבקשה','ru':' стой отмени этот запрос','fr':' attends arrête et annule cette demande','zh':'等等停止并取消这个请求'}

def augment():
    path=ROOT/'data/train.jsonl';rows=[json.loads(s) for s in path.read_text().splitlines()];rows=[r for r in rows if not r.get('curriculum')]
    rng=random.Random(20261108);extra=[]
    for lang,intents in EXTRA.items():
        for intent,templates in intents.items():
            for ti,template in enumerate(templates):
                for _ in range(50):
                    values={'app':rng.choice(pool(0,lang,'app')),'contact':rng.choice(pool(0,lang,'contact')),'setting':rng.choice(SETTINGS[lang]),'messenger':rng.choice(MESSENGERS)}
                    values['query']=rng.choice(SETTINGS[lang])+' '+rng.choice(pool(0,lang,'app'))
                    text,spans=render(template,values)
                    extra.append({'text':text,'spans':spans,'intent':intent,'language':lang,'template_language':lang,'family':f'{lang}:{intent}:curriculum-{ti}','curriculum':True})
    positives=[r for r in rows if r['intent'] in ['open_app','call_contact','message_contact','search_web']]
    rng.shuffle(positives)
    for r in positives[:2400]:
        lang=r['template_language'];text=r['text']
        if rng.random()<.5:
            # Negate only a grammatical imperative at its beginning; skip filler forms.
            match=next(((a,b) for a,b in NEGATE[lang].items() if text.startswith(a)),None)
            if not match:continue
            text=match[1]+text[len(match[0]):];category='negated'
        else:text+=CANCEL[lang];category='cancelled'
        extra.append({'text':text,'spans':[],'intent':'unknown','language':r['language'],'template_language':lang,'family':r['family']+':'+category,'curriculum':True})
    unique={r['text']:r for r in rows}
    for r in extra:
        assert len(tokens(r['text']))+1<=LENGTH
        r.update(id=hashlib.sha256(r['text'].encode()).hexdigest()[:20],synthetic=True,human_reviewed=False)
        unique.setdefault(r['text'],r)
    ordered=list(unique.values());rng.shuffle(ordered);path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in ordered))
    manifest=json.loads((ROOT/'data/manifest.json').read_text());manifest['training_curriculum_version']=1
    from collections import Counter
    manifest['train']={'count':len(ordered),'per_intent':dict(Counter(r['intent'] for r in ordered)),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
    (ROOT/'data/manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n');print(manifest['train'])
if __name__=='__main__':augment()
