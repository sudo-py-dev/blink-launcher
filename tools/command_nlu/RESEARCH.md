# Architecture review — 2026-11-06

This is a source review plus a desktop export experiment, not a comparison of
trained pretrained/distilled systems. No teacher weights or third-party training
corpus were downloaded. No paid service was used.

| Approach | License/language evidence | Size/export evidence | Decision |
|---|---|---|---|
| Fine-tune compact pretrained BERT Mini | Google model card: Apache-2.0, explicitly English-only | Published PyTorch checkpoint 45.1 MB, vocabulary 232 kB; these are upstream listed sizes, not measured local bytes. A quantized task export was not produced. | Cannot claim Hebrew understanding; original weights already exceed cap. Vocabulary reduction plus bilingual pretraining would require another experiment. |
| Distill multilingual teacher into custom student | multilingual-e5-small card declares MIT and lists Hebrew; it is an embedding encoder, not a ready-made intent/span teacher | Published safetensors file 471 MB. No task fine-tuning, distillation, or LiteRT export tested. | Candidate representation teacher after task supervision and data-license audit; Hebrew listing does not establish launcher accuracy. Not run with this machine's initial ~1.6 GiB available memory and exhausted swap. |
| Custom student from scratch | No external weights/data; locally authored synthetic examples | Full proposed encoder: 3,321,984 parameters, dynamic-range quantized desktop smoke export 3,387,136 bytes. Smaller actual pilot is separately measured in metrics.json. | Export feasible. Pilot generalization fails; no evidence supports production deployment or scaling repetitive templates to 30,000 rows. |

Sources checked:

- [Google BERT miniature card](https://huggingface.co/google/bert_uncased_L-4_H-256_A-4/raw/main/README.md)
- [Google checkpoint file listing](https://huggingface.co/google/bert_uncased_L-4_H-256_A-4/tree/main)
- [Multilingual E5 model card](https://huggingface.co/intfloat/multilingual-e5-small/raw/main/README.md)
- [E5 file listing](https://huggingface.co/intfloat/multilingual-e5-small/tree/main)
- [LiteRT operator compatibility](https://developers.google.com/edge/litert/conversion/tensorflow/ops_compatibility)
- [LiteRT dynamic range quantization](https://developers.google.com/edge/litert/conversion/tensorflow/quantization/post_training_quant)
- [fastText MIT license](https://github.com/facebookresearch/fastText/blob/main/LICENSE)

LiteRT's converter supports only a subset of TensorFlow operations. The smoke
export explicitly restricts to TFLITE_BUILTINS and allocates/invokes the result.
No Flex/Select TF or custom operators are permitted. This establishes desktop
interpreter compatibility only. Dynamic range quantization compresses supported
weights while retaining floating-point activations; it is not full integer-only
inference. Android runtime version compatibility and native library overhead
are unverified until an Android interpreter is integrated and measured.

Dependency declarations: tensorflow-cpu Apache-2.0; sentencepiece Apache-2.0;
fastText MIT. Installed transitive package versions are pinned in
requirements.lock.txt. This is not a completed transitive-license audit.
Locally generated code/data have no imported corpus/model license obligations;
repository owners still need to assign a redistribution license before release.
