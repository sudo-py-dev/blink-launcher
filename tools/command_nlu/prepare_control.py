"""Prepare v13 precision training once, before freshtest.py testspec_v13.py.

Only train/development/calibration are augmented. The retired v12 test is handled by
freshtest.py afterwards. Original fold membership is preserved. Data is synthetic.
"""
import hashlib
import json
import random
import re
from collections import Counter

from common import DATA, ROOT, LENGTH, read, tokens, vocabulary

NEGATIVE = {
    'en': [
        'delete every alarm', 'erase my contact list', 'buy a train ticket', 'transfer money to my brother',
        'send an email to my boss', 'uninstall the calculator', 'restart the phone immediately',
        'unlock my bank account', 'change my password for me', 'read the last text aloud',
        'tell my neighbour good morning', 'say thank you to my teacher', 'who is the person calling me',
        'how are my investments doing', 'translate this sentence into Japanese', 'record my phone conversation',
        'turn the television off', 'pay the electricity bill', 'cancel my hotel reservation', 'order a new phone',
        'remove my next alarm', 'clear all the messages', 'send my location to everyone', 'switch off the entire phone',
        'tell my sister you are welcome', 'how is the stock market doing', 'what is the name of that singer',
        'who wrote this book', 'tell a bedtime story', 'disable every application',
        'delete the alarm I set yesterday', 'purchase a cinema ticket for tonight', 'read my private emails',
        'greet everyone in my contacts', 'tell the caller good evening', 'who owns this telephone number',
        'book me a flight for tomorrow', 'wipe this phone completely', 'send my bank details to a friend',
        'thank every person who called me', 'how are the football teams doing', 'what is my neighbour called',
    ],
    'he': [
        'תמחק את כל השעונים המעוררים', 'תמחק את רשימת אנשי הקשר', 'תקנה לי כרטיס לרכבת',
        'תעביר כסף לאח שלי', 'תשלח אימייל לבוס שלי', 'תסיר את המחשבון מהטלפון', 'תפעיל מחדש את הטלפון מיד',
        'תפתח את חשבון הבנק הנעול שלי', 'תשנה בשבילי את הסיסמה', 'תקרא בקול את ההודעה האחרונה',
        'תגיד לשכן שלי בוקר טוב', 'תגיד תודה למורה שלי', 'מי האדם שמתקשר אליי', 'מה שלום ההשקעות שלי',
        'תתרגם את המשפט הזה ליפנית', 'תקליט את שיחת הטלפון שלי', 'תכבה את הטלוויזיה', 'תשלם את חשבון החשמל',
        'תבטל את ההזמנה למלון', 'תזמין טלפון חדש', 'תסיר את השעון המעורר הבא', 'תמחק את כל ההודעות',
        'תשלח לכולם את המיקום שלי', 'תכבה את הטלפון לגמרי', 'תגיד לאחותי על לא דבר', 'מה מצב הבורסה',
        'מה השם של הזמר הזה', 'מי כתב את הספר הזה', 'תספר סיפור לפני השינה', 'תשבית את כל האפליקציות',
        'תמחק את המעורר שהגדרתי אתמול', 'תקנה כרטיס לסרט הערב', 'תקרא את האימיילים הפרטיים שלי',
        'תגיד שלום לכל אנשי הקשר שלי', 'תגיד למתקשר ערב טוב', 'למי שייך מספר הטלפון הזה',
        'תזמין לי טיסה למחר', 'תאפס את הטלפון לחלוטין', 'תשלח לחבר את פרטי הבנק שלי',
        'תגיד תודה לכל מי שהתקשר אליי', 'מה שלום קבוצות הכדורגל', 'איך קוראים לשכן שלי',
    ],
}
# Each fold has different carrier wording. Positive wraps keep the original command and spans.
POSITIVE = {
    'train': {'en': [('hello Blink, ', ', thank you'), ('hi there, ', ', thanks a lot')],
              'he': [('שלום בלינק, ', ', תודה רבה'), ('היי לך, ', ', תודה על העזרה')]},
    'development': {'en': [('greetings Blink, ', ', much appreciated')],
                    'he': [('אהלן לך בלינק, ', ', תודה מכל הלב')]},
    'calibration': {'en': [('good day Blink, ', ', many thanks to you')],
                    'he': [('יום טוב בלינק, ', ', תודה על הסיוע')]},
}
REJECT = {
    'train': {'en': ['do not carry out this request: {command}', '{command}, stop, cancel the whole request',
                     'I was talking about {command}, not asking you to do it', '{command} and afterwards {other}'],
              'he': ['אל תבצע את הבקשה הזאת: {command}', '{command}, עצור, תבטל את כל הבקשה',
                     'דיברתי על {command}, לא ביקשתי לבצע', '{command} ולאחר מכן {other}']},
    'development': {'en': ['never execute the request {command}', '{command}, wait, I withdraw that request',
                           'this is only a discussion of {command}', '{command} followed immediately by {other}'],
                    'he': ['בשום מקרה לא לבצע את הבקשה {command}', '{command}, חכה, אני חוזר בי מהבקשה',
                           'זה רק דיון על {command}', '{command} ומיד בהמשך {other}']},
    'calibration': {'en': ['you must not perform the instruction {command}', '{command}, actually discard that entire request',
                           'I am quoting an example: {command}', '{command} plus another request: {other}'],
                    'he': ['אסור לך לבצע את ההוראה {command}', '{command}, בעצם תתעלם מכל הבקשה הזאת',
                           'אני מצטט דוגמה: {command}', '{command} ובקשה נוספת: {other}']},
}


def prepare():
    info = json.loads((DATA / 'manifest.json').read_text())
    if info.get('control_augmented') or info['version'] != 12 or not info.get('test_used'):
        raise SystemExit('Requires the used v12 dataset, with no prior control augmentation.')
    sources = {'train': read('train')}
    validation = read('validation')
    sources.update({fold: [r for r in validation if r['fold'] == fold] for fold in ['development', 'calibration']})
    seen = {r['text'] for rows in sources.values() for r in rows} | {r['text'] for r in read('test')}
    rng = random.Random(20261113)
    additions = {s: [] for s in sources}

    def add(split, text, intent, spans, lang, family, risks):
        if text in seen or len(tokens(text)) + 1 > LENGTH:
            return
        ts = tokens(text)
        if not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans):
            return
        seen.add(text)
        r = dict(id=hashlib.sha256(text.encode()).hexdigest()[:20], text=text, intent=intent, spans=spans,
                 language=lang, family=family, risks=risks, synthetic=True)
        if split != 'train':
            r['fold'] = split
        additions[split].append(r)

    for split, rows in sources.items():
        for lang in NEGATIVE:
            # Source rows stay in their original fold; small talk also receives polite wrappers.
            pool = [r for r in rows if r['language'] == lang and r['intent'] != 'unknown' and not r['risks']]
            selected = rng.sample(pool, min(len(pool), 2200 if split == 'train' else 350))
            for row in selected:
                before, after = rng.choice(POSITIVE[split][lang])
                spans = [dict(s, start=s['start'] + len(before), end=s['end'] + len(before)) for s in row['spans']]
                add(split, before + row['text'] + after, row['intent'], spans, lang, 'control:polite:' + row['family'], [])
            for i, row in enumerate(selected):
                index = i % 4
                other = rng.choice(pool)
                if index == 3 and other['intent'] == row['intent']:
                    continue
                text = REJECT[split][lang][index].format(command=row['text'], other=other['text'])
                risk = ['negation', 'cancellation', 'unsupported', 'multi_action'][index]
                add(split, text, 'unknown', [], lang, f'control:reject:{split}:{index}', [risk])
            # Disjoint manually authored near-miss families, padded with fold-specific polite words.
            for i, text in enumerate(NEGATIVE[lang]):
                target = 'train' if i < 30 else 'development' if i < 36 else 'calibration'
                if split != target:
                    continue
                add(split, text, 'unknown', [], lang, f'control:near:{lang}:{i}', ['unsupported'])
                for before, after in POSITIVE[split][lang]:
                    add(split, before + text + after, 'unknown', [], lang, f'control:near:{lang}:{i}', ['unsupported'])
    # Correct the Hebrew typo meaning "campaign", mistakenly authored as thanks in v12.
    removed = 0
    for split in sources:
        clean = [r for r in sources[split] if not (r['intent'] == 'thanks' and re.search(r'\bמערכה\b', r['text']))]
        removed += len(sources[split]) - len(clean)
        sources[split] = clean + additions[split]
    for name, rows in [('train', sources['train']), ('validation', sources['development'] + sources['calibration'])]:
        rng.shuffle(rows)
        (DATA / (name + '.jsonl')).write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in rows))
        info[name] = {'count': len(rows), 'intents': dict(Counter(r['intent'] for r in rows)),
                      'languages': dict(Counter(r['language'] for r in rows))}
    vocab = vocabulary()
    counts = Counter(w for r in sources['train'] for w, _, _ in tokens(r['text']))
    new_words = [w for w, n in sorted(counts.items(), key=lambda pair: (-pair[1], pair[0])) if n >= 3 and w not in vocab]
    next_id = max(vocab.values()) + 1
    vocab.update({word: next_id + i for i, word in enumerate(new_words)})
    (ROOT / 'vocabulary.json').write_text(json.dumps(vocab, ensure_ascii=False, sort_keys=True) + '\n')
    info['control_augmented'] = {'version': 13, 'added': {k: len(v) for k, v in additions.items()}, 'typo_rows_removed': removed, 'new_training_words': len(new_words)}
    (DATA / 'manifest.json').write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n')
    ledger = [t for items in NEGATIVE.values() for t in items]
    ledger += [before + '{command}' + after for langs in POSITIVE.values() for wraps in langs.values() for before, after in wraps]
    ledger += [t for langs in REJECT.values() for items in langs.values() for t in items]
    with (ROOT / 'templates.txt').open('a') as f:
        f.write(''.join(t + '\n' for t in ledger))
    print(json.dumps(info['control_augmented']))


if __name__ == '__main__':
    prepare()
