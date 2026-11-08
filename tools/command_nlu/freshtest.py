"""Makes a fresh test set for the next version, so it can be compared fairly with what ships.

    python freshtest.py testspec_v12.py

The spec file (see testspec_v11.py for the format) holds TEST, NEAR_MISS, VALUES and
INTENT_VALUES. Every phrasing is checked against templates.txt (all phrasings any version used);
a match is refused. Then the current test set, already used, is moved into training, the new one
replaces it, its phrasings are added to templates.txt and the manifest marks the test fresh.
"""
import hashlib
import importlib.util
import json
import random
import re
import sys
from collections import Counter

from common import DATA, LENGTH, ROOT, INTENTS, read, render, tokens

PER_TEMPLATE = 6
WRAPS = 160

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

# Spoken padding around a command: (before, after); the test uses the held-out last entry.
PADDING = {
    'en': (['um ', 'uh ', 'so ', 'okay ', 'hey Blink ', 'please ', 'can you ', 'alright ', 'could you ', 'hey there '],
           [' please', ' now', ' thanks', ' okay', ' for me', ' right now', ' quickly', ' thank you', ' asap', ' if you can']),
    'he': (['אה ', 'אממ ', 'יאללה ', 'טוב ', 'היי בלינק ', 'בבקשה ', 'בלינק ', 'רגע ', 'נו ', 'תגיד '],
           [' בבקשה', ' עכשיו', ' תודה', ' יאללה', ' מהר', ' אם אפשר', ' בבקשה תודה', ' כבר', ' רגע', ' דחוף']),
}


def carrier(template):
    """A phrasing's wording with its placeholders removed: what must not repeat."""
    return re.sub(r'\s+', ' ', re.sub(r'\{\w+\}', ' ', template)).strip().lower()


def padding(lang, rng):
    if lang not in PADDING or rng.random() < .45:
        return '', ''
    before, after = PADDING[lang]
    return (before[-1] if rng.random() < .6 else ''), (after[-1] if rng.random() < .6 else '')


def phone(rng):
    d = lambda n: ''.join(rng.choice('0123456789') for _ in range(n))  # noqa: E731
    return rng.choice([f'05{rng.randrange(10)}{d(7)}', f'05{rng.randrange(10)} {d(3)} {d(4)}', f'+972 5{rng.randrange(10)} {d(3)} {d(4)}'])


def used_templates():
    return [line for line in (ROOT / 'templates.txt').read_text().splitlines() if line and not line.startswith('#')]


def load(path):
    spec = importlib.util.spec_from_file_location('testspec', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def build(spec, seed):
    used = {carrier(t) for t in used_templates()}
    phrasings = [t for lang in spec.TEST for joined in spec.TEST[lang].values() for t in joined.split('|')]
    phrasings += [t for items in spec.NEAR_MISS.values() for t in items]
    clashes = [t for t in phrasings if carrier(t) in used]
    if clashes:
        raise SystemExit('Already used, write new wording: ' + json.dumps(clashes, ensure_ascii=False))
    train, validation, old_test = read('train'), read('validation'), read('test')
    seen = {r['text'] for r in train + validation + old_test}
    rng = random.Random(seed)
    test = {}

    def add(text, intent, spans, lang, family, risks):
        text = re.sub(r'\s+', ' ', text).strip()
        if not text or text in seen or text in test or len(tokens(text)) + 1 > LENGTH:
            return False
        ts = tokens(text)
        if not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in spans):
            return False
        test[text] = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent, 'spans': spans,
                      'language': lang, 'family': family, 'risks': risks, 'synthetic': True}
        return True

    def values(lang, intent):
        v = {kind: rng.choice(pool[lang]) for kind, pool in spec.VALUES.items()}
        v['phone'] = phone(rng)
        for kind, pool in spec.INTENT_VALUES.get(intent, {}).items():
            v[kind] = rng.choice(pool[lang])
        return v

    bare = []
    for lang, intents in spec.TEST.items():
        for intent, joined in intents.items():
            assert intent in INTENTS, intent
            for family, template in enumerate(joined.split('|')):
                for _ in range(PER_TEMPLATE if '{' in template else 3):
                    v = values(lang, intent)
                    before, after = padding(lang, rng)
                    text, spans = render(before + template + after, v)
                    if add(text, intent, spans, lang, f'{seed}:{lang}:{intent}:{family}', []):
                        bare.append((render(template, v)[0], lang, intent))
    wrapped = 0
    languages = sorted({lang for _, lang, _ in bare})
    for _ in range(WRAPS * 4):
        if wrapped >= WRAPS:
            break
        lang = rng.choice(languages)
        command, _, intent = rng.choice([c for c in bare if c[1] == lang])
        category = rng.choice(['negation', 'cancellation', 'multi_action'])
        options = WRAPPERS[lang][category]
        w = rng.randrange(len(options))
        if category == 'negation' and lang == 'he' and w != 6 and not command.startswith('ת'):
            continue
        if category == 'negation' and lang == 'en' and (not command[0].islower() or command.startswith('can ')):
            continue
        other = rng.choice([c for c in bare if c[1] == lang and c[2] != intent])[0]
        wrapped += add(options[w].format(command=command, other=other), 'unknown', [], lang, f'{seed}:wrap:{lang}:{category}', [category])
    for lang, items in spec.NEAR_MISS.items():
        for family, text in enumerate(items):
            for _ in range(2):
                before, after = padding(lang, rng)
                add(before + text + after, 'unknown', [], lang, f'{seed}:{lang}:near-miss:{family}', ['unsupported'])
    return train + old_test, validation, list(test.values()), phrasings


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    info = json.loads((DATA / 'manifest.json').read_text())
    if not info.get('test_used'):
        raise SystemExit('The current test set has not been used yet; evaluate with it first.')
    version = info['version'] + 1
    train, validation, test, phrasings = build(load(sys.argv[1]), seed=20261100 + version)
    for name, rows in [('train', train), ('validation', validation), ('test', test)]:
        random.Random(version).shuffle(rows)
        (DATA / (name + '.jsonl')).write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in rows))
        info[name] = {'count': len(rows), 'intents': dict(Counter(r['intent'] for r in rows)),
                      'languages': dict(Counter(r['language'] for r in rows))}
    info.update({'version': version, 'test_used': False, 'note': f'v{version} test: fresh phrasings from {sys.argv[1]}'})
    (DATA / 'manifest.json').write_text(json.dumps(info, ensure_ascii=False, indent=2) + '\n')
    with open(ROOT / 'templates.txt', 'a') as f:
        f.write(''.join(t.strip() + '\n' for t in phrasings))
    print({k: info[k]['count'] for k in ['train', 'validation', 'test']}, info['test']['intents'])
