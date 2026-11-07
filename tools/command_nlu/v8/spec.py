"""v8 authored phrasings: new ways to ask for the seven v7 intents, in Hebrew and English. Split
by position like v5-v7 (last 3 test, 2 calibration, 2 development, rest train). Held-out rows
use new songs, destinations, places and cities; training also gets every v7 pool value.
Assistant-authored synthetic data; independent human review is still pending.
"""
import importlib.util
from pathlib import Path

_s = importlib.util.spec_from_file_location('v7_spec', Path(__file__).resolve().parent.parent / 'v7' / 'spec.py')
V7 = importlib.util.module_from_spec(_s)
_s.loader.exec_module(V7)

split_long, split_short = V7.split_long, V7.split_short
WRAPPERS, PADDING, APPS = V7.WRAPPERS, V7.PADDING, V7.APPS

CORES = {
    'en': {
        'play_media': 'could you play {query}|I’d love to hear {query}|stream {query}|put some {query} on|give me some {query}|start {query} on {app}|play {query} using {app}|I need some {query} right now|spin {query}|find and play {query}|play the latest song by {query}|stream {query} on {app}',
        'weather': 'what’s it like outside|how warm is it today|weather for today|what’s the forecast|is it raining in {query}|how cold is it in {query}|what’s the weather going to be like tomorrow|any rain expected|weather report for {query}|how’s it looking outside|will it be hot in {query} tomorrow|what’s the temperature in {query} right now',
        'navigate': 'head to {query}|navigate us to {query}|start driving to {query}|I want to drive to {query}|find me a route to {query}|show directions to {query} in {app}|take me to {query} using {app}|route me to {query}|let’s go to {query} with {app}|open navigation to {query}|start a route to {query} on {app}|bring me to {query}',
        'find_nearby': 'any {query} near here|closest {query} to me|{query} close to me|find the nearest {query} please|show nearby {query}|where’s a {query} around here|I need a {query} nearby|{query} nearest to me|is there a {query} close by|map {query} near me|nearby {query} please|search the map for {query} near me',
        'volume_up': 'turn the volume up|increase volume|louder please|make the sound louder|raise volume a little|bump up the volume|volume up please|more sound|I want it louder|up the volume|can it be louder|turn it up a bit',
        'volume_down': 'turn the volume down|decrease volume|quieter please|make the sound quieter|lower volume a little|bring it down a bit|volume down please|less sound|I want it quieter|down the volume|can it be quieter|reduce volume',
        'volume_mute': 'mute the phone sound|silence it|mute all sound|turn sound off|put it on mute|mute please|no volume|mute the audio|kill the volume|silence the video|mute the media|turn the audio off',
    },
    'he': {
        'play_media': 'תנגן בבקשה {query}|אני רוצה לשמוע את {query} ב{app}|תשמיע לי משהו של {query}|תפעיל שירים של {query}|שים לי את {query}|תנגן משהו של {query} ב{app}|אפשר את השיר {query}|בוא נשמע {query}|תשמיעי לי את {query}|תנגן את הלהיט של {query}|תפעיל מוזיקה של {query}|תקפיץ {query} ב{app}',
        'weather': 'איך בחוץ|כמה חם היום|מזג האוויר להיום|מה התחזית|יורד גשם ב{query}|כמה קר ב{query}|מה מזג האוויר מחר|צפוי גשם|דיווח מזג אוויר ל{query}|איך נראה בחוץ|יהיה חם ב{query} מחר|כמה מעלות יש עכשיו ב{query}',
        'navigate': 'תנווט אותנו ל{query}|תתחיל לנסוע ל{query}|אני רוצה לנסוע ל{query}|תמצא לי דרך ל{query}|תראה לי איך מגיעים ל{query} ב{app}|תיקח אותי ל{query} עם {app}|מסלול נסיעה ל{query}|בוא נצא ל{query} עם {app}|תפתח ניווט ל{query}|תתחיל מסלול ל{query} ב{app}|תוביל אותנו ל{query}|נוסעים ל{query}',
        'find_nearby': '{query} קרוב לכאן|{query} בקרבת מקום|תמצא {query} באזור שלי|איפה יש {query} באזור|תראה לי {query} קרובים|אני צריך {query} פה בסביבה|יש {query} קרוב לפה|תמצאי {query} באזור|איפה יש {query} קרוב לפה|{query} בשכונה|תראה במפה {query} באזור|תוכלי למצוא {query} קרוב',
        'volume_up': 'תגביר את זה|יותר ווליום|תעלה קצת את הקול|תגביר קצת את הווליום|תגביר בבקשה|תעלה את הצליל|תגביר את העוצמה|ווליום גבוה יותר|תגבירי את הקול|תעלה קצת|אני לא שומע תגביר|תגביר עוד',
        'volume_down': 'תנמיך את זה|פחות ווליום|תוריד קצת את הקול|תנמיך קצת את הווליום|תנמיך בבקשה|תוריד את הצליל|תחליש את העוצמה|ווליום נמוך יותר|תנמיכי את הקול|תוריד עוד|זה חזק מדי|תנמיך עוד',
        'volume_mute': 'תשתיק בבקשה|תעשה מיוט|מיוט|תשתיק את הקול|בלי סאונד|תכבה את הווליום|תשתיק את האודיו|תשתיק הכל|תוריד את הסאונד לאפס|תשתיק את הסרטון|אפס ווליום|תעשה מיוט לטלפון',
    },
}

NEAR_MISS = {
    'en': 'what song is playing|how long is the drive|is there traffic on the way|what’s the UV index|shuffle my playlist|save this song to my library|how far away is it|repeat this song|rewind the song|who sang this|when does the sun rise|turn off navigation voice',
    'he': 'איזה שיר מתנגן|כמה זמן הנסיעה|יש פקקים בדרך|מה מדד הקרינה|תערבב את הפלייליסט|תשמור את השיר הזה|כמה רחוק זה|תחזור על השיר|תריץ אחורה את השיר|מי שר את זה|מתי הזריחה|תכבה את הקול של הניווט',
}

_NEW = {
    'play_media': {'validation': {'en': ['Elton John', 'Shakira'], 'he': ['שרית חדד', 'עוזי חיטמן']},
                   'test': {'en': ['Metallica', 'Harry Styles', 'Vivaldi'], 'he': ['רביד פלוטניק', 'זהבה בן', 'משה פרץ']}},
    'navigate': {'validation': {'en': ['Nahariya', 'Rishon LeZion'], 'he': ['נהריה', 'ראשון לציון']},
                 'test': {'en': ['Kiryat Shmona', 'the Dead Sea', 'Hadera'], 'he': ['קריית שמונה', 'ים המלח', 'חדרה']}},
    'find_nearby': {'validation': {'en': ['laundromat', 'pet shop'], 'he': ['מכבסה', 'חנות חיות']},
                    'test': {'en': ['optician', 'hardware store', 'kiosk'], 'he': ['אופטיקה', 'חנות כלי עבודה', 'קיוסק']}},
    'weather': {'validation': {'en': ['Akko', 'Barcelona'], 'he': ['עכו', 'ברצלונה']},
                'test': {'en': ['Kfar Saba', 'Amsterdam', 'Cairo'], 'he': ['כפר סבא', 'אמסטרדם', 'קהיר']}},
}
# Training sees every v7 value (v7's held-out rows are now training data); v8 holds out new ones.
POOLS = {
    intent: {
        'train': {lang: sorted({v for split in ('train', 'validation', 'test') for v in V7.POOLS[intent][split][lang]}) for lang in ('en', 'he')},
        **_NEW[intent],
    }
    for intent in _NEW
}
