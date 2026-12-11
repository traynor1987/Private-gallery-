"""Authenticate the proposed single-owner approval action before release admission.

This check verifies the event and workflow identity. Hosted admission separately
verifies Git objects, audit, evidence, custody and one-time use.
"""

from hashlib import sha256
import json

from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_baseline import REPOSITORY
from novaos_build100_evidence import positive_int, unique_receipt_object
from novaos_build100_intake import is_sha, require

OWNER_LOGIN = "traynor1987"
OWNER_ID = 16270479
WORKFLOW = ".github/workflows/novaos-release-approval.yml"
BRANCH = "release-controls/novaos-build101"
REF = f"refs/heads/{BRANCH}"
REHEARSAL = "populated-rehearsal"
PRODUCTION = "production-release"
COMMON = {
    "schema", "stage", "release_version", "version_code", "previous_version_code",
    "pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
    "security_evidence_sha256", "review_id", "technical_audit_sha256",
}
PRODUCTION_FIELDS = {"merge", "rehearsal_run", "rehearsal_artifact", "rehearsal_sha256"}


def owner(record):
    return isinstance(record, dict) and record.get("type") == "User" and record.get("login") == OWNER_LOGIN \
        and type(record.get("id")) is int and record["id"] == OWNER_ID


def verify_intent(intent, stage):
    require(isinstance(intent, dict) and stage in (REHEARSAL, PRODUCTION), "Unexpected release stage")
    require(intent.keys() == COMMON | (PRODUCTION_FIELDS if stage == PRODUCTION else set())
            and type(intent["schema"]) is int and intent["schema"] == 2 and intent["stage"] == stage
            and intent["release_version"] == "2.1.1" and type(intent["version_code"]) is int and intent["version_code"] == 101
            and type(intent["previous_version_code"]) is int and intent["previous_version_code"] == 100,
            "Authorization does not name Build 100 → 101 or has the wrong stage bindings")
    require(all(positive_int(intent[key]) for key in ("pull_request", "pull_request_id", "review_id")),
            "Invalid product PR or independent review identity")
    require(all(is_sha(intent[key]) for key in ("source", "tree", "controls", "controls_tree"))
            and all(is_sha(intent[key], 64) for key in ("security_evidence_sha256", "technical_audit_sha256")),
            "Missing frozen source, controls, security evidence or audit")
    if stage == PRODUCTION:
        require(is_sha(intent["merge"]) and is_sha(intent["rehearsal_sha256"], 64)
                and all(positive_int(intent[key]) for key in ("rehearsal_run", "rehearsal_artifact")),
                "Production approval must bind the exact merge and completed receipt-only rehearsal")


def verify_dispatch(env, event, run, workflow, live_ref, checkout, intent_bytes, expected_intent_sha256):
    """Use authenticated workflow metadata, a live protected ref and an audited intent digest."""
    require(live_ref["ref"] == REF and live_ref["object"]["type"] == "commit"
            and live_ref["object"]["sha"] == checkout, "Reviewed controls ref has moved")
    expected_env = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
        "GITHUB_EVENT_NAME": "workflow_dispatch", "GITHUB_REPOSITORY": REPOSITORY,
        "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": REF,
        "GITHUB_ACTOR": OWNER_LOGIN, "GITHUB_ACTOR_ID": str(OWNER_ID),
        "GITHUB_TRIGGERING_ACTOR": OWNER_LOGIN, "GITHUB_RUN_ATTEMPT": "1",
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}",
        "GITHUB_SHA": checkout, "GITHUB_WORKFLOW_SHA": checkout, "GITHUB_RUN_ID": str(run["id"]),
    }
    require(is_sha(checkout) and all(env.get(key) == value for key, value in expected_env.items())
            and same_repository(event.get("repository")) and owner(event.get("sender"))
            and event.get("ref") in (BRANCH, REF), "Expected a first-attempt owner dispatch on the exact controls ref")
    require(positive_int(workflow.get("id")) and workflow.get("state") == "active"
            and workflow.get("path") == WORKFLOW, "Unexpected registered release workflow")
    require(positive_int(run["id"]) and run["workflow_id"] == workflow["id"]
            and run["event"] == "workflow_dispatch" and run["path"] == WORKFLOW
            and run["head_branch"] == BRANCH and run["head_sha"] == checkout
            and type(run["run_attempt"]) is int and run["run_attempt"] == 1 and run["status"] == "in_progress"
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository"))
            and owner(run.get("actor")) and owner(run.get("triggering_actor")),
            "GitHub does not attest the exact owner approval run")
    inputs = event.get("inputs")
    require(isinstance(inputs, dict) and inputs.keys() == {"stage", "intent_sha256"}
            and len(intent_bytes) <= 4096 and inputs["intent_sha256"] == expected_intent_sha256
            and expected_intent_sha256 == sha256(intent_bytes).hexdigest(),
            "Approval does not bind the audited release intent")
    intent = json.loads(intent_bytes, object_pairs_hook=unique_receipt_object)
    verify_intent(intent, inputs["stage"])
    require(intent["controls"] == checkout, "Audited intent refers to different release controls")
    return intent
