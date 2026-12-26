"""Authenticate old receipts and exact APKs, then verify a standalone recovery result.
Never emits a normal aggregate or release admission receipt.
"""
import json
import os
from pathlib import Path
import sys
import subprocess

import novaos109_recovery_guard as guard
from novaos109_recovery_retry import retry_read

ROOT = Path(os.environ["GITHUB_WORKSPACE"]).resolve()
FROZEN = ROOT / "frozen"
INDEX = ROOT / "docs/novaos109/certification-staging/retained-v3-seven-pass-index.json"
os.chdir(FROZEN)
sys.path.insert(0, str(FROZEN / "scripts"))
import collect_novaos_security_shards as c
import novaos_security_shard_evidence as e
import novaos_security_shard_runtime as r
from novaos_release_dispatch import owner
from novaos_build100_admission import same_repository

OLD_BRANCH = "review/novaos-build109-certified-security-v3"
OLD_ATTEMPT = 3
PREPARE_ID = 17914533109
PREPARE_DIGEST = "sha256:9701cb24636d01330134d793ddec4281cd6603f87f1b1bdacafdd13b15f32cf2"
RECIPIENT_ID = 17914932668
RECIPIENT_DIGEST = "sha256:4eb038f767df487f5a0bf1458b1b7e4591ae6670b66eb871e75c406e25d9a535"
OLD_SHARDS = (1,3,4,5,6,7,8)
PASSES = Path("app/build/recovery-original-shards")
REVIEW = Path("app/build/novaos109-recovery-review")
require = guard.require


class RecoveryGitHub(c.GitHub):
    def request(self, url, limit, *, api=True):
        # The parent only performs GETs, enforcing the original byte limit,
        # authorization and redirect policy on every attempt.
        original = super().request
        return retry_read(lambda: original(url, limit, api=api))


def execution():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    return guard.validate_checkout(ROOT, FROZEN, os.environ, event, applied=True)[0]


def verify_origin(api):
    origin = api.get(f"actions/runs/{guard.ORIGIN}")
    require(origin["id"] == guard.ORIGIN and origin["run_attempt"] == OLD_ATTEMPT
            and origin["head_sha"] == guard.SOURCE and origin["head_commit"]["tree_id"] == guard.TREE
            and origin["head_branch"] == OLD_BRANCH and origin["event"] == "push"
            and origin["status"] == "completed" and origin["conclusion"] == "failure"
            and e.matching_path(origin["path"], e.WORKFLOW_PATH, OLD_BRANCH)
            and all(same_repository(origin.get(k)) for k in ("repository","head_repository"))
            and all(owner(origin.get(k)) for k in ("actor","triggering_actor")),
            "Unexpected original protected run identity")
    registered = api.get(f"actions/workflows/{origin['workflow_id']}")
    require(registered["path"] == e.WORKFLOW_PATH and registered["id"] == origin["workflow_id"],
            "Original workflow registration mismatch")
    return origin


def verify_current(api, exe):
    run = api.get(f"actions/runs/{exe['run_id']}")
    require(run["id"] == exe["run_id"] and run["run_attempt"] == 1
            and run["head_sha"] == exe["controller_sha"]
            and run["head_commit"]["tree_id"] == guard.git(ROOT,"rev-parse","HEAD^{tree}").decode().strip()
            and run["event"] == "push"
            and run["head_branch"] == guard.BRANCH.removeprefix("refs/heads/")
            and run["status"] == "in_progress"
            and e.matching_path(run["path"], guard.WORKFLOW, run["head_branch"])
            and all(same_repository(run.get(k)) for k in ("repository","head_repository"))
            and all(owner(run.get(k)) for k in ("actor","triggering_actor")), "Wrong recovery run authentication")
    workflow = api.get(f"actions/workflows/{run['workflow_id']}")
    require(workflow["id"] == run["workflow_id"] and workflow["path"] == guard.WORKFLOW
            and workflow["state"] == "active", "Wrong recovery workflow registration")


def pinned_artifact(catalog, name, id_, digest):
    a = c.artifact_for(catalog, name)
    require(a["id"] == id_ and a["digest"] == digest and a["expired"] is False,
            f"Original artifact does not match independent pin: {name}")
    return a


def prepare():
    exe = execution()
    api = RecoveryGitHub(os.environ.pop("GH_TOKEN", ""))
    verify_current(api, exe)
    origin = verify_origin(api)
    attempts = {i: c.jobs(api, origin, i) for i in range(1, OLD_ATTEMPT+1)}
    latest = e.latest_jobs(origin, attempts)
    require(latest[e.job_name(2)][1]["conclusion"] in e.RERUNNABLE, "Shard 2 is not recoverable")
    catalog = c.pages(api, f"actions/runs/{guard.ORIGIN}/artifacts", "artifacts")
    first = attempts[1]["jobs"]
    job = c.successful(first, c.PREPARE_JOB, c.PREPARE_STEPS | {
        "Verify the exact Build 109 protected scope", "Prepare exact admitted model and runtime inputs",
        "Verify retained exact Build 109 case and fixture inventory"})
    require(job["id"] == 160628442029, "Wrong original preparation job")
    a = pinned_artifact(catalog,c.PREPARE_ARTIFACT,PREPARE_ID,PREPARE_DIGEST)
    payload, _ = c.authenticate_artifact(api, origin, job, a, c.PREPARE_ARTIFACT,c.PREPARE_UPLOAD)
    r.STAGE.parent.mkdir(parents=True, exist_ok=True)
    shared = e.read_archive(payload, a, r.STAGE)
    del payload
    require(guard.digest(r.STAGE/"plan.json") == guard.PLAN, "Wrong original test plan")
    plan = r.read_json(r.STAGE/"plan.json")
    require(plan["source"] == guard.SOURCE and plan["tree"] == guard.TREE
            and int(plan["run_id"]) == guard.ORIGIN and plan["app_sha256"] == guard.APK
            and plan["instrumentation_sha256"] == guard.TEST and plan["toolchain_sha256"] == guard.TOOLCHAIN
            and shared["schema"] == 1 and shared["decision"] == "PASS" and shared["attempt"] == 1
            and all(shared[k] == plan[k] for k in e.BINDINGS), "Original preparation identity mismatch")
    r.verify_apk_metadata(r.STAGE)
    r.verify_compose_seed(r.STAGE/"novaos100-compose-seed")
    r.verify_input_hashes(r.STAGE,plan)
    pinned_artifact(catalog,"novaos109-recipient-probe-attempt-1", RECIPIENT_ID,RECIPIENT_DIGEST)
    c.require_recipient_probe(api,origin,attempts[1],catalog,plan)
    index = json.loads(INDEX.read_text())
    require(index["source"] == guard.SOURCE and index["tree"] == guard.TREE
            and int(index["run_id"]) == guard.ORIGIN and index["plan_sha256"] == guard.PLAN
            and index["missing_shards"] == [2]
            and [x["shard"] for x in index["shards"]] == list(OLD_SHARDS), "Invalid retained original index")
    PASSES.mkdir()
    for row in index["shards"]:
        n = row["shard"]
        attempt, job = latest[e.job_name(n)]
        require(attempt == row["attempt"] and job["id"] == row["job_id"]
                and e.successful_job(job,e.MANDATORY_STEPS), f"Original shard {n} job mismatch")
        name = e.artifact_name(n,attempt)
        a = pinned_artifact(catalog,name,row["artifact_id"],row["artifact_digest"])
        payload, _ = c.authenticate_artifact(api,origin,job,a,name,e.SHARD_UPLOAD)
        dest = PASSES / f"shard-{n}"
        receipt=e.read_archive(payload,a,dest)
        del payload
        require(receipt["schema"] == 1 and receipt["decision"] == "PASS"
                and receipt["shard"] == n and receipt["attempt"] == attempt
                and receipt["plan_sha256"] == guard.PLAN
                and all(receipt[k] == plan[k] for k in e.BINDINGS), f"Original shard {n} receipt mismatch")
        expected={case for task in r.shard_work(plan,n) for case in task["cases"]}
        actual=set(receipt["android_cases"])
        require(len(actual) == len(receipt["android_cases"]) == row["android_cases"],
                f"Original shard {n} duplicated or missing cases")
        e.exact_cases(actual,expected,f"Original shard {n}")
        require(r.verify_shard_reports(dest,r.STAGE,plan,n) == actual, f"Original shard {n} report mismatch")
    require(api.get(f"actions/runs/{guard.ORIGIN}") == origin, "Original run changed during validation")
    r.materialize_prepare(r.STAGE)
    r.write_json(guard.ADMISSION, {"recovery":exe,"origin_plan_sha256":guard.PLAN,
                                  "validated_original_shards":list(OLD_SHARDS)})
    guard.admit_inputs(FROZEN,exe)
    print("Original shared inputs, recipient probe and seven complete shard receipts authenticated.")


def review():
    exe = execution()
    guard.admit_inputs(FROZEN,exe)
    plan=r.read_json(r.STAGE/"plan.json")
    require(guard.digest(r.STAGE/"plan.json")==guard.PLAN,"Changed original plan")
    receipt=r.read_json(r.SHARD_EVIDENCE/"receipt.json")
    require(receipt["recovery"] == exe and receipt["shard"] == 2 and receipt["attempt"] == 1
            and receipt["schema"] == 1 and receipt["decision"] == "PASS"
            and receipt["plan_sha256"] == guard.PLAN and all(receipt[k]==plan[k] for k in e.BINDINGS)
            and receipt["files"] == r.artifact_manifest(r.SHARD_EVIDENCE), "Recovered shard provenance mismatch")
    for phase in ("before","before-broad","after"):
        storage=r.read_json(r.SHARD_EVIDENCE/r.OUT/f"storage-{phase}.json")
        require(storage["recovery"]=={"workflow_sha":exe["controller_sha"],"run_id":exe["run_id"]},
                "Recovered storage provenance mismatch")
    expected={case for task in r.shard_work(plan,2) for case in task["cases"]}
    actual=r.verify_shard_reports(r.SHARD_EVIDENCE,r.STAGE,plan,2)
    e.exact_cases(actual,expected,"Recovered shard 2")
    require(len(receipt["android_cases"])==len(actual) and set(receipt["android_cases"])==actual,
            "Recovered shard 2 receipt coverage mismatch")
    shards={i:PASSES/f"shard-{i}" for i in OLD_SHARDS}
    shards[2]=r.SHARD_EVIDENCE
    REVIEW.mkdir()
    proof=r.full_proof(REVIEW/"full-proof",r.STAGE,shards,plan)
    r.write_json(REVIEW/"recovery-review.json",{"schema":1,"decision":"REVIEW_REQUIRED_NOT_CERTIFICATION",
        "origin_run_id":guard.ORIGIN,"origin_source":guard.SOURCE,"origin_tree":guard.TREE,
        "original_plan_sha256":guard.PLAN,"recovery":exe,"original_shards":list(OLD_SHARDS),
        "recovered_shard":2,"recovered_android_cases":len(actual),
        "all_android_cases":sum(len(set(c for t in s["work"] for c in t["cases"])) for s in plan["shards"]),
        "jvm_cases":len(plan["jvm_cases"]),"full_proof":proof})
    print("Recovered shard passed original complete proof; independent release admission still required.")


if __name__=="__main__":
    require(len(sys.argv)==2 and sys.argv[1] in {"prepare","review"},"Invalid recovery operation")
    globals()[sys.argv[1]]()
