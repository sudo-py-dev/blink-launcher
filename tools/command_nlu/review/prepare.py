"""Create an untouched, unlabelled human review artifact; never imported by training."""
import json
from pathlib import Path
ROOT=Path(__file__).parent
COMMANDS={
'en':[
'Could you bring up Juniper Sketch?', 'I need Opal Routes, please.', 'Open the Wi-Fi settings page.',
'Take me to Blink’s settings.', 'Call Eden Juniper.', 'Please dial +1 (202) 555-0147.',
'Send a message to Oren Elm on WhatsApp Business.', 'Text Adi Laurel via Signal.',
'Search the web for tomorrow’s weather in Haifa.', 'Look up how to bake rye bread.',
'Return to the home screen.', 'What voice commands can I use?',
'Don’t open Juniper Sketch.', 'Open Opal Routes—actually, cancel that.',
'Call Eden Juniper and then open Juniper Sketch.', 'Delete all my photos.',
'Open it.', 'Message Eden Juniper on an app called StarChat.',
'Please turn Wi-Fi off.', 'Search for coffee, but don’t actually do it.'
],
'he':[
'אפשר לפתוח את מחברת אופל?', 'תפתחי לי את מפת ברוש בבקשה.', 'קח אותי להגדרות הווייפיי.',
'פתח את ההגדרות של בלינק.', 'תתקשרי לעדן ערער.', 'חייג למספר +972-50-555-0147.',
'שלח הודעה לאורן אולמוס בוואטסאפ ביזנס.', 'תשלחי הודעה לעדי דפנה דרך סיגנל.',
'חפש באינטרנט מה יהיה מזג האוויר בחיפה מחר.', 'תמצא לי מתכון ללחם שיפון.',
'תחזור למסך הבית.', 'אילו פקודות קוליות יש?',
'אל תפתח את מחברת אופל.', 'תתקשר לעדן ערער, בעצם תבטל.',
'פתח את מפת ברוש וגם תתקשר לאורן אולמוס.', 'תמחק את כל התמונות שלי.',
'תפתח את זה.', 'שלח הודעה לעדן ערער באפליקציה סטארצ׳אט.',
'בבקשה כבה את הווייפיי.', 'חפש קפה אבל אל תבצע את החיפוש.'
],
'ru':[
'Открой Опаловые заметки.', 'Покажи настройки Wi-Fi.', 'Открой настройки Blink.',
'Позвони Аде Лавровой.', 'Набери +7 (999) 555-0147.',
'Отправь сообщение Орену Вязову через Telegram.', 'Напиши Эдену Можжевелову в Signal.',
'Найди в интернете прогноз погоды в Хайфе.', 'Вернись на главный экран.',
'Какие голосовые команды доступны?', 'Не открывай Опаловые заметки.',
'Позвони Аде Лавровой. Нет, отмена.', 'Открой карту и позвони Орену.',
'Удали все фотографии.', 'Открой это.'
],
'fr':[
'Ouvre Carnet Opale.', 'Montre les réglages du Bluetooth.', 'Ouvre les paramètres de Blink.',
'Appelle Eden Genévrier.', 'Compose le +33 6 55 50 14 70.',
'Envoie un message à Oren Orme sur WhatsApp Business.', 'Écris à Adi Laurier via Signal.',
'Cherche sur le Web la météo à Haïfa.', 'Retourne à l’écran d’accueil.',
'Quelles commandes vocales puis-je utiliser ?', 'N’ouvre pas Carnet Opale.',
'Appelle Eden Genévrier… finalement, annule.', 'Ouvre la carte puis appelle Noam.',
'Supprime toutes mes photos.', 'Ouvre ça.'
],
'zh-Hans':[
'请打开欧泊笔记。', '打开无线网络设置。', '打开Blink启动器设置。',
'给伊登杜松打电话。', '拨打+86 130 5555 0147。',
'通过Telegram给奥伦榆树发消息。', '用Signal给阿迪月桂发消息。',
'上网搜索海法明天的天气。', '返回主屏幕。', '我可以使用哪些语音命令？',
'不要打开欧泊笔记。', '给伊登杜松打电话，算了，取消。',
'打开地图，然后给奥伦打电话。', '删除我的所有照片。', '打开它。'
],
'mixed':[
'תפתח את Juniper Sketch בבקשה.', 'Please call עדן ערער.', 'שלח הודעה לEden Juniper דרך Telegram X.',
'Open הגדרות בלינק.', 'Search the web for מתכון ללחם שיפון.', 'פתח את Wi-Fi settings.',
'Don’t תתקשר למירה.', 'תפתח Opal Routes, actually cancel.',
'Открой Juniper Sketch, пожалуйста.', 'Appelle עדן ערער sur Signal.', '请打开Juniper Sketch。',
'פתח את Carnet Opale וגם call Mira.', 'Message נועם on StarChat.',
'תתקשר לEden Juniper במספר +972-50-555-0147.', 'Search for בינה מלאכותית offline.'
]}
rows=[]
for lang,commands in COMMANDS.items():
    for i,text in enumerate(commands,1):
        rows.append({'id':f'review-v1-{lang}-{i:02}', 'language':lang,'text':text,
                     'intent':None,'spans':[],'reviewed':False,'reviewer':'',
                     'synthetic':True,'source':'assistant-authored candidate for independent human review',
                     'offset_unit':'utf16','notes':''})
(ROOT/'candidates.jsonl').write_text(''.join(json.dumps(r,ensure_ascii=False)+'\n' for r in rows))
(ROOT/'manifest.json').write_text(json.dumps({'version':1,'count':len(rows),
    'priorities':['he','en','ru','fr','zh-Hans'],'chinese_variant':'Simplified Mandarin candidates; not Traditional/Cantonese coverage',
    'human_reviewed':False,'split':'review candidate pool; do not use for training or calibration',
    'instructions':'Human review may correct wording and labels. Do not claim human provenance for synthetic authored text.'},indent=2)+'\n')
html=(ROOT/'review-template.html').read_text()
(ROOT/'review.html').write_text(html.replace('/*DATA*/[]',json.dumps(rows,ensure_ascii=False).replace('</','<\\/')))
print(len(rows),'unreviewed candidates')
