"""Cache frozen pretrained teacher representations, without uploading utterances.
Only train and validation are cached before selection. Test is separate/frozen.
"""
import os
os.environ['USE_TF']='0';os.environ['TOKENIZERS_PARALLELISM']='false'
import argparse,hashlib,json,time
import numpy as np
import torch
from transformers import AutoModel,AutoTokenizer
from common import ROOT,LENGTH,tokens,read
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--split',choices=['train','validation','test'],required=True);p.add_argument('--batch',type=int,default=16);p.add_argument('--limit',type=int);a=p.parse_args()
    assert json.loads((ROOT/'data/manifest.json').read_text()).get('massive'), 'Finalize outlier exposure before caching'
    torch.set_num_threads(3);torch.set_num_interop_threads(1)
    rows=read(a.split);rows=rows[:a.limit] if a.limit else rows
    target=ROOT/'work'/f'{a.split}-features.npy';pooled_target=ROOT/'work'/f'{a.split}-pooled.npy'
    if target.exists():raise SystemExit('Feature cache exists; choose a new version to preserve it.')
    tokenizer=AutoTokenizer.from_pretrained(ROOT/'work/teacher',local_files_only=True);assert tokenizer.is_fast
    model=AutoModel.from_pretrained(ROOT/'work/teacher',local_files_only=True).eval()
    features=np.lib.format.open_memmap(target,mode='w+',dtype=np.float16,shape=(len(rows),LENGTH,384))
    pooled=np.lib.format.open_memmap(pooled_target,mode='w+',dtype=np.float16,shape=(len(rows),768))
    start=time.monotonic()
    with torch.inference_mode():
        for offset in range(0,len(rows),a.batch):
            batch=rows[offset:offset+a.batch];texts=[r['text'] for r in batch]
            encoded=tokenizer(texts,padding=True,truncation=False,return_tensors='pt',return_offsets_mapping=True)
            assert encoded['input_ids'].shape[1]<=512,'Never silently truncate command or cancellation suffix'
            offsets=encoded.pop('offset_mapping').numpy();mask=encoded['attention_mask'].numpy()
            hidden=model(**encoded).last_hidden_state.numpy()
            for j,row in enumerate(batch):
                index=offset+j;features[index]=0;features[index,0]=hidden[j,0]
                pooled[index,:384]=hidden[j,0];pooled[index,384:]=(hidden[j]*mask[j,:,None]).sum(0)/mask[j].sum()
                for k,(_,begin,end) in enumerate(tokens(row['text']),1):
                    weights=np.maximum(0,np.minimum(offsets[j,:,1],end)-np.maximum(offsets[j,:,0],begin)).astype(np.float32)
                    assert weights.sum()>0, (row['id'],row['text'][begin:end],offsets[j].tolist())
                    features[index,k]=(hidden[j]*weights[:,None]).sum(0)/weights.sum()
            if offset%256==0:print(a.split,min(offset+a.batch,len(rows)),'/',len(rows),'seconds',round(time.monotonic()-start,1),flush=True)
    features.flush();pooled.flush()
    report={'split':a.split,'rows':len(rows),'dataset_sha256':hashlib.sha256((ROOT/'data'/(a.split+'.jsonl')).read_bytes()).hexdigest(),'teacher':json.loads((ROOT/'work/teacher/source.json').read_text()),'seconds':time.monotonic()-start,'offset_alignment':'weighted overlap in original Unicode codepoint offsets; no normalization/truncation','features_shape':list(features.shape),'cache_dtype':'float16','teacher_frozen':True}
    (ROOT/'work'/f'{a.split}-features.json').write_text(json.dumps(report,indent=2)+'\n');print('FEATURES_DONE',a.split,flush=True)
