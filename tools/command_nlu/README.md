# Command NLU: Blink's on-device voice-command model

A small transformer (2.6M parameters, int8 weights, ~2.7 MB LiteRT file) that turns what was said
into one of 28 intents with its entities (app, contact, setting, messenger, phone, query, time,
duration) and risk signals (negation, cancellation, two commands at once…). It runs offline on the
phone in ~2 ms. When it is unsure, the app's fixed-grammar parser decides; requests that negate or
take themselves back are refused by the app in any case. Current version: **v11** (see
[HISTORY.md](HISTORY.md)).

## Files

| file | role |
|---|---|
| `common.py` | tokenizer, n-gram hashing, intents, entity rules, encoding (mirrored in the app's Kotlin) |
| `model.py`, `decisions.py` | the phone model; its decision rule and metrics (mirrors `CommandModel.kt`) |
| `train.py` | trains the phone model from scratch, with teacher distillation and checkpoint averaging |
| `teacher.py` | fine-tunes XLM-RoBERTa (Colab GPU) and saves its judgments for distillation |
| `colab.py` | packages training for Colab and unpacks the results |
| `export.py` | makes the phone's model file from trained weights with TensorFlow 2.16.1 |
| `calibrate.py` | picks the threshold on the calibration fold and writes `bundle/` |
| `evaluate.py` | one-time test: what the app ships vs the new bundle |
| `freshtest.py`, `testspec_v11.py` | makes the next version's never-seen test set from new phrasings |
| `templates.txt` | every phrasing any version used; new test phrasings must differ |
| `data/` | the dataset: train (85k rows), validation (development + calibration folds), test |
| `vocabulary.json` | word ids (the app reads the copy in its assets) |
| `requirements.lock.txt` | the local environment (Python 3.12, TensorFlow 2.16.1) |
| `phone/` | the phone check: `suite.sh` runs `commands.txt` (80 commands) and `refused.txt` (requests that must do nothing) through a debug build; `resign.sh` signs it with the release key |

Local only (git-ignored): `.venv/`, `data/`, `runs/<name>/` (trained weights and model files),
`bundle/`, `teacher/*.npy`.

## Training the next version

```bash
cd tools/command_nlu
uv venv --python 3.12 .venv && uv pip install --python .venv/bin/python -r requirements.lock.txt   # once
cp testspec_v11.py testspec_v12.py      # write NEW phrasings, names and near misses in it
.venv/bin/python freshtest.py testspec_v12.py        # retires the used test, makes a fresh one
.venv/bin/python colab.py v12                        # build/colab: zip + notebook; run it on a T4
.venv/bin/python colab.py v12 --unpack               # after putting v12-results.zip in build/colab
.venv/bin/python export.py v12-a                     # the best student by development score
.venv/bin/python calibrate.py v12-a 12               # writes bundle/
.venv/bin/python evaluate.py v12-a                   # one-time: shipped vs bundle on the fresh test
```

Ship only if the new bundle beats what ships on the fresh test and on the phone suite (debug build
with the bundle in its assets, `phone/resign.sh`, `adb install -r`, then `phone/suite.sh` on both
lists: every command right, every refused request refused); then copy `bundle/` into
`feature/launcher/src/main/assets/command_nlu/` (removing the old `command-v*.tflite`).

Rules that keep comparisons honest: training never reads the test set; epochs are chosen on the
development fold; the threshold on the calibration fold; the test is used once per version
(`evaluate.py` marks it, `calibrate.py` refuses afterwards). All data is assistant-authored
synthetic text plus MASSIVE (CC-BY-4.0, `MASSIVE-LICENSE.txt`); none is human reviewed yet.
