"""INACTIVE review-only public diagnostic shared-input admission contract.

This does not admit models or authorize publication. Must be independently
integrated with canonical model/runtime admission, authenticated protected
scope and exact preview before any actual public diagnostic transfer.
"""
import hashlib
import json
import os
import re

REVIEW_SHA256 = "UNBOUND"
REPO = "traynor1987/Private-gallery-"
REPOSITORY_ID = 1374324372
OWNER_ID = 16270479
BRANCH = "refs/heads/review/novaos-build107-certified-security"
ARTIFACT_NAME = "novaos-security-inputs-attempt-1"
RETENTION_DAYS = 14
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")


def require(value, message):
    if not value:
        raise ValueError(message)


def unique(pairs):
    out = {}
    for k, v in pairs:
        require(k not in out, "Duplicate public diagnostic approval key")
        out[k] = v
    return out


def readiness():
    require(HEX64.fullmatch(REVIEW_SHA256) is not None,
            "Public diagnostic transport approval remains intentionally unbound")
    require(os.environ.get("NOVAOS_BUILD107_PUBLIC_INPUT_APPROVAL_SHA256") == REVIEW_SHA256,
            "External owner approval digest differs")


def check_public_owner_event(event, env, source, tree):
    """A public repository is accepted only within a separately reviewed scope."""
    require(isinstance(event, dict) and isinstance(event.get("repository"), dict)
            and isinstance(event.get("sender"), dict),
            "No authenticated public owner event")
    repository = event["repository"]
    require(repository.get("full_name") == REPO
            and type(repository.get("id")) is int and repository["id"] == REPOSITORY_ID
            and repository.get("private") is False,
            "Not the exact explicitly public repository")
    require(type(event["sender"].get("id")) is int and event["sender"]["id"] == OWNER_ID,
            "Not an authenticated owner event")
    require(env.get("GITHUB_ACTIONS") == "true" and env.get("RUNNER_ENVIRONMENT") == "github-hosted"
            and env.get("GITHUB_REPOSITORY") == REPO
            and env.get("GITHUB_REPOSITORY_ID") == str(REPOSITORY_ID)
            and env.get("GITHUB_ACTOR_ID") == str(OWNER_ID)
            and env.get("GITHUB_EVENT_NAME") == "push"
            and env.get("GITHUB_REF") == BRANCH and env.get("GITHUB_RUN_ATTEMPT") == "1",
            "Only exact first-attempt owner preparation may retain diagnostic inputs")
    require(isinstance(source, str) and HEX40.fullmatch(source) is not None
            and isinstance(tree, str) and HEX40.fullmatch(tree) is not None
            and env.get("GITHUB_SHA") == source
            and env.get("GITHUB_WORKFLOW_SHA") == source
            and env.get("NOVAOS_BUILD107_SOURCE") == source
            and env.get("NOVAOS_BUILD107_TREE") == tree,
            "Unreviewed control source or tree")
    require(event.get("ref") == BRANCH and event.get("after") == source
            and all(event.get(k) is False for k in ("created", "deleted", "forced")),
            "Not an exact original non-forced owner push")


def validate_record(raw, expected_digest, scope, canonical_admission_raw):
    """Validate known content linkage only, not authentication or admission."""
    require(isinstance(expected_digest, str) and HEX64.fullmatch(expected_digest) is not None
            and hashlib.sha256(raw).hexdigest() == expected_digest,
            "Public diagnostic approval digest mismatch")
    admission = json.loads(canonical_admission_raw, object_pairs_hook=unique)
    # This simple known-schema refusal is additive, NOT the full canonical
    # admission_pins/owned-runtime gate, which remain independently mandatory.
    require(isinstance(admission, dict) and admission.get("status") == "approved"
            and isinstance(admission.get("approval"), dict),
            "Canonical model distribution admission remains pending")
    require(isinstance(scope, dict)
            and all(isinstance(scope.get(k), str) and HEX40.fullmatch(scope[k])
                    for k in ("product_source", "product_tree"))
            and all(isinstance(scope.get(k), str) and HEX64.fullmatch(scope[k])
                    for k in ("sha256", "model_admission_sha256", "runtime_aar_sha256")),
            "Missing frozen reviewed scope")
    require(hashlib.sha256(canonical_admission_raw).hexdigest() == scope["model_admission_sha256"],
            "Canonical admission changed from frozen reviewed product")
    record = json.loads(raw, object_pairs_hook=unique)
    expected = {
        "schema": 1, "decision": "approved",
        "scope": "public-ci-diagnostic-debug-inputs-only",
        "repository": REPO, "repository_id": REPOSITORY_ID, "approved_by_id": OWNER_ID,
        "branch": BRANCH, "product_source": scope["product_source"],
        "product_tree": scope["product_tree"], "scope_sha256": scope["sha256"],
        "model_admission_sha256": scope["model_admission_sha256"],
        "runtime_aar_sha256": scope["runtime_aar_sha256"],
        "artifact_name": ARTIFACT_NAME, "retention_days": RETENTION_DAYS,
        "public_download_acknowledged": True,
        "production_signing_allowed": False,
        "production_publication_allowed": False,
        "test_edition_delivery_allowed": False,
    }
    require(isinstance(record, dict)
            and set(record) == set(expected) | {"owner_approval_receipt", "independent_review_receipt"},
            "Unexpected public diagnostic approval fields")
    require(all(type(record[k]) is type(v) and record[k] == v for k, v in expected.items()),
            "Public diagnostic approval scope mismatch")
    require(all(isinstance(record.get(k), str) and record[k].strip()
                for k in ("owner_approval_receipt", "independent_review_receipt")),
            "Missing explicit owner or independent approval reference")
    return expected


def inactive_entrypoint():
    """No actual approval record exists and no workflow invokes this draft."""
    readiness()
    raise ValueError("Public diagnostic transport: authenticated preview/scope/admission wiring not yet reviewed")


if __name__ == "__main__":
    inactive_entrypoint()
