# Version history

Each version's scripts, calibration and evaluation are in git history under
`tools/command_nlu/v<N>/` (before the cleanup of 2026-11-08). Numbers are on that version's
own test set, so rows are comparable only within a row.

| version | what changed | result | shipped |
|---|---|---|---|
| v1 pilot | 2-layer model from scratch, English/Hebrew templates | export worked; generalization failed | no |
| v2 | 5-language synthetic curriculum, character tokenizer | intent 85.6%, whole command 58.3% | no |
| v3 | MASSIVE out-of-scope examples, Hebrew word tokenizer, multilingual-e5 teacher features, beta policy with parser fallback | first app model; strict gate never met | yes (beta) |
| v4 | on-device activities (camera, alarm, timer, flashlight), time/duration entities, hashed character n-grams (16 intents) | 60.5% of accepted commands correct | yes |
| v5 | `open_device_settings`; 1,000 new phrasings; held-out phrasings by construction (17 intents) | 75.4% accepted correct, 37.8% done; phone 45/48 | yes |
| v6 | questions answered offline: time, date, battery, next alarm (21 intents) | phone 51/51 | yes |
| v7 | music, weather, navigation, nearby places, volume (28 intents) | model unsure on the new intents; parser carried them; phone 80/80 | yes |
| v8 | warm start from v7, new intents sampled 2.5× | new intents up, older intents 29% → 11% decided | no |
| v9 | warm start, 1.3×, first Colab training (3 min vs 40) | half v7's coverage (9.7% vs 20.0%) | no |
| v10 | **from scratch** on all data, balanced | 50.2% decided vs v7 16.6%, precision 89% vs 86%; phone 80/80, 65 by the model | yes |
| v11 | from scratch + **XLM-RoBERTa teacher** (96.9% dev) distillation (α 1.0, T 3) + checkpoint averaging, picked from a 3-student sweep; app refuses self-cancelled requests | 75.1% decided vs v10 63.7%, Hebrew 71% vs 54%, precision 92% vs 94%; phone 79/80, 69 by the model | **yes (current)** |

Lessons:

- Warm-starting from the previous model and over-sampling new intents moves confidence from old
  intents to new ones (v8, v9). Training from scratch on everything works better (v10).
- A large multilingual teacher helps a small student only with enough weight (α 1.0, T 3 beat
  α 0.5, T 2; no teacher matched v10) (v11).
- Every version needs a test set no model has seen; `freshtest.py` builds it from new phrasings
  and refuses wording any version used (`templates.txt`).
- Negated and self-cancelled requests are the model's main false actions; the app refuses them
  with fixed rules regardless of the model.
- Colab's T4 trains in minutes; Colab's TensorFlow (2.21) differs from the app's export
  version, so phone files are exported locally from the weights (`export.py`).

## v12 deployment

v12-b adds four small-talk intents (31 supported plus unknown). On the fresh test,
correct coverage rose from 63.0% to 75.5%; precision was 86.1% versus 86.7%, and
unknown rejection 94.9% versus 97.0%. Shipped with explicit user approval of this
tradeoff, unchanged evaluated thresholds and parser safeguards. Release gate and
97 phone-suite entries passed. See `V12-RESULTS.md`.

## v14 conversation training prepared

Added 3,101 train-only examples (1,725 conversation variants, 1,296 labeled command
wrappers, 80 unsupported near misses). Teacher weighting and joint development
checkpoint selection improve the training signal for rare chat labels; students
retain v12 coverage rewards, use filtered distillation and modest chat sampling.
Validation/test bytes are unchanged, and deployment still requires calibration
and fresh evaluation. This is a prepared recipe, not measured accuracy improvement.
See [V14-HANDOFF.md](V14-HANDOFF.md).
