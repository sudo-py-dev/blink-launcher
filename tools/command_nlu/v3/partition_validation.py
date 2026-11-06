"""Pre-fit development/calibration partition, grouped by source and template family.
Discard composite cases that cross positive-family groups. Test is never read.
"""
import hashlib,json,re
from common import ROOT,read
if __name__=='__main__':
    out=ROOT/'data/validation-partition.json'
    if out.exists():raise SystemExit('Partition already frozen.')
    groups={'development':[],'calibration':[],'unused_cross_family':[]};rows=read('validation')
    for index,r in enumerate(rows):
        family=r['family'];fold=None
        if family.startswith('massive:'):fold=int(hashlib.sha256(family.encode()).hexdigest(),16)%2
        elif ':new-' in family:fold=int(family.rsplit('-',1)[1])-2
        elif ':direct-' in family:fold=(int(family.rsplit('-',1)[1])-4)//2
        else:
            match=re.search(r':risk:(\w+):(\d+):base(\d+):other(\d+)',family)
            assert match,family
            category,wrapper,base,other=match.groups();wrapper=int(wrapper);base=int(base);other=int(other)
            if base==wrapper and (category!='multi_action' or other==wrapper):fold=wrapper-2
        group='development' if fold==0 else 'calibration' if fold==1 else 'unused_cross_family'
        groups[group].append(index)
    result={'source_sha256':hashlib.sha256((ROOT/'data/validation.jsonl').read_bytes()).hexdigest(),'created_before_fitting':True,'method':'native MASSIVE ID hash; separate authored positive/wrapper families; cross-family composites excluded','indices':groups,'counts':{k:len(v) for k,v in groups.items()}}
    out.write_text(json.dumps(result,indent=2)+'\n');print(result['counts'])
