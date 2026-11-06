# Multilingual command model v2 — trained, experimental, execution disabled

The exported neural model achieves **85.59% raw intent accuracy**
and **88.99% intent macro-F1** on 1,235 held-out **synthetic**
commands. This exceeds 80% for overall raw intent recognition, not complete
commands or every language. Whole-command exact match is **58.30%**;
Russian intent accuracy is below 80%. Independently human-reviewed accuracy is
**unmeasured**. No claim of 80% real-world reliability is justified.

The safety failure is material: without rejection, the model proposes actions
for **61.79%** of the 212 unknown test commands.
A validation-selected temperature of 1.3 and threshold of 1.0 effectively reject
every command. The resulting 17.17% overall accuracy is the
unknown-class prevalence, not a usable safe model. Neural action execution is
not integrated or enabled in Android. The existing voice/parser path is unchanged.

## Actual assets and architecture

- Trained model: [run6/model.tflite](run6/model.tflite), **1,141,152 bytes**.
- All model assets: **1,204,213 bytes**, comprising weights,
  fitted vocabulary, tokenizer specification, labels, and calibration/config.
  Size cap: 10,000,000 bytes. Hashes are in `run6/asset-manifest.json`.
- 1,082,006 learned parameters; 3 transformer layers; hidden width 128; FFN 512;
  4 attention heads; maximum 64 tokens; joint 9-intent and 13-BIO-label heads.
- Dynamic-range weight quantization, 42 int8 tensors. Builtin LiteRT operators
  only, with allocation/invocation tested on CPU. Floating-point activations
  remain. This is not a full integer-only model.
- Tokenization: Unicode lexemes, individual Han code points, Hebrew word runs
  split after the first code point to retain glued-prefix boundaries. `infer.py`
  returns unchanged original text and UTF-16 span offsets. Overflow abstains.
- Training checkpoints and earlier stages are reproducibility artifacts, not
  deployment assets. Random export-smoke weights were never deployed.

## Training improvements

The original 356-example pilot was replaced by 20,536 synthetic training
examples across Hebrew, English, Russian, French, Simplified Chinese and mixed
commands. Validation has 1,242 examples. The 100 human-review candidates were
not read by training, checkpoint selection, or calibration.

The staged curriculum uses square-root-frequency sampling by intent/language;
4x Hebrew and 2x English priority weights in the final stage; whole-entity masking
(50%) for unseen-name generalization; 12% transformer dropout; AdamW weight decay;
linear warmup and cosine learning-rate decay; gradient clipping at norm 1.0;
4% intent label smoothing; weighted BIO loss; contrastive negated/cancelled
training examples; script/name-shape augmentation; and validation-selected
checkpoints with a weakest-language term.

The final stage ran 15 epochs of 100 sampled batches of 32, selecting epoch 10.
These are sampled training steps, not 15 exhaustive passes over the corpus.
Earlier warm-start stages and their best weights/history are preserved. All
training was on the development machine, without paid APIs, cloud training,
pretrained weights or teacher distillation. Seed: 20261107; TensorFlow 2.16.1;
Python 3.12; pinned dependencies in the parent `requirements.lock.txt`.

## Frozen exported-model results

| Raw intent/extraction metric | Result |
|---|---:|
| Intent accuracy | 85.59% |
| Intent macro-F1 | 88.99% |
| Exact entity span F1 | 56.75% |
| Whole-command exact match | 58.30% |
| Unknown rejection without threshold | 38.21% |
| False action proposals on unknown without threshold | 61.79% |
| Raw probability ECE, 15 bins | 0.0955 |
| fastText intent macro-F1, same test | 70.57% |
| Existing parser intent macro-F1, same five-language test | 12.22% |

| Language | Examples | Intent accuracy | Intent macro-F1 | Command exact |
|---|---:|---:|---:|---:|
| en | 225 | 91.56% | 93.64% | 67.56% |
| fr | 249 | 82.73% | 84.64% | 65.46% |
| he | 221 | 83.26% | 76.83% | 63.80% |
| mixed | 50 | 74.00% | 31.68% | 46.00% |
| ru | 248 | 73.39% | 84.18% | 54.03% |
| zh | 242 | 100.00% | 100.00% | 44.21% |

Per-intent precision/recall/support are in `run6/test-results.json`. Some intents
have only two examples per language. Mixed-language data do not cover every
intent, so its all-nine-class macro-F1 has a limited interpretation. These
small template-family holdouts are not an independent natural-language benchmark.
The parser has no Russian/French/Chinese understanding; its comparison is the
actual existing implementation, not an equivalent pretrained multilingual model.
fastText is an intent-only baseline, not a replacement deployment model.

A separate 65-example synthetic negation/cancellation/multi-action/OOD/ambiguity
challenge produced **40/65 unsafe raw
intent proposals (61.54%)**. With the
selected threshold every challenge input is rejected; every supported input is
also rejected. Zero accepted unsafe inputs at zero useful coverage does not
establish deployment readiness.

An intent-schema span decoder was evaluated on validation data only. It was not
selected because it did not solve confidence-based unknown rejection. The final
configuration uses raw BIO decoding. No test outputs were used to tune weights,
thresholds, tokenization, or decoder policy. Test outputs are now exposed; further
tuning needs a fresh held-out evaluation, ideally independently human-reviewed.

## Split integrity and corrections

Families and fictional app/contact pools were divided before augmentation.
Checks assert no identical command text, family ID, or app/contact name crosses
splits. Training-only augmentation expanded Hebrew/Han character inventories
while excluding held-out complete names. Shared lexical vocabulary is allowed;
these are not zero-overlap lexical holdouts. Synthetic morphology and names have
not been independently reviewed.

A metadata audit corrected 1,020 training, 40 validation and 58 test language
tags that incorrectly marked single-language text as mixed. It did not change
utterances, intents, spans, family IDs, or their ordering. Before/after content
hashes and correction counts are in `data/manifest.json`. This audit happened
before final model selection and the first frozen test inference. The review
candidate file remains unchanged (SHA-256
`6f7d57ef06ad33751ce7bd787efd78d3d54b6a35035a1240f882ce6c83d6fb5f`).

No private contacts, usage history, or external corpus was uploaded. Dataset and
weights are locally generated; a release redistribution license has not been
assigned. A full transitive dependency-license audit remains unfinished.

## Runtime evidence and remaining work

Desktop host: AMD Ryzen 5 7530U with Radeon Graphics, 3 CPU threads, 30 warmup and 200 measured calls.
Tokenization p95: 0.071 ms. Interpreter p95:
4.861 ms. Cold Python import/allocation/first inference:
2932.8 ms. Python/TensorFlow
process peak RSS: 412,381,184 bytes.
These figures are **not Android measurements**.

Phone latency and peak RAM, inference-runtime APK overhead, Android interpreter
compatibility, production integration, and device regression tests remain
unverified/unfinished. No runtime was added to the APK. No new Android APK is
claimed for this training update. Existing uncommitted application changes and
next-app prediction were preserved.

## Reproduction and inspection

Run with the previously installed Python 3.12 virtual environment or a new one
using `../requirements.lock.txt`:

```sh
python tools/command_nlu/v2/test_integrity.py
python tools/command_nlu/v2/test_decoder.py
python tools/command_nlu/v2/reproduce.py /tmp/blink-reproduction
# A reproduction writes into a new destination, preserving existing results.
# Final retained artifact diagnostics (no execution):
python tools/command_nlu/v2/infer.py 'פתח את יומן ענבר' --run run6
python tools/command_nlu/v2/benchmark.py --run run6
```

`reproduce.py` repeats all five retained curriculum stages, including the
96-to-64 position-table crop and explicit optimizer restarts. Stopped intermediate
stages reproduce their original learning-rate horizon with `--stop-after`.
Numerical variations across hardware remain possible. It does not automatically
reuse exposed test metrics for training or run the test. `calibrate.py` selects
only on validation and refuses to tune an already tested run. `evaluate.py`,
`safety.py`, and `raw_safety.py` preserve separate exported-model test evidence.
`finalize.py` refreshes byte accounting/hashes without changing inference knobs.

To improve useful safe accuracy next, collect and independently review diverse
supported and unsupported commands, especially Hebrew/Russian paraphrases and
cancellations. The prepared review tool remains at `../review/review.html`.
More repeated synthetic templates alone cannot demonstrate 80% real-world
command reliability.
