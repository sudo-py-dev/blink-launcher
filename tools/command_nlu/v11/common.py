"""v11 has v7's 28 intents, tokenizer, model and entity rules: trained from scratch with a teacher
(distillation), checkpoint averaging and a small sweep. Loads v7's common, points ROOT at v11
and registers itself as `common`."""
import importlib.util
import json
import sys
from pathlib import Path

_V11 = sys.modules[__name__]  # v7 re-registers `common` while it loads
_V7 = Path(__file__).resolve().parent.parent / 'v7'
_spec = importlib.util.spec_from_file_location('v7_common', _V7 / 'common.py')
_v7 = importlib.util.module_from_spec(_spec)
sys.modules['v7_common'] = _v7
_spec.loader.exec_module(_v7)
globals().update({k: v for k, v in vars(_v7).items() if not k.startswith('__')})

ROOT = Path(__file__).resolve().parent
V7 = _V7
V10 = ROOT.parent / 'v10'
sys.modules["common"] = _V11


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]
