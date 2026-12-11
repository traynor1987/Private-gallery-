"""Recover publication from the one completed Build 101 signing run."""

import json
import os
from pathlib import Path
from urllib.error import HTTPError

import publish_verified_novaos as stable
from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import changed_paths, commit_tree, git, require, tree_entries
from novaos_build101_admission import (
    EVIDENCE_PATH, check_single_push, load_evidence_plan, protected_controls, read_policy,
    timestamp, verify_audit, verify_product, verify_rehearsal,
)
from novaos_build101_publish import PUBLISH_INPUTS, staged_receipt
from novaos_build101_receipts import (
    PRODUCTION_ARTIFACT, PRODUCTION_JOB, PRODUCTION_UPLOAD, RECEIPT, SIGN_STEPS,
    artifact, latest_job, page_items, parse, verified_run,
)
from novaos_build101_release_assets import (
    BASELINE_CODE, BASELINE_SHA256, CODE, TAG, baseline_state, verify_assets,
)
from novaos_build101_signing_inputs import BUILD, BUILD_JOB, CLEANUP_JOB, DELETE, UPLOAD
from novaos_release_dispatch import (
    BRANCH, OWNER_ID, OWNER_LOGIN, PRODUCTION, REF, REPOSITORY, WORKFLOW, marker, marker_intent, owner,
)

RECOVERY_WORKFLOW = ".github/workflows/novaos-build101-recover-publication.yml"
RECOVERY_PATHS = {RECOVERY_WORKFLOW, "scripts/novaos_build101_recover_publication.py"}
APPROVAL = "f14edd5197816b41b0e6547396fa9b6d19d1cc25"
ORIGINAL_RUN = 48773438992
ORIGINAL_WORKFLOW = 448671505
UNSIGNED_ARTIFACT = 16519990760
CLEANUP_JOB_ID = 149958604238
SIGNED = ArtifactPin(
    ORIGINAL_RUN, 1, 149955382149, 16519253019,
    "10dc4531072e36d6b4000d9ee375222f4924859d020413c8d676eb7d0ee53f8b",
)


def recovery_run(api, repo, env, event):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    parents = git(repo, "rev-list", "--parents", "-n", "1", head).decode().split()
    paths = changed_paths(tree_entries(repo, commit_tree(repo, APPROVAL)), tree_entries(repo, tree))
    require(parents == [head, APPROVAL] and paths == RECOVERY_PATHS,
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
            and event.get("ref") == REF and event.get("before") == APPROVAL and event.get("after") == head
            and event.get("head_commit", {}).get("id") == head
            and all(event.get(flag) is False for flag in ("created", "deleted", "forced")),
            "Expected the first authenticated owner push of the recovery amendment")
    check_single_push(api, run, run["workflow_id"])
    return run


def original_signing(api, approval):
    run = api.get(f"actions/runs/{ORIGINAL_RUN}")
    registration = api.get(f"actions/workflows/{ORIGINAL_WORKFLOW}")
    require(registration.get("id") == ORIGINAL_WORKFLOW and registration.get("path") == WORKFLOW
            and run.get("id") == ORIGINAL_RUN and run.get("workflow_id") == ORIGINAL_WORKFLOW
            and run.get("path") in (WORKFLOW, f"{WORKFLOW}@{REF}")
            and run.get("head_sha") == APPROVAL and run.get("head_branch") == BRANCH
            and run.get("head_commit", {}).get("tree_id") == approval["owner_tree"]
            and run.get("event") == "push" and run.get("status") == "completed" and run.get("conclusion") == "failure"
            and all(same_repository(run.get(field)) for field in ("repository", "head_repository")),
            "Unexpected original production run")
    check_single_push(api, run, ORIGINAL_WORKFLOW)
    rows = page_items(api.get(f"actions/runs/{ORIGINAL_RUN}/attempts/1/jobs", per_page=100), "jobs")
    require({row["id"]: row["conclusion"] for row in rows} == {
        149943168605: "success", 149943314696: "success", 149943613673: "success", SIGNED.job: "success",
        CLEANUP_JOB_ID: "failure", 149958751085: "skipped",
    }, "The original run did not stop solely at temporary artifact cleanup")
    history = {1: rows}
    latest_job(api, run, "Authenticate the exact owner approval commit",
               {"Authenticate owner, independent audit and tested source"}, inventory=history)
    latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD}, inventory=history)
    job = latest_job(api, run, PRODUCTION_JOB, SIGN_STEPS | {PRODUCTION_UPLOAD, "Stage verified production inputs"},
                     inventory=history)
    require(job["id"] == SIGNED.job, "Unexpected protected signing job")
    cleanup = next(row for row in rows if row["id"] == CLEANUP_JOB_ID)
    require(cleanup["name"] == CLEANUP_JOB and cleanup["head_sha"] == APPROVAL and cleanup["run_attempt"] == 1
            and any(step["name"] == DELETE and step["conclusion"] == "failure" for step in cleanup["steps"]),
            "Unexpected cleanup failure")
    log = api.download(f"actions/jobs/{CLEANUP_JOB_ID}/logs", limit=2 << 20).decode()
    require(any(line.endswith(f"   BUILD101_UNSIGNED_ARTIFACT: {UNSIGNED_ARTIFACT}") for line in log.splitlines())
            and "ValueError: Temporary signing-input archive still exists" in log,
            "The cleanup job failed for a different reason")
    return run, job


def confirm_unsigned_removed(api):
    catalog = page_items(api.get(f"actions/runs/{ORIGINAL_RUN}/artifacts", per_page=100), "artifacts")
    require([(row["id"], row["name"], row.get("expired")) for row in catalog]
            == [(SIGNED.artifact, PRODUCTION_ARTIFACT, False)], "The run must retain only the signed production archive")
    try:
        api.get(f"actions/artifacts/{UNSIGNED_ARTIFACT}")
    except HTTPError as error:
        with error:
            require(error.code == 404 and parse(error.read(4097)).get("message") == "Not Found",
                    "GitHub did not confirm removal of the exact unsigned artifact")
        return
    raise ValueError("The exact unsigned artifact is still present")


def publish(api, root, repo, tools, env, event):
    recovery = recovery_run(api, repo, env, event)
    approval = marker(repo, APPROVAL)
    require(approval["stage"] == PRODUCTION, "The original commit must approve production")
    intent = marker_intent(approval, {PRODUCTION: env["NOVAOS_BUILD101_PRODUCTION_INTENT"].encode()})
    policy, policy_digest = read_policy(repo, intent["controls"])
    protected_controls(api, policy, recovery["head_sha"])
    original, job = original_signing(api, approval)
    confirm_unsigned_removed(api)

    evidence = load_evidence_plan(git(repo, "show", f"{APPROVAL}:{EVIDENCE_PATH}"), intent)
    base = evidence["main_base"]
    product = verify_product(api, repo, intent, base)
    audit = verify_audit(api, intent, policy, policy_digest, base, env["NOVAOS_BUILD101_AUDIT_BLOB"],
                         timestamp(original["created_at"], "original production approval"))
    rehearsal = verify_rehearsal(api, repo, intent, original, approval, audit, product.get("merged_at"))
    authority = {**intent, **approval, "owner_id": OWNER_ID, "run_id": ORIGINAL_RUN,
                 "workflow_id": ORIGINAL_WORKFLOW, "build_source": intent["merge"], "audit": audit, "rehearsal": rehearsal}
    raw = artifact(api, original, job, SIGNED, PRODUCTION_ARTIFACT, PRODUCTION_UPLOAD, PUBLISH_INPUTS,
                   256 << 20, exact_catalog=True)
    digest = staged_receipt(parse(raw[RECEIPT]), authority)
    assets = root / "assets"
    assets.mkdir(mode=0o700)
    for name in PUBLISH_INPUTS - {RECEIPT}:
        (assets / name).write_bytes(raw[name])
    candidate = {"tag": TAG, "version_code": CODE, "baseline_code": BASELINE_CODE, "baseline_sha256": BASELINE_SHA256,
                 "source": authority["build_source"], "apk_sha256": digest}

    def guard():
        require(recovery_run(api, repo, env, event)["id"] == recovery["id"], "Recovery run changed")
        require(api.get(f"actions/runs/{ORIGINAL_RUN}") == original, "Original signing run changed")
        check_single_push(api, original, ORIGINAL_WORKFLOW)
        protected_controls(api, policy, recovery["head_sha"])
        ref(api, "main", candidate["source"])
        baseline_state(api)
        confirm_unsigned_removed(api)
        verify_assets(assets, tools, digest)

    guard()
    require(stable.find_release(TAG) is None and not stable.verify_tag(candidate, allow_missing=True),
            "Build 101 already has a tag or release")
    stable.ensure_tag(candidate)
    print(stable.publish(candidate, assets, before_promote=guard))
    (root / "candidate.json").write_text(canonical(candidate) + "\n")


if __name__ == "__main__":
    import sys

    environment = os.environ
    root = Path(sys.argv[1])
    root.mkdir(mode=0o700)
    publish(GitHub(environment["GH_TOKEN"]), root, Path.cwd(),
            Path(environment["ANDROID_HOME"]) / "build-tools/36.0.0", environment,
            json.loads(Path(environment["GITHUB_EVENT_PATH"]).read_bytes()))
