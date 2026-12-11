# v13: fewer wrong actions, conversation preserved

Use `build/colab/blink-v13-training.ipynb` and upload
`build/colab/blink-v13-training.zip`. Choose a T4 GPU and Run all. The notebook uses
Colab's installed libraries, as v11 did; no Python downgrade or pinned installation.
It downloads `v13-results.zip`. This is a training recipe, not evidence of improved
accuracy until the returned weights pass calibration and the new evaluation.

## Changes

- 8,868 new training examples: greeting/thank-you wrappers keep the underlying
  command, while cancellations, negations, multi-actions, quoted requests and
  unsupported near misses teach rejection. Validation receives separate carrier
  wording. Four incorrect Hebrew “campaign” rows previously labeled thanks were removed.
- Penalize wrong action intent margins and wrong person/query/time boundaries;
  strengthen rejection of unsupported inputs and discourage hallucinated entities.
- Oversample hard negatives. Keep all four small-talk intents and reward their recall
  during development selection, so replies remain useful.
- Distil only teacher predictions that agree with the gold intent and have at least
  70% confidence. Fingerprint training rows/intent order to reject stale teacher logits.
- Restore the teacher's best controlled development checkpoint. Student selection
  explicitly penalizes wrong accepted commands, especially actual device actions.
- Separate actual actions from harmless replies in evaluation. Report wrong actions,
  actions on unknown requests, action precision, and small-talk recall.

Three controlled students: A uses a lighter penalty; B a stronger penalty and more
hard negatives; C uses B's penalty without a teacher. All begin from scratch with
independent seeds. Use development scores only to choose among them.

## Data and evaluation controls

Prepared data: **98,371 train**, **4,351 validation**, **591 fresh test** rows.
The test covers all 31 supported intents plus unknown. Train/validation/test have
no exact text overlap; training and validation have no conflicting normalized labels.
The fresh test is excluded from the upload and remains unused. The old used v12
set is retired into training. New vocabulary words come from training only.
All examples are synthetic and have not had independent human review.

Calibration for v13 requires **>=95% whole-command precision**, **>=95% action
precision**, **<=1% acceptance on unknown requests**, **>=80 accepted requests** and
**>=40 accepted actions**. If no threshold qualifies, calibration stops and does
not overwrite the bundle. It never silently relaxes to the old 85% beta setting.
The separate stricter Wilson confidence gate is still reported honestly.
Evaluation refuses a stale bundle or weights from a different selected run.

## When Colab finishes

Put the downloaded results in `build/colab/`, then:

```bash
cd tools/command_nlu
.venv/bin/python colab.py v13 --unpack
# Choose the recommended student using development utility. Example for B:
.venv/bin/python export.py v13-b
.venv/bin/python calibrate.py v13-b 13
# STOP if calibration fails. Do not tune on the test.
.venv/bin/python evaluate.py v13-b
```

A new model still needs a fresh comparison and phone checks before deployment.
The installed v12 release is unchanged by preparing this notebook.

## Local verification

Six regression tests cover wrong-action costs, reply/action metrics, entity mistakes,
calibration minimums, notebook syntax and finite training gradients. A small CPU
training run exercises the compiled optimizer, controlled checkpoint scoring and
LiteRT export; it is not a quality evaluation or a replacement for T4 training.

## Returned results

V13 has been trained and processed. It failed calibration and was not shipped.
The fresh test remains unused. See [V13-RESULTS.md](V13-RESULTS.md).
