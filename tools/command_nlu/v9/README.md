# Command NLU v9 (experiment, not shipped)

A second retrain of v7 (same 28 intents, model and entity rules), balanced after v8. **v7 stays
in the app.**

## What was tried

- **Data** (`build.py`): v8's splits; v8's used test retired into training. v8's calibration
  fold was split by phrasing family: one half calibrates, the other half (907 rows, older and
  newer intents) is the test. v7 chose its threshold on part of those rows, which favours v7.
- **Training** (`train.py`): warm start from v7; the seven v7 intents drawn 1.3× as often (v8:
  2.5×); epochs selected on old and new intents together, at the low threshold v7 used and at
  the app's high threshold. Trained on Colab (T4 GPU, TensorFlow 2.21): 8 epochs in 3 minutes,
  about 15× faster than this PC's CPU. Best epoch 4. `export_local.py` makes the app's model
  file from the Colab weights with TensorFlow 2.16.1 (the op set matches v7 exactly).
- **Policy**: the usual rule (≥85% accepted precision, ≤1% actions on non-commands) chose
  temperature 1.4, threshold 0.92 (90.9% precision, 7.5% coverage); 0.90 was 84%/19.8%.

## Results (v9 test, one-time, after calibration; each model at its own policy)

| 907 rows, 5 languages | v7 | v9 |
|---|---|---|
| commands done correctly | **20.0%** | 9.7% |
| accepted commands correct | 90.5% | 100% |
| non-commands acted on | 0 | 0 |
| `call_contact` recall | **45%** | 0% |

v9 never acts wrongly but acts half as often; warm-starting from v7 and training on more
v7-intent rows again moved confidence from the older intents to the newer ones (as v8, smaller).
In the app the fixed-grammar fallback decides what the model does not, so v7 + fallback stays
(80/80 on the phone).

Next try, if any: train from v6 or from scratch on all data with plain sampling (no warm start
from v7), and select on the app's own policy. Colab makes that a few minutes per run.
