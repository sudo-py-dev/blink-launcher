"""v5 authored phrasings ("cores"). Each '|' entry is a family: a distinct way to say the
command. he/en lists split by position: the last 3 are test, the 2 before them calibration,
the 2 before those development, the rest train. ru/fr/zh lists of 5: 0-2 train, 3 validation
(fold by hash), 4 test. Entities, fillers and wrappers are split the same way, so the test
set measures phrasings, names and padding the model has never seen.
Assistant-authored synthetic data; independent human review is still pending.
"""


def split_long(items):
    """he/en lists: train, development, calibration, test by position."""
    n = len(items)
    return {'train': items[:n - 7], 'development': items[n - 7:n - 5], 'calibration': items[n - 5:n - 3], 'test': items[n - 3:]}


def split_short(items):
    return {'train': items[:3], 'validation': items[3:4], 'test': items[4:]}


CORES = {
    'en': {
        'open_app': 'open {app}|open up {app}|launch {app}|start {app}|run {app}|go to {app}|go into {app}|bring up {app}|pull up {app}|load {app}|show me {app}|switch to {app}|jump to {app}|get me into {app}|open the {app} app|launch the {app} application|I want to open {app}|I need {app}|let’s open {app}|start up {app}|head over to {app}|hop into {app}|get {app} open|put {app} on|pop open {app}|access {app}|navigate to the {app} app',
        'open_setting': 'open {setting} settings|{setting} settings|go to {setting} settings|settings for {setting}|show {setting} settings|turn on {setting}|turn off {setting}|switch on {setting}|switch off {setting}|enable {setting}|disable {setting}|open the {setting} settings|I want to change {setting}|change {setting} settings|adjust {setting}|open settings for {setting}|manage {setting}|where are the {setting} settings|toggle {setting}|configure {setting}|set up {setting}|check my {setting} settings|I need to fix my {setting} settings|can you open {setting} settings|show me the {setting} page',
        'open_launcher_settings': 'Blink settings|open Blink settings|launcher settings|open launcher settings|launcher preferences|settings of this launcher|Blink preferences|configure the launcher|change launcher settings|open the launcher options|Blink options|customize Blink|tweak the launcher|launcher setup|Blink configuration page|edit launcher settings|I want to change Blink’s settings|open the settings of Blink|adjust my launcher',
        'open_device_settings': 'settings|open settings|phone settings|open the phone settings|go to settings|device settings|system settings|take me to settings|show settings|settings app|open the settings app|android settings|I want to go to the settings|launch settings|settings please|general settings|the main settings|open my phone’s settings|bring up settings|settings menu|jump to settings|settings screen|can you open settings|I need the phone settings|get me to the settings',
        'call_contact': 'call {contact}|ring {contact}|phone {contact}|dial {contact}|dial {phone}|call {phone}|give {contact} a ring|give {contact} a call|make a call to {contact}|place a call to {contact}|start a call with {contact}|I want to call {contact}|get {contact} on the line|can I call {contact}|call {contact} on speaker|ring up {contact}|buzz {contact}|phone call to {contact}|reach {contact} by phone|try calling {contact}|voice call {contact}|hit up {contact} on the phone|connect me to {contact}|I’d like to speak with {contact}|put a call through to {contact}',
        'message_contact': 'text {contact}|message {contact}|send a message to {contact}|send {contact} a message|send a text to {contact}|text {contact} on {messenger}|message {contact} on {messenger}|send {contact} a {messenger} message|write to {contact}|write a message to {contact}|{messenger} {contact}|start a chat with {contact} on {messenger}|send a message to {phone}|text {phone}|I want to text {contact}|shoot {contact} a text|compose a message to {contact}|new message to {contact}|message {contact} via {messenger}|drop a line to {contact}|send a note to {contact} on {messenger}|chat with {contact} on {messenger}|send {contact} an SMS|fire off a text to {contact}|I need to message {contact} through {messenger}|can you write {contact} on {messenger}',
        'search_web': 'search {query}|search for {query}|google {query}|look up {query}|search the web for {query}|search online for {query}|find {query} online|find information about {query}|web search {query}|look for {query} on google|google search {query}|search google for {query}|I want to search {query}|check online {query}|browse for {query}|do a search for {query}|search the internet for {query}|find me {query} on the internet|research {query} online|run a search on {query}|query google for {query}|search up {query}|can you google {query} for me|pull up search results for {query}|find out online about {query}',
        'home': 'home|go home|home screen|go to the home screen|back to home|take me home|show the home screen|return home|main screen|back to the launcher|go back home|home please|desktop|back to the start screen|show my home page|return to the main screen|jump home|I want to go back to the home screen|bring me home|head home',
        'help': 'help|help me|what can you do|what can I say|show commands|list commands|voice commands|how does this work|show me what you can do|what commands do you know|I need help|how do I use this|give me some examples|what are my options|teach me the commands|which commands work|any tips|what are you able to do|explain how to use you|what should I say',
        'take_selfie': 'take a selfie|selfie|selfie please|front camera|open the front camera|switch to the front camera|selfie mode|take a picture of me|snap a selfie|I want a selfie|open selfie camera|let’s take a selfie|turn the camera around|capture a selfie|photo of myself|selfie cam|flip to the front camera|take my picture|can you take a selfie of me|get the selfie camera',
        'take_photo': 'take a photo|take a picture|snap a picture|photo|camera|open the camera|capture a photo|take a pic|I want to take a picture|shoot a photo|open camera|picture please|grab a photo|get a shot of this|snap a pic|click a picture|start the camera|can you take a quick photo|I need a picture of this|launch the camera',
        'record_video': 'record a video|video|take a video|start recording|record video|film this|shoot a video|video mode|start a video|capture video|I want to record a video|open the video camera|film a clip|record a clip|make a video|begin recording video|camcorder|can you film this|start filming|I need to record a video',
        'set_alarm': 'set an alarm for {time}|alarm for {time}|wake me up at {time}|wake me at {time}|set alarm {time}|alarm at {time}|set an alarm|new alarm|set my alarm for {time}|create an alarm at {time}|I need to wake up at {time}|alarm {time}|put an alarm for {time}|get me up at {time}|schedule an alarm for {time}|alarm clock for {time}|remind me to wake up at {time}|can you set an alarm at {time}|I want to wake up at {time}|make me an alarm for {time}',
        'set_timer': 'set a timer for {duration}|timer for {duration}|{duration} timer|start a timer for {duration}|timer {duration}|set a timer|start a timer|countdown {duration}|count down {duration}|I need a timer for {duration}|put a {duration} timer|time {duration}|start a countdown of {duration}|begin a {duration} countdown|set timer to {duration}|kitchen timer {duration}|run a timer for {duration}|I want a timer of {duration}|set the countdown to {duration}|give me {duration} on the timer',
        'flashlight_on': 'flashlight|flashlight on|turn on the flashlight|turn the flashlight on|torch|torch on|turn on the torch|switch on the flashlight|enable flashlight|open the flashlight|it’s dark turn on the flashlight|flashlight please|light up the torch|activate the flashlight|start the flashlight|flash light on|can you turn on the torch|I need the torch|put the flashlight on',
        'flashlight_off': 'flashlight off|turn off the flashlight|turn the flashlight off|torch off|turn off the torch|switch off the flashlight|disable flashlight|close the flashlight|stop the flashlight|no more flashlight|flashlight off please|shut off the flashlight|deactivate the torch|kill the torch|put out the torch|power off the flashlight|cut the flashlight|switch the torch off|make the flashlight stop',
    },
    'he': {
        'open_app': 'פתח {app}|תפתח {app}|תפתחי {app}|פתחי את {app}|תפתח את האפליקציה {app}|תפעיל {app}|תפעילי את {app}|הפעל את {app}|תריץ את {app}|תעלה את {app}|תעלי לי את {app}|תכנס ל{app}|כנס ל{app}|תיכנסי ל{app}|תעבור ל{app}|עבור ל{app}|תביא לי את {app}|אני רוצה לפתוח את {app}|אני צריך את {app}|בוא נפתח את {app}|לפתוח {app}|תקפיץ את {app}|תראה לי את האפליקציה {app}|קפוץ ל{app}|תכניס אותי ל{app}|אפשר את {app}|תפתח לי את {app}|אני רוצה להיכנס ל{app}|תוכל לפתוח את {app}',
        'open_setting': 'הגדרות {setting}|פתח הגדרות {setting}|תפתח הגדרות {setting}|תפתחי את הגדרות ה{setting}|תדליק {setting}|תכבה {setting}|תפעיל {setting}|תכבי {setting}|תדליקי {setting}|הפעל {setting}|כבה {setting}|תעבור להגדרות {setting}|תכנס להגדרות {setting}|אני רוצה לשנות {setting}|תשנה הגדרות {setting}|תראה לי הגדרות {setting}|הגדרות של {setting}|תפתח את ההגדרות של {setting}|תנתק {setting}|תחבר {setting}|תסדר את {setting}|אפשרויות {setting}|תכוון את {setting}|תגדיר {setting}|תוכל לפתוח הגדרות {setting}|אני צריך לתקן את ה{setting}|תעביר אותי להגדרות של {setting}',
        'open_launcher_settings': 'הגדרות בלינק|פתח הגדרות בלינק|תפתח את ההגדרות של בלינק|הגדרות המשגר|הגדרות הלאנצר|תפתח הגדרות לאנצר|העדפות בלינק|תשנה הגדרות של בלינק|אפשרויות בלינק|התאמה אישית של בלינק|תגדיר את בלינק|תפתחי הגדרות בלינק|הגדרות של הלאנצר|ההגדרות של המשגר|תכנס להגדרות בלינק|אני רוצה לשנות את ההגדרות של בלינק|תראה לי את ההגדרות של המשגר|תעבור להגדרות של בלינק',
        'open_device_settings': 'הגדרות|פתח הגדרות|תפתח הגדרות|תפתחי הגדרות|הגדרות הטלפון|הגדרות של הטלפון|הגדרות המכשיר|הגדרות מערכת|תפתח את ההגדרות|תכנס להגדרות|תעבור להגדרות|אפליקציית ההגדרות|תפתח את אפליקציית הגדרות|הגדרות אנדרואיד|תראה לי הגדרות|אני רוצה להיכנס להגדרות|פתיחת הגדרות|ההגדרות של הפלאפון|תביא לי את ההגדרות|תפריט הגדרות|קפוץ להגדרות|מסך ההגדרות|תוכל לפתוח הגדרות|אני צריך את ההגדרות של הטלפון|תיכנסי להגדרות',
        'call_contact': 'תתקשר ל{contact}|התקשר ל{contact}|תתקשרי ל{contact}|התקשרי ל{contact}|חייג ל{contact}|תחייג ל{contact}|תחייגי ל{contact}|תחייג {phone}|תתקשר ל{phone}|תצלצל ל{contact}|צלצל ל{contact}|תצלצלי ל{contact}|תוציא שיחה ל{contact}|שיחה ל{contact}|אני רוצה לדבר עם {contact} בטלפון|אני רוצה להתקשר ל{contact}|תרים טלפון ל{contact}|תעשה שיחה ל{contact}|להתקשר ל{contact}|חיוג ל{contact}|תשיג לי את {contact} בטלפון|תנסה להתקשר ל{contact}|בוא נתקשר ל{contact}|שיחה קולית ל{contact}|תרים ל{contact} טלפון|אני צריך לדבר עם {contact}|תוכל להתקשר ל{contact}',
        'message_contact': 'שלח הודעה ל{contact}|תשלח הודעה ל{contact}|תשלחי הודעה ל{contact}|תשלח ל{contact} הודעה|תכתוב ל{contact}|תכתבי ל{contact}|כתוב הודעה ל{contact}|הודעה ל{contact}|תשלח הודעה ל{contact} ב{messenger}|תכתוב ל{contact} ב{messenger}|תשלח ל{contact} ב{messenger}|שלחי ל{contact} הודעה ב{messenger}|תשלח הודעת {messenger} ל{contact}|תסמס ל{contact}|סמס ל{contact}|אני רוצה לשלוח הודעה ל{contact}|תתכתב עם {contact}|תשלח הודעה למספר {phone}|תעביר הודעה ל{contact}|תשלחי ל{contact} ב{messenger}|תכתוב משהו ל{contact}|תפתח שיחה עם {contact} ב{messenger}|תשאיר הודעה ל{contact}|אני צריך לכתוב ל{contact} ב{messenger}|תוכל לשלוח הודעה ל{contact}',
        'search_web': 'חפש {query}|תחפש {query}|תחפשי {query}|תחפש בגוגל {query}|חפש בגוגל {query}|תגגל {query}|גגל {query}|תחפש באינטרנט {query}|חיפוש {query}|תחפש לי מידע על {query}|תמצא לי באינטרנט {query}|תבדוק בגוגל {query}|אני רוצה לחפש {query}|תעשה חיפוש {query}|תחפשי ברשת {query}|חפש ברשת {query}|תבדקי באינטרנט {query}|תמצאי מידע על {query}|לחפש {query}|חיפוש בגוגל {query}|תברר באינטרנט {query}|תגגלי {query}|תעשה גוגל על {query}|תחפש ברשת על {query}|תוכל לחפש {query}|תבדוק לי ברשת מה זה {query}|אני רוצה למצוא באינטרנט {query}',
        'home': 'בית|הביתה|מסך הבית|תחזור הביתה|חזור הביתה|תחזרי הביתה|למסך הבית|תחזור למסך הבית|קח אותי הביתה|המסך הראשי|תציג את מסך הבית|חזרה למסך הבית|תעבור למסך הבית|תחזיר אותי הביתה|לבית|חזרה הביתה|תקחי אותי למסך הבית|אני רוצה לחזור למסך הבית|תחזיר אותי למסך הראשי|יאללה הביתה',
        'help': 'עזרה|תעזור לי|תעזרי לי|מה אתה יודע לעשות|מה את יודעת לעשות|מה אפשר להגיד|פקודות|רשימת פקודות|איך זה עובד|תראה לי פקודות|מה אני יכול להגיד|איך משתמשים בזה|תן לי דוגמאות|מה האפשרויות שלי|תלמד אותי את הפקודות|אילו פקודות עובדות|יש לך טיפים|מה אתה מסוגל לעשות|תסביר לי איך להשתמש בך|מה אני אמור להגיד',
        'take_selfie': 'סלפי|תצלם סלפי|תצלמי סלפי|צלם סלפי|מצלמה קדמית|תפתח מצלמה קדמית|תעבור למצלמה הקדמית|מצב סלפי|תצלם אותי|צלם אותי|בוא נעשה סלפי|אני רוצה סלפי|תהפוך את המצלמה|תמונה שלי|תעשי סלפי|מצלמת סלפי|תפתחי את המצלמה הקדמית|תעשה לי סלפי|אפשר לצלם אותי|תדליק את המצלמה הקדמית',
        'take_photo': 'צלם תמונה|תצלם תמונה|תצלמי תמונה|מצלמה|תפתח מצלמה|תפתח את המצלמה|תצלם|צלם|תמונה|תעשה תמונה|אני רוצה לצלם|בוא נצלם|תצלם את זה|צילום|תפתחי מצלמה|תצלמי את זה|תוציא מצלמה|תצלם לי תמונה|אפשר לצלם משהו|תדליק את המצלמה',
        'record_video': 'וידאו|סרטון|תצלם וידאו|תצלם סרטון|תקליט וידאו|צלם סרטון|תתחיל להקליט|מצב וידאו|תצלמי סרטון|הקלטת וידאו|אני רוצה לצלם סרטון|בוא נצלם סרטון|תפתח מצלמת וידאו|תסריט את זה|תקליטי וידאו|צילום וידאו|תתחילי לצלם סרטון|תצלם לי סרטון|אפשר לצלם וידאו|תתחיל לצלם',
        'set_alarm': 'שעון מעורר ל{time}|תכוון שעון מעורר ל{time}|תעיר אותי ב{time}|תעירי אותי ב{time}|תשים שעון מעורר ל{time}|תקבע שעון מעורר ל{time}|שעון מעורר|תכוון שעון מעורר|תעיר אותי מחר ב{time}|אני צריך לקום ב{time}|תגדיר שעון מעורר ל{time}|תכווני מעורר ל{time}|מעורר ל{time}|השכמה ב{time}|תדאג שאקום ב{time}|תשים לי מעורר ב{time}|תעיר אותי בשעה {time}|שעון מעורר חדש ל{time}|אני רוצה לקום ב{time}|תכוון לי שעון מעורר על {time}|תוכל להעיר אותי ב{time}',
        'set_timer': 'טיימר ל{duration}|תפעיל טיימר ל{duration}|טיימר {duration}|תשים טיימר ל{duration}|תכוון טיימר ל{duration}|טיימר של {duration}|טיימר|תפעיל טיימר|תתחיל טיימר|ספירה לאחור {duration}|תספור {duration}|תפעילי טיימר ל{duration}|אני צריך טיימר של {duration}|תמדוד לי {duration}|טיימר חדש ל{duration}|תתחילי ספירה לאחור של {duration}|תשים לי טיימר על {duration}|אני רוצה טיימר של {duration}|תספור לי {duration}|תוכל להפעיל טיימר ל{duration}',
        'flashlight_on': 'פנס|תדליק פנס|תדליק את הפנס|תדליקי את הפנס|הדלק פנס|תפעיל פנס|תפתח פנס|פנס בבקשה|אני צריך פנס|תדליק את הפנס של הטלפון|פנס דולק|תדליק לי פנס|הפעלת פנס|תאיר לי עם הפנס|תפעילי את הפנס|תדליק את הפלאש|פנס על|תוכל להדליק את הפנס|אני צריך אור מהפנס|תפעיל לי את הפנס',
        'flashlight_off': 'תכבה פנס|תכבה את הפנס|תכבי את הפנס|כבה פנס|כבי את הפנס|פנס כבוי|תסגור פנס|תסגור את הפנס|תכבה לי את הפנס|לכבות פנס|כיבוי פנס|די עם הפנס|תכבה את הפלאש|תסגרי את הפנס|פנס לכבות|תכבה כבר את הפנס|מספיק פנס|תוכל לכבות את הפנס|תכבי לי את הפנס|תוריד את הפנס',
    },
    'ru': {
        'open_app': 'открой {app}|запусти {app}|включи {app}|перейди в {app}|можешь открыть {app}',
        'open_setting': 'открой настройки {setting}|настройки {setting}|включи {setting}|выключи {setting}|покажи параметры {setting}',
        'open_launcher_settings': 'настройки Blink|открой настройки лаунчера|параметры Blink|настройки этого лаунчера|покажи настройки Blink',
        'open_device_settings': 'настройки|открой настройки|настройки телефона|зайди в настройки|покажи системные настройки',
        'call_contact': 'позвони {contact}|набери {contact}|вызови {contact}|позвони на номер {phone}|сделай звонок {contact}',
        'message_contact': 'напиши {contact}|отправь сообщение {contact}|напиши {contact} в {messenger}|отправь {contact} смс|черкни {contact} в {messenger}',
        'search_web': 'найди {query}|поищи {query}|загугли {query}|поиск {query}|посмотри в интернете {query}',
        'home': 'домой|на главный экран|вернись домой|главный экран|покажи рабочий стол',
        'help': 'помощь|что ты умеешь|какие есть команды|помоги мне|что можно сказать',
        'take_selfie': 'селфи|сделай селфи|включи фронтальную камеру|сними меня|переверни камеру',
        'take_photo': 'сфоткай|открой камеру|сделай снимок|сними фото|сделай фотку',
        'record_video': 'сними видео|запиши видео|начни запись видео|видеосъёмка|начни снимать',
        'set_alarm': 'будильник на {time}|поставь будильник на {time}|разбуди меня в {time}|поставь подъём на {time}|поставь мне будильник на {time}',
        'set_timer': 'таймер на {duration}|поставь таймер на {duration}|засеки {duration}|отсчитай {duration}|включи таймер на {duration}',
        'flashlight_on': 'фонарик|включи фонарик|зажги фонарик|включи фонарь|посвети фонариком',
        'flashlight_off': 'выключи фонарик|погаси фонарик|отключи фонарик|выключи фонарь|хватит фонарика',
    },
    'fr': {
        'open_app': 'ouvre {app}|lance {app}|démarre {app}|va sur {app}|tu peux ouvrir {app}',
        'open_setting': 'ouvre les réglages {setting}|réglages {setting}|active {setting}|désactive {setting}|montre les paramètres {setting}',
        'open_launcher_settings': 'réglages de Blink|ouvre les réglages du lanceur|paramètres de Blink|options du lanceur|montre les réglages de Blink',
        'open_device_settings': 'réglages|ouvre les réglages|paramètres du téléphone|va dans les paramètres|montre les réglages du système',
        'call_contact': 'appelle {contact}|téléphone à {contact}|compose {phone}|passe un appel à {contact}|appelle vite {contact}',
        'message_contact': 'écris à {contact}|envoie un message à {contact}|envoie un message à {contact} sur {messenger}|envoie un texto à {contact}|écris à {contact} sur {messenger}',
        'search_web': 'cherche {query}|recherche {query}|google {query}|trouve {query} sur internet|regarde sur internet {query}',
        'home': 'accueil|retour à l’accueil|écran d’accueil|rentre à l’accueil|reviens à l’écran principal',
        'help': 'aide|qu’est ce que tu sais faire|quelles commandes|aide moi|que puis je dire',
        'take_selfie': 'selfie|fais un selfie|caméra frontale|prends moi en photo|retourne la caméra',
        'take_photo': 'prends une photo|ouvre l’appareil photo|fais une photo|photo s’il te plaît|prends un cliché',
        'record_video': 'filme|enregistre une vidéo|fais une vidéo|lance l’enregistrement vidéo|tourne une vidéo',
        'set_alarm': 'réveil à {time}|mets un réveil à {time}|réveille moi à {time}|alarme pour {time}|mets moi une alarme à {time}',
        'set_timer': 'minuteur de {duration}|mets un minuteur de {duration}|lance un minuteur {duration}|programme un minuteur de {duration}|démarre un minuteur de {duration}',
        'flashlight_on': 'lampe torche|allume la lampe|allume la torche|active la lampe torche|mets la lampe torche',
        'flashlight_off': 'éteins la lampe|éteins la lampe torche|coupe la torche|désactive la lampe torche|arrête la lampe',
    },
    'zh': {
        'open_app': '打开{app}|启动{app}|开{app}|进入{app}|帮我打开{app}',
        'open_setting': '打开{setting}设置|{setting}设置|打开{setting}|关闭{setting}|进入{setting}设置',
        'open_launcher_settings': 'Blink设置|打开启动器设置|启动器设置|打开Blink设置|桌面设置',
        'open_device_settings': '设置|打开设置|手机设置|进入设置|打开系统设置',
        'call_contact': '打电话给{contact}|给{contact}打电话|呼叫{contact}|拨打{phone}|帮我打给{contact}',
        'message_contact': '给{contact}发消息|发短信给{contact}|用{messenger}给{contact}发消息|给{contact}发个信息|在{messenger}上给{contact}留言',
        'search_web': '搜索{query}|查一下{query}|百度{query}|上网搜{query}|帮我搜{query}',
        'home': '回到主屏幕|主屏幕|回桌面|返回主页|回到桌面',
        'help': '帮助|你能做什么|有哪些命令|帮帮我|我可以说什么',
        'take_selfie': '自拍|来张自拍|打开前置摄像头|给我拍一张|切换前置',
        'take_photo': '拍照|打开相机|拍一张|照张相|帮我拍照',
        'record_video': '录像|录视频|开始录像|拍个视频|开始摄像',
        'set_alarm': '{time}的闹钟|定{time}的闹钟|{time}叫我起床|设个{time}的闹钟|帮我定{time}的闹钟',
        'set_timer': '计时{duration}|定时{duration}|{duration}倒计时|设个{duration}的计时器|帮我计时{duration}',
        'flashlight_on': '开手电|打开手电筒|手电筒打开|开灯|把手电筒打开',
        'flashlight_off': '关手电|关闭手电筒|手电筒关掉|把手电关了|关掉手电筒',
    },
}

# Things people say near these commands that Blink must not act on (label unknown, risk unsupported).
NEAR_MISS = {
    'en': 'what time is it|how much battery do I have|is wifi on|who called me|read my messages|what’s the weather like|play some music|delete this app|uninstall {app}|show my photos|how do I set an alarm|cancel my alarm|turn off my alarm|stop the timer|what’s on my calendar|navigate to work|send money to {contact}|block {contact}|delete {contact} from my contacts|add {contact} to my contacts|what is {contact}’s number|did {contact} call me|share this photo with {contact}|call me a taxi|take me to the airport|where is my phone|lock the screen|take a screenshot|record my voice|turn on the TV|turn on the lights in the kitchen|tell me a joke|thank you|never mind|hello there|what’s your name|is {app} installed|how much storage does {app} use|update {app}|rate {app} five stars|who is {contact}|when is {contact}’s birthday|how many photos do I have|delete my last video|is my alarm set|pause the music',
    'he': 'מה השעה|כמה סוללה נשארה|הוייפיי דולק|מי התקשר אליי|תקריא לי את ההודעות|מה מזג האוויר|תנגן מוזיקה|תמחק את האפליקציה|תסיר את {app}|תראה לי את התמונות שלי|איך מכוונים שעון מעורר|תבטל את השעון המעורר|תכבה את השעון המעורר|תעצור את הטיימר|מה יש לי ביומן|נווט לעבודה|תעביר כסף ל{contact}|תחסום את {contact}|תמחק את {contact} מאנשי הקשר|תוסיף את {contact} לאנשי הקשר|מה המספר של {contact}|{contact} התקשר אליי|תשתף את התמונה עם {contact}|תזמין לי מונית|קח אותי לשדה התעופה|איפה הטלפון שלי|תנעל את המסך|תצלם מסך|תקליט אותי|תדליק את הטלוויזיה|תדליק את האור במטבח|ספר לי בדיחה|תודה רבה|לא משנה|שלום לך|איך קוראים לך|{app} מותקן|כמה מקום {app} תופס|תעדכן את {app}|תדרג את {app}|מי זה {contact}|מתי יום ההולדת של {contact}|כמה תמונות יש לי|תמחק את הסרטון האחרון|השעון המעורר מכוון|תעצור את המוזיקה',
    'ru': 'который час|сколько заряда осталось|удали {app}|выключи будильник|что на улице',
    'fr': 'quelle heure est il|combien de batterie reste|désinstalle {app}|annule mon réveil|quel temps fait il',
    'zh': '现在几点|还剩多少电|卸载{app}|取消闹钟|天气怎么样',
}

# Negated, cancelled or two-at-once commands stay unknown. 8 per kind for he/en:
# 0-4 train, 5 development, 6 calibration, 7 test. ru/fr/zh: 0-2 train, 3 validation, 4 test.
WRAPPERS = {
    'en': {
        'negation': ['don’t {command}', 'do not {command}', 'please don’t {command}', 'never {command}', 'I don’t want you to {command}',
                     'no need to {command}', 'you shouldn’t {command}', 'don’t you {command}'],
        'cancellation': ['{command}, never mind', '{command} no wait', '{command} actually cancel', '{command}, no forget it',
                         '{command}, scratch that', '{command} oh never mind', '{command}, wait don’t', '{command}, actually no'],
        'multi_action': ['{command} and {other}', '{command} and also {other}', '{command} then {other}', '{command}, and after that {other}',
                         '{command} plus {other}', '{command}, then {other} too', '{command} as well as {other}', '{command} and right after {other}'],
    },
    'he': {
        'negation': ['אל {command}', 'לא, אל {command}', 'בשום אופן אל {command}', 'אני לא רוצה ש{command}', 'אסור ש{command}',
                     'לא צריך ש{command}', 'אל תעשה את זה, {command}', 'בבקשה אל {command}'],
        'cancellation': ['{command}, לא משנה', '{command} רגע לא', '{command} בעצם לא', '{command}, עזוב', '{command} תבטל',
                         '{command}, שכח מזה', '{command} לא לא עזוב', '{command}, בעצם תבטל'],
        'multi_action': ['{command} ו{other}', '{command} וגם {other}', '{command} ואחרי זה {other}', '{command}, אחר כך {other}',
                         '{command} ובנוסף {other}', '{command} ומיד אחר כך {other}', '{command} ואז גם {other}', '{command}, ואחריו {other}'],
    },
    'ru': {
        'negation': ['не {command}', 'не надо {command}', 'пожалуйста не {command}', 'не нужно {command}', 'никогда не {command}'],
        'cancellation': ['{command}, отмена', '{command}, нет не надо', '{command} ой отмени', '{command}, передумал', '{command}, стоп не надо'],
        'multi_action': ['{command} и {other}', '{command} и ещё {other}', '{command} потом {other}', '{command}, а после {other}', '{command} и заодно {other}'],
    },
    'fr': {
        'negation': ['ne {command} pas', 'surtout pas {command}', 'pas besoin de {command}', 'je ne veux pas {command}', 'jamais {command}'],
        'cancellation': ['{command}, annule', '{command}, non laisse', '{command} en fait non', '{command}, oublie ça', '{command}, non stop'],
        'multi_action': ['{command} et {other}', '{command} et aussi {other}', '{command} puis {other}', '{command}, ensuite {other}', '{command} et après {other}'],
    },
    'zh': {
        'negation': ['不要{command}', '别{command}', '请不要{command}', '不用{command}', '千万别{command}'],
        'cancellation': ['{command}，算了', '{command}，不要了', '{command}，取消吧', '{command}，等一下不用', '{command}，还是算了'],
        'multi_action': ['{command}和{other}', '{command}，再{other}', '{command}然后{other}', '{command}，顺便{other}', '{command}之后{other}'],
    },
}

# Spoken padding: [before], [after]; split like the cores (he/en lists of 10: 0-6 train,
# 7 development, 8 calibration, 9 test; the empty string is always allowed).
PADDING = {
    'en': (['um ', 'uh ', 'so ', 'okay ', 'hey Blink ', 'please ', 'can you ', 'alright ', 'could you ', 'hey there '],
           [' please', ' now', ' thanks', ' okay', ' for me', ' right now', ' quickly', ' thank you', ' asap', ' if you can']),
    'he': (['אה ', 'אממ ', 'יאללה ', 'טוב ', 'היי בלינק ', 'בבקשה ', 'בלינק ', 'רגע ', 'נו ', 'תגיד '],
           [' בבקשה', ' עכשיו', ' תודה', ' יאללה', ' מהר', ' אם אפשר', ' בבקשה תודה', ' כבר', ' רגע', ' דחוף']),
}

# Entities. Lists are split train / validation / test; relations are a closed set in all splits.
APPS = {
    'train': ['WhatsApp', 'Waze', 'YouTube', 'Spotify', 'Gmail', 'Instagram', 'Calculator', 'Calendar', 'Gallery', 'Maps', 'Telegram',
              'Chrome', 'Netflix', 'Moovit', 'Facebook', 'TikTok', 'Google Maps', 'Google Photos', 'Play Store', 'Drive', 'Keep', 'Outlook',
              'Teams', 'Slack', 'Discord', 'Reddit', 'Amazon', 'AliExpress', 'Booking', 'Airbnb', 'Gett', 'Wolt', 'Pango', 'Bit', 'PayBox',
              'Snapchat', 'LinkedIn', 'Messenger', 'SoundCloud', 'YouTube Music', 'Zoom', 'Skype', 'Viber', 'Uber', 'Twitter', 'Google',
              'Files', 'Contacts', 'Weather', 'Notes', 'Translate', 'Waze Carpool', 'Gmail Go', 'Shein', 'Lyft', 'Fitbit',
              'וואטסאפ', 'וייז', 'יוטיוב', 'ספוטיפיי', 'מחשבון', 'יומן', 'גלריה', 'מפות', 'טלגרם', 'כרום', 'פייסבוק', 'מוביט', 'טיקטוק',
              'נטפליקס', 'אינסטגרם', 'גוגל', 'פנגו', 'ביט', 'פייבוקס', 'וולט', 'גט', 'אובר', 'זום', 'טוויטר', 'מפות גוגל', 'אנשי קשר',
              'קבצים', 'מזג אוויר', 'פתקים', 'תרגום', 'חנות פליי', 'דרייב', 'אאוטלוק', 'רב קו', 'סלקום', 'פרטנר', 'כאן 11', 'וויבר'],
    'validation': ['Notion', 'Kindle', 'Calm', 'Deezer', 'Evernote', 'נושן', 'קינדל', 'דיזר'],
    'test': ['Duolingo', 'Shazam', 'Pinterest', 'Strava', 'Audible', 'Trello', 'שזאם', 'דואולינגו', 'פינטרסט', 'טרלו', 'סטרבה'],
}
RELATIONS = {
    'en': ['mom', 'dad', 'my wife', 'my husband', 'my brother', 'my sister', 'grandma', 'grandpa', 'my boss', 'my son', 'my daughter',
           'my mom', 'my dad', 'the doctor', 'my neighbor', 'auntie', 'uncle Joe', 'my girlfriend', 'my boyfriend', 'home'],
    'he': ['אמא', 'אבא', 'אשתי', 'בעלי', 'אחי', 'אחותי', 'סבתא', 'סבא', 'בני', 'בתי', 'דודה', 'אמא שלי', 'אבא שלי', 'הבוס', 'הבוס שלי',
           'חמותי', 'הגיס שלי', 'הבן שלי', 'הבת שלי', 'סבא משה', 'הרופא', 'השכן', 'דוד יוסי', 'החבר שלי', 'החברה שלי'],
}
NAMES = {
    'train': {'en': ['Noa', 'Eli', 'Maya', 'Dan', 'Yoni', 'Shira', 'Amit', 'Lior', 'Roni', 'Tamar', 'Hila', 'Gil', 'Inbar', 'Oren', 'Adi',
                     'Ziv', 'Michal', 'Itay', 'David Cohen', 'Sarah Levi', 'Moshe', 'Rachel', 'Yossi', 'Dana', 'Avi Mizrahi', 'Tom', 'Anna',
                     'Mike', 'Jessica', 'John Smith', 'Emily', 'Chris'],
              'he': ['נועה', 'אלי', 'מאיה', 'דן', 'יוני', 'שירה', 'עמית', 'ליאור', 'רוני', 'תמר', 'הילה', 'גיל', 'ענבר', 'אורן', 'עדי',
                     'זיו', 'מיכל', 'איתי', 'דוד כהן', 'שרה לוי', 'משה', 'רחל', 'יוסי', 'דנה', 'אבי מזרחי', 'אורי', 'שני', 'אביטל',
                     'יונתן', 'אליה', 'מורן', 'אסף']},
    'validation': {'en': ['Ronit', 'Avi', 'Sarah Klein', 'Gadi', 'Keren'], 'he': ['רונית', 'אבי', 'שרה קליין', 'גדי', 'קרן']},
    'test': {'en': ['Yael', 'Omri', 'Noam', 'Hadas', 'Ben Cohen', 'Liat Levi'], 'he': ['יעל', 'עומרי', 'נועם', 'הדס', 'בן כהן', 'ליאת לוי']},
}
QUERIES = {
    'train': {
        'en': ['pizza near me', 'weather in Tel Aviv', 'how to tie a tie', 'best running shoes', 'python tutorial', 'the news today',
               'cheap flights to London', 'how tall is Mount Everest', 'chocolate cake recipe', 'football scores', 'how to change a tire',
               'bus 480 schedule', 'Taylor Swift songs', 'movie times tonight', 'symptoms of the flu', 'how to boil an egg',
               'used cars for sale', 'yoga for beginners', 'translate hello to Spanish', 'the meaning of life', 'pharmacy open now',
               'how many calories in a banana', 'cancel culture', 'how to stop hiccups', 'coffee and cake', 'do not disturb mode',
               'a song called don’t give up', 'rain in the mountains', 'train timetables', 'phone repair advice', 'learn chess'],
        'he': ['פיצה ליד הבית', 'מזג האוויר בתל אביב', 'איך קושרים עניבה', 'נעלי ריצה', 'מתכון לעוגת שוקולד', 'תוצאות כדורגל',
               'החדשות היום', 'טיסות זולות ללונדון', 'איך מחליפים גלגל', 'לוח זמנים של אוטובוס 480', 'שירים של עומר אדם',
               'סרטים הערב', 'תסמינים של שפעת', 'איך מכינים שקשוקה', 'מכוניות יד שנייה', 'יוגה למתחילים', 'מה הגובה של האוורסט',
               'חדר כושר קרוב', 'מסעדות באילת', 'שער הדולר', 'בית מרקחת פתוח עכשיו', 'כמה קלוריות יש בבננה', 'תרבות הביטול',
               'איך מפסיקים שיהוקים', 'קפה ועוגה', 'מצב נא לא להפריע', 'שיר בשם אל תוותר', 'גשם בהרים', 'זמני רכבות', 'לימוד שחמט'],
    },
    'validation': {'en': ['electric bikes', 'lasagna recipe', 'museum in Jerusalem', 'how to sleep better'],
                   'he': ['אופניים חשמליים', 'מתכון ללזניה', 'מוזיאון בירושלים', 'איך לישון טוב יותר']},
    'test': {'en': ['how to grow tomatoes', 'the capital of Peru', 'tickets for the concert', 'how to learn guitar', 'dentist opening hours'],
             'he': ['איך מגדלים עגבניות', 'הבירה של פרו', 'כרטיסים להופעה', 'איך לומדים גיטרה', 'שעות פתיחה של רופא שיניים']},
}
SETTINGS = {
    'train': {'en': ['wifi', 'bluetooth', 'battery', 'display', 'volume', 'privacy', 'location', 'storage', 'mobile data', 'airplane mode',
                     'dark mode', 'notifications', 'sound', 'do not disturb', 'wallpaper', 'brightness', 'nfc', 'vpn', 'battery saver', 'apps'],
              'he': ['וייפיי', 'בלוטוס', 'סוללה', 'תצוגה', 'עוצמת קול', 'פרטיות', 'מיקום', 'אחסון', 'נתונים ניידים', 'מצב טיסה',
                     'מצב כהה', 'התראות', 'צליל', 'נא לא להפריע', 'רקע', 'בהירות', 'וויפי', 'חיסכון בסוללה', 'אפליקציות', 'רטט']},
    'validation': {'en': ['data usage', 'ringtone', 'screen timeout'], 'he': ['שימוש בנתונים', 'רינגטון', 'מצב לילה']},
    'test': {'en': ['night light', 'hotspot', 'font size'], 'he': ['תאורת לילה', 'נקודה חמה', 'גודל גופן']},
}
TIMES = {
    'train': {'en': ['7', '7:30', '6 am', '8 pm', 'seven', 'seven thirty', 'six in the morning', 'noon', '10:15', '5:45 am', 'nine',
                     'eleven pm', '6:00', 'midnight', '9 tomorrow morning', 'five thirty'],
              'he': ['7', '7:30', 'שבע', 'שבע וחצי', 'שש בבוקר', '8 בערב', 'עשר', '10:15', 'חמש ורבע', 'תשע בבוקר', 'שתיים עשרה',
                     'שמונה בערב', '6:00', 'חצות', 'שש וחצי', 'חמש']},
    'validation': {'en': ['ten past eight', '4:20 pm'], 'he': ['שמונה ועשרה', 'ארבע ועשרים']},
    'test': {'en': ['quarter past six', '6:15 am', 'half past seven'], 'he': ['שש ורבע', 'שבע ועשרים', 'רבע לשמונה']},
}
DURATIONS = {
    'train': {'en': ['5 minutes', 'ten minutes', 'one minute', 'half an hour', 'an hour', '30 seconds', '2 hours', '15 minutes',
                     'three minutes', '90 seconds', 'twenty minutes', '1 hour 30 minutes', 'a minute', '40 minutes'],
              'he': ['5 דקות', 'חמש דקות', 'דקה', 'חצי שעה', 'שעה', '30 שניות', 'שעתיים', 'רבע שעה', 'שלוש דקות', '10 דקות',
                     'עשרים דקות', 'שעה וחצי', 'דקה וחצי', 'ארבעים דקות']},
    'validation': {'en': ['seven minutes', '12 minutes'], 'he': ['שבע דקות', '12 דקות']},
    'test': {'en': ['45 seconds', 'four minutes', '25 minutes'], 'he': ['ארבע דקות', '45 שניות', '25 דקות']},
}
MESSENGERS = {'en': ['WhatsApp', 'WhatsApp Business', 'Telegram', 'Telegram X', 'Signal'],
              'he': ['WhatsApp', 'Telegram', 'Signal', 'וואטסאפ', 'טלגרם', 'סיגנל']}
