import json
import unittest
from pathlib import Path
from dataset import tokens, SLOTS

class CorpusIntegrity(unittest.TestCase):
    def test_spans_and_split_independence(self):
        root=Path(__file__).parent/'data'; texts=[];families=[];names=[]
        for split in ['train','validation','test']:
            rows=[json.loads(x) for x in (root/(split+'.jsonl')).read_text().splitlines()]
            texts.append({r['text'] for r in rows});families.append({r['family'] for r in rows});names.append(set())
            self.assertEqual(len(rows),len(texts[-1]))
            self.assertEqual({r['language'] for r in rows},{'en','he','mixed'})
            for r in rows:
                self.assertTrue(r['synthetic']);self.assertFalse(r['human_reviewed'])
                self.assertLessEqual(len(tokens(r['text'])),64)
                for s in r['spans']:
                    self.assertEqual(r['text'][s['start']:s['end']],s['text'])
                    ts=tokens(r['text'])
                    self.assertIn(s['start'],[a for _,a,_ in ts]);self.assertIn(s['end'],[b for _,_,b in ts])
                    if s['label'] in ['app','contact']:names[-1].add(s['text'])
        for a,b in [(0,1),(0,2),(1,2)]:
            self.assertFalse(texts[a]&texts[b]);self.assertFalse(families[a]&families[b]);self.assertFalse(names[a]&names[b])

if __name__=='__main__':unittest.main()
