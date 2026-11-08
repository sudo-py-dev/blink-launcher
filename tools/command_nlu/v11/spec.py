"""v11's fresh test set: new phrasings for all 27 commands in Hebrew and English, new entity
values, and new near misses. None of it is trained on; v11 adds no training phrasings (it
changes how the model learns: a teacher, checkpoint averaging and a sweep).
Assistant-authored synthetic data; independent human review is still pending.
"""
import importlib.util
from pathlib import Path

_s = importlib.util.spec_from_file_location('v8_spec', Path(__file__).resolve().parent.parent / 'v8' / 'spec.py')
V8 = importlib.util.module_from_spec(_s)
_s.loader.exec_module(V8)
V7 = V8.V7
V5 = V7.V5
WRAPPERS, PADDING = V5.WRAPPERS, V5.PADDING

TEST = {
    'en': {
        'open_app': 'could you get {app} going|kick off {app}|I’d like {app} open',
        'open_setting': 'take me into the {setting} options|{setting} preferences please|open up my {setting} configuration',
        'open_launcher_settings': 'show Blink’s own settings|go into the launcher’s settings menu|I want to tweak this launcher',
        'call_contact': 'get {contact} on the phone for me|I have to call {contact} now|phone up {contact}',
        'message_contact': 'send {contact} a quick message on {messenger}|drop {contact} a text|shoot a {messenger} message to {contact}',
        'search_web': 'search online about {query}|what does the internet say about {query}|run a web search for {query}',
        'home': 'close this and go home|exit to the home screen|back to my home page please',
        'help': 'what kind of things can you do|which commands can I use here|explain what I can ask you',
        'take_selfie': 'take a photo of myself with the front camera|snap one of me with the selfie camera|use the front camera for a picture of me',
        'take_photo': 'I want to snap a photo|open the camera so I can take a picture|grab a quick photo',
        'record_video': 'begin a video capture|I want to film a video|switch the camera to video and record',
        'set_alarm': 'set me an alarm at {time}|I need an alarm for {time} tomorrow|wake me up tomorrow at {time} please',
        'set_timer': 'set up a {duration} timer|count down from {duration}|time me for {duration}',
        'flashlight_on': 'switch the torch on|I need some light turn on the flashlight|give me the flashlight',
        'flashlight_off': 'the flashlight can go off now|that’s enough light turn off the flashlight|turn the light off on my phone',
        'open_device_settings': 'open the settings of my phone|go to the phone’s settings app|show me the device settings screen',
        'ask_time': 'what’s the current time|tell me what time it is now|could you check the time for me',
        'ask_date': 'what’s today’s date please|which day are we today|tell me the date today',
        'ask_battery': 'how’s my battery doing|what’s the battery level right now|is my battery running low',
        'ask_alarm': 'when does my next alarm ring|have I set an alarm|what time will I wake up tomorrow',
        'play_media': 'put on some songs by {query}|play me the song {query}|I want {query} on {app}',
        'weather': 'what will the weather be today|is it going to be sunny in {query}|how’s the weather looking in {query}',
        'navigate': 'give me directions to {query}|drive me to {query} with {app}|navigate my way to {query}',
        'find_nearby': 'are there any {query} near me|find a {query} in my area|which {query} is nearby',
        'volume_up': 'make it a little louder|raise the sound please|turn the media volume up',
        'volume_down': 'make it a little quieter|lower the sound please|turn the media volume down',
        'volume_mute': 'mute the sound please|turn off all the sound|silence the phone audio',
    },
    'he': {
        'open_app': 'תפעיל לי את {app}|תוכל להפעיל את {app}|פתח לי בבקשה את {app}',
        'open_setting': 'תיכנס לאפשרויות של {setting}|תפתח לי את ההגדרות של {setting}|אני רוצה להגדיר את {setting}',
        'open_launcher_settings': 'תפתח לי את הגדרות בלינק|תראה את ההגדרות של בלינק|אני רוצה לשנות משהו בהגדרות של הלאנצר',
        'call_contact': 'תחייג בבקשה ל{contact}|תתקשר עכשיו ל{contact}|אני רוצה לחייג ל{contact}',
        'message_contact': 'תשלח ל{contact} הודעה קצרה ב{messenger}|תכתוב הודעה ל{contact} ב{messenger}|תשלח ל{contact} סמס',
        'search_web': 'תחפש לי באינטרנט על {query}|מה כתוב בגוגל על {query}|תעשה לי חיפוש על {query}',
        'home': 'תצא למסך הבית|תסגור הכל ותחזור הביתה|תחזיר אותי לדף הבית',
        'help': 'מה אני יכול לבקש ממך|אילו דברים אתה יודע לעשות|תסביר לי מה אפשר להגיד לך',
        'take_selfie': 'תצלם תמונה שלי במצלמה הקדמית|זמן לסלפי|תעשה לי תמונת סלפי',
        'take_photo': 'בא לי לצלם תמונה|תפתח את המצלמה כדי שאצלם|תצלם תמונה מהירה',
        'record_video': 'תתחיל הקלטת וידאו|אני רוצה לצלם וידאו|תעבור לווידאו ותקליט',
        'set_alarm': 'תעשה לי שעון מעורר ל{time}|אני צריך מעורר ל{time} מחר|תעיר אותי מחר ב{time} בבקשה',
        'set_timer': 'תפעיל לי טיימר של {duration}|תספור לאחור {duration}|תשים לי שעון של {duration}',
        'flashlight_on': 'תדליק לי את הפנס בבקשה|אני צריך אור תדליק פנס|תפעיל את הפנס בטלפון',
        'flashlight_off': 'תכבה לי את הפנס בבקשה|מספיק אור תכבה את הפנס|תכבה את הפנס בטלפון',
        'open_device_settings': 'תפתח את ההגדרות של הטלפון שלי|תיכנס לאפליקציית ההגדרות|תראה לי את מסך ההגדרות של המכשיר',
        'ask_time': 'כמה השעה עכשיו|תגיד לי כמה השעה|תוכל לבדוק לי מה השעה',
        'ask_date': 'מה התאריך של היום בבקשה|איזה יום אנחנו היום|תגיד לי את התאריך היום',
        'ask_battery': 'מה מצב הסוללה שלי|כמה סוללה יש עכשיו|הסוללה שלי עומדת להיגמר',
        'ask_alarm': 'מתי יצלצל המעורר הבא|שמתי מעורר למחר|באיזו שעה אני קם מחר',
        'play_media': 'תשים שירים של {query}|תנגן לי את השיר {query}|אני רוצה את {query} ב{app}',
        'weather': 'איך יהיה מזג האוויר היום|יהיה שמש ב{query}|איך נראה מזג האוויר ב{query}',
        'navigate': 'תן לי הוראות הגעה ל{query}|תוביל אותי ל{query} עם {app}|תנווט לי ל{query}',
        'find_nearby': 'יש {query} קרוב אליי|תמצא לי {query} בסביבה שלי|איזה {query} יש בסביבה',
        'volume_up': 'תגביר קצת יותר|תעלה את הקול בבקשה|תגביר את המדיה',
        'volume_down': 'תנמיך קצת יותר|תוריד את הקול בבקשה|תנמיך את המדיה',
        'volume_mute': 'תשתיק את הקול בבקשה|תכבה את כל הסאונד|תשתיק את האודיו בטלפון',
    },
}

NEAR_MISS = {
    'en': ['book a flight to Paris', 'what’s the score of the game', 'translate this to English', 'how many steps did I walk today',
           'remind me to buy milk', 'add an event to my calendar', 'delete my last photo', 'what’s on TV tonight',
           'read me the news', 'tell me a fun fact', 'charge my phone faster', 'how much is a dollar in shekels'],
    'he': ['תזמין לי טיסה לפריז', 'מה התוצאה של המשחק', 'תתרגם את זה לאנגלית', 'כמה צעדים הלכתי היום', 'תזכיר לי לקנות חלב',
           'תוסיף אירוע ליומן', 'תמחק את התמונה האחרונה', 'מה יש בטלוויזיה הערב', 'תקריא לי את החדשות', 'ספר לי עובדה מעניינת',
           'תטעין את הטלפון מהר יותר', 'כמה עולה דולר'],
}

# Values that appear nowhere in training.
VALUES = {
    'app': {'en': ['Komoot', 'Babbel', 'Headspace', 'Tasker', 'Libby'], 'he': ['קומוט', 'בבל', 'הדספייס', 'ליבי']},
    'contact': {'en': ['Itai', 'Michal', 'Rotem', 'Avital Ben Ami', 'my aunt', 'my cousin'],
                'he': ['איתי', 'מיכל', 'רותם', 'אביטל בן עמי', 'דודה שלי', 'בן דוד שלי']},
    'setting': {'en': ['vibration', 'display size', 'auto rotate'], 'he': ['רטט', 'גודל תצוגה', 'סיבוב אוטומטי']},
    'query': {'en': ['how to fix a flat tire', 'best hummus in Jaffa', 'train times to Haifa'],
              'he': ['איך מתקנים פנצ׳ר', 'החומוס הכי טוב ביפו', 'לוח זמנים של רכבת לחיפה']},
    'time': {'en': ['six forty', '5:50 am', 'quarter to nine'], 'he': ['שש וארבעים', 'חמש וחמישים', 'רבע לתשע']},
    'duration': {'en': ['eight minutes', '90 seconds', 'an hour and a half'], 'he': ['שמונה דקות', '90 שניות', 'שעה וחצי']},
    'messenger': {'en': ['WhatsApp', 'Telegram', 'Signal'], 'he': ['וואטסאפ', 'טלגרם', 'WhatsApp']},
}
INTENT_VALUES = {
    'play_media': {'query': {'en': ['Sia', 'Kendrick Lamar', 'Andrea Bocelli'], 'he': ['עידן עמדי', 'אגם בוחבוט', 'שלמה גרוניך']},
                   'app': {'en': ['YouTube', 'Spotify', 'YouTube Music'], 'he': ['יוטיוב', 'ספוטיפיי', 'Spotify']}},
    'navigate': {'query': {'en': ['Mitzpe Ramon', 'the Haifa port', 'Kfar Yona'], 'he': ['מצפה רמון', 'נמל חיפה', 'כפר יונה']},
                 'app': {'en': ['Waze', 'Google Maps'], 'he': ['ווייז', 'גוגל מפות', 'Waze']}},
    'find_nearby': {'query': {'en': ['hairdresser', 'bike shop', 'bookstore'], 'he': ['חנות אופניים', 'חנות ספרים', 'מעבדת טלפונים']}},
    'weather': {'query': {'en': ['Ashkelon', 'Lisbon', 'Prague'], 'he': ['אשקלון', 'ליסבון', 'פראג']}},
}


def prior_templates():
    """Every phrasing any earlier version trained or tested on (v4 additions, v5-v8 cores)."""
    out = []
    for module in (V5, V8.V7, V8):
        for lang in module.CORES:
            for joined in module.CORES[lang].values():
                out += joined.split('|')
    v6 = importlib.util.spec_from_file_location('v6_spec', Path(__file__).resolve().parent.parent / 'v6' / 'spec.py')
    m6 = importlib.util.module_from_spec(v6)
    v6.loader.exec_module(m6)
    for lang in m6.CORES:
        for joined in m6.CORES[lang].values():
            out += joined.split('|')
    v4 = importlib.util.spec_from_file_location('v4_spec', Path(__file__).resolve().parent.parent / 'v4' / 'spec.py')
    m4 = importlib.util.module_from_spec(v4)
    v4.loader.exec_module(m4)
    for lang in m4.NEW:
        for joined in m4.NEW[lang].values():
            out += joined.split('|')
    return out
