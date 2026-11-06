"""Reproduce the staged curriculum in an isolated directory, without overwriting artifacts.
Usage: python reproduce.py /tmp/blink-reproduction
All training/export is local CPU. No teacher, paid service, or cloud training.
"""
import argparse,subprocess,sys
from pathlib import Path
import corpus,augment_training,script_curriculum,audit_languages
ROOT=Path(__file__).resolve().parent

def run(work,name,extra):
    command=[sys.executable,str(ROOT/'train.py'),'--data-dir',str(work/'data'),'--output',str(work/name),*extra]
    subprocess.run(command,check=True)
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('destination');a=p.parse_args();work=Path(a.destination).resolve()
    if work.exists():raise SystemExit('Choose a new destination to preserve previous results.')
    work.mkdir(parents=True);corpus.generate(work/'data')
    run(work,'stage1',['--length','96','--epochs','18','--steps','150','--stop-after','2'])
    run(work,'stage2',['--initialize',str(work/'stage1/best-weights.npz'),'--epochs','18','--steps','100','--stop-after','10'])
    augment_training.ROOT=work;augment_training.augment()
    run(work,'stage3',['--initialize',str(work/'stage2/best-weights.npz'),'--vocabulary',str(work/'stage2/vocabulary.json'),'--whole-entity-mask','--sampling','sqrt','--peak-lr','.0004','--steps','100','--epochs','16','--stop-after','10'])
    script_curriculum.ROOT=work;script_curriculum.augment()
    run(work,'stage4',['--initialize',str(work/'stage3/best-weights.npz'),'--vocabulary',str(work/'stage3/vocabulary.json'),'--whole-entity-mask','--sampling','sqrt','--peak-lr','.0003','--selection','priority','--steps','100','--epochs','16','--stop-after','8'])
    audit_languages.ROOT=work;audit_languages.audit()
    run(work,'final',['--initialize',str(work/'stage4/best-weights.npz'),'--vocabulary',str(work/'stage4/vocabulary.json'),'--whole-entity-mask','--sampling','sqrt','--peak-lr','.0003','--selection','priority','--hebrew-weight','4','--tokenizer','hebrew-word-v3','--steps','100','--epochs','16'])
    print('Reproduced training only; test evaluation is a separate explicit step.')
