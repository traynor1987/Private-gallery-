"""Reauthenticate actual recovery evidence; output is NOT production authorization."""
import json,os,re
from pathlib import Path
from tempfile import TemporaryDirectory
from collect_novaos_security_shards import (GitHub,owner,same_repository,jobs,pages,successful,
    artifact_for,authenticate_artifact)
import novaos_security_shard_evidence as ev
from novaos_security_shard_runtime import verify_shard_reports
from verify_novaos99_full_evidence import require
from retained_evidence import authenticate_original,compare_artifact
from recovery_admission import validate_plan,verify_recovery_pair,mixed_full_proof,hash_file
BRANCH="review/novaos114-shard4-recovery-execution-v1"
WORKFLOW=".github/workflows/novaos114-shard4-recovery-execution.yml"
PARENT="66337e851b6b2edb8d690cbad4d15fe883e7fa26"
TEST_PATH="app/src/androidTest/java/uk/co/traynor/privategallery/launcher/WhatsUpLauncherTest.kt"
TEST_BLOB="bfe8b8503577f19974cc6f48534d43fe514dd6c2"
JOB="Exact normal model-bearing pair and full 196-case shard 4"
RUN=53294593063
SOURCE="6fc83be6170512bdf22b9e48f26d59edf9950093"
TREE="bc5a02a595d4842fc808cebf24a9576d9ca03f99"
WORKFLOW_ID=477762127
JOB_ID=165046416077
STEPS={"Authenticate original seven, exact scope and recovery test",
       "Authenticate and materialize only the independently admitted original model producer",
       "Prepare exact Android API 37 and source identity",
       "Build exact normal debug pair, lint, JVM and package gates",
       "Run original host checks under recovery scope",
       "Prepare exact emulator toolchain","Discover all compiled Android cases and verify ARM64 runtime",
       "Require exact APK payload equivalence and original full partition",
       "Retain actual recovery shared debug evidence","Start original disposable security fixtures",
       "Execute full original shard 4 including dedicated SMS role fixture",
       "Remove original disposable security fixtures","Verify exact full shard 4 reports",
       "Retain genuine shard 4 recovery evidence","Remove runner-local source inputs and debug signer"}
def pin_check(p):
    require(set(p)=={"status","run","source","tree","workflow","job","shared","shard","review_sha256"}
            and p["status"]=="INDEPENDENTLY_REVIEWED_RECOVERY_EVIDENCE"
            and all(type(p[k]) is int and p[k]>0 for k in ("run","workflow","job"))
            and all(isinstance(p[k],str) and re.fullmatch("[0-9a-f]{40}",p[k]) for k in ("source","tree"))
            and isinstance(p["review_sha256"],str) and re.fullmatch("[0-9a-f]{64}",p["review_sha256"]),
            "Incomplete independently reviewed recovery pins")
    require((p["run"],p["source"],p["tree"],p["workflow"],p["job"])==(RUN,SOURCE,TREE,WORKFLOW_ID,JOB_ID),
            "Not the exact launched original recovery execution")
    for k in ("shared","shard"):
        a=p[k]
        require(set(a)=={"artifact_id","size","sha256"} and all(type(a[x]) is int and a[x]>0 for x in ("artifact_id","size"))
                and isinstance(a["sha256"],str) and re.fullmatch("[0-9a-f]{64}",a["sha256"]),"Invalid pinned artifact")
    require(p["shared"]["artifact_id"]!=p["shard"]["artifact_id"],"Repeated artifact")
def verify_artifact_review(p,raw):
    from hashlib import sha256
    require(sha256(raw).hexdigest()==p["review_sha256"],"Exact independent review digest differs")
    review=json.loads(raw,object_pairs_hook=ev.unique_receipt_object)
    require(set(review)=={"schema","kind","verdict","performed_read_only","findings","blocking_findings","execution"}
            and review["schema"]==1 and review["kind"]=="BUILD114_RECOVERY_ARTIFACT_REVIEW"
            and review["verdict"]=="PASS" and review["performed_read_only"] is True
            and review["blocking_findings"]==[] and isinstance(review["findings"],list) and bool(review["findings"])
            and all(isinstance(x,str) and x.strip() for x in review["findings"])
            and review["execution"]=={k:p[k] for k in ("run","source","tree","workflow","job","shared","shard")},
            "Independent review does not bind actual recovery execution and both artifacts")
    return review

def verify_hosted(api,root,p,apksigner):
    pin_check(p)
    original,old,old_paths,history=authenticate_original(api,root)
    run=api.get(f"actions/runs/{p['run']}")
    require(run["id"]==p["run"] and run["workflow_id"]==p["workflow"] and run["head_sha"]==p["source"]
            and run["head_commit"]["tree_id"]==p["tree"] and run["head_branch"]==BRANCH
            and run["event"]=="push" and ev.matching_path(run["path"],WORKFLOW,BRANCH)
            and all(same_repository(run[k]) for k in ("repository","head_repository"))
            and all(owner(run[k]) for k in ("actor","triggering_actor"))
            and (run["status"],run["conclusion"],run["run_attempt"])==("completed","success",1),
            "Exact successful original recovery run required")
    wf=api.get(f"actions/workflows/{p['workflow']}")
    require(wf["id"]==p["workflow"] and wf["path"]==WORKFLOW and wf["state"]=="active","Wrong workflow")
    commit=api.get(f"git/commits/{p['source']}")
    require(commit["sha"]==p["source"] and commit["tree"]["sha"]==p["tree"]
            and [a["sha"] for a in commit["parents"]]==[PARENT],"Wrong recovery commit lineage")
    delta=api.get(f"compare/{PARENT}...{p['source']}")
    files={a["filename"]:a for a in delta["files"]}
    require(delta["ahead_by"]==delta["total_commits"]==1 and delta["behind_by"]==0
            and set(files)=={TEST_PATH,WORKFLOW,"docs/novaos114/recovery-staging/recovery_runner.py"}
            and files[TEST_PATH]["sha"]==TEST_BLOB,"Unexpected recovery source delta")
    page=jobs(api,run,1)
    require(page["total_count"]==len(page["jobs"])==1,"Unexpected recovery jobs")
    job=successful(page["jobs"],JOB,STEPS)
    require(job["id"]==p["job"] and job["head_sha"]==p["source"] and job["run_id"]==p["run"],"Wrong recovery job")
    catalog=pages(api,f"actions/runs/{p['run']}/artifacts","artifacts")
    require(catalog["total_count"]==2,"Unexpected successful recovery artifact inventory")
    def download(key,name,upload):
        row=artifact_for(catalog,name);compare_artifact(row,p[key])
        data,_=authenticate_artifact(api,run,job,row,name,upload)
        path=root/("recovered-"+key)
        return path,ev.read_archive(data,row,path)
    new,sr=download("shared","novaos114-recovery-shared-attempt-1","Retain actual recovery shared debug evidence")
    shard,rr=download("shard","novaos114-recovery-shard4-attempt-1","Retain genuine shard 4 recovery evidence")
    q=json.loads((new/"plan.json").read_bytes(),object_pairs_hook=ev.unique_receipt_object)
    validate_plan(old,q,p["source"],p["tree"],p["run"])
    require(sr["schema"]==rr["schema"]==1 and sr["decision"]==rr["decision"]=="PASS"
            and sr["scope"]=="RECOVERY_SHARED_NOT_CERTIFICATION"
            and all(sr[k]==q[k] for k in ev.BINDINGS)
            and rr["shard"]==4 and rr["attempt"]==1
            and sr["plan_sha256"]==rr["plan_sha256"]==hash_file(new/"plan.json")
            and all(rr[k]==q[k] for k in ev.BINDINGS),"Wrong recovery receipt bindings")
    members=verify_recovery_pair(original,new,old,q,apksigner)
    require(members==sr["app_members"],"Wrong APK member comparison")
    cases=verify_shard_reports(shard,new,q,4)
    require(len(cases)==196 and len(rr["android_cases"])==196 and set(rr["android_cases"])==cases,
            "Incomplete or duplicate recovered cases")
    proof=mixed_full_proof(root/"complete",original,new,old_paths,shard,old,q)
    return {"schema":1,"decision":"DUAL_PROVENANCE_CERTIFICATION_PROOF_NOT_RELEASE_AUTHORIZATION",
            "product_source":old["product_source"],"product_tree":old["product_tree"],
            "original_plan_sha256":history["plan_sha256"],"recovery_plan_sha256":hash_file(new/"plan.json"),
            "original_debug_app_sha256":old["app_sha256"],"recovery_debug_app_sha256":q["app_sha256"],
            "original_test_sha256":old["instrumentation_sha256"],"recovery_test_sha256":q["instrumentation_sha256"],
            "invariant_pins":{k:old[k] for k in ("scope_sha256","required_inventory_sha256","build114_inventory_sha256",
                "build114_partition_sha256","qualification_pin_sha256","model_admission_sha256","runtime_aar_sha256","toolchain_sha256")},
            "historical":history,"recovery":p,"app_members":members,"combined":proof}
if __name__=="__main__":
    import sys
    require(len(sys.argv)==5,"Require independent pinned recovery JSON, review, Android apksigner and fresh receipt path")
    with TemporaryDirectory(prefix="nova114-full-admission-") as d:
        p=json.loads(Path(sys.argv[1]).read_bytes(),object_pairs_hook=ev.unique_receipt_object)
        pin_check(p)
        verify_artifact_review(p,Path(sys.argv[2]).read_bytes())
        receipt=verify_hosted(GitHub(os.environ["GH_TOKEN"]),Path(d),p,Path(sys.argv[3]))
        with Path(sys.argv[4]).open("x") as stream:json.dump(receipt,stream,sort_keys=True,separators=(",",":"));stream.write("\n")
        print("PASS: authenticated original seven plus actual complete recovered shard 4; no release authorization")
