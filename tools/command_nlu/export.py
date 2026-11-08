"""Makes the app's model file from trained weights: loads runs/<name>/best.npz into the model and
exports runs/<name>/model.tflite with this machine's TensorFlow (2.16.1, the version every shipped
model used). Weights trained on Colab (newer TensorFlow) come back through here; Colab's own
export, if any, is kept as model-colab.tflite."""
import argparse
import json
import shutil

from common import RUNS, vocabulary
from model import Student, load, export

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('name', help='the run folder under runs/')
    out = RUNS / parser.parse_args().name
    if (out / 'model.tflite').exists() and not (out / 'model-colab.tflite').exists():
        shutil.move(out / 'model.tflite', out / 'model-colab.tflite')
    model = Student(max(vocabulary().values()) + 1)
    load(model, out / 'best.npz')
    print('EXPORTED', json.dumps(export(model, out / 'model.tflite')))
