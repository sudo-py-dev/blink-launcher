# Command NLU v6

The on-device model behind Blink's voice commands (beta), replacing v5 in the app
(`feature/launcher/src/main/assets/command_nlu/`). Same tokenizer, n-gram hashing and
architecture as v4/v5; the app reads the intent list from `config.json`.

## What changed from v5

- **21 intents**: v5's 17 plus four questions the phone answers offline, with nothing opened
  or sent: `ask_time` ("מה השעה", "what time is it"), `ask_date` ("איזה יום היום"),
  `ask_battery` ("כמה סוללה נשארה") and `ask_alarm` ("מתי השעון המעורר", from the system's
  next alarm). Blink has no INTERNET permission, so weather and news stay unsupported.
- **Data** (`spec.py`, `build.py`): v5's splits as they were, plus 22 phrasings per question
  in Hebrew and English and 5 in Russian, French and Chinese, cancelled and two-at-once
  versions (unknown), and 22 near misses per long language ("what time is it in Tokyo", "what
  time does the pharmacy close", "תמחק את השעון המעורר"). v5 rows that labelled these questions
  unknown (its own near misses and MASSIVE `alarm_query`) were dropped: 78 train, 2 test.
- **Held out by construction** as in v5; `build.py` refuses a held-out phrasing whose wording
  occurs in any v4/v5/v6 training template. The v6 test set is v5's test set (used once for v5,
  never trained on) plus the fresh question rows, so v5 and v6 compare on the same commands.
- **Training** (`train.py`): warm start from v5; the four new intent columns start from `help`;
  best epoch 2 of 6 on the development fold (23 minutes on CPU).
- **Policy**: the v4/v5 rule on the calibration fold (≥85% accepted precision, ≤1% actions on
  non-commands) → temperature 1.4, threshold 0.88 (88.2% precision, 31% coverage, 3/807).
  The strict Wilson gate is still not met.

## Results (v6 test set, one-time, after calibration; each model at its own policy)

| 2,025 rows, 5 languages | v5 | v6 |
|---|---|---|
| accepted commands correct | 74.8% | **77.5%** |
| supported commands done correctly | **34.5%** | 32.4% |
| non-commands acted on | 42 | **36** |
| question recall (time / date / battery / alarm) | 0 | 26% / 32% / 37% / 13% |
| `open_app` recall | **50%** | 24% |

v6 accepts less of `open_app` on its own; in the app the fixed-grammar parser catches the
common verbs ("פתח X", "open X"), and also answers plain questions when the model abstains
(`VoiceQuestions` in core/prediction). Synthetic, not human reviewed.

On a Redmi 2511FPC34G (release-key debug build, `CommandModelDebugActivity`, 51 everyday
commands in five languages): **51/51 end in the right command**: all 18 questions answered (17
by the model), all 5 near misses do nothing, apps/calls/messages/settings/camera/timers all
correct (3 app opens via the parser), and "אל תתקשר לאמא" is rejected.

## Reproduce

```
python build.py        # data (refuses to overwrite)
python train.py --name student-v6
python calibrate.py    # writes bundle/
python evaluate.py     # one-time
```
