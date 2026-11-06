"""Desktop diagnostics only. TensorFlow host RSS is NOT Android LiteRT RSS."""
import time
START=time.perf_counter()
import json
import platform
import resource
from pathlib import Path
import numpy as np
import tensorflow as tf
from dataset import tokens
ROOT=Path(__file__).parent/'experiment'
vocab=json.loads((ROOT/'vocabulary.json').read_text())
interpreter=tf.lite.Interpreter(model_path=str(ROOT/'pilot.tflite'),num_threads=2)
interpreter.allocate_tensors();index=interpreter.get_input_details()[0]['index']

def encode(text):
    ts=tokens(text)
    if len(ts)>64:raise ValueError('overflow')
    return np.array([[vocab.get(w,1) for w,_,_ in ts]+[0]*(64-len(ts))],np.int32)

texts=['open Amber Notes','שלח הודעה למירה ארז בטלגרם','please call מירה ארז']
a=encode(texts[0]);interpreter.set_tensor(index,a);interpreter.invoke()
cold=(time.perf_counter()-START)*1000
inference=[];tokenization=[]
for i in range(230):
    start=time.perf_counter_ns();a=encode(texts[i%3]);middle=time.perf_counter_ns()
    interpreter.set_tensor(index,a);interpreter.invoke();end=time.perf_counter_ns()
    if i>=30:
        tokenization.append((middle-start)/1e6);inference.append((end-middle)/1e6)
report={'device':'development host; '+platform.machine(), 'platform':platform.platform(),
        'threads':2,'samples':200,'warmup':30,
        'tokenization_p95_ms':float(np.percentile(tokenization,95)),
        'inference_p95_ms':float(np.percentile(inference,95)),
        'cold_import_allocate_first_inference_ms':cold,
        'process_peak_rss_bytes':resource.getrusage(resource.RUSAGE_SELF).ru_maxrss*1024,
        'int8_tensor_count':sum(d['dtype']==np.int8 for d in interpreter.get_tensor_details()),
        'phone_measurement':False,'apk_runtime_overhead_bytes':None,
        'caveat':'Python TensorFlow process peak RSS includes imports; not mobile interpreter arena memory or Android peak RAM.'}
(ROOT/'desktop-benchmark.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
