"""Version 1 synthetic pilot. Families and fictional entity pools split BEFORE expansion."""
import hashlib
import json
import random
import re
from pathlib import Path

INTENTS = ['open_app','open_setting','open_launcher_settings','call_contact','message_contact','search_web','home','help','unknown']
SLOTS = ['O'] + [p+'-'+s for s in ['app','contact','setting','messenger','phone','query'] for p in ['B','I']]
TOKEN = re.compile(r"\+?\d[\d()\-]*|[א-ת\u0591-\u05c7]|[A-Za-z]+|[^\w\s]", re.UNICODE)
# Each row is a distinct authored family, not a random row split.
FAMILIES = {
 'open_app': [('open {app}','פתח את {app}'),('launch {app}','תפתח {app}'),('bring up {app}','גש אל {app}')],
 'open_setting': [('open settings for {setting}','פתח הגדרות {setting}'),('{setting} settings','הגדרות של {setting}'),('show the {setting} settings','תציג הגדרות {setting}')],
 'call_contact': [('call {contact}','התקשר ל{contact}'),('dial {contact}','תחייג אל {contact}'),('place a call to {contact}','תתקשרי ל{contact}')],
 'message_contact': [('message {contact} on {messenger}','שלח הודעה ל{contact} ב{messenger}'),('text {contact} via {messenger}','תשלח הודעה אל {contact} דרך {messenger}'),('send a message to {contact} using {messenger}','שלחי ל{contact} הודעה דרך {messenger}')],
 'search_web': [('search for {query}','חפש {query}'),('look up {query}','תחפש {query}'),('find online {query}','חפש באינטרנט {query}')],
 'open_launcher_settings': [('open blink settings','פתח הגדרות בלינק'),('launcher settings','הגדרות המשגר'),('show launcher settings','תציג הגדרות המשגר')],
 'home': [('go home','מסך הבית'),('home','בית'),('return home','חזור למסך הבית')],
 'help': [('help','עזרה'),('commands','פקודות'),('show available commands','תציג פקודות זמינות')],
 'unknown': [('do not open {app}','אל תפתח {app}'),('cancel call {contact}','בטל התקשרות ל{contact}'),('open {app} and call {contact}','פתח {app} וגם התקשר ל{contact}')],
}
POOLS = [
 {'app':['Amber Notes','Copper Maps','יומן ענבר','מפת נחושת'], 'contact':['Mira Cedar','Noam Birch','מירה ארז','נועם ליבנה'], 'setting':['wifi','bluetooth','וייפיי','בלוטוס'], 'query':['weather in Haifa','coffee recipes','מזג אוויר בחיפה','מתכון לקפה']},
 {'app':['Silver Clock','שעון כסף'], 'contact':['Lior Willow','ליאור ערבה'], 'setting':['battery','סוללה'], 'query':['train schedules','לוח רכבות']},
 {'app':['Violet Atlas','אטלס סגול'], 'contact':['Tamar Elm','תמר אולמוס'], 'setting':['display','תצוגה'], 'query':['lunar phases','מופעי ירח']},
]
MESSENGERS=['WhatsApp','Telegram','Signal','WhatsApp Business','Telegram X','Telegram Web','וואטסאפ','טלגרם','סיגנל']

def tokens(text):
    return [(m.group().lower(), m.start(), m.end()) for m in TOKEN.finditer(text)]

def render(template, values):
    text, spans, pos = '', [], 0
    for m in re.finditer(r'\{(\w+)\}', template):
        text += template[pos:m.start()]
        value = values[m[1]]
        start = len(text); text += value
        spans.append({'label':m[1], 'start':start, 'end':len(text), 'text':value})
        pos = m.end()
    return text + template[pos:], spans

def generate(destination, per_split=1000):
    root=Path(destination); root.mkdir(parents=True,exist_ok=True)
    manifest={'version':1,'seed':20261106,'provenance':'locally authored synthetic templates; fictional app/contact names',
              'human_reviewed':False,'offsets':'Unicode code points, end exclusive; convert to UTF-16 at Android boundary',
              'limitations':['Only three template families per intent; not a natural-language generalization benchmark',
                             'Messenger names intentionally shared across splits; entity-name holdout applies to apps/contacts',
                             'Not suitable for deployment approval; independent human review is missing']}
    for split_idx, split in enumerate(['train','validation','test']):
        rng=random.Random(20261106+split_idx); rows={}
        # Exhaustive, deduplicated expansion with split-specific entities and template family.
        for i in range(per_split*30):
            intent=INTENTS[i%len(INTENTS)]; language=rng.choice(['en','he','mixed'])
            template=FAMILIES[intent][split_idx][0 if language=='en' else 1]
            pool=POOLS[split_idx]
            values={k:rng.choice(v if language=='mixed' else [x for x in v if bool(re.search('[א-ת]',x))==(language=='he')]) for k,v in pool.items()}
            values['messenger']=rng.choice(MESSENGERS)
            text,spans=render(template,values)
            # Negative examples carry no actionable spans.
            if intent=='unknown': spans=[]
            if split=='train' and rng.random()<.3:
                prefix=rng.choice(['please ','hey Blink, ','בבקשה ']); text=prefix+text
                for s in spans: s['start']+=len(prefix);s['end']+=len(prefix)
            has_he=bool(re.search('[א-ת]',text));has_en=bool(re.search('[A-Za-z]',text))
            language='mixed' if has_he and has_en else ('he' if has_he else 'en')
            row={'id':hashlib.sha256(text.encode()).hexdigest()[:16], 'text':text,'intent':intent,'spans':spans,
                 'language':language,'family':intent+':'+str(split_idx),'synthetic':True,'human_reviewed':False}
            rows[text]=row
        ordered=list(rows.values());rng.shuffle(ordered)
        path=root/(split+'.jsonl')
        path.write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in ordered),encoding='utf8')
        manifest[split]={'count':len(ordered),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
    (root/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
    return manifest

if __name__=='__main__':
    print(json.dumps(generate(Path(__file__).parent/'data'),indent=2))
