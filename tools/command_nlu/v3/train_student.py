"""Task/feature distillation + R-Drop + EMA + outlier exposure; development-only selection."""
import argparse,json,time
import numpy as np
import tensorflow as tf
from common import ROOT,read,encode,LENGTH
from networks import Student,Teacher,initialise_core,save_weights,load_weights,export
from training_utils import vocabulary,validation_rows,cached,sampler,loss,float_predict,development_score

def kl(a,b):
    p=tf.nn.softmax(a);return tf.reduce_sum(p*(tf.nn.log_softmax(a)-tf.nn.log_softmax(b)),-1)
def bernoulli_kl(a,b):return kl(tf.stack([a,tf.zeros_like(a)],-1),tf.stack([b,tf.zeros_like(b)],-1))
if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--seed',type=int,default=20261112);parser.add_argument('--name',default='student-a');parser.add_argument('--epochs',type=int,default=12);parser.add_argument('--steps',type=int,default=100);parser.add_argument('--initial-student');parser.add_argument('--learning-rate',type=float,default=.0003);a=parser.parse_args()
    assert (ROOT/'teacher-heads/report.json').exists(),'Fit/evaluate teacher heads first'
    out=ROOT/a.name;out.mkdir(exist_ok=True)
    if (out/'best.npz').exists():raise SystemExit('Preserve previous weights; choose a new output name.')
    tf.random.set_seed(a.seed);rng=np.random.default_rng(a.seed);vocab=vocabulary();training=read('train');dev,indices=validation_rows();x,y,z,b,r=encode(training,vocab);vx,_,_,_,_=encode(dev,vocab);features,pooled=cached('train')
    teacher=Teacher(len(vocab)+3);load_weights(teacher,ROOT/'teacher-heads/best.npz')
    model=Student(len(vocab)+3);initialise_core(model,ROOT.parent/'v2/run6')
    if a.initial_student:load_weights(model,ROOT/a.initial_student/'best.npz')
    project=tf.Variable(tf.eye(128))
    variables=list(model.trainable_variables)+[project]
    from train import Schedule
    optimizer=tf.keras.optimizers.AdamW(Schedule(a.epochs*a.steps,a.learning_rate),weight_decay=.0001)
    ema=[tf.Variable(v.numpy(),trainable=False) for v in model.trainable_variables];steps=tf.Variable(0.,trainable=False)
    @tf.function
    def step(tokens,original,feat,pool,labels,bio,bounds,risk):
        target={k:tf.stop_gradient(v) for k,v in teacher(original,feat,pool,False,True).items()}
        duplicate=lambda v:tf.concat([v,v],0)
        with tf.GradientTape() as tape:
            output=model(duplicate(tokens),True,True);size=tf.shape(tokens)[0]
            first={k:v[:size] for k,v in output.items()};second={k:v[size:] for k,v in output.items()}
            supervised=loss(output,duplicate(labels),duplicate(bio),duplicate(bounds),duplicate(risk),duplicate(tokens))
            # R-Drop consistency across two independently dropped versions of the same input.
            agreement=tf.reduce_mean((kl(first['intent'],second['intent'])+kl(second['intent'],first['intent']))/2)
            agreement+=.25*tf.reduce_mean(bernoulli_kl(first['risks'],second['risks'])+bernoulli_kl(second['risks'],first['risks']))
            agreement+=.1*tf.reduce_mean(kl(first['boundaries'],second['boundaries'])+kl(second['boundaries'],first['boundaries']))
            # Distill labels only where the supervised teacher is correct.
            correct=tf.cast(tf.argmax(target['intent'],-1,output_type=tf.int32)==labels,tf.float32)
            transfer=tf.reduce_sum(kl(target['intent']/2.,first['intent']/2.)*correct)*4/tf.maximum(tf.reduce_sum(correct),1.)
            teacher_correct=tf.cast(tf.argmax(target['boundaries'],-1,output_type=tf.int32)==bounds,tf.float32)
            pointer_transfer=tf.reduce_sum(kl(target['boundaries']/2.,first['boundaries']/2.)*teacher_correct)*4/tf.maximum(tf.reduce_sum(teacher_correct),1.)
            # Task-trained contextual token features transfer multilingual encoder knowledge.
            mask=tf.cast(tokens>0,tf.float32)
            student_features=tf.math.l2_normalize(first['features']@project,-1);teacher_features=tf.math.l2_normalize(target['features'],-1)
            feature_loss=tf.reduce_sum((1-tf.reduce_sum(student_features*teacher_features,-1))*mask)/tf.reduce_sum(mask)
            objective=supervised+.2*agreement+.35*transfer+.1*pointer_transfer+.04*feature_loss
        gradient=tape.gradient(objective,variables);gradient,_=tf.clip_by_global_norm(gradient,1.);optimizer.apply_gradients(zip(gradient,variables));steps.assign_add(1.)
        decay=tf.minimum(.995,(steps+1)/(steps+10))
        for average,variable in zip(ema,model.trainable_variables):average.assign(decay*average+(1-decay)*variable)
        return objective
    sample=sampler(training,rng);history=[];best=-1;best_epoch=0;start=time.monotonic()
    for epoch in range(a.epochs):
        objectives=[]
        for _ in range(a.steps):
            idx=sample(32);original=x[idx];masked=original.copy()
            # Mask entire entities, preserving prefix boundaries and all original offsets.
            for row in range(len(idx)):
                for start_token in np.flatnonzero((z[idx[row]]>0)&(z[idx[row]]%2==1)):
                    if rng.random()<.35:
                        end=start_token+1
                        while end<LENGTH and z[idx[row],end]==z[idx[row],start_token]+1:end+=1
                        masked[row,start_token:end]=1
            objectives.append(float(step(masked,original,np.asarray(features[idx],np.float32),np.asarray(pooled[idx],np.float32),y[idx],z[idx],b[idx],r[idx])))
        current=[v.numpy() for v in model.trainable_variables]
        for v,average in zip(model.trainable_variables,ema):v.assign(average)
        prediction=float_predict(model,vx);score,m=development_score(dev,prediction)
        record={'epoch':epoch+1,'loss':float(np.mean(objectives)),'score':score,'development_macro_f1':m['macro_f1'],'development_command_exact':m['whole_command_exact_match'],'known_correct_coverage':m['correct_supported_coverage'],'unknown_rejection':m['unknown_rejection'],'accepted_command_precision':m['accepted_command_precision'],'seconds':time.monotonic()-start};history.append(record);print(json.dumps(record),flush=True)
        if score>best+.001:best=score;best_epoch=epoch+1;save_weights(model,out/'best.npz')
        for v,value in zip(model.trainable_variables,current):v.assign(value)
        (out/'history.json').write_text(json.dumps(history,indent=2)+'\n')
        if epoch+1-best_epoch>=4:break
    load_weights(model,out/'best.npz');report=export(model,out/'model.tflite')
    (out/'training.json').write_text(json.dumps({'seed':a.seed,'arguments':vars(a),'best_epoch':best_epoch,'epochs_run':len(history),'steps_per_epoch':a.steps,'training_examples':len(training),'seconds':time.monotonic()-start,'export':report,'teacher':'../teacher-heads/report.json','methods':['frozen multilingual E5 task/feature distillation','R-Drop symmetric KL consistency','EMA checkpointing','outlier exposure','independent risk and supportedness heads','joint span pointer/BIO supervision','entity masking','AdamW cosine warmup, gradient clipping'],'development_only_selection':True,'calibration_used':False,'test_used':False,'deployment_approved':False},indent=2)+'\n');print('STUDENT_TRAINING_DONE',a.name,flush=True)
