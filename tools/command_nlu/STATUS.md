# Command understanding: incomplete experimental delivery

> **New training update:** Five-language trained/quantized weights now exist in
> `v2/run6/`. Raw held-out synthetic intent accuracy is 85.59% and macro-F1 is
> 88.99%; full-command exact match is 58.30%. Unknown rejection remains unusable
> at useful coverage, so neural action execution is disabled. See
> [the current model card](v2/MODEL_CARD.md). The pilot details below are historical.

As of 2026-11-06 this is **not a deployable neural replacement**. Actual trained
weights, quantized desktop inference, reproducible pilot data/code, baseline
results and a human review tool exist. The production voice execution path has
not been changed. Existing uncommitted application changes were preserved.

Requested language order is now Hebrew, English, Russian, French, Chinese.
The trained pilot covers English/Hebrew/mixed only; Russian/French/Chinese are
represented in the new unreviewed candidate pool, **not supported by these weights**.
Chinese candidates use Simplified Mandarin. Other Chinese varieties are not
established requirements or verified capabilities.

## Produced and measured

- `experiment/pilot.tflite`: real weights trained from scratch for 12 epochs,
  exported with dynamic range quantization, invoked and evaluated through the
  desktop LiteRT interpreter bundled with TensorFlow 2.16.1.
- Pilot: 2 transformer layers, hidden 96, FFN 384, 3 heads, 64 tokens, 63-token
  fitted hybrid word/character vocabulary, 9 intent classes and 13 BIO labels.
  Hebrew character tokens preserve attached-prefix boundaries. This is a small
  feasibility experiment, not the proposed 8,000-token bilingual tokenizer.
- Deployed-format files (TFLite + vocabulary + labels/config): **274,321 bytes**.
  Training checkpoint files are separate, not deployment assets.
- The proposed 4-layer/192/768/3-head/8,000-token encoder passed a separate random
  export smoke test: 3,321,984 parameters; **3,387,136-byte** quantized model.
  Its random weights are in `/tmp/blink-nlu-smoke`, never Android assets.
- Synthetic pilot corpus: 356 training, 48 validation, 50 test examples.
  Deduplicated text, held-out template families, and disjoint fictional
  app/contact name pools. Manifest includes hashes. This is much smaller and
  narrower than requested; padding to 30,000 template variants would not supply
  the missing linguistic diversity.
- Temperature and confidence threshold selected using quantized validation
  outputs only (temperature 1.0; threshold 0.5). No guarantee of calibration
  outside this tiny synthetic distribution. The failed result is preserved;
  thresholds were not changed to conceal test errors.

| Exported pilot test metric | Result |
|---|---:|
| Intent macro-F1 | 23.95% |
| English macro-F1 | 25.00% (14 examples) |
| Hebrew macro-F1 | 9.88% (11 examples) |
| Mixed macro-F1 | 13.99% (25 examples) |
| Exact entity span F1 | 25.27% |
| Whole-command exact match | 8.00% |
| Unknown rejection | 60.00% (5 examples) |
| False action proposal rate on unknown | 40.00% (2/5) |
| fastText raw intent macro-F1 | 27.17% |
| Existing compiled Blink parser intent macro-F1 | 32.47% |

Per-intent precision/recall/support are in `experiment/metrics.json` and
`experiment/baselines.json`. Baselines are raw intent-only: no invented span or
whole-command scores. A false action here means an accepted non-unknown intent
proposal, not a phone action executed during testing. No actual contacts were
used or uploaded.

These are exploratory results on a tiny, imbalanced synthetic corpus, not
credible estimates of real-world quality. Test outputs are now exposed and
must not be used for further tuning followed by a claim of untouched-test
performance. A fresh frozen evaluation is needed. The pilot has no phone-number
training examples despite allocating a phone BIO label. It does not establish
robustness to ASR errors, Unicode edge cases, cancellation, or arbitrary OOD.
No separate independent safety/OOD evaluation has been completed.

## Runtime, APK, and device status

`./gradlew --offline :app:assembleDebug :core:prediction:test --no-daemon
--max-workers=1` passed (cached tasks). APK:
`app/build/outputs/apk/debug/app-debug.apk`. This is the existing launcher APK,
**without a neural runtime, neural integration, or these weights**.

Inference-runtime APK overhead: **unmeasured**, because integration was not
added. Added runtime/model bytes in the unchanged APK: zero; that is not a
measurement of what deployment would cost. Phone peak RAM, cold start,
tokenization time and warm p95 inference: **unverified**. `adb devices` reported
no connected device. `experiment/desktop-benchmark.json` contains separate host
measurements; Python/TensorFlow RSS cannot predict Android LiteRT RAM.

The neural execution path is withheld because this pilot proposes actions for
negated/unsupported input. Blindly replacing the parser would violate the
explicit safety requirement. Android integration, off-main-thread inference,
safety-gated runtime-failure fallback and integration/regression tests remain
unfinished. Next-app usage prediction is unchanged.

## Human review handoff

Open `review/review.html` locally in your browser. Choose an intent, select each
entity's exact original text and click its span label, enter your reviewer ID,
then mark the example reviewed. Download the JSONL file and return it for audit.
The file has 100 unlabelled synthetic candidates: 20 Hebrew, 20 English, 15
Russian, 15 French, 15 Simplified Chinese, 15 mixed. It includes refusals,
cancellations, unsupported requests, ambiguous references, numbers and
multi-action input. App/contact names differ from the training pools.

The reviewer must assess translation/naturalness and correct interpretation;
reading assistant-generated text does not make its provenance human-authored.
No examples are currently marked human reviewed. The review pool is never read
by the training/evaluation scripts. Browser visual/interaction QA was blocked
by the browser's local-file URL policy; HTML/JavaScript received static checks
only. Keep a downloaded copy; local browser storage is best effort.

## Reproduction

Use Python 3.12, preferably an isolated virtual environment. Install
`requirements.lock.txt` from the public Python registry (no cloud training or
paid API). Run from the repository root:

```sh
python tools/command_nlu/dataset.py
python tools/command_nlu/test_dataset.py
python tools/command_nlu/smoke.py
python tools/command_nlu/train_pilot.py
# Requires existing Kotlin build outputs and JDK:
python tools/command_nlu/baselines.py
python tools/command_nlu/benchmark_desktop.py
python tools/command_nlu/review/prepare.py
```

The smoke output is explicitly random/untrained. Training writes actual weights
and metrics under `experiment/`. Seeds are 20261106; TensorFlow uses two CPU
threads. TensorFlow numerical variation across hardware is possible. fastText
uses one thread but exposes no supervised Python seed setting. Pinned versions
record the actual successful environment, not a promise of bit-identical output
on every platform. Preparation resets the generated review file; downloaded
human annotations must be kept separately.

## What blocks completion

The training dependencies were successfully installed after using Python 3.12
and permitted network access; dependency installation is no longer a blocker.
The initial host had about 1.6 GiB available RAM and effectively full swap;
large multilingual teacher training was not attempted. This does not establish
that every teacher configuration is impossible.

The hard gaps are adequate five-language data, independent review, and a model
that passes honest held-out and safety evaluation. Current weights fail.
There is no approved multilingual deployment model, production integration,
complete dataset/license audit, or device evidence. Research options and
source/license limitations are documented in `RESEARCH.md`; executable feature
mapping is in `SCHEMA.md`. No claim of complete delivery is made.
