# v12 training and app handoff

The training data has 31 supported intents plus `unknown`: the four additions are
`greeting`, `thanks`, `ask_name`, and `how_are_you`. Help remains a separate command
and now gets a spoken list of examples, followed by listening for a request.

The survey of training and validation found one normalized phrase with contradictory
labels: “how’s it going” was both `unknown` and `how_are_you`. The old unknown row
was corrected; RELABEL records that correction for future dataset preparation.
Greeting-prefixed actions retain their action labels. Near misses remain unknown.

The prepared dataset contains 88,761 training rows, 2,417 validation rows, and 746
fresh test rows, covering all supported intents and unknown. The fresh test has now been evaluated once; see `V12-RESULTS.md`. Do not regenerate it or rerun data augmentation on this dataset.
All new examples are synthetic; independent human review is pending.

The app now ships the user-approved v12-b model while answering exact small-talk phrases before model actions,
after cancellation/negation checks. This prevents v11 from treating “תודה רבה” as device settings.
Greetings use local device time: morning 05:00–11:59, evening 17:00–23:59, otherwise
neutral. Help, greetings and wellbeing replies listen again after speech completes.
Thanks and identity replies end without a follow-up. Silence during follow-up closes
the card. English and Hebrew replies are included.

## Colab

Open `build/colab/blink-v12-training.ipynb`, select a T4, run all cells, and upload
`build/colab/blink-training.zip`. The archive contains training and validation only.
The notebook stops on failed training instead of hiding an error in a shell pipeline.
It downloads `v12-results.zip`; put that in `build/colab`, then:

```bash
cd tools/command_nlu
.venv/bin/python colab.py v12 --unpack
# Choose the student by its development score, then:
.venv/bin/python export.py v12-a
.venv/bin/python calibrate.py v12-a 12
.venv/bin/python evaluate.py v12-a
```

Replace `v12-a` with the chosen run. Evaluation maps each model's own intent labels
by name so v11 and v12 can be compared; unavailable v11 intents cannot win.
Ship a new model only after it wins the fresh evaluation and passes the phone suite.

## App validation

The full release gate passed: source audit, formatting, 224 unit tests, release lint,
signed APK and AAB. The connected phone passed 90 diagnostic suite entries (including
eight intentional unknowns) and seven refusal checks. All ten added conversation/help
phrases were correct. One missing diagnostic log entry was retried successfully.
The actual speech engine accepted and completed the Hebrew greeting using a local
voice. Diagnostic logs are in `build/phone-v12/`. End-to-end recognition of a human
follow-up was not exercised by the diagnostic suite.

The Colab notebook uses preinstalled PyTorch, Transformers and TensorFlow, as v11 did.
It reports their versions without installing pinned packages or requiring an older Python runtime.
TensorFlow 2.16.1 in the local export environment remains separate from Colab training.

V12 results have been received and evaluated. The user approved shipping v12-b after reviewing the precision and unknown-rejection regressions. See `V12-RESULTS.md`.
