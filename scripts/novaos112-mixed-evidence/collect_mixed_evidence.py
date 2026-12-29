"""Live isolated evidence collector; emits JSON only, requires GitHub actions:read, contents:read, issues:read.
No release key, branch write, workflow mutation, or upload. Run solely in the
exact private repository with an independently reviewed copy of this verifier.
"""
import argparse
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, build_opener, HTTPRedirectHandler
import verify_mixed_evidence as v

REPO='traynor1987/Private-gallery-'
REPO_ID=1374324372
API='https://api.github.com/repos/'+REPO+'/'
OWNER='traynor1987'
ORIGINAL_BRANCH='review/novaos-build112-certified-security-v1'
REC_BRANCH='diagnostic/novaos112-shard8-recovery-v1'
DIAG_BRANCH='review/novaos112-shard8-offline-diagnostic'
NORMAL=52556203433
RECOVERY=52591506689
DIAGNOSTIC=52579371569
JOBS={
  1:(162626986468,1),2:(162659814113,2),3:(162626986459,1),
  4:(162626987528,1),5:(162626986441,1),6:(162626986420,1),7:(162659814124,2)
}
class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl):return None
OPENER=build_opener(NoRedirect)
def req(cond,why):v.req(cond,why)
def api_request(token,path):
    req(not path.startswith('/') and '://' not in path,'invalid API path')
    return Request(API+path,headers={'Authorization':'Bearer '+token,'Accept':'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28','User-Agent':'novaos112-mixed-evidence-review'})
def bounded(response,limit):
    data=response.read(limit+1)
    req(len(data)<=limit,'response bound exceeded')
    return data
def get(token,path,**query):
    if query:path+='?'+urlencode(query)
    try:
        with OPENER.open(api_request(token,path),timeout=90) as f:
            return v.js(bounded(f,32<<20))
    except (HTTPError,URLError) as exc:
        raise ValueError('GitHub read failed: '+path.split('?')[0]) from None
def download(token,path,limit):
    """Follow one HTTPS signed redirect without forwarding bearer credentials."""
    try:
        try:
            f=OPENER.open(api_request(token,path),timeout=90)
        except HTTPError as e:
            req(e.code in (301,302,303,307,308),'GitHub download not redirected or failed: '+path)
            target=e.headers.get('Location','');u=urlsplit(target)
            req(u.scheme=='https' and u.hostname and not u.username and not u.password,'unsafe signed download redirect')
            e.close()
            f=OPENER.open(Request(target,headers={'User-Agent':'novaos112-mixed-evidence-review'}),timeout=180)
        with f:return bounded(f,limit)
    except (HTTPError,URLError) as exc:
        raise ValueError('GitHub download failed: '+path) from None
def pages(token,path,key):
    rows=[];total=None
    for i in range(1,11):
        data=get(token,path,per_page=100,page=i)
        if total is None:total=data['total_count']
        req(type(total) is int and 0<=total<=1000 and total==data['total_count'],'unstable page inventory')
        batch=data[key]; req(isinstance(batch,list) and len(batch)==min(100,total-len(rows)),'incomplete page')
        rows.extend(batch)
        if len(rows)==total:
            req(len({x['id'] for x in rows})==len(rows),'duplicate IDs')
            return rows
    raise ValueError('pagination limit')
def owner(record):return (record or {}).get('login')==OWNER and (record or {}).get('id')==16270479
def timestamp(value):return datetime.fromisoformat(value.replace('Z','+00:00'))
def workflow_run(token,id,source,tree,branch,path,workflow,attempt,conclusion):
    r=get(token,f'actions/runs/{id}')
    req(r['id']==id and r['head_sha']==source and r['head_commit']['tree_id']==tree and r['head_branch']==branch and r['event']=='push' and r['path'] in (path,path+'@refs/heads/'+branch) and r['workflow_id']==workflow and r['run_attempt']==attempt and r['status']=='completed' and r['conclusion']==conclusion,'exact run identity or status mismatch')
    req(all(r[k]['id']==REPO_ID and r[k]['full_name']==REPO for k in ('repository','head_repository')) and all(owner(r.get(k)) for k in ('actor','triggering_actor')),'wrong repository or owner')
    w=get(token,f'actions/workflows/{workflow}');req(w['id']==workflow and w['path']==path and w['state']=='active','workflow registration changed')
    return r
def run_attempt(token,r,n,conclusion):
    a=get(token,f"actions/runs/{r['id']}/attempts/{n}")
    req(a['id']==r['id'] and a['run_attempt']==n and a['head_sha']==r['head_sha'] and a['head_commit']['tree_id']==r['head_commit']['tree_id'] and a['head_branch']==r['head_branch'] and a['workflow_id']==r['workflow_id'] and a['status']=='completed' and a['conclusion']==conclusion,'run attempt mismatch')
    return a
def check_job_identity(job,r,attempt):
    req(job['run_id']==r['id'] and job['run_attempt']==attempt and job['head_sha']==r['head_sha'] and job['head_branch']==r['head_branch'] and job['status']=='completed','job/run/attempt/source mismatch')
def attempt_jobs(token,r,attempt):
    rows=pages(token,f"actions/runs/{r['id']}/attempts/{attempt}/jobs",'jobs')
    for j in rows:check_job_identity(j,r,attempt)
    req(len({j['name'] for j in rows})==len(rows),'job name duplicate')
    return {j['id']:j for j in rows}
def exact_job(token,rows,r,attempt,id,name,conclusion,steps):
    req(id in rows,'historic job missing from attempt listing')
    j=get(token,f'actions/jobs/{id}')
    check_job_identity(j,r,attempt)
    req(j['name']==name and j['conclusion']==conclusion and rows[id]['name']==name and rows[id]['conclusion']==conclusion,'job status or name mismatch')
    observed={s['name']:s['conclusion'] for s in j['steps']}
    req(len(observed)==len(j['steps']) and all(observed.get(n)==c for n,c in steps.items()),'required job step mismatch')
    return j
def verify_upload_group(job,log,upload,p,size,run_id):
    """Use Build107's exact named, pinned action-group delimitation."""
    steps=[s for s in job['steps'] if s['name']==upload]
    req(len(steps)==1 and steps[0]['status']=='completed' and steps[0]['conclusion']=='success','missing exact successful upload step')
    start=timestamp(steps[0]['started_at']);end=timestamp(steps[0]['completed_at'])
    req(timestamp(job['started_at'])<=start<=end<=timestamp(job['completed_at']),'upload window outside job')
    rows=[(timestamp(stamp),m) for stamp,m in re.findall(r'(?m)(?:^|\t)(\d{4}-\d\d-\d\dT[\d:.]+Z) ([^\r\n]+)',log)]
    boundaries=[i for i,(_,m) in enumerate(rows) if m.startswith('##[group]Run ') or m=='Post job cleanup.']
    matching=[]
    for pos,i in enumerate(boundaries):
        if rows[i][1]!='##[group]Run actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02':continue
        stop=boundaries[pos+1] if pos+1<len(boundaries) else len(rows)
        group=rows[i:stop];headers=[j for j,(_,m) in enumerate(group) if m=='##[endgroup]']
        req(bool(headers),'missing upload action header terminator')
        if [m for _,m in group[:headers[0]] if m.startswith('  name: ')]==['  name: '+p['name']]:matching.append(group)
    req(len(matching)==1,'missing or duplicate exact named upload action')
    group=matching[0];prefixes=('SHA256 digest of uploaded artifact zip is ','Artifact download URL: ',f"Artifact {p['name']} has been successfully uploaded!")
    expected=[f"SHA256 digest of uploaded artifact zip is {p['sha256']}",f"Artifact {p['name']} has been successfully uploaded! Final size is {size} bytes. Artifact ID is {p['id']}",f"Artifact download URL: https://github.com/{REPO}/actions/runs/{run_id}/artifacts/{p['id']}"]
    witnesses=[(stamp,m) for stamp,m in group if m.startswith(prefixes)]
    observed=[m for _,m in witnesses]
    req(observed==expected and all([m for _,m in rows].count(x)==1 for x in expected) and all(start<=stamp.replace(microsecond=0)<=end for stamp,_ in [group[0],*witnesses]),'missing exact bounded upload witness')
    return observed
def witness(token,r,j,catalog,p,upload,dest):
    rows=[x for x in catalog if x['name']==p['name']];req(len(rows)==1,'missing/competing artifact name')
    row=get(token,f"actions/artifacts/{p['id']}")
    keys=('id','name','digest','expired','size_in_bytes','created_at','workflow_run')
    req(all(row.get(k)==rows[0].get(k) for k in keys),'catalog metadata disagrees with artifact')
    req(row['id']==p['id'] and row['name']==p['name'] and row['expired'] is False and row['digest']=='sha256:'+p['sha256'] and 0<row['size_in_bytes']<=320<<20,'artifact identity, size or expiration')
    req(all(row['workflow_run'].get(k)==value for k,value in {'id':r['id'],'repository_id':REPO_ID,'head_repository_id':REPO_ID,'head_branch':r['head_branch'],'head_sha':r['head_sha']}.items()),'artifact origin mismatch')
    step=[s for s in j['steps'] if s['name']==upload];req(len(step)==1 and step[0]['conclusion']=='success','upload missing')
    start=timestamp(step[0]['started_at']);end=timestamp(step[0]['completed_at'])
    req(timestamp(r['created_at'])<=timestamp(j['started_at'])<=start<=end<=timestamp(j['completed_at']) and timestamp(j['started_at'])<=timestamp(row['created_at'])<=timestamp(j['completed_at']),'artifact creation outside owning upload step')
    log=download(token,f"actions/jobs/{j['id']}/logs",64<<20).decode('utf-8')
    observed=verify_upload_group(j,log,upload,p,row['size_in_bytes'],r['id'])
    data=download(token,f"actions/artifacts/{p['id']}/zip",row['size_in_bytes'])
    req(len(data)==row['size_in_bytes'] and v.sha(data)==p['sha256'],'artifact bytes mismatch')
    with dest.open('xb') as f:f.write(data)
    return {'run_id':r['id'],'attempt':j['run_attempt'],'job_id':j['id'],'artifact_id':p['id'],'archive_sha256':v.sha(data),'upload_step':upload,'upload_log_witness_sha256':v.sha('\n'.join(observed).encode()),'size_bytes':len(data)}
def compact_job(j):
    return {'id':j['id'],'name':j['name'],'conclusion':j['conclusion'],'run_attempt':j['run_attempt'],'steps':[{'name':s['name'],'conclusion':s['conclusion']} for s in j['steps']]}
def compact_artifact(a):return {k:a[k] for k in ('id','name','digest','expired','workflow_run')}
def compare(token,base,head):
    c=get(token,f'compare/{base}...{head}')
    req(c['base_commit']['sha']==base and c['merge_base_commit']['sha']==base and c['status']=='ahead' and c['behind_by']==0 and len(c['files'])<300,'comparison ancestry/truncation')
    return {'base':base,'head':head,'ahead_by':c['ahead_by'],'behind_by':c['behind_by'],'files':[{k:f[k] for k in ('filename','status','additions','deletions','changes')} for f in c['files']]}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--pins',type=Path,default=Path(__file__).with_name('original-pins.json'));p.add_argument('--receipt',type=Path,required=True);args=p.parse_args()
    req(os.environ.get('GITHUB_REPOSITORY')==REPO,'not exact repository')
    token=os.environ.get('GH_TOKEN') or os.environ.get('GITHUB_TOKEN');req(bool(token),'missing read-only GitHub token')
    req(v.fsha(args.pins)=='0e3f6119048ba30abd9eab9064730c86bf0e080d6f0251c630181f75645a151a','pin file digest')
    pins=v.js(args.pins.read_bytes())
    n=workflow_run(token,NORMAL,v.SOURCE,v.TREE,ORIGINAL_BRANCH,'.github/workflows/novaos-security-shards.yml',447771784,2,'failure')
    r=workflow_run(token,RECOVERY,v.REC_SOURCE,v.REC_TREE,REC_BRANCH,'.github/workflows/novaos112-shard8-recovery.yml',473363462,1,'success')
    d=workflow_run(token,DIAGNOSTIC,pins['correction']['diagnostic_source'],'0f1352cd9b29cf02e41ebd1049cf206d87fa5047',DIAG_BRANCH,'.github/workflows/novaos112-shard8-selector-diagnostic.yml',473323575,1,'success')
    attempts=[run_attempt(token,n,1,'failure'),run_attempt(token,n,2,'failure'),run_attempt(token,r,1,'success'),run_attempt(token,d,1,'success')]
    j1,j2,jr,jd=[attempt_jobs(token,o,a) for o,a in ((n,1),(n,2),(r,1),(d,1))]
    success=lambda *names:{name:'success' for name in names}
    preparation=exact_job(token,j1,n,1,162611189521,'Prepare shared Android 17 security inputs','success',success('Verify the exact Build 112 protected scope','Run host security gates','Verify retained exact Build 112 case and fixture inventory','Retain shared security inputs'))
    recipient=exact_job(token,j1,n,1,162622876903,'Focused authenticated APK recipient diagnostic','success',success('Verify shared security inputs','Verify focused recipient execution','Retain recipient diagnostic proof'))
    shards=[]
    for shard,(jobid,attempt) in JOBS.items():
        shards.append(exact_job(token,j1 if attempt==1 else j2,n,attempt,jobid,f'Android 17 security shard {shard}','success',success('Verify shared security inputs','Run Android security shard','Remove disposable security fixtures','Verify shard results','Retain shard evidence')))
    failsteps={'Run Android security shard':'failure','Verify shard results':'skipped','Retain shard evidence':'skipped','Retain failed shard diagnostics':'success'}
    failed1=exact_job(token,j1,n,1,162626986538,'Android 17 security shard 8','failure',failsteps)
    failed2=exact_job(token,j2,n,2,162659814379,'Android 17 security shard 8','failure',failsteps)
    aggregate=exact_job(token,j2,n,2,162686169162,'Aggregate Android 17 security shards','failure',{'Authenticate and aggregate security evidence':'failure','Retain aggregate evidence':'skipped'})
    aggregate1=[exact_job(token,j1,n,1,162652607552,'Aggregate Android 17 security shards','failure',{'Authenticate and aggregate security evidence':'failure','Retain aggregate evidence':'skipped'})]
    failed_other=[exact_job(token,j1,n,1,jid,f'Android 17 security shard {shard}','failure',failsteps) for shard,jid in ((2,162626986427),(7,162626986363))]
    diagnostic=exact_job(token,jd,d,1,162691954628,'focused','success',success('Bind exact development source (not release certification)','Require exact synthetic Android test inventory','Retain sanitized diagnostic metadata','Clean runner-local package and debug signer'))
    # The workflow uses a named job; the displayed name is required exactly.
    recovery=exact_job(token,jr,r,1,162733991164,'Recover exact 230 Android 17 shard 8 cases (not certification)','success',success('Authenticate original seven, original inputs and exact correction','Prepare the exact Android 17 toolchain','Reuse exact approved producer artifact only','Compile corrected normal debug test pair and verify exact package payload','Run exact recovered Android security shard 8','Remove disposable security fixtures','Verify exact recovered shard 8 results','Retain distinct recovered shard 8 evidence','Dispose of runner-local debug signer and private inputs'))
    for rows in (jr,jd):req(len(rows)==1,'unexpected isolated job inventory')
    catalogs=[pages(token,f"actions/runs/{x['id']}/artifacts",'artifacts') for x in (n,r,d)]
    nc,rc,dc=catalogs;req(len(rc)==len(dc)==1 and not any('aggregate' in a['name'] for a in nc),'unexpected aggregate or isolated artifacts')
    corr=pins['correction'];diagpin={'id':corr['diagnostic_artifact'],'sha256':corr['diagnostic_sha256'],'name':'novaos112-shard8-selector-diagnostic-metadata'}
    recpin={'id':v.REC_ID,'sha256':v.REC_SHA,'name':'novaos112-shard8-recovery-evidence-attempt-1'}
    with TemporaryDirectory(prefix='nova112-mixed-evidence-') as work:
        root=Path(work);proof=[]
        for rr,j,cat,pin,up,fn in [(n,preparation,nc,pins['original_inputs'],'Retain shared security inputs','original.zip'),(n,recipient,nc,pins['recipient'],'Retain recipient diagnostic proof',pins['recipient']['name']+'.zip'),*[(n,j,nc,pin,'Retain shard evidence',pin['name']+'.zip') for j,pin in zip(shards,pins['retained'],strict=True)],(d,diagnostic,dc,diagpin,'Retain sanitized diagnostic metadata','correction-pass.zip'),(r,recovery,rc,recpin,'Retain distinct recovered shard 8 evidence','recovery.zip')]:
            proof.append(witness(token,rr,j,cat,pin,up,root/fn))
        comps=[compare(token,v.SOURCE,v.CORRECTION),compare(token,v.CORRECTION,v.REC_SOURCE)]
        anchor=get(token,'issues/comments/8197751134')
        req(anchor['id']==8197751134 and owner(anchor['user']) and anchor['issue_url']==API+'issues/152' and 'Production approval remains blocked' in anchor['body'],'owner review comment identity or block missing')
        meta={'normal_run':n,'recovery_run':r,'diagnostic_run':d,'normal_jobs':[compact_job(j) for j in {j['name']:j for j in [*j1.values(),*j2.values(),*shards,failed2,aggregate]}.values()],'recovery_jobs':[compact_job(recovery)],'normal_artifacts':[compact_artifact(a) for a in nc],'recovery_artifacts':[compact_artifact(a) for a in rc],'diagnostic_artifacts':[compact_artifact(a) for a in dc],'historical_jobs':[{**compact_job(j),'error':False} for j in (preparation,recipient,*shards,diagnostic,recovery,failed1)],'comparisons':comps,'issue_comment':{'id':anchor['id'],'user':{'login':anchor['user']['login']},'body':anchor['body'],'url':anchor['html_url']}}
        # Recheck immutable live state after all downloads, before receipt.
        for old,cat in zip((n,r,d),catalogs,strict=True):
            req(get(token,f"actions/runs/{old['id']}")==old,'run mutated during evidence review')
            req(pages(token,f"actions/runs/{old['id']}/artifacts",'artifacts')==cat,'artifact catalog mutated during evidence review')
        for old in (preparation,recipient,*shards,diagnostic,recovery,failed1,failed2,aggregate,*aggregate1,*failed_other):
            req(get(token,f"actions/jobs/{old['id']}")==old,'job metadata changed during evidence review')
        req(get(token,'issues/comments/8197751134')==anchor,'owner comment changed during review')
        metadata=root/'metadata.json';metadata.write_text(json.dumps(meta,sort_keys=True),encoding='utf-8')
        v.BASE=root;v.REC=root/'recovery.zip';v.METADATA=metadata;v.PINS=args.pins
        result=v.audit()
        result['live_read_only_proof']={'repo':REPO,'repository_id':REPO_ID,'run_attempts':[{'run_id':a['id'],'attempt':a['run_attempt'],'conclusion':a['conclusion'],'head_sha':a['head_sha']} for a in attempts], 'original_aggregate_attempt1_job':aggregate1[0]['id'],'original_aggregate_attempt1_conclusion':'failure','artifacts':proof,'issue_anchor_live_fetched':True,'original_other_failed_attempt1_jobs':[{'id':j['id'],'name':j['name'],'conclusion':j['conclusion']} for j in failed_other]}
        result['limitations'][0]='Live read-only GitHub API review independently verified exact repository, owner, workflow, attempts, job upload witnesses and pinned archive bytes; this is not an active release-control gate.'
        args.receipt.parent.mkdir(parents=True,exist_ok=True)
        with args.receipt.open('x',encoding='utf-8') as out:json.dump(result,out,indent=2,sort_keys=True);out.write('\n')
if __name__=='__main__':
    try:main()
    except Exception as e:
        # Do not emit raw requests, token-bearing URLs, or log content.
        print('Mixed evidence review failed: '+(str(e) if isinstance(e,ValueError) else type(e).__name__),file=sys.stderr);sys.exit(1)
