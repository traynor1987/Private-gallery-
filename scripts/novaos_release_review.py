"""Render and authenticate a single repository-native release review."""

import argparse
from hashlib import sha256
from pathlib import Path

from collect_novaos_whats_up_pr_first import API, canonical
from novaos_build100_evidence import positive_int
from novaos_build100_intake import is_sha, require
from novaos_build100_manual_audit import timestamp
from novaos_build101_receipts import parse
from novaos_release_dispatch import OWNER_ID, verify_intent

BINDINGS = ("pull_request", "pull_request_id", "source", "tree", "controls", "controls_tree",
            "release_version", "version_code", "previous_version_code", "security_evidence_sha256")
SCOPE = (
    "Read-only review independent of the owner, authors and implementers",
    "Product scope, encryption and credential boundaries",
    "Owner authorization and replay prevention",
    "Artifact provenance and signer custody",
    "Populated rehearsal and production upgrade",
    "Signed APK and live updater verification",
    "Cleanup, recovery and disposition of failures",
)
DECISIONS = {"APPROVED", "CHANGES_REQUESTED", "DISMISSED"}
FIELDS = ("id", "user", "state", "commit_id", "body", "submitted_at", "pull_request_url")
FINDINGS = "## Findings\n"
MAX_BODY = 32 << 10


def review_header(intent, policy_digest, base):
    """The machine-generated portion of the one native PR review."""
    keys = {key: intent[key] for key in BINDINGS}
    keys.update(main_base=base, activation_policy_sha256=policy_digest)
    lines = ["## NovaOS release review"]
    lines.extend(f"- {key}: `{value}`" for key, value in keys.items())
    return "\n".join([*lines, "", "## Reviewed scope", *(f"- {item}" for item in SCOPE), "", FINDINGS])


def list_reviews(api, endpoint):
    rows = []
    ids = set()
    for page in range(1, 11):
        batch = api.get(endpoint, per_page=100, page=page)
        require(isinstance(batch, list) and len(batch) <= 100, "Invalid GitHub review page")
        for row in batch:
            identity = row["id"]
            require(positive_int(identity) and identity not in ids, "Missing or duplicate GitHub review identity")
            ids.add(identity)
        rows.extend(batch)
        if len(batch) < 100:
            return rows
    raise ValueError("GitHub review inventory exceeds the bounded collection")


def verify_review(api, intent, policy_digest, base, reviewer_ids, product_author, evidence_completed, before):
    """Use authenticated GitHub approval and exact review text as the technical audit."""
    review_id = intent["review_id"]
    pr_path = f"pulls/{intent['pull_request']}"
    endpoint = f"{pr_path}/reviews"
    review = api.get(f"{endpoint}/{review_id}")
    reviewer = review.get("user") or {}
    reviewer_id = reviewer.get("id")
    require(review.get("id") == review_id and review.get("pull_request_url") == f"{API}/{pr_path}"
            and positive_int(reviewer_id) and reviewer_id in reviewer_ids
            and reviewer_id not in (OWNER_ID, product_author) and reviewer.get("type") == "User",
            "Missing a GitHub review by an authorized independent reviewer")
    require(review.get("state") == "APPROVED" and review.get("commit_id") == intent["source"],
            "Independent review must approve the exact product commit")
    submitted = timestamp(review.get("submitted_at"), "GitHub review submission")
    require(evidence_completed <= submitted < before,
            "Independent review must follow verified CI and precede owner approval")

    decisions = [row for row in list_reviews(api, endpoint)
                 if (row.get("user") or {}).get("id") == reviewer_id and row.get("state") in DECISIONS]
    require(decisions and all(decisions[-1].get(field) == review.get(field) for field in FIELDS),
            "The pinned review is missing, changed or superseded by a later decision")

    digest = review_digest(review, intent, policy_digest, base)
    require(digest == intent["technical_audit_sha256"], "GitHub review body differs from the owner approval")
    return {"review_id": review_id, "reviewer_id": reviewer_id, "submitted_at": review["submitted_at"], "sha256": digest}


def review_digest(review, intent, policy_digest, base):
    body = review.get("body")
    require(isinstance(body, str) and 0 < len(body.encode()) <= MAX_BODY,
            "Empty or oversized GitHub review")
    header = review_header(intent, policy_digest, base)
    require(body.startswith(header) and body[len(header):].strip(), "GitHub review lacks exact release bindings or findings")
    return sha256(body.encode()).hexdigest()


def bind_review(draft, review, policy_digest, base):
    """Form the owner intent. Protected admission establishes live authority."""
    require(review.get("state") == "APPROVED" and review.get("commit_id") == draft.get("source")
            and review.get("pull_request_url") == f"{API}/pulls/{draft['pull_request']}",
            "GitHub review snapshot does not approve this product PR and commit")
    intent = {**draft, "schema": 2, "review_id": review["id"],
              "technical_audit_sha256": review_digest(review, draft, policy_digest, base)}
    verify_intent(intent, intent["stage"])
    return intent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidate_intent", type=Path, help="Release intent draft before review fields are assigned")
    parser.add_argument("evidence", type=Path)
    parser.add_argument("policy", type=Path)
    parser.add_argument("--submitted-review", type=Path,
                        help="Generate the canonical owner intent from a GitHub review response")
    args = parser.parse_args()
    intent = parse(args.candidate_intent.read_bytes())
    evidence = args.evidence.read_bytes()
    base = parse(evidence)["main_base"]
    require(is_sha(base) and sha256(evidence).hexdigest() == intent["security_evidence_sha256"],
            "Release evidence bytes differ from the intent draft")
    policy_digest = sha256(args.policy.read_bytes()).hexdigest()
    if args.submitted_review is None:
        print(review_header(intent, policy_digest, base), end="")
    else:
        review = parse(args.submitted_review.read_bytes())
        print(canonical(bind_review(intent, review, policy_digest, base)), end="")


if __name__ == "__main__":
    main()
