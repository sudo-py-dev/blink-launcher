"""v4 authored families. he/en: 12 families per intent (0-7 train, 8-9 validation, 10-11 test);
ru/fr/zh: 5 families (0-2 train, 3 validation, 4 test). '|' separates families.
Assistant-authored synthetic data; independent human review is still pending.
"""

FAMILY_SPLITS = {12: {'train': range(0, 8), 'validation': range(8, 10), 'test': range(10, 12)},
                 5: {'train': range(0, 3), 'validation': range(3, 4), 'test': range(4, 5)}}

NEW = {
    'en': {
        'take_selfie': 'take a selfie|selfie time|open the front camera|switch to the selfie camera|I want to take a selfie|snap a selfie of me|let me take a selfie please|open the camera in selfie mode|front facing camera please|can you open the selfie camera|get the front camera ready|start the camera facing me',
        'take_photo': 'take a photo|take a picture|snap a photo|capture a photo|I want to take a picture|shoot a picture now|let me take a photo|grab a quick picture|open the camera to take a photo|can you take a picture|photograph this|get the camera ready for a photo',
        'record_video': 'record a video|start recording video|take a video|film a video|shoot a video|I want to record a video|let me film something|open the video camera|start a video recording|can you record a video|capture video now|get the camera ready to film',
        'set_alarm': 'set an alarm for {time}|wake me up at {time}|alarm at {time}|set alarm {time}|I need an alarm at {time}|create an alarm for {time}|please set an alarm|new alarm|can you wake me at {time}|make an alarm for {time} please|set my alarm to {time}|put an alarm on for {time}',
        'set_timer': 'set a timer for {duration}|timer {duration}|start a {duration} timer|countdown {duration}|I need a timer for {duration}|start a timer|new timer|can you time {duration}|put a timer on for {duration}|set the timer to {duration}|run a timer of {duration}|start counting down {duration}',
        'flashlight_on': 'turn on the flashlight|flashlight on|torch on|turn the torch on|I need the flashlight|switch on the flashlight|light up the flashlight|can you turn on the flashlight|enable the torch|open the flashlight|give me light with the flashlight|flashlight please',
        'flashlight_off': 'turn off the flashlight|flashlight off|torch off|turn the torch off|switch off the flashlight|kill the flashlight|stop the flashlight|can you turn off the flashlight|disable the torch|shut the flashlight|close the flashlight|put out the flashlight',
        # Short spoken forms of the existing commands; contacts include single names and relations.
        'call_contact': 'call {contact}|ring {contact}|phone {contact}|call {contact} now|dial {contact}|give {contact} a call|call {contact} please|get me {contact} on the phone|call up {contact}|ring up {contact}|call {contact} for me|hey Blink call {contact}',
        'message_contact': 'text {contact}|message {contact}|text {contact} on {messenger}|send {contact} a text|message {contact} on {messenger}|write to {contact}|send a message to {contact}|text {contact} please|drop {contact} a message|ping {contact} on {messenger}|message {contact} now|hey Blink text {contact}',
        'open_app': 'open {app}|launch {app}|start {app}|go to {app}|open {app} please|run {app}|show {app}|open up {app}|fire up {app}|bring up {app}|switch to {app}|hey Blink open {app}',
        'search_web': 'search {query}|google {query}|look up {query}|search for {query}|find {query} online|search the web for {query}|look for {query} on the web|find info on {query}|search online {query}|lookup {query}|google search {query}|hey Blink search {query}',
        'open_setting': '{setting} settings|open {setting} settings|settings for {setting}|turn on {setting}|turn off {setting}|go to {setting} settings|{setting} options|enable {setting}|disable {setting}|show {setting} settings|switch on {setting}|switch off {setting}',
        'home': 'home|go home|home screen|back home|go to home|take me home|go back home|home please|show home|return home|main screen|back to the home screen',
        'help': 'help|commands|what can you do|what can I say|help me|show help|voice help|list commands|how does this work|what commands are there|give me help|instructions please',
    },
    'he': {
        'take_selfie': 'תצלם סלפי|סלפי|תפתח את המצלמה הקדמית|תעבור למצלמת סלפי|אני רוצה לצלם סלפי|תצלמי אותי סלפי|בוא נצלם סלפי|פתח מצלמה במצב סלפי|מצלמה קדמית בבקשה|אפשר לפתוח את מצלמת הסלפי|תכין את המצלמה הקדמית|תפעיל את המצלמה שמצלמת אותי',
        'take_photo': 'צלם תמונה|תצלם תמונה|תצלמי תמונה|אני רוצה לצלם תמונה|צלם משהו|בוא נצלם תמונה|תפתח את המצלמה לצילום תמונה|תכין את המצלמה לתמונה|אפשר לצלם תמונה|תעשה צילום|צלמי לי תמונה|תצלם את זה',
        'record_video': 'צלם וידאו|תצלם סרטון|תקליט וידאו|תתחיל לצלם וידאו|אני רוצה לצלם סרטון|צלמי סרטון|בוא נצלם וידאו|תפתח את מצלמת הווידאו|תתחילי הקלטת וידאו|אפשר לצלם סרטון|תעשה סרטון|תכין את המצלמה לצילום וידאו',
        'set_alarm': 'תכוון שעון מעורר ל{time}|תעיר אותי ב{time}|שעון מעורר ל{time}|תגדיר התראה ל{time}|אני צריך שעון מעורר ל{time}|תכווני שעון מעורר|שעון מעורר חדש|תעירי אותי ב{time}|תקבע שעון מעורר ל{time} בבקשה|כוון את השעון המעורר ל{time}|תשים שעון מעורר על {time}|תוסיף התראה ב{time}',
        'set_timer': 'תפעיל טיימר ל{duration}|טיימר {duration}|תתחיל טיימר של {duration}|ספירה לאחור של {duration}|אני צריך טיימר ל{duration}|תפעילי טיימר|טיימר חדש|תמדוד {duration}|תשים טיימר על {duration}|תכוון טיימר ל{duration}|תגדירי טיימר של {duration}|טיימר של {duration} בבקשה',
        'flashlight_on': 'תדליק פנס|תדליק את הפנס|פנס|תפעיל את הפנס|אני צריך פנס|תדליקי את הפנס|הדלק פנס|אפשר להדליק את הפנס|פנס בבקשה|תפתח את הפנס|תדליק לי את הפנס|תפעילי פנס',
        'flashlight_off': 'תכבה את הפנס|כבה פנס|תכבי את הפנס|לכבות את הפנס|תסגור את הפנס|כבי פנס|אפשר לכבות את הפנס|תכבה פנס בבקשה|תפסיק את הפנס|תכבה לי את הפנס|תכבה את האור של הפנס|סגור את הפנס',
        'call_contact': 'התקשר ל{contact}|תתקשר ל{contact}|תתקשרי ל{contact}|חייג ל{contact}|תחייג ל{contact}|תחייגי ל{contact}|תתקשר אל {contact}|התקשרי ל{contact}|תצלצל ל{contact}|תוציא שיחה ל{contact}|תתקשר ל{contact} עכשיו|היי בלינק תתקשר ל{contact}',
        'message_contact': 'שלח הודעה ל{contact}|תשלח הודעה ל{contact}|תשלחי הודעה ל{contact}|תכתוב ל{contact}|תכתבי ל{contact} ב{messenger}|שלח ל{contact} הודעה|תשלח ל{contact} ב{messenger}|הודעה ל{contact}|תסמס ל{contact}|תשלח הודעה ל{contact} ב{messenger}|תכתוב הודעה ל{contact}|היי בלינק תשלח הודעה ל{contact}',
        'open_app': 'פתח {app}|תפתח {app}|תפתחי {app}|תפתח את {app}|פתחי את {app}|תריץ {app}|תפעיל את {app}|תעבור ל{app}|תכנס ל{app}|תיכנסי ל{app}|תראה לי את {app}|היי בלינק תפתח {app}',
        'search_web': 'חפש {query}|תחפש {query}|תחפשי {query}|תחפש בגוגל {query}|חפש באינטרנט {query}|תמצא לי {query}|גוגל {query}|תחפש לי {query}|חפשי ברשת {query}|תעשה חיפוש על {query}|תבדוק באינטרנט {query}|היי בלינק תחפש {query}',
        'open_setting': 'הגדרות {setting}|תפתח הגדרות {setting}|הגדרות של {setting}|תדליק {setting}|תכבה {setting}|תפעיל {setting}|תכבי {setting}|תפתחי הגדרות {setting}|תעבור להגדרות {setting}|תראה לי הגדרות {setting}|הפעל {setting}|כבה {setting}',
        'home': 'בית|הביתה|מסך הבית|חזור הביתה|תחזור הביתה|למסך הבית|תחזרי למסך הבית|בית בבקשה|תציג את הבית|חזרה לבית|המסך הראשי|קח אותי הביתה',
        'help': 'עזרה|פקודות|מה אתה יודע לעשות|מה אפשר להגיד|תעזור לי|הצג עזרה|עזרה קולית|רשימת פקודות|איך זה עובד|אילו פקודות יש|תן לי עזרה|הוראות בבקשה',
    },
    'ru': {
        'take_selfie': 'сделай селфи|открой фронтальную камеру|включи камеру для селфи|я хочу сделать селфи|переключи на переднюю камеру',
        'take_photo': 'сделай фото|сфотографируй|сними фотографию|я хочу сфотографировать|открой камеру для фото',
        'record_video': 'запиши видео|сними видео|начни запись видео|я хочу снять видео|открой видеокамеру',
        'set_alarm': 'поставь будильник на {time}|разбуди меня в {time}|будильник на {time}|заведи будильник на {time}|мне нужен будильник на {time}',
        'set_timer': 'поставь таймер на {duration}|таймер на {duration}|запусти таймер на {duration}|засеки {duration}|мне нужен таймер на {duration}',
        'flashlight_on': 'включи фонарик|фонарик|зажги фонарик|мне нужен фонарик|включи пожалуйста фонарик',
        'flashlight_off': 'выключи фонарик|погаси фонарик|отключи фонарик|выключи пожалуйста фонарик|убери фонарик',
    },
    'fr': {
        'take_selfie': 'prends un selfie|ouvre la caméra frontale|passe en mode selfie|je veux faire un selfie|active la caméra avant',
        'take_photo': 'prends une photo|fais une photo|capture une photo|je veux prendre une photo|ouvre l’appareil photo pour une photo',
        'record_video': 'filme une vidéo|enregistre une vidéo|commence à filmer|je veux tourner une vidéo|ouvre la caméra vidéo',
        'set_alarm': 'mets un réveil à {time}|réveille moi à {time}|alarme à {time}|programme une alarme pour {time}|j’ai besoin d’un réveil à {time}',
        'set_timer': 'mets un minuteur de {duration}|minuteur {duration}|lance un minuteur de {duration}|compte à rebours de {duration}|j’ai besoin d’un minuteur de {duration}',
        'flashlight_on': 'allume la lampe torche|lampe torche|active la lampe de poche|j’ai besoin de la lampe torche|allume la torche s’il te plaît',
        'flashlight_off': 'éteins la lampe torche|coupe la lampe de poche|désactive la torche|éteins la torche s’il te plaît|arrête la lampe torche',
    },
    'zh': {
        'take_selfie': '自拍一张|打开前置摄像头|切换到自拍模式|我想自拍|用前置相机',
        'take_photo': '拍张照片|拍照|帮我拍一张照片|我想拍照|打开相机拍照',
        'record_video': '录一段视频|开始录像|拍视频|我想录视频|打开摄像模式',
        'set_alarm': '设置{time}的闹钟|{time}叫醒我|定一个{time}的闹钟|闹钟设在{time}|我需要一个{time}的闹钟',
        'set_timer': '设置{duration}的计时器|计时{duration}|开始{duration}倒计时|定时{duration}|我需要一个{duration}的计时器',
        'flashlight_on': '打开手电筒|开手电筒|手电筒|我需要手电筒|请打开手电筒',
        'flashlight_off': '关闭手电筒|关手电筒|把手电筒关掉|请关闭手电筒|关掉手电',
    },
}

# Entity values. Relations are a small closed set, so they appear in every split.
RELATIONS = {
    'en': ['mom', 'dad', 'my wife', 'my husband', 'my brother', 'my sister', 'grandma', 'grandpa', 'my boss', 'my son', 'my daughter', 'mom’s cell'],
    'he': ['אמא', 'אבא', 'אשתי', 'בעלי', 'אחי', 'אחותי', 'סבתא', 'סבא', 'בני', 'בתי', 'דודה', 'אמא שלי'],
}
SINGLE = {
    'train': {'en': ['Noa', 'Eli', 'Maya', 'Dan', 'Yoni', 'Shira', 'Amit', 'Lior', 'Roni', 'Tamar'],
              'he': ['נועה', 'אלי', 'מאיה', 'דן', 'יוני', 'שירה', 'עמית', 'ליאור', 'רוני', 'תמר']},
    'validation': {'en': ['Hila', 'Gil', 'Inbar', 'Oren'], 'he': ['הילה', 'גיל', 'ענבר', 'אורן']},
    'test': {'en': ['Adi', 'Ziv', 'Michal', 'Itay'], 'he': ['עדי', 'זיו', 'מיכל', 'איתי']},
}
APPS_REAL = {
    'train': ['WhatsApp', 'Waze', 'YouTube', 'Spotify', 'Gmail', 'Instagram', 'Calculator', 'Calendar', 'Gallery', 'Maps',
              'וואטסאפ', 'וייז', 'יוטיוב', 'ספוטיפיי', 'מחשבון', 'יומן', 'גלריה', 'מפות'],
    'validation': ['Telegram', 'Chrome', 'Netflix', 'טלגרם', 'כרום'],
    'test': ['Moovit', 'Facebook', 'TikTok', 'מוביט', 'פייסבוק'],
}
TIMES = {
    'en': ['7', '7:30', '6 am', '8 pm', 'seven', 'seven thirty', 'six in the morning', 'noon', '10:15', '5:45 am', 'nine', 'eleven pm'],
    'he': ['7', '7:30', 'שבע', 'שבע וחצי', 'שש בבוקר', '8 בערב', 'עשר', '10:15', 'חמש ורבע', 'תשע בבוקר', 'שתיים עשרה', 'שמונה בערב'],
    'ru': ['7', '7:30', 'семь утра', 'восемь вечера', '6:45'],
    'fr': ['7 h', '7 h 30', 'sept heures', 'huit heures du soir', '6 h 45'],
    'zh': ['七点', '早上六点', '晚上八点', '7:30', '六点半'],
}
DURATIONS = {
    'en': ['5 minutes', 'ten minutes', 'one minute', 'half an hour', 'an hour', '30 seconds', '2 hours', '15 minutes', 'three minutes', '90 seconds', 'twenty minutes', '1 hour 30 minutes'],
    'he': ['5 דקות', 'חמש דקות', 'דקה', 'חצי שעה', 'שעה', '30 שניות', 'שעתיים', 'רבע שעה', 'שלוש דקות', '10 דקות', 'עשרים דקות', 'שעה וחצי'],
    'ru': ['5 минут', 'десять минут', 'полчаса', 'час', '30 секунд'],
    'fr': ['5 minutes', 'dix minutes', 'une demi heure', 'une heure', '30 secondes'],
    'zh': ['五分钟', '十分钟', '半小时', '一小时', '三十秒'],
}
# Spoken padding (ASR keeps it): added around the command, never inside an entity.
FILLERS = {
    'en': (['', '', '', 'um ', 'uh ', 'so ', 'okay ', 'hey Blink ', 'Blink ', 'please '], ['', '', '', ' please', ' now', ' thanks', ' okay']),
    'he': (['', '', '', 'אה ', 'אממ ', 'יאללה ', 'טוב ', 'היי בלינק ', 'בלינק ', 'בבקשה '], ['', '', '', ' בבקשה', ' עכשיו', ' תודה', ' יאללה']),
}
# Near misses of the new activities that Blink does not do (stay "unknown/unsupported").
NEAR_MISS = {
    'en': ['what time is it', 'delete my alarm', 'turn on the living room lights', 'is the flashlight on', 'how do I take a good selfie',
           'turn off all my alarms', 'edit my last video', 'post my photo online', 'how long is left on the timer', 'what is the weather today',
           'show me photos from last summer', 'how many alarms do I have'],
    'he': ['מה השעה', 'תמחק את השעון המעורר', 'תדליק את האור בסלון', 'הפנס דולק', 'איך מצלמים סלפי טוב', 'תכבה את כל השעונים המעוררים',
           'תערוך את הסרטון האחרון', 'תעלה את התמונה לאינטרנט', 'כמה זמן נשאר בטיימר', 'מה מזג האוויר היום', 'תראה לי תמונות מהקיץ שעבר',
           'כמה שעונים מעוררים יש לי'],
}
