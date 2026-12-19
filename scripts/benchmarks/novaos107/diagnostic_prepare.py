"""Materialize the exact historical debug artifacts; create a separate diagnostic plan."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
from shard_benchmark import PREPARE_SHA, AGGREGATE_SHA, PLAN_SHA, CERT_SOURCE, CERT_TREE, RUN, require, load_certified_inputs
from hosted_allocation import hosted_layout
from hosted_inputs import extract_indexed_archive
import diagnostic_io as gh

ARTS=((17254678429,"novaos-security-inputs-attempt-1",PREPARE_SHA,"prepare.zip"),
      (17264110465,"novaos-security-aggregate-attempt-2",AGGREGATE_SHA,"aggregate.zip"))
def fetch_inputs(directory):
    run=gh.get(f"/actions/runs/{RUN}")
    require(run["id"]==RUN and run["head_sha"]==CERT_SOURCE and run["conclusion"]=="success"
            and run["run_attempt"]==2 and run["path"]==".github/workflows/novaos-security-shards.yml"
            and run["head_branch"]=="review/novaos-build106-final-recovery-security"
            and run["repository"]["id"]==run["head_repository"]["id"]==1374324372, "Historical run changed")
    catalog=gh.get(f"/actions/runs/{RUN}/artifacts?per_page=100")
    require(catalog["total_count"]==len(catalog["artifacts"]),"Incomplete historical artifact list")
    directory.mkdir(mode=0o700)
    for ident,name,digest,filename in ARTS:
        m=gh.get(f"/actions/artifacts/{ident}")
        rows=[row for row in catalog["artifacts"] if row["id"]==ident]
        require(len(rows)==1 and all(rows[0].get(k)==m.get(k) for k in
                ("id","name","digest","size_in_bytes","created_at","expired","workflow_run")),"Historical list/detail mismatch")
        o=m["workflow_run"]
        require(m["id"]==ident and m["name"]==name and m["expired"] is False and o["id"]==RUN
                and o["head_sha"]==CERT_SOURCE and o["head_branch"]==run["head_branch"]
                and o["repository_id"]==o["head_repository_id"]==1374324372
                and m["digest"]=="sha256:"+digest,"Historical artifact identity differs")
        gh.download(m,directory/filename)

def materialize(directory):
    plan,_,digest=load_certified_inputs(directory/"prepare.zip",directory/"aggregate.zip")
    require(digest==PLAN_SHA,"Wrong certified plan")
    stage=Path("benchmark-inputs")
    extract_indexed_archive(directory/"prepare.zip",PREPARE_SHA,stage)
    layout=hosted_layout(plan)
    plan["shards"]=layout
    plan["historical_plan_sha256"]=digest
    # Keep original plan/receipt bytes intact: diagnostic runtime gets a separate plan,
    # not a historical receipt or a production certification plan.
    (stage/"plan.json").rename(stage/"historical-plan.json")
    (stage/"receipt.json").rename(stage/"historical-receipt.json")
    (stage/"plan.json").write_text(json.dumps(plan,indent=2,sort_keys=True)+"\n")
    sys.path.insert(0,str(Path.cwd()/"scripts"))
    import novaos_security_shard_runtime as runtime
    runtime.verify_input_hashes(stage,plan)
    runtime.materialize_prepare(stage)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("operation",choices=["fetch","materialize","toolchain"])
    p.add_argument("directory",type=Path)
    a=p.parse_args()
    if a.operation=="fetch":fetch_inputs(a.directory)
    elif a.operation=="materialize":materialize(a.directory)
    else:
        sys.path.insert(0,str(Path.cwd()/"scripts"))
        import novaos_security_shard_runtime as runtime
        require(runtime.read_json(runtime.OUT/"toolchain.json")==runtime.toolchain(),"Historical toolchain differs; stop before fixtures")
        print("Exact historical Android 17 toolchain verified")
if __name__=="__main__":main()
