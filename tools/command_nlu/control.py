"""Precision-first development selection. No data loading; never reads the test fold."""
import numpy as np

from common import INTENTS
from decisions import measure, proposals

CHAT = {'greeting', 'thanks', 'ask_name', 'how_are_you'}
REPLIES = CHAT | {'help', 'home', 'ask_time', 'ask_date', 'ask_battery', 'ask_alarm'}
ACTION_IDS = [i for i, name in enumerate(INTENTS) if name not in REPLIES | {'unknown'}]


def utility(metrics):
    """Wrong commands and unsupported actions have explicit costs.

    Rate denominators are fixed dataset sizes so rejecting everything cannot inflate precision.
    Conversation recall retains a separate reward; it does not dilute action mistakes.
    """
    known = max(metrics['count'] - metrics['unknown_count'], 1)
    unknown = max(metrics['unknown_count'], 1)
    chat = [metrics['per_intent'][i]['recall'] for i in CHAT if metrics['per_intent'][i]['support']]
    return (metrics['correct_supported_coverage'] or 0) - 3 * metrics['accepted_wrong_command_count'] / known \
        - 2 * metrics['false_action_proposal_count'] / unknown - 8 * metrics['actions_on_unknown'] / unknown \
        - 2 * metrics['wrong_action_count'] / known + .1 * float(np.mean(chat) if chat else 0)


def select(rows, output):
    """Checkpoint selection on DEVELOPMENT only. Calibration is a separate later step."""
    decoded = proposals(rows, output)
    candidates = []
    for threshold in (.4, .5, .6, .7, .8, .9, .95):
        m = measure(rows, decoded, threshold=threshold, risk_limit=.5, support_min=.5)
        candidates.append((utility(m), threshold, m))
    value, threshold, m = max(candidates, key=lambda x: (x[0], x[1]))
    m['development_threshold'] = threshold
    return value, m


def calibration_candidates(table):
    """Explicit v13 minimums; empty means stop, never relax after seeing the test."""
    return [t for t in table if (t['precision'] or 0) >= .95 and t['accepted'] >= 80
            and (t['action_precision'] or 0) >= .95 and t['action_count'] >= 40
            and t['false_actions_on_unknown'] <= .01 * t['unknown_count']]
