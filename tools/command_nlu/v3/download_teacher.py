"""Download a pinned, public MIT-declared multilingual encoder. No user data uploaded."""
import argparse,hashlib,json,time,urllib.request
from pathlib import Path
MODEL='intfloat/multilingual-e5-small'
FILES=['config.json','model.safetensors','tokenizer.json','tokenizer_config.json','special_tokens_map.json','sentencepiece.bpe.model','README.md']
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--revision');a=p.parse_args();out=Path(__file__).parent/'work/teacher';out.mkdir(parents=True,exist_ok=True)
    with urllib.request.urlopen('https://huggingface.co/api/models/'+MODEL,timeout=60) as r:info=json.load(r)
    revision=a.revision or info['sha'];assert info.get('cardData',{}).get('license')=='mit', 'Recheck upstream model license'
    available={item['rfilename'] for item in info['siblings']};manifest={'model':MODEL,'revision':revision,'declared_license':'MIT','downloaded_files':{}}
    for name in FILES:
        if name not in available:continue
        path=out/name
        if not path.exists():
            for attempt in range(3):
                try:
                    with urllib.request.urlopen(f'https://huggingface.co/{MODEL}/resolve/{revision}/{name}',timeout=60) as response, (out/(name+'.part')).open('wb') as target:
                        size=0
                        while True:
                            block=response.read(2**20)
                            if not block:break
                            target.write(block);size+=len(block)
                            if size%(50*2**20)==0:print(name,size,'bytes',flush=True)
                    (out/(name+'.part')).rename(path);break
                except Exception:
                    if attempt==2:raise
                    time.sleep(1)
        manifest['downloaded_files'][name]={'bytes':path.stat().st_size,'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
        print('downloaded',name,path.stat().st_size,flush=True)
    (out/'source.json').write_text(json.dumps(manifest,indent=2)+'\n');print('TEACHER_READY',revision,flush=True)
