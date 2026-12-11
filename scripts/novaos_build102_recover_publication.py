"""One authenticated recovery commit may resume only a verified production archive."""
import os
from pathlib import Path
import re
import sys

from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_baseline import digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import changed_paths, commit_tree, git, require, tree_entries
from novaos_build102_admission import authority, check_single_push
from novaos_build102_dispatch import BRANCH, OWNER_ID, OWNER_LOGIN, PRODUCTION, REF, REPOSITORY, WORKFLOW, marker, owner
from novaos_build102_publish import PUBLISH_INPUTS, staged_receipt
from novaos_build102_receipts import (
    PRODUCTION_ARTIFACT, PRODUCTION_JOB, PRODUCTION_UPLOAD, RECEIPT, SIGN_STEPS, artifact, attempt_jobs,
    latest_job, parse, verified_run,
)
from novaos_build102_release_assets import (
    BASELINE_CODE, BASELINE_SHA256, CODE, PUBLISHED_SHA256, TAG, baseline_state, verify_assets,
)
from novaos_build101_release_assets import PUBLISHED_RELEASE
from novaos_build102_signing_inputs import BUILD, BUILD_JOB, CLEANUP_JOB, DELETE, UPLOAD, removed
import publish_verified_novaos as stable

RECOVERY_WORKFLOW = ".github/workflows/novaos-build102-recover-publication.yml"
RECOVERY_MARKER = ".novaos-build102-publication-recovery"


def recovery_run(api, repo, env, event):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    parents = git(repo, "rev-list", "--parents", "-n", "1", head).decode().split()
    parent = parents[1]
    paths = changed_paths(tree_entries(repo, commit_tree(repo, parent)), tree_entries(repo, tree))
    require(parents == [head, parent] and paths == {RECOVERY_MARKER} and RECOVERY_MARKER not in tree_entries(repo, commit_tree(repo, parent)) and tree_entries(repo, tree)[RECOVERY_MARKER].startswith("100644 blob "),
            "Recovery must be the sole child of the original approval and add only the recovery files")
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, RECOVERY_WORKFLOW, head, tree, BRANCH, "push", running=True)
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": REF,
        "GITHUB_ACTOR": OWNER_LOGIN, "GITHUB_ACTOR_ID": str(OWNER_ID), "GITHUB_TRIGGERING_ACTOR": OWNER_LOGIN,
        "GITHUB_RUN_ATTEMPT": "1", "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{RECOVERY_WORKFLOW}@{REF}",
        "GITHUB_SHA": head, "GITHUB_WORKFLOW_SHA": head,
    }
    require(all(env.get(key) == value for key, value in expected.items())
            and same_repository(event.get("repository")) and owner(event.get("sender"))
            and event.get("ref") == REF and event.get("before") == parent and event.get("after") == head
            and event.get("head_commit", {}).get("id") == head
            and all(event.get(flag) is False for flag in ("created", "deleted", "forced")),
            "Expected the first authenticated owner push of the recovery amendment")
    check_single_push(api, run, run["workflow_id"])
    return run, parent, head


def parse_recovery(raw):
    match = re.fullmatch(rb"recover ([1-9][0-9]*) ([1-9][0-9]*) ([1-9][0-9]*) ([a-f0-9]{64}) ([1-9][0-9]*) (0|[1-9][0-9]*)\n?", raw)
    require(match is not None, "Expected pinned run, signing job, signed archive, digest, unsigned ID and draft ID")
    signed = ArtifactPin(int(match[1]), 1, int(match[2]), int(match[3]), match[4].decode())
    require(signed.artifact != int(match[5]), "Archive identities overlap")
    return signed, int(match[5]), int(match[6])


def original(api, approval, signed, temporary):
    run = api.get(f"actions/runs/{signed.run}")
    workflow_id = run["workflow_id"]
    registration = api.get(f"actions/workflows/{workflow_id}")
    require(positive_int(workflow_id) and registration["id"] == workflow_id and registration["path"] == WORKFLOW
            and registration["state"] == "active" and run["id"] == signed.run
            and run["path"] in (WORKFLOW, f"{WORKFLOW}@{REF}") and run["event"] == "push"
            and run["head_sha"] == approval["owner_commit"] and run["head_branch"] == BRANCH
            and run["head_commit"]["tree_id"] == approval["owner_tree"]
            and all(same_repository(run[k]) for k in ("repository", "head_repository"))
            and run["status"] == "completed" and run["conclusion"] == "failure",
            "Only the failed original production run can supply recovery")
    check_single_push(api, run, workflow_id)
    history = attempt_jobs(api, run)
    latest_job(api, run, "Authenticate the exact owner approval commit",
               {"Authenticate owner, independent audit and tested source"}, inventory=history)
    latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD}, inventory=history)
    job = latest_job(api, run, PRODUCTION_JOB, SIGN_STEPS | {PRODUCTION_UPLOAD, "Stage verified production inputs"},
                     inventory=history)
    require(job["id"] == signed.job, "Signing job mismatch")
    rows = history[1]
    cleanup = [j for j in rows if j["name"] == CLEANUP_JOB]
    publish = [j for j in rows if j["name"] == "Publish Build 102 and verify the live updater"]
    require(len(rows) == 6 and len(cleanup) == len(publish) == 1
            and all(j["conclusion"] == "success" for j in rows if j not in cleanup + publish)
            and (cleanup[0]["conclusion"], publish[0]["conclusion"]) in {("failure", "skipped"), ("success", "failure")}
            and any(s["name"] == DELETE and s["conclusion"] == cleanup[0]["conclusion"] for s in cleanup[0]["steps"]),
            "Failure outside cleanup or publication")
    log = api.download(f"actions/jobs/{cleanup[0]['id']}/logs", limit=2 << 20).decode()
    require(any(line.endswith(f"   BUILD102_UNSIGNED_ARTIFACT: {temporary}") for line in log.splitlines()),
            "Wrong original temporary archive")
    if cleanup[0]["conclusion"] == "failure":
        require("ValueError: Temporary signing-input archive removal unconfirmed" in log,
                "Unclassified cleanup failure requires separate review")
    removed(api, temporary, signed.run)
    return run, job


def publish(api, root, repo, tools, env, event):
    recovery, parent, head = recovery_run(api, repo, env, event)
    approval = marker(repo, parent)
    require(approval["stage"] == PRODUCTION, "Recovery must directly follow production approval")
    signed, temporary, draft = parse_recovery(git(repo, "show", f"{head}:{RECOVERY_MARKER}"))
    run, job = original(api, approval, signed, temporary)
    approved = authority(api, repo, run, approval, head, publication=True)
    data = artifact(api, run, job, signed, PRODUCTION_ARTIFACT, PRODUCTION_UPLOAD, PUBLISH_INPUTS, 256 << 20, exact_catalog=True)
    digest = staged_receipt(parse(data.pop(RECEIPT)), approved)
    assets = root / "assets"
    assets.mkdir(parents=True)
    for name, raw in data.items():
        (assets / name).write_bytes(raw)
    expected = {name: digest_file(assets / name) for name in stable.ASSETS}
    candidate = dict(tag=TAG, version_code=CODE, baseline_code=BASELINE_CODE, baseline_sha256=BASELINE_SHA256,
                     previous_release_id=PUBLISHED_RELEASE, source=approved["build_source"], apk_sha256=digest,
                     asset_sha256=expected)
    if draft:
        candidate["release_id"] = draft
        existing = stable.exact_release(stable.api(f"releases/{draft}"), draft, TAG)
        require(existing["draft"] and existing["target_commitish"] == candidate["source"], "Unexpected draft identity")
        stable.verify_tag(candidate)
    else:
        require(stable.find_release(TAG) is None, "An existing draft requires the exact ID")

    def guard():
        ref(api, BRANCH, head)
        ref(api, "main", candidate["source"])
        check_single_push(api, recovery, recovery["workflow_id"])
        require(api.get(f"actions/runs/{recovery['id']}") == recovery, "Recovery run changed")
        require(authority(api, repo, run, approval, head, publication=True) == approved, "Recovery authority changed")
        baseline_state(api)
        verify_assets(assets, tools, digest, extras=("notes.md",))
        require({name: digest_file(assets / name) for name in stable.ASSETS} == expected, "Verified bytes changed")

    guard()
    if not draft:
        stable.ensure_tag(candidate)
    print(stable.publish(candidate, assets, before_promote=guard))
    (root / "candidate.json").write_text(canonical(candidate) + "\n")


if __name__ == "__main__":
    publish(GitHub(os.environ["GH_TOKEN"]), Path(sys.argv[1]), Path.cwd(), Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0",
            os.environ, parse(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes()))
