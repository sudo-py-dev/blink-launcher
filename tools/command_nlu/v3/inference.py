"""CPU LiteRT execution and deterministic head/ensemble aggregation."""
import numpy as np
import tensorflow as tf
from common import LENGTH
from decisions import softmax
SHAPES={(9,):'intent',(5,):'risks',(1,):'support',(LENGTH,13):'slots',(6,2,LENGTH):'boundaries'}
def lite(path,x,threads=3):
    engine=tf.lite.Interpreter(model_path=str(path),num_threads=threads);engine.allocate_tensors();input_index=engine.get_input_details()[0]['index'];outputs={k:[] for k in SHAPES.values()}
    for row in x:
        engine.set_tensor(input_index,row[None]);engine.invoke()
        for tensor in engine.get_output_details():
            value=engine.get_tensor(tensor['index']);outputs[SHAPES[tuple(value.shape[1:])]].append(value[0])
    return {k:np.asarray(v) for k,v in outputs.items()}
def aggregate(outputs):return {key:np.mean([o[key] for o in outputs],axis=0) for key in outputs[0]}
