# Command NLU: Blink's on-device voice-command model

A small transformer (2.6M parameters, int8 weights, ~2.7 MB LiteRT file) that turns what was said
into one of 31 supported intents (plus unknown) in the v12 training data with its entities (app, contact, setting, messenger, phone, query, time,
duration) and risk signals (negation, cancellation, two commands at once…). It runs offline on the
phone in ~2 ms. Commands require an accepted model prediction; uncertain or unavailable
predictions are rejected. Negation and cancellation checks also refuse withdrawn requests. Shipped model: **v12-b**, approved by the user after evaluation (see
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
| `freshtest.py`, `testspec_v12.py` | makes the next version's never-seen test set from new phrasings |
| `templates.txt` | every phrasing any version used; new test phrasings must differ |
| `data/` | the dataset: train (85k rows), validation (development + calibration folds), test |
| `vocabulary.json` | word ids (the app reads the copy in its assets) |
| `requirements.lock.txt` | the local environment (Python 3.12, TensorFlow 2.16.1) |
| `phone/` | the phone check: `suite.sh` runs `commands.txt` (80 commands) and `refused.txt` (requests that must do nothing) through a debug build; `resign.sh` signs it with the release key |

Local only (git-ignored): `.venv/`, `data/`, `runs/<name>/` (trained weights and model files),
`bundle/`, `teacher/*.npy`.

## Current training handoff: v14

Use [V14-HANDOFF.md](V14-HANDOFF.md). Open
`build/colab/blink-v14-training.ipynb` and upload `build/colab/blink-v14-training.zip`.
V14 strengthens rare small-talk labels and phrasing diversity while keeping v12's
base training loss, command coverage rewards, and strict calibration requirements.
Its 101,472 training examples include all command and conversation intents.
Greeting recognition now comes from the model, without a fixed phrase override.
The unused v13 test is retained and excluded from Colab. Do not regenerate data.

## Preparing later versions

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

## v12 handoff

The v12 dataset and fresh test are already generated: do not rerun `addintents.py` or
`freshtest.py` against this prepared dataset. The test was evaluated once for v12-b and is now used; see `V12-RESULTS.md`. Four new intents cover greetings, thanks, identity and wellbeing; help stays its
own intent. There are 31 supported intents plus `unknown`. The app ships the user-approved v12-b bundle, with model-based small-talk recognition in the current source.

Open `build/colab/blink-v12-training.ipynb` in Colab, select a T4 GPU, run all cells and
upload `build/colab/blink-training.zip`. Return `v12-results.zip` to that directory, then
follow unpack/export/calibrate/evaluate above. The upload excludes the fresh test.

The Colab notebook uses preinstalled PyTorch, Transformers and TensorFlow, as v11 did.
It reports their versions without installing pinned packages or requiring an older Python runtime.
TensorFlow 2.16.1 in the local export environment remains separate from Colab training.
