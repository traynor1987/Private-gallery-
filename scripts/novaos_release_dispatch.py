"""Authenticate an exact owner approval commit on the protected release controls ref."""

from hashlib import sha256
import json
import re

from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_baseline import REPOSITORY
from novaos_build100_evidence import positive_int, unique_receipt_object
from novaos_build100_intake import changed_paths, commit_tree, git, is_sha, require, tree_entries

OWNER_LOGIN = "traynor1987"
OWNER_ID = 16270479
WORKFLOW = ".github/workflows/novaos-release-approval.yml"
BRANCH = "release-controls/novaos-build101"
REF = f"refs/heads/{BRANCH}"
REHEARSAL = "populated-rehearsal"
PRODUCTION = "production-release"
MARKERS = {
    REHEARSAL: ".novaos-build101-rehearsal-approval",
    PRODUCTION: ".novaos-build101-production-approval",
}
COMMON = {
    "schema", "stage", "release_version", "version_code", "previous_version_code",
    "pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
    "security_evidence_sha256", "technical_audit_sha256",
}
PRODUCTION_FIELDS = {"merge", "rehearsal_run", "rehearsal_artifact", "rehearsal_sha256"}


def owner(record):
    return isinstance(record, dict) and record.get("type") == "User" and record.get("login") == OWNER_LOGIN \
        and type(record.get("id")) is int and record["id"] == OWNER_ID


def verify_intent(intent, stage):
    require(isinstance(intent, dict) and stage in MARKERS, "Unexpected release stage")
    require(intent.keys() == COMMON | (PRODUCTION_FIELDS if stage == PRODUCTION else set())
            and type(intent["schema"]) is int and intent["schema"] == 1 and intent["stage"] == stage
            and intent["release_version"] == "2.1.1" and type(intent["version_code"]) is int and intent["version_code"] == 101
            and type(intent["previous_version_code"]) is int and intent["previous_version_code"] == 100,
            "Authorization does not name Build 100 → 101 or has the wrong stage bindings")
    require(all(positive_int(intent[key]) for key in ("pull_request", "pull_request_id")), "Invalid product PR identity")
    require(all(is_sha(intent[key]) for key in ("source", "tree", "controls", "controls_tree"))
            and all(is_sha(intent[key], 64) for key in ("security_evidence_sha256", "technical_audit_sha256")),
            "Missing frozen source, controls, security evidence or audit")
    if stage == PRODUCTION:
        require(is_sha(intent["merge"]) and is_sha(intent["rehearsal_sha256"], 64)
                and all(positive_int(intent[key]) for key in ("rehearsal_run", "rehearsal_artifact")),
                "Production approval must bind the exact merge and completed receipt-only rehearsal")


def marker(repo, commit):
    tree = commit_tree(repo, commit)
    lineage = git(repo, "rev-list", "--parents", "-n", "1", commit).decode().split()
    require(len(lineage) == 2 and lineage[0] == commit, "Owner approval requires one exact parent commit")
    parent = lineage[1]
    before = tree_entries(repo, commit_tree(repo, parent))
    after = tree_entries(repo, tree)
    changes = changed_paths(before, after)
    stages = [stage for stage, path in MARKERS.items() if changes == {path} and path not in before
              and after.get(path, "").startswith("100644 blob ")]
    require(len(stages) == 1, "Owner commit must add exactly one new approval file")
    stage = stages[0]
    other = MARKERS[PRODUCTION if stage == REHEARSAL else REHEARSAL]
    require((other not in before) if stage == REHEARSAL else before.get(other, "").startswith("100644 blob "),
            "Owner stages must appear once, with rehearsal before production")
    raw = git(repo, "show", f"{commit}:{MARKERS[stage]}")
    line = re.fullmatch(rb"approve ([a-f0-9]{64})\n?", raw)
    require(line is not None, "Approval file must contain only approve and the exact intent SHA-256")
    return {"stage": stage, "owner_commit": commit, "owner_tree": tree, "parent": parent,
            "intent_sha256": line[1].decode()}


def marker_intent(record, intents):
    raw = intents[record["stage"]]
    require(0 < len(raw) <= 4096 and sha256(raw).hexdigest() == record["intent_sha256"],
            "Approval does not bind the exact audited release intent")
    intent = json.loads(raw, object_pairs_hook=unique_receipt_object)
    verify_intent(intent, record["stage"])
    if record["stage"] == REHEARSAL:
        require(record["parent"] == intent["controls"], "Rehearsal must directly follow the audited controls commit")
    return intent


def verify_owner_push(env, event, run, live_ref, record):
    head = record["owner_commit"]
    expected_env = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": REF,
        "GITHUB_ACTOR": OWNER_LOGIN, "GITHUB_ACTOR_ID": str(OWNER_ID), "GITHUB_TRIGGERING_ACTOR": OWNER_LOGIN,
        "GITHUB_RUN_ATTEMPT": "1", "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}",
        "GITHUB_SHA": head, "GITHUB_WORKFLOW_SHA": head, "GITHUB_RUN_ID": str(run["id"]),
    }
    require(all(env.get(key) == value for key, value in expected_env.items()) and same_repository(event.get("repository"))
            and owner(event.get("sender")) and event.get("ref") == REF and event.get("before") == record["parent"]
            and event.get("after") == head and event.get("head_commit", {}).get("id") == head
            and all(event.get(flag) is False for flag in ("created", "deleted", "forced")),
            "Expected a first-attempt owner marker-only push on the exact controls ref")
    require(live_ref.get("ref") == REF and live_ref.get("object", {}).get("type") == "commit"
            and live_ref["object"].get("sha") == head, "Protected owner approval ref moved")
    require(run.get("head_sha") == head and run.get("head_commit", {}).get("tree_id") == record["owner_tree"]
            and owner(run.get("actor")) and owner(run.get("triggering_actor"))
            and type(run.get("run_attempt")) is int and run["run_attempt"] == 1,
            "GitHub does not attest the exact owner approval run")
