"""Final Build 114 release. Publish only byte-identical, originally signed rehearsal APK."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import re
import shutil

from collect_novaos_whats_up_pr_first import GitHub, canonical, ref
from novaos_build100_baseline import APK, CHECKSUM, METADATA, digest_file
from novaos_build100_evidence import ArtifactPin, positive_int
from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries
from novaos_build100_manual_audit import timestamp
from novaos_build104_admission import audit_bytes, check_single_push, protected_controls, verify_product
from novaos_build104_dispatch import PRODUCTION, verify_owner_push
from novaos_build104_receipts import attempt_jobs, latest_job, paged_items, parse, verified_run
from novaos107_rehearsal_artifact import artifact
from novaos_build114_rehearsal_admission import (
    OWNER_ID, activated_preflight as rehearsal_preflight, audit, bindings, marker as rehearsal_marker, read_policy,
)
from novaos_build114_rehearsal_pins import *
from novaos_build114_rehearsal_inputs import (
    APP_JOB_NAME, APP_UPLOAD, APP_NAME,
    preparation, prepare_receipts, same_digest, verify_unsigned,
)
from novaos_build114_rehearsal_receipt import verify_rehearsal_receipt
from novaos_build114_rehearsal_runtime import BRANCH, WORKFLOW, check_original_signature
from novaos_build114_release_assets import (
    BASELINE_CODE, CODE, CANDIDATE_TAG as TAG, PUBLISHED_RELEASE, VERSION, baseline_state,
    expected_metadata, require_unused_tag, verify_assets,
)
from verify_signed_upgrade1711 import verify as verify_payload
import publish_verified_novaos as stable

# Must be bound from the actual protected Build 114 rehearsal and authenticated owner merge.
MERGE = "b1651b17e72cfc71ca10ad2cfed4848ee91de998"
REHEARSAL_HEAD = "b52ea60f9e1934b0b4c1961e21a4d1dc012189ba"
REHEARSAL_TREE = "e9cb903653c738e005b262ffb94c8c1acfd2df95"
REHEARSAL = ArtifactPin(53302336867, 1, 165071035707, 18468410547, "ffd75d27473fbfb08ae78a5f6e431606fa10b25d14073a5a5bf0ec703665bf1c")
REHEARSAL_RECEIPT = "57ed3cc7a9c6855997650300c219c480981ef43db528a0b373c4b61f7d5abfca"
REHEARSED_SIGNED = "737157b8627fcfb1cf20dc039abe43c95f45e249aee971ab3815524eeb9e6871"
MARKER = ".novaos-build114-production-approval"
TEMPLATE = "docs/novaos2/release-controls/build114-production.template.yml"
WORKFLOW_ID = 448671505
PREFLIGHT_JOB = "Identify approval or verify live Build 114 controls"
PREFLIGHT_STEPS = {"Require reviewed release interfaces", "Determine whether the exact Git tree contains an owner marker",
                   "Verify the deployed controls and reused evidence"}
SIGN_JOB = "Build 114 byte-identical original-key signing"
UPLOAD = "Retain only verified production inputs"
ARTIFACT = "novaos-build114-verified-production"
MEMBERS = {APK, CHECKSUM, METADATA, "notes.md", "receipt.json"}
AUDIT_CHECKS = {"owner_authorization", "exact_merge_and_rehearsal", "original_key_custody",
                "byte_identical_signing", "archive_provenance_and_cleanup", "stable_publication_and_live_update"}
REHEARSAL_STEPS = {
    "Authenticate the protected job and owner approval commit",
    "Authenticate and verify the exact unsigned preparation artifact",
    "Recheck the owner approval and exact unsigned inputs",
    "Sign with the original production certificate for the receipt-only rehearsal",
    "Verify both signed payloads match the prepared bytes and original certificate",
    "Exercise populated Build 113 to 114 update",
    "Retain only the populated rehearsal receipt",
    "Remove disposable key, APK and device files",
}
SIGN_STEPS = {
    "Authenticate production approval", "Retrieve the exact unsigned application",
    "Recheck approval and unsigned bytes", "Sign with the original production certificate",
    "Stage byte-identical verified production inputs", UPLOAD, "Remove all local signing inputs",
}

def require_production_pins():
    require(all(is_sha(x) for x in (MERGE,REHEARSAL_HEAD,REHEARSAL_TREE))
            and isinstance(REHEARSAL,ArtifactPin) and positive_int(REHEARSAL.run)
            and positive_int(REHEARSAL.job) and positive_int(REHEARSAL.artifact)
            and REHEARSAL.attempt==1 and all(is_sha(x,64) for x in (REHEARSAL.sha256,REHEARSAL_RECEIPT,REHEARSED_SIGNED))
            and MERGE != PUBLISHED_BASELINE and REHEARSED_SIGNED not in (APP_SHA256,BASELINE_SHA256),
            "Build 114 production pins are not admitted")

def historical(api, repo, token):
    require_production_pins()
    prior = rehearsal_marker(repo, REHEARSAL_HEAD)
    require(prior["owner_tree"] == REHEARSAL_TREE, "Historical marker tree changed")
    policy, policy_digest = read_policy(repo, prior["parent"])
    old_run = verified_run(api, REHEARSAL.run, None, WORKFLOW, REHEARSAL_HEAD, REHEARSAL_TREE, BRANCH, "push")
    check_single_push(api, old_run, old_run["workflow_id"])
    old = bindings(api, repo, prior["parent"], token)
    rehearsal_preflight(api, prior["parent"], old["controls_tree"],
                        timestamp(old_run["created_at"], "historical authorization"), old_run["workflow_id"])
    old["technical_audit_sha256"] = sha256(audit_bytes(api, prior["review_blob"])).hexdigest()
    require(sha256(canonical(old).encode()).hexdigest() == prior["intent_sha256"],
            "Historical authorization does not bind the exact rehearsal")
    reviewed = audit(api, old, policy, policy_digest, prior["review_blob"],
                     timestamp(old_run["created_at"], "historical authorization"))
    authority = {**old, **prior, "audit": reviewed, "owner_id": OWNER_ID, "build_source": CANDIDATE,
                 "run_id": REHEARSAL.run, "workflow_id": old_run["workflow_id"], "rehearsal": None}
    job = latest_job(api, old_run, "Build 114 receipt-only populated rehearsal", REHEARSAL_STEPS)
    require(job["id"] == REHEARSAL.job and job["run_attempt"] == 1, "Wrong rehearsal job")
    data = artifact(api, old_run, job, REHEARSAL, "novaos-build114-rehearsal-receipt",
                    "Retain only the populated rehearsal receipt", {"receipt.json"}, 256 << 10, exact_catalog=True)
    receipt = parse(same_digest(data["receipt.json"], REHEARSAL_RECEIPT, "successful rehearsal receipt"))
    require(verify_rehearsal_receipt(receipt, authority) == REHEARSED_SIGNED,
            "Historical rehearsal did not establish the exact candidate")
    return old, policy, policy_digest, old_run

def readiness(api, repo, token, controls, live_head):
    old, policy, policy_digest, old_run = historical(api, repo, token)
    git(repo, "merge-base", "--is-ancestor", REHEARSAL_HEAD, controls)
    require(git(repo, "show", f"{controls}:{WORKFLOW}") == git(repo, "show", f"{controls}:{TEMPLATE}"),
            "Active release workflow differs from reviewed template")
    protected_controls(api, policy, live_head)
    intent = {**old, "stage": PRODUCTION, "controls": controls, "controls_tree": commit_tree(repo, controls),
              "merge": MERGE, "rehearsal_run": REHEARSAL.run, "rehearsal_artifact": REHEARSAL.artifact,
              "rehearsal_sha256": REHEARSAL.sha256, "rehearsal_receipt_sha256": REHEARSAL_RECEIPT,
              "rehearsed_signed_sha256": REHEARSED_SIGNED, "unsigned_sha256": APP_SHA256}
    del intent["technical_audit_sha256"]
    pr = verify_product(api, repo, intent, PUBLISHED_BASELINE)
    require(timestamp(old_run["updated_at"], "completed rehearsal") <
            timestamp(pr["merged_at"], "owner product merge"), "Merge predates successful rehearsal")
    baseline_state(api)
    protected_controls(api, policy, live_head)
    return intent, policy_digest

def activated_preflight(api, controls, tree, before):
    """Require the successful unique first-attempt owner activation, not an isolated draft or a replay."""
    rows = paged_items(api, f"actions/workflows/{WORKFLOW_ID}/runs", "workflow_runs",
                       branch=BRANCH, event="push", head_sha=controls)
    require(len(rows) == 1, "Missing or replayed deployed production preflight")
    run = verified_run(api, rows[0]["id"], WORKFLOW_ID, WORKFLOW, controls, tree, BRANCH, "push")
    check_single_push(api, run, WORKFLOW_ID)
    completed = timestamp(run["updated_at"], "deployed production preflight completion")
    require(completed < before, "Production approval predates completed deployed preflight")
    jobs = attempt_jobs(api, run)
    job = latest_job(api, run, PREFLIGHT_JOB, PREFLIGHT_STEPS, inventory=jobs)
    skipped = {"Authenticate the exact owner approval commit", SIGN_JOB, "Publish Build 114 and verify the live updater"}
    require(len(jobs) == 1 and set(jobs) == {1}
            and {row.get("name") for row in jobs[1]} == skipped | {PREFLIGHT_JOB}
            and len(jobs[1]) == 4
            and all(row.get("status") == "completed" and row.get("conclusion") == "skipped"
                    for row in jobs[1] if row.get("name") in skipped),
            "Deployed preflight must be marker-free and have no signing or publication jobs")
    return {"activation_run": run["id"], "activation_job": job["id"],
            "activation_completed_at": run["updated_at"]}


def approval(repo, head):
    lineage = git(repo, "rev-list", "--parents", "-n", "1", head).decode().split()
    require(len(lineage) == 2 and lineage[0] == head, "Expected single-parent approval")
    parent = lineage[1]
    tree = commit_tree(repo, head)
    before, after = tree_entries(repo, commit_tree(repo, parent)), tree_entries(repo, tree)
    require(changed_paths(before, after) == {MARKER} and MARKER not in before
            and after[MARKER].startswith("100644 blob "), "Only a new production marker is allowed")
    m = re.fullmatch(rb"approve ([a-f0-9]{64}) ([a-f0-9]{40})\n?", git(repo, "show", f"{head}:{MARKER}"))
    require(m is not None, "Missing exact production authorization")
    return {"stage": PRODUCTION, "owner_commit": head, "owner_tree": tree, "parent": parent,
            "intent_sha256": m[1].decode(), "review_blob": m[2].decode()}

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


def hosted(repo, env=os.environ, *, publication=False):
    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    record = approval(repo, head)
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, record["owner_tree"],
                       BRANCH, "push", running=True)
    verify_owner_push(env, parse(Path(env["GITHUB_EVENT_PATH"]).read_bytes()), run,
                      api.get(f"git/ref/heads/{BRANCH}"), record)
    check_single_push(api, run, run["workflow_id"])
    intent, policy_digest = readiness(api, repo, env["GH_TOKEN"], record["parent"], head)
    activation = activated_preflight(api, intent["controls"], intent["controls_tree"],
                                     timestamp(run["created_at"], "production approval run"))
    intent.update(activation)
    activation_completed = timestamp(activation["activation_completed_at"], "completed activation preflight")
    raw = audit_bytes(api, record["review_blob"])
    report = parse(raw)
    require(report.keys() == {"schema", "verdict", "performed_read_only", "completed_at", "intent",
                              "activation_policy_sha256", "checks", "findings", "blocking_findings", "out_of_band_custody"}
            and type(report["schema"]) is int and report["schema"] == 1 and report["verdict"] == "PASS"
            and report["performed_read_only"] is True and report["intent"] == intent
            and report["activation_policy_sha256"] == policy_digest
            and report["checks"] == dict.fromkeys(AUDIT_CHECKS, "PASS") and report["blocking_findings"] == []
            and isinstance(report["findings"], list) and bool(report["findings"])
            and all(isinstance(x, str) and x.strip() for x in report["findings"])
            and timestamp(api.get("pulls/161")["merged_at"], "owner merge") < activation_completed <
            timestamp(report["completed_at"], "technical review") <
            timestamp(run["created_at"], "approval run"), "Independent production review differs")
    policy, _ = read_policy(repo, rehearsal_marker(repo, REHEARSAL_HEAD)["parent"])
    verify_current_custody(report["out_of_band_custody"], policy,
                           activation_completed, timestamp(report["completed_at"], "technical review"))
    digest = sha256(raw).hexdigest()
    intent["technical_audit_sha256"] = digest
    require(sha256(canonical(intent).encode()).hexdigest() == record["intent_sha256"],
            "Production owner marker does not bind exact authorization")
    require(api.get(f"actions/runs/{run['id']}") == run, "Approval run changed during admission")
    if not publication:
        require_unused_tag(api)
    return {**intent, **record, "audit": {"blob": record["review_blob"], "sha256": digest,
            "completed_at": report["completed_at"]}, "owner_id": OWNER_ID,
            "workflow_id": run["workflow_id"], "run_id": run["id"], "build_source": CANDIDATE}

def preflight(repo, env):
    api = GitHub(env["GH_TOKEN"])
    head = git(repo, "rev-parse", "HEAD").decode().strip()
    tree = commit_tree(repo, head)
    require(MARKER not in tree_entries(repo, tree), "Preflight precedes marker")
    run = verified_run(api, int(env["GITHUB_RUN_ID"]), None, WORKFLOW, head, tree, BRANCH, "push", running=True)
    check_single_push(api, run, run["workflow_id"])
    intent, digest = readiness(api, repo, env["GH_TOKEN"], head, head)
    require_unused_tag(api)
    return {"intent": intent, "activation_policy_sha256": digest, "production_authority": False}

def collect(api, root, tools):
    authority = parse((root / "intake.json").read_bytes())
    require(hosted(Path.cwd()) == authority, "Changed production authority")
    run, app, fixture_run, fixture = preparation(api)
    application, _ = prepare_receipts(api,run,app,fixture_run,fixture)
    same_digest(application,APP_SHA256,"rehearsed unsigned app")
    with (root / "app-unsigned.apk").open("xb") as out:
        out.write(application)
    (root / "app-unsigned.apk").chmod(0o400)
    verify_unsigned(root / "app-unsigned.apk", tools)

def stage(root, tools):
    require_production_pins()
    authority = parse((root / "intake.json").read_bytes())
    verify_unsigned(root / "app-unsigned.apk", tools)
    signed = root / "candidate.apk"
    check_original_signature(tools, signed)
    verify_payload(root / "app-unsigned.apk", signed)
    require(digest_file(signed) == REHEARSED_SIGNED, "Signed APK differs from successfully populated rehearsal")
    assets = root / "publication"
    assets.mkdir(mode=0o700)
    shutil.copyfile(signed, assets / APK)
    (assets / CHECKSUM).write_text(f"{REHEARSED_SIGNED}  {APK}\n")
    (assets / METADATA).write_text(canonical(expected_metadata(REHEARSED_SIGNED, VERSION, CODE)) + "\n")
    (assets / "notes.md").write_text("NovaOS 2.6.11 Build 114 — qualified product update. Security evidence and populated original-key 113 to 114 upgrade rehearsal passed. Physical Fold acceptance remains subject to owner verification. Includes Companion authorised captured-message context and proactive notifications. Physical Fold and live-provider acceptance remain separate; no paid AI verification claimed.\n")
    (assets / "receipt.json").write_text(canonical({"authority": authority, "signed_sha256": REHEARSED_SIGNED,
                                                   "unsigned_sha256": APP_SHA256}) + "\n")
    verify_assets(assets, tools, REHEARSED_SIGNED, extras=("notes.md", "receipt.json"))

def publish(api, root, tools, artifact_id, archive_digest):
    require(positive_int(artifact_id) and is_sha(archive_digest, 64), "Missing signed transfer identity")
    authority = hosted(Path.cwd(), publication=True)
    run = verified_run(api, authority["run_id"], authority["workflow_id"], WORKFLOW, authority["owner_commit"],
                       authority["owner_tree"], BRANCH, "push", running=True)
    job = latest_job(api, run, SIGN_JOB, SIGN_STEPS)
    pin = ArtifactPin(run["id"], 1, job["id"], artifact_id, archive_digest)
    data = artifact(api, run, job, pin, ARTIFACT, UPLOAD, MEMBERS, 256 << 20, exact_catalog=True)
    require(parse(data["receipt.json"]) == {"authority": authority, "signed_sha256": REHEARSED_SIGNED,
                                             "unsigned_sha256": APP_SHA256}, "Signed receipt differs")
    assets = root / "assets"
    assets.mkdir(mode=0o700)
    for name in MEMBERS - {"receipt.json"}:
        (assets / name).write_bytes(data[name])
    verify_assets(assets, tools, REHEARSED_SIGNED, extras=("notes.md",))
    candidate = {"previous_release_id": PUBLISHED_RELEASE, "tag": TAG, "version_code": CODE,
                 "baseline_code": BASELINE_CODE, "baseline_sha256": BASELINE_SHA256,
                 "source": MERGE, "apk_sha256": REHEARSED_SIGNED}
    expected = {name: "sha256:" + digest_file(assets / name) for name in stable.ASSETS}
    def guard():
        require(hosted(Path.cwd(), publication=True) == authority, "Authority changed before promotion")
        ref(api, "main", MERGE)
        baseline_state(api)
        verify_assets(assets, tools, REHEARSED_SIGNED, extras=("notes.md",))
        require({name: "sha256:" + digest_file(assets / name) for name in stable.ASSETS} == expected,
                "Verified release bytes changed")
    guard()
    require_unused_tag(api)
    require(stable.find_release(TAG) is None and not stable.verify_tag(candidate, allow_missing=True),
            "Existing Build 114 release requires separately authorized recovery")
    stable.ensure_tag(candidate)
    print(stable.publish(candidate, assets, before_promote=guard))
    latest = stable.confirmed_release(TAG, expected, stable=True, release_id=candidate["release_id"],
                                      previous_release_id=PUBLISHED_RELEASE)
    candidate.update(release_id=latest["id"], asset_sha256={name: value[7:] for name, value in expected.items()})
    (root / "candidate.json").write_text(canonical(candidate) + "\n")

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("mode", choices=("preflight", "authorize", "collect", "recheck", "stage", "publish"))
    p.add_argument("root", type=Path, nargs="?")
    p.add_argument("--artifact", type=int)
    p.add_argument("--artifact-sha256")
    args = p.parse_args()
    if args.mode == "preflight":
        print(canonical(preflight(Path.cwd(), os.environ)))
        return
    root = args.root
    if args.mode == "authorize":
        with (root / "intake.json").open("x") as out:
            out.write(canonical(hosted(Path.cwd())) + "\n")
        return
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    if args.mode == "collect":
        collect(GitHub(os.environ["GH_TOKEN"]), root, tools)
    elif args.mode == "recheck":
        require(parse((root / "intake.json").read_bytes()) == hosted(Path.cwd()), "Authority changed")
        verify_unsigned(root / "app-unsigned.apk", tools)
    elif args.mode == "stage":
        stage(root, tools)
    elif args.mode == "publish":
        publish(GitHub(os.environ["GH_TOKEN"]), root, tools, args.artifact, args.artifact_sha256)

if __name__ == "__main__":
    main()

