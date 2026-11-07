"""v5 uses v4's tokenizer, n-gram hashing and model architecture, with one more intent
(open_device_settings) and new data, training run and bundle. This module re-exports v4's
common names with ROOT pointing at v5, and registers itself as `common` so v4's
decisions/model modules resolve to it."""
import importlib.util
import json
import sys
from pathlib import Path

_V4 = Path(__file__).resolve().parent.parent / 'v4'
_spec = importlib.util.spec_from_file_location('v4_common', _V4 / 'common.py')
_v4 = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_v4)
globals().update({k: v for k, v in vars(_v4).items() if not k.startswith('__')})

ROOT = Path(__file__).resolve().parent
V4 = _V4
# v5 adds the phone's own settings screen ("open settings", "הגדרות הטלפון"): before v5 the
# model had no such label and sent these to Blink's settings. v4's encode() reads its own
# module globals, so the extended list is written back there too.
V4_INTENTS = list(INTENTS)
INTENTS = INTENTS[:-1] + ['open_device_settings', 'unknown']
UNKNOWN = INTENTS.index('unknown')
_v4.INTENTS, _v4.UNKNOWN = INTENTS, UNKNOWN
sys.modules.setdefault('common', sys.modules[__name__])
# v4's modules (decisions, model, calibrate) before v2's same-named ones.
sys.path.insert(1, str(V4))


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]
