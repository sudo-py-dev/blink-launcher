import unittest
import numpy as np
from corpus import LENGTH,SLOTS
from decoder import decode
class SchemaDecoding(unittest.TestCase):
    def logits(self):
        a=np.full((LENGTH,13),-5.,np.float32);a[:,0]=1.;return a
    def test_required_span_not_invented(self):
        spans,valid=decode({'text':'open New Maps'},self.logits(),'open_app')
        self.assertFalse(valid);self.assertFalse(spans)
    def test_intent_limits_span_type(self):
        a=self.logits();a[2,SLOTS.index('B-contact')]=12;a[3,SLOTS.index('I-contact')]=12
        spans,valid=decode({'text':'open New Maps'},a,'open_app')
        self.assertFalse(valid)
    def test_original_multiword_span(self):
        a=self.logits();a[2,SLOTS.index('B-app')]=8;a[3,SLOTS.index('I-app')]=8
        spans,valid=decode({'text':'open New Maps'},a,'open_app')
        self.assertTrue(valid);self.assertEqual(spans,{('app',5,13)})
    def test_contact_and_messenger_do_not_overlap(self):
        a=self.logits();a[2,SLOTS.index('B-contact')]=9;a[3,SLOTS.index('I-contact')]=9
        a[5,SLOTS.index('B-messenger')]=9
        spans,valid=decode({'text':'message New Person on Signal'},a,'message_contact')
        self.assertTrue(valid);self.assertEqual(spans,{('contact',8,18),('messenger',22,28)})
if __name__=='__main__':unittest.main()
