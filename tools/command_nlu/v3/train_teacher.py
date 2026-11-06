"""Fit supervised task/risk/pointer heads on frozen licensed multilingual features."""
import json,time
import numpy as np
import tensorflow as tf
from common import ROOT,read,encode
from training_utils import vocabulary,validation_rows,cached,sampler,loss,float_predict,development_score
from networks import Teacher,save_weights,load_weights
if __name__=='__main__':
    out=ROOT/'teacher-heads';out.mkdir(exist_ok=True)
    if (out/'best.npz').exists():raise SystemExit('Preserve existing teacher heads; create a new version.')
    seed=20261112;tf.random.set_seed(seed);rng=np.random.default_rng(seed)
    vocab=vocabulary();train=read('train');dev,indices=validation_rows();x,y,z,b,r=encode(train,vocab);vx,_,_,_,_=encode(dev,vocab);features,pooled=cached('train');vf,vp=cached('validation')
    model=Teacher(len(vocab)+3)
    old=json.loads((ROOT.parent/'v2/run6/vocabulary.json').read_text())
    # The lexical part is learned; the pretrained contextual representation stays frozen.
    optimizer=tf.keras.optimizers.AdamW(.001,weight_decay=.0001)
    @tf.function
    def step(a,f,p,labels,bio,boundaries,risk):
        with tf.GradientTape() as tape:
            prediction=model(a,f,p,True);objective=loss(prediction,labels,bio,boundaries,risk,a)
        gradient=tape.gradient(objective,model.trainable_variables);gradient,_=tf.clip_by_global_norm(gradient,1.)
        optimizer.apply_gradients(zip(gradient,model.trainable_variables));return objective
    sample=sampler(train,rng);best=-1;best_epoch=0;history=[];start=time.monotonic()
    for epoch in range(14):
        objectives=[]
        for _ in range(150):
            idx=sample(64);a=x[idx].copy();a[(z[idx]>0)&(rng.random(a.shape)<.2)]=1
            objectives.append(float(step(a,np.asarray(features[idx],np.float32),np.asarray(pooled[idx],np.float32),y[idx],z[idx],b[idx],r[idx])))
        prediction=float_predict(model,vx,vf,vp,indices);score,m=development_score(dev,prediction)
        record={'epoch':epoch+1,'loss':float(np.mean(objectives)),'score':score,'development_macro_f1':m['macro_f1'],'development_command_exact':m['whole_command_exact_match'],'known_correct_coverage':m['correct_supported_coverage'],'unknown_rejection':m['unknown_rejection'],'seconds':time.monotonic()-start};history.append(record);print(json.dumps(record),flush=True)
        if score>best+.001:best=score;best_epoch=epoch+1;save_weights(model,out/'best.npz')
        (out/'history.json').write_text(json.dumps(history,indent=2)+'\n')
        if epoch+1-best_epoch>=4:break
    load_weights(model,out/'best.npz');prediction=float_predict(model,vx,vf,vp,indices);_,metrics=development_score(dev,prediction)
    report={'frozen_encoder':True,'task_heads_trained':True,'encoder_source':json.loads((ROOT/'work/teacher/source.json').read_text()),'best_epoch':best_epoch,'seed':seed,'train_examples':len(train),'development_examples':len(dev),'calibration_used_for_checkpoint_selection':False,'test_used':False,'development':metrics,'seconds':time.monotonic()-start}
    (out/'report.json').write_text(json.dumps(report,indent=2)+'\n');print('TEACHER_HEADS_DONE',flush=True)
