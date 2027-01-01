"""Build 112 retained case/fixture continuity preflight; not certification."""
import argparse,hashlib,json
from pathlib import Path
from verify_novaos107_security_continuity import inventory,require,HEX40
REPO=Path(__file__).resolve().parents[1]
RECORD=REPO/"docs/novaos112/certification-staging/build111-required-coverage.json"
PIN="9876c27a79fc32dd5b870db0f86d5cb20a5cfefab736b8f245b550b36befe881"
def digest(raw):return hashlib.sha256(raw).hexdigest()
def canonical(v):return digest(json.dumps(v,sort_keys=True,separators=(",",":")).encode())
def unique(pairs):
    d={}
    for k,v in pairs:
        require(k not in d,"Duplicate JSON key")
        d[k]=v
    return d
def load(raw):return json.loads(raw,object_pairs_hook=unique)
def verify_candidate(plan_raw,source,tree,run,record_raw=None):
    raw=RECORD.read_bytes() if record_raw is None else record_raw
    require(digest(raw)==PIN,"Wrong prior coverage pin")
    r=load(raw);plan=load(plan_raw)
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run>0,"Wrong candidate identity")
    require((plan["source"],plan["tree"],plan["run_id"])==(source,tree,run),"Wrong candidate plan")
    require((plan["product_source"],plan["product_tree"])==(r["product"],r["product_tree"]),"Wrong product source")
    android,jvm,counts=inventory(plan)
    a,j=set(r["new_android"]),set(r["new_jvm"])
    require(len(a)==19 and len(j)==55 and a<=android.keys() and j<=jvm,"Missing exact Build112 additions")
    require(set(r["focused_android"])<=android.keys() and len(r["focused_android"])==134,"Missing focused cases")
    old_a={k:v for k,v in android.items() if k not in a};old_j=jvm-j
    prior=r["prior"]
    require(len(old_a)==prior["android_count"]==1710 and canonical(old_a)==prior["android_fixture_map_sha256"],"Prior Android case or fixture changed")
    require(len(old_j)==prior["jvm_count"]==1291 and canonical(sorted(old_j))==prior["jvm_set_sha256"],"Prior JVM case changed")
    require(len(android)==1729 and len(jvm)==1346 and all(android[k] is None for k in a),"Unexpected exact inventory")
    work=[w for shard in plan["shards"] for w in shard["work"]]
    standalone=set(a)
    for cls in r["standalone_disposable_classes"]:
        standalone.update(c for c in android if c.startswith(cls+"#"))
    for case in standalone:
        hit=[w for w in work if case in w["cases"]]
        require(len(hit)==1 and hit[0]["fixture"] is None and hit[0]["cases"]==hit[0]["selections"]==[case],"Missing separate disposable batch: "+case)
    return {"scope":"coverage-continuity-only-not-certification","source":source,"tree":tree,"run":run,"plan_sha256":digest(plan_raw),"build111_inventory_sha256":PIN,"required_android":1710,"required_jvm":1291,"candidate_android":len(android),"candidate_jvm":len(jvm),"shard_counts":counts,"added_android":19,"added_jvm":55}
def main():
    p=argparse.ArgumentParser()
    p.add_argument("plan",type=Path);p.add_argument("--source",required=True);p.add_argument("--tree",required=True);p.add_argument("--run",type=int,required=True)
    a=p.parse_args()
    print(json.dumps(verify_candidate(a.plan.read_bytes(),a.source,a.tree,a.run),sort_keys=True,indent=2))
if __name__=="__main__":main()
