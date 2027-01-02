"""Read-only original-seven authentication, never a release authorization."""
import json
import os
from pathlib import Path
from hashlib import file_digest, sha256
from tempfile import TemporaryDirectory
from collect_novaos_security_shards import (GitHub, owner, same_repository, jobs, pages,
    successful, artifact_for, authenticate_artifact, PREPARE_STEPS, PREPARE_JOB,
    PREPARE_ARTIFACT, PREPARE_UPLOAD, require_recipient_probe)
import novaos_security_shard_evidence as evidence
from novaos_security_shard_runtime import (verify_shard_reports, verify_apk_metadata,
    verify_compose_seed, verify_input_hashes, OUT, BUILD, JVM, APP, TEST, STAGE)
from verify_novaos99_full_evidence import require, exact_cases, xml_cases

RECORD = Path(__file__).with_name("recovery-record.json")
RECORD_SHA = "8e80c789d82f33f41f5d8ac49ffb0f3019b6c09f8dceea3ef3dd24922df95ce1"
BRANCH = "review/novaos-build114-certified-security-v1"
WORKFLOW_ID = 447771784
SHARDS = {1, 2, 3, 5, 6, 7, 8}
RECOVERY_SHARD = 4

def record():
    raw = RECORD.read_bytes()
    require(sha256(raw).hexdigest() == RECORD_SHA, "Changed original recovery pins")
    return json.loads(raw, object_pairs_hook=evidence.unique_receipt_object)

def compare_artifact(row, pin):
    require(row.get("id") == pin["artifact_id"] and row.get("digest") == "sha256:" + pin["sha256"]
            and row.get("size_in_bytes") == pin["size"] and row.get("expired") is False,
            "Pinned artifact unavailable or changed")

def authenticate_original(api, root):
    r = record()
    run = api.get(f"actions/runs/{r['original_run']}")
    require(run["id"] == r["original_run"] and run["workflow_id"] == WORKFLOW_ID
            and run["head_sha"] == r["original_wrapper"] and run["head_commit"]["tree_id"] == r["original_wrapper_tree"]
            and run["head_branch"] == BRANCH and run["event"] == "push"
            and evidence.matching_path(run["path"], evidence.WORKFLOW_PATH, BRANCH)
            and all(same_repository(run[k]) for k in ("repository","head_repository"))
            and owner(run["actor"]) and owner(run["triggering_actor"])
            and (run["status"],run["conclusion"],run["run_attempt"]) == ("completed","failure",r["original_attempt"]),
            "Not the exact completed original failed certification")
    wf = api.get(f"actions/workflows/{WORKFLOW_ID}")
    require(wf["id"] == WORKFLOW_ID and wf["path"] == evidence.WORKFLOW_PATH and wf["state"] == "active",
            "Original workflow registration changed")
    commit = api.get(f"git/commits/{r['original_wrapper']}")
    require(commit["sha"] == r["original_wrapper"] and commit["tree"]["sha"] == r["original_wrapper_tree"]
            and [p["sha"] for p in commit["parents"]] == [r["original_product_source"]],
            "Original wrapper ancestry changed")
    product = api.get(f"git/commits/{r['original_product_source']}")
    require(product["tree"]["sha"] == r["original_product_tree"], "Original product tree changed")
    attempts = {n:jobs(api,run,n) for n in range(1,r["original_attempt"]+1)}
    originals = evidence.original_attempt_jobs(run, attempts)
    latest = evidence.latest_jobs(run, attempts)
    require(latest[evidence.job_name(RECOVERY_SHARD)][1]["conclusion"] == "failure"
            and all(evidence.successful_job(latest[evidence.job_name(n)][1],evidence.MANDATORY_STEPS) for n in SHARDS),
            "Original seven successes or sole failed shard changed")
    require(all(j["name"] != PREPARE_JOB for n,page in originals.items() if n>1 for j in page["jobs"]),
            "Unexpected replacement preparation")
    catalog=pages(api,f"actions/runs/{run['id']}/artifacts","artifacts")
    first=originals[1]
    prep=successful(first["jobs"],PREPARE_JOB,PREPARE_STEPS|{
        "Verify the exact Build 114 protected scope","Verify retained exact Build 114 case and fixture inventory",
        "Verify the pinned Tesseract model before compilation","Prepare exact admitted model and runtime inputs"})
    row=artifact_for(catalog,PREPARE_ARTIFACT)
    compare_artifact(row,r["shared"])
    data,_=authenticate_artifact(api,run,prep,row,PREPARE_ARTIFACT,PREPARE_UPLOAD)
    shared=root/STAGE
    shared.parent.mkdir(parents=True,exist_ok=True)
    receipt=evidence.read_archive(data,row,shared)
    raw=(shared/"plan.json").read_bytes()
    p=json.loads(raw,object_pairs_hook=evidence.unique_receipt_object)
    require(sha256(raw).hexdigest()==r["plan_sha256"] and p["source"]==r["original_wrapper"]
            and p["tree"]==r["original_wrapper_tree"] and int(p["run_id"])==r["original_run"]
            and p["product_source"]==r["original_product_source"] and p["product_tree"]==r["original_product_tree"]
            and p["app_sha256"]==r["compiled_debug_app_sha256"]
            and p["instrumentation_sha256"]==r["compiled_instrumentation_sha256"]
            and receipt["attempt"]==1 and receipt["decision"]=="PASS"
            and all(receipt[k]==p[k] for k in evidence.BINDINGS),
            "Original plan or preparation receipt changed")
    verify_apk_metadata(shared)
    verify_input_hashes(shared,p)
    for path,key in ((APP,"app_sha256"),(TEST,"instrumentation_sha256"),(OUT/"discovery.txt","discovery_sha256"),(OUT/"toolchain.json","toolchain_sha256")):
        with (shared/path).open("rb") as f:
            require(file_digest(f,"sha256").hexdigest()==p[key],"Original shared input digest differs: "+str(path))
    model_receipt=shared/OUT/"photo-package-verification.json"
    require(sha256(model_receipt.read_bytes()).hexdigest()==p["model_package_receipt_sha256"],"Original model receipt digest changed")
    from novaos_build107_package_receipt import from_reviewed_checkout
    from_reviewed_checkout(Path(__file__).resolve().parents[3],shared/APP,model_receipt,p)
    verify_compose_seed(shared/"novaos100-compose-seed")
    require(len(p["jvm_cases"])==1404 and len(set(p["jvm_cases"]))==1404,"Changed JVM inventory")
    exact_cases(xml_cases(shared/JVM),set(p["jvm_cases"]),"Original exact JVM cases")
    from novaos107_recipient_probe import artifact_name
    compare_artifact(artifact_for(catalog,artifact_name(BRANCH)),r["recipient"])
    # Original verifier resolves its class archive using its relative STAGE path.
    prior=Path.cwd()
    try:
        os.chdir(root)
        require_recipient_probe(api,run,first,catalog,p)
    finally:
        os.chdir(prior)
    paths={}; seen=set(); results=[]
    require({x["shard"] for x in r["retained"]}==SHARDS and len(r["retained"])==7,"Changed original retained shard set")
    for pin in r["retained"]:
        n=pin["shard"]; attempt,job=latest[evidence.job_name(n)]
        require(attempt==pin["attempt"],"Changed original passing attempt")
        name=evidence.artifact_name(n,attempt)
        row=artifact_for(catalog,name)
        compare_artifact(row,pin)
        data,_=authenticate_artifact(api,run,job,row,name,evidence.SHARD_UPLOAD)
        path=root/f"shard-{n}"
        rec=evidence.read_archive(data,row,path)
        require(rec["decision"]=="PASS" and rec["attempt"]==attempt and rec["shard"]==n
                and rec["plan_sha256"]==r["plan_sha256"] and all(rec[k]==p[k] for k in evidence.BINDINGS),
                "Incorrect retained shard provenance")
        want={c for s in p["shards"] if s["shard"]==n for w in s["work"] for c in w["cases"]}
        actual=verify_shard_reports(path,shared,p,n)
        require(set(rec["android_cases"])==actual==want and len(rec["android_cases"])==len(want)==pin["android_cases"]
                and not seen.intersection(want),"Retained Android coverage mismatch or overlap")
        seen.update(want);paths[n]=path
        results.append({"shard":n,"attempt":attempt,"job_id":job["id"],"artifact_id":pin["artifact_id"],
                        "sha256":pin["sha256"],"android_cases":len(want)})
    missing=next(s["work"] for s in p["shards"] if s["shard"]==RECOVERY_SHARD)
    require(missing==r["shard4_work"] and len(seen)==1547
            and len({c for w in missing for c in w["cases"]})==196
            and not seen.intersection(c for w in missing for c in w["cases"]),
            "Original shard partition does not remain disjoint and complete")
    return shared,p,paths,{"scope":"HISTORICAL_ONLY_NOT_CERTIFICATION","run":run["id"],
        "record_sha256":RECORD_SHA,"plan_sha256":r["plan_sha256"],"retained":results,
        "android_cases":len(seen),"jvm_cases":1404,"missing_shard":4,"missing_android_cases":196}

def main():
    with TemporaryDirectory(prefix="novaos114-original-") as tmp:
        _,_,_,receipt=authenticate_original(GitHub(os.environ["GH_TOKEN"]),Path(tmp))
        print(json.dumps(receipt,sort_keys=True))

if __name__=="__main__":
    main()
