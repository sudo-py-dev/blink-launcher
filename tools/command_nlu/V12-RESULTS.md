# v12 evaluation result

Selected **v12-b** using development scores only: A 0.6436, B 0.6513, C 0.6316.
Exported B locally with TensorFlow 2.16.1, calibrated on the calibration fold, and
used the fresh 746-row test once. This test is now marked used and must not guide
further model selection or threshold tuning.

| Metric | Shipped v11 | Candidate v12 |
|---|---:|---:|
| Correct supported coverage | 63.0% | 75.5% |
| Accepted whole-command precision | 86.7% | 86.1% |
| Unknown rejection | 97.0% | 94.9% |
| Macro F1 | 71.4% | 84.5% |
| Accepted proposals on unknown requests | 6 | 10 |
| Accepted wrong commands | 53 | 67 |

**Deployment decision:** the user explicitly approved shipping v12-b after reviewing
these results. The evaluated thresholds are unchanged; strict calibration criteria
remain unmet. The app bundle now includes v12 with the existing parser fallback,
negation/cancellation checks and exact small-talk safeguards.

The evaluated bundle remains in `tools/command_nlu/bundle/`. Training, calibration and
evaluation reports are in `tools/command_nlu/runs/v12-b/`. Further tuning needs a new
version and a new unseen test; do not recalibrate or compare other students on this test.

Release gate passed with 224 unit tests, formatting, source audit, release lint, signed APK and AAB.
The v12 model passed all 90 phone-suite entries with the same final commands as the previous
app build, and all seven refusal cases remained rejected. Logs: `build/phone-v12-model/`.
