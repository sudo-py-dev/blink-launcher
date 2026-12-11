# v14: v12 training recipe with learned conversation intents

Open `build/colab/blink-v14-training.ipynb` in Google Colab, choose a T4 GPU,
Run all, and upload `build/colab/blink-v14-training.zip` when prompted.
Uses Colab's preinstalled libraries; no pinned installation or Python downgrade.
The final cell downloads `v14-results.zip`.

V14 keeps v12's base loss and coverage-focused checkpoint recipe, with a joint
conversation/command score. It does not use v13's heavy controlled penalties,
which selected early abstaining checkpoints. All three students train from scratch:
A uses the teacher (alpha 1, temperature 3) and standard sampling; B uses alpha
0.5, temperature 2 and a modest 1.3x chat sampling weight; C uses B's sampling
without a teacher. Every student uses the same development score for comparison.
Incorrect or low-confidence teacher targets are excluded from distillation, and
teacher fingerprints must match the training data and intent order.

The teacher trains for three epochs, gives rare conversation labels 3x loss
weight, and restores the best development checkpoint using 70% command macro
recall, 20% conversation macro recall and 10% unknown recall. The student retains
v12's low-threshold recognition and operating-threshold coverage rewards. A
bounded harmonic chat/action macro-recall bonus requires both tasks to improve;
wrong accepted actions have a separate cost. Rejection alone earns no chat/action
bonus. Epoch logs and final reports include chat recall, command macro recall,
action precision and wrong-action counts. These are development diagnostics, not
proof of quality on unseen speech.

The package contains all 31 supported intents plus unknown, including greeting,
thanks, ask_name, and how_are_you. It now has **101,472 training** examples:
1,725 new conversation variants, 1,296 correctly labeled conversational command
wrappers, and 80 unsupported near misses were added to the existing data.
For example, a greeting before a call retains the call intent and contact span.
Conversation additions cover English, Hebrew, Russian, French and Chinese;
extra command wrappers focus on English/Hebrew. No new intents or generative
chat capabilities are introduced. App recognition remains model-based.

`prepare_conversation.py` performs the one-time augmentation. It has already run;
do not rerun it or regenerate the dataset. Validation remains **4,351 rows**, and
the unused final test remains **591 rows**, byte-for-byte unchanged. Held-out text
hashes only excluded exact normalized duplicates; no test labels, predictions or
metrics influenced augmentation. The test stays local and is excluded from Colab.
Vocabulary additions come from training only; do not copy the new vocabulary into
the app before deploying matching weights. All additions are synthetic and still
need independent human review.

The app source no longer uses hardcoded intent recognition lists or parser
fallbacks for conversation, questions, activities, settings, calls, messaging,
search, media, weather, navigation, nearby places, help, or home. Commands require
an accepted model prediction; missing, rejected, or incomplete predictions do nothing.
Entity conversion, app-name resolution, contextual confirmation answers, and
negation/cancellation refusal checks remain. Accepted model conversation intents produce the existing
English/Hebrew spoken replies. Reply text remains localized app resources;
this classifier recognizes intents, it does not generate arbitrary conversation.
Cancellation and negation checks still precede model commands. The shipped model
asset remains v12-b until v14 training and validation finish. Removing the override
means recognition now depends on that model's accuracy, including its mistakes.

After downloading results into `build/colab/`:

```bash
cd tools/command_nlu
.venv/bin/python colab.py v14 --unpack
# Select A/B/C by development score only; substitute its name below.
.venv/bin/python export.py v14-b
.venv/bin/python calibrate.py v14-b 14
# Stop if calibration fails; do not use the final test to tune the recipe.
.venv/bin/python evaluate.py v14-b
```

Calibration retains >=95% overall/action precision, <=1% acceptance on unknown,
at least 80 accepted requests and 40 actions. Returning to v12's training recipe
does not relax those requirements or establish improved quality. Ship only after
successful calibration, fresh evaluation and phone checks without phrase overrides.

## Verification

Twelve regression tests cover model scoring, command-versus-chat tradeoffs,
sampling balance, held-out duplicate exclusion, wrapped entity boundaries,
calibration minimums, notebook syntax and finite training gradients. A short
CPU student run trained and exported LiteRT successfully; this checks mechanics,
not accuracy. Full T4 training and calibration are still required.
