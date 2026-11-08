# Command NLU v11

The on-device model behind Blink's voice commands (beta), replacing v10 in the app
(`feature/launcher/src/main/assets/command_nlu/`). Same 28 intents, tokenizer, architecture and
entity rules as v7–v10; trained from scratch with a teacher.

## What changed from v10

- **Teacher** (`teacher.py`, Colab GPU): XLM-RoBERTa base fine-tuned on the 28 intents for 2
  epochs (14 minutes on a T4): **96.9%** development accuracy (94.3% on commands), against about
  70% for the phone-sized models. Its logits for every training row are saved.
- **Student** (`train.py`): v10's recipe from scratch (R-Drop, EMA, outlier exposure, entity
  masking, balanced sampling) plus **knowledge distillation** (KL to the teacher's softened
  intent distribution, weight α, temperature T, scaled by T²) and **checkpoint averaging** (the
  3 best epochs' weights, kept only if better on development).
- **Small sweep** (`build/colab/blink-v11-training.ipynb`), development fold only:

  | student | teacher | dev score | dev commands done |
  |---|---|---|---|
  | A | α 0.5, T 2 | 0.634 | 38.9% |
  | **B (shipped)** | **α 1.0, T 3** | **0.692** | **54.1%** (averaged epochs kept) |
  | C | none (control) | 0.658 | 46.7% |
  | v10 (same dev) | none | 0.663 | 45.7% |

- **Data** (`build.py`, `spec.py`): v10's training + retired v10 test; v10's validation; a
  **fresh test**: 3 new phrasings for each of 27 commands in Hebrew and English with entity
  values found nowhere in training, negated/cancelled/two-at-once versions and 24 new near
  misses (710 rows). Phrasings matching any earlier template were refused (9 were rewritten).
- **Policy**: the usual rule → temperature 1.1, threshold 0.86 (85.0% precision, 68.3% coverage,
  1/342 on calibration; v10 on the same fold: 0.94, 88.1%, 52.5%, 0). At v10's threshold v11 is
  better on both (90.1%, 59.6%, 0).

## Results (fresh v11 test, one-time, after calibration; each model at its own policy)

| 710 rows, he + en | v10 | v11 |
|---|---|---|
| commands done correctly | 63.7% | **75.1%** |
| Hebrew done correctly | 54.3% | **71.3%** |
| accepted commands correct | **94.2%** | 92.0% |
| non-commands acted on (model) | **1** | 6 (of 203) |
| calls / music / weather / nearby | 71% / 55% / 55% / 50% | **94% / 83% / 100% / 90%** |

All 6 non-commands v11 acted on were negated or cancelled requests ("אל …", "…, שכח מזה",
"no need to …"). The app already refused requests that *start* with a negation (3 of 6, and
v10's 1); it now also refuses requests that *end* by cancelling themselves and the openings "no
need to" / "אין צורך" / "I don't want…" (`CommandInterpreter.cancelsItself`). That guard was
written after seeing these test rows, so this test cannot count as proof of it; the phone run
below checked it. Synthetic, not human reviewed.

On a Redmi 2511FPC34G (release-key debug build): **79/80 commands right, 69 decided by the
model** (v10: 65), and all 7 self-cancelled requests refused. The miss ("play store" → the model
named the app "store") is handled in the app: when everything said is exactly one app's name,
that app opens.

## Reproduce

```
python build.py                                   # data (refuses to overwrite)
# Colab (T4): build/colab/blink-v11-training.ipynb runs teacher.py, then students A, B, C
python export_local.py                            # after copying student-v11-b to student-v11
python calibrate.py                               # writes bundle/
python evaluate.py                                # one-time
```
