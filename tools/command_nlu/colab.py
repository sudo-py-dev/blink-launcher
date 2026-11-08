"""Packages a training run for Google Colab: build/colab/blink-training.zip and a notebook.

    python colab.py v12              students v12-a (teacher α1 T3), v12-b (α0.5 T2), v12-c (none)

In Colab (T4 GPU, Run all) the notebook trains the teacher, then the students, and downloads
<version>-results.zip. Put it in build/colab and run:  python colab.py --unpack v12
The test set is never uploaded. Then: export.py, calibrate.py, evaluate.py (see README).
"""
import argparse
import json
import shutil
import zipfile

from common import ROOT, RUNS

OUT = ROOT.parent.parent / 'build' / 'colab'
CODE = ['common.py', 'model.py', 'decisions.py', 'train.py', 'teacher.py', 'control.py', 'conversation.py', 'vocabulary.json',
        'data/train.jsonl', 'data/validation.jsonl', 'data/manifest.json', 'prepare_conversation.py']
STUDENTS = [('a', '--teacher-alpha 1.0 --teacher-temp 3 --seed 1'), ('b', '--teacher-alpha 0.5 --teacher-temp 2 --seed 2'),
            ('c', '--teacher-alpha 0 --seed 3')]


CONTROLLED = [('a', '--controlled --control-weight 0.15 --hard-negative-weight 1.5 --teacher-alpha 0.5 --teacher-temp 2 --seed 13'),
              ('b', '--controlled --control-weight 0.35 --hard-negative-weight 2 --teacher-alpha 0.5 --teacher-temp 2 --seed 14'),
              ('c', '--controlled --control-weight 0.35 --hard-negative-weight 2 --teacher-alpha 0 --seed 15')]


def notebook(version):
    students = CONTROLLED if version == 'v13' else STUDENTS
    teacher_args = ['--controlled', '--epochs', '3'] if version == 'v13' else []
    if version == 'v14':
        teacher_args = ['--conversation', '--chat-weight', '3', '--epochs', '3']
        students = [(label, args + ' --conversation --chat-weight ' + ('1' if label == 'a' else '1.3')) for label, args in STUDENTS]
    def md(t): return {'cell_type': 'markdown', 'metadata': {}, 'source': t}
    def code(t): return {'cell_type': 'code', 'metadata': {}, 'execution_count': None, 'outputs': [], 'source': t}
    names = [f'{version}-{s}' for s, _ in students]
    controls = ('\n\nPrecision-first training: wrong-action and entity-boundary penalties, hard negatives, '
                'correct/confident teacher targets only, and a no-teacher control. Checkpoints and students '
                'are selected by development utility. Calibration later requires >=95% overall/action precision. '
                'The fresh test is excluded; improvement is not guaranteed before evaluation.'
                if version == 'v13' else '')
    if version == 'v14':
        controls = ('\n\nv14 uses the v12 teacher/student recipe with all 31 command and conversation intents: '
                    'greeting, thanks, ask_name and how_are_you are learned labels. It reuses the prepared '
                    'training/validation data plus train-only conversation diversity and command wrappers. The teacher weights rare chats and restores its best joint-development checkpoint; students filter incorrect teacher targets and balance chat with command recall. '
                    'No phrase-matching greeting override is used by the app. Final calibration still requires '
                    '>=95% overall/action precision. The untouched test is excluded.')
    cells = [
        md(f'# Blink voice model {version}: teacher + students\n\n**Runtime → Change runtime type → T4 GPU**, then **Run all** '
           f'(30–40 minutes). Uses Colab’s preinstalled libraries, just like v11. '
           f'Upload `blink-{version}-training.zip` when asked; `{version}-results.zip` downloads at the end.' + controls),
        code("import subprocess, sys\nsubprocess.run(['nvidia-smi', '-L'], check=True)\n"
             "subprocess.run([sys.executable, '-c', \"import torch, transformers, tensorflow as tf; "
             "print('torch', torch.__version__, torch.cuda.is_available(), "
             "'| transformers', transformers.__version__, '| tf', tf.__version__)\"], check=True)"),
        code("from google.colab import files\nimport zipfile\nzipfile.ZipFile(next(iter(files.upload()))).extractall('/content/nlu')"),
        code(f"import os, subprocess, sys\nos.chdir('/content/nlu')\nsubprocess.run([sys.executable, 'teacher.py'] + {teacher_args!r}, check=True)"),
        *[code(f"subprocess.run([sys.executable, 'train.py', '--name', '{version}-{s}'] + {args!r}.split(), check=True)") for s, args in students],
        code("import json, os\nfrom google.colab import files\nos.chdir('/content/nlu')\n"
             "ranked = []\n"
             f"for n in {names!r}:\n"
             "    t = json.load(open(f'runs/{n}/training.json'))\n"
             "    ranked.append((t['averaged_score'] if t['kept'] == 'averaged' else t['best_single_score'], n))\n"
             "    print(n, {k: t.get(k) for k in ['teacher', 'best_epoch', 'best_single_score', 'averaged_score', 'kept']})\n"
             "    print('Development details:', {k: t.get('development', {}).get(k) for k in ['small_talk_macro_recall', 'command_macro_recall', 'accepted_action_precision', 'actions_on_unknown']})\n"
             "print('Provisional choice by development score only (must still pass calibration):', max(ranked)[1])\n"
             f"subprocess.run(['zip', '-qr', '/content/{version}-results.zip', 'teacher/report.json'] + ['runs/' + n for n in {names!r}], check=True)\n"
             f"files.download('/content/{version}-results.zip')"),
    ]
    return {'cells': cells, 'nbformat': 4, 'nbformat_minor': 0,
            'metadata': {'accelerator': 'GPU', 'colab': {'gpuType': 'T4'}, 'kernelspec': {'name': 'python3', 'display_name': 'Python 3'}}}


def pack(version):
    OUT.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT / f'blink-{version}-training.zip', 'w', zipfile.ZIP_DEFLATED) as z:
        for name in CODE:
            z.write(ROOT / name, name)
    shutil.copy2(OUT / f'blink-{version}-training.zip', OUT / 'blink-training.zip')
    (OUT / f'blink-{version}-training.ipynb').write_text(json.dumps(notebook(version), ensure_ascii=False, indent=1))
    print('wrote', OUT / f'blink-{version}-training.zip', 'and', OUT / f'blink-{version}-training.ipynb')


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
