"""Locally authored synthetic multilingual curriculum; independent human review pending.
Each list: first 6 train families, next 2 validation, final 2 frozen test.
No human-review candidates are read. Splits precede instantiation/augmentation.
"""
import hashlib,json,random,re
from pathlib import Path
INTENTS=['open_app','open_setting','open_launcher_settings','call_contact','message_contact','search_web','home','help','unknown']
KINDS=['app','contact','setting','messenger','phone','query']
SLOTS=['O']+[p+'-'+k for k in KINDS for p in ['B','I']]
TOKEN=re.compile(r'[א-ת\u0591-\u05c7]|[\u3400-\u9fff]|(?:(?![א-ת\u0591-\u05c7\u3400-\u9fff])[^\W_])+|[^\w\s]',re.UNICODE)
LENGTH=64

TOKENIZER='character-v2'
def tokens(text):
    ts=[(m.group().lower(),m.start(),m.end()) for m in TOKEN.finditer(text)]
    if TOKENIZER=='character-v2':return ts
    result=[];i=0
    while i<len(ts):
        word,a,b=ts[i]
        if re.fullmatch(r'[א-ת\u0591-\u05c7]',word):
            j=i+1
            while j<len(ts) and ts[j][1]==b and re.fullmatch(r'[א-ת\u0591-\u05c7]',ts[j][0]):
                b=ts[j][2];j+=1
            result.append((text[a:a+1].lower(),a,a+1))
            if b>a+1:result.append((text[a+1:b].lower(),a+1,b))
            i=j
        else:result.append(ts[i]);i+=1
    return result
# '|' separates authored families, not random split examples.
TEXT={
'en':{
'open_app':'open {app}|launch {app}|start {app} for me|please bring up {app}|I want to use {app}|can you open {app}|take me into {app}|I need to launch {app}|would you start the {app} app|bring the {app} application up',
'open_setting':'open {setting} settings|show settings for {setting}|take me to {setting} settings|I need the {setting} settings page|please show the {setting} panel|go to the settings for {setting}|can you open settings for {setting}|bring up the {setting} controls|I want to see settings for {setting}|show me where the {setting} settings are',
'open_launcher_settings':'open blink settings|show launcher settings|take me to blink preferences|I need the launcher settings|please show blink configuration|go to launcher preferences|can you open blink configuration|bring up settings for the launcher|I want to see blink settings|show me the launcher preferences page',
'call_contact':'call {contact}|dial {contact}|phone {contact} please|make a call to {contact}|I want to call {contact}|please dial {phone}|can you phone {contact}|start a call to {contact}|would you call {contact} for me|I need to dial {phone}',
'message_contact':'message {contact}|text {contact} on {messenger}|send a message to {contact} via {messenger}|I want to text {contact}|send a text to {phone}|please message {contact} using {messenger}|can you send {contact} a message on {messenger}|start a chat with {contact} via {messenger}|would you text {contact} for me|I need to send a message to {phone}',
'search_web':'search the web for {query}|look up {query}|find {query} online|please search for {query}|I want to search for {query}|web search {query}|can you look up {query} online|show web results for {query}|would you search the internet for {query}|I need information online about {query}',
'home':'go home|return to home|show the home screen|back to the home screen|please go back home|take me home|can you return to home|bring up the home screen|I want to go to the home screen|return me to the home screen please',
'help':'help|show commands|what commands are available|please show voice command help|I need help with commands|list voice commands|can you show available voice commands|tell me which commands I can use|I want help using voice commands|show me the list of supported commands',
'unknown':'do not open {app}|cancel the call to {contact}|never message {contact}|open {app} and call {contact}|delete all my photos|buy me a train ticket|do not call {contact} now|open {app} actually cancel it|please never launch {app}|call {contact} then message {contact}'},
'he':{
'open_app':'פתח את {app}|תפתח {app}|תפעיל את האפליקציה {app}|בבקשה פתח לי {app}|אני רוצה לפתוח את {app}|אפשר לפתוח את {app}|קח אותי אל {app}|תפתחי את היישום {app}|אני צריך שתפתח את {app}|תציג לי את האפליקציה {app}',
'open_setting':'פתח הגדרות {setting}|תציג את ההגדרות של {setting}|קח אותי להגדרות {setting}|אני רוצה את הגדרות {setting}|בבקשה פתח את לוח {setting}|גש לעמוד ההגדרות של {setting}|אפשר לפתוח הגדרות של {setting}|תראה לי את אפשרויות {setting}|אני צריך לראות את הגדרות {setting}|תפתחי לי את העמוד של הגדרות {setting}',
'open_launcher_settings':'פתח הגדרות בלינק|תציג הגדרות משגר|קח אותי להגדרות של בלינק|אני רוצה לשנות הגדרות של המשגר|בבקשה פתח את העדפות בלינק|גש להגדרות משגר בלינק|אפשר לפתוח את הגדרות המשגר|תראי את ההעדפות של בלינק|אני צריך לראות הגדרות בלינק|תפתחי לי את עמוד ההגדרות של המשגר',
'call_contact':'התקשר ל{contact}|תתקשר אל {contact}|חייג אל {contact}|בבקשה צלצל ל{contact}|אני רוצה להתקשר ל{contact}|חייג למספר {phone}|אפשר להתקשר אל {contact}|תתחיל שיחה עם {contact}|אני צריך שתתקשר ל{contact}|תתקשרי למספר {phone}',
'message_contact':'שלח הודעה ל{contact}|תשלח ל{contact} הודעה ב{messenger}|שלחי הודעה אל {contact} דרך {messenger}|אני רוצה לשלוח הודעה ל{contact}|שלח מסרון למספר {phone}|בבקשה שלח הודעה ל{contact} באמצעות {messenger}|אפשר לשלוח ל{contact} הודעה דרך {messenger}|פתח שיחה עם {contact} ב{messenger}|אני צריך שתשלח הודעה ל{contact}|תשלחי מסרון אל {phone}',
'search_web':'חפש באינטרנט {query}|תחפש {query}|מצא ברשת {query}|בבקשה חפש מידע על {query}|אני רוצה לחפש {query}|תעשה חיפוש ברשת על {query}|אפשר לחפש באינטרנט {query}|תציג תוצאות חיפוש על {query}|אני צריך שתמצא באינטרנט {query}|תמצאי לי מידע ברשת על {query}',
'home':'חזור הביתה|תחזור למסך הבית|תציג את מסך הבית|קח אותי למסך הבית|בבקשה חזור לבית|אני רוצה לחזור הביתה|אפשר לחזור למסך הבית|תראי לי את מסך הבית|אני צריך שתפתח את מסך הבית|תחזיר אותי למסך הבית בבקשה',
'help':'עזרה|תציג פקודות|אילו פקודות זמינות|בבקשה תראה עזרה לפקודות קוליות|אני צריך עזרה עם פקודות|רשימת פקודות קוליות|אפשר להציג פקודות קוליות זמינות|תגיד לי באילו פקודות אפשר להשתמש|אני רוצה עזרה בשימוש בפקודות|תראי לי רשימה של הפקודות הנתמכות',
'unknown':'אל תפתח את {app}|בטל שיחה אל {contact}|אל תשלח הודעה ל{contact}|פתח {app} וגם התקשר ל{contact}|מחק את כל התמונות שלי|קנה לי כרטיס לרכבת|אל תתקשר ל{contact} עכשיו|פתח {app} בעצם תבטל|בבקשה אל תפעיל את {app}|התקשר ל{contact} ואז שלח הודעה ל{contact}'},
'ru':{
'open_app':'открой {app}|запусти {app}|покажи приложение {app}|пожалуйста открой {app}|я хочу открыть {app}|можешь запустить {app}|перейди в {app}|мне нужно приложение {app}|открой пожалуйста приложение {app}|я хочу использовать {app}',
'open_setting':'открой настройки {setting}|покажи параметры {setting}|перейди к настройкам {setting}|мне нужны настройки {setting}|пожалуйста покажи панель {setting}|найди страницу настроек {setting}|можешь открыть параметры {setting}|покажи страницу {setting} в настройках|я хочу посмотреть настройки {setting}|мне нужно открыть панель настроек {setting}',
'open_launcher_settings':'открой настройки Blink|покажи параметры лаунчера|перейди к настройкам Blink|мне нужны настройки лаунчера|пожалуйста покажи настройки Blink|открой параметры домашнего экрана Blink|можешь открыть настройки лаунчера|покажи страницу параметров Blink|я хочу посмотреть настройки Blink|мне нужно открыть параметры лаунчера',
'call_contact':'позвони {contact}|набери {contact}|сделай звонок {contact}|пожалуйста позвони {contact}|я хочу позвонить {contact}|набери номер {phone}|можешь позвонить {contact}|начни звонок {contact}|позвони пожалуйста контакту {contact}|мне нужно набрать {phone}',
'message_contact':'напиши {contact}|отправь сообщение {contact} через {messenger}|напиши {contact} в {messenger}|я хочу отправить сообщение {contact}|отправь СМС на {phone}|пожалуйста напиши {contact} через {messenger}|можешь отправить сообщение {contact} в {messenger}|открой чат с {contact} через {messenger}|напиши пожалуйста контакту {contact}|мне нужно отправить СМС на {phone}',
'search_web':'найди в интернете {query}|поищи {query}|покажи результаты поиска {query}|пожалуйста найди {query} в сети|я хочу поискать {query}|сделай поиск в интернете по запросу {query}|можешь поискать {query} онлайн|найди информацию в сети о {query}|поищи пожалуйста в интернете {query}|мне нужна информация из интернета о {query}',
'home':'вернись домой|открой главный экран|покажи домашний экран|перейди на главный экран|пожалуйста вернись на домашний экран|я хочу на главный экран|можешь вернуться домой|покажи мне главный экран|верни меня пожалуйста домой|мне нужно вернуться на главный экран',
'help':'помощь|покажи команды|какие команды доступны|пожалуйста покажи справку по командам|мне нужна помощь с голосовыми командами|список голосовых команд|можешь показать доступные команды|расскажи какие команды можно использовать|покажи мне пожалуйста список команд|мне нужна справка по голосовым командам',
'unknown':'не открывай {app}|отмени звонок {contact}|не отправляй сообщение {contact}|открой {app} и позвони {contact}|удали все мои фотографии|купи билет на поезд|не звони {contact} сейчас|открой {app} нет отмена|пожалуйста не запускай {app}|позвони {contact} затем напиши {contact}'},
'fr':{
'open_app':'ouvre {app}|lance {app}|démarre {app}|ouvre moi {app} s’il te plaît|je veux ouvrir {app}|peux tu lancer {app}|va dans {app}|j’ai besoin de {app}|ouvre l’application {app} pour moi|je voudrais utiliser {app}',
'open_setting':'ouvre les réglages de {setting}|montre les paramètres de {setting}|va aux réglages de {setting}|je veux les paramètres de {setting}|affiche le panneau {setting}|ouvre la page des réglages de {setting}|peux tu ouvrir les paramètres de {setting}|montre moi les options de {setting}|je voudrais voir les réglages de {setting}|j’ai besoin de la page des paramètres de {setting}',
'open_launcher_settings':'ouvre les réglages de Blink|montre les paramètres du lanceur|va aux réglages Blink|je veux les paramètres du lanceur|affiche les préférences de Blink|ouvre la configuration du lanceur Blink|peux tu ouvrir la configuration de Blink|montre moi les préférences du lanceur|je voudrais voir les réglages du lanceur|j’ai besoin de la page des paramètres de Blink',
'call_contact':'appelle {contact}|compose le numéro de {contact}|passe un appel à {contact}|appelle {contact} s’il te plaît|je veux appeler {contact}|compose le {phone}|peux tu appeler {contact}|lance un appel à {contact}|appelle le contact {contact} pour moi|j’ai besoin de composer le {phone}',
'message_contact':'écris à {contact}|envoie un message à {contact} sur {messenger}|envoie un texto à {contact} via {messenger}|je veux écrire à {contact}|envoie un SMS au {phone}|écris à {contact} avec {messenger} s’il te plaît|peux tu envoyer un message à {contact} via {messenger}|ouvre une discussion avec {contact} sur {messenger}|envoie un message au contact {contact} pour moi|j’ai besoin d’envoyer un SMS au {phone}',
'search_web':'cherche sur internet {query}|recherche {query}|trouve {query} en ligne|cherche {query} sur le web s’il te plaît|je veux rechercher {query}|fais une recherche internet sur {query}|peux tu rechercher {query} en ligne|affiche les résultats web pour {query}|cherche pour moi sur internet {query}|j’ai besoin d’informations en ligne sur {query}',
'home':'retourne à l’accueil|affiche l’écran d’accueil|reviens à l’écran principal|va à l’accueil|retourne à l’accueil s’il te plaît|je veux revenir à l’accueil|peux tu revenir à l’écran d’accueil|montre moi l’écran principal|ramène moi à l’accueil s’il te plaît|j’ai besoin de retourner à l’écran d’accueil',
'help':'aide|montre les commandes|quelles commandes sont disponibles|affiche l’aide des commandes vocales|je veux de l’aide pour les commandes|liste des commandes vocales|peux tu afficher les commandes disponibles|dis moi quelles commandes utiliser|montre moi la liste des commandes prises en charge|j’ai besoin d’aide avec les commandes vocales',
'unknown':'n’ouvre pas {app}|annule l’appel à {contact}|n’envoie pas de message à {contact}|ouvre {app} et appelle {contact}|supprime toutes mes photos|achète un billet de train|n’appelle pas {contact} maintenant|ouvre {app} finalement annule|ne lance jamais {app} s’il te plaît|appelle {contact} puis écris à {contact}'},
'zh':{
'open_app':'打开{app}|启动{app}|请打开{app}|我要使用{app}|帮我启动{app}|进入{app}应用|能打开{app}吗|我需要启动{app}|请帮我打开{app}这个应用|我想进入{app}',
'open_setting':'打开{setting}设置|显示{setting}选项|进入{setting}设置页面|我要查看{setting}设置|请打开{setting}面板|帮我找到{setting}的设置|能打开{setting}选项吗|我需要{setting}设置页面|请显示{setting}的设置选项|我想进入{setting}的设置',
'open_launcher_settings':'打开Blink设置|显示启动器设置|进入Blink偏好设置|我要查看启动器设置|请打开Blink配置|帮我找到Blink启动器的设置|能打开启动器选项吗|我需要Blink设置页面|请显示启动器的设置选项|我想进入Blink的设置',
'call_contact':'给{contact}打电话|拨打{contact}的电话|请呼叫{contact}|我要打电话给{contact}|帮我拨通{contact}|拨打号码{phone}|能给{contact}打电话吗|开始呼叫{contact}|请帮我呼叫联系人{contact}|我需要拨打{phone}',
'message_contact':'给{contact}发消息|通过{messenger}给{contact}发消息|用{messenger}给{contact}发短信|我要给{contact}发消息|给号码{phone}发短信|请通过{messenger}联系{contact}|能用{messenger}给{contact}发消息吗|打开与{contact}的{messenger}聊天|请帮我给联系人{contact}发消息|我需要给{phone}发短信',
'search_web':'上网搜索{query}|搜索{query}|在网上查找{query}|我要查询{query}|请在网络上搜索{query}|帮我搜索关于{query}的信息|能在线查找{query}吗|显示{query}的网页结果|请帮我在网上查询{query}|我需要有关{query}的网络信息',
'home':'返回主屏幕|回到桌面|显示主屏幕|打开主屏幕|请回到桌面|帮我返回首页桌面|能返回主屏幕吗|我需要回到桌面|请帮我显示主屏幕|我想返回手机桌面',
'help':'帮助|显示命令|有哪些可用命令|显示语音命令帮助|我要查看命令说明|列出语音命令|能显示可用的语音命令吗|告诉我可以使用哪些命令|请帮我列出支持的命令|我需要语音命令的帮助',
'unknown':'不要打开{app}|取消给{contact}的电话|不要给{contact}发消息|打开{app}然后给{contact}打电话|删除我的所有照片|买一张火车票|现在不要呼叫{contact}|打开{app}算了取消|请不要启动{app}|给{contact}打电话然后发消息'}
}
MESSENGERS=['WhatsApp','WhatsApp Business','Telegram','Telegram X','Telegram Web','Signal']
SETTINGS={'en':['wifi','bluetooth','battery','display','volume','privacy','location','storage'], 'he':['וייפיי','בלוטוס','סוללה','תצוגה','עוצמת קול','פרטיות','מיקום','אחסון'], 'ru':['Wi-Fi','Bluetooth','батареи','экрана','громкости','конфиденциальности','местоположения','памяти'], 'fr':['Wi-Fi','Bluetooth','batterie','écran','volume','confidentialité','localisation','stockage'], 'zh':['无线网络','蓝牙','电池','显示','音量','隐私','位置','存储']}
PREFIX={'en':['','please ','hey Blink, ','could you please '], 'he':['','בבקשה ','היי בלינק, ','אפשר בבקשה '], 'ru':['','пожалуйста ','Blink, '], 'fr':['','s’il te plaît ','Blink, '], 'zh':['','请','Blink，']}
# Different syllable/character pools per split; no real people's data.
SYLLABLES=[['bex','dov','fip','guk','hav','jex','kiv','lun','mep','nuv','paz','rok'],['saf','teb','vok','wim','yaz','zef'],['cub','dem','fis','gom','hup','jor']]
HE=[list('אבגדהוזחטיכל'),list('מנסעפצ'),list('קרשתךם')]
ZH=[list('星云蓝河青竹风月石雨白山'),list('金木水火土光'),list('红紫银绿林海')]

def pool(split,lang,kind,count=120):
    out=[];rng=random.Random(9181+split+(0 if kind=='app' else 200))
    for _ in range(count*30):
        if lang=='zh':v=''.join(rng.choices(ZH[split],k=4))
        elif lang=='he':v=''.join(rng.choices(HE[split],k=4))+' '+''.join(rng.choices(HE[split],k=4))
        else:v=''.join(rng.choices(SYLLABLES[split],k=2)).title()+' '+''.join(rng.choices(SYLLABLES[split],k=2)).title()
        if v not in out:out.append(v)
        if len(out)==count:break
    return out

def render(template,values):
    text='';spans=[];pos=0
    for m in re.finditer(r'\{(\w+)\}',template):
        text+=template[pos:m.start()];v=values[m[1]];a=len(text);text+=v
        spans.append({'label':m[1],'start':a,'end':len(text),'text':v});pos=m.end()
    return text+template[pos:],spans

def generate(root):
    root=Path(root);root.mkdir(exist_ok=True,parents=True)
    manifest={'version':2,'seed':20261107,'synthetic':True,'human_reviewed':False,'languages':['he','en','ru','fr','zh','mixed'],'offset_unit':'codepoint','split_policy':'authored template families and fictional app/contact pools held out before augmentation','limitations':['Synthetic grammar coverage, not independently reviewed natural-language generalization','Related semantic vocabulary shared across families; no claim of zero lexical overlap','Russian/French fictional names do not model all grammatical inflections','Chinese is Simplified Mandarin only']}
    for si,split in enumerate(['train','validation','test']):
        rng=random.Random(20261107+si);rows={};counts={}
        indices=range(6) if si==0 else range(6+(si-1)*2,8+(si-1)*2)
        for lang in TEXT:
            apps=pool(si,lang,'app');contacts=pool(si,lang,'contact')
            for intent in INTENTS:
                for family in indices:
                    template=TEXT[lang][intent].split('|')[family]
                    # Repeat high-variation families, but do NOT pad duplicate no-entity rows.
                    for i in range(64 if si==0 else 24):
                        values={'app':rng.choice(apps),'contact':rng.choice(contacts),'setting':rng.choice(SETTINGS[lang]),'messenger':rng.choice(MESSENGERS), 'phone':f'+1 202 555 {rng.randrange(1000,9999)}', 'query':rng.choice(SETTINGS[lang])+' '+rng.choice(apps)}
                        if i%5==0 and lang in ['he','en']:
                            other='en' if lang=='he' else 'he';values['app']=rng.choice(pool(si,other,'app',12));values['contact']=rng.choice(pool(si,other,'contact',12))
                            language='mixed'
                        else:language=lang
                        if si==0:
                            template2=rng.choice(PREFIX[lang])+template
                            # Input ASR-style punctuation/case variation, before span rendering.
                            if i%7==0:template2=template2.replace('please','pleese').replace('בבקשה','בבקשהה').replace('пожалуйста','пожалуста')
                        else:template2=template
                        text,spans=render(template2,values)
                        if intent=='unknown':spans=[]
                        if len(tokens(text))+1>LENGTH:raise ValueError(text)
                        if text in rows:continue
                        row={'id':hashlib.sha256(text.encode()).hexdigest()[:20],'language':language,'template_language':lang,'intent':intent,'text':text,'spans':spans,'family':f'{lang}:{intent}:{family}','synthetic':True,'human_reviewed':False}
                        rows[text]=row;counts[intent]=counts.get(intent,0)+1
        ordered=list(rows.values());rng.shuffle(ordered)
        path=root/(split+'.jsonl');path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in ordered))
        manifest[split]={'count':len(ordered),'per_intent':counts,'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
    (root/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
    return manifest
if __name__=='__main__':print(json.dumps(generate(Path(__file__).parent/'data'),indent=2))
