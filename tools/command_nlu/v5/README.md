# Command NLU v5

The on-device model behind Blink's voice commands (beta), replacing v4 in the app
(`feature/launcher/src/main/assets/command_nlu/`). Same tokenizer, n-gram hashing and
architecture as v4; the app reads the intent list from `config.json`.

## What changed from v4

- **17 intents**: v4's 16 plus `open_device_settings`. v4 had no label for the phone's own
  settings screen and sent "פתח הגדרות" / "הגדרות הטלפון" to Blink's settings. The app also
  opens Blink's settings only when the words name Blink or the launcher.
- **Data** (`spec.py`, `build.py`): every v4 row (train, validation and the already-used v4
  test) plus ~1,000 new phrasings: 18–29 per command in Hebrew and English (both genders), 5
  in Russian, French and Chinese; real app names, relations, Israeli phone formats, the
  settings names the app knows; trailing cancellations ("…, בעצם תבטל", "…, scratch that"),
  negations, two-at-once requests and near misses ("תצלם מסך", "uninstall {app}").
- **Held out by construction**: validation and test use phrasings, entity values (apps,
  names, times, durations, queries, settings) and spoken padding that training never sees,
  and `build.py` refuses a held-out phrasing whose wording occurs in any training template.
- **Training** (`train.py`): warm start from v4 (new vocabulary rows and the new intent
  column initialised; the latter from `open_launcher_settings`), 400 steps/epoch; best
  epoch 2 of 6 on the development fold.
- **Policy**: v4's rule on the calibration fold (≥85% accepted precision, ≤1% actions on
  non-commands) → temperature 1.4, threshold 0.86 (85.6% precision, 34% coverage, 4/720).
  The strict Wilson gate is still not met.

## Results (fresh v5 test set, one-time, after calibration; each model at its own policy)

| 1,812 rows, 5 languages | v4 | v5 |
|---|---|---|
| accepted commands correct | 60.5% | **75.4%** |
| supported commands done correctly | 28.4% | **37.8%** |
| non-commands rejected | 90.7% (85 acted on) | **95.4%** (42) |
| Hebrew: done correctly / accepted correct | 18.3% / 49.2% | **28.4% / 68.6%** |
| English: done correctly / accepted correct | 22.7% / 64.7% | **30.8% / 80.3%** |

The test is harder than v4's own (every phrasing is new), so the numbers are lower than
v4's README. Weak: `help` (10%), `search_web` (20%), `call_contact` (26%) on unseen
phrasings; the parser fallback covers part of that in the app. Synthetic, not human reviewed.

On a Redmi 2511FPC34G (debug build, `CommandModelDebugActivity`, 48 commands × 100
iterations): 45/48 end in the right command (v4: 41/48), 38 decided by the model (v4: 29),
p95 inference ~1.5 ms, model load ~40 ms. The three misses do nothing harmful ("google pizza
near me" and "позвони маме" are rejected; "תצלם מסך" closes the dialog). A leading negation
("אל תתקשר לאמא") is rejected by the app regardless of the model.

## Reproduce

```
python build.py        # data (refuses to overwrite)
python train.py --name student-v5
python calibrate.py    # writes bundle/
python evaluate.py     # one-time
```
