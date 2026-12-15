"""Read-only admission for the reviewed Build 105 receipt-only rehearsal."""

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
from novaos_build105_rehearsal_receipt import STAGE, verify_rehearsal_authority
from novaos_build105_rehearsal_runtime import BRANCH, WORKFLOW
from novaos_build105_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag
from prepare_novaos_build105_rehearsal_fixture import CANDIDATE, CANDIDATE_TREE

PR = 128
PR_ID = 5830777690
OWNER_ID = 16270479
MARKER = ".novaos-build105-rehearsal-approval"
PRIOR_CONTROLS = "2c4f791abea64fcb3e64ee1e19086b0a59449435"
PRIOR_POLICY = "docs/novaos2/release-controls/build104-active-policy.json"
TEMPLATE = "docs/novaos2/release-controls/build105-rehearsal.template.yml"
PIN_PATH = "docs/novaos2/release-controls/build105-unsigned-evidence-pin.json"
UNSIGNED_BRANCH = "review/novaos-build105-unsigned-evidence"
UNSIGNED_WORKFLOW = ".github/workflows/novaos-build105-unsigned-evidence.yml"
UNSIGNED_REPORT = "build105-unsigned.json"
UPLOAD = "Retain verified unsigned evidence"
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


def evidence_pin(repo, controls):
    from novaos_build104_receipts import parse

    raw = git(repo, "show", f"{controls}:{PIN_PATH}")
    require(0 < len(raw) <= 4096, "Missing reviewed unsigned evidence pin")
    pin = parse(raw)
    fields = {"schema", "source", "tree", "workflow_id", "run", "job", "artifact", "zip_sha256", "report_sha256"}
    require(isinstance(pin, dict) and pin.keys() == fields and type(pin["schema"]) is int and pin["schema"] == 1
            and all(is_sha(pin[k]) for k in ("source", "tree"))
            and all(positive_int(pin[k]) for k in ("workflow_id", "run", "job", "artifact"))
            and all(is_sha(pin[k], 64) for k in ("zip_sha256", "report_sha256"))
            and commit_tree(repo, pin["source"]) == pin["tree"],
            "Unsigned evidence pin must identify the exact controls, run, job, artifact and report")
    return pin


def replay_unsigned(repo, pin, token):
    with TemporaryDirectory(prefix="novaos105-unsigned-admission-") as temporary:
        checkout = Path(temporary) / "controls"
        git(repo, "worktree", "add", "--detach", str(checkout), pin["source"])
        try:
            head = git(checkout, "rev-parse", "HEAD").decode().strip()
            require(head == pin["source"] and commit_tree(checkout, head) == pin["tree"],
                    "Unsigned replay checkout differs")
            env = {"PATH": os.environ["PATH"], "GH_TOKEN": token, "PYTHONDONTWRITEBYTECODE": "1"}
            command = ["python3", "-B", "scripts/novaos_build105_unsigned.py", "--repo", "."]
            result = subprocess.run(command, cwd=checkout, env=env, check=True, capture_output=True, timeout=900)
            require(0 < len(result.stdout) <= 256 << 10, "Unexpected unsigned replay size")
            return result.stdout
        finally:
            git(repo, "worktree", "remove", "--force", str(checkout))


def verified_unsigned(api, repo, controls, token):
    from novaos_build104_dispatch import owner
    from novaos_build104_receipts import artifact, latest_job, paged_items, parse, verified_run

    pin = evidence_pin(repo, controls)
    run = verified_run(api, pin["run"], pin["workflow_id"], UNSIGNED_WORKFLOW, pin["source"], pin["tree"],
                       UNSIGNED_BRANCH, "push")
    history = paged_items(api, f"actions/workflows/{pin['workflow_id']}/runs", "workflow_runs",
                          branch=UNSIGNED_BRANCH, event="push", head_sha=pin["source"])
    require(owner(run["actor"]) and owner(run["triggering_actor"]) and run["run_attempt"] == 1
            and [entry["id"] for entry in history] == [pin["run"]], "Unexpected unsigned evidence run identity")
    required = {"Verify evidence binding regressions", "Verify exact unsigned Android evidence", UPLOAD}
    job = latest_job(api, run, "verify", required)
    require(job["id"] == pin["job"] and job["run_attempt"] == 1, "Unsigned evidence job differs")
    archive = ArtifactPin(pin["run"], 1, pin["job"], pin["artifact"], pin["zip_sha256"])
    reports = artifact(api, run, job, archive, "novaos-build105-unsigned-attempt-1", UPLOAD, {UNSIGNED_REPORT},
                       256 << 10, exact_catalog=True)
    raw = reports[UNSIGNED_REPORT]
    require(sha256(raw).hexdigest() == pin["report_sha256"], "Unsigned report digest differs")
    record = parse(raw)
    require(record.get("source") == CANDIDATE and record.get("tree") == CANDIDATE_TREE,
            "Unsigned evidence targets a different product")
    require(replay_unsigned(repo, pin, token) == raw, "Unsigned evidence no longer reproduces from the archived results")
    require(api.get(f"actions/runs/{pin['run']}") == run, "Unsigned evidence changed during admission")
    return pin["report_sha256"]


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
            and report["kind"] == "build105-independent-ai-technical-audit" and report["performed_read_only"] is True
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
    return {
        "schema": 1, "stage": STAGE, "release_version": "2.4.0", "version_code": 105, "previous_version_code": 104,
        "pull_request": PR, "pull_request_id": PR_ID, "source": CANDIDATE, "tree": CANDIDATE_TREE,
        "controls": controls, "controls_tree": commit_tree(repo, controls),
        "security_evidence_sha256": verified_unsigned(api, repo, controls, token),
    }


def rehearsal_authority(api, repo, run, approval, token):
    from novaos_build104_admission import audit_bytes, check_single_push, protected_controls, verify_product

    head = approval["owner_commit"]
    check_single_push(api, run, run["workflow_id"])
    controls = approval["parent"]
    policy, policy_digest = read_policy(repo, controls)
    protected_controls(api, policy, head)
    intent = bindings(api, repo, controls, token)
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
