"""v9 has v7's 28 intents, tokenizer, model and entity rules: a balanced retrain after v8 (see
README). This module loads v7's common, points ROOT at v9 and registers itself as `common`."""
import importlib.util
import json
import sys
from pathlib import Path

_V9 = sys.modules[__name__]  # v7 re-registers `common` while it loads
_V7 = Path(__file__).resolve().parent.parent / 'v7'
_spec = importlib.util.spec_from_file_location('v7_common', _V7 / 'common.py')
_v7 = importlib.util.module_from_spec(_spec)
sys.modules['v7_common'] = _v7
_spec.loader.exec_module(_v7)
globals().update({k: v for k, v in vars(_v7).items() if not k.startswith('__')})

ROOT = Path(__file__).resolve().parent
V7 = _V7
V8 = ROOT.parent / 'v8'
sys.modules["common"] = _V9


def read(split, root=ROOT):
    return [json.loads(s) for s in (root / 'data' / (split + '.jsonl')).read_text().splitlines()]
