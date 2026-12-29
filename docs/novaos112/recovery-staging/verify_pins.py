"""Read-only byte and exact-inventory verification; never issues certification."""
import hashlib, json, stat, zipfile
from pathlib import Path, PurePosixPath
import sys
ROOT=Path(sys.argv[1])
def require(ok, message):
    if not ok: raise ValueError(message)
def digest(path):
    with path.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def unique(items):
    out={}
    for k,v in items:
        require(k not in out,'Duplicate JSON key')
        out[k]=v
    return out
def js(data): return json.loads(data,object_pairs_hook=unique)
def archive(path, expected, indexed=True):
    require(digest(path)==expected,'Archive hash mismatch: '+path.name)
    with zipfile.ZipFile(path) as z:
        names=[i.filename for i in z.infolist()]
        require(len(names)==len(set(names)),'Duplicate ZIP path')
        require(sum(i.file_size for i in z.infolist()) <= 1024<<20, 'Archive too large')
        for i in z.infolist():
            p=PurePosixPath(i.filename)
            require(p.parts and not p.is_absolute() and '..' not in p.parts and '\\' not in i.filename and
                    i.filename==p.as_posix()+('/' if i.is_dir() else '') and
                    stat.S_IFMT(i.external_attr>>16) in (0,stat.S_IFDIR if i.is_dir() else stat.S_IFREG)
                    and not i.flag_bits&1,'Unsafe ZIP path')
        if indexed:
            r=js(z.read('receipt.json'))
            require(set(r['files'])=={i.filename for i in z.infolist() if not i.is_dir()}-{'receipt.json'},'Partial file index')
            for n,h in r['files'].items():
                with z.open(n) as f: require(hashlib.file_digest(f,'sha256').hexdigest()==h,'File hash mismatch: '+n)
            return r
        return {n: z.read(n) for n in names if not n.endswith('/')}
p=js((ROOT/'pins.json').read_bytes())
r=archive(ROOT/'original.zip',p['original_inputs']['sha256'])
with zipfile.ZipFile(ROOT/'original.zip') as z:
    raw=z.read('plan.json')
    require(hashlib.sha256(raw).hexdigest()==p['plan_sha256'],'Wrong plan digest')
    plan=js(raw)
B=('source','tree','run_id','baseline_sha256','discovery_sha256','app_sha256','instrumentation_sha256','toolchain_sha256')
require(r['decision']=='PASS' and r['attempt']==1 and all(r[k]==plan[k] for k in B),'Bad original prep')
require((plan['source'],plan['tree'],plan['run_id'])==(p['original_source'],p['original_tree'],p['original_run']),'Wrong original')
require(len(plan['shards'])==8 and [x['shard'] for x in plan['shards']]==list(range(1,9)), 'Wrong shard inventory')
all_cases=[c for s in plan['shards'] for w in s['work'] for c in w['cases']]
require(len(set(all_cases))==len(all_cases)==p['expected']['android'],'Wrong Android total')
require(len(set(plan['jvm_cases']))==len(plan['jvm_cases'])==p['expected']['jvm'],'Wrong JVM total')
rows=[]
for x in p['retained']:
    n=x['shard']; a=archive(ROOT/(x['name']+'.zip'),x['sha256'])
    require(a['decision']=='PASS' and a['shard']==n and a['attempt']==x['attempt'] and
            a['plan_sha256']==p['plan_sha256'] and all(a[k]==plan[k] for k in B),'Original receipt binding changed')
    cases=[c for w in plan['shards'][n-1]['work'] for c in w['cases']]
    require(sorted(a['android_cases'])==sorted(cases),'Exact retained case mismatch')
    rows.append({'shard':n,'cases':len(cases),'artifact_id':x['id'],'sha256':x['sha256']})
require([x['shard'] for x in rows]==list(range(1,8)),'Expected seven exact retained pass archives')
recipient=archive(ROOT/(p['recipient']['name']+'.zip'),p['recipient']['sha256'])
require(recipient['decision']=='PASS' and recipient['diagnostic_only'] is True and
        all(recipient[k]==plan[k] for k in ('source','tree','run_id','app_sha256','instrumentation_sha256')),'Recipient proof mismatch')
diag=archive(ROOT/'correction-pass.zip',p['correction']['diagnostic_sha256'],False)
inv=js(diag['android-inventory.json']); case=p['correction']['test']
require(inv['exact'] is True and inv['pass'] is True and inv['expected']==[case] and
        inv['observed']==[{'case':case,'status':'pass'}] and inv['count']==inv['required_count']==1,'Corrected case not passed')
work=plan['shards'][7]['work']; cases=[c for w in work for c in w['cases']]
require(len(cases)==len(set(cases))==p['expected']['recovery_android'] and case in cases and all(w['fixture'] is None for w in work),'Shard 8 inventory changed')
print(json.dumps({'scope':'READ_ONLY_ORIGINAL_BYTE_AND_INVENTORY_VERIFICATION_NOT_CERTIFICATION',
 'original_run':p['original_run'],'plan_sha256':p['plan_sha256'],'retained':rows,
 'retained_android':sum(x['cases'] for x in rows),'recovery_android':len(cases),'jvm':len(plan['jvm_cases']),
 'corrected_case':'PASS','correction_artifact':p['correction']['diagnostic_artifact'],
 'original_app_sha256':plan['app_sha256'],'original_instrumentation_sha256':plan['instrumentation_sha256']},indent=2))
