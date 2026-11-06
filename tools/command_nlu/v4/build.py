"""Builds v4 data from v3 (relabelled where v4 now supports the request) plus new families,
real MASSIVE alarm requests with time spans, ASR-style padding and Hebrew spelling noise.
Test rows are built first and win any text collision, so nothing leaks into training.
Validation rows carry 'fold': development (model selection) or calibration (policy).
"""
import hashlib
import json
import random
import re
import sys
import tarfile
from collections import Counter
from pathlib import Path

from common import ROOT, V3, INTENTS, LENGTH, tokens, legacy
from spec import NEW, RELATIONS, SINGLE, APPS_REAL, TIMES, DURATIONS, FILLERS, NEAR_MISS, FAMILY_SPLITS

sys.path.append(str(V3))
import dataset as v3data  # noqa: E402  (entity pools; uses v4 'common' names it needs)
from data_spec import WRAP, QUERIES  # noqa: E402

SEED = 20261106
SPLITS = ['test', 'validation', 'train']
PER_FAMILY = {'train': 40, 'validation': 14, 'test': 14}
# Unwrapped unknown rows in v3 that v4 now handles (e.g. "take a photograph now").
ACTIVITY = re.compile(
    r'selfie|photo|picture|video|alarm|timer|flashlight|torch|wake me|'
    r'סלפי|תמונה|צלם|צילום|וידאו|סרטון|שעון מעורר|התראה|טיימר|פנס|תעיר|'
    r'селфи|фото|сним|видео|будильник|таймер|фонар|'
    r'selfie|photo|vidéo|réveil|alarme|minuteur|lampe|torche|'
    r'自拍|拍照|照片|视频|录像|闹钟|计时|手电', re.I)


def spelling_noise(value, rng):
    """Speech often adds or drops the Hebrew vowel letters י/ו ('אשתי' → 'אישתי')."""
    words = value.split(' ')
    i = rng.randrange(len(words))
    w = words[i]
    if len(w) < 3 or not re.search('[א-ת]', w):
        return value
    inner = [k for k in range(1, len(w) - 1) if w[k] in 'יו']
    if inner and rng.random() < .5:
        k = rng.choice(inner)
        w = w[:k] + w[k + 1:]
    elif w[1] not in 'יו':
        w = w[0] + rng.choice('יו') + w[1:]
    words[i] = w
    return ' '.join(words)


def contact(lang, split, rng):
    roll = rng.random()
    if lang in RELATIONS and roll < .35:
        return rng.choice(RELATIONS[lang])
    if lang in SINGLE[split] and roll < .7:
        return rng.choice(SINGLE[split][lang])
    pool_lang = lang if lang in v3data.NAMES else 'en'
    return rng.choice(v3data.entities(pool_lang, 'contact', split))


def app(lang, split, rng):
    if rng.random() < .5:
        return rng.choice(APPS_REAL[split])
    return rng.choice(v3data.entities(lang if lang in v3data.APPS else 'en', 'app', split))


def values(lang, split, rng):
    v = {
        'contact': contact(lang, split, rng), 'app': app(lang, split, rng),
        'messenger': rng.choice(legacy.MESSENGERS), 'setting': rng.choice(legacy.SETTINGS[lang]),
        'query': rng.choice(QUERIES[lang]), 'time': rng.choice(TIMES[lang]), 'duration': rng.choice(DURATIONS[lang]),
    }
    if lang == 'he':
        for key in ['contact', 'app']:
            if rng.random() < .25:
                v[key] = spelling_noise(v[key], rng)
    return v


def padded(template, lang, rng):
    if lang not in FILLERS or rng.random() < .4:
        return template
    before, after = FILLERS[lang]
    return rng.choice(before) + template + rng.choice(after)


def massive_alarms():
    """MASSIVE alarm_set utterances (human-localized) with their [time : …] spans."""
    archive = V3 / 'work/massive/massive-1.0.tar.gz'
    locales = {'en-US': 'en', 'he-IL': 'he', 'ru-RU': 'ru', 'fr-FR': 'fr', 'zh-CN': 'zh'}
    out = {s: [] for s in SPLITS}
    with tarfile.open(archive, 'r:gz') as tar:
        for locale, lang in locales.items():
            member = next(m for m in tar.getmembers() if Path(m.name).name == locale + '.jsonl')
            for line in tar.extractfile(member).read().decode().splitlines():
                row = json.loads(line)
                if row['intent'] != 'alarm_set':
                    continue
                text, spans, pos = '', [], 0
                annot = row['annot_utt']
                for m in re.finditer(r'\[(\w+)\s*:\s*([^\]]*?)\s*\]', annot):
                    text += annot[pos:m.start()]
                    start = len(text)
                    text += m[2]
                    if m[1] == 'time' and m[2].strip():
                        spans.append({'label': 'time', 'start': start, 'end': len(text), 'text': m[2]})
                    pos = m.end()
                text = re.sub(r'\s+', ' ', text + annot[pos:]).strip()
                # Re-find spans after whitespace normalisation.
                fixed = []
                for s in spans:
                    i = text.find(s['text'])
                    if i >= 0:
                        fixed.append({'label': 'time', 'start': i, 'end': i + len(s['text']), 'text': s['text']})
                ts = tokens(text)
                if len(ts) + 1 > LENGTH or not all(any(a == s['start'] for _, a, _ in ts) and any(b == s['end'] for _, _, b in ts) for s in fixed):
                    continue
                split = {'train': 'train', 'dev': 'validation', 'test': 'test'}[row['partition']]
                out[split].append({'text': text, 'intent': 'set_alarm', 'spans': fixed, 'language': lang,
                                   'family': f"massive-alarm:{row['id']}", 'risks': [], 'synthetic': False,
                                   'source': 'MASSIVE 1.0', 'source_intent': 'alarm_set', 'license': 'CC-BY-4.0'})
    return out


def fold_for(family):
    return 'development' if int(hashlib.sha256(family.encode()).hexdigest(), 16) % 2 == 0 else 'calibration'


def build():
    directory = ROOT / 'data'
    if (directory / 'manifest.json').exists():
        raise SystemExit('v4 data already frozen; make a new version instead of overwriting it.')
    directory.mkdir(exist_ok=True)
    v3_partition = json.loads((V3 / 'data/validation-partition.json').read_text())['indices']
    v3_fold = {i: k for k, idx in v3_partition.items() for i in idx}
    alarms = massive_alarms()
    seen = set()
    manifest = {'version': 4, 'seed': SEED, 'intents': INTENTS, 'base': 'v3 data, relabelled', 'dropped_from_v3': Counter()}
    for si, split in enumerate(SPLITS):
        rng = random.Random(SEED + si)
        rows = {}

        def add(text, intent, spans, lang, family, risks, **extra):
            text = re.sub(r'\s+', ' ', text).strip()
            if not text or text in seen or text in rows or len(tokens(text)) + 1 > LENGTH:
                return
            rows[text] = {'id': hashlib.sha256(text.encode()).hexdigest()[:20], 'text': text, 'intent': intent,
                          'spans': spans, 'language': lang, 'family': family, 'risks': risks, **extra}

        # 1. v3 rows, minus what v4 now supports.
        for index, r in enumerate(v3data_read(split)):
            unsupported_activity = (r['intent'] == 'unknown' and not set(r['risks']) & {'negation', 'cancellation', 'multi_action'}
                                    and (ACTIVITY.search(r['text']) or r.get('source_intent', '').startswith('alarm_set')))
            if unsupported_activity:
                manifest['dropped_from_v3'][split] += 1
                continue
            extra = {k: r[k] for k in ['source', 'source_intent', 'license', 'synthetic'] if k in r}
            if split == 'validation':
                fold = v3_fold.get(index, 'unused_cross_family')
                if fold == 'unused_cross_family':
                    continue
                extra['fold'] = fold
            add(r['text'], r['intent'], r['spans'], r['language'], 'v3:' + r['family'], r['risks'], **extra)
        # 2. New and short families.
        commands = []
        for lang, intents in NEW.items():
            for intent, joined in intents.items():
                families = joined.split('|')
                for family in FAMILY_SPLITS[len(families)][split]:
                    template = families[family]
                    count = PER_FAMILY[split] if '{' in template or lang in FILLERS else max(4, PER_FAMILY[split] // 4)
                    for _ in range(count):
                        v = values(lang, split, rng)
                        text, spans = legacy.render(padded(template, lang, rng), v)
                        name = f'v4:{lang}:{intent}:{family}'
                        extra = {'fold': 'development' if family % 2 == 0 else 'calibration'} if split == 'validation' else {}
                        if lang not in FILLERS and split == 'validation':
                            extra = {'fold': fold_for(text)}
                        add(text, intent, spans, lang, name, [], synthetic=True, **extra)
                        commands.append((text, lang, intent, family))
        # 3. Negated / cancelled / two-at-once versions of the new commands stay "unknown".
        wrap_range = {'train': range(0, 2), 'validation': range(2, 4), 'test': range(4, 6)}[split]
        new_commands = [c for c in commands if c[2] not in ['home', 'help'] and c[1] in WRAP]
        for _ in range({'train': 2400, 'validation': 500, 'test': 500}[split]):
            text, lang, intent, family = rng.choice(new_commands)
            category = rng.choice(['negation', 'cancellation', 'multi_action'])
            w = rng.choice(list(wrap_range))
            other = rng.choice([c for c in new_commands if c[1] == lang])[0]
            wrapped = WRAP[lang][category][w].format(command=text, other=other)
            name = f'v4:{lang}:risk:{category}:{w}:{intent}:{family}'
            extra = {'fold': 'development' if w % 2 == 0 else 'calibration'} if split == 'validation' else {}
            add(wrapped, 'unknown', [], lang, name, [category], synthetic=True, **extra)
        # 4. Real alarm requests and near misses.
        for r in alarms[split]:
            extra = {'fold': fold_for(r['family'])} if split == 'validation' else {}
            rest = {k: v for k, v in r.items() if k not in ['text', 'intent', 'spans', 'language', 'family', 'risks']}
            add(r['text'], r['intent'], r['spans'], r['language'], r['family'], r['risks'], **rest, **extra)
        for lang, items in NEAR_MISS.items():
            for i in FAMILY_SPLITS[12][split]:
                extra = {'fold': 'development' if i % 2 == 0 else 'calibration'} if split == 'validation' else {}
                add(items[i], 'unknown', [], lang, f'v4:{lang}:near-miss:{i}', ['unsupported'], synthetic=True, **extra)
        ordered = list(rows.values())
        rng.shuffle(ordered)
        seen.update(rows)
        path = directory / (split + '.jsonl')
        path.write_text(''.join(json.dumps(r, ensure_ascii=False) + '\n' for r in ordered))
        manifest[split] = {'count': len(ordered), 'intents': dict(Counter(r['intent'] for r in ordered)),
                           'languages': dict(Counter(r['language'] for r in ordered)),
                           'risks': dict(Counter(k for r in ordered for k in r['risks'])),
                           'sha256': hashlib.sha256(path.read_bytes()).hexdigest()}
        if split == 'validation':
            manifest[split]['folds'] = dict(Counter(r['fold'] for r in ordered))
        print(split, manifest[split]['count'], flush=True)
    manifest['dropped_from_v3'] = dict(manifest['dropped_from_v3'])
    (directory / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps(manifest, ensure_ascii=False, indent=1))


def v3data_read(split):
    return [json.loads(s) for s in (V3 / 'data' / (split + '.jsonl')).read_text().splitlines()]


if __name__ == '__main__':
    build()
