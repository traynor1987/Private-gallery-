"""Collect the frozen PR #117 evidence. This tool grants no release authority."""

import argparse
from dataclasses import asdict
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
from urllib.error import HTTPError
from zipfile import BadZipFile, Path as ZipPath, ZipFile

from collect_novaos_whats_up_pr_first import (
    CONTROL_PATHS, GitHub, canonical, clock, opened_record, opening_snapshot, ref,
)
from novaos_build100_baseline import API, BASELINE_TAG, CANDIDATE_TAG, verify_release_observations
from novaos_build100_evidence import (
    ArtifactPin, debug_reports, precise_step_output, unique_receipt_object, verify_same_run_state,
    verify_upload_log,
)
from novaos_build100_intake import require
from novaos_build100_runtime import verify_runtime_evidence
from novaos_build100_upgrade_receipts import WHATS_UP_WORKSPACE
from novaos_build100_whats_up import focused_reports
from novaos_build100_whats_up_pr_first import (
    ARTIFACTS, CI_BRANCH, CI_REF, COMPARE, COMPOSE_SEED_ARTIFACT, COMPOSE_SEED_UPLOAD, DEBUG,
    FOCUSED_PATH, FULL, FULL_PATH, PREREQUISITE, PREREQUISITE_STEP, PR_BRANCH, REPO_ID,
    REPRODUCE, WORKFLOWS, after, one_page, verify_artifact, verify_jobs, verify_prerequisite,
    verify_run, verify_source,
)
from verify_novaos_whats_up_prerequisite import PR_FIRST_AUTH_STEPS, REQUIRED


PR_NUMBER = 117
PR_ID = 5735502875
SOURCE = "2c4b3d89548a5c6376555816ba9c59f6a54907a4"
TREE = "33b4c35967e53cfb64d90687d2ef42fd5616c4a8"
MAIN = "3b39951f9fd1c520841e2537f28225aacf13c373"
CONTROLS = "41f839f898b994340109c5e74c9b2cea18d6042c"
CONTROLS_TREE = "192ca642985ad410da6a82668a5650f6d25bf33f"
RUN_IDS = {FOCUSED_PATH: 48327149036, FULL_PATH: 48327149000}
JOB_IDS = {
    "verify": 148385269972, PREREQUISITE: 148385268166, DEBUG: 148397935785,
    REPRODUCE: 148397936029, COMPARE: 148423003561, FULL: 148448665737,
}
PINS = {
    "focused": (16297989008, "a89921a6f63ea651c8db9e6a04e3f68fd8d830d895036a64ef43d9b28f9670f2"),
    "full": (16323986151, "117d5506b0f454f6bc2ae13808a0f8cf6d2470291b0a8497c2e71046657871ea"),
    "debug": (16300845183, "d6f4d205dd769c822508606f120e3423a7800415cbb2b07f71ee30e91e17ab2b"),
    "final-four": (16302457175, "d53974f5f7675a9ade66597029c5cc6af86ee00601d04cc720c959ecb3a93706"),
    "comparison": (16303144587, "b7754edaabc664101629849c71e17b3040ef2ea7aff1598ae825a62c729bb8c9"),
    "compose-seed": (16300221240, "a1b214b68303124f60af86f2dea01ce5a5fc7f8ad9d30fc880b4e7a967202f71"),
}
ARCHIVES = {
    **ARTIFACTS,
    "final-four": (FULL_PATH, REPRODUCE, "Upload isolated results", "build99-final-four-verified"),
    "comparison": (FULL_PATH, COMPARE, "Run actions/upload-artifact@v4", "build99-comparison-candidate-prepared"),
    "compose-seed": (FULL_PATH, REPRODUCE, COMPOSE_SEED_UPLOAD, COMPOSE_SEED_ARTIFACT),
}
REQUIRED_STEPS = {
    "verify": REQUIRED | PR_FIRST_AUTH_STEPS,
    PREREQUISITE: {PREREQUISITE_STEP},
    DEBUG: {"Build the two isolated debug packages from their pinned sources",
            "Verify populated Hidden and launcher state through update and restart"},
    REPRODUCE: {"Validate frozen source", "Build and check exact-source debug artifacts",
                "Verify pinned Compose plugin seed for v5", "Run selected isolated cases on API 37"},
    COMPARE: {"Validate frozen What’s Up comparison source", "Run same isolated cases"},
    FULL: {"Validate frozen What’s Up Build 100 source", "Authenticate and verify same-run Compose plugin seed",
           "Verify materialized Compose plugin bytes", "Build and check exact-source debug artifacts",
           "Run host security gates", "Run complete Android 17 security regression",
           "Remove disposable security fixtures", "Verify complete What’s Up Build 100 evidence"},
}


def collect_run(api, path, now):
    workflow_id = WORKFLOWS[path]
    registered = api.get(f"actions/workflows/{workflow_id}")
    require(registered["id"] == workflow_id and registered["path"] == path
            and registered["state"] == "active", "Frozen workflow registration differs")
    page = api.get(f"actions/workflows/{workflow_id}/runs", branch=CI_BRANCH, event="push",
                   head_sha=SOURCE, created=f"<={now}", per_page=100, page=1)
    listed, = one_page(page, "workflow_runs", 1)
    run_id = RUN_IDS[path]
    run = api.get(f"actions/runs/{run_id}")
    attempt = api.get(f"actions/runs/{run_id}/attempts/1")
    for observed in (listed, run, attempt):
        verify_run(observed, path, SOURCE, TREE)
        require(observed["id"] == run_id, "Frozen run ID differs")
    for observed in (listed, attempt):
        verify_same_run_state(observed, run)
    uses = sorted(item["path"] for item in run["referenced_workflows"])
    expected = [f"traynor1987/Private-gallery-/.github/workflows/{name}.yml@{SOURCE}"
                for name in ("novaos99-compare", "novaos99-reproduce")] if path == FULL_PATH else []
    require(uses == expected and all(item["sha"] == SOURCE and item["ref"] == CI_REF
                                    for item in run["referenced_workflows"]),
            "Reusable verification workflow source differs")
    jobs = verify_jobs(run, api.get(f"actions/runs/{run_id}/attempts/1/jobs", per_page=100, page=1),
                       path, SOURCE)
    for name, job in jobs.items():
        for required in REQUIRED_STEPS[name]:
            check = [step for step in job["steps"] if step["name"] == required]
            require(len(check) == 1 and check[0]["status"] == "completed"
                    and check[0]["conclusion"] == "success", f"Missing or duplicate step {required} in {name}")
        require(job["id"] == JOB_IDS[name],
                f"Required job or step differs in {name}")
    expected_ids = {PINS[lane][0] for lane, (owner, *_) in ARCHIVES.items() if owner == path}
    artifacts = one_page(api.get(f"actions/runs/{run_id}/artifacts", per_page=100, page=1),
                         "artifacts", len(expected_ids))
    require({item["id"] for item in artifacts} == expected_ids, "Frozen artifact inventory differs")
    return run, jobs, {item["id"]: item for item in artifacts}


def collect_archive(api, lane, run, job, metadata, log):
    artifact_id, digest = PINS[lane]
    _, _, step, name = ARCHIVES[lane]
    remote = api.get(f"actions/artifacts/{artifact_id}")
    fields = ("id", "name", "digest", "size_in_bytes", "created_at", "expired", "workflow_run")
    require(all(remote.get(key) == metadata.get(key) for key in fields),
            f"{lane} artifact changed during collection")
    data = api.download(f"actions/artifacts/{artifact_id}/zip", limit=128 << 20)
    pin = ArtifactPin(run["id"], 1, job["id"], artifact_id, digest)
    if lane in ARTIFACTS:
        verify_artifact(lane, run, job, metadata, data, log, pin)
    else:
        owner = metadata["workflow_run"]
        require(metadata["name"] == name and metadata["expired"] is False
                and owner["id"] == run["id"] and owner["head_sha"] == SOURCE and owner["head_branch"] == CI_BRANCH
                and owner["head_repository_id"] == owner["repository_id"] == REPO_ID
                and metadata["digest"] == f"sha256:{digest}" and sha256(data).hexdigest() == digest
                and len(data) == metadata["size_in_bytes"], f"Supplemental {lane} bytes or provenance differs")
        verify_upload_log(job, log, step, name, pin, len(data))
        after(run["created_at"], metadata["created_at"], f"{lane} artifact creation")
        after(metadata["created_at"], run["updated_at"], f"{lane} artifact availability")
    return data, pin


def release_observations(api):
    observations = []
    for endpoint in ("releases/latest", f"git/ref/tags/{BASELINE_TAG}", f"git/ref/tags/{CANDIDATE_TAG}"):
        try:
            response, status = api.get(endpoint), 200
        except HTTPError as error:
            with error:
                if endpoint != f"git/ref/tags/{CANDIDATE_TAG}" or error.code != 404:
                    raise
                payload = error.read(4097)
                require(len(payload) <= 4096, "Unexpected GitHub tag response size")
                response, status = json.loads(payload, object_pairs_hook=unique_receipt_object), 404
        observations.append({"method": "GET", "url": f"{API}/{endpoint}", "status": status,
                             "response": response, "observed_at": clock()})
    verify_release_observations(*observations)
    return observations


def live_opening(api, opening):
    live = opening_snapshot(api, number=PR_NUMBER, identity=PR_ID, source=SOURCE, tree=TREE, main=MAIN, clock=clock)
    pinned = {key: value for key, value in opening.items() if key != "observed_at"}
    require(pinned == {key: value for key, value in live.items() if key != "observed_at"},
            "Pinned PR #117 opening differs from GitHub")
    after(opening["created_at"], opening["observed_at"], "independently captured opening")
    ref(api, CI_BRANCH, SOURCE)


def validate_opening_log(job, log, opening, run):
    _, lines = precise_step_output(job, PREREQUISITE_STEP, log)
    prefix = "NOVAOS_PR_FIRST_OPENING "
    observed = [message.removeprefix(prefix) for _, _, message in lines if message.startswith(prefix)]
    expected = canonical(dict(opening, job=job["id"], run=run["id"], workflow=FULL_PATH))
    require(observed == [expected, expected], "Hosted PR opening and recheck do not match the pinned record")


def replay_reports(repo, data):
    with ZipFile(BytesIO(data["focused"])) as focused, ZipFile(BytesIO(data["debug"])) as debug:
        for archive in (focused, debug):
            require(len(set(archive.namelist())) == len(archive.namelist()), "Duplicate evidence archive member")
        counts = focused_reports(ZipPath(focused, at="novaos2/whats-up-focused/"), SOURCE, TREE)
        upgrade = debug_reports(debug, SOURCE, TREE, workspace=WHATS_UP_WORKSPACE)
    runtime = verify_runtime_evidence(repo, data["full"], SOURCE, TREE, PINS["full"][1])
    return {"focused": counts, "unsigned_upgrade": upgrade, "full_runtime": runtime}


def collect(api, repository, opening, *, verify_live=live_opening, verify_release=release_observations):
    verify_source(repository, controls=CONTROLS, merge=MAIN, controls_tree=CONTROLS_TREE,
                  controls_paths=CONTROL_PATHS, source=SOURCE, tree=TREE)
    verify_live(api, opening)
    verify_release(api)
    cutoff = clock()
    runs = {path: collect_run(api, path, cutoff) for path in RUN_IDS}
    for run, _, _ in runs.values():
        after(opening["observed_at"], run["created_at"], "pinned PR opening before CI")
    logs = {job["id"]: api.download(f"actions/jobs/{job['id']}/logs", limit=32 << 20).decode("utf-8")
            for _, jobs, _ in runs.values() for job in jobs.values()}
    archives, pins = {}, {}
    for lane, (path, job_name, _, _) in ARCHIVES.items():
        run, jobs, artifacts = runs[path]
        job = jobs[job_name]
        archives[lane], pins[lane] = collect_archive(
            api, lane, run, job, artifacts[PINS[lane][0]], logs[job["id"]])
    full_run, full_jobs, _ = runs[FULL_PATH]
    focused_run, _, focused_artifacts = runs[FOCUSED_PATH]
    validate_opening_log(full_jobs[PREREQUISITE], logs[JOB_IDS[PREREQUISITE]], opening, full_run)
    verify_prerequisite(full_jobs, logs[JOB_IDS[PREREQUISITE]], SOURCE, TREE, pins["focused"],
                        focused_run, focused_artifacts[PINS["focused"][0]])
    reports = replay_reports(repository, archives)
    verify_release(api)
    final_cutoff = clock()
    require(runs == {path: collect_run(api, path, final_cutoff) for path in RUN_IDS},
            "Authoritative run or artifact inventory changed during collection")
    verify_live(api, opening)
    return {
        "decision": "unsigned_evidence_verified",
        "production_authority": False,
        "pull_request": PR_NUMBER, "source": SOURCE, "tree": TREE, "main": MAIN,
        "verified_through_utc": final_cutoff, "product_ref": PR_BRANCH, "verification_ref": CI_REF,
        "artifacts": {lane: asdict(pin) for lane, pin in pins.items()},
        "reports": reports,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    args = parser.parse_args()
    try:
        opening = opened_record(os.environ.get("NOVAOS_WHATS_UP_OPENING", ""),
                                os.environ.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
        print(canonical(collect(GitHub(os.environ.get("GH_TOKEN", "")), args.repository, opening)))
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        parser.exit(1, f"Build 100 evidence collection failed: {error}\n")


if __name__ == "__main__":
    main()
