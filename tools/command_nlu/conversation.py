"""Conversation-aware development scoring; no calibration or test access."""
import numpy as np

from control import CHAT, REPLIES


def macro_recall(metrics, labels):
    values = [m['recall'] for name, m in metrics['per_intent'].items() if name in labels and m['support']]
    return float(np.mean(values)) if values else 0.


def quality(low, operating):
    """Retain v12 coverage rewards; require conversation AND action recall for the bonus.

    Low-threshold recognition prevents the abstain-everything checkpoints seen in v13.
    The bonus is bounded by the weaker task, so small talk cannot hide lost commands.
    Wrong accepted actions retain a separate cost with a fixed denominator.
    """
    actions = set(operating['per_intent']) - REPLIES - {'unknown'}
    chat = macro_recall(operating, CHAT)
    command = macro_recall(operating, actions)
    balanced = 2 * chat * command / max(chat + command, 1e-9)
    known = max(operating['count'] - operating['unknown_count'], 1)
    return (.3 * low['macro_f1'] + .3 * low['correct_supported_coverage'] +
            .25 * operating['correct_supported_coverage'] + .15 * operating['unknown_rejection'] +
            .15 * balanced - .5 * operating['wrong_action_count'] / known)


def teacher_quality(gold, predicted, intents):
    """Macro recall gives rare chats a voice without letting them replace commands."""
    recalls = {name: float((predicted[gold == i] == i).mean()) for i, name in enumerate(intents) if np.any(gold == i)}
    chat = np.mean([v for k, v in recalls.items() if k in CHAT] or [0.])
    commands = np.mean([v for k, v in recalls.items() if k not in REPLIES | {'unknown'}] or [0.])
    unknown = recalls.get('unknown', 0.)
    return float(.7 * commands + .2 * chat + .1 * unknown)
