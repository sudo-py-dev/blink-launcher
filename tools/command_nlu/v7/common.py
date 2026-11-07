"""v7 keeps the v4-v6 tokenizer, n-gram hashing and model architecture (same entity kinds) and
adds seven intents: play_media, weather, navigate, find_nearby, volume_up, volume_down and
volume_mute. Songs, places and cities use the existing `query` kind; YouTube/Spotify/Waze/Maps
the `app` kind. This module loads v6's common, points ROOT at v7, extends the intent list and
the entity rules in every module that reads them, and registers itself as `common`."""
import importlib.util
import json
import sys
from pathlib import Path

_SELF = sys.modules[__name__]  # v6 re-registers `common` while it loads
_V6 = Path(__file__).resolve().parent.parent / 'v6'
_spec = importlib.util.spec_from_file_location('v6_common', _V6 / 'common.py')
_v6 = importlib.util.module_from_spec(_spec)
sys.modules['v6_common'] = _v6
_spec.loader.exec_module(_v6)
globals().update({k: v for k, v in vars(_v6).items() if not k.startswith('__')})

ROOT = Path(__file__).resolve().parent
V6 = _V6
ACTIONS = ['play_media', 'weather', 'navigate', 'find_nearby', 'volume_up', 'volume_down', 'volume_mute']
V6_INTENTS = list(_v6.INTENTS)
INTENTS = V6_INTENTS[:-1] + ACTIONS + ['unknown']
UNKNOWN = INTENTS.index('unknown')
for _module in (_v6, _v6._v5, _v6._v5._v4):
    _module.INTENTS, _module.UNKNOWN = INTENTS, UNKNOWN
# The same dict objects v4's decisions module imported: updated in place.
REQUIRED.update({'navigate': ['query'], 'find_nearby': ['query']})
OPTIONAL.update({'play_media': ['query', 'app'], 'weather': ['query'], 'navigate': ['app']})
sys.modules['common'] = _SELF


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]
