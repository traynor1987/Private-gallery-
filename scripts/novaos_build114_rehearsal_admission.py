"""Read-only admission for the reviewed Build 114 receipt-only rehearsal."""

import argparse
from hashlib import sha256
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries
from novaos_build100_manual_audit import timestamp
from novaos_build114_rehearsal_receipt import STAGE, PR_ID, verify_rehearsal_authority
from novaos_build114_rehearsal_runtime import BRANCH, WORKFLOW
from novaos_build114_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag
from novaos_build114_rehearsal_pins import CANDIDATE, CANDIDATE_TREE, PREPARATION_EVIDENCE

PR = 161
OWNER_ID = 16270479
MARKER = ".novaos-build114-rehearsal-approval"
PRIOR_CONTROLS = "ee9fe50cbcae7a1063a845927ca9b4a531a6b9bf"
PRIOR_POLICY = "docs/novaos2/release-controls/build104-active-policy.json"
TEMPLATE = "docs/novaos2/release-controls/build114-rehearsal.template.yml"
PIN_PATH = "scripts/novaos_build114_rehearsal_pins.py"
AUDIT_SCOPE = {"owner_authorization", "artifact_provenance", "signer_custody", "replay_prevention",
               "populated_rehearsal", "installer_and_downgrade", "cleanup_and_receipt_only"}
BINDINGS = ("pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
            "security_evidence_sha256")


def marker(repo, head):
    tree = commit_tree(repo, head)
    lineage = git(repo, "rev-list", "--parents", "-n", "1", head).decode().split()
    require(len(lineage) == 2 and lineage[0] == head, "Expected a single-parent owner authorization commit")
    parent = lineage[1]
    before = tree_entries(repo, commit_tree(repo, parent))
    after = tree_entries(repo, tree)
    require(changed_paths(before, after) == {MARKER} and MARKER not in before
            and after[MARKER].startswith("100644 blob "), "Owner commit must add only a new rehearsal marker")
    line = re.fullmatch(rb"approve ([a-f0-9]{64}) ([a-f0-9]{40})\n?", git(repo, "show", f"{head}:{MARKER}"))
    require(line is not None, "Expected the exact reviewed rehearsal authorization")
    return {"stage": STAGE, "owner_commit": head, "owner_tree": tree, "parent": parent,
            "intent_sha256": line[1].decode(), "review_blob": line[2].decode()}


def read_policy(repo, controls):
    from novaos_build104_receipts import parse

    git(repo, "merge-base", "--is-ancestor", PRIOR_CONTROLS, controls)
    raw = git(repo, "show", f"{controls}:{PRIOR_POLICY}")
    require(raw == git(repo, "show", f"{PRIOR_CONTROLS}:{PRIOR_POLICY}"),
            "Rehearsal must retain the deployed controls and signer environment policy")
    require(git(repo, "show", f"{controls}:{WORKFLOW}") == git(repo, "show", f"{controls}:{TEMPLATE}"),
            "Active rehearsal workflow differs from the independently reviewed template")
    return parse(raw), sha256(raw).hexdigest()


def verified_unsigned(api, repo, controls, token):
    from novaos_build114_rehearsal_inputs import authenticate_evidence
    require((repo / PIN_PATH).read_bytes() == git(repo, "show", f"{controls}:{PIN_PATH}"),
            "Evidence pin differs from the authenticated controls tree")
    return authenticate_evidence(api)


def audit(api, intent, policy, policy_digest, blob, before):
    from novaos_build104_admission import REPOSITORY_SIGNER_NAMES, audit_bytes, object_fields, ruleset_revision, verified_payload
    from novaos_build100_admission import REPO_ID

    report = verified_payload(audit_bytes(api, blob), intent["technical_audit_sha256"], 32 << 10,
                              "independent rehearsal technical audit")
    object_fields(report, {"schema", "kind", "performed_read_only", "completed_at", "verdict", "blocking_findings",
                           "checks", "findings", "main_base", "activation_policy_sha256", "out_of_band_custody",
                           *BINDINGS}, "independent rehearsal technical audit")
    completed = timestamp(report["completed_at"], "technical audit completion")
    require(type(report["schema"]) is int and report["schema"] == 1
            and report["kind"] == "build114-independent-ai-technical-audit" and report["performed_read_only"] is True
            and completed < before and report["verdict"] == "PASS" and report["blocking_findings"] == []
            and report["checks"] == dict.fromkeys(AUDIT_SCOPE, "PASS")
            and isinstance(report["findings"], list) and bool(report["findings"])
            and all(isinstance(entry, str) and entry.strip() for entry in report["findings"])
            and report["main_base"] == BASELINE_SOURCE and report["activation_policy_sha256"] == policy_digest
            and all(report[key] == intent[key] for key in BINDINGS),
            "Independent technical audit does not cover the exact rehearsal controls and evidence")
    custody = report["out_of_band_custody"]
    object_fields(custody, {"verified_at", "repository_id", "branch", "active_rulesets", "update_bypass_actors",
                            "history_bypass_actors", "settings_snapshot_sha256", "signer_custody_model",
                            "isolation_follow_up_issue", "repository_signer_secret_names",
                            "environment_shadowing_secret_names"}, "independently verified custody")
    verified_at = timestamp(custody["verified_at"], "authenticated custody verification")
    require(custody["repository_id"] == REPO_ID and custody["branch"] == BRANCH
            and custody["active_rulesets"] == policy["controls_rulesets"]
            and custody["update_bypass_actors"] == [
                {"actor_id": OWNER_ID, "actor_type": "User", "bypass_mode": "always"}]
            and custody["history_bypass_actors"] == [] and is_sha(custody["settings_snapshot_sha256"], 64)
            and custody["signer_custody_model"] == "existing-repository-secrets-with-owner-accepted-residual-risk"
            and type(custody["isolation_follow_up_issue"]) is int and custody["isolation_follow_up_issue"] == 118
            and custody["repository_signer_secret_names"] == REPOSITORY_SIGNER_NAMES
            and custody["environment_shadowing_secret_names"] == []
            and all(ruleset_revision(spec["updated_at"]) <= verified_at for spec in policy["controls_rulesets"].values())
            and verified_at <= completed, "Independent custody report differs from the deployed owner policy")
    return {"blob": blob, "completed_at": report["completed_at"], "sha256": intent["technical_audit_sha256"]}


def bindings(api, repo, controls, token):
    require(positive_int(PR_ID), "Missing authenticated product PR database ID")
    return {
        "schema": 1, "stage": STAGE, "release_version": "2.6.11", "version_code": 114, "previous_version_code": 113,
        "pull_request": PR, "pull_request_id": PR_ID, "source": CANDIDATE, "tree": CANDIDATE_TREE,
        "controls": controls, "controls_tree": commit_tree(repo, controls),
        "security_evidence_sha256": verified_unsigned(api, repo, controls, token),
    }


def activated_preflight(api, controls, tree, before, workflow_id):
    """Require a unique successful marker-free protected preflight before original-key access."""
    from novaos_build104_admission import check_single_push
    from novaos_build104_receipts import attempt_jobs, latest_job, paged_items, verified_run

    rows = paged_items(api, f"actions/workflows/{workflow_id}/runs", "workflow_runs",
                       branch=BRANCH, event="push", head_sha=controls)
    require(len(rows) == 1, "Missing or replayed deployed rehearsal preflight")
    run = verified_run(api, rows[0]["id"], workflow_id, WORKFLOW, controls, tree, BRANCH, "push")
    check_single_push(api, run, workflow_id)
    require(timestamp(run["updated_at"], "rehearsal preflight completion") < before,
            "Rehearsal approval predates completed deployed preflight")
    jobs = attempt_jobs(api, run)
    name = "Identify approval or verify live Build 114 controls"
    latest_job(api, run, name, {"Require the reviewed admission and hosted interfaces",
        "Host checks of the runtime-proven focus and welcome adaptation",
        "Determine whether the exact Git tree contains an owner marker",
        "Verify the deployed controls and reused evidence"}, inventory=jobs)
    skipped = {"Authenticate the exact owner approval commit", "Build 114 receipt-only populated rehearsal"}
    require(set(jobs) == {1} and len(jobs[1]) == 3 and
            {row.get("name") for row in jobs[1]} == skipped | {name} and
            all(row.get("status") == "completed" and row.get("conclusion") == "skipped"
                for row in jobs[1] if row.get("name") in skipped),
            "Rehearsal preflight must not access the original key")


def rehearsal_authority(api, repo, run, approval, token):
    from novaos_build104_admission import audit_bytes, check_single_push, protected_controls, verify_product

    head = approval["owner_commit"]
    check_single_push(api, run, run["workflow_id"])
    controls = approval["parent"]
    policy, policy_digest = read_policy(repo, controls)
    protected_controls(api, policy, head)
    intent = bindings(api, repo, controls, token)
    activated_preflight(api, controls, intent["controls_tree"],
                        timestamp(run["created_at"], "approval run creation"), run["workflow_id"])
    intent["technical_audit_sha256"] = sha256(audit_bytes(api, approval["review_blob"])).hexdigest()
    require(sha256(canonical(intent).encode()).hexdigest() == approval["intent_sha256"],
            "Owner authorization does not bind this exact rehearsal intent")
    reviewed = audit(api, intent, policy, policy_digest, approval["review_blob"],
                     timestamp(run["created_at"], "approval run creation"))
    verify_product(api, repo, intent, BASELINE_SOURCE)
    baseline_state(api)
    require_unused_tag(api)
    ref(api, BRANCH, head)
    require(api.get(f"actions/runs/{run['id']}") == run, "Owner approval run changed during admission")
    protected_controls(api, policy, head)
    authority = {**intent, **approval, "audit": reviewed, "owner_id": OWNER_ID, "workflow_id": run["workflow_id"],
                 "run_id": run["id"], "build_source": CANDIDATE, "rehearsal": None}
    verify_rehearsal_authority(authority)
    return authority


def hosted(repo, env):
    from novaos_build104_dispatch import verify_owner_push
    from novaos_build104_receipts import parse, verified_run

    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    approval = marker(repo, head)
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, approval["owner_tree"], BRANCH, "push", running=True)
    live = f"git/ref/heads/{BRANCH}"
    verify_owner_push(env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()), run, api.get(live), approval)
    return rehearsal_authority(api, repo, run, approval, env["GH_TOKEN"])


def preflight(repo, env):
    from novaos_build104_admission import check_single_push, protected_controls, verify_product
    from novaos_build104_receipts import verified_run

    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(MARKER not in tree_entries(repo, tree), "Preflight must precede the rehearsal marker")
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    check_single_push(api, run, run["workflow_id"])
    policy, digest = read_policy(repo, head)
    protected_controls(api, policy, head)
    intent = bindings(api, repo, head, env["GH_TOKEN"])
    verify_product(api, repo, intent, BASELINE_SOURCE)
    baseline_state(api)
    require_unused_tag(api)
    protected_controls(api, policy, head)
    return {**intent, "activation_policy_sha256": digest, "main_base": BASELINE_SOURCE}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    parser.add_argument("receipt", type=Path, nargs="?")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--recheck", action="store_true")
    mode.add_argument("--preflight", action="store_true")
    args = parser.parse_args()
    if args.preflight:
        require(args.receipt is None, "Preflight reports only exact read-only bindings")
        print(canonical(preflight(args.repository.resolve(), os.environ)))
        return
    require(args.receipt is not None, "Hosted admission requires a receipt path")
    encoded = canonical(hosted(args.repository.resolve(), os.environ)) + "\n"
    if args.recheck:
        require(args.receipt.is_file() and not args.receipt.is_symlink() and args.receipt.read_text() == encoded,
                "Read-only authorization changed before key access")
    else:
        with args.receipt.open("x") as stream:
            stream.write(encoded)


if __name__ == "__main__":
    main()

