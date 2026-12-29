"""Offline, read-only review of fixed mixed-origin Build 112 evidence.
Not an active release gate, production signature, or ordinary aggregate receipt.
"""
import argparse, hashlib, json, re, stat, sys, zipfile
from pathlib import Path, PurePosixPath
from xml.etree import ElementTree as ET
HERE=Path(__file__).resolve().parent
BASE=REC=METADATA=PINS=None
REC_ID=18178007953
REC_SHA='2622f9fdd5ed1bb26986ff99b6cb550917bcfa800880c3dbdc0abce9ace7c7ba'
SOURCE='75add727673a17ea3704eabe88094828d80b9a87'
TREE='b6b56a5447adafb6283f224015bb5e8a58a984a3'
REC_SOURCE='ebf13b7835d474bd04850643b352a7b6e1cfebf2'
REC_TREE='c73172b19edcd0a5a036369f535efcb61bdad7d4'
CORRECTION='e47a1f00901f1d2a614adba7b4ea0ed80f534255'
PLAN_SHA='d0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921'
BINDINGS=('source','tree','run_id','baseline_sha256','discovery_sha256','app_sha256','instrumentation_sha256','toolchain_sha256')
OUT='app/build/full99/'
def req(condition,message):
    if not condition: raise ValueError(message)
def sha(data): return hashlib.sha256(data).hexdigest()
def fsha(path):
    with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def unique(xs):
    result={}
    for k,v in xs:
        req(k not in result,'duplicate JSON key: '+k);result[k]=v
    return result
def js(data):return json.loads(data,object_pairs_hook=unique)
def opened(path, digest, indexed=True):
    req(fsha(path)==digest,'archive hash: '+path.name)
    z=zipfile.ZipFile(path); names=z.namelist()
    req(len(names)==len(set(names)) and sum(i.file_size for i in z.infolist())<=1024<<20,'unsafe archive size/duplicates')
    for i in z.infolist():
        p=PurePosixPath(i.filename)
        req(p.parts and not p.is_absolute() and '..' not in p.parts and '\\' not in i.filename and i.filename==p.as_posix()+('/' if i.is_dir() else '') and stat.S_IFMT(i.external_attr>>16) in (0,stat.S_IFDIR if i.is_dir() else stat.S_IFREG) and not i.flag_bits&1,'unsafe archive entry '+i.filename)
    if not indexed:return z
    r=js(z.read('receipt.json'))
    req(set(r['files'])=={i.filename for i in z.infolist() if not i.is_dir()}-{'receipt.json'},'incomplete file inventory')
    for n,h in r['files'].items():
        with z.open(n) as f:req(hashlib.file_digest(f,'sha256').hexdigest()==h,'file digest '+n)
    return z,r
def exact(actual,expect,what):
    req(len(actual)==len(set(actual)) and len(expect)==len(set(expect)) and set(actual)==set(expect),f'{what}: missing {set(expect)-set(actual)}; extra {set(actual)-set(expect)}')
def cases(z,prefix=''):
    result=[]
    for n in z.namelist():
        if n.startswith(prefix) and n.endswith('.xml'):
            root=ET.fromstring(z.read(n))
            for t in root.iter('testcase'):
                req(not any(c.tag in ('failure','error','skipped') for c in t),'nonpass test '+n)
                result.append(t.attrib['classname']+'#'+t.attrib['name'])
    return result
def work_cases(shard): return [c for w in shard['work'] for c in w['cases']]
def passfile(z,n):
    b=z.read(n).decode();req('OK (1 test)' in b and 'FAILURES!!!' not in b,'nonpass text '+n)
    return b
def process_cases(z,missing):
    home='app/build/home2-evidence/'
    lr=dict(line.split('=',1) for line in z.read(home+'launcher-process-70/receipt.txt').decode().splitlines())
    req(lr['source']==SOURCE and lr['api']=='37' and lr['result']=='PASS' and lr['old_pid'].isdigit() and lr['new_pid'].isdigit() and lr['old_pid']!=lr['new_pid'],'launcher process receipt')
    for phase in ('seed','verify'):passfile(z,home+'launcher-process-70/'+phase+'.txt')
    for phase in ('process-seed','process-verify','camera-process-seed','camera-process-verify'):passfile(z,'app/build/acceptance-diagnostics/hidden-browser-preflight/'+phase+'.txt')
    root=home+'backup-restart62/'
    receipt=js(z.read(root+'receipt.json')); req(receipt['source']==SOURCE,'backup source')
    phases={f'{owner}-{boundary}' for owner in ('primary','hidden') for boundary in ('committed','uncommitted','staging','verified')}
    exact([p['name'] for p in receipt['phases']],sorted(phases),'backup phases')
    for p in receipt['phases']:
        req(p['kill_exit']==0 and p['absent_after_kill'] is True and p['old_pid']>0,'backup process termination')
        b=z.read(root+p['name']+'-prepare.txt').decode()
        ready=js(re.search(r'INSTRUMENTATION_STATUS: nova62_ready=(\{[^\n]+\})',b).group(1))
        owner,boundary=p['name'].split('-',1)
        req(ready=={'token':receipt['token'],'owner':owner,'boundary':boundary,'pid':p['old_pid']},'backup ready binding')
        req('verifyRecoveryInNewProcess' in passfile(z,root+p['name']+'-verify.txt'),'backup new process')
    expected=['uk.co.traynor.privategallery.core.backup.BackupProcessRestartTest#'+x for x in ('verifyRecoveryInNewProcess','prepareBoundaryAndAwaitHostTermination')]+['uk.co.traynor.privategallery.launcher.LauncherProcess70Test#'+x for x in ('seedConfiguredLauncher','verifyConfiguredLauncherAfterProcessDeath')]
    exact(missing,expected,'dedicated process cases')
    return expected
def sms_cases(z,missing):
    methods=('prepareAndroidRoleRequest','previewHoldsAndroidRoleAndSendPermission','selectPreviewInAndroidRoleChooser','roleLossRestoresFallbackAndRetiresPreviewComponents')
    for method in methods:
        req('test='+method in passfile(z,OUT+'sms-role/'+method+'.txt'),'SMS role method mismatch')
    req(z.read(OUT+'sms-role/hand-back.txt').strip()==b'com.google.android.apps.messaging','SMS role handback')
    expected=['uk.co.traynor.privategallery.core.messaging.NativeMessagingRoleAndroidTest#'+x for x in methods]
    exact(missing,expected,'dedicated SMS cases')
    return expected
def jobs_ok(job,steps):
    req(job['conclusion']=='success','job not successful')
    steps_ok(job,steps)
def steps_ok(job,steps):
    if 'conclusion' in job:req(job['conclusion']=='success','job not successful')
    observed={s['name']:s['conclusion'] for s in job['steps']}
    req(all(observed.get(s)=='success' for s in steps),'required job step missing')
def live():
    d=js(METADATA.read_bytes())
    req((d['normal_run']['id'],d['normal_run']['status'],d['normal_run']['conclusion'])==(52556203433,'completed','failure'),'normal run not frozen failure')
    req((d['recovery_run']['id'],d['recovery_run']['status'],d['recovery_run']['conclusion'])==(52591506689,'completed','success'),'recovery run not completed success')
    jobs={j['id']:j for j in d['normal_jobs']}
    req(jobs[162686169162]['conclusion']=='failure' and jobs[162659814379]['conclusion']=='failure','normal failure not preserved')
    req({s['name']:s['conclusion'] for s in jobs[162686169162]['steps']}['Retain aggregate evidence']=='skipped','ordinary aggregate unexpectedly retained')
    for shard in range(1,8):
        found=[j for j in jobs.values() if j['name']==f'Android 17 security shard {shard}']
        req(len(found)==1,'wrong shard job inventory')
        jobs_ok(found[0],['Verify shared security inputs','Run Android security shard','Remove disposable security fixtures','Verify shard results','Retain shard evidence'])
    req(len(d['recovery_jobs'])==1 and d['recovery_jobs'][0]['id']==162733991164,'unexpected recovery job')
    jobs_ok(d['recovery_jobs'][0],['Authenticate original seven, original inputs and exact correction','Prepare the exact Android 17 toolchain','Reuse exact approved producer artifact only','Compile corrected normal debug test pair and verify exact package payload','Run exact recovered Android security shard 8','Remove disposable security fixtures','Verify exact recovered shard 8 results','Retain distinct recovered shard 8 evidence','Dispose of runner-local debug signer and private inputs'])
    req(len(d['recovery_artifacts'])==1,'ambiguous recovery artifacts')
    a=d['recovery_artifacts'][0];req(a['id']==REC_ID and a['digest']=='sha256:'+REC_SHA and a['expired'] is False,'recovery artifact pin mismatch')
    if 'issue_comment' in d:
        c=d['issue_comment'];req(c['id']==8197751134 and c['user']['login']=='traynor1987' and 'Production approval remains blocked' in c['body'],'review comment not verified')
    else:
        req(d.get('owner_review_anchor')=={'id':8197751134,'owner':'traynor1987','origin':'previous authenticated connector review','live_fetched':False},'historic review anchor not pinned')
    a,b=d['comparisons'];req((a['base'],a['head'],a['ahead_by'],a['behind_by'])==(SOURCE,CORRECTION,1,0),'correction ancestry')
    req(len(a['files'])==1 and a['files'][0]['filename']=='app/src/androidTest/java/uk/co/traynor/privategallery/launcher/RemoteMessageWizard108UiTest.kt' and a['files'][0]['changes']==3,'correction not isolated')
    req((b['base'],b['head'],b['ahead_by'],b['behind_by'])==(CORRECTION,REC_SOURCE,3,0) and all(f['filename'].startswith(('.github/workflows/','docs/novaos112/recovery-staging/','scripts/')) for f in b['files']),'recovery source not infrastructure-only')
    return d
def audit():
    d=live(); pins=js(PINS.read_bytes())
    req(fsha(PINS)=='0e3f6119048ba30abd9eab9064730c86bf0e080d6f0251c630181f75645a151a','frozen pin record digest')
    exact_jobs={x['id']:x for x in d['historical_jobs']}
    failed={j['id']:j for j in d['normal_jobs']}
    req(all({s['name']:s['conclusion'] for s in j['steps']}.get('Run Android security shard')=='failure' and {s['name']:s['conclusion'] for s in j['steps']}.get('Retain shard evidence')=='skipped' for j in [exact_jobs[162626986538],failed[162659814379]]),'original shard8 attempts not failed')
    for jid,steps in [(162611189521,['Verify the exact Build 112 protected scope','Run host security gates','Verify retained exact Build 112 case and fixture inventory','Retain shared security inputs']),(162622876903,['Verify shared security inputs','Verify focused recipient execution','Retain recipient diagnostic proof']),(162691954628,['Bind exact development source (not release certification)','Require exact synthetic Android test inventory','Retain sanitized diagnostic metadata','Clean runner-local package and debug signer'])]:
        job=exact_jobs[jid];req(not job.get('error'),'exact job query failed');steps_ok(job,steps)
    req(d['diagnostic_run']['id']==52579371569 and d['diagnostic_run']['conclusion']=='success' and len(d['diagnostic_artifacts'])==1,'diagnostic run mismatch')
    da=d['diagnostic_artifacts'][0]; req(da['id']==pins['correction']['diagnostic_artifact'] and da['digest']=='sha256:'+pins['correction']['diagnostic_sha256'] and da['expired'] is False and da['workflow_run']['head_sha']==pins['correction']['diagnostic_source'],'diagnostic artifact mismatch')
    req((pins['original_source'],pins['original_tree'],pins['original_run'],pins['original_attempt'],pins['plan_sha256'])==(SOURCE,TREE,52556203433,2,PLAN_SHA),'original pins incorrect')
    catalog={a['id']:a for a in d['normal_artifacts']}
    for p in [pins['original_inputs'],pins['recipient'],*pins['retained']]:
        a=catalog[p['id']];req(a['name']==p['name'] and a['digest']=='sha256:'+p['sha256'] and a['expired'] is False and a['workflow_run']['id']==52556203433 and a['workflow_run']['head_sha']==SOURCE and a['workflow_run']['repository_id']==a['workflow_run']['head_repository_id']==1374324372,'artifact catalog mismatch')
    original,r=opened(BASE/'original.zip',pins['original_inputs']['sha256'])
    pb=original.read('plan.json');req(sha(pb)==PLAN_SHA,'plan bytes');plan=js(pb)
    req(r['decision']=='PASS' and r['attempt']==1 and all(r[k]==plan[k] for k in BINDINGS),'original inputs receipt')
    req((plan['source'],plan['tree'],plan['run_id'])==(SOURCE,TREE,52556203433),'original plan provenance')
    req([s['shard'] for s in plan['shards']]==list(range(1,9)),'shard plan IDs')
    expected=[c for s in plan['shards'] for c in work_cases(s)]
    req(len(expected)==len(set(expected))==1729,'Android inventory count')
    jvm=cases(original,'app/build/test-results/testDebugUnitTest/');exact(jvm,plan['jvm_cases'],'original JVM');req(len(jvm)==1346,'JVM count')
    row=[];all_android=[]
    for p in pins['retained']:
        n=p['shard'];z,sr=opened(BASE/(p['name']+'.zip'),p['sha256'])
        req(sr['decision']=='PASS' and sr['shard']==n and sr['attempt']==p['attempt'] and sr['plan_sha256']==PLAN_SHA and all(sr[k]==plan[k] for k in BINDINGS),'retained provenance')
        expect=work_cases(plan['shards'][n-1]); exact(sr['android_cases'],expect,'retained receipt cases')
        actual=cases(z);missing=sorted(set(expect)-set(actual))
        if n==3:actual+=process_cases(z,missing)
        elif n==4:actual+=sms_cases(z,missing)
        exact(actual,expect,'retained evidence cases')
        for k in ('runtime-exit-status.txt','fixture-cleanup-status.txt'):req(z.read(OUT+k).strip()==b'0','retained exit')
        req(js(z.read(OUT+'toolchain-proof.json'))=={'sha256':plan['toolchain_sha256'],'decision':'PASS'},'retained toolchain')
        row.append({**p,'android_cases':len(actual),'file_manifest_count':len(sr['files']),'case_set_sha256':sha('\n'.join(sorted(actual)).encode())});all_android+=actual;z.close()
    req(len(all_android)==1499,'seven retained count')
    recipient,rc=opened(BASE/(pins['recipient']['name']+'.zip'),pins['recipient']['sha256']); req(rc['decision']=='PASS' and rc['diagnostic_only'] is True and all(rc[k]==plan[k] for k in ('source','tree','run_id','app_sha256','instrumentation_sha256')),'recipient receipt binding'); exact(cases(recipient),rc['cases'],'recipient report inventory'); recipient.close()
    diag=opened(BASE/'correction-pass.zip',pins['correction']['diagnostic_sha256'],False); inv=js(diag.read('android-inventory.json')); test=pins['correction']['test'];req(inv['exact'] is True and inv['pass'] is True and inv['expected']==[test] and inv['observed']==[{'case':test,'status':'pass'}] and inv['count']==inv['required_count']==1,'correction diagnostic report');diag.close()
    rec,rr=opened(REC,REC_SHA);req(rr['scope']=='SHARD8_RECOVERY_PASS_NOT_CERTIFICATION' and rr['decision']=='PASS' and len(rr['files'])==360,'recovery scope/manifest')
    execution={'source':REC_SOURCE,'tree':REC_TREE,'branch':'diagnostic/novaos112-shard8-recovery-v1','run_id':52591506689,'attempt':1}
    req(rr['execution']==execution and rr['original_plan_sha256']==PLAN_SHA,'recovery receipt provenance')
    ad=rec.read('admission.json');rp=rec.read('plan.json');req(sha(ad)==rr['original_admission_sha256'] and sha(rp)==rr['execution_plan_sha256'],'recovery plan/admission binding');ad=js(ad);rp=js(rp)
    req(ad['execution']==execution and ad['original_run']==52556203433 and ad['original_attempt']==2 and ad['plan_sha256']==PLAN_SHA,'recovery original admission linkage')
    req(ad['original_inputs']['id']==pins['original_inputs']['id'] and ad['original_inputs']['sha256']==pins['original_inputs']['sha256'],'recovery original input linkage')
    for a,p in zip(ad['retained'],row,strict=True):
        req(all(a[k]==p[k] for k in ('shard','id','sha256','attempt')) and a['cases']==p['android_cases'],'retained link to recovery')
        job=exact_jobs[a['job_id']];req(not job.get('error'),'exact retained job unavailable');steps_ok(job,['Verify shared security inputs','Run Android security shard','Remove disposable security fixtures','Verify shard results','Retain shard evidence'])
        p['job_id']=a['job_id'];p['job_attempt']=a['attempt'];p['job_steps_verified']=True
    req(ad['original_inputs']['job_id']==162611189521 and ad['original_inputs']['attempt']==1 and ad['recipient']['job_id']==162622876903 and ad['recipient']['attempt']==1 and ad['diagnostic']['job_id']==162691954628,'original exact job binding')
    req(rp['execution']==execution and rp['source']==REC_SOURCE and rp['tree']==REC_TREE and rp['correction_source']==CORRECTION and rp['original_plan_sha256']==PLAN_SHA and rp['toolchain_sha256']==plan['toolchain_sha256'],'recovery execution plan provenance')
    req(rp['shards']==plan['shards'],'recovery changed frozen planned work')
    for n,k in [('payload-equivalence.json','equivalence_sha256'),('compiled-classes-proof.json','class_proof_sha256'),('producer-reuse.json','producer_receipt_sha256')]:req(sha(rec.read(n))==rp[k],n+' binding')
    eq=js(rec.read('payload-equivalence.json')); cls=js(rec.read('compiled-classes-proof.json'));req(eq['app_members']==985 and eq['changed_test_dex']==['classes13.dex'] and eq['original_app_sha256']==plan['app_sha256'] and eq['original_test_sha256']==plan['instrumentation_sha256'] and eq['recovery_app_sha256']==rr['app_sha256']==rp['app_sha256'] and eq['recovery_test_sha256']==rr['instrumentation_sha256']==rp['instrumentation_sha256'] and eq['original_debug_cert_sha256']!=eq['recovery_debug_cert_sha256'] and eq['original_app_sha256']!=eq['recovery_app_sha256'] and eq['original_test_sha256']!=eq['recovery_test_sha256'],'distinct debug payload proof')
    req(cls['original_count']==cls['recovery_count']==1428 and len(cls['changed'])==4 and all(re.search(r'/RemoteMessageWizard108UiTest(?:\$[^/]+)?\.class$',x['path']) and x['original_sha256']!=x['recovery_sha256'] for x in cls['changed']),'test class equivalence scope')
    discovery=js(rec.read('discovery-proof.json')); req(discovery['android_cases']==1729 and discovery['execution']==execution and sha(rec.read('discovery.txt'))==discovery['discovery_sha256'] and discovery['plan_sha256']==rr['execution_plan_sha256'],'discovery proof')
    recovered=cases(rec,OUT+'broad-results/');expect8=work_cases(plan['shards'][7]);exact(recovered,expect8,'recovered XML exact inventory'); exact(rr['android_cases'],expect8,'recovered receipt exact inventory')
    req(len(recovered)==230 and pins['correction']['test'] in recovered,'recovered cases')
    batches=[n for n in rec.namelist() if n.startswith(OUT+'broad-results/') and n.endswith('.xml')]
    req(len(batches)==7,'recovery XML batch count')
    for i,w in enumerate(plan['shards'][7]['work'],1):
        req(len(w['selections'])==1 and w['fixture'] is None,'unexpected shard 8 work')
        prefix=OUT+f'broad-results/batch-{i}/';exact(cases(rec,prefix),w['cases'],'recovery per-batch cases')
        for n in ('gradle-status.txt','test-result-exit-code.txt'):req(rec.read(prefix+n).strip()==b'0','recovery batch exit')
    for n in ('runtime-exit-status.txt','fixture-cleanup-status.txt'):req(rec.read(OUT+n).strip()==b'0','recovery runtime exit')
    req(js(rec.read(OUT+'toolchain-proof.json'))=={'sha256':plan['toolchain_sha256'],'decision':'PASS'},'recovery runtime toolchain')
    exact(all_android+recovered,expected,'eight shard mixed inventory')
    rec.close();original.close()
    return {'schema':1,'scope':'BUILD112_MIXED_ORIGIN_EVIDENCE_REVIEW_NOT_NORMAL_CERTIFICATION','decision':'PASS_EVIDENCE_ONLY','production_authorization':False,'normal_aggregate_pass':False,'normal_aggregate_artifact':None,'normal':{'source':SOURCE,'tree':TREE,'run':52556203433,'latest_attempt':2,'conclusion':'failure','aggregate_job':162686169162,'aggregate_conclusion':'failure','original_failed_shard8_job':162659814379,'original_failed_shard8_attempts':[{'attempt':1,'job_id':162626986538,'conclusion':'failure','diagnostics_artifact_id':18163268826},{'attempt':2,'job_id':162659814379,'conclusion':'failure','diagnostics_artifact_id':18167362182}],'product_and_scope':{k:plan[k] for k in ('product_source','product_tree','scope_sha256','toolchain_sha256','model_admission_sha256','model_package_receipt_sha256','required_inventory_sha256','build111_inventory_sha256','qualification_pin_sha256','runtime_aar_sha256','baseline_sha256','discovery_sha256','app_sha256','instrumentation_sha256')},'input_job':162611189521,'input_attempt':1,'recipient':ad['recipient'],'plan_sha256':PLAN_SHA,'input_artifact':pins['original_inputs'],'retained':row},'correction':pins['correction'],'recovery':{'execution':execution,'receipt_scope':rr['scope'],'execution_plan_scope':rp['scope'],'original_evidence_scope':ad['scope'],'job':162733991164,'artifact_id':REC_ID,'artifact_sha256':REC_SHA,'execution_plan_sha256':rr['execution_plan_sha256'],'original_admission_sha256':rr['original_admission_sha256'],'file_manifest_count':360,'xml_batches':7,'case_set_sha256':sha('\n'.join(sorted(recovered)).encode()),'app_and_test_payload_proof':eq,'compiled_test_class_proof':cls,'producer_reuse':js(zipfile.ZipFile(REC).read('producer-reuse.json'))},'inventory':{'retained_android':1499,'recovered_android':230,'unique_android':1729,'unique_jvm':1346,'android_case_set_sha256':sha('\n'.join(sorted(expected)).encode()),'jvm_case_set_sha256':sha('\n'.join(sorted(jvm)).encode())},'metadata_snapshot_sha256':fsha(METADATA),'original_pins_sha256':fsha(PINS),'review_comment_id':8197751134,'limitations':['Offline review of pinned archives and captured connector metadata, not a reusable live-authentication gate.','Recovery payload/class equivalence evidence was measured in CI; corrected APKs were intentionally not retained.','Original normal workflow remains failed. A formal downstream admission control and separate original-key protected upgrade rehearsal must be approved before production.']}
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archives',type=Path,required=True)
    parser.add_argument('--recovery',type=Path,required=True)
    parser.add_argument('--metadata',type=Path,required=True)
    parser.add_argument('--pins',type=Path,default=HERE/'original-pins.json')
    args=parser.parse_args();BASE,REC,METADATA,PINS=args.archives,args.recovery,args.metadata,args.pins
    print(json.dumps(audit(),indent=2,sort_keys=True))
