"""v12 training phrasings: small talk the assistant answers aloud. Used by addintents.py.

CORES: language -> intent -> phrasings separated by '|'. In he/en lists the last 2 go to the
calibration fold and the 2 before them to the development fold; ru/fr/zh: the last one to
validation, the rest to training.
RELABEL: earlier rows whose whole text (spoken padding aside) is one of these were "not a
command"; they now get the intent.
GREETINGS: said before a real command ("שלום, תפתח וואטסאפ"): the command keeps its label.
NEAR_MISS: close to small talk, but Blink does nothing (stay unknown).
Assistant-authored synthetic data; independent human review is still pending.
"""

NEW_INTENTS = ['greeting', 'thanks', 'ask_name', 'how_are_you']

CORES = {
    'en': {
        'greeting': 'hello|hi|hey|hello there|hi there|good morning|good evening|good afternoon|morning|hey Blink how’s it going|hi Blink|hello Blink|yo|greetings|hey you|good night|hiya|howdy|evening|nice to meet you|hello again|hey there Blink',
        'thanks': 'thank you|thanks|thanks a lot|thank you so much|many thanks|thanks Blink|thank you Blink|cheers|much appreciated|thanks for the help|thank you very much|great thanks|appreciate it|thanks a bunch|thank you for helping|that’s great thank you|perfect thanks|thanks again|awesome thank you|nice one thanks|thank you kindly|I appreciate your help',
        'ask_name': 'what’s your name|who are you|what are you|what is your name|tell me your name|what should I call you|do you have a name|who am I talking to|introduce yourself|what are you called|who is this|what’s your name again|are you Blink|what kind of assistant are you|who made you|what do I call you|who’s speaking|tell me who you are|what are you exactly|say your name|who am I speaking with|what’s this assistant called',
        'how_are_you': 'how are you|how are you doing|how’s it going|how do you do|are you okay|how have you been|what’s up|how are things|how’s your day|you doing okay|how are you today|how’s life|how do you feel|are you doing well|all good with you|how’ve you been doing|how is everything|what’s new with you|feeling good today|how are you holding up|you alright|how’s your day going',
    },
    'he': {
        'greeting': 'שלום|היי|הי|שלום לך|בוקר טוב|ערב טוב|צהריים טובים|לילה טוב|אהלן|אהלן בלינק|היי בלינק|שלום בלינק|מה הולך|יאללה היי|בוקר אור|אהלן וסהלן|שלום שלום|היי שם|ברוך הבא|נעים מאוד|שלום שוב|בוקר טוב בלינק',
        'thanks': 'תודה|תודה רבה|תודה לך|תודה בלינק|תודה רבה לך|מערכה|תודה על העזרה|אחלה תודה|מעולה תודה|תודה ענקית|תודה תודה|יופי תודה|תודה אחי|תודה מותק|מושלם תודה|תודה שוב|תודה על הכל|אני מעריך את זה|כל הכבוד תודה|סבבה תודה|תודה רבה באמת|תודה שעזרת לי',
        'ask_name': 'איך קוראים לך|מי אתה|מה אתה|מה השם שלך|מה שמך|תגיד לי איך קוראים לך|איך לקרוא לך|יש לך שם|עם מי אני מדבר|תציג את עצמך|מי זה|את בלינק|אתה בלינק|איזה עוזר אתה|מי יצר אותך|מי את|איך אומרים את השם שלך|מי מדבר|תגיד מי אתה|מה אתה בדיוק|תגיד את השם שלך|איך קוראים לעוזר הזה',
        'how_are_you': 'מה שלומך|מה נשמע|מה קורה|מה המצב|איך אתה|איך את|הכל טוב|מה העניינים|איך הולך|מה איתך|איך היה היום שלך|אתה בסדר|מה שלומך היום|איך אתה מרגיש|מה חדש|הכל בסדר איתך|מה קורה איתך|איך עובר היום|שלומך טוב|מה שלומך בלינק|איך הולך לך|את בסדר',
    },
    'ru': {
        'greeting': 'привет|здравствуй|доброе утро|добрый вечер|приветствую',
        'thanks': 'спасибо|большое спасибо|благодарю|спасибо за помощь|спасибо тебе',
        'ask_name': 'как тебя зовут|кто ты|как твоё имя|представься|с кем я говорю',
        'how_are_you': 'как дела|как ты|как поживаешь|как настроение|всё хорошо',
    },
    'fr': {
        'greeting': 'bonjour|salut|bonsoir|coucou|bonne journée',
        'thanks': 'merci|merci beaucoup|je te remercie|merci pour ton aide|merci bien',
        'ask_name': 'comment tu t’appelles|qui es tu|quel est ton nom|présente toi|à qui je parle',
        'how_are_you': 'comment ça va|ça va|comment vas tu|tu vas bien|quoi de neuf',
    },
    'zh': {
        'greeting': '你好|早上好|晚上好|嗨|您好',
        'thanks': '谢谢|非常感谢|谢谢你|多谢|感谢你的帮助',
        'ask_name': '你叫什么名字|你是谁|你的名字是什么|介绍一下你自己|我在和谁说话',
        'how_are_you': '你好吗|最近怎么样|你还好吗|过得怎么样|今天好吗',
    },
}

RELABEL = {
    'greeting': ['hello', 'hello there', 'hi', 'hey', 'good morning', 'שלום', 'שלום לך', 'היי', 'בוקר טוב', 'привет', 'bonjour', '你好'],
    'thanks': ['thank you', 'thanks', 'thank you so much', 'תודה', 'תודה רבה', 'спасибо', 'merci', '谢谢'],
    'ask_name': ['what’s your name', "what's your name", 'who are you', 'איך קוראים לך', 'מי אתה'],
    'how_are_you': ["how's it going", 'how’s it going', 'how are you', 'מה שלומך', 'מה נשמע'],
}

GREETINGS = {
    'en': ['hi, ', 'hello, ', 'hey, ', 'good morning, ', 'hi Blink, '],
    'he': ['שלום, ', 'היי, ', 'בוקר טוב, ', 'אהלן, ', 'ערב טוב, '],
}

NEAR_MISS = {
    'en': ['say hello to everyone', 'tell me a joke', 'how old are you', 'what’s the meaning of life', 'are you a robot',
           'do you love me', 'sing me a song', 'what’s your favorite color', 'can you dance', 'where do you live',
           'tell me a story', 'are you smarter than me'],
    'he': ['תגיד שלום לכולם', 'ספר לי בדיחה', 'בן כמה אתה', 'מה הטעם של החיים', 'אתה רובוט', 'אתה אוהב אותי', 'תשיר לי שיר',
           'מה הצבע האהוב עליך', 'אתה יודע לרקוד', 'איפה אתה גר', 'ספר לי סיפור', 'אתה יותר חכם ממני'],
}
