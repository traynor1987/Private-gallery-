"""Bind the populated debug and companion archives to the verified Build 102 test plan."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import sys

from collect_novaos_security_shards import artifact_for, authenticate_artifact
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import canonical_json
from novaos_build100_intake import commit_tree, require
from novaos_build101_receipts import RECEIPT, artifact, attempt_jobs, latest_job, paged_items, parse
from novaos_build102_certification import (
    checked_job, observed_pin,
    render_plan, verify_baseline,
)
import novaos_build102_debug_upgrade as debug
from novaos_release_dispatch import owner
from novaos_security_companions import JOBS, LANE, verify_archive
from novaos_security_shard_evidence import BINDINGS

DEBUG_JOB = "Populated Build 101 to 102 debug upgrade"
DEBUG_NAME = "novaos-build102-populated-debug-upgrade"
DEBUG_UPLOAD = "Retain authenticated populated debug upgrade evidence"
DEBUG_STEPS = {
    "Authenticate exact-source preview and published Build 101",
    "Set up the verified Android 17 SDK and disposable emulator",
    "Build isolated Build 101 and 102 debug packages",
    "Verify populated Build 101 to 102 debug replacement",
    "Verify raw upgrade receipts and exact installed bytes", DEBUG_UPLOAD,
}
COMPANIONS = {
    "final_four": ("final-four API 37 evidence", {
        "Start final-four WireGuard fixture", "Run final-four on isolated Android 17", "Remove final-four WireGuard fixture"}),
    "focused_api37": ("focused API 37 companion evidence", {
        "Run Wave A API 37 visuals and timings", "Run isolated What’s Up API 37 cases",
        "Run isolated Guardian API 37 cases", "Run isolated Intelligence API 37 cases"}),
    "focused_comparison": ("prepared API 37 comparison evidence", {"Run prepared API 37 comparison"}),
}


def verify_debug(api, repo, controls, tree, run_id):
    require(commit_tree(repo, controls) == tree, "Debug controls tree differs")
    pin = observed_pin(api, repo, controls, tree, run_id, debug.WORKFLOW, debug.BRANCH, DEBUG_JOB, DEBUG_STEPS, DEBUG_NAME)
    run, job, archive = checked_job(api, repo, pin, controls, tree, debug.WORKFLOW, debug.BRANCH, DEBUG_JOB, DEBUG_STEPS)
    require(owner(run["actor"]) and owner(run["triggering_actor"]) and run["run_attempt"] == 1,
            "Debug upgrade requires an authenticated first attempt")
    data = artifact(api, run, job, archive, DEBUG_NAME, DEBUG_UPLOAD, debug.RAW_REPORTS | {RECEIPT},
                    8 << 20, exact_catalog=True)
    summary = parse(data.pop(RECEIPT))
    require(summary == debug.verify(data, controls, run_id), "Debug summary differs from authenticated phase reports")
    return {**pin, "controls": controls, "controls_tree": tree}


def companions(api, run, aggregate):
    history = attempt_jobs(api, run)
    catalog = {"artifacts": paged_items(api, f"actions/runs/{run['id']}/artifacts", "artifacts")}
    result = {}
    for key, (label, steps) in COMPANIONS.items():
        lane = LANE[key]
        upload = f"Retain {label}"
        required = steps | {"Verify shared companion inputs", "Prepare the same Android 17 toolchain", f"Verify {label}", upload}
        job = latest_job(api, run, JOBS[key], required, inventory=history)
        name = f"novaos-build101-{lane.replace('_', '-')}-attempt-{job['run_attempt']}"
        metadata = artifact_for(catalog, name)
        payload, pin = authenticate_artifact(api, run, job, metadata, name, upload)
        report = verify_archive(payload, metadata, lane, build=102)
        require(report["attempt"] == job["run_attempt"] and all(report[k] == aggregate[k] for k in (*BINDINGS, "plan_sha256")),
                f"Companion {lane} differs from the security aggregate")
        result[lane] = {"attempt": job["run_attempt"], "job": job["id"], "id": pin.artifact, "sha256": pin.sha256}
    require(api.get(f"actions/runs/{run['id']}") == run, "Security run changed during companion verification")
    return result


def unsigned(api, repo, *, focused_run, security_run, debug_run, controls, controls_tree):
    upgrade = verify_debug(api, repo, controls, controls_tree, debug_run)
    extra = {}

    def inspect(client, run, report):
        extra.update(companions(client, run, report))

    plan = parse(render_plan(api, repo, source=debug.SOURCE, tree=debug.TREE,
                             focused_run=focused_run, security_run=security_run, inspect_aggregate=inspect))
    require(extra.keys() == set(LANE.values()), "Missing required companion lanes")
    verify_baseline(api)
    return canonical_json({"schema": 1, "certification": plan, "companions": extra, "populated_debug": upgrade})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True)
    for field in ("focused-run", "security-run", "debug-run", "controls", "controls-tree"):
        parser.add_argument("--" + field, type=int if field.endswith("-run") else str, required=True)
    options = vars(parser.parse_args())
    raw = unsigned(GitHub(os.environ.pop("GH_TOKEN")), **options)
    print(sha256(raw).hexdigest(), file=sys.stderr)
    sys.stdout.buffer.write(raw)
