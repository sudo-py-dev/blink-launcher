"""Shared definitions for Blink's on-device command model.

The tokenizer and n-gram hashing are mirrored exactly in the app (CommandTokenizer,
CommandModel); change them only together with the Kotlin side and its parity test.
"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent
DATA = ROOT / 'data'
RUNS = ROOT / 'runs'
BUNDLE = ROOT / 'bundle'
# What the app ships; evaluate.py compares a new bundle against it.
APP_ASSETS = ROOT.parent.parent / 'feature' / 'launcher' / 'src' / 'main' / 'assets' / 'command_nlu'

LENGTH = 64
INTENTS = [
    'open_app', 'open_setting', 'open_launcher_settings', 'call_contact', 'message_contact', 'search_web',
    'home', 'help', 'take_selfie', 'take_photo', 'record_video', 'set_alarm', 'set_timer',
    'flashlight_on', 'flashlight_off', 'open_device_settings', 'ask_time', 'ask_date', 'ask_battery', 'ask_alarm',
    'play_media', 'weather', 'navigate', 'find_nearby', 'volume_up', 'volume_down', 'volume_mute',
    'greeting', 'thanks', 'ask_name', 'how_are_you', 'unknown',
]
UNKNOWN = INTENTS.index('unknown')
KINDS = ['app', 'contact', 'setting', 'messenger', 'phone', 'query', 'time', 'duration']
SLOTS = ['O'] + [p + '-' + k for k in KINDS for p in ['B', 'I']]
RISKS = ['negation', 'cancellation', 'multi_action', 'unsupported', 'ambiguous']
# The entity an intent must have to be actionable, and the ones it may have.
REQUIRED = {'open_app': ['app'], 'open_setting': ['setting'], 'call_contact': ['contact', 'phone'],
            'message_contact': ['contact', 'phone'], 'search_web': ['query'], 'navigate': ['query'], 'find_nearby': ['query']}
OPTIONAL = {'set_alarm': ['time'], 'set_timer': ['duration'], 'play_media': ['query', 'app'], 'weather': ['query'],
            'navigate': ['app']}

GRAM_BUCKETS = 4096
GRAMS_PER_TOKEN = 8
HEBREW = range(0x05D0, 0x05EB)

# "hebrew-word-v3": Hebrew letters split off a one-letter prefix (ב/ל/ה/ו/מ/ש/כ glued to a word),
# Chinese per character, other scripts per word, punctuation per character.
_TOKEN = re.compile(r'[א-ת֑-ׇ]|[㐀-鿿]|(?:(?![א-ת֑-ׇ㐀-鿿])[^\W_])+|[^\w\s]', re.UNICODE)
_HEBREW_LETTER = re.compile(r'[א-ת֑-ׇ]')


def tokens(text):
    """[(token, start, end)] with UTF-16-compatible offsets into [text]."""
    ts = [(m.group().lower(), m.start(), m.end()) for m in _TOKEN.finditer(text)]
    result, i = [], 0
    while i < len(ts):
        word, a, b = ts[i]
        if _HEBREW_LETTER.fullmatch(word):
            j = i + 1
            while j < len(ts) and ts[j][1] == b and _HEBREW_LETTER.fullmatch(ts[j][0]):
                b = ts[j][2]
                j += 1
            result.append((text[a:a + 1].lower(), a, a + 1))
            if b > a + 1:
                result.append((text[a + 1:b].lower(), a + 1, b))
            i = j
        else:
            result.append(ts[i])
            i += 1
    return result


def render(template, values):
    """Fills {kind} placeholders; returns the text and its entity spans."""
    text, spans, pos = '', [], 0
    for m in re.finditer(r'\{(\w+)\}', template):
        text += template[pos:m.start()]
        v = values[m[1]]
        a = len(text)
        text += v
        spans.append({'label': m[1], 'start': a, 'end': len(text), 'text': v})
        pos = m.end()
    return text + template[pos:], spans


def utf16(text):
    data = text.encode('utf-16-le')
    return [data[i] | (data[i + 1] << 8) for i in range(0, len(data), 2)]


def fnv1a(units):
    """32-bit FNV-1a over UTF-16 code units (what Kotlin's String/Char gives)."""
    h = 0x811C9DC5
    for u in units:
        h ^= u
        h = (h * 0x01000193) & 0xFFFFFFFF
    return h


def skeleton(token):
    """Hebrew without the vowel letters י/ו except a final one: 'ישתי' and 'שתי' agree."""
    if not any(ord(c) in HEBREW for c in token):
        return token
    return ''.join(c for i, c in enumerate(token) if i == len(token) - 1 or c not in 'יו')


def grams(token):
    """Up to GRAMS_PER_TOKEN bucket ids (1..BUCKETS-1; 0 = padding) for one token:
    the Hebrew skeleton, then character trigrams of '<token>' (first 4 and last 3 if long)."""
    padded = [ord('<')] + utf16(token) + [ord('>')]
    tri = [padded[i:i + 3] for i in range(max(1, len(padded) - 2))]
    if len(tri) > GRAMS_PER_TOKEN - 1:
        tri = tri[:4] + tri[-(GRAMS_PER_TOKEN - 5):]
    keys = [[ord('#')] + utf16(skeleton(token))] + tri
    return [1 + fnv1a(k) % (GRAM_BUCKETS - 1) for k in keys]


def read(split, root=DATA):
    return [json.loads(s) for s in (root / (split + '.jsonl')).read_text().splitlines()]


def vocabulary():
    return json.loads((ROOT / 'vocabulary.json').read_text())


def manifest():
    return json.loads((DATA / 'manifest.json').read_text())


def encode(rows, vocab):
    import numpy as np
    n = len(rows)
    x = np.zeros((n, LENGTH), np.int32)
    g = np.zeros((n, LENGTH, GRAMS_PER_TOKEN), np.int32)
    y = np.zeros(n, np.int32)
    z = np.zeros_like(x)
    bound = np.zeros((n, len(KINDS), 2), np.int32)
    risk = np.zeros((n, len(RISKS)), np.float32)
    for i, r in enumerate(rows):
        ts = tokens(r['text'])
        assert len(ts) + 1 <= LENGTH, r['text']
        x[i, 0] = 2
        y[i] = INTENTS.index(r['intent'])
        for k in r.get('risks', []):
            risk[i, RISKS.index(k)] = 1
        for j, (w, a, b) in enumerate(ts, 1):
            x[i, j] = vocab.get(w, 1)
            ids = grams(w)
            g[i, j, :len(ids)] = ids
            for span in r['spans']:
                if a >= span['start'] and b <= span['end']:
                    z[i, j] = SLOTS.index(('B-' if a == span['start'] else 'I-') + span['label'])
        for span in r['spans']:
            a = next(j for j, (_, s, e) in enumerate(ts, 1) if s == span['start'])
            b = next(j for j, (_, s, e) in enumerate(ts, 1) if e == span['end'])
            bound[i, KINDS.index(span['label'])] = [a, b]
    return x, g, y, z, bound, risk
