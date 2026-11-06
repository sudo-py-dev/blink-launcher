"""Refresh asset accounting after validation calibration; never changes inference knobs."""
import argparse,hashlib,json
from pathlib import Path
ROOT=Path(__file__).parent
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',default='run6');a=p.parse_args();out=ROOT/a.run
    files=['model.tflite','vocabulary.json','config.json']
    assets={f:{'bytes':(out/f).stat().st_size,'sha256':hashlib.sha256((out/f).read_bytes()).hexdigest()} for f in files}
    size=sum(r['bytes'] for r in assets.values());assert size<=10_000_000
    (out/'asset-manifest.json').write_text(json.dumps({'all_model_asset_bytes':size,'assets':assets,'deployment_approved':False},indent=2)+'\n')
    training=json.loads((out/'training.json').read_text());training['assets']=assets;training['all_model_asset_bytes']=size
    training['test_evaluated']=(out/'test-results.json').exists()
    training['techniques'][0]='Square-root frequency sampling by intent/language, with 4x Hebrew and 2x English priority weights in the final stage'
    training['post_calibration']=json.loads((out/'calibration.json').read_text())
    (out/'training.json').write_text(json.dumps(training,indent=2)+'\n');print(size)
