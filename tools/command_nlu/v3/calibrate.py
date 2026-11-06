"""Selective prediction on a disjoint calibration fold; no test-based tuning.
Wilson bounds are descriptive conservative selection criteria, not a distribution-
free guarantee after policy selection or under real-world distribution shift.
"""
import hashlib,json
import numpy as np
from common import ROOT,encode
from training_utils import vocabulary,validation_rows
from inference import lite,aggregate
from decisions import softmax,proposals,measure,wilson_upper
# Beta operating point chosen 2026-11-06 on the calibration fold, model first with the
# fixed-grammar parser as fallback (see tools/command_nlu/v3/README-beta.md). It does NOT
# meet the gate above; the app shows the feature as beta and keeps tap-to-confirm for people.
BETA={'model':'student-a.tflite','temperature':1.5,'quality_threshold':.6,'risk_limit':.5,'support_min':.5,'risk_veto':True,'veto_risks':['negation','cancellation','multi_action'],'parser_fallback':True}
if __name__=='__main__':
    output=ROOT/'bundle';output.mkdir(exist_ok=True)
    if (ROOT/'evaluation.json').exists():raise SystemExit('Refusing calibration after frozen test exposure.')
    vocab=vocabulary();rows,indices=validation_rows('calibration');x,y,_,_,_=encode(rows,vocab);names=['student-a']
    if (ROOT/'student-b/model.tflite').exists():names.append('student-b')
    raw={name:lite(ROOT/name/'model.tflite',x) for name in names};candidates=[];reports=[]
    for selected in [[name] for name in names]+([names] if len(names)>1 else []):
        out=aggregate([raw[name] for name in selected]);temperature=float(min(np.linspace(.6,2.5,20),key=lambda t:float(-np.log(softmax(out['intent'],t)[np.arange(len(y)),y]+1e-12).mean())))
        decisions=proposals(rows,out,temperature)
        scores=np.array([r['score'] for r in decisions]);thresholds=np.unique(np.r_[0,np.quantile(scores,np.linspace(0,1,151)),1.01])
        for risk_limit in [.3,.5,.7,1.]:
            for threshold in thresholds:
                m=measure(rows,decisions,float(threshold),risk_limit,.5)
                wrong=m['accepted_wrong_command_count'];accepted=m['accepted_count'];unknown=m['false_action_proposal_count'];nunknown=m['unknown_count']
                error_upper=wilson_upper(wrong,accepted);unknown_upper=wilson_upper(unknown,nunknown)
                row={'models':selected,'temperature':temperature,'threshold':float(threshold),'risk_limit':risk_limit,'support_min':.5,'accepted_error_wilson_upper':error_upper,'unknown_acceptance_wilson_upper':unknown_upper,'metrics':m}
                if accepted>=80 and error_upper<=.05 and unknown_upper<=.01:candidates.append(row)
        reports.append({'models':selected,'temperature':temperature,'raw_structured':measure(rows,decisions)})
    usable=bool(candidates)
    if usable:selected=max(candidates,key=lambda r:(r['metrics']['correct_supported_coverage'],-r['unknown_acceptance_wilson_upper']))
    else:
        selected={'models':[names[0]],'temperature':reports[0]['temperature'],'threshold':1.01,'risk_limit':.5,'support_min':.5,'metrics':measure(rows,proposals(rows,raw[names[0]],reports[0]['temperature']),1.01,.5,.5)}
    config={'version':3,'max_length':64,'max_input_utf16':4096,'models':[n+'.tflite' for n in selected['models']],'temperature':selected['temperature'],'quality_threshold':selected['threshold'],'risk_limit':selected['risk_limit'],'support_min':selected['support_min'],'intents':__import__('common').INTENTS,'entity_kinds':__import__('common').KINDS,'risk_labels':__import__('common').RISKS,'tokenizer':'hebrew-word-v3','pad_id':0,'unknown_id':1,'cls_id':2,'calibration_criteria_met':usable,'beta_policy':BETA,'deployment_approved':False,'execution_enabled':False,'calibration_note':'Wilson upper endpoint z=1.96 on the held-out calibration fold; not a real-world safety guarantee.'}
    (output/'config.json').write_text(json.dumps(config,ensure_ascii=False,indent=2)+'\n')
    report={'calibration_examples':len(rows),'fold_sha256':hashlib.sha256((ROOT/'data/validation-partition.json').read_bytes()).hexdigest(),'criteria':{'accepted_command_error_wilson_upper_max':.05,'unknown_acceptance_wilson_upper_max':.01,'min_accepted_examples':80},'feasible_policy_count':len(candidates),'criteria_met':usable,'selected':selected,'candidate_diagnostics':reports,'test_used':False}
    (ROOT/'calibration.json').write_text(json.dumps(report,indent=2)+'\n')
    import shutil
    for name in selected['models']:shutil.copy2(ROOT/name/'model.tflite',output/(name+'.tflite'))
    shutil.copy2(ROOT/'vocabulary.json',output/'vocabulary.json');shutil.copy2(ROOT/'MASSIVE-LICENSE.txt',output/'MASSIVE-LICENSE.txt')
    print(json.dumps({'feasible':len(candidates),'criteria_met':usable,'models':selected['models'],'metrics':selected['metrics']},indent=2))
