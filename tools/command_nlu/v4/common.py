"""v4 schema: v3 intents + on-device activities, time/duration entities, and hashed
character n-gram features per token (robust to ASR spelling variants and unseen words).
The n-gram hashing is mirrored exactly in the app (CommandTokenizer.grams).
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
V3 = ROOT.parent / 'v3'
sys.path.append(str(ROOT.parent / 'v2'))
import corpus as legacy  # noqa: E402

legacy.TOKENIZER = 'hebrew-word-v3'
tokens = legacy.tokens
LENGTH = 64

INTENTS = [
    'open_app', 'open_setting', 'open_launcher_settings', 'call_contact', 'message_contact', 'search_web',
    'home', 'help', 'take_selfie', 'take_photo', 'record_video', 'set_alarm', 'set_timer',
    'flashlight_on', 'flashlight_off', 'unknown',
]
UNKNOWN = INTENTS.index('unknown')
V3_INTENTS = ['open_app', 'open_setting', 'open_launcher_settings', 'call_contact', 'message_contact', 'search_web',
              'home', 'help', 'unknown']
KINDS = ['app', 'contact', 'setting', 'messenger', 'phone', 'query', 'time', 'duration']
SLOTS = ['O'] + [p + '-' + k for k in KINDS for p in ['B', 'I']]
RISKS = ['negation', 'cancellation', 'multi_action', 'unsupported', 'ambiguous']
# Which entity an intent must have to be actionable; time/duration are optional.
REQUIRED = {'open_app': ['app'], 'open_setting': ['setting'], 'call_contact': ['contact', 'phone'],
            'message_contact': ['contact', 'phone'], 'search_web': ['query']}
OPTIONAL = {'set_alarm': ['time'], 'set_timer': ['duration']}

GRAM_BUCKETS = 4096
GRAMS_PER_TOKEN = 8
HEBREW = range(0x05D0, 0x05EB)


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


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]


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
