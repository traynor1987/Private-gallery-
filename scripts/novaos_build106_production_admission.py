"""Authenticate the exact merged Build 106 and its owner-authorized release."""
import argparse
from hashlib import sha256
from datetime import datetime, timezone
import os
from pathlib import Path
import re
from urllib.parse import urlsplit

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import changed_paths, commit_tree, git, require, tree_entries
from novaos_build100_manual_audit import timestamp
from novaos_build104_admission import audit_bytes, check_single_push, protected_controls, verify_product
from novaos_build104_dispatch import PRODUCTION, verify_owner_push
from novaos_build104_receipts import artifact, latest_job, parse, verified_run

from novaos_build106_rehearsal_admission import (
    OWNER_ID, audit, bindings, marker as rehearsal_marker, read_policy,
)
from novaos_build106_rehearsal_inputs import BUILD, BUILD_JOB, UPLOAD
from novaos_build106_rehearsal_receipt import verify_rehearsal_receipt, STAGE
from novaos_build106_production_receipt import (REHEARSAL_RUN, REHEARSAL_ARTIFACT_ID, REHEARSAL_SHA256,
    REHEARSED_SIGNED_SHA256, REHEARSED_UNSIGNED_SHA256, SECURITY_SHA256, verify_production_authority)
from novaos_build100_intake import is_sha
from novaos_build106_rehearsal_runtime import BRANCH, WORKFLOW
from novaos_build106_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag

MARKER = ".novaos-build106-production-approval"
TEMPLATE = "docs/novaos2/release-controls/build106-production.template.yml"
OPTION2_PATH = "docs/novaos2/release-controls/build106-ai-option2.json"
OPTION2_SHA256 = "87f4623b20ae78f02a7e563420b19051583f51a05e6b72ec9b46f9560ab45991"
OPTION2_SOURCE = "88fd2d80ae1ef844f070fd18cf13e729b21e51f2"
OPTION2_STATUS = "DEFERRED_OWNER_ACCEPTED_FUNCTIONAL_ACCEPTANCE"
REHEARSAL_HEAD = "f8ea05fac160e3060f0f09800aae381cb7197c6e"
REHEARSAL = ArtifactPin(REHEARSAL_RUN, 1, 155646067794, REHEARSAL_ARTIFACT_ID, REHEARSAL_SHA256)
REHEARSAL_JOB = "Build 106 receipt-only populated rehearsal"
REHEARSAL_ARTIFACT = "novaos-build106-rehearsal-receipt"
REHEARSAL_UPLOAD = "Retain only the populated rehearsal receipt"
CLEANUP_JOB = "Remove disposable unsigned signing inputs"
CLEANUP_STEP = "Delete and verify removal of the temporary unsigned transfer"
REHEARSAL_STEPS = {
    "Authenticate the protected job and owner approval commit",
    "Authenticate and verify the exact unsigned preparation artifact",
    "Recheck the owner approval and exact unsigned inputs",
    "Sign with the original production certificate",
    "Verify both signed payloads match the prepared bytes and original certificate",
    "Exercise populated Build 105 to 106 update",
    REHEARSAL_UPLOAD,
    "Remove disposable key, APK and device files",
}
AUDIT_CHECKS = {"owner_authorization", "exact_merge_and_rehearsal", "original_key_custody",
                "production_upgrade", "archive_provenance_and_cleanup", "stable_publication_and_live_update",
                "production_ai_connectivity"}

def historical(api, repo, token):
    prior = rehearsal_marker(repo, REHEARSAL_HEAD)
    policy, policy_digest = read_policy(repo, prior["parent"])
    old_registration = api.get(f"actions/runs/{REHEARSAL.run}")["workflow_id"]
    old_run = verified_run(api, REHEARSAL.run, old_registration, WORKFLOW, REHEARSAL_HEAD,
                           prior["owner_tree"], BRANCH, "push")
    check_single_push(api, old_run, old_run["workflow_id"])
    before = timestamp(old_run["created_at"], "historical rehearsal authorization")
    old = bindings(api, repo, prior["parent"], token)
    require(old["security_evidence_sha256"] == SECURITY_SHA256, "Certified aggregate changed")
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
    receipt = parse(raw["receipt.json"])
    witness = verify_rehearsal_receipt(receipt, old_authority)
    require(receipt["signing_inputs"]["unsigned_apk_sha256"] == REHEARSED_UNSIGNED_SHA256, "Historical unsigned APK differs")
    require(witness == REHEARSED_SIGNED_SHA256 and api.get(f"actions/runs/{REHEARSAL.run}") == old_run,
            "Archived rehearsal changed during verification")
    return old, {"run": REHEARSAL.run, "artifact": REHEARSAL.artifact, "archive_sha256": REHEARSAL.sha256,
                 "candidate_sha256": witness}, policy, policy_digest, old_run

def readiness(api, repo, token, controls, live_head, *, allow_unmerged=False):
    old, witness, policy, policy_digest, old_run = historical(api, repo, token)
    git(repo, "merge-base", "--is-ancestor", REHEARSAL_HEAD, controls)
    require(git(repo, "show", f"{controls}:{WORKFLOW}") == git(repo, "show", f"{controls}:{TEMPLATE}"),
            "Production workflow differs from reviewed template")
    protected_controls(api, policy, live_head)
    pr = api.get(f"pulls/{old['pull_request']}")
    if allow_unmerged and pr.get("merged") is False:
        verify_product(api, repo, old, BASELINE_SOURCE)
        baseline_state(api)
        return None, witness, policy_digest
    merge = pr.get("merge_commit_sha")
    require(is_sha(merge), "Missing authorized exact product merge")
    intent = {**old, "stage": PRODUCTION, "controls": controls, "controls_tree": commit_tree(repo, controls),
              "merge": merge, "rehearsal_run": REHEARSAL.run, "rehearsal_artifact": REHEARSAL.artifact,
              "rehearsal_sha256": REHEARSAL.sha256}
    del intent["technical_audit_sha256"]
    pr = verify_product(api, repo, intent, BASELINE_SOURCE)
    require(timestamp(old_run["updated_at"], "completed rehearsal") < timestamp(pr["merged_at"], "owner merge"),
            "Merged product predates the completed rehearsal")
    baseline_state(api)
    protected_controls(api, policy, live_head)
    return intent, witness, policy_digest

def verify_ai_evidence(raw, source, before, read_blob):
    """Strict evidence schema; reviewer must inspect underlying redacted synthetic receipts."""
    evidence = parse(raw)
    checks = {"authentication", "consent_rejection", "two_turn_conversation",
              "selected_message_analysis", "reply_draft", "allowance_accounting",
              "android_ask_nova", "android_whats_up", "android_guardian"}
    require(evidence.keys() == {"schema", "source", "completed_at", "providers", "local_only",
                               "provider_switch_isolation", "synthetic_only"}
            and type(evidence["schema"]) is int and evidence["schema"] == 1 and evidence["source"] == source
            and timestamp(evidence["completed_at"], "AI verification") < before
            and evidence["synthetic_only"] is True
            and evidence["local_only"] == "PASS" and evidence["provider_switch_isolation"] == "PASS"
            and isinstance(evidence["providers"], dict)
            and set(evidence["providers"]) == {"nova_brain", "openai_worker"},
            "Missing exact-source independent live production AI evidence")
    endpoints = set()
    for name, provider in evidence["providers"].items():
        require(isinstance(provider, dict) and set(provider) == {"receipt_blob", "receipt_sha256"}
                and is_sha(provider["receipt_blob"]) and is_sha(provider["receipt_sha256"], 64),
                "Missing immutable provider receipt")
        receipt_raw = read_blob(provider["receipt_blob"])
        require(sha256(receipt_raw).hexdigest() == provider["receipt_sha256"], "Provider receipt bytes differ")
        receipt = parse(receipt_raw)
        require(receipt.keys() == {"schema", "source", "provider", "endpoint", "synthetic_only", "checks"}
                and type(receipt["schema"]) is int and receipt["schema"] == 1
                and receipt["source"] == source and receipt["provider"] == name and receipt["synthetic_only"] is True
                and isinstance(receipt["checks"], dict) and set(receipt["checks"]) == checks,
                "Provider receipt does not cover the exact source and scenarios")
        endpoint = urlsplit(receipt["endpoint"])
        require(endpoint.scheme == "https" and endpoint.hostname and not endpoint.username and not endpoint.password
                and not endpoint.query and not endpoint.fragment and endpoint.hostname not in endpoints,
                "Providers must use independent HTTPS endpoints")
        endpoints.add(endpoint.hostname)
        request_ids = set()
        for scenario in receipt["checks"].values():
            require(isinstance(scenario, dict) and scenario.keys() == {"result", "observed_at", "request_id", "observation"}
                    and scenario["result"] == "PASS"
                    and isinstance(scenario["request_id"], str) and scenario["request_id"].strip()
                    and scenario["request_id"] not in request_ids
                    and isinstance(scenario["observation"], str) and len(scenario["observation"].strip()) >= 20
                    and timestamp(scenario["observed_at"], "provider observation") <= timestamp(evidence["completed_at"], "AI verification"),
                    "Incomplete redacted provider observation; independent review required")
            request_ids.add(scenario["request_id"])
    require(evidence["providers"]["nova_brain"]["receipt_blob"] !=
            evidence["providers"]["openai_worker"]["receipt_blob"], "Provider receipts must be independent")
    return sha256(raw).hexdigest()

def verify_option2(raw, source, before):
    """Only the exact reviewed Build 106 exception; no generic waiver or synthetic PASS."""
    require(source == OPTION2_SOURCE and sha256(raw).hexdigest() == OPTION2_SHA256,
            "Option 2 is restricted to the exact reviewed Build 106 evidence")
    record = parse(raw)
    require(type(record["schema"]) is int and record["schema"] == 2
            and record["source"] == source
            and timestamp(record["recorded_at"], "Option 2 record") < before,
            "Option 2 record must predate the independent production audit")
    return OPTION2_SHA256


def production_ai(raw, source, before, read_blob):
    """Return evidence digest and truthful audit status; keep the full gate intact."""
    evidence = parse(raw)
    if type(evidence.get("schema")) is int and evidence["schema"] == 2:
        return verify_option2(raw, source, before), OPTION2_STATUS
    return verify_ai_evidence(raw, source, before, read_blob), "PASS"


def production_audit_checks(ai_status):
    checks = dict.fromkeys(AUDIT_CHECKS, "PASS")
    checks["production_ai_connectivity"] = ai_status
    return checks


def staged_option2(repo, head, source):
    raw = git(repo, "show", f"{head}:{OPTION2_PATH}")
    return verify_option2(raw, source, datetime.now(timezone.utc))


def verify_current_custody(custody, policy, merged_at, completed):
    from novaos_build104_admission import REPOSITORY_SIGNER_NAMES, object_fields, ruleset_revision
    from novaos_build100_admission import REPO_ID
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
            and merged_at <= verified_at <= completed, "Independent custody report differs from the deployed owner policy")

def staging(repo, env=os.environ):
    """Credential-free branch review; never grants production authority."""
    api = GitHub(env["GH_TOKEN"])
    old, witness, policy, digest, _ = historical(api, repo, env["GH_TOKEN"])
    protected_controls(api, policy, REHEARSAL_HEAD)
    verify_product(api, repo, old, BASELINE_SOURCE)
    baseline_state(api)
    require_unused_tag(api)
    option2 = staged_option2(repo, "HEAD", old["source"])
    return {"source": old["source"], "tree": old["tree"], "security_evidence_sha256": SECURITY_SHA256,
            "witness": witness, "activation_policy_sha256": digest, "production_authority": False,
            "merge": "PENDING", "production_ai": OPTION2_STATUS, "ai_evidence_sha256": option2}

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
    run_id = int(env["GITHUB_RUN_ID"])
    workflow_id = api.get(f"actions/runs/{run_id}")["workflow_id"]
    run = verified_run(api, run_id, workflow_id, WORKFLOW, head, record["owner_tree"], BRANCH,
                       "push", running=True)
    verify_owner_push(env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()), run,
                      api.get(f"git/ref/heads/{BRANCH}"), record)
    check_single_push(api, run, run["workflow_id"])
    intent, witness, policy_digest = readiness(api, repo, token, record["parent"], head)
    raw = audit_bytes(api, record["review_blob"])
    report = parse(raw)
    ai_raw = audit_bytes(api, report.get("ai_evidence_blob"))
    intent["ai_evidence_sha256"], ai_status = production_ai(ai_raw, intent["source"],
        timestamp(report.get("completed_at"), "production audit"), lambda blob: audit_bytes(api, blob))
    if ai_status == OPTION2_STATUS:
        require(git(repo, "show", f"{record['parent']}:{OPTION2_PATH}") == ai_raw,
                "Owner audit must bind the exact reviewed Option 2 record in activated controls")
    require(report.keys() == {"schema", "verdict", "performed_read_only", "completed_at", "intent",
                             "activation_policy_sha256", "checks", "findings", "ai_evidence_blob", "out_of_band_custody"}
            and type(report["schema"]) is int and report["schema"] == 1 and report["verdict"] == "PASS"
            and report["performed_read_only"] is True and report["intent"] == intent
            and report["activation_policy_sha256"] == policy_digest
            and report["checks"] == production_audit_checks(ai_status)
            and isinstance(report["findings"], list) and report["findings"]
            and all(isinstance(x, str) and x.strip() for x in report["findings"])
            and timestamp(report["completed_at"], "production audit") < timestamp(run["created_at"], "owner authorization"),
            "Independent production audit differs from the exact reviewed intent")
    completed = timestamp(report["completed_at"], "production audit")
    merged_at = timestamp(api.get(f"pulls/{intent['pull_request']}")["merged_at"], "authorized merge")
    require(merged_at < completed, "Production audit predates the exact owner merge")
    policy, _ = read_policy(repo, REHEARSAL_HEAD)
    verify_current_custody(report["out_of_band_custody"], policy, merged_at, completed)
    digest = sha256(raw).hexdigest()
    intent["technical_audit_sha256"] = digest
    require(sha256(canonical(intent).encode()).hexdigest() == record["intent_sha256"],
            "Owner production approval does not authorize these exact inputs")
    require(api.get(f"actions/runs/{run['id']}") == run, "Production approval run changed during admission")
    if not publication:
        require_unused_tag(api)
    authority = {**intent, **record, "audit": {"blob": record["review_blob"], "sha256": digest,
                                        "completed_at": report["completed_at"]},
            "owner_id": OWNER_ID, "workflow_id": run["workflow_id"], "run_id": run["id"],
            "build_source": intent["source"], "rehearsal": witness}
    verify_production_authority(authority)
    return authority


def preflight(repo, env=os.environ):
    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(MARKER not in tree_entries(repo, tree), "Production preflight must precede authorization")
    run_id = int(env["GITHUB_RUN_ID"])
    workflow_id = api.get(f"actions/runs/{run_id}")["workflow_id"]
    run = verified_run(api, run_id, workflow_id, WORKFLOW, head, tree, BRANCH, "push", running=True)
    check_single_push(api, run, run["workflow_id"])
    intent, _, policy_digest = readiness(api, repo, env["GH_TOKEN"], head, head, allow_unmerged=True)
    require_unused_tag(api)
    return {"intent": intent, "activation_policy_sha256": policy_digest, "production_authority": False,
            "production_ai": OPTION2_STATUS, "ai_evidence_sha256": staged_option2(repo, head, OPTION2_SOURCE)}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("repository", type=Path)
    p.add_argument("receipt", type=Path, nargs="?")
    modes = p.add_mutually_exclusive_group()
    modes.add_argument("--preflight", action="store_true")
    modes.add_argument("--staging", action="store_true")
    modes.add_argument("--recheck", action="store_true")
    args = p.parse_args()
    if args.staging:
        require(args.receipt is None, "Staging is read-only")
        print(canonical(staging(args.repository.resolve())))
        return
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
