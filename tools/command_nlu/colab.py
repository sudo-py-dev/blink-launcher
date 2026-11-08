"""Packages a training run for Google Colab: build/colab/blink-training.zip and a notebook.

    python colab.py v12              students v12-a (teacher α1 T3), v12-b (α0.5 T2), v12-c (none)

In Colab (T4 GPU, Run all) the notebook trains the teacher, then the students, and downloads
<version>-results.zip. Put it in build/colab and run:  python colab.py --unpack v12
The test set is never uploaded. Then: export.py, calibrate.py, evaluate.py (see README).
"""
import argparse
import json
import zipfile

from common import ROOT, RUNS

OUT = ROOT.parent.parent / 'build' / 'colab'
CODE = ['common.py', 'model.py', 'decisions.py', 'train.py', 'teacher.py', 'vocabulary.json',
        'data/train.jsonl', 'data/validation.jsonl', 'data/manifest.json']
STUDENTS = [('a', '--teacher-alpha 1.0 --teacher-temp 3 --seed 1'), ('b', '--teacher-alpha 0.5 --teacher-temp 2 --seed 2'),
            ('c', '--teacher-alpha 0 --seed 3')]
QUIET = "2>&1 | grep -v 'W0000\\|I0000\\|cpu_feature\\|Allocation\\|UserWarning\\|warnings.warn'"


def notebook(version):
    def md(t): return {'cell_type': 'markdown', 'metadata': {}, 'source': t}
    def code(t): return {'cell_type': 'code', 'metadata': {}, 'execution_count': None, 'outputs': [], 'source': t}
    names = [f'{version}-{s}' for s, _ in STUDENTS]
    cells = [
        md(f'# Blink voice model {version}: teacher + students\n\n**Runtime → Change runtime type → T4 GPU**, then **Run all** '
           f'(30–40 minutes). Upload `blink-training.zip` when asked; `{version}-results.zip` downloads at the end.'),
        code("!nvidia-smi -L || echo 'No GPU: Runtime > Change runtime type > T4 GPU'"),
        code("from google.colab import files\nimport zipfile\nzipfile.ZipFile(next(iter(files.upload()))).extractall('/content/nlu')"),
        code(f'%cd /content/nlu\n!python teacher.py {QUIET}'),
        *[code(f'%cd /content/nlu\n!python train.py --name {version}-{s} {args} {QUIET}') for s, args in STUDENTS],
        code("import json, os\nfrom google.colab import files\nos.chdir('/content/nlu')\n"
             f"for n in {names!r}:\n"
             "    t = json.load(open(f'runs/{n}/training.json'))\n"
             "    print(n, {k: t.get(k) for k in ['teacher', 'best_epoch', 'best_single_score', 'averaged_score', 'kept']})\n"
             f"os.system('zip -qr /content/{version}-results.zip teacher/report.json ' + ' '.join('runs/' + n for n in {names!r}))\n"
             f"files.download('/content/{version}-results.zip')"),
    ]
    return {'cells': cells, 'nbformat': 4, 'nbformat_minor': 0,
            'metadata': {'accelerator': 'GPU', 'colab': {'gpuType': 'T4'}, 'kernelspec': {'name': 'python3', 'display_name': 'Python 3'}}}


def pack(version):
    OUT.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT / 'blink-training.zip', 'w', zipfile.ZIP_DEFLATED) as z:
        for name in CODE:
            z.write(ROOT / name, name)
    (OUT / f'blink-{version}-training.ipynb').write_text(json.dumps(notebook(version), ensure_ascii=False, indent=1))
    print('wrote', OUT / 'blink-training.zip', 'and', OUT / f'blink-{version}-training.ipynb')


def unpack(version):
    with zipfile.ZipFile(OUT / f'{version}-results.zip') as z:
        for member in z.namelist():
            if not (member.startswith('runs/') or member == 'teacher/report.json') or '..' in member:
                raise SystemExit(f'Unexpected file in results: {member}')
        z.extractall(ROOT)
    for run in sorted(RUNS.glob(f'{version}-*')):
        t = json.loads((run / 'training.json').read_text())
        print(run.name, {k: t.get(k) for k in ['teacher', 'best_epoch', 'best_single_score', 'averaged_score', 'kept']})


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('version')
    parser.add_argument('--unpack', action='store_true')
    a = parser.parse_args()
    unpack(a.version) if a.unpack else pack(a.version)
