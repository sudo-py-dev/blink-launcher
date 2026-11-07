"""v6 keeps v5's tokenizer, n-gram hashing and model architecture and adds four questions the
phone answers offline: ask_time, ask_date, ask_battery and ask_alarm (the next alarm). This
module loads v5's common (which loads v4's), points ROOT at v6, extends the intent list in
every module that reads it, and registers itself as `common` for v4's decisions/model."""
import importlib.util
import json
import sys
from pathlib import Path

_V5 = Path(__file__).resolve().parent.parent / 'v5'
_spec = importlib.util.spec_from_file_location('v5_common', _V5 / 'common.py')
_v5 = importlib.util.module_from_spec(_spec)
sys.modules['v5_common'] = _v5
_spec.loader.exec_module(_v5)
globals().update({k: v for k, v in vars(_v5).items() if not k.startswith('__')})

ROOT = Path(__file__).resolve().parent
V5 = _V5
QUESTIONS = ['ask_time', 'ask_date', 'ask_battery', 'ask_alarm']
V5_INTENTS = list(_v5.INTENTS)
INTENTS = V5_INTENTS[:-1] + QUESTIONS + ['unknown']
UNKNOWN = INTENTS.index('unknown')
# v4's encode() reads its own globals and v5 re-exported them; both are updated.
for _module in (_v5, _v5._v4):
    _module.INTENTS, _module.UNKNOWN = INTENTS, UNKNOWN
sys.modules['common'] = sys.modules[__name__]


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]
