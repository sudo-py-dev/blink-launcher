"""Makes the app's model file from weights trained elsewhere (e.g. Colab with a newer TensorFlow):
loads student-v11/best.npz into the same architecture and exports it with this machine's
TensorFlow (2.16.1, the version every shipped model used). Colab's own export is kept beside it."""
import json
import shutil

from common import ROOT
from model import Student, load, export

if __name__ == '__main__':
    out = ROOT / 'student-v11'
    if (out / 'model.tflite').exists() and not (out / 'model-colab.tflite').exists():
        shutil.move(out / 'model.tflite', out / 'model-colab.tflite')
    vocab = json.loads((ROOT / 'vocabulary.json').read_text())
    model = Student(max(vocab.values()) + 1)
    load(model, out / 'best.npz')
    report = export(model, out / 'model.tflite')
    print('EXPORTED', json.dumps(report))
