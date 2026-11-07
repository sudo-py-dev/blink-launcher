# Command NLU v7

The on-device model behind Blink's voice commands (beta), replacing v6 in the app
(`feature/launcher/src/main/assets/command_nlu/`). Same tokenizer, n-gram hashing, architecture
and entity kinds as v4–v6; the app reads the intent list from `config.json`.

## What changed from v6

- **28 intents**: v6's 21 plus `play_media` (song/artist/video, optional YouTube / Spotify /
  YouTube Music), `weather` (optional place), `navigate` (destination, optional Waze / Google
  Maps), `find_nearby` (a kind of place), `volume_up`, `volume_down`, `volume_mute`. Songs,
  destinations, places and cities use the existing `query` kind and apps the `app` kind, so
  v6's weights carry over unchanged (`common.py` extends `REQUIRED`/`OPTIONAL`; the app's
  `CommandModel` has the same rules).
- **Data** (`spec.py`, `build.py`): v6's splits as they were, plus 22 phrasings per intent in
  Hebrew and English and 5 in Russian, French and Chinese, each with its own entity pools split
  train/validation/test; negated, cancelled and two-at-once versions (unknown); near misses
  ("השיר הבא", "תפסיק את הניווט", "where am I", "order a pizza"). 990 earlier rows that labelled
  these requests unknown (MASSIVE `weather_query`, "play some music", "navigate to work") were
  dropped. Held-out phrasings may not reuse v4–v7 training wording.
- **Training** (`train.py`): warm start from v6; new intent columns start from the closest v6
  intent (`search_web`, `open_app`, `flashlight_*`); best epoch 1 of 5 on development (18 min).
- **Policy** as before → temperature 1.4, threshold 0.84 (87.4% precision, 22% coverage,
  4/977 actions on non-commands). The strict Wilson gate is still not met.

## Results (v7 test set, one-time, after calibration; each model at its own policy)

| 2,599 rows, 5 languages | v6 | v7 |
|---|---|---|
| accepted commands correct | 75.8% | 73.4% |
| supported commands done correctly | 23.8% | **26.3%** |
| non-commands acted on | 36 | 44 |
| Hebrew: done correctly | 14.9% | **22.2%** |
| `call_contact` / `open_app` recall | 19% / 24% | **45% / 33%** |
| new media/weather/navigate/nearby recall | 0 | 0 at the threshold |

The model picks the new intents but with confidence ~0.70–0.75, below the threshold, and it
sometimes marks the place as the app too (the app ignores an app span equal to the place). In
the app these commands are decided by the fixed-grammar fallback (`VoiceMediaCommands` in
core/prediction); volume is decided by the model. Synthetic, not human reviewed.

On a Redmi 2511FPC34G (release-key debug build, `CommandModelDebugActivity`, 80 commands:
v6's 51 plus music, weather, navigation, nearby, volume and their near misses): **80/80 end in
the right command** after two parser fixes found by the run ("תנגן **את** X", "what's the
weather in X"). All v6 commands unchanged; near misses do nothing.

## Reproduce

```
python build.py        # data (refuses to overwrite)
python train.py --name student-v7
python calibrate.py    # writes bundle/
python evaluate.py     # one-time
```
