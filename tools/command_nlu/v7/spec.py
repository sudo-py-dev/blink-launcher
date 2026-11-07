"""v7 authored phrasings for media, weather, navigation, nearby places and volume. Split like v5/v6:
he/en lists by position (last 3 test, 2 calibration, 2 development, rest train); ru/fr/zh lists
of 5 (0-2 train, 3 validation, 4 test). Each intent's {query} comes from its own pool (songs,
destinations, places, cities), split train/validation/test so held-out rows use unseen values.
{app} is a music or navigation app (a small closed set, the same in every split).
Assistant-authored synthetic data; independent human review is still pending.
"""
import importlib.util
from pathlib import Path

_s = importlib.util.spec_from_file_location('v5_spec', Path(__file__).resolve().parent.parent / 'v5' / 'spec.py')
V5 = importlib.util.module_from_spec(_s)
_s.loader.exec_module(V5)

split_long, split_short = V5.split_long, V5.split_short
WRAPPERS, PADDING = V5.WRAPPERS, V5.PADDING

CORES = {
    'en': {
        'play_media': 'play {query}|play {query} on {app}|put on {query}|play some {query}|I want to listen to {query}|play the song {query}|play music by {query}|listen to {query} on {app}|play some music|play music|start playing {query}|play me {query}|let me hear {query}|put {query} on {app}|play a song by {query}|I feel like listening to {query}|blast {query}|play {query} for me on {app}|queue up {query}|could you put on some {query}|throw on {query} on {app}|can you play {query} please',
        'weather': 'what’s the weather|weather in {query}|what’s the weather in {query}|weather|how’s the weather today|is it going to rain|will it rain today|weather forecast|forecast for {query}|how hot is it in {query}|what’s the temperature outside|weather tomorrow|is it cold outside|show me the weather|weather for {query}|do I need an umbrella today|what’s the weather like in {query}|how’s the weather in {query} this weekend|temperature in {query}|is it sunny in {query}|check the weather|tell me the forecast for {query}',
        'navigate': 'navigate to {query}|take me to {query} with {app}|directions to {query}|drive to {query}|navigate to {query} with {app}|get me to {query}|how do I get to {query}|start navigation to {query}|open {app} and navigate to {query}|route to {query}|show me the way to {query}|I need to get to {query}|lead me to {query}|guide me to {query}|find the route to {query} on {app}|let’s drive to {query}|drive me to {query} using {app}|get directions to {query}|plot a route to {query}|navigate me to {query} please|set {app} to {query}|can you navigate to {query}',
        'find_nearby': 'find {query} near me|{query} near me|where is the nearest {query}|is there a {query} nearby|show me {query} nearby|find the closest {query}|{query} around here|look for {query} around me|any {query} close by|nearest {query}|I’m looking for a {query} nearby|where can I find {query} near here|show {query} on the map|find me a {query} close to me|{query} in the area|is there any {query} around|locate the nearest {query}|which {query} is closest|point me to a {query} nearby|{query} within walking distance|what {query} is open near me|could you find {query} nearby',
        'volume_up': 'volume up|turn up the volume|louder|increase the volume|raise the volume|make it louder|turn it up|crank it up|more volume|pump up the volume|I can’t hear turn it up|unmute|unmute the phone|turn the sound up|max volume|volume higher|boost the volume|a bit louder please|can you make it louder|raise the sound|sound up|turn the music up',
        'volume_down': 'volume down|turn down the volume|quieter|lower the volume|decrease the volume|make it quieter|turn it down|less volume|too loud|softer|turn the sound down|volume lower|reduce the volume|a bit quieter please|can you lower the volume|sound down|turn the music down|it’s too loud turn it down|bring the volume down|lower the sound|drop the volume|tone it down',
        'volume_mute': 'mute|mute the sound|turn off the sound|no sound|mute the volume|mute it|cut the sound|kill the sound|sound off|quiet please|turn the volume off|mute everything|mute the music|mute the video|mute media|zero volume|silence the music|volume off|go mute|can you mute it|mute this|sound off please',
    },
    'he': {
        'play_media': 'תנגן {query}|נגן {query}|תשמיע {query}|תשמיעי {query}|תנגני {query}|תנגן את {query} ב{app}|תשים {query}|תשים לי {query} ב{app}|אני רוצה לשמוע {query}|תנגן שיר של {query}|תשמיע לי מוזיקה|תנגן מוזיקה|תפעיל את {query} ב{app}|תשמיע את השיר {query}|בא לי לשמוע {query}|תנגן לי {query}|שים {query} ב{app}|תדליק מוזיקה|תשמיע שירים של {query}|תפעילי לי את {query}|תשמיע לי את {query} ב{app}|אפשר לשמוע {query}',
        'weather': 'מה מזג האוויר|מזג האוויר|מזג האוויר ב{query}|מה מזג האוויר ב{query}|תחזית מזג אוויר|יירד גשם היום|כמה מעלות בחוץ|כמה חם ב{query}|תחזית ל{query}|מזג האוויר מחר|קר בחוץ|תראה לי את מזג האוויר|מזג אוויר ל{query}|צריך מטריה היום|איך מזג האוויר היום|איך מזג האוויר ב{query}|מה הטמפרטורה ב{query}|יהיה גשם ב{query}|תבדוק את מזג האוויר|מה התחזית לסוף השבוע ב{query}|תגיד לי מה מזג האוויר ב{query}|חם היום בחוץ',
        'navigate': 'נווט ל{query}|תנווט ל{query}|תנווטי ל{query}|קח אותי ל{query} עם {app}|תיקח אותי ל{query} ב{app}|נווט ל{query} ב{app}|תנווט ל{query} עם {app}|איך מגיעים ל{query}|הוראות הגעה ל{query}|תתחיל ניווט ל{query}|מסלול ל{query}|תראה לי את הדרך ל{query}|אני צריך להגיע ל{query}|תביא אותי ל{query}|ניווט ל{query}|תפתח {app} ותנווט ל{query}|בוא ניסע ל{query}|תכוון אותי ל{query}|תעשה לי ניווט ל{query} ב{app}|תוביל אותי ל{query}|אפשר ניווט ל{query}|תנווט אותי ל{query} בבקשה',
        'find_nearby': 'תמצא {query} קרוב אליי|{query} קרוב אליי|{query} בסביבה|איפה {query} הכי קרוב|יש {query} באזור|תראה לי {query} בסביבה|תמצאי {query} קרוב|{query} ליד הבית|איפה יש {query} פה|אני מחפש {query} בסביבה|{query} באזור שלי|{query} הכי קרוב|תמצא לי {query} באזור|יש פה {query} קרוב|איפה אפשר למצוא {query} פה|תראה במפה {query} קרוב|תמצאי לי {query} ליד|{query} במרחק הליכה|יש {query} פתוח בסביבה|איפה יש {query} קרוב אליי|תוכל למצוא {query} בסביבה|אני צריכה {query} קרוב',
        'volume_up': 'תגביר|תגביר את הווליום|תגבירי|תעלה את הווליום|יותר חזק|תגביר את הקול|תעלה ווליום|ווליום למעלה|תגביר את המוזיקה|לא שומעים תגביר|בטל השתקה|תבטל את ההשתקה|תגביר קצת|תעלי את הקול|קול חזק יותר|ווליום מקסימום|תגביר את הצליל|תרים את הווליום|קצת יותר חזק בבקשה|אפשר יותר חזק|תגביר לי|תעלה את העוצמה',
        'volume_down': 'תנמיך|תנמיך את הווליום|תנמיכי|תוריד את הווליום|יותר חלש|תנמיך את הקול|תוריד ווליום|ווליום למטה|תנמיך את המוזיקה|חזק מדי|תוריד קצת|תורידי את הקול|קול חלש יותר|תחליש|תחליש את הצליל|תוריד את העוצמה|קצת יותר חלש בבקשה|אפשר יותר בשקט|תנמיך לי|זה רועש מדי תנמיך|תוריד את הקול קצת|תנמיך את העוצמה',
        'volume_mute': 'השתק|תשתיק|תשתיקי|השתקה|תשתיק את הסאונד|בלי קול|תכבה את הקול|תכבה את הסאונד|תשתיק את המוזיקה|תשתיק את זה|סאונד כבוי|תוריד את הקול לגמרי|תשתיק את הווליום|אין קול|תשתיקי את הסרטון|תפסיק את הקול|ווליום אפס|השתק בבקשה|קול כבוי|תכבי את הקול|אפשר להשתיק|תשתיק לי',
    },
    'ru': {
        'play_media': 'включи {query}|поставь песню {query}|включи {query} на {app}|хочу послушать {query}|включи музыку',
        'weather': 'какая погода|погода в {query}|будет ли дождь|прогноз погоды на завтра|сколько градусов в {query}',
        'navigate': 'проложи маршрут до {query}|как доехать до {query}|навигация до {query} в {app}|построй маршрут до {query}|веди меня до {query}',
        'find_nearby': '{query} рядом со мной|{query} поблизости|где тут {query}|есть ли рядом {query}|покажи на карте {query} рядом',
        'volume_up': 'громче|сделай погромче|увеличь громкость|прибавь звук|включи звук',
        'volume_down': 'тише|сделай потише|уменьши громкость|убавь звук|слишком громко',
        'volume_mute': 'выключи звук|без звука|отключи звук|убери звук|звук на ноль',
    },
    'fr': {
        'play_media': 'joue {query}|mets {query}|mets {query} sur {app}|je veux écouter {query}|mets de la musique',
        'weather': 'météo|la météo à {query}|il va pleuvoir aujourd’hui|prévisions météo pour demain|quelle température à {query}',
        'navigate': 'emmène moi à {query}|itinéraire vers {query}|navigue vers {query} avec {app}|comment aller à {query}|guide moi jusqu’à {query}',
        'find_nearby': '{query} près de moi|trouve {query} à proximité|où trouver {query} près d’ici|il y a {query} dans le coin|montre {query} autour de moi',
        'volume_up': 'monte le son|plus fort|augmente le volume|mets plus fort|réactive le son',
        'volume_down': 'baisse le son|moins fort|diminue le volume|c’est trop fort|baisse un peu',
        'volume_mute': 'coupe le son|mode muet|mets en sourdine|plus de son|son coupé',
    },
    'zh': {
        'play_media': '播放{query}|放一首{query}|在{app}上播放{query}|我想听{query}|放点音乐',
        'weather': '{query}天气|今天会下雨吗|{query}的天气怎么样|明天天气预报|{query}现在多少度',
        'navigate': '导航到{query}|带我去{query}|用{app}导航到{query}|去{query}怎么走|开车去{query}',
        'find_nearby': '附近的{query}|找一下附近的{query}|最近的{query}在哪里|附近有{query}吗|帮我找附近的{query}',
        'volume_up': '大声点|调高音量|音量调大|声音大一点|取消静音',
        'volume_down': '小声点|调低音量|音量调小|声音小一点|太吵了',
        'volume_mute': '静音|关掉声音|把声音关了|声音关掉|设为静音',
    },
}

# Same topics, not something Blink does: stay unknown.
NEAR_MISS = {
    'en': 'pause the music|next song|skip this song|who sings this song|what song is this|stop navigation|cancel the route|how much traffic is there|what’s the air quality|is the beach open|turn on the radio|share my location with {contact}|where am I|save this place|rate this restaurant|book a table at a restaurant|order a pizza|delete this song|like this video|subscribe to this channel|what’s my address|download this song',
    'he': 'תעצור את המוזיקה|השיר הבא|תדלג על השיר|מי שר את השיר הזה|איזה שיר זה|תפסיק את הניווט|תבטל את המסלול|כמה פקקים יש|מה איכות האוויר|החוף פתוח|תדליק את הרדיו|תשתף את המיקום שלי עם {contact}|איפה אני|תשמור את המקום הזה|תדרג את המסעדה|תזמין שולחן במסעדה|תזמין פיצה|תמחק את השיר הזה|תעשה לייק לסרטון|תירשם לערוץ|מה הכתובת שלי|תוריד את השיר הזה',
    'ru': 'следующая песня|останови навигацию|какие пробки|где я|закажи пиццу',
    'fr': 'chanson suivante|arrête la navigation|il y a des bouchons|où suis je|commande une pizza',
    'zh': '下一首歌|停止导航|堵车吗|我在哪里|订一份披萨',
}

# Per-intent {query} pools. he/en split train/validation/test; ru/fr/zh one list (grammatical case fixed by template).
POOLS = {
    'play_media': {
        'train': {'en': ['Bohemian Rhapsody', 'Shape of You', 'Imagine Dragons', 'Taylor Swift', 'Coldplay', 'Bad Bunny', 'Adele', 'the Beatles',
                         'lofi hip hop', 'relaxing piano music', 'Eminem', 'Dua Lipa', 'Ed Sheeran', 'Queen', 'jazz for studying', 'workout music',
                         'Billie Eilish', 'Bruno Mars', 'Despacito', 'Hotel California', 'Bob Marley', 'kids songs'],
                  'he': ['עומר אדם', 'אייל גולן', 'נועה קירל', 'שלמה ארצי', 'אריק איינשטיין', 'עדן חסון', 'משינה', 'מוזיקה שקטה', 'שירי ילדים',
                         'ישי ריבו', 'עידן רייכל', 'מוזיקה מזרחית', 'אושר כהן', 'עברי לידר', 'ריטה', 'שלום חנוך', 'שירי שבת', 'Coldplay', 'טיילור סוויפט']},
        'validation': {'en': ['Michael Jackson', 'Rihanna', 'Frank Sinatra', 'rain sounds'], 'he': ['מרגי', 'עדן בן זקן', 'ברי סחרוף', 'מוזיקה לשינה']},
        'test': {'en': ['The Weeknd', 'Beyonce', 'Pink Floyd', 'Mozart', 'Lady Gaga'], 'he': ['הדג נחש', 'סטטיק', 'קרן פלס', 'שירי חנוכה', 'עמיר בניון']},
        'ru': ['Кино', 'Земфиру', 'Imagine Dragons', 'спокойную музыку', 'Пугачёву'], 'fr': ['Stromae', 'Edith Piaf', 'Daft Punk', 'Angèle', 'du jazz'],
        'zh': ['周杰伦', '邓紫棋', '轻音乐', '五月天', '钢琴曲'],
    },
    'navigate': {
        'train': {'en': ['the airport', 'Tel Aviv', 'Haifa', 'work', 'Dizengoff Center', 'the beach', 'Jerusalem', 'Ben Gurion airport', 'the mall',
                         'Herzliya', 'the train station', 'Azrieli', 'my mom’s house', 'Eilat', 'Beersheba', 'the Western Wall', '10 Herzl Street Rishon LeZion'],
                  'he': ['שדה התעופה', 'תל אביב', 'חיפה', 'עבודה', 'דיזנגוף סנטר', 'ים', 'ירושלים', 'נתב״ג', 'קניון', 'הרצליה', 'תחנת הרכבת',
                         'עזריאלי', 'אילת', 'באר שבע', 'כותל', 'רחוב הרצל 10 ראשון לציון', 'בית של אמא']},
        'validation': {'en': ['Netanya', 'the hospital', 'Rehovot', 'Bloomfield Stadium'], 'he': ['נתניה', 'בית החולים', 'רחובות', 'קניון עזריאלי']},
        'test': {'en': ['Ashdod', 'the university', 'Modiin', 'Petah Tikva', 'Caesarea'], 'he': ['אשדוד', 'אוניברסיטה', 'מודיעין', 'פתח תקווה', 'קיסריה']},
        'ru': ['аэропорта', 'вокзала', 'центра', 'Хайфы', 'работы'], 'fr': ['l’aéroport', 'la gare', 'Paris', 'Haïfa', 'mon travail'],
        'zh': ['机场', '火车站', '公司', '特拉维夫', '海法'],
    },
    'find_nearby': {
        'train': {'en': ['pharmacy', 'gas station', 'restaurants', 'coffee', 'supermarket', 'ATM', 'hospital', 'parking', 'sushi', 'pizza place',
                         'bakery', 'gym', 'hotel', 'bank', 'barber', 'post office', 'falafel'],
                  'he': ['בית מרקחת', 'תחנת דלק', 'מסעדות', 'בית קפה', 'סופר', 'כספומט', 'חניה', 'סושי', 'פיצריה', 'מאפייה', 'חדר כושר', 'מלון', 'בנק',
                         'מספרה', 'סניף דואר', 'פלאפל']},
        'validation': {'en': ['florist', 'vet', 'ice cream'], 'he': ['חנות פרחים', 'וטרינר', 'גלידה']},
        'test': {'en': ['dentist', 'playground', 'car wash', 'shawarma'], 'he': ['רופא שיניים', 'גן שעשועים', 'שטיפת רכב', 'שווארמה']},
        'ru': ['аптека', 'заправка', 'кафе', 'банкомат', 'супермаркет'], 'fr': ['une pharmacie', 'un café', 'une boulangerie', 'un distributeur', 'un supermarché'],
        'zh': ['药店', '加油站', '咖啡店', '超市', '银行'],
    },
    'weather': {
        'train': {'en': ['Tel Aviv', 'Haifa', 'Jerusalem', 'London', 'New York', 'Eilat', 'Paris', 'Tiberias', 'Berlin', 'Rome', 'Netanya', 'Tokyo'],
                  'he': ['תל אביב', 'חיפה', 'ירושלים', 'לונדון', 'ניו יורק', 'אילת', 'פריז', 'טבריה', 'ברלין', 'רומא', 'נתניה', 'צפת']},
        'validation': {'en': ['Madrid', 'Ra’anana'], 'he': ['מדריד', 'רעננה']},
        'test': {'en': ['Athens', 'Nazareth', 'Dubai'], 'he': ['אתונה', 'נצרת', 'דובאי']},
        'ru': ['Москве', 'Хайфе', 'Иерусалиме', 'Лондоне', 'Эйлате'], 'fr': ['Paris', 'Lyon', 'Haïfa', 'Tel Aviv', 'Marseille'],
        'zh': ['北京', '上海', '特拉维夫', '海法', '东京'],
    },
}
APPS = {
    'play_media': {'en': ['YouTube', 'Spotify', 'YouTube Music'], 'he': ['יוטיוב', 'ספוטיפיי', 'יוטיוב מיוזיק', 'YouTube', 'Spotify'],
                   'ru': ['YouTube', 'Spotify'], 'fr': ['YouTube', 'Spotify'], 'zh': ['YouTube', 'Spotify']},
    'navigate': {'en': ['Waze', 'Google Maps', 'Maps'], 'he': ['ווייז', 'גוגל מפות', 'Waze', 'Google Maps', 'וויז'],
                 'ru': ['Waze', 'Google Maps'], 'fr': ['Waze', 'Google Maps'], 'zh': ['Waze', '谷歌地图']},
}
