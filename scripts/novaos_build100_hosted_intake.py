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
from novaos_build100_admission import same_repository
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
WORKFLOW_ID = 443076032
ENVIRONMENT = "novaos-build100-original-key-rehearsal"
MARKER = ".novaos-build100-rehearsal-authorization.json"
STAGE = "populated_build99_to_100_rehearsal"
REPO_ID = 1374324372


def user(record, expected_id):
    return (isinstance(record, dict) and positive_int(record.get("id"))
            and record["id"] == expected_id and record.get("type") == "User")


def owner(record):
    return user(record, OWNER_ID) and record.get("login") == OWNER_LOGIN


def parents(repository, commit):
    return git(repository, "rev-list", "--parents", "-n", "1", commit).decode().split()[1:]


def read_marker(repository, env, event):
    controls = env.get("NOVAOS_BUILD100_REVIEWED_CONTROLS_SHA")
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
            and event.get("before") == controls and event.get("after") == sha
            and event.get("created") is False and event.get("deleted") is False and event.get("forced") is False
            and owner(event.get("sender")) and event.get("head_commit", {}).get("id") == sha,
            "Expected an actual owner marker-only push on the dedicated controls branch")
    require(git(repository, "rev-parse", "HEAD").decode().strip() == sha
            and parents(repository, sha) == [controls], "Wrong checkout or owner marker ancestry")
    require(git(repository, "merge-base", STAGED_CONTROLS, controls).decode().strip() == STAGED_CONTROLS,
            "Reviewed hosted wiring does not descend from the staged inert draft")
    reviewed = tree_entries(repository, commit_tree(repository, controls))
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
        "schema", "stage", "pull_request", "pull_request_id", "source", "tree",
        "controls_commit", "controls_tree", "controls_patch_sha256", "review_pr",
        "review_id", "reviewer_id",
    }
    require(isinstance(marker, dict) and marker.keys() == allowed and type(marker["schema"]) is int
            and marker["schema"] == 1 and marker["stage"] == STAGE
            and marker["pull_request"] == PR_NUMBER and marker["pull_request_id"] == PR_ID
            and marker["source"] == SOURCE and marker["tree"] == TREE
            and marker["controls_commit"] == controls and marker["controls_tree"] == commit_tree(repository, controls)
            and marker["controls_patch_sha256"] == diff_sha256(repository, STAGED_CONTROLS, controls)
            and all(positive_int(marker[key]) for key in ("review_pr", "review_id", "reviewer_id"))
            and marker["review_pr"] != PR_NUMBER and marker["reviewer_id"] != OWNER_ID
            and str(marker["reviewer_id"]) == env.get("NOVAOS_BUILD100_INDEPENDENT_REVIEWER_ID"),
            "Owner marker does not name the exact reviewed candidate, controls and independent review")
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


def verify_review(api, marker, owner_run_time):
    review_pr = marker["review_pr"]
    pr = api.get(f"pulls/{review_pr}")
    require(pr.get("number") == review_pr and positive_int(pr.get("id"))
            and same_repository(pr.get("base", {}).get("repo")) and pr["base"].get("ref") == BRANCH
            and same_repository(pr.get("head", {}).get("repo")) and pr["head"].get("sha") == marker["controls_commit"]
            and positive_int(pr.get("user", {}).get("id")) and pr["user"]["id"] != marker["reviewer_id"],
            "Review PR does not target the controls branch with the exact independently reviewed head")
    reviews = api.get(f"pulls/{review_pr}/reviews", per_page=100, page=1)
    require(isinstance(reviews, list) and len(reviews) < 100,
            "Independent review history exceeds the verified page limit")
    decisions = [review for review in reviews if user(review.get("user"), marker["reviewer_id"])
                 and review.get("state") in {"APPROVED", "DISMISSED", "CHANGES_REQUESTED"}]
    require(decisions and all(positive_int(review.get("id")) for review in decisions),
            "No authenticated independent review decision found")
    verdict = max(decisions, key=lambda review: (timestamp(review.get("submitted_at"), "review submission"), review["id"]))
    require(verdict["id"] == marker["review_id"] and verdict["state"] == "APPROVED"
            and verdict.get("commit_id") == marker["controls_commit"]
            and timestamp(verdict.get("submitted_at"), "review submission") < owner_run_time,
            "Latest independent review is stale, dismissed, on a different commit or too late")
    login = verdict["user"].get("login", "")
    require(isinstance(login, str) and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]{0,38}", login),
            "Independent review has no usable GitHub login")
    permission = api.get(f"collaborators/{login}/permission")
    require(user(permission.get("user"), marker["reviewer_id"]) and permission["user"].get("login") == login
            and permission.get("permission") in {"read", "write", "admin"},
            "GitHub did not verify current independent reviewer eligibility")
    return {"pull_request": review_pr, "pull_request_id": pr["id"], "review": verdict["id"],
            "reviewer": marker["reviewer_id"], "submitted_at": verdict["submitted_at"]}


def verify_environment(api, environment_id, reviewer_id):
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
    endpoint = f"environments/{ENVIRONMENT}"
    config = api.get(endpoint)
    require(positive_int(config.get("id")) and str(config["id"]) == environment_id
            and config.get("name") == ENVIRONMENT and config.get("can_admins_bypass") is False
            and config.get("deployment_branch_policy") == {
                "protected_branches": False, "custom_branch_policies": True,
            }, "Expected an existing dedicated environment with exact branch policies and admin bypass disabled")
    rules = [rule for rule in config.get("protection_rules", []) if rule.get("type") == "required_reviewers"]
    require(len(rules) == 1 and rules[0].get("prevent_self_review") is True
            and positive_int(rules[0].get("id")),
            "Expected an independent required reviewer rule with self-review disabled")
    reviewers = rules[0].get("reviewers")
    require(isinstance(reviewers, list) and len(reviewers) == 1 and reviewers[0].get("type") == "User"
            and user(reviewers[0].get("reviewer"), reviewer_id),
            "The signer environment reviewer differs from the approved independent reviewer")
    policy = api.get(f"{endpoint}/deployment-branch-policies", per_page=100, page=1)
    branches = policy.get("branch_policies")
    require(type(policy.get("total_count")) is int and policy["total_count"] == 1
            and isinstance(branches, list) and len(branches) == 1
            and branches[0].get("name") == BRANCH and branches[0].get("type") == "branch"
            and positive_int(branches[0].get("id")), "The signer environment must allow exactly the controls branch")
    return {"environment_id": config["id"], "reviewer_rule_id": rules[0]["id"], "branch_protected": True,
            "branch_ruleset_ids": sorted({ruleset_id for ruleset_id, _ in BRANCH_RULES}),
            "deployment_branch_rule_id": branches[0]["id"]}


def hosted_intake(api, repository, env, event):
    run_id, sha, marker, digest = read_marker(repository, env, event)
    ref(api, BRANCH, sha)
    run_time = verify_run(api, run_id, sha)
    review = verify_review(api, marker, run_time)
    environment_id = env.get("NOVAOS_BUILD100_SIGNER_ENVIRONMENT_ID")
    environment = verify_environment(api, environment_id, marker["reviewer_id"])
    opening = opened_record(env.get("NOVAOS_WHATS_UP_OPENING", ""),
                            env.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
    evidence = collect(api, repository, opening)
    ref(api, BRANCH, sha)
    require(verify_run(api, run_id, sha) == run_time and verify_review(api, marker, run_time) == review
            and verify_environment(api, environment_id, marker["reviewer_id"]) == environment,
            "Hosted run, independent review or environment changed during evidence collection")
    return {
        "decision": "rehearsal_inputs_verified", "signing_authority": False,
        "stage": STAGE, "owner_id": OWNER_ID, "workflow_id": WORKFLOW_ID, "run_id": run_id,
        "marker_commit": sha, "marker_sha256": digest, "controls_commit": marker["controls_commit"],
        "controls_tree": marker["controls_tree"], "review": review, "environment": environment,
        "secret_scope_verified": False, "evidence": evidence,
    }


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
    args = parser.parse_args()
    try:
        event_path = Path(os.environ["GITHUB_EVENT_PATH"])
        event = json.loads(event_path.read_bytes(), object_pairs_hook=unique_receipt_object)
        receipt = hosted_intake(GitHub(os.environ.get("GH_TOKEN", "")), args.repository, os.environ, event)
        write_receipt(args.receipt, receipt)
    except (BadZipFile, KeyError, OSError, ValueError) as error:
        parser.exit(1, f"Build 100 hosted intake failed: {error}\n")


if __name__ == "__main__":
    main()
