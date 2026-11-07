# Command NLU v8 (experiment, not shipped)

A retrain of v7 (same 28 intents, tokenizer, model and entity rules) meant to make the model
confident on the seven v7 intents (media, weather, navigation, nearby places, volume), which v7
recognises but scores below its threshold (~0.70–0.75 < 0.84). **v7 stays in the app.**

## What was tried

- **Data** (`spec.py`, `build.py`): 12 new phrasings per v7 intent in Hebrew and English, new
  held-out songs/destinations/places/cities and 12 new near misses per language. Training = v7
  train + v7's used test set; validation = v7 validation + v8 held-out; test = v8 rows only.
- **Training** (`train.py`): warm start from v7; the seven intents sampled 2.5× more often;
  epochs selected on the development fold at a 0.8 threshold (not 0.05). Best epoch 4 of 8.
- **Policy**: temperature 1.5, threshold 0.88 (86.2% precision, 11% coverage, 4/1087).

## Results

Fresh v8 test (427 rows, the seven intents and near misses only), each model at its own policy:

| | v7 | v8 |
|---|---|---|
| commands done correctly | 2.4% | **15.2%** |
| accepted commands correct | 87.5% | **97.8%** |
| non-commands acted on | 0 | 0 |

But on v7's calibration rows (older intents, trained on by neither), v8 decides far fewer
commands: **11.0% vs 28.7%** (precision 84.6% vs 87.3%). The gain on the new intents cost the
older ones, so v8 was not shipped. v7's calibration rows were also v7's own calibration fold,
which favours v7 a little, but not by this much.

Next try: no extra sampling weight (or ~1.3×), selection on the old and new intents together,
and keep the threshold selection that v7 used. The v8 test set is now used.
