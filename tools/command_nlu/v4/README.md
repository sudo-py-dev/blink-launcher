# Command NLU v4

The on-device model behind Blink's voice commands (beta). It replaces v3 in the app
(`feature/launcher/src/main/assets/command_nlu/`).

## What changed from v3

- **16 intents**: v3's 8 plus `take_selfie`, `take_photo`, `record_video`, `set_alarm`,
  `set_timer`, `flashlight_on`, `flashlight_off`; entities add `time` and `duration`.
- **Hashed character n-grams per token** (Hebrew skeleton without inner י/ו + trigrams,
  FNV-1a over UTF-16 into 4096 buckets), a second model input. Spelling variants from speech
  ("אישתי" for "אשתי") and unseen words share features. Mirrored exactly in
  `CommandTokenizer.grams` (parity test with Python values).
- **Data** (`build.py`, `spec.py`): v3 rows minus requests v4 now supports (e.g. "take a
  photograph now" was "unsupported"); new families (he/en 12 each, ru/fr/zh 5); short spoken
  forms incl. feminine Hebrew; contacts as relations ("אמא", "אשתי"), single names and full
  names; Hebrew spelling noise; fillers and wake words; negated/cancelled/multi-action versions
  of the new commands; near misses ("מה השעה", "turn on the living room lights"); real MASSIVE
  `alarm_set` utterances (5 languages) with their time spans.
- **Training** (`train.py`): supervised from v3 student-a's weights (heads mapped by intent),
  R-Drop, EMA, whole-entity masking, balanced sampling; ~220k examples seen (v3: ~38k).
  Best epoch selected on the development fold only.

## Results (fresh v4 test set, one-time, after calibration)

| rows v3 can express (old intents) | v3 | v4 |
|---|---|---|
| accepted commands correct | 63.3% | **91.7%** |
| supported commands done correctly | 28.4% | **41.0%** |
| unknown/unrelated rejected | 99.7% | 99.3% |

All 16 intents: 84.8% accepted precision, 41.1% correct coverage, 99.3% unknown rejection.
Weak at the shipped threshold: open_app recall 11% on unseen app names/phrasings, take_photo
21%, flashlight_off 3% — in the app the activity word rules and the fixed-grammar parser back
these up. The test set is mostly synthetic and not human reviewed.

Calibration fold: threshold 0.9 (≥85% precision and ≤1% actions on unrelated phrases →
86.0% precision, 7/1196). The strict Wilson gate (≤5% error upper bound) is still not met.

On a Redmi 2511FPC34G (Android 16): load ~0.2–0.3 s, inference 2–3 ms per command.

## Reproduce

```
python build.py        # data (refuses to overwrite)
python train.py --name student-v4
python calibrate.py    # writes bundle/
python evaluate.py <dir with ParserDump.class>   # one-time
```
