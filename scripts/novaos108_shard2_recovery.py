"""Owner-pinned cross-run recovery for the exact original Build 108 shard-2 plan.
Never impersonate an original workflow, rewrite an uploaded receipt or certify
a different APK. The seven original producer jobs retain their original IDs.
"""
from hashlib import sha256
import json
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

import collect_novaos_security_shards as collector
import novaos_security_shard_evidence as evidence
import novaos_security_shard_runtime as runtime
from novaos_build100_admission import same_repository
from novaos_build100_intake import git
from novaos_release_dispatch import owner
from verify_novaos99_full_evidence import require, exact_cases

SOURCE = "d8dc519e467a43ed9414178083d3068b31c14dd2"
TREE = "590fc35b0f7078eb76c6612d5f567850b3106080"
ORIGINAL_RUN = 51653582784
ORIGINAL_ATTEMPT = 3
PLAN_SHA = "5c8e73c56e2eb1d181b10e214d813798de70f0eca5f1c5201ceb2baf233308da"
BRANCH = "diagnostic/novaos108-shard2-recovery-v2"
REF = "refs/heads/" + BRANCH
WORKFLOW = ".github/workflows/novaos108-shard2-recovery.yml"
REPO = "traynor1987/Private-gallery-"
RECORD = Path("docs/novaos108/seven-shard-recovery-record.json")
ADMISSION = Path("app/build/novaos108-recovery-admission.json")
ARTIFACT = "novaos108-recovery-shard-2-attempt-1"
UPLOAD = "Retain recovered shard 2 evidence"
JOB = "Recover exact Android 17 security shard 2"
OVERLAY = {
    "scripts/novaos_security_shard_evidence.py",
    "scripts/verify_novaos99_full_evidence.py", "scripts/run_hidden_space_routes.sh",
    str(RECORD), WORKFLOW, "scripts/novaos108_shard2_recovery.py",
    "scripts/novaos_security_shard_runtime.py", "scripts/run_novaos_security_connected.sh", "scripts/run_novaos_security_shard.sh",
    "scripts/verify_novaos_security_context.sh", "scripts/verify_novaos_fixture_context.sh",
    "scripts/ci_onion_probe.py", "scripts/tests/test_novaos108_shard2_recovery.py",
}


def execution():
    return {"run_id": int(os.environ["GITHUB_RUN_ID"]), "attempt": 1,
            "source": os.environ["GITHUB_SHA"], "tree": git(Path.cwd(), "rev-parse", "HEAD^{tree}").decode().strip(),
            "branch": BRANCH}


def verify_overlay(changed):
    require(set(changed) == OVERLAY and len(changed) == len(OVERLAY),
            "Unreviewed recovery overlay or missing required control")


def guard(mode, *, bootstrap=False):
    env = os.environ
    require(mode in {"shard", "aggregate"} and env.get("GITHUB_JOB") == mode
            and env.get("GITHUB_ACTIONS") == "true" and env.get("RUNNER_ENVIRONMENT") == "github-hosted"
            and env.get("GITHUB_REPOSITORY") == REPO and env.get("GITHUB_REPOSITORY_ID") == "1374324372"
            and env.get("GITHUB_EVENT_NAME") == "push" and env.get("GITHUB_REF") == REF
            and env.get("GITHUB_WORKFLOW_REF") == f"{REPO}/{WORKFLOW}@{REF}"
            and env.get("GITHUB_RUN_ATTEMPT") == "1" and env.get("GITHUB_ACTOR_ID") == "16270479"
            and env.get("GITHUB_TRIGGERING_ACTOR") == "traynor1987"
            and env.get("NOVAOS_SECURITY_SHARD") == "2", "Wrong authenticated recovery context")
    current = execution()
    require(current["run_id"] != ORIGINAL_RUN
            and current["source"] == env.get("GITHUB_WORKFLOW_SHA") == env.get("NOVAOS108_SHARD2_RECOVERY_V2_SOURCE")
            and current["source"] == git(Path.cwd(), "rev-parse", "HEAD").decode().strip()
            and env.get("NOVAOS_BUILD108_SOURCE") == SOURCE and env.get("NOVAOS_BUILD108_TREE") == TREE,
            "Exact recovery and original candidate pins required")
    event = runtime.read_json(Path(env["GITHUB_EVENT_PATH"]))
    require(owner(event.get("sender")) and same_repository(event.get("repository"))
            and event.get("ref") == REF and event.get("after") == current["source"]
            and event.get("before") == SOURCE and not event.get("created")
            and not event.get("forced") and not event.get("deleted"), "Owner recovery push required")
    require(git(Path.cwd(), "rev-parse", "HEAD^@").decode().splitlines() == [SOURCE],
            "Recovery must descend from frozen candidate")
    paths = git(Path.cwd(), "diff", "--name-only", "--no-renames", "-z", SOURCE, current["source"]).decode()
    verify_overlay(paths.rstrip("\0").split("\0"))
    from novaos_build108_scope import readiness, verify_clean_checkout
    readiness()
    verify_clean_checkout(Path.cwd(), git)
    if not bootstrap:
        require(ADMISSION.is_file() and not ADMISSION.is_symlink(), "Missing authenticated recovery admission")
        receipt = runtime.read_json(ADMISSION)
        require(receipt == {"execution": current, "original_run": ORIGINAL_RUN, "plan_sha256": PLAN_SHA},
                "Recovery admission differs from this runner")
        require(sha256((runtime.STAGE / "plan.json").read_bytes()).hexdigest() == PLAN_SHA,
                "Prepared recovery plan changed")
    return current


def original_run(api):
    run = api.get(f"actions/runs/{ORIGINAL_RUN}")
    require(run.get("id") == ORIGINAL_RUN and run.get("workflow_id") == 447771784 and run.get("run_attempt") == ORIGINAL_ATTEMPT
            and run.get("head_sha") == SOURCE and run.get("head_commit", {}).get("tree_id") == TREE
            and run.get("head_branch") == evidence.BUILD108_BRANCH and run.get("event") == "push"
            and evidence.matching_path(run.get("path"), evidence.WORKFLOW_PATH, evidence.BUILD108_BRANCH)
            and all(same_repository(run.get(k)) for k in ("repository", "head_repository"))
            and all(owner(run.get(k)) for k in ("actor", "triggering_actor"))
            and run.get("status") == "completed" and run.get("conclusion") == "failure",
            "Original exact owner run changed")
    return run


def pinned_artifact(catalog, name, identity, digest):
    row = collector.artifact_for(catalog, name)
    require(row["id"] == identity and row["digest"] == "sha256:" + digest,
            "Original artifact pin changed: " + name)
    return row


def original_inputs(api):
    record = runtime.read_json(RECORD)
    run = original_run(api)
    attempts = {i: collector.jobs(api, run, i) for i in range(1, ORIGINAL_ATTEMPT + 1)}
    latest = evidence.latest_jobs(run, attempts)
    require(latest[evidence.job_name(2)][1]["conclusion"] == "failure"
            and [x["shard"] for x in record["shards"]] == [1, 3, 4, 5, 6, 7, 8],
            "Expected exactly seven original passes and one failed shard")
    for pin in record["shards"]:
        attempt, job = latest[evidence.job_name(pin["shard"])]
        require((attempt, job["id"]) == (pin["attempt"], pin["job_id"])
                and evidence.successful_job(job, evidence.MANDATORY_STEPS), "Original passing shard changed")
    catalog = collector.pages(api, f"actions/runs/{ORIGINAL_RUN}/artifacts", "artifacts")
    prep = collector.successful(attempts[1]["jobs"], collector.PREPARE_JOB, collector.PREPARE_STEPS
            | {"Verify the exact Build 108 protected scope", "Prepare exact admitted model and runtime inputs",
               "Verify retained exact Build 108 case and fixture inventory"})
    require(prep["id"] == record["prepared_job_id"], "Original preparation job changed")
    artifact = pinned_artifact(catalog, collector.PREPARE_ARTIFACT, record["prepared_artifact_id"],
                               record["prepared_artifact_sha256"])
    raw, _ = collector.authenticate_artifact(api, run, prep, artifact, collector.PREPARE_ARTIFACT, collector.PREPARE_UPLOAD)
    runtime.STAGE.parent.mkdir(parents=True, exist_ok=True)
    shared = evidence.read_archive(raw, artifact, runtime.STAGE)
    plan_bytes = (runtime.STAGE / "plan.json").read_bytes()
    require(sha256(plan_bytes).hexdigest() == PLAN_SHA, "Original plan bytes changed")
    plan = runtime.read_json(runtime.STAGE / "plan.json")
    require(shared.get("decision") == "PASS" and shared.get("schema") == 1 and shared.get("attempt") == 1
            and all(shared.get(k) == plan[k] for k in evidence.BINDINGS)
            and (plan["source"], plan["tree"], plan["run_id"]) == (SOURCE, TREE, ORIGINAL_RUN)
            and [task["fixture"] for task in plan["shards"][1]["work"] if task["fixture"]] == ["native-routes"], "Wrong original plan or fixture")
    runtime.verify_apk_metadata(runtime.STAGE)
    runtime.verify_compose_seed(runtime.STAGE / "novaos100-compose-seed")
    runtime.verify_input_hashes(runtime.STAGE, plan)
    # Re-authenticate all original scope and package evidence from a clean,
    # separately checked-out frozen tree. Do not supply a fabricated push event.
    from novaos_build108_scope import _local_scope_records
    from novaos_build108_prerequisites import authenticate_precertification
    with TemporaryDirectory(dir=os.environ["RUNNER_TEMP"], prefix="nova107-frozen-") as temp:
        frozen = Path(temp) / "source"
        subprocess.run(["git", "worktree", "add", "--detach", str(frozen), SOURCE], check=True)
        stage = runtime.STAGE.resolve()
        previous = Path.cwd()
        try:
            os.chdir(frozen)
            scope, local = _local_scope_records(frozen, SOURCE, TREE)
            qualified = authenticate_precertification(api, collector, owner, frozen, scope, local)
            require(runtime.read_json(stage / runtime.OUT / "focused-preview.json") == qualified,
                    "Original preparation did not use authenticated prerequisite")
            recomputed = runtime.plan_directory(stage, SOURCE, TREE, str(ORIGINAL_RUN), recovery_repo=frozen)
            require(recomputed == plan, "Original plan differs from independent reconstruction")
        finally:
            os.chdir(previous)
            subprocess.run(["git", "worktree", "remove", str(frozen)], check=True)
    collector.require_recipient_probe(api, run, attempts[1], catalog, plan)
    require(api.get(f"actions/runs/{ORIGINAL_RUN}") == run, "Original run changed during recovery")
    return run, catalog, latest, plan, record


def current_run(api, current):
    run = collector.owner_run(api, current["run_id"], current["source"], current["tree"], BRANCH, WORKFLOW,
                              completed=False)
    require(all(owner(run.get(k)) for k in ("actor", "triggering_actor")), "Wrong recovery run owner")
    return run


def admit(api):
    current = guard("shard", bootstrap=True)
    current_run(api, current)
    original_inputs(api)
    runtime.materialize_prepare(runtime.STAGE)
    runtime.write_json(ADMISSION, {"execution": current, "original_run": ORIGINAL_RUN, "plan_sha256": PLAN_SHA})
    guard("shard")


def retain():
    current = guard("shard")
    plan = runtime.read_json(runtime.STAGE / "plan.json")
    runtime.retain_shard(runtime.STAGE, plan, 2, 1, recovery=current)


def verify_receipt(receipt, plan, shard, attempt, execution_identity=None):
    require(receipt.get("schema") == 1 and receipt.get("decision") == "PASS"
            and receipt.get("shard") == shard and receipt.get("attempt") == attempt
            and receipt.get("plan_sha256") == PLAN_SHA
            and all(receipt.get(k) == plan[k] for k in evidence.BINDINGS)
            and receipt.get("recovery_execution") == execution_identity, "Invalid shard receipt or execution provenance")
    cases = receipt["android_cases"]
    require(len(cases) == len(set(cases)), "Duplicate case")
    exact_cases(set(cases), {c for t in plan["shards"][shard-1]["work"] for c in t["cases"]}, "Exact recovery inventory")
    return len(cases)


def aggregate(api):
    current = guard("aggregate", bootstrap=True)
    new_run = current_run(api, current)
    run, catalog, latest, plan, record = original_inputs(api)
    new_job = collector.successful(collector.jobs(api, new_run, 1)["jobs"], JOB, {
        "Authenticate original prepared inputs", "Run Android security shard", "Remove disposable security fixtures",
        "Verify recovered shard results", UPLOAD})
    new_catalog = collector.pages(api, f"actions/runs/{current['run_id']}/artifacts", "artifacts")
    new_artifact = collector.artifact_for(new_catalog, ARTIFACT)
    new_raw, new_pin = collector.authenticate_artifact(api, new_run, new_job, new_artifact, ARTIFACT, UPLOAD)
    with TemporaryDirectory(prefix="nova107-aggregate-") as temp:
        temp = Path(temp)
        shards = {}
        rows = []
        for pin in record["shards"]:
            n = pin["shard"]
            attempt, job = latest[evidence.job_name(n)]
            name = evidence.artifact_name(n, attempt)
            artifact = pinned_artifact(catalog, name, pin["artifact_id"], pin["artifact_sha256"])
            raw, _ = collector.authenticate_artifact(api, run, job, artifact, name, evidence.SHARD_UPLOAD)
            shards[n] = temp / f"shard-{n}"
            receipt = evidence.read_archive(raw, artifact, shards[n])
            require(verify_receipt(receipt, plan, n, attempt) == pin["android_cases"], "Original case count changed")
            rows.append({**pin, "run_id": ORIGINAL_RUN})
        shards[2] = temp / "shard-2"
        receipt = evidence.read_archive(new_raw, new_artifact, shards[2])
        count = verify_receipt(receipt, plan, 2, 1, current)
        rows.append({"shard": 2, "attempt": 1, "job_id": new_pin.job, "artifact_id": new_pin.artifact,
                     "artifact_sha256": new_pin.sha256, "android_cases": count, "run_id": current["run_id"]})
        rows.sort(key=lambda x: x["shard"])
        fixtures = runtime.full_proof(temp / "complete", runtime.STAGE, shards, plan, recovery_source=current["source"])
    require(len(rows) == 8 and sum(x["android_cases"] for x in rows) == 1661 and len(plan["jvm_cases"]) == 1229,
            "Full exact plan coverage required")
    require(api.get(f"actions/runs/{ORIGINAL_RUN}") == run, "Original run changed during aggregation")
    runtime.SUMMARY.mkdir()
    runtime.write_json(runtime.SUMMARY / "receipt.json", {"schema": 1, "decision": "PASS",
        "scope": "EXACT_BUILD108_CROSS_RUN_SECURITY_RECOVERY_NOT_RELEASE_AUTHORITY", "original_run": ORIGINAL_RUN,
        "original_attempt": ORIGINAL_ATTEMPT, "recovery_execution": current, "plan_sha256": PLAN_SHA,
        **{k: plan[k] for k in evidence.BINDINGS}, "shards": rows, "android_cases": 1661, "jvm_cases": 1229,
        "fixtures": fixtures, **{k: plan[k] for k in ("scope_sha256", "product_source", "product_tree",
             "model_admission_sha256", "required_inventory_sha256", "runtime_aar_sha256", "model_package_receipt_sha256")}})


if __name__ == "__main__":
    import sys
    require(len(sys.argv) == 2, "Recovery operation required")
    mode = sys.argv[1]
    if mode == "guard":
        guard("shard")
    elif mode == "retain":
        retain()
    elif mode in ("admit", "aggregate"):
        api = collector.GitHub(os.environ.pop("GH_TOKEN", ""))
        (admit if mode == "admit" else aggregate)(api)
    else:
        raise ValueError("Unknown recovery operation")
