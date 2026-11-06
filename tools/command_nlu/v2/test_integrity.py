import hashlib,json,re,unittest
from pathlib import Path
from corpus import tokens,INTENTS,LENGTH
ROOT=Path(__file__).parent
class Integrity(unittest.TestCase):
    def test_hebrew_word_boundaries(self):
        import corpus
        previous=corpus.TOKENIZER
        corpus.TOKENIZER='hebrew-word-v3'
        try:
            ts=corpus.tokens('התקשר למירה ארז')
            self.assertEqual([v for v,_,_ in ts],['ה','תקשר','ל','מירה','א','רז'])
            self.assertIn(7,[a for _,a,_ in ts])
        finally:corpus.TOKENIZER=previous

    def test_unicode_offsets_and_coverage(self):
        text='🙂 התקשר לZoé 中文 Москва +33 123'
        ts=tokens(text)
        for token,a,b in ts:self.assertEqual(token,text[a:b].lower())
        covered={i for _,a,b in ts for i in range(a,b)}
        self.assertTrue(all(c.isspace() or i in covered for i,c in enumerate(text)))
        # UTF16 indices differ after an astral character; do not return Python indices to Kotlin.
        cp=text.index('Zoé');utf16=len(text[:cp].encode('utf-16-le'))//2
        self.assertEqual(utf16,cp+1)
    def test_all_word_tokenizer_span_boundaries(self):
        import corpus
        previous=corpus.TOKENIZER;corpus.TOKENIZER='hebrew-word-v3'
        try:
            for split in ['train','validation','test']:
                for line in (ROOT/'data'/(split+'.jsonl')).read_text().splitlines():
                    r=json.loads(line);ts=corpus.tokens(r['text'])
                    self.assertLessEqual(len(ts)+1,LENGTH)
                    for span in r['spans']:
                        self.assertIn(span['start'],[a for _,a,_ in ts])
                        self.assertIn(span['end'],[b for _,_,b in ts])
        finally:corpus.TOKENIZER=previous

    def test_split_and_spans(self):
        texts=[];families=[];names=[];manifest=json.loads((ROOT/'data/manifest.json').read_text())
        for split in ['train','validation','test']:
            p=ROOT/'data'/(split+'.jsonl');rows=[json.loads(s) for s in p.read_text().splitlines()]
            self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),manifest[split]['sha256'])
            texts.append({r['text'] for r in rows});families.append({r['family'] for r in rows});names.append(set())
            self.assertEqual(len(rows),len(texts[-1]));self.assertEqual({r['intent'] for r in rows},set(INTENTS))
            self.assertEqual({r['language'] for r in rows},{'he','en','ru','fr','zh','mixed'})
            for r in rows:
                ts=tokens(r['text']);self.assertLessEqual(len(ts)+1,LENGTH)
                self.assertTrue(r['synthetic']);self.assertFalse(r['human_reviewed'])
                for s in r['spans']:
                    self.assertEqual(r['text'][s['start']:s['end']],s['text'])
                    self.assertIn(s['start'],[a for _,a,_ in ts]);self.assertIn(s['end'],[b for _,_,b in ts])
                    if s['label'] in ['app','contact']:names[-1].add(s['text'])
        for a,b in [(0,1),(0,2),(1,2)]:
            self.assertFalse(texts[a]&texts[b]);self.assertFalse(families[a]&families[b]);self.assertFalse(names[a]&names[b])
if __name__=='__main__':unittest.main()
