"""Authenticate the exact merged Build 105 and its owner-authorized release."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import re

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import changed_paths, commit_tree, git, require, tree_entries
from novaos_build100_manual_audit import timestamp
from novaos_build104_admission import audit_bytes, check_single_push, protected_controls, verify_product
from novaos_build104_dispatch import PRODUCTION, verify_owner_push
from novaos_build104_receipts import artifact, latest_job, parse, verified_run
from novaos_build105_completed_rehearsal import (
    CLEANUP_JOB, CLEANUP_STEP, REHEARSAL_ARTIFACT, REHEARSAL_JOB, REHEARSAL_STEPS, REHEARSAL_UPLOAD,
)
from novaos_build105_rehearsal_admission import (
    OWNER_ID, audit, bindings, marker as rehearsal_marker, read_policy,
)
from novaos_build105_rehearsal_inputs import BUILD, BUILD_JOB, UPLOAD
from novaos_build105_rehearsal_receipt import verify_rehearsal_receipt
from novaos_build105_rehearsal_runtime import BRANCH, WORKFLOW
from novaos_build105_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag

MARKER = ".novaos-build105-production-approval"
TEMPLATE = "docs/novaos2/release-controls/build105-production.template.yml"
REHEARSAL_HEAD = "3eeb93becb5c2c84c2653263b7480a799b2cf05a"
REHEARSAL = ArtifactPin(49602972410, 1, 152765140384, 16910404740,
                         "97a72ef4f9ee1a9fddebc3bafb8f9256671fd9893c422390e2a6b9e3b455f19f")
MERGE = "3efedd66dcf23c4e96c80fab0ae64397b521fa88"
AUDIT_CHECKS = {"owner_authorization", "exact_merge_and_rehearsal", "original_key_custody",
                "production_upgrade", "archive_provenance_and_cleanup", "stable_publication_and_live_update"}


def readiness(api, repo, token, controls, live_head):
    prior = rehearsal_marker(repo, REHEARSAL_HEAD)
    policy, policy_digest = read_policy(repo, prior["parent"])
    git(repo, "merge-base", "--is-ancestor", REHEARSAL_HEAD, controls)
    require(git(repo, "show", f"{controls}:{WORKFLOW}") == git(repo, "show", f"{controls}:{TEMPLATE}"),
            "Production workflow differs from reviewed template")
    protected_controls(api, policy, live_head)
    old_run = verified_run(api, REHEARSAL.run, None, WORKFLOW, REHEARSAL_HEAD,
                           prior["owner_tree"], BRANCH, "push")
    check_single_push(api, old_run, old_run["workflow_id"])
    before = timestamp(old_run["created_at"], "historical rehearsal authorization")
    old = bindings(api, repo, prior["parent"], token)
    old["technical_audit_sha256"] = sha256(audit_bytes(api, prior["review_blob"])).hexdigest()
    require(sha256(canonical(old).encode()).hexdigest() == prior["intent_sha256"],
            "Prior owner marker does not bind the archived rehearsal")
    reviewed = audit(api, old, policy, policy_digest, prior["review_blob"], before)
    old_authority = {**old, **prior, "audit": reviewed, "owner_id": OWNER_ID,
                     "build_source": old["source"], "run_id": REHEARSAL.run, "rehearsal": None}
    build = latest_job(api, old_run, BUILD_JOB, {BUILD, UPLOAD, "Remove local unsigned signing inputs"})
    job = latest_job(api, old_run, REHEARSAL_JOB, REHEARSAL_STEPS)
    cleanup = latest_job(api, old_run, CLEANUP_JOB, {CLEANUP_STEP})
    require(job["id"] == REHEARSAL.job and all(j["run_attempt"] == REHEARSAL.attempt for j in (build, job, cleanup))
            and len({j["id"] for j in (build, job, cleanup)}) == 3, "Wrong original rehearsal execution")
    raw = artifact(api, old_run, job, REHEARSAL, REHEARSAL_ARTIFACT, REHEARSAL_UPLOAD, {"receipt.json"},
                   256 << 10, exact_catalog=True)
    witness = verify_rehearsal_receipt(parse(raw["receipt.json"]), old_authority)
    require(api.get(f"actions/runs/{REHEARSAL.run}") == old_run, "Archived rehearsal changed during verification")
    intent = {**old, "stage": PRODUCTION, "controls": controls, "controls_tree": commit_tree(repo, controls),
              "merge": MERGE, "rehearsal_run": REHEARSAL.run, "rehearsal_artifact": REHEARSAL.artifact,
              "rehearsal_sha256": REHEARSAL.sha256}
    del intent["technical_audit_sha256"]
    pr = verify_product(api, repo, intent, BASELINE_SOURCE)
    require(timestamp(old_run["updated_at"], "completed rehearsal") < timestamp(pr["merged_at"], "owner merge"),
            "Merged product predates the completed rehearsal")
    baseline_state(api)
    protected_controls(api, policy, live_head)
    return intent, {"run": REHEARSAL.run, "artifact": REHEARSAL.artifact, "archive_sha256": REHEARSAL.sha256,
                    "candidate_sha256": witness}, policy_digest


def approval(repo, head):
    lineage = git(repo, "rev-list", "--parents", "-n", "1", head).decode().split()
    require(len(lineage) == 2 and lineage[0] == head, "Expected a single-parent production approval")
    parent = lineage[1]
    before = tree_entries(repo, commit_tree(repo, parent))
    tree = commit_tree(repo, head)
    after = tree_entries(repo, tree)
    require(changed_paths(before, after) == {MARKER} and MARKER not in before
            and after[MARKER].startswith("100644 blob "), "Only a new production approval marker may be added")
    m = re.fullmatch(rb"approve ([0-9a-f]{64}) ([0-9a-f]{40})\n?", git(repo, "show", f"{head}:{MARKER}"))
    require(m is not None, "Missing exact production approval and independent audit")
    return {"stage": PRODUCTION, "owner_commit": head, "owner_tree": tree, "parent": parent,
            "intent_sha256": m[1].decode(), "review_blob": m[2].decode()}


def hosted(repo, env=os.environ, *, publication=False):
    token = env["GH_TOKEN"]
    api = GitHub(token)
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    record = approval(repo, head)
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, record["owner_tree"], BRANCH,
                       "push", running=True)
    verify_owner_push(env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()), run,
                      api.get(f"git/ref/heads/{BRANCH}"), record)
    check_single_push(api, run, run["workflow_id"])
    intent, witness, policy_digest = readiness(api, repo, token, record["parent"], head)
    raw = audit_bytes(api, record["review_blob"])
    report = parse(raw)
    require(report.keys() == {"schema", "verdict", "performed_read_only", "completed_at", "intent",
                             "activation_policy_sha256", "checks", "findings"}
            and type(report["schema"]) is int and report["schema"] == 1 and report["verdict"] == "PASS"
            and report["performed_read_only"] is True and report["intent"] == intent
            and report["activation_policy_sha256"] == policy_digest
            and report["checks"] == dict.fromkeys(AUDIT_CHECKS, "PASS")
            and isinstance(report["findings"], list) and report["findings"]
            and all(isinstance(x, str) and x.strip() for x in report["findings"])
            and timestamp(report["completed_at"], "production audit") < timestamp(run["created_at"], "owner authorization"),
            "Independent production audit differs from the exact reviewed intent")
    digest = sha256(raw).hexdigest()
    intent["technical_audit_sha256"] = digest
    require(sha256(canonical(intent).encode()).hexdigest() == record["intent_sha256"],
            "Owner production approval does not authorize these exact inputs")
    require(api.get(f"actions/runs/{run['id']}") == run, "Production approval run changed during admission")
    if not publication:
        require_unused_tag(api)
    return {**intent, **record, "audit": {"blob": record["review_blob"], "sha256": digest,
                                        "completed_at": report["completed_at"]},
            "owner_id": OWNER_ID, "workflow_id": run["workflow_id"], "run_id": run["id"],
            "build_source": intent["source"], "rehearsal": witness}


def preflight(repo, env=os.environ):
    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(MARKER not in tree_entries(repo, tree), "Production preflight must precede authorization")
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    check_single_push(api, run, run["workflow_id"])
    intent, _, policy_digest = readiness(api, repo, env["GH_TOKEN"], head, head)
    require_unused_tag(api)
    return {"intent": intent, "activation_policy_sha256": policy_digest}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("repository", type=Path)
    p.add_argument("receipt", type=Path, nargs="?")
    modes = p.add_mutually_exclusive_group()
    modes.add_argument("--preflight", action="store_true")
    modes.add_argument("--recheck", action="store_true")
    args = p.parse_args()
    if args.preflight:
        require(args.receipt is None, "Preflight writes directly to the job log")
        print(canonical(preflight(args.repository.resolve())))
        return
    require(args.receipt is not None, "Production admission requires a receipt path")
    raw = canonical(hosted(args.repository.resolve())) + "\n"
    if args.recheck:
        require(args.receipt.is_file() and not args.receipt.is_symlink() and args.receipt.read_text() == raw,
                "Production admission changed before original-key access")
    else:
        with args.receipt.open("x") as output:
            output.write(raw)


if __name__ == "__main__":
    main()
