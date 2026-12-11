"""One-time v14 TRAIN-ONLY augmentation. Existing validation/test bytes stay unchanged.

Test text is hashed solely to exclude duplicates, never inspected or used as examples.
No labels, metrics, or model predictions from the test influence training.
All additions are synthetic; independent human review remains pending.
"""
import hashlib
import json
import random
from collections import Counter

from common import DATA, ROOT, LENGTH, read, tokens, vocabulary
from control import CHAT

CORES = {
    'en': {
        'greeting': 'hey there assistant|hello my assistant|a very good morning|good evening assistant|hiya Blink|hello nice to see you|hey nice to meet you|morning there Blink|hello there my friend|hi again assistant|hey good afternoon|a big hello to you|hello and good morning|good to see you Blink|hi good evening|hello assistant Blink',
        'thanks': 'I really appreciate the help|that helped me thank you|you have been helpful thanks|thanks for doing that|thank you for your assistance|I am grateful for your help|that was useful thank you|thanks so much for helping me|thank you that worked|cheers for the help|many thanks for that|I appreciate what you did|thanks you helped a lot|you were very helpful thank you|thank you I appreciate it|thanks for your time',
        'ask_name': 'what name do you go by|could you introduce yourself to me|can you tell me who you are|remind me what you are called|what do people call you|how should I address you|may I ask your name|which assistant am I speaking to|tell me a little about yourself|are you the Blink assistant|I would like to know your name|what is the assistant called|can I know your name|please introduce yourself Blink|who is speaking to me right now|what should I call this assistant',
        'how_are_you': 'how has your day been|how are you getting on|is everything going well with you|how are you feeling this morning|are you having a good day|how are things going for you|hope you are doing well how are you|how have things been with you|are you feeling alright today|how is your morning going|how are you this evening|everything alright with you Blink|how are you getting along today|how has today been for you|are you well this morning|how is it going with you today',
    },
    'he': {
        'greeting': 'היי עוזר שלי|שלום עוזר אישי|בוקר נפלא בלינק|ערב נעים בלינק|היי טוב לראות אותך|שלום נעים להכיר|אהלן חבר שלי|שלום שוב בלינק|צהריים נעימים בלינק|היי לך עוזר|שלום ובוקר טוב|אהלן טוב לראות אותך|היי ערב נעים|שלום לך בלינק|בוקר טוב עוזר שלי|היי שלום לך',
        'thanks': 'ממש תודה על הסיוע|תודה זה ממש עזר לי|אני מודה לך על העזרה|תודה שהצלחת לעזור|תודה לך על הסבלנות|עזרת לי מאוד תודה|תודה רבה על הסיוע שלך|תודה זה בדיוק מה שרציתי|אני מעריך מאוד את העזרה|המון תודה על הכל|תודה שהקדשת לי זמן|תודה רבה לך בלינק|זה היה מועיל תודה|תודה מכל הלב בלינק|איזה יופי תודה לך|תודה רבה עזרת מאוד',
        'ask_name': 'באיזה שם לקרוא לך|אפשר לדעת איך קוראים לך|תזכיר לי מה השם שלך|איך לפנות אליך|אפשר שתציג את עצמך|איזה עוזר מדבר איתי|איך קוראים לעוזר שאני מדבר איתו|מה השם של העוזר הזה|תגידי לי מי את|האם קוראים לך בלינק|מי העוזר שעונה לי|אני רוצה לדעת איך קוראים לך|ספר לי מי אתה|תוכל לומר לי מה שמך|איך אני אמור לקרוא לך|איך לפנות לעוזר הזה',
        'how_are_you': 'איך היום שלך עובר|איך אתה מרגיש הבוקר|מה שלומך הערב|האם הכל בסדר אצלך|איך העניינים אצלך היום|איך את מרגישה היום|מה המצב איתך הבוקר|איך עובר עליך הערב|הכל הולך טוב אצלך|איך הולך היום בלינק|מה איתך היום עוזר|אתה מרגיש טוב היום|איך הבוקר שלך עובר|מה נשמע אצלך בלינק|איך עבר עליך היום|מה שלומך הבוקר בלינק',
    },
    'ru': {
        'greeting': 'привет мой помощник|добрый день Блинк|рад тебя видеть|привет снова Блинк',
        'thanks': 'спасибо за твою помощь|ты мне очень помог спасибо|благодарю за помощь|большое спасибо тебе',
        'ask_name': 'скажи как тебя зовут|можно узнать твоё имя|как мне к тебе обращаться|ты помощник Блинк',
        'how_are_you': 'как проходит твой день|как ты сегодня поживаешь|у тебя всё хорошо|как твоё настроение сегодня',
    },
    'fr': {
        'greeting': 'bonjour mon assistant|salut à toi Blink|content de te voir|bonjour encore Blink',
        'thanks': 'merci pour toute ton aide|je te remercie beaucoup|tu m’as bien aidé merci|un grand merci à toi',
        'ask_name': 'peux tu me dire ton nom|comment dois je t’appeler|quel assistant me parle|tu es l’assistant Blink',
        'how_are_you': 'comment se passe ta journée|comment vas tu aujourd’hui|tout va bien pour toi|comment te sens tu ce matin',
    },
    'zh': {
        'greeting': '你好我的助手|很高兴见到你|嗨又见面了|助手早上好',
        'thanks': '谢谢你的帮忙|真的非常感谢你|你帮了我大忙谢谢|多谢你的帮助',
        'ask_name': '我应该怎么称呼你|可以告诉我你的名字吗|请说说你是谁|你是哪个助手',
        'how_are_you': '你今天过得好吗|今天心情怎么样|你最近还好吧|你今天感觉怎么样',
    },
}
PADDING = {
    'en': (['', 'Blink, ', 'hey assistant, ', 'please, '], ['', ', Blink', ', my assistant']),
    'he': (['', 'בלינק, ', 'היי עוזר, ', 'בבקשה, '], ['', ', בלינק', ', עוזר שלי']),
    'ru': (['', 'Блинк, '], ['', ', помощник']),
    'fr': (['', 'Blink, '], ['', ', mon assistant']),
    'zh': (['', '助手，'], ['', '，助手']),
}
WRAPPERS = {
    'en': [('hey assistant, ', ', thanks for helping'), ('good morning Blink, ', ', thank you for that'),
           ('hello my assistant, ', ''), ('', ', thanks I appreciate it')],
    'he': [('היי עוזר שלי, ', ', תודה על הסיוע'), ('בוקר נפלא בלינק, ', ', תודה לך על העזרה'),
           ('שלום עוזר אישי, ', ''), ('', ', תודה אני מעריך את זה')],
}
NEAR = {
    'en': ['tell my colleague good morning', 'send everyone a greeting card', 'thank the driver for me',
           'what is my doctor called', 'how is my sister feeling today', 'how was the football match',
           'change your name to Alex', 'teach me how to greet people in Spanish',
           'write a thank you letter to my teacher', 'introduce me to your friends'],
    'he': ['תגיד לעמית שלי בוקר טוב', 'תשלח לכולם כרטיס ברכה', 'תגיד לנהג תודה בשמי',
           'איך קוראים לרופא שלי', 'איך אחותי מרגישה היום', 'איך היה משחק הכדורגל',
           'תשנה את השם שלך לאלכס', 'תלמד אותי לברך אנשים בספרדית',
           'תכתוב מכתב תודה למורה שלי', 'תכיר לי את החברים שלך'],
}


def key(text):
    return hashlib.sha256(' '.join(w for w, _, _ in tokens(text)).encode()).hexdigest()


def augment(training, heldout_keys):
    """Pure augmentation for tests; no held-out example is used as a source."""
    seen = {key(r['text']) for r in training} | heldout_keys
    additions = []

    def add(text, intent, lang, family, spans=None, risks=None):
        digest = key(text)
        ts = tokens(text)
        spans = spans or []
        if digest in seen or len(ts) + 1 > LENGTH:
            return
        if not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans):
            return
        seen.add(digest)
        additions.append(dict(id=hashlib.sha256(text.encode()).hexdigest()[:20], text=text, intent=intent,
                              spans=spans, risks=risks or [], language=lang, family=family, synthetic=True))

    for lang, labels in CORES.items():
        before, after = PADDING[lang]
        for intent, phrases in labels.items():
            for phrase in phrases.split('|'):
                for lead in before:
                    for tail in after:
                        add(lead + phrase + tail, intent, lang, 'v14:conversation:' + intent)
    rng = random.Random(20261114)
    groups = {}
    for row in training:
        if row['language'] in WRAPPERS and row['intent'] not in CHAT | {'unknown'} and not row['risks']:
            # Keep original commands; do not recursively wrap synthetic wrappers.
            if row['family'].startswith(('control:', 'greeting+', 'v14:')):
                continue
            groups.setdefault((row['language'], row['intent']), []).append(row)
    for (lang, intent), rows in sorted(groups.items()):
        for row in rng.sample(rows, min(24, len(rows))):
            lead, tail = rng.choice(WRAPPERS[lang])
            spans = [dict(s, start=s['start'] + len(lead), end=s['end'] + len(lead)) for s in row['spans']]
            add(lead + row['text'] + tail, intent, lang, 'v14:wrapped:' + intent, spans)
    for lang, phrases in NEAR.items():
        for phrase in phrases:
            for lead, tail in WRAPPERS[lang]:
                add(lead + phrase + tail, 'unknown', lang, 'v14:near', risks=['unsupported'])
    return additions


def record_templates():
    path = ROOT / 'templates.txt'
    existing = path.read_text().splitlines()
    candidates = [phrase for labels in CORES.values() for phrases in labels.values() for phrase in phrases.split('|')]
    candidates += [p for phrases in NEAR.values() for p in phrases]
    candidates += [before + '{command}' + after for wrappers in WRAPPERS.values() for before, after in wrappers]
    path.write_text('\n'.join(dict.fromkeys(existing + candidates)) + '\n')


def prepare():
    manifest_path = DATA / 'manifest.json'
    info = json.loads(manifest_path.read_text())
    if info['version'] != 14 or info.get('test_used') or info.get('conversation_augmented'):
        raise SystemExit('Requires unused v14 data with no previous conversation augmentation.')
    validation_bytes = (DATA / 'validation.jsonl').read_bytes()
    test_bytes = (DATA / 'test.jsonl').read_bytes()
    heldout_keys = {key(json.loads(line)['text']) for content in (validation_bytes, test_bytes) for line in content.splitlines()}
    training = read('train')
    added = augment(training, heldout_keys)
    training += added
    vocab = vocabulary()
    counts = Counter(w for row in training for w, _, _ in tokens(row['text']))
    words = sorted(w for w, count in counts.items() if count >= 3 and w not in vocab)
    next_id = max(vocab.values()) + 1
    vocab.update({w: next_id + i for i, w in enumerate(words)})
    info['train'] = dict(count=len(training), intents=dict(Counter(r['intent'] for r in training)),
                         languages=dict(Counter(r['language'] for r in training)))
    info['conversation_augmented'] = dict(version=14, added=len(added), intents=dict(Counter(r['intent'] for r in added)),
                                          new_training_words=len(words),
                                          validation_sha256=hashlib.sha256(validation_bytes).hexdigest(),
                                          test_sha256=hashlib.sha256(test_bytes).hexdigest())
    # Check held-out files before writing training artifacts.
    assert validation_bytes == (DATA / 'validation.jsonl').read_bytes()
    assert test_bytes == (DATA / 'test.jsonl').read_bytes()
    (DATA / 'train.jsonl').write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in training))
    (ROOT / 'vocabulary.json').write_text(json.dumps(vocab, ensure_ascii=False) + '\n')
    manifest_path.write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n')
    record_templates()
    print(json.dumps(info['conversation_augmented'], indent=2))


if __name__ == '__main__':
    prepare()
