"""Regression tests for controlled training; synthetic in-memory rows, no test-set access."""
import ast
import unittest
from unittest.mock import patch

import numpy as np

from common import INTENTS
from decisions import measure
from control import utility, calibration_candidates
from colab import notebook


def row(intent):
    return dict(text='example', intent=intent, spans=[])


def prediction(intent):
    return dict(intent=INTENTS.index(intent), spans=set(), valid=True, score=.9, risk=[0.] * 5, support=.99)


class ControlTest(unittest.TestCase):
    def test_unknown_reply_is_not_counted_as_device_action(self):
        reply = measure([row('unknown')], [prediction('greeting')], .5, .5, .5)
        action = measure([row('unknown')], [prediction('volume_up')], .5, .5, .5)
        self.assertEqual(reply['false_action_proposal_count'], 1)
        self.assertEqual(reply['actions_on_unknown'], 0)
        self.assertEqual(action['actions_on_unknown'], 1)
        self.assertLess(utility(action), utility(reply))

    def test_rejection_beats_a_wrong_action(self):
        rows = [row('greeting'), row('unknown')]
        bad = measure(rows, [prediction('volume_up'), prediction('call_contact')], .5, .5, .5)
        good = measure(rows, [prediction('greeting'), prediction('unknown')], .5, .5, .5)
        abstain = measure(rows, [prediction('unknown'), prediction('unknown')], .5, .5, .5)
        self.assertGreater(utility(good), utility(abstain))
        self.assertGreater(utility(abstain), utility(bad))
        self.assertEqual(good['small_talk_recall'], 1.)
        self.assertEqual(bad['wrong_action_count'], 2)

    def test_missing_entities_count_as_wrong_commands(self):
        r = row('call_contact')
        r['spans'] = [dict(label='contact', start=0, end=7)]
        m = measure([r], [prediction('call_contact')], .5, .5, .5)
        self.assertEqual(m['accepted_action_precision'], 0.)
        self.assertEqual(m['wrong_action_count'], 1)

    def test_notebook_keeps_colab_libraries_and_test_private(self):
        n = notebook('v13')
        sources = [c['source'] for c in n['cells'] if c['cell_type'] == 'code']
        for source in sources:
            ast.parse(source)
        self.assertNotIn('pip install', '\n'.join(sources))
        self.assertNotIn('version_info', '\n'.join(sources))
        self.assertNotIn('test.jsonl', '\n'.join(sources))
        self.assertIn("['--controlled', '--epochs', '3']", sources[2])
        self.assertTrue(all('--controlled' in source for source in sources[3:6]))

    def test_v14_uses_v12_recipe_with_conversation_labels(self):
        n = notebook('v14')
        sources = [c['source'] for c in n['cells'] if c['cell_type'] == 'code']
        for source in sources:
            ast.parse(source)
        self.assertIn("'--conversation', '--chat-weight', '3', '--epochs', '3'", sources[2])
        self.assertTrue(all('--controlled' not in source for source in sources))
        self.assertIn('--teacher-alpha 1.0 --teacher-temp 3 --seed 1', sources[3])
        self.assertIn('--teacher-alpha 0.5 --teacher-temp 2 --seed 2', sources[4])
        self.assertIn('--teacher-alpha 0 --seed 3', sources[5])
        self.assertTrue(all('--conversation --chat-weight' in source for source in sources[3:6]))
        self.assertNotIn('test.jsonl', '\n'.join(sources))
        self.assertTrue({'greeting', 'thanks', 'ask_name', 'how_are_you'} <= set(INTENTS))

    def test_calibration_never_uses_replies_to_hide_wrong_actions(self):
        good = dict(precision=.98, accepted=100, action_precision=.96, action_count=50,
                    false_actions_on_unknown=0, unknown_count=500)
        self.assertEqual(calibration_candidates([good]), [good])
        for change in [dict(action_precision=.8), dict(precision=.9), dict(action_count=0),
                       dict(false_actions_on_unknown=6), dict(accepted=20)]:
            self.assertEqual(calibration_candidates([dict(good, **change)]), [])

    def test_controlled_margin_and_gradients_are_finite(self):
        import tensorflow as tf
        from common import LENGTH, KINDS, SLOTS
        from train import loss
        label = INTENTS.index('greeting')
        logits = tf.Variable(np.zeros((1, len(INTENTS)), np.float32))
        output = dict(intent=logits, slots=tf.zeros((1, LENGTH, len(SLOTS))),
                      boundaries=tf.zeros((1, len(KINDS), 2, LENGTH)),
                      risks=tf.zeros((1, 5)), support=tf.zeros((1, 1)))
        args = [tf.constant([label]), tf.zeros((1, LENGTH), tf.int32),
                tf.zeros((1, len(KINDS), 2), tf.int32), tf.zeros((1, 5)), tf.ones((1, LENGTH), tf.int32)]
        with tf.GradientTape() as tape:
            objective = loss(output, *args, control_weight=.35)
        grad = tape.gradient(objective, logits).numpy()
        self.assertTrue(np.isfinite(grad).all())
        self.assertLess(grad[0, label], 0)  # learning rewards the correct greeting
        self.assertGreater(grad[0, INTENTS.index('call_contact')], 0)  # discourages wrong action
        base = float(loss(output, *args, control_weight=0))
        self.assertGreater(float(objective), base)


if __name__ == '__main__':
    unittest.main()
