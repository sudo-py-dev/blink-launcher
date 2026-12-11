"""Synthetic-only regressions; no project dataset or held-out examples loaded."""
import unittest

import numpy as np

from common import INTENTS, tokens
from control import CHAT
from conversation import quality, teacher_quality
from decisions import measure
from prepare_conversation import augment, key


def row(text, intent='greeting', spans=None):
    return dict(text=text, intent=intent, language='en', risks=[], family='original', spans=spans or [])


def prediction(intent):
    return dict(intent=INTENTS.index(intent), spans=set(), valid=True, score=.99, risk=[0.] * 5, support=.99)


class ConversationTest(unittest.TestCase):
    def test_command_wrappers_keep_intent_and_entity_boundaries(self):
        source = row('call Casey', 'call_contact', [dict(label='contact', start=5, end=10)])
        additions = augment([source], set())
        wrapped = [r for r in additions if r['family'] == 'v14:wrapped:call_contact']
        self.assertEqual(len(wrapped), 1)
        self.assertEqual(wrapped[0]['intent'], 'call_contact')
        span = wrapped[0]['spans'][0]
        self.assertEqual(wrapped[0]['text'][span['start']:span['end']], 'Casey')
        self.assertEqual(wrapped[0]['risks'], [])
        for r in additions:
            if r['intent'] in CHAT:
                self.assertEqual(r['spans'], [])
                self.assertNotIn('call Casey', r['text'])

    def test_heldout_hashes_exclude_examples_and_normalized_variants(self):
        excluded = key('HEY THERE ASSISTANT')
        additions = augment([], {excluded})
        self.assertNotIn(excluded, {key(r['text']) for r in additions})
        self.assertEqual(len(additions), len({key(r['text']) for r in additions}))
        self.assertTrue(all(len(tokens(r['text'])) < 64 for r in additions))
        self.assertTrue(all('fold' not in r for r in additions))
        self.assertEqual({r['language'] for r in additions}, {'en', 'he', 'ru', 'fr', 'zh'})

    def test_conversation_improvement_cannot_hide_lost_actions(self):
        rows = [row('first', 'volume_up'), row('second', 'volume_down'), row('third'), row('fourth', 'unknown')]
        def metrics(names):
            return measure(rows, [prediction(n) for n in names], .8, .5, .5)
        good = metrics(['volume_up', 'volume_down', 'greeting', 'unknown'])
        no_chat = metrics(['volume_up', 'volume_down', 'unknown', 'unknown'])
        only_chat = metrics(['unknown', 'unknown', 'greeting', 'unknown'])
        wrong_action = metrics(['volume_up', 'volume_down', 'volume_up', 'unknown'])
        abstain = metrics(['unknown'] * 4)
        self.assertGreater(quality(good, good), quality(no_chat, no_chat))
        self.assertGreater(quality(no_chat, no_chat), quality(only_chat, only_chat))
        self.assertGreater(quality(no_chat, no_chat), quality(wrong_action, wrong_action))
        self.assertGreater(quality(only_chat, only_chat), quality(abstain, abstain))

    def test_teacher_selection_keeps_command_recall_dominant(self):
        gold = np.array([INTENTS.index(n) for n in ['volume_up', 'volume_down', 'greeting', 'unknown']])
        only_chat = np.array([INTENTS.index(n) for n in ['unknown', 'unknown', 'greeting', 'unknown']])
        no_chat = np.array([INTENTS.index(n) for n in ['volume_up', 'volume_down', 'unknown', 'unknown']])
        self.assertGreater(teacher_quality(gold, no_chat, INTENTS), teacher_quality(gold, only_chat, INTENTS))
        self.assertAlmostEqual(teacher_quality(gold, gold, INTENTS), 1.)
        self.assertTrue(np.isfinite(teacher_quality(gold[:1], gold[:1], INTENTS)))

    def test_sampling_boost_is_modest_and_keeps_commands(self):
        from train import sampler
        rows = [row('one', 'volume_up'), row('two', 'greeting')]
        plain = sampler(rows, np.random.default_rng(14))(10000)
        boosted = sampler(rows, np.random.default_rng(14), chat_weight=1.3)(10000)
        self.assertGreater((boosted == 1).mean(), (plain == 1).mean())
        self.assertGreater((boosted == 0).mean(), .4)


if __name__ == '__main__':
    unittest.main()
