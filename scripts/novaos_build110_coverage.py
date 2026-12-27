"""Exact Build109 case/fixture continuity and 30 Build110 additions; not certification."""
import argparse
import hashlib
import json
from pathlib import Path
from verify_novaos107_security_continuity import inventory, require, HEX40

REPO=Path(__file__).resolve().parents[1]
RECORD=REPO/"docs/novaos110/certification-staging/build109-required-coverage.json"
PIN="7219c6c3ec4f24d5a6454ece2ce64eec85a16b1650b9c7ea373211dadf5e69bd"
def digest(raw):
    return hashlib.sha256(raw).hexdigest()
def canonical(value):
    return digest(json.dumps(value,sort_keys=True,separators=(",",":")).encode())
def unique(pairs):
    d={}
    for k,v in pairs:
        require(k not in d,"Duplicate JSON key")
        d[k]=v
    return d
def load(raw):
    return json.loads(raw,object_pairs_hook=unique)
def verify_candidate(plan_raw, source, tree, run, record_raw=None):
    raw=RECORD.read_bytes() if record_raw is None else record_raw
    require(digest(raw)==PIN,"Wrong prior coverage pin")
    r=load(raw)
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run>0,"Wrong candidate identity")
    plan=load(plan_raw)
    require((plan["source"],plan["tree"],plan["run_id"])==(source,tree,run),"Wrong candidate plan identity")
    require((plan["product_source"],plan["product_tree"])==(r["product"],r["product_tree"]),"Wrong frozen product")
    android,jvm,counts=inventory(plan)
    new_a,new_j=set(r["new_android"]),set(r["new_jvm"])
    require(len(new_a)==11 and len(new_j)==19 and new_a<=android.keys() and new_j<=jvm,"Missing new cases")
    require(set(r["focused_android"])<=android.keys(),"Missing focused cases")
    old_a={k:v for k,v in android.items() if k not in new_a}
    old_j=jvm-new_j
    old=r["prior"]
    require(len(old_a)==old["android_count"]==1668 and canonical(old_a)==old["android_fixture_map_sha256"],"Prior Android case or fixture changed")
    require(len(old_j)==old["jvm_count"]==1241 and canonical(sorted(old_j))==old["jvm_set_sha256"],"Prior JVM case changed")
    require(all(android[k] is None for k in new_a),"New case in unrelated dedicated fixture")
    for cls in r["standalone_disposable_classes"]:
        work=[w for shard in plan["shards"] for w in shard["work"] if any(c.startswith(cls+"#") for c in w["cases"])]
        require(len(work)==1 and work[0]["fixture"] is None and len(work[0]["cases"])==1 and work[0]["cases"][0].startswith(cls+"#") and work[0]["selections"] in ([cls],work[0]["cases"]),"New state-changing fixture must have standalone exact selection")
    return {"scope":"coverage-continuity-only-not-certification","source":source,"tree":tree,"run":run,"plan_sha256":digest(plan_raw),"build109_inventory_sha256":PIN,"required_android":1668,"required_jvm":1241,"candidate_android":len(android),"candidate_jvm":len(jvm),"shard_counts":counts,"added_android":11,"added_jvm":19}
def main():
    p=argparse.ArgumentParser()
    p.add_argument("plan",type=Path)
    p.add_argument("--source",required=True)
    p.add_argument("--tree",required=True)
    p.add_argument("--run",required=True,type=int)
    a=p.parse_args()
    print(json.dumps(verify_candidate(a.plan.read_bytes(),a.source,a.tree,a.run),sort_keys=True,indent=2))
if __name__=="__main__":main()
