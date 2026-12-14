"""Read-only hosted admission for the Build 104 release workflow.

The workflow and a complete release policy must be installed and audited before
this command can accept an actual first-attempt owner push.
"""

import argparse
import base64
from functools import partial
from hashlib import sha1, sha256
import os
from pathlib import Path
import re
import subprocess
from urllib.error import HTTPError
from urllib.parse import quote
from zipfile import BadZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import commit_tree, git, is_sha, merge_base, require, tree_entries
from novaos_build100_manual_audit import timestamp
from novaos_build104_unsigned import unsigned
from novaos_build104_dispatch import verify_intent
from novaos_build104_receipts import (
    RECEIPT, REHEARSAL_ARTIFACT, REHEARSAL_JOB, REHEARSAL_UPLOAD, SIGN_STEPS, artifact, attempt_jobs,
    authenticated_archive, latest_job, page_items, paged_items, parse, verified_run, verify_upgrade,
)
from novaos_build104_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag
from novaos_build104_dispatch import (
    BRANCH, MARKERS, OWNER_ID, PRODUCTION, REF, REHEARSAL, WORKFLOW, marker, owner, verify_owner_push,
)
from novaos_security_shard_evidence import BINDINGS, MANDATORY_STEPS, WORKFLOW_PATH, artifact_name, job_name
from novaos_security_shards import SHARDS

POLICY_PATH = "docs/novaos2/release-controls/build104-active-policy.json"
TEMPLATE_PATH = "docs/novaos2/release-controls/build104-release.template.yml"
EVIDENCE_PATH = "docs/novaos2/release-controls/build104-release-evidence.json"
STATIC_BINDINGS = ("pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
                   "security_evidence_sha256")
AUDIT_SCOPE = {"owner_authorization", "artifact_provenance", "signer_custody", "replay_prevention",
               "populated_rehearsal", "production_upgrade_and_updater", "cleanup_and_recovery"}
REPOSITORY_SIGNER_NAMES = sorted(
    f"PRIVATE_GALLERY_SIGNING_{suffix}"
    for suffix in ("KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
)
def object_fields(value, expected, label):
    require(isinstance(value, dict) and value.keys() == expected, f"Unexpected {label} fields")


def verified_payload(raw, expected, limit, label):
    require(is_sha(expected, 64) and 0 < len(raw) <= limit and sha256(raw).hexdigest() == expected,
            f"Missing or changed {label}")
    return parse(raw)


def ruleset_revision(value):
    if isinstance(value, str) and value.endswith("+00:00"):
        value = value.removesuffix("+00:00") + "Z"
    return timestamp(value, "GitHub ruleset revision")


def read_policy(repo, controls):
    raw = git(repo, "show", f"{controls}:{POLICY_PATH}")
    policy = parse(raw)
    object_fields(policy, {"schema", "controls_rulesets",
                           "signer_environment", "publication_environment"}, "activation policy")
    require(type(policy["schema"]) is int and policy["schema"] == 1, "Invalid activation policy identity")
    rulesets = policy["controls_rulesets"]
    object_fields(rulesets, {"updates", "history"}, "controls rulesets")
    for spec in rulesets.values():
        object_fields(spec, {"id", "updated_at"}, "ruleset revision")
        require(positive_int(spec["id"]), "Invalid audited ruleset identity")
        ruleset_revision(spec["updated_at"])
    require(rulesets["updates"]["id"] != rulesets["history"]["id"], "Controls rulesets must be distinct")
    require(policy["signer_environment"] == "novaos-build100-original-key-rehearsal"
            and policy["publication_environment"] == "novaos-production-publication", "Unexpected credential custody")
    require(git(repo, "show", f"{controls}:{WORKFLOW}") == git(repo, "show", f"{controls}:{TEMPLATE_PATH}"),
            "Active workflow differs from the independently reviewed template")
    require(git(repo, "show", f"{controls}:.github/workflows/novaos-build104-recover-publication.yml") ==
            git(repo, "show", f"{controls}:docs/novaos2/release-controls/build104-recovery.template.yml"),
            "Recovery workflow differs from its reviewed template")
    return policy, sha256(raw).hexdigest()


def protected_controls(api, policy, head):
    branch = api.get(f"branches/{quote(BRANCH, safe='')}")
    require(branch.get("name") == BRANCH and branch.get("protected") is True
            and branch.get("commit", {}).get("sha") == head, "Release controls ref is unprotected or has moved")
    rules = api.get(f"rules/branches/{quote(BRANCH, safe='')}", per_page=100, page=1)
    rulesets = policy["controls_rulesets"]
    updates, history = rulesets["updates"]["id"], rulesets["history"]["id"]
    expected = {(updates, "update"), (history, "deletion"), (history, "non_fast_forward")}
    require(isinstance(rules, list) and len(rules) == len(expected)
            and {(rule.get("ruleset_id"), rule.get("type")) for rule in rules} == expected
            and all(rule.get("ruleset_source_type") == "Repository"
                    and same_repository({"id": REPO_ID, "full_name": rule.get("ruleset_source")})
                    and (rule.get("parameters") in (None, {}) or
                         (rule["type"] == "update" and rule["parameters"] == {"update_allows_fetch_and_merge": False}))
                    for rule in rules), "Effective branch protection differs from the audited release controls policy")
    for spec in rulesets.values():
        detail = api.get(f"rulesets/{spec['id']}")
        require(detail.get("id") == spec["id"] and detail.get("enforcement") == "active"
                and detail.get("target") == "branch" and detail.get("source_type") == "Repository"
                and same_repository({"id": REPO_ID, "full_name": detail.get("source")})
                and detail.get("conditions") == {"ref_name": {"include": [REF], "exclude": []}}
                and ruleset_revision(detail.get("updated_at")) == ruleset_revision(spec["updated_at"]),
                "Release branch ruleset revision differs from the independently audited policy")
    for key in ("signer_environment", "publication_environment"):
        env_name = policy[key]
        environment = api.get(f"environments/{env_name}")
        protection_rules = environment.get("protection_rules")
        require(environment.get("name") == env_name and environment.get("can_admins_bypass") is False
                and environment.get("deployment_branch_policy") == {"protected_branches": False, "custom_branch_policies": True}
                and isinstance(protection_rules, list) and [rule.get("type") for rule in protection_rules] == ["branch_policy"],
                f"Cannot establish restricted deployment policy for {env_name}")
        rows = api.get(f"environments/{env_name}/deployment-branch-policies", per_page=100)
        entries = page_items(rows, "branch_policies")
        expected = {BRANCH} if key == "signer_environment" else {BRANCH, "release-controls/novaos-build100", "main"}
        require(len(entries) == len(expected) and {item.get("name") for item in entries} == expected
                and all(item.get("type") == "branch" for item in entries), f"Unexpected deployable refs for {env_name}")


def verify_product(api, repo, intent, base):
    require(is_sha(base) and commit_tree(repo, intent["source"]) == intent["tree"]
            and commit_tree(repo, intent["controls"]) == intent["controls_tree"]
            and merge_base(repo, base, intent["source"]) == base, "Wrong candidate or controls Git objects")
    pr = api.get(f"pulls/{intent['pull_request']}")
    require(pr.get("number") == intent["pull_request"] and pr.get("id") == intent["pull_request_id"]
            and all(same_repository(pr.get(key, {}).get("repo")) for key in ("base", "head"))
            and pr["head"].get("sha") == intent["source"] and pr["base"].get("ref") == "main"
            and pr.get("draft") is False and positive_int(pr.get("user", {}).get("id")),
            "Product pull request identity, reviewed head or base differs")
    candidate = api.get(f"git/commits/{intent['source']}")
    require(candidate.get("sha") == intent["source"] and candidate.get("tree", {}).get("sha") == intent["tree"],
            "Hosted candidate tree differs")
    if intent["stage"] == REHEARSAL:
        require(pr.get("state") == "open" and pr.get("merged") is False and pr["base"].get("sha") == base,
                "Rehearsal requires the exact open product PR and frozen main")
        ref(api, pr["head"]["ref"], intent["source"])
        ref(api, "main", base)
    else:
        merge = intent["merge"]
        require(pr.get("state") == "closed" and pr.get("merged") is True and pr.get("merge_commit_sha") == merge
                and owner(pr.get("merged_by")) and commit_tree(repo, merge) == intent["tree"]
                and git(repo, "rev-list", "--parents", "-n", "1", merge).decode().split()
                == [merge, base, intent["source"]], "Product PR was not merged by the owner as the exact tested tree")
        hosted_merge = api.get(f"git/commits/{merge}")
        require(hosted_merge.get("sha") == merge and hosted_merge.get("tree", {}).get("sha") == intent["tree"]
                and [item.get("sha") for item in hosted_merge.get("parents", [])] == [base, intent["source"]],
                "Hosted merge Git objects do not match the release tree")
        ref(api, "main", merge)
    return pr


def audit_bytes(api, blob):
    require(is_sha(blob), "Missing immutable independent audit blob")
    record = api.get(f"git/blobs/{blob}")
    size = record.get("size")
    encoded = record.get("content")
    require(record.get("sha") == blob and record.get("encoding") == "base64" and type(size) is int
            and 0 < size <= 32 << 10 and isinstance(encoded, str) and len(encoded) <= 45 << 10,
            "Missing or invalid authenticated GitHub audit blob")
    raw = base64.b64decode(encoded.replace("\n", ""), validate=True)
    git_object = f"blob {len(raw)}\0".encode() + raw
    require(len(raw) == size and sha1(git_object, usedforsecurity=False).hexdigest() == blob,
            "Independent audit bytes differ from the authenticated Git object")
    return raw


def verify_audit(api, intent, policy, policy_digest, base, audit_blob, before):
    """Verify the report the authenticated owner accepted after inspecting the independent review."""
    raw = audit_bytes(api, audit_blob)
    digest = intent["technical_audit_sha256"]
    report = verified_payload(raw, digest, 32 << 10, "independent technical audit")
    object_fields(report, {"schema", "kind", "performed_read_only", "completed_at", "verdict",
                           "blocking_findings", "checks", "findings", "main_base", "activation_policy_sha256", "out_of_band_custody",
                           *STATIC_BINDINGS}, "independent technical audit")
    require(type(report["schema"]) is int and report["schema"] == 1
            and report["kind"] == "build104-independent-ai-technical-audit" and report["performed_read_only"] is True
            and timestamp(report["completed_at"], "technical audit completion") < before
            and report["verdict"] == "PASS" and report["blocking_findings"] == []
            and report["checks"] == dict.fromkeys(AUDIT_SCOPE, "PASS")
            and isinstance(report["findings"], list) and report["findings"]
            and all(isinstance(finding, str) and finding.strip() for finding in report["findings"]),
            "Independent audit must record a read-only technical review covering the release controls with no blockers")
    custody = report["out_of_band_custody"]
    object_fields(custody, {"verified_at", "repository_id", "branch", "active_rulesets", "update_bypass_actors",
                            "history_bypass_actors", "settings_snapshot_sha256", "signer_custody_model",
                            "isolation_follow_up_issue", "repository_signer_secret_names",
                            "environment_shadowing_secret_names"}, "independently verified custody")
    require(custody["signer_custody_model"] == "existing-repository-secrets-with-owner-accepted-residual-risk"
            and type(custody["isolation_follow_up_issue"]) is int and custody["isolation_follow_up_issue"] == 118
            and custody["repository_signer_secret_names"] == REPOSITORY_SIGNER_NAMES
            and custody["environment_shadowing_secret_names"] == [],
            "Independent audit must verify the approved repository signer custody and issue #118 deferral")
    verified_at = timestamp(custody["verified_at"], "authenticated custody verification")
    owner_bypass = [{"actor_id": OWNER_ID, "actor_type": "User", "bypass_mode": "always"}]
    require(custody["repository_id"] == REPO_ID and custody["branch"] == BRANCH
            and custody["active_rulesets"] == policy["controls_rulesets"] and custody["update_bypass_actors"] == owner_bypass
            and custody["history_bypass_actors"] == [] and is_sha(custody["settings_snapshot_sha256"], 64)
            and all(ruleset_revision(spec["updated_at"]) <= verified_at for spec in policy["controls_rulesets"].values())
            and verified_at <= timestamp(report["completed_at"], "technical audit completion"),
            "Independent audit lacks out-of-band custody and exact bypass configuration")
    fields = {key: intent[key] for key in STATIC_BINDINGS}
    require(report["main_base"] == base and report["activation_policy_sha256"] == policy_digest
            and all(report[key] == value for key, value in fields.items()), "Audit does not cover the tested release bindings")
    return {"blob": audit_blob, "completed_at": report["completed_at"], "sha256": digest}


def check_single_push(api, run, workflow_id):
    require(type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and owner(run.get("actor")) and owner(run.get("triggering_actor")),
            "Expected the authentic first-attempt owner push")
    related = paged_items(api, f"actions/workflows/{workflow_id}/runs", "workflow_runs", branch=BRANCH,
                          event="push", head_sha=run["head_sha"])
    require(len(related) == 1 and related[0]["id"] == run["id"] and related[0].get("head_sha") == run["head_sha"],
            "Approval commit was replayed or its unique owner push run cannot be established")


def verify_rehearsal(api, repo, intent, current, approval, audit, merged_at):
    from novaos_build104_signing_inputs import BUILD, BUILD_JOB, CLEANUP_JOB, DELETE, UPLOAD

    prior = marker(repo, approval["parent"])
    require(prior["stage"] == REHEARSAL and prior["parent"] == intent["controls"],
            "Production must immediately follow the original marker-only rehearsal approval")
    run = verified_run(api, intent["rehearsal_run"], current["workflow_id"], WORKFLOW, prior["owner_commit"],
                       prior["owner_tree"], BRANCH, "push")
    require(run["id"] != current["id"], "Rehearsal and production need distinct owner actions")
    rehearsal_completed = timestamp(run.get("updated_at"), "rehearsal completion")
    owner_merged = timestamp(merged_at, "authenticated owner merge")
    production_approved = timestamp(current.get("created_at"), "production approval")
    require(rehearsal_completed < owner_merged <= production_approved,
            "The authenticated owner merge must follow the completed rehearsal and precede production approval")
    check_single_push(api, run, current["workflow_id"])
    history = attempt_jobs(api, run)
    latest_job(api, run, BUILD_JOB, {BUILD, UPLOAD}, inventory=history)
    latest_job(api, run, CLEANUP_JOB, {DELETE}, inventory=history)
    job = latest_job(api, run, REHEARSAL_JOB, SIGN_STEPS | {REHEARSAL_UPLOAD}, inventory=history)
    pin = ArtifactPin(run["id"], 1, job["id"], intent["rehearsal_artifact"], intent["rehearsal_sha256"])
    data = artifact(api, run, job, pin, REHEARSAL_ARTIFACT, REHEARSAL_UPLOAD, {RECEIPT}, 256 << 10, exact_catalog=True)
    authority = {**intent, **prior, "owner_id": OWNER_ID, "run_id": run["id"], "workflow_id": run["workflow_id"]}
    receipt = parse(data[RECEIPT])
    require(receipt.get("audit") == audit and receipt.get("rehearsal") is None,
            "Rehearsal audit differs from the production release audit or references another rehearsal")
    verify_upgrade(receipt, authority, run_id=run["id"], source=intent["source"], stage=REHEARSAL)
    return {"run": run["id"], "job": job["id"], "artifact": pin.artifact, "sha256": pin.sha256}


EVIDENCE_DIGEST = '746be848c1dd77cee6426faa73a9f98ce9781b8958d78d56fa3bd164d816e734'
COMBINED = ArtifactPin(49232916117, 1, 151460853225, 16725798249, "d2c9bdb4b6364a2ca4b80b893a4f5c837cfe5acd5e68a5fda0d3356fed052184")
COMBINED_SOURCE = '5faf4bad4db96821f49287a96c64a8e61ce369bb'
COMBINED_TREE = 'd97995180370495074c824dd15dbe4888fb73bc2'


def verify_inputs(api, repo, controls):
    require(COMBINED is not None and is_sha(EVIDENCE_DIGEST, 64)
            and is_sha(COMBINED_SOURCE) and is_sha(COMBINED_TREE),
            "Build 104 unsigned evidence must be complete before admission")
    raw = git(repo, "show", f"{controls}:{EVIDENCE_PATH}")
    require(sha256(raw).hexdigest() == EVIDENCE_DIGEST, "Unsigned evidence differs")
    run = verified_run(api, COMBINED.run, None, ".github/workflows/novaos-build104-unsigned-evidence.yml",
                       COMBINED_SOURCE, COMBINED_TREE,
                       "review/novaos-build104-unsigned-evidence", "push")
    require(run["run_attempt"] == 1 and owner(run["actor"]) and owner(run["triggering_actor"]),
            "Unsigned verification identity changed")
    upload = "Retain verified unsigned evidence"
    job = latest_job(api, run, "verify", {upload, "Verify evidence binding regressions", "Verify exact unsigned Android evidence"})
    require(job["id"] == COMBINED.job, "Combined evidence job changed")
    data = artifact(api, run, job, COMBINED, "novaos-build104-unsigned-attempt-1", upload,
                    {"build104-unsigned.json"}, 64 << 10, exact_catalog=True)
    require(data["build104-unsigned.json"] == raw, "Combined evidence was replaced")
    pins = parse(raw)
    debug = pins["populated_debug"]
    cert = pins["certification"]
    require(unsigned(api, repo, focused_run=cert["focused"]["run"], security_run=cert["security_shards"]["run"],
                     debug_run=debug["run"], controls=debug["controls"], controls_tree=debug["controls_tree"]) == raw,
            "Unsigned evidence no longer reproduces from the exact archived results")
    return cert


def bindings(api, repo, controls):
    cert = verify_inputs(api, repo, controls)
    product = api.get("pulls/127")
    return dict(schema=1, stage=REHEARSAL, release_version="2.3.0", version_code=104, previous_version_code=103,
                pull_request=127, pull_request_id=product["id"], source=cert["source"], tree=cert["tree"],
                controls=controls, controls_tree=commit_tree(repo, controls), security_evidence_sha256=EVIDENCE_DIGEST)


def digest_intent(intent):
    verify_intent(intent, intent["stage"])
    return sha256(canonical(intent).encode()).hexdigest()


def production_intent(api, prior, intent, workflow_id):
    rows = paged_items(api, f"actions/workflows/{workflow_id}/runs", "workflow_runs", branch=BRANCH,
                       event="push", head_sha=prior["owner_commit"])
    require(len(rows) == 1 and rows[0]["conclusion"] == "success", "Expected one successful rehearsal")
    run_id = rows[0]["id"]
    records = paged_items(api, f"actions/runs/{run_id}/artifacts", "artifacts")
    require(len(records) == 1 and records[0]["name"] == REHEARSAL_ARTIFACT and not records[0]["expired"]
            and records[0]["digest"].startswith("sha256:"), "Rehearsal must retain only its original receipt")
    return dict(intent, stage=PRODUCTION, merge=api.get("pulls/127")["merge_commit_sha"], rehearsal_run=run_id,
                rehearsal_artifact=records[0]["id"], rehearsal_sha256=records[0]["digest"][7:])


def authority(api, repo, run, approval, live_head, *, publication=False):
    prior = approval if approval["stage"] == REHEARSAL else marker(repo, approval["parent"])
    require(prior["stage"] == REHEARSAL and (not publication or approval["stage"] == PRODUCTION),
            "Expected a unique rehearsal followed by production")
    controls, blob = prior["parent"], prior["review_blob"]
    policy, policy_digest = read_policy(repo, controls)
    protected_controls(api, policy, live_head)
    before = timestamp(run["created_at"], "approval")
    intent = bindings(api, repo, controls)
    intent["technical_audit_sha256"] = sha256(audit_bytes(api, blob)).hexdigest()
    require(digest_intent(intent) == prior["intent_sha256"], "Owner review does not bind the exact report")
    audit = verify_audit(api, intent, policy, policy_digest, BASELINE_SOURCE, blob, before)
    if approval["stage"] == PRODUCTION:
        intent = production_intent(api, prior, intent, run["workflow_id"])
    require(digest_intent(intent) == approval["intent_sha256"], "Owner authorization does not match this stage")
    product = verify_product(api, repo, intent, BASELINE_SOURCE)
    baseline_state(api)
    if not publication:
        require_unused_tag(api)
    rehearsal = (verify_rehearsal(api, repo, intent, run, approval, audit, product["merged_at"])
                 if approval["stage"] == PRODUCTION else None)
    ref(api, BRANCH, live_head)
    require(verify_product(api, repo, intent, BASELINE_SOURCE) == product and api.get(f"actions/runs/{run['id']}") == run,
            "Product or release run changed during admission")
    check_single_push(api, run, run["workflow_id"])
    protected_controls(api, policy, live_head)
    return {**intent, **approval, "audit": audit, "owner_id": OWNER_ID, "workflow_id": run["workflow_id"],
            "run_id": run["id"], "build_source": intent.get("merge", intent["source"]), "rehearsal": rehearsal}


def hosted(repo, *, publication=False):
    env = os.environ
    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    approval = marker(repo, head)
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, approval["owner_tree"], BRANCH, "push", running=True)
    verify_owner_push(env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()), run, api.get(f"git/ref/heads/{BRANCH}"), approval)
    check_single_push(api, run, run["workflow_id"])
    return authority(api, repo, run, approval, head, publication=publication)


def preflight(api, repo, run_id):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(not set(MARKERS.values()) & tree_entries(repo, tree).keys(), "Preflight must run before either owner approval marker exists")
    run = verified_run(api, run_id, None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    check_single_push(api, run, run["workflow_id"])
    policy, digest = read_policy(repo, head)
    protected_controls(api, policy, head)
    intent = bindings(api, repo, head)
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
    try:
        if args.preflight:
            require(args.receipt is None, "Preflight writes its read-only findings to the job log")
            print(canonical(preflight(GitHub(os.environ["GH_TOKEN"]), args.repository, int(os.environ["GITHUB_RUN_ID"]))))
            return
        require(args.receipt is not None, "Release admission requires an output receipt path")
        encoded = canonical(hosted(args.repository)) + "\n"
        if args.recheck:
            require(args.receipt.read_text() == encoded, "Read-only admission changed before original-key access")
        else:
            with args.receipt.open("x") as stream:
                stream.write(encoded)
    except (BadZipFile, HTTPError, KeyError, OSError, subprocess.SubprocessError, TypeError, ValueError) as error:
        parser.exit(1, f"Build 104 release admission failed: {error}\n")


if __name__ == "__main__":
    main()
