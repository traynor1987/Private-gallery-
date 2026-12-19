"""Collect only authenticated benchmark receipts, never production certification evidence."""
import hashlib
import json
import os
from pathlib import Path
import tempfile
import sys
from datetime import datetime
from shard_benchmark import require, load_certified_inputs, verify_trial, CERT_SOURCE, CERT_TREE, PLAN_SHA
from hosted_allocation import hosted_layout
from hosted_inputs import extract_indexed_archive
from diagnostic_prepare import fetch_inputs
import diagnostic_io as gh

def stamp(text):return datetime.fromisoformat(text.replace("Z","+00:00"))
def seconds(start,end):
    result=(stamp(end)-stamp(start)).total_seconds()
    require(result>=0,"Negative runner timing")
    return result

def job_inventory(page,run,head):
    jobs=page["jobs"]
    require(page["total_count"]==len(jobs),"Incomplete job inventory")
    expected={"Benchmark preflight","Benchmark aggregate"}|{f"Benchmark shard {i}" for i in range(1,17)}
    by_name={j["name"]:j for j in jobs}
    require(len(by_name)==len(jobs)==len(expected) and set(by_name)==expected,"Unexpected benchmark jobs")
    require(len({j["id"] for j in jobs})==len(jobs),"Duplicate job id")
    for name,j in by_name.items():
        require(type(j["id"]) is int and j["id"]>0 and j["run_id"]==run and j["run_attempt"]==1
                and j["head_sha"]==head and j["head_branch"]=="diagnostic/novaos107-shard-benchmark-once","Unexpected job provenance")
        if name=="Benchmark aggregate":continue
        require(j["status"]=="completed" and j["conclusion"]=="success","Nonpassing benchmark job")
        steps={s["name"]:s for s in j["steps"]}
        require(len(steps)==len(j["steps"]),"Duplicate job step")
        required={"Verify historical toolchain"} if name=="Benchmark preflight" else {
            "Verify historical toolchain","Start disposable security fixtures","Run Android benchmark shard",
            "Remove disposable security fixtures","Verify benchmark shard results","Retain benchmark evidence"}
        require(all(steps.get(s,{}).get("conclusion")=="success" and steps[s].get("status")=="completed" for s in required),"Missing mandatory step")
    return by_name

def main():
    head=os.environ["GITHUB_SHA"]; run=int(os.environ["GITHUB_RUN_ID"])
    meta=gh.get(f"/actions/runs/{run}")
    require(meta["id"]==run and meta["head_sha"]==head and meta["run_attempt"]==1 and meta["event"]=="push"
            and meta["head_branch"]=="diagnostic/novaos107-shard-benchmark-once"
            and meta["path"]==".github/workflows/novaos107-shard-benchmark.yml"
            and meta["actor"]["id"]==meta["triggering_actor"]["id"]==16270479
            and meta["repository"]["id"]==meta["head_repository"]["id"]==1374324372,"Unexpected workflow identity")
    sys.path.insert(0,str(Path.cwd()/"scripts"))
    from novaos_build100_evidence import ArtifactPin, verify_upload_log
    jobs=job_inventory(gh.get(f"/actions/runs/{run}/attempts/1/jobs?per_page=100"),run,head)
    aa=gh.get(f"/actions/runs/{run}/artifacts?per_page=100")
    arts=aa["artifacts"]; require(aa["total_count"]==len(arts)==16,"Expected exactly 16 shard evidence artifacts")
    by_name={a["name"]:a for a in arts}
    require(len(by_name)==16 and len({a["id"] for a in arts})==16,"Duplicate artifact")
    with tempfile.TemporaryDirectory() as temp:
        root=Path(temp); inputs=root/"inputs";fetch_inputs(inputs)
        p,_,digest=load_certified_inputs(inputs/"prepare.zip",inputs/"aggregate.zip")
        layout=hosted_layout(p); p["shards"]=layout;p["historical_plan_sha256"]=digest
        plan_digest=hashlib.sha256((json.dumps(p,indent=2,sort_keys=True)+"\n").encode()).hexdigest()
        binding={k:p[k] for k in ("app_sha256","instrumentation_sha256","toolchain_sha256","source","tree")}
        binding.update(plan_sha256=plan_digest,workflow_sha256=hashlib.file_digest(
            Path(".github/workflows/novaos107-shard-benchmark.yml").open("rb"),"sha256").hexdigest(),run_id=run,attempt=1,arm=16)
        receipts=[];timings=[]
        for i in range(1,17):
            j=jobs[f"Benchmark shard {i}"]; a=by_name[f"novaos107-benchmark-shard-{i}-attempt-1"]
            observed=gh.get(f"/actions/artifacts/{a['id']}")
            keys=("id","name","digest","size_in_bytes","created_at","expired","workflow_run")
            require(all(observed.get(k)==a.get(k) for k in keys) and observed["expired"] is False,
                    "Artifact list/detail mismatch")
            o=a["workflow_run"]
            require(o["id"]==run and o["head_sha"]==head and o["head_branch"]==meta["head_branch"]
                    and o["repository_id"]==o["head_repository_id"]==1374324372
                    and stamp(meta["created_at"])<=stamp(j["started_at"])<=stamp(a["created_at"])<=stamp(j["completed_at"]),"Artifact provenance differs")
            pin=ArtifactPin(run,1,j["id"],a["id"],a["digest"].removeprefix("sha256:"))
            verify_upload_log(j,gh.job_log(j["id"]),"Retain benchmark evidence",a["name"],pin,a["size_in_bytes"])
            z=root/f"shard-{i}.zip";gh.download(a,z,limit=256*1024**2)
            proof=root/f"proof-{i}";r=extract_indexed_archive(z,a["digest"].removeprefix("sha256:"),proof)
            require(r["head_sha"]==head and r["historical_plan_sha256"]==PLAN_SHA and r["shard"]==i,"Wrong receipt source/shard")
            require("job_id" not in r,"Runner cannot self-assert job identity")
            r["job_id"]=j["id"];receipts.append(r)
            steps={s["name"]:s for s in j["steps"]}
            timings.append({"shard":i,"job_id":j["id"],"artifact_id":a["id"],"artifact_digest":a["digest"],
                            "started_at":j["started_at"],"completed_at":j["completed_at"],
                            "runner_seconds":seconds(j["started_at"],j["completed_at"]),
                            "test_seconds":seconds(steps["Run Android benchmark shard"]["started_at"],steps["Run Android benchmark shard"]["completed_at"]),
                            "case_count":len(r["cases"])})
            import shutil
            shutil.rmtree(proof);z.unlink()
        verify_trial(layout,binding,receipts)
        require(sum(x["case_count"] for x in timings)==1452,"Wrong case count")
        report={"mode":"benchmark-only-not-certification","result":"PASS","head_sha":head,**binding,
                "historical_plan_sha256":PLAN_SHA,"android_cases":1452,"shards":timings,
                "longest_shard_seconds":max(x["runner_seconds"] for x in timings),
                "total_shard_runner_seconds":sum(x["runner_seconds"] for x in timings),
                "matrix_wall_seconds":seconds(min(x["started_at"] for x in timings),max(x["completed_at"] for x in timings)),
                "preflight_seconds":seconds(jobs["Benchmark preflight"]["started_at"],jobs["Benchmark preflight"]["completed_at"])}
        Path("benchmark-aggregate.json").write_text(json.dumps(report,indent=2,sort_keys=True)+"\n")
if __name__=="__main__":main()
