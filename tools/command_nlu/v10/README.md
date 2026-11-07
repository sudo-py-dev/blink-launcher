# Command NLU v10

The on-device model behind Blink's voice commands (beta), replacing v7 in the app
(`feature/launcher/src/main/assets/command_nlu/`). Same 28 intents, tokenizer, architecture and
entity rules as v7; the first model since v3 trained **from scratch** (no warm start).

## Why from scratch

v8 and v9 warm-started from v7 and trained further on the seven v7 intents; both moved the
model's confidence from the older intents to the newer ones and lost to v7 (see their READMEs).
v10 starts from random weights and learns all intents together.

## What was done

- **Data** (`build.py`): v9's splits, v9's used test retired into training (84,879 rows).
  v9's calibration fold was split by phrasing family: half calibrates, half (486 rows, older and
  newer intents) is the test. v7 chose its threshold on part of those rows, favouring v7.
- **Training** (`train.py`): v9's vocabulary, plain balanced sampling, batch 128, learning rate
  0.001, up to 30 epochs of 400 steps, stop after 6 without improvement; epochs selected on old
  and new intents together at both a low and the app's high threshold. Trained on Colab (T4,
  TensorFlow 2.21): best epoch 4 of 10, ~6 minutes. `export_local.py` makes the app's model file
  with TensorFlow 2.16.1 (op set identical to v7).
- **Policy**: the usual rule (≥85% accepted precision, ≤1% actions on non-commands) → temperature
  1.1, threshold 0.94 (88.1% precision, 52% coverage, 0/342).

## Results (v10 test, one-time, after calibration; each model at its own policy)

| 486 rows, 5 languages | v7 | v10 |
|---|---|---|
| commands done correctly | 16.6% | **50.2%** |
| accepted commands correct | 85.7% | **89.3%** |
| non-commands acted on | 2 | 3 (of 269) |
| Hebrew / English done correctly | 11% / 25% | **36% / 77%** |
| music / weather / navigation / nearby | 0 | **52% / 55% / 78% / 50%** |
| time, date, battery, next-alarm questions | 50–71% | **100%** |

Weaker: `call_contact` 31% (v7 46%, 13 rows); the parser fallback still catches "תתקשר ל…".
Synthetic, not human reviewed.

On a Redmi 2511FPC34G (release-key debug build, 80 commands): **80/80 end in the right
command, 65 decided by the model** (the rest by the parser, 2 rejected as intended). One change
followed: a generic "music" span ("תשמיע לי מוזיקה") now plays anything instead of searching
for the word.

## Reproduce

```
python build.py                         # data (refuses to overwrite)
python train.py --name student-v10      # on Colab: build/colab notebook; here: ~40 min on CPU
python export_local.py                  # app model file with TensorFlow 2.16.1
python calibrate.py                     # writes bundle/
python evaluate.py                      # one-time
```
