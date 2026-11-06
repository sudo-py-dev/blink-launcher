"""Host diagnostics, deliberately separate from unverified Android figures."""
import time
START=time.perf_counter()
import argparse,hashlib,json,platform,resource
from pathlib import Path
import numpy as np
import tensorflow as tf
from train import ROOT,encode
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',default='run6');a=p.parse_args();out=ROOT/a.run
    vocab=json.loads((out/'vocabulary.json').read_text())
    import corpus
    corpus.TOKENIZER=json.loads((out/'config.json').read_text()).get('tokenizer_version','character-v2')
    engine=tf.lite.Interpreter(model_path=str(out/'model.tflite'),num_threads=3);engine.allocate_tensors();idx=engine.get_input_details()[0]['index']
    texts=['open Amber Notes','פתח את יומן ענבר','открой заметки','ouvre le calendrier','打开笔记','please call נגה צפצפה']
    def tokenise(text):return encode([{'text':text,'intent':'unknown','spans':[]}],vocab)[0]
    engine.set_tensor(idx,tokenise(texts[0]));engine.invoke();cold=(time.perf_counter()-START)*1000
    token_ms=[];inference_ms=[]
    for i in range(230):
        before=time.perf_counter_ns();x=tokenise(texts[i%len(texts)]);middle=time.perf_counter_ns()
        engine.set_tensor(idx,x);engine.invoke();after=time.perf_counter_ns()
        if i>=30:token_ms.append((middle-before)/1e6);inference_ms.append((after-middle)/1e6)
    cpu=next((line.split(':',1)[1].strip() for line in Path('/proc/cpuinfo').read_text().splitlines() if line.startswith('model name')),platform.machine())
    report={'host_cpu':cpu,'platform':platform.platform(),'threads':3,'warmup':30,'samples':200,
            'tokenization_p95_ms':float(np.percentile(token_ms,95)),'inference_p95_ms':float(np.percentile(inference_ms,95)),
            'cold_python_import_allocate_first_inference_ms':cold,
            'host_python_process_peak_rss_bytes':resource.getrusage(resource.RUSAGE_SELF).ru_maxrss*1024,
            'phone_latency_ms':None,'phone_peak_ram_bytes':None,'runtime_apk_overhead_bytes':None,
            'warning':'Desktop Python/TensorFlow measurements are not Android LiteRT measurements.'}
    (out/'desktop-benchmark.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
