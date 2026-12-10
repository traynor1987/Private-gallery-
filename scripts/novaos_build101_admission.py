"""Read-only hosted admission for the Build 101 release workflow.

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
import novaos_build101_debug_upgrade as debug_upgrade
from novaos_build101_receipts import (
    RECEIPT, REHEARSAL_ARTIFACT, REHEARSAL_JOB, REHEARSAL_UPLOAD, SIGN_STEPS, artifact, attempt_jobs,
    authenticated_archive, latest_job, page_items, paged_items, parse, verified_run, verify_upgrade,
)
from novaos_build101_release_assets import BASELINE_SOURCE, baseline_state, require_unused_tag
from novaos_release_dispatch import (
    BRANCH, MARKERS, OWNER_ID, PRODUCTION, REF, REHEARSAL, WORKFLOW, marker, marker_intent, owner, verify_owner_push,
)
from novaos_security_shard_evidence import BINDINGS, MANDATORY_STEPS, WORKFLOW_PATH, artifact_name, job_name
from novaos_security_shards import SHARDS

POLICY_PATH = "docs/novaos2/release-controls/build101-active-policy.json"
TEMPLATE_PATH = "docs/novaos2/release-controls/build101-release.template.yml"
EVIDENCE_PATH = "docs/novaos2/release-controls/build101-release-evidence.json"
AGGREGATE_JOB = "Aggregate Android 17 security shards"
AGGREGATE_STEPS = {"Authenticate and aggregate security evidence", "Retain aggregate evidence"}
PREPARE = "Prepare shared Android 17 security inputs"
PREPARE_STEPS = {"Require verified focused preview", "Build and check exact-source debug artifacts", "Run host security gates",
                 "Discover exact APK tests and verify ARM64 runtime", "Verify and plan shared security inputs", "Retain shared security inputs"}
PREVIEW_WORKFLOW = ".github/workflows/novaos-build101-preview.yml"
PREVIEW_JOB = "Build 101 fictional Android preview"
PREVIEW_RUN = "Run focused Build 101 Android preview"
PREVIEW_UPLOAD = "Retain verified fictional Android screenshots"
PREVIEW_ARTIFACT = "novaos-build101-fictional-preview"
PREVIEW_SCREENSHOTS = {"cover-conversations.png", "cover-thread.png", "cover-hidden.png", "cover-revealed.png", "inner-dark.png"}
COMPANIONS = {
    "final_four": ("Build 101 final-four API 37 reproduction", "final-four", "Retain final-four API 37 evidence",
                   {"Verify shared companion inputs", "Run final-four on isolated Android 17", "Remove final-four WireGuard fixture",
                    "Verify final-four API 37 evidence"}),
    "focused_companion": ("Build 101 focused API 37 companion", "focused-companion", "Retain focused API 37 companion evidence",
                          {"Verify shared companion inputs", "Run Wave A API 37 visuals and timings", "Run isolated What’s Up API 37 cases",
                           "Run isolated Guardian API 37 cases", "Run isolated Intelligence API 37 cases",
                           "Verify focused API 37 companion evidence"}),
    "focused_comparison": ("Build 101 prepared API 37 comparison", "focused-comparison", "Retain prepared API 37 comparison evidence",
                           {"Verify shared companion inputs", "Run prepared API 37 comparison", "Verify prepared API 37 comparison evidence"}),
}
SECURITY_BRANCH = "review/novaos-build101-security"
LANES = {"focused", "populated_debug", "security_shards", *COMPANIONS}
STATIC_BINDINGS = ("pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
                   "security_evidence_sha256")
AUDIT_SCOPE = {"owner_authorization", "artifact_provenance", "signer_custody", "replay_prevention",
               "populated_rehearsal", "production_upgrade_and_updater", "cleanup_and_recovery"}
REPOSITORY_SIGNER_NAMES = sorted(
    f"PRIVATE_GALLERY_SIGNING_{suffix}"
    for suffix in ("KEYSTORE_BASE64", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
)
AUDIT_TASK_URL = re.compile(r"https://chatgpt\.com/c/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")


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
    """Verify the report the authenticated owner accepted after inspecting the original separate task."""
    raw = audit_bytes(api, audit_blob)
    digest = intent["technical_audit_sha256"]
    report = verified_payload(raw, digest, 32 << 10, "independent technical audit")
    object_fields(report, {"schema", "kind", "task_url", "performed_read_only", "completed_at", "verdict",
                           "blocking_findings", "checks", "findings", "main_base", "activation_policy_sha256", "out_of_band_custody",
                           *STATIC_BINDINGS}, "independent technical audit")
    task = report["task_url"]
    require(type(report["schema"]) is int and report["schema"] == 1
            and report["kind"] == "build101-independent-ai-technical-audit" and report["performed_read_only"] is True
            and isinstance(task, str) and AUDIT_TASK_URL.fullmatch(task)
            and task.rsplit("/", 1)[-1] != "00000000-0000-0000-0000-000000000000"
            and timestamp(report["completed_at"], "technical audit completion") < before
            and report["verdict"] == "PASS" and report["blocking_findings"] == []
            and report["checks"] == dict.fromkeys(AUDIT_SCOPE, "PASS")
            and isinstance(report["findings"], list) and report["findings"]
            and all(isinstance(finding, str) and finding.strip() for finding in report["findings"]),
            "Independent audit must record a separate read-only AI task covering the release controls with no blockers")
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
    return {"blob": audit_blob, "task_url": task, "completed_at": report["completed_at"], "sha256": digest}


def check_single_push(api, run, workflow_id):
    require(type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and owner(run.get("actor")) and owner(run.get("triggering_actor")),
            "Expected the authentic first-attempt owner push")
    related = paged_items(api, f"actions/workflows/{workflow_id}/runs", "workflow_runs", branch=BRANCH,
                          event="push", head_sha=run["head_sha"])
    require(len(related) == 1 and related[0]["id"] == run["id"] and related[0].get("head_sha") == run["head_sha"],
            "Approval commit was replayed or its unique owner push run cannot be established")


def load_evidence_plan(raw, intent):
    evidence = verified_payload(raw, intent["security_evidence_sha256"], 32 << 10, "release evidence plan")
    object_fields(evidence, {"schema", "source", "tree", "main_base", *LANES}, "evidence plan")
    require(type(evidence["schema"]) is int and evidence["schema"] == 1 and evidence["source"] == intent["source"]
            and evidence["tree"] == intent["tree"] and is_sha(evidence["main_base"]),
            "Release evidence plan does not bind the exact candidate and main")
    for name in LANES:
        row = evidence[name]
        object_fields(row, {"workflow_id", "workflow", "workflow_sha256", "branch", "run", "job", "attempt", "id",
                            "sha256", "job_name", "artifact_name", "upload_step", "required_steps"}, f"{name} evidence pin")
        require(all(positive_int(row[key]) for key in ("workflow_id", "run", "job", "attempt", "id"))
                and is_sha(row["sha256"], 64) and is_sha(row["workflow_sha256"], 64)
                and re.fullmatch(r"\.github/workflows/[a-z0-9_-]+\.yml", row["workflow"])
                and re.fullmatch(r"review/novaos-build101[a-z0-9-]*", row["branch"])
                and isinstance(row["required_steps"], list) and len(set(row["required_steps"])) >= 2
                and row["upload_step"] in row["required_steps"], f"Invalid exact {name} Actions pins")
    require(len({evidence[lane]["id"] for lane in LANES}) == len(LANES)
            and len({evidence[lane]["job"] for lane in LANES}) == len(LANES), "Release evidence lanes reused an artifact or job")
    shared = ("run", "workflow", "workflow_id", "workflow_sha256", "branch")
    require(all(evidence[name][field] == evidence["security_shards"][field] for name in COMPANIONS for field in shared),
            "The final-four, focused and comparison companion jobs must share the authenticated security run")
    return evidence


def check_shards(api, run, report, focused, history):
    require(all(is_sha(report.get(f"{field}_sha256"), 64) for field in (
        "plan", "baseline", "discovery", "app", "instrumentation", "toolchain")), "Shard summary omits an exact prepared input")
    require(type(report.get("jvm_cases")) is int and report["jvm_cases"] >= 799, "JVM case inventory regressed")
    rows = report["shards"]
    require(isinstance(rows, list) and [row.get("shard") for row in rows] == list(range(1, SHARDS + 1)),
            "Shard summary must contain eight distinct ordered results")
    catalog = paged_items(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    preview = report["focused_preview"]
    require(preview == {"source": report["source"], "tree": report["tree"], "run_id": focused["run"], "job_id": focused["job"],
                        "artifact_id": focused["id"], "artifact_digest": f"sha256:{focused['sha256']}",
                        "screenshots": sorted(PREVIEW_SCREENSHOTS)}, "Shard prerequisite is not the authenticated focused preview")
    prep = report["prepare"]
    prepare_job = latest_job(api, run, PREPARE, PREPARE_STEPS, inventory=history)
    prep_matches = [item for item in catalog if item["name"] == f"novaos-security-inputs-attempt-{prep['attempt']}"]
    require(prep["job_id"] == prepare_job["id"] and prep["attempt"] == prepare_job["run_attempt"] and len(prep_matches) == 1
            and prep_matches[0]["id"] == prep["artifact_id"] and prep_matches[0]["digest"] == prep["artifact_digest"]
            and prep_matches[0]["expired"] is False, "Missing or stale shared security input provenance")
    for row in rows:
        number = row["shard"]
        job = latest_job(api, run, job_name(number), MANDATORY_STEPS, inventory=history)
        previous = [item for item in catalog if item["name"] == artifact_name(number, row["attempt"])]
        require(row["job_id"] == job["id"] and row["attempt"] == job["run_attempt"] and len(previous) == 1
                and previous[0]["id"] == row["artifact_id"] and previous[0]["digest"] == row["artifact_digest"]
                and previous[0]["expired"] is False and positive_int(row["android_cases"]),
                f"Shard {number} summary is stale, incomplete or does not match GitHub provenance")
    require(report.get("android_cases") == sum(row["android_cases"] for row in rows)
            and report["android_cases"] >= 1325, "Android case inventory regressed")


def compare_companion(receipt, common, run_id, attempt, name):
    require(receipt.get("run_id") == run_id and type(receipt.get("attempt")) is int and receipt["attempt"] == attempt
            and all(receipt.get(key) == common[key] for key in (*BINDINGS, "plan_sha256")),
            f"{name} evidence differs from the exact security run and shared APKs, plan or toolchain")


def verify_evidence(api, repo, intent, evidence):
    common = None
    runs = {}
    for name in ("security_shards", *sorted(LANES - {"security_shards"})):
        row = evidence[name]
        output_name = row["artifact_name"]
        if name == "security_shards":
            require(row["workflow"] == WORKFLOW_PATH and row["branch"] == SECURITY_BRANCH and row["job_name"] == AGGREGATE_JOB
                    and row["upload_step"] == "Retain aggregate evidence" and AGGREGATE_STEPS <= set(row["required_steps"])
                    and output_name == f"novaos-security-aggregate-attempt-{row['attempt']}",
                    "Required Android 17 shard aggregation contract differs")
        if name == "focused":
            require(row["workflow"] == PREVIEW_WORKFLOW and row["job_name"] == PREVIEW_JOB and output_name == PREVIEW_ARTIFACT
                    and row["upload_step"] == PREVIEW_UPLOAD and {PREVIEW_RUN, PREVIEW_UPLOAD} <= set(row["required_steps"]),
                    "Required focused preview workflow contract differs")
        if name == "populated_debug":
            require(row["workflow"] == debug_upgrade.WORKFLOW and row["branch"] == debug_upgrade.BRANCH
                    and row["job_name"] == debug_upgrade.JOB and output_name == debug_upgrade.ARTIFACT
                    and row["attempt"] == 1 and row["upload_step"] == debug_upgrade.UPLOAD
                    and debug_upgrade.STEPS <= set(row["required_steps"]), "Required populated debug upgrade workflow contract differs")
        if name in COMPANIONS:
            label, suffix, upload, steps = COMPANIONS[name]
            require(row["workflow"] == WORKFLOW_PATH and row["branch"] == SECURITY_BRANCH and row["job_name"] == label
                    and row["upload_step"] == upload and steps | {upload} <= set(row["required_steps"])
                    and output_name == f"novaos-build101-{suffix}-attempt-{row['attempt']}",
                    f"Required {name} workflow contract differs")
        identity = (row["run"], row["workflow_id"], row["workflow"], row["workflow_sha256"], row["branch"])
        if identity not in runs:
            workflow_bytes = git(repo, "show", f"{intent['source']}:{row['workflow']}")
            require(sha256(workflow_bytes).hexdigest() == row["workflow_sha256"], "CI workflow bytes differ from audit")
            run = verified_run(api, row["run"], row["workflow_id"], row["workflow"], intent["source"], intent["tree"],
                               row["branch"], "push")
            candidates = paged_items(api, f"actions/workflows/{row['workflow_id']}/runs", "workflow_runs", branch=row["branch"],
                                     event="push", head_sha=intent["source"])
            require(len(candidates) == 1 and candidates[0]["id"] == run["id"], "CI lane has an unexpected additional run for this source")
            runs[identity] = run, attempt_jobs(api, run)
        run, history = runs[identity]
        job = latest_job(api, run, row["job_name"], row["required_steps"], inventory=history)
        require(job["id"] == row["job"] and job["run_attempt"] == row["attempt"], "An exact CI job was superseded")
        pin = ArtifactPin(run["id"], row["attempt"], job["id"], row["id"], row["sha256"])
        if name == "focused":
            from collect_novaos_security_shards import read_preview

            validate = partial(read_preview, source=intent["source"], tree=intent["tree"])
            artifact(api, run, job, pin, output_name, row["upload_step"], {RECEIPT} | PREVIEW_SCREENSHOTS,
                     64 << 20, extra_members=True, validate_archive=validate)
            continue
        if name == "populated_debug":
            data = artifact(api, run, job, pin, output_name, row["upload_step"], debug_upgrade.ARCHIVE_MEMBERS, 2 << 20)
            receipt = debug_upgrade.verify(data, intent["source"], intent["tree"], run["id"])
            focused = evidence["focused"]
            expected = {"run_id": focused["run"], "job_id": focused["job"], "artifact_id": focused["id"],
                        "artifact_digest": f"sha256:{focused['sha256']}"}
            require(all(receipt["focused_preview"][key] == value for key, value in expected.items()),
                    "Populated debug upgrade used a different focused preview")
            continue
        if name in COMPANIONS:
            from novaos_security_companions import verify_archive

            raw, metadata = authenticated_archive(api, run, job, pin, output_name, row["upload_step"], 256 << 20)
            compare_companion(verify_archive(raw, metadata, name), common, run["id"], row["attempt"], name)
            continue
        data = artifact(api, run, job, pin, output_name, row["upload_step"], {RECEIPT}, 1 << 20)
        receipt = parse(data[RECEIPT])
        require(type(receipt.get("schema")) is int and receipt["schema"] == 1
                and receipt.get("source") == intent["source"] and receipt.get("tree") == intent["tree"],
                f"Invalid {name} exact-source receipt")
        require(receipt.get("decision") == "PASS" and receipt.get("run_id") == run["id"] and receipt.get("attempt") == row["attempt"],
                f"Invalid {name} exact-job receipt")
        check_shards(api, run, receipt, evidence["focused"], history)
        common = receipt
    require(all(api.get(f"actions/runs/{run['id']}") == run for run, _ in runs.values()),
            "A required CI run changed while gathering the complete release evidence")


def verify_rehearsal(api, repo, intent, current, approval, audit, merged_at):
    from novaos_build101_signing_inputs import BUILD, BUILD_JOB, CLEANUP_JOB, DELETE, UPLOAD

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


def admit(api, repo, env, event, intents, evidence_bytes, audit_blob, *, publication=False):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    approval = marker(repo, head)
    intent = marker_intent(approval, intents)
    policy, policy_digest = read_policy(repo, intent["controls"])
    run_id = int(env.get("GITHUB_RUN_ID", "0"))
    require(positive_int(run_id) and is_sha(audit_blob), "Missing release run or independent audit identity")
    run = verified_run(api, run_id, None, WORKFLOW, head, approval["owner_tree"], BRANCH, "push", running=True)
    workflow_id = run["workflow_id"]
    verify_owner_push(env, event, run, api.get(f"git/ref/heads/{BRANCH}"), approval)
    require(not publication or intent["stage"] == PRODUCTION, "Publication requires the separate production approval commit")
    check_single_push(api, run, workflow_id)
    protected_controls(api, policy, head)
    evidence = load_evidence_plan(evidence_bytes, intent)
    base = evidence["main_base"]
    product = verify_product(api, repo, intent, base)
    before = timestamp(run.get("created_at"), "release approval push")
    audit = verify_audit(api, intent, policy, policy_digest, base, audit_blob, before)
    baseline_state(api)
    if not publication:
        require_unused_tag(api)
    verify_evidence(api, repo, intent, evidence)
    rehearsal = (verify_rehearsal(api, repo, intent, run, approval, audit, product.get("merged_at"))
                 if intent["stage"] == PRODUCTION else None)
    ref(api, BRANCH, head)
    require(verify_product(api, repo, intent, base) == product and api.get(f"actions/runs/{run_id}") == run
            and verify_audit(api, intent, policy, policy_digest, base, audit_blob, before) == audit,
            "Product, owner approval or technical audit changed during admission")
    check_single_push(api, run, workflow_id)
    protected_controls(api, policy, head)
    return {**intent, **approval, "audit": audit, "owner_id": OWNER_ID, "workflow_id": workflow_id,
            "run_id": run_id, "build_source": intent.get("merge", intent["source"]), "rehearsal": rehearsal}


def hosted(repo, *, publication=False):
    env = os.environ
    intents = {REHEARSAL: env.get("NOVAOS_BUILD101_REHEARSAL_INTENT", "").encode(),
               PRODUCTION: env.get("NOVAOS_BUILD101_PRODUCTION_INTENT", "").encode()}
    evidence = git(repo, "show", f"HEAD:{EVIDENCE_PATH}")
    return admit(GitHub(env.get("GH_TOKEN", "")), repo, env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()),
                 intents, evidence, env.get("NOVAOS_BUILD101_AUDIT_BLOB", ""),
                 publication=publication)


def preflight(api, repo, run_id):
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(not set(MARKERS.values()) & tree_entries(repo, tree).keys(),
            "Preflight must run before either owner approval marker exists")
    run = verified_run(api, run_id, None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    require(run.get("run_attempt") == 1, "Expected the original controls activation run")
    policy, policy_digest = read_policy(repo, head)
    protected_controls(api, policy, head)
    raw = git(repo, "show", f"{head}:{EVIDENCE_PATH}")
    plan = parse(raw)
    product = api.get("pulls/122")
    intent = {"stage": REHEARSAL, "pull_request": 122, "pull_request_id": product["id"],
              "source": plan["source"], "tree": plan["tree"], "controls": head, "controls_tree": tree,
              "security_evidence_sha256": sha256(raw).hexdigest()}
    evidence = load_evidence_plan(raw, intent)
    require(evidence["main_base"] == BASELINE_SOURCE, "Preflight baseline differs from published Build 100")
    verify_product(api, repo, intent, BASELINE_SOURCE)
    baseline_state(api)
    require_unused_tag(api)
    verify_evidence(api, repo, intent, evidence)
    protected_controls(api, policy, head)
    return {"controls": head, "controls_tree": tree, "workflow_id": run["workflow_id"],
            "activation_policy_sha256": policy_digest, "security_evidence_sha256": intent["security_evidence_sha256"]}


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
        parser.exit(1, f"Build 101 release admission failed: {error}\n")


if __name__ == "__main__":
    main()
