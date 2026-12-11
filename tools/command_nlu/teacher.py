"""The teacher (runs on Colab's GPU via colab.py; needs torch and transformers, not TensorFlow).

Fine-tunes a multilingual transformer (XLM-RoBERTa base by default) to tell the 28 intents apart,
reports its accuracy on the development fold, and writes its logits for every training row
(same order as data/train.jsonl) to teacher/train_logits.npy. The phone model then learns from
these soft judgments as well as from the labels (knowledge distillation). The teacher never
reads the calibration fold or the test set.
"""
import argparse
import json
import math
import hashlib
import time
from pathlib import Path

import numpy as np
import torch

from conversation import teacher_quality
from transformers import AutoModelForSequenceClassification, AutoTokenizer, get_linear_schedule_with_warmup

ROOT = Path(__file__).resolve().parent
# Kept free of TensorFlow and the app's tokenizer: the teacher reads raw text with its own.
INTENTS = json.loads((ROOT / 'data' / 'manifest.json').read_text())['intents']


def read(split):
    return [json.loads(s) for s in (ROOT / 'data' / (split + '.jsonl')).read_text().splitlines()]


def encode(tokenizer, texts, length):
    return tokenizer(texts, padding='max_length', truncation=True, max_length=length, return_tensors='pt')


@torch.no_grad()
def logits_for(model, batch, device, size=512):
    model.eval()
    out = []
    for s in range(0, batch['input_ids'].shape[0], size):
        piece = {k: v[s:s + size].to(device) for k, v in batch.items()}
        with torch.autocast(device_type=device.type, dtype=torch.float16, enabled=device.type == 'cuda'):
            out.append(model(**piece).logits.float().cpu())
    return torch.cat(out).numpy()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--model', default='xlm-roberta-base')
    parser.add_argument('--epochs', type=int, default=2)
    parser.add_argument('--batch', type=int, default=64)
    parser.add_argument('--learning-rate', type=float, default=3e-5)
    parser.add_argument('--length', type=int, default=64)
    parser.add_argument('--seed', type=int, default=11)
    parser.add_argument('--conversation', action='store_true', help='weight rare conversation labels and select on joint development recall')
    parser.add_argument('--chat-weight', type=float, default=3.)
    parser.add_argument('--controlled', action='store_true', help='restore the best precision-first development checkpoint')
    parser.add_argument('--limit', type=int, default=0, help='train on the first N rows only (smoke tests)')
    a = parser.parse_args()
    if not 1 <= a.chat_weight <= 4:
        parser.error('chat weight must be in [1, 4]')
    torch.manual_seed(a.seed)
    device = torch.device('cuda' if torch.cuda.is_available() else 'cpu')
    start = time.monotonic()
    train = read('train')
    dev = [r for r in read('validation') if r['fold'] == 'development']
    if a.limit:
        train, dev = train[:a.limit], dev[:max(50, a.limit // 10)]
    tokenizer = AutoTokenizer.from_pretrained(a.model)
    model = AutoModelForSequenceClassification.from_pretrained(a.model, num_labels=len(INTENTS)).to(device)
    x = encode(tokenizer, [r['text'] for r in train], a.length)
    y = torch.tensor([INTENTS.index(r['intent']) for r in train])
    dx = encode(tokenizer, [r['text'] for r in dev], a.length)
    dy = np.array([INTENTS.index(r['intent']) for r in dev])
    class_weights = torch.tensor([a.chat_weight if a.conversation and name in {'greeting', 'thanks', 'ask_name', 'how_are_you'} else 1. for name in INTENTS], device=device)
    steps = a.epochs * math.ceil(len(train) / a.batch)
    optimizer = torch.optim.AdamW(model.parameters(), lr=a.learning_rate, weight_decay=.01)
    schedule = get_linear_schedule_with_warmup(optimizer, steps // 10, steps)
    scaler = torch.amp.GradScaler(enabled=device.type == 'cuda')
    history = []
    best_score, best_epoch = -float('inf'), 0
    out = ROOT / 'teacher'
    out.mkdir(exist_ok=True)
    checkpoint = out / 'best-teacher.pt'

    for epoch in range(a.epochs):
        model.train()
        order = torch.randperm(len(train))
        total = 0.
        for s in range(0, len(train), a.batch):
            idx = order[s:s + a.batch]
            piece = {k: v[idx].to(device) for k, v in x.items()}
            with torch.autocast(device_type=device.type, dtype=torch.float16, enabled=device.type == 'cuda'):
                loss = torch.nn.functional.cross_entropy(model(**piece).logits.float(), y[idx].to(device), weight=class_weights, label_smoothing=.05)
            optimizer.zero_grad(set_to_none=True)
            scaler.scale(loss).backward()
            scaler.unscale_(optimizer)
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.)
            scaler.step(optimizer)
            scaler.update()
            schedule.step()
            total += float(loss) * len(idx)
        predicted = logits_for(model, dx, device).argmax(1)
        known = dy != INTENTS.index('unknown')
        record = {'epoch': epoch + 1, 'loss': total / len(train), 'dev_accuracy': float((predicted == dy).mean()),
                  'dev_known_accuracy': float((predicted[known] == dy[known]).mean()), 'seconds': round(time.monotonic() - start)}
        wrong = predicted != dy
        unknown = ~known
        value = float((predicted[known] == dy[known]).mean()) - 3 * float(wrong[known].mean())
        if unknown.any():
            value -= 10 * float((predicted[unknown] != INTENTS.index('unknown')).mean())
        if a.conversation:
            value = teacher_quality(dy, predicted, INTENTS)
        record['control_score'] = value
        if (a.controlled or a.conversation) and value > best_score:
            best_score, best_epoch = value, epoch + 1
            torch.save(model.state_dict(), checkpoint)
        history.append(record)
        print(json.dumps(record), flush=True)
    if (a.controlled or a.conversation):
        model.load_state_dict(torch.load(checkpoint, map_location=device, weights_only=True))
    full = read('train') if not a.limit else train
    np.save(out / 'train_logits.npy', logits_for(model, encode(tokenizer, [r['text'] for r in full], a.length), device).astype(np.float16))
    (out / 'report.json').write_text(json.dumps({'arguments': vars(a), 'history': history, 'rows': len(full), 'device': str(device),
                                                  'seconds': round(time.monotonic() - start), 'best_epoch': best_epoch if (a.controlled or a.conversation) else a.epochs,
                                                  'train_sha256': hashlib.sha256((ROOT / 'data/train.jsonl').read_bytes()).hexdigest(),
                                                  'intents': INTENTS}, indent=2) + '\n')
    if (a.controlled or a.conversation):
        checkpoint.unlink()
    print('TEACHER_DONE', json.dumps(history[-1]), flush=True)
