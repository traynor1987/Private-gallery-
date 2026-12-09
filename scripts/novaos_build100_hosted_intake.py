"""Authenticate rehearsal inputs on the dedicated Build 100 controls ref."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import re
from tempfile import NamedTemporaryFile
from urllib.parse import quote
from zipfile import BadZipFile

from collect_novaos_whats_up_pr_first import GitHub, canonical, opened_record, ref
from novaos_build100_admission import API, same_repository
from novaos_build100_baseline import REPOSITORY
from novaos_build100_evidence import positive_int, unique_receipt_object
from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries
from novaos_build100_manual_audit import diff_sha256, timestamp
from novaos_build100_protected_evidence import MAIN, PR_ID, PR_NUMBER, SOURCE, TREE, collect


OWNER_ID = 16270479
OWNER_LOGIN = "traynor1987"
STAGED_CONTROLS = "76851a178d4a24a5ea1cbb3457dcfd071828f4b2"
BRANCH = "release-controls/novaos-build100"
REF = "refs/heads/" + BRANCH
BRANCH_RULES = {
    (29137557, "deletion"),
    (29137557, "non_fast_forward"),
    (29137569, "update"),
}
WORKFLOW_PATH = ".github/workflows/novaos-build100-protected.yml"
REVIEWED_WORKFLOW = "docs/novaos2/release-controls/hosted-rehearsal.template.yml"
WORKFLOW_ID = 443076032
MARKER = ".novaos-build100-rehearsal-authorization.json"
MARKER_MESSAGE = "[novaos-build100-rehearsal-authorization]"
STAGE = "populated_build99_to_100_rehearsal"
REPO_ID = 1374324372
AUDIT_BINDINGS = (
    "pull_request", "pull_request_id", "source", "tree", "controls_commit", "controls_tree", "controls_patch_sha256",
)


def user(record, expected_id):
    return (isinstance(record, dict) and positive_int(record.get("id"))
            and record["id"] == expected_id and record.get("type") == "User")


def owner(record):
    return user(record, OWNER_ID) and record.get("login") == OWNER_LOGIN


def parents(repository, commit):
    return git(repository, "rev-list", "--parents", "-n", "1", commit).decode().split()[1:]


def read_marker(repository, env, event):
    controls = event.get("before")
    sha = env.get("GITHUB_SHA")
    run_id = env.get("GITHUB_RUN_ID", "")
    require(is_sha(controls) and controls != STAGED_CONTROLS and is_sha(sha)
            and run_id.isascii() and run_id.isdecimal()
            and positive_int(int(run_id)), "Missing reviewed controls commit or actual workflow run")
    require(env.get("GITHUB_ACTIONS") == "true" and env.get("GITHUB_REPOSITORY") == REPOSITORY
            and env.get("GITHUB_REPOSITORY_ID") == str(REPO_ID) and env.get("GITHUB_REF") == REF
            and env.get("GITHUB_EVENT_NAME") == "push" and env.get("GITHUB_RUN_ATTEMPT") == "1"
            and env.get("GITHUB_ACTOR_ID") == str(OWNER_ID) and env.get("GITHUB_ACTOR") == OWNER_LOGIN
            and env.get("GITHUB_TRIGGERING_ACTOR") == OWNER_LOGIN
            and env.get("GITHUB_WORKFLOW_REF") == f"{REPOSITORY}/{WORKFLOW_PATH}@{REF}"
            and env.get("GITHUB_WORKFLOW_SHA") == sha,
            "Wrong hosted rehearsal workflow, owner or attempt")
    require(same_repository(event.get("repository")) and event.get("ref") == REF
            and event.get("after") == sha
            and event.get("created") is False and event.get("deleted") is False and event.get("forced") is False
            and owner(event.get("sender")) and event.get("head_commit", {}).get("id") == sha
            and MARKER_MESSAGE in event.get("head_commit", {}).get("message", ""),
            "Expected an actual owner marker-only push on the dedicated controls branch")
    require(git(repository, "rev-parse", "HEAD").decode().strip() == sha
            and parents(repository, sha) == [controls], "Wrong checkout or owner marker ancestry")
    require(git(repository, "merge-base", STAGED_CONTROLS, controls).decode().strip() == STAGED_CONTROLS,
            "Reviewed hosted wiring does not descend from the staged inert draft")
    reviewed = tree_entries(repository, commit_tree(repository, controls))
    require(reviewed.get(WORKFLOW_PATH) == reviewed.get(REVIEWED_WORKFLOW)
            and reviewed.get(WORKFLOW_PATH, "").startswith("100644 blob "),
            "The activated workflow differs from the reviewed rehearsal template")
    marker_tree = tree_entries(repository, commit_tree(repository, sha))
    require(MARKER not in reviewed and changed_paths(reviewed, marker_tree) == {MARKER}
            and marker_tree[MARKER].startswith("100644 blob "),
            "Owner commit must add only one regular rehearsal marker")
    main_entries = tree_entries(repository, commit_tree(repository, MAIN))
    product_paths = changed_paths(main_entries, tree_entries(repository, TREE))
    require(not (product_paths & changed_paths(main_entries, reviewed)),
            "Hosted controls change a frozen product path")
    raw = git(repository, "show", f"{sha}:{MARKER}")
    require(len(raw) <= 4096, "Oversized owner marker")
    marker = json.loads(raw, object_pairs_hook=unique_receipt_object)
    allowed = {
        "schema", "stage", *AUDIT_BINDINGS, "audit_pr", "audit_comment_id", "audit_report_sha256",
    }
    require(isinstance(marker, dict) and marker.keys() == allowed and type(marker["schema"]) is int
            and marker["schema"] == 2 and marker["stage"] == STAGE
            and marker["pull_request"] == PR_NUMBER and marker["pull_request_id"] == PR_ID
            and marker["source"] == SOURCE and marker["tree"] == TREE
            and marker["controls_commit"] == controls and marker["controls_tree"] == commit_tree(repository, controls)
            and marker["controls_patch_sha256"] == diff_sha256(repository, STAGED_CONTROLS, controls)
            and all(positive_int(marker[key]) for key in ("audit_pr", "audit_comment_id"))
            and marker["audit_pr"] != PR_NUMBER and is_sha(marker["audit_report_sha256"], 64),
            "Owner marker does not name the exact candidate, controls and owner-recorded audit")
    return int(run_id), sha, marker, sha256(raw).hexdigest()


def verify_run(api, run_id, sha):
    workflow = api.get(f"actions/workflows/{WORKFLOW_ID}")
    run = api.get(f"actions/runs/{run_id}")
    require(workflow.get("id") == WORKFLOW_ID and workflow.get("path") == WORKFLOW_PATH
            and workflow.get("state") == "active", "Unexpected registered Build 100 workflow")
    require(run.get("id") == run_id and run.get("workflow_id") == WORKFLOW_ID
            and run.get("path") == WORKFLOW_PATH and run.get("head_sha") == sha
            and run.get("head_branch") == BRANCH and run.get("event") == "push"
            and run.get("run_attempt") == 1 and run.get("status") == "in_progress"
            and all(same_repository(run.get(k)) for k in ("repository", "head_repository"))
            and owner(run.get("actor")) and owner(run.get("triggering_actor")),
            "The current GitHub run does not authenticate the owner authorization")
    return timestamp(run.get("created_at"), "owner workflow run creation")


def verify_audit(api, marker, owner_run_time):
    audit_pr = marker["audit_pr"]
    pr = api.get(f"pulls/{audit_pr}")
    require(pr.get("number") == audit_pr and positive_int(pr.get("id"))
            and same_repository(pr.get("base", {}).get("repo")) and pr["base"].get("ref") == BRANCH
            and same_repository(pr.get("head", {}).get("repo")) and pr["head"].get("sha") == marker["controls_commit"],
            "Audit PR must target the controls branch with the exact audited commit")
    comment = api.get(f"issues/comments/{marker['audit_comment_id']}")
    require(comment.get("id") == marker["audit_comment_id"] and owner(comment.get("user"))
            and comment.get("issue_url") == f"{API}/issues/{audit_pr}",
            "Audit record must be authored by the authenticated owner on the exact controls PR")
    created = comment.get("created_at")
    require(comment.get("updated_at") == created and timestamp(created, "audit recording") < owner_run_time,
            "Audit record was edited or did not precede the owner rehearsal authorization")
    body = comment.get("body")
    require(isinstance(body, str) and len(body.encode("utf-8")) <= 4096
            and sha256(body.encode("utf-8")).hexdigest() == marker["audit_report_sha256"],
            "Audit record is oversized or its digest differs from the owner marker")
    report = json.loads(body, object_pairs_hook=unique_receipt_object)
    require(isinstance(report, dict)
            and report.keys() == {"kind", "audit_task", "verdict", "blocking_findings", *AUDIT_BINDINGS}
            and report["kind"] == "independent_ai_technical_audit"
            and isinstance(report["audit_task"], str) and re.fullmatch(r"[A-Za-z0-9_./:-]{1,160}", report["audit_task"])
            and report["verdict"] == "PASS" and report["blocking_findings"] == []
            and all(report[key] == marker[key] for key in AUDIT_BINDINGS),
            "Audit record must describe a passing independent technical audit of the exact controls and candidate")
    return {"pull_request": audit_pr, "pull_request_id": pr["id"], "comment_id": comment["id"],
            "report_sha256": marker["audit_report_sha256"], "audit_task": report["audit_task"], "recorded_at": created}


def verify_branch_rules(api):
    encoded_branch = quote(BRANCH, safe="")
    branch = api.get("branches/" + encoded_branch)
    require(branch.get("name") == BRANCH and branch.get("protected") is True,
            "The dedicated controls branch is not protected")
    effective = api.get("rules/branches/" + encoded_branch, per_page=100, page=1)
    require(isinstance(effective, list) and len(effective) == len(BRANCH_RULES)
            and {(rule.get("ruleset_id"), rule.get("type")) for rule in effective} == BRANCH_RULES
            and all(rule.get("ruleset_source_type") == "Repository"
                    and rule.get("ruleset_source") == REPOSITORY
                    and (rule.get("parameters") in (None, {})
                         or (rule.get("type") == "update"
                             and rule.get("parameters") == {"update_allows_fetch_and_merge": False}))
                    for rule in effective),
            "The effective controls branch rules differ from the verified update, deletion and force-push guards")
    return sorted({ruleset_id for ruleset_id, _ in BRANCH_RULES})


def hosted_intake(api, repository, env, event):
    run_id, sha, marker, digest = read_marker(repository, env, event)
    ref(api, BRANCH, sha)
    run_time = verify_run(api, run_id, sha)
    audit = verify_audit(api, marker, run_time)
    rulesets = verify_branch_rules(api)
    opening = opened_record(env.get("NOVAOS_WHATS_UP_OPENING", ""),
                            env.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
    evidence = collect(api, repository, opening)
    ref(api, BRANCH, sha)
    require(verify_run(api, run_id, sha) == run_time and verify_audit(api, marker, run_time) == audit
            and verify_branch_rules(api) == rulesets,
            "Hosted run, owner-recorded audit or branch rules changed during evidence collection")
    return {
        "decision": "rehearsal_inputs_verified", "signing_authority": False,
        "stage": STAGE, "owner_id": OWNER_ID, "workflow_id": WORKFLOW_ID, "run_id": run_id,
        "marker_commit": sha, "marker_sha256": digest, "controls_commit": marker["controls_commit"],
        "controls_tree": marker["controls_tree"], "audit": audit, "branch_rulesets": rulesets,
        "signer_custody": "existing_repository_signer", "evidence": evidence,
    }


def verify_recheck(original, live):
    def stable(receipt):
        evidence = receipt["evidence"].copy()
        del evidence["verified_through_utc"]
        return {**receipt, "evidence": evidence}

    require(stable(original) == stable(live), "At-use owner, audit or verification evidence differs from preparation")


def write_receipt(path, receipt):
    with NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as file:
        temporary = Path(file.name)
        try:
            file.write(canonical(receipt) + "\n")
            file.close()
            temporary.replace(path)
        finally:
            temporary.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    parser.add_argument("receipt", type=Path)
    parser.add_argument("--recheck", action="store_true")
    args = parser.parse_args()
    try:
        event_path = Path(os.environ["GITHUB_EVENT_PATH"])
        event = json.loads(event_path.read_bytes(), object_pairs_hook=unique_receipt_object)
        receipt = hosted_intake(GitHub(os.environ.get("GH_TOKEN", "")), args.repository, os.environ, event)
        if args.recheck:
            verify_recheck(json.loads(args.receipt.read_bytes(), object_pairs_hook=unique_receipt_object), receipt)
        else:
            write_receipt(args.receipt, receipt)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        parser.exit(1, f"Build 100 hosted intake failed: {error}\n")


if __name__ == "__main__":
    main()
