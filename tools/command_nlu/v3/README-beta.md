# Command NLU v3 — beta operating point

The app's voice commands use the on-device model (`student-a.tflite`) as the primary
decision, with the fixed-grammar `VoiceCommands` parser as fallback. This is a **beta**:
the model does not pass the calibration gate in `calibrate.py` (≤5% Wilson-upper error on
accepted commands, ≤1% on unknown, ≥80 accepted).

Policy (`beta_policy` in `config.json`):

1. Model accepts when intent ≠ unknown, the required span decodes, score ≥ 0.6,
   max risk < 0.5 and support ≥ 0.5 (temperature 1.5) → the model's command is used.
2. Otherwise, if a risk head (negation, cancellation, multi-action, unsupported,
   ambiguous) is ≥ 0.5 → nothing is done ("not recognized").
3. Otherwise → the parser decides, exactly as before.

Calls and messages are never placed directly: the app lists matching people/numbers and
the user taps one. Apps open directly only on a single name match.

Calibration fold (1,493 rows, 483 supported, 1,010 unknown; paraphrases outside the
parser grammar), measured 2026-11-06:

| policy                     | acted | wrong | acted on unknown | correct on supported |
|----------------------------|------:|------:|-----------------:|---------------------:|
| parser only                |    23 |    23 |          16/1010 |                 0.0% |
| model ≥0.6 + veto + parser |   209 |    59 |           5/1010 |                31.1% |

The frozen test (`evaluate.py`) has not been run; keep it for a model that passes the gate.
