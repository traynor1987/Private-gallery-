"""Combine authenticated Build 105 Android evidence without issuing signing authority."""

import argparse
from hashlib import sha256
from io import BytesIO
import os
from pathlib import Path
import sys
from xml.etree import ElementTree
from zipfile import ZipFile

import collect_novaos_security_shards as collect
from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import canonical_json
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build101_admission import AGGREGATE_STEPS
from novaos_build101_receipts import RECEIPT, artifact, latest_job, parse
from novaos_build102_scope import (
    ANDROID_BUILD_INPUTS, BUILD105_ACCEPTED, BUILD105_CANDIDATE, BUILD105_CANDIDATE_TREE,
    BUILD105_TEST_SOURCE, MANIFEST, verified_scope,
)
import novaos_build105_debug_upgrade as debug
from novaos_release_dispatch import owner
from novaos_security_companions import JOBS, LANE, verify_archive
import novaos_security_shard_evidence as shard

SECURITY = ("0d8e9d16890b3f81f7dce1ee7bdf09bd3977d9f9", "e4ce30ab1f143c2a75e26d045374f751a66c826c", 49445522375, 447771784)
DEBUG = ("397a4c9a27588785870974a4f7ac562ec2d42cb8", "cf6b74edad049c4232ab8794c956bc9c5bce4ac1", 49383438693, 454180486)
FIXTURES = ("0c7226be1d141798f199498d6cbc69e2ec55baea", "9ea32ae73117541117b0a43e32000808e0600167",
            49395894880, 453677659)
FIXTURE_ARTIFACT = (152032261494, 16811767179, "d25759f6dd118186935ef36cdfcb74a151f3b5c79cffe3c226135ed0fad50cd9")
DEBUG_JOB = "Populated Build 104 to 105 debug upgrade"
DEBUG_NAME = "novaos-build105-populated-debug-upgrade"
DEBUG_UPLOAD = "Retain authenticated populated debug upgrade evidence"
DEBUG_STEPS = {
    "Authenticate exact-source preview and published Build 104",
    "Set up the verified Android 17 SDK and disposable emulator",
    "Build isolated Build 104 and 105 debug packages",
    "Verify populated Build 104 to 105 debug replacement",
    "Verify raw upgrade receipts and exact installed bytes", DEBUG_UPLOAD,
}
COMPANIONS = {
    "final_four": ("final-four API 37 evidence", {
        "Start final-four WireGuard fixture", "Run final-four on isolated Android 17",
        "Remove final-four WireGuard fixture"}),
    "focused_api37": ("focused API 37 companion evidence", {
        "Run Wave A API 37 visuals and timings", "Run isolated What’s Up API 37 cases",
        "Run isolated Guardian API 37 cases", "Run isolated Intelligence API 37 cases"}),
    "focused_comparison": ("prepared API 37 comparison evidence", {"Run prepared API 37 comparison"}),
}
SCOPE = MANIFEST.with_name("build105-protected-scope.json")
AGGREGATE_UPLOAD = "Retain aggregate evidence"


def verify_local_inputs(repo):
    product = BUILD105_CANDIDATE
    require((debug.SOURCE, debug.TREE) == (product, BUILD105_CANDIDATE_TREE),
            "Debug upgrade must target the same corrected Build 105 candidate")
    for identity, ancestor, inputs in ((SECURITY, BUILD105_ACCEPTED, BUILD105_TEST_SOURCE),
                                      (DEBUG, product, product)):
        source, tree, _, _ = identity
        require(commit_tree(repo, source) == tree
                and git(repo, "merge-base", source, ancestor).decode().strip() == ancestor,
                "Evidence controls have a different pinned tree or accepted source history")
        require(not git(repo, "diff", "--name-only", inputs, source, "--", *ANDROID_BUILD_INPUTS),
                "Evidence controls change the pinned application, build configuration or tests")
    verified_scope(repo, build=105)
    for path in ("scripts/novaos_build105_debug_upgrade.py", "scripts/novaos_build100_upgrade_receipts.py",
                 "scripts/novaos_build101_debug_upgrade.py", "scripts/novaos_build101_release_assets.py"):
        require((repo / path).read_bytes() == git(repo, "show", f"{DEBUG[0]}:{path}"),
                f"Unsigned intake does not preserve the hosted debug verifier {path}")
    scope = git(repo, "show", f"{SECURITY[0]}:{SCOPE}")
    require(scope == (repo / SCOPE).read_bytes(), "Security and unsigned intake scope ledgers differ")
    return sha256(scope).hexdigest()


def exact_run(api, repo, identity, workflow, branch):
    source, tree, run_id, workflow_id = identity
    run = collect.owner_run(api, run_id, source, tree, branch, workflow, completed=True)
    require(run["workflow_id"] == workflow_id and owner(run["actor"]) and owner(run["triggering_actor"]),
            f"Wrong workflow registration or unauthorized Actions actor for {branch}")
    history = collect.pages(api, f"actions/workflows/{workflow_id}/runs", "workflow_runs",
                            branch=branch, event="push", head_sha=source)["workflow_runs"]
    require([entry["id"] for entry in history] == [run_id], f"Unexpected repeat workflow for {branch}")
    return run, sha256(git(repo, "show", f"{source}:{workflow}")).hexdigest()


def bound_pin(run, job, metadata):
    digest = metadata.get("digest", "")
    require(metadata.get("expired") is False and positive_int(metadata.get("id"))
            and isinstance(digest, str) and digest.startswith("sha256:") and is_sha(digest[7:], 64),
            "Expected an unexpired artifact with an authenticated digest")
    return ArtifactPin(run["id"], job["run_attempt"], job["id"], metadata["id"], digest[7:])


def verify_debug(api, repo):
    run, workflow_digest = exact_run(api, repo, DEBUG, debug.WORKFLOW, debug.BRANCH)
    require(run["run_attempt"] == 1, "Populated debug upgrade must be an authenticated first attempt")
    job = latest_job(api, run, DEBUG_JOB, DEBUG_STEPS)
    catalog = collect.pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    pin = bound_pin(run, job, collect.artifact_for(catalog, DEBUG_NAME))
    data = artifact(api, run, job, pin, DEBUG_NAME, DEBUG_UPLOAD, debug.RAW_REPORTS | {RECEIPT},
                    8 << 20, exact_catalog=True)
    summary = parse(data.pop(RECEIPT))
    require(summary == debug.verify(data, DEBUG[0], run["id"]),
            "Populated debug summary differs from the authenticated phase reports")
    require(api.get(f"actions/runs/{run['id']}") == run, "Debug run changed during authentication")
    return {"controls": DEBUG[0], "controls_tree": DEBUG[1], "workflow_id": run["workflow_id"],
            "workflow_sha256": workflow_digest, "run": pin.run, "attempt": pin.attempt, "job": pin.job,
            "id": pin.artifact, "sha256": pin.sha256}


def artifact_witness(run, job, metadata, report_row):
    pin = bound_pin(run, job, metadata)
    provenance = metadata.get("workflow_run", {})
    require(report_row.get("attempt") == pin.attempt and report_row.get("job_id") == pin.job
            and report_row.get("artifact_id") == pin.artifact
            and report_row.get("artifact_digest") == "sha256:" + pin.sha256
            and provenance.get("id") == run["id"]
            and provenance.get("head_repository_id") == run["head_repository"]["id"]
            and provenance.get("repository_id") == run["repository"]["id"]
            and provenance.get("head_sha") == run["head_sha"] and provenance.get("head_branch") == run["head_branch"],
            "Security receipt does not match its current GitHub job and artifact")


def verify_shards(run, report, scope, focused, attempts, catalog, *, aggregate_attempt):
    require(type(aggregate_attempt) is int and 1 <= aggregate_attempt <= run["run_attempt"],
            "Unexpected aggregate attempt")
    require(report.get("schema") == 1 and report.get("decision") == "PASS"
            and (report.get("source"), report.get("tree"), report.get("run_id"), report.get("attempt"))
            == (SECURITY[0], SECURITY[1], run["id"], aggregate_attempt)
            and report.get("scope_sha256") == scope
            and report.get("focused_preview") == {**focused, "protected_scope": {
                "source": SECURITY[0], "tree": SECURITY[1], "sha256": scope}},
            "Security aggregate does not bind the exact scope and reviewed focused evidence")
    require(all(is_sha(report.get(f"{field}_sha256"), 64) for field in
                ("plan", "baseline", "discovery", "app", "instrumentation", "toolchain")),
            "Security receipt omits an exact prepared input")
    first = collect.successful(attempts[1]["jobs"], collect.PREPARE_JOB,
                               collect.PREPARE_STEPS | {collect.BUILD105_SCOPE_STEP})
    originals = shard.original_attempt_jobs(run, attempts)
    require(not any(job["name"] == collect.PREPARE_JOB for number, page in originals.items()
                    if number != 1 for job in page["jobs"]), "Security preparation was repeated")
    artifact_witness(run, first, collect.artifact_for(catalog, collect.PREPARE_ARTIFACT), report["prepare"])
    jobs = shard.latest_jobs(run, attempts)
    require(all(attempt <= aggregate_attempt for attempt, _ in jobs.values()),
            "A shard was rerun after the selected aggregate")
    rows = report.get("shards")
    require(isinstance(rows, list) and [row.get("shard") for row in rows] == list(range(1, shard.SHARDS + 1)),
            "Expected the complete ordered eight-shard inventory")
    artifacts = {report["prepare"]["artifact_id"]}
    for row in rows:
        number = row["shard"]
        attempt, job = jobs[shard.job_name(number)]
        require(shard.successful_job(job, shard.MANDATORY_STEPS) and positive_int(row.get("android_cases")),
                f"Shard {number} lacks a successful exact-case inventory")
        metadata = collect.artifact_for(catalog, shard.artifact_name(number, attempt))
        artifact_witness(run, job, metadata, row)
        require(metadata["id"] not in artifacts, "Security aggregate reused an artifact")
        artifacts.add(metadata["id"])
    require(report.get("android_cases") == sum(row["android_cases"] for row in rows)
            and report["android_cases"] >= 1368 and positive_int(report.get("jvm_cases"))
            and report["jvm_cases"] >= 850, "Build 104 certified inventory floor regressed")


def verify_companions(api, run, report, catalog, attempts):
    history = {attempt: page["jobs"] for attempt, page in shard.original_attempt_jobs(run, attempts).items()}
    verified = {}
    for key, (label, steps) in COMPANIONS.items():
        lane = LANE[key]
        upload = f"Retain {label}"
        required = steps | {"Verify shared companion inputs", "Prepare the same Android 17 toolchain",
                            f"Verify {label}", upload}
        job = latest_job(api, run, JOBS[key], required, inventory=history)
        name = f"novaos-build101-{lane.replace('_', '-')}-attempt-{job['run_attempt']}"
        metadata = collect.artifact_for(catalog, name)
        payload, pin = collect.authenticate_artifact(api, run, job, metadata, name, upload)
        receipt = verify_archive(payload, metadata, lane, build=105)
        require(receipt["attempt"] == job["run_attempt"]
                and all(receipt[key] == report[key] for key in (*shard.BINDINGS, "plan_sha256")),
                f"Companion {lane} differs from the authenticated shard plan")
        verified[lane] = {"attempt": pin.attempt, "job": pin.job, "id": pin.artifact, "sha256": pin.sha256}
    require(set(verified) == set(LANE.values()) and len({row["id"] for row in verified.values()}) == len(LANE),
            "Missing or competing API 37 companion evidence")
    return verified


def verify_fixture_preview(api, repo):
    workflow = ".github/workflows/novaos-build105-focused.yml"
    require(git(repo, "merge-base", FIXTURES[0], BUILD105_TEST_SOURCE).decode().strip() == FIXTURES[0],
            "Focused fixture evidence is outside the current test source history")
    run, workflow_digest = exact_run(api, repo, FIXTURES, workflow, "development/novaos-build105")
    require(run["run_attempt"] == 1, "Fixture checks require their exact first attempt")
    job = latest_job(api, run, "preview", set(collect.BUILD105_PREVIEW_NAMES))
    name = "novaos-build105-focused-evidence"
    metadata = collect.artifact_for(collect.pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts"), name)
    pin = bound_pin(run, job, metadata)
    require((pin.job, pin.artifact, pin.sha256) == FIXTURE_ARTIFACT, "Fixture evidence differs from the retained run")
    payload, authenticated = collect.authenticate_artifact(api, run, job, metadata, name, collect.BUILD105_PREVIEW_NAMES[-1])
    require(authenticated == pin, "Fixture artifact identity changed during authentication")
    with ZipFile(BytesIO(payload)) as archive:
        reports = archive.namelist()
        require(len(reports) == len(set(reports)), "Duplicate focused test reports")
        log = archive.read("build105-focused/instrumentation.log").decode()
        require([line for line in log.splitlines() if line.startswith("OK (")] == ["OK (7 tests)"],
                "Expected the seven targeted Android results")
        suites = [ElementTree.fromstring(archive.read(path)) for path in reports
                  if path.startswith("test-results/testDebugUnitTest/TEST-") and path.endswith(".xml")]
        totals = {key: sum(int(suite.attrib[key]) for suite in suites)
                  for key in ("tests", "failures", "errors", "skipped")}
        require(totals == {"tests": 159, "failures": 0, "errors": 0, "skipped": 0},
                "Focused JVM test results differ from the retained receipt")
    require(api.get(f"actions/runs/{run['id']}") == run, "Fixture preview changed during authentication")
    return {"source": FIXTURES[0], "tree": FIXTURES[1], "workflow_id": run["workflow_id"],
            "workflow_sha256": workflow_digest, "run": pin.run, "job": pin.job, "id": pin.artifact,
            "sha256": pin.sha256, "android_cases": 7, "jvm_cases": totals["tests"]}


def unsigned(api, repo):
    scope = verify_local_inputs(repo)
    debug.verify_baseline(api)
    focused = collect.preview105(api, repo)
    fixture_preview = verify_fixture_preview(api, repo)
    upgrade = verify_debug(api, repo)
    run, workflow_digest = exact_run(api, repo, SECURITY, shard.WORKFLOW_PATH, shard.BUILD105_BRANCH)
    require(positive_int(run["run_attempt"]) and run["run_attempt"] <= 51, "Unexpected security attempt")
    attempts = {attempt: collect.jobs(api, run, attempt) for attempt in range(1, run["run_attempt"] + 1)}
    catalog = collect.pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    original = {attempt: page["jobs"] for attempt, page in shard.original_attempt_jobs(run, attempts).items()}
    # A companion-only retry can retain the earlier exact aggregate. Verify that its
    # receipt binds every latest shard execution before accepting it.
    job = latest_job(api, run, shard.AGGREGATE_JOB, AGGREGATE_STEPS, inventory=original)
    name = f'novaos-security-aggregate-attempt-{job["run_attempt"]}'
    pin = bound_pin(run, job, collect.artifact_for(catalog, name))
    report = parse(artifact(api, run, job, pin, name, AGGREGATE_UPLOAD, {RECEIPT}, 1 << 20)[RECEIPT])
    verify_shards(run, report, scope, focused, attempts, catalog, aggregate_attempt=job["run_attempt"])
    companions = verify_companions(api, run, report, catalog, attempts)
    require(api.get(f"actions/runs/{run['id']}") == run, "Security run changed during unsigned intake")
    debug.verify_baseline(api)
    return canonical_json({
        "schema": 1, "source": BUILD105_CANDIDATE, "tree": BUILD105_CANDIDATE_TREE,
        "focused_owner_acceptance": BUILD105_ACCEPTED, "scope_sha256": scope, "focused": focused,
        "fixture_preview": fixture_preview,
        "published_baseline": debug.BASELINE, "populated_debug": upgrade, "companions": companions,
        "security": {"controls": SECURITY[0], "controls_tree": SECURITY[1], "workflow_id": run["workflow_id"],
                     "workflow_sha256": workflow_digest, "run": pin.run, "attempt": pin.attempt, "job": pin.job,
                     "id": pin.artifact, "sha256": pin.sha256, "plan_sha256": report["plan_sha256"],
                     "android_cases": report["android_cases"], "jvm_cases": report["jvm_cases"]},
    })


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True)
    args = parser.parse_args()
    result = unsigned(GitHub(os.environ.pop("GH_TOKEN")), args.repo.resolve())
    print(sha256(result).hexdigest(), file=sys.stderr)
    sys.stdout.buffer.write(result)
