"""Atomically record one use of an owner intent in an immutable GitHub tag namespace."""

import argparse
import os
from pathlib import Path
import subprocess
import time
from urllib.error import HTTPError

from collect_novaos_whats_up_pr_first import GitHub, canonical
from novaos_build100_evidence import positive_int
from novaos_build100_intake import is_sha, require
from novaos_build101_release_assets import BASELINE_SOURCE, REPOSITORY
from novaos_release_dispatch import PRODUCTION, REHEARSAL

PREFIX = "novaos-build101-approved-"


def require_rules(api, identity):
    require(positive_int(identity), "Missing audited approval recording ruleset")
    rule = api.get(f"rulesets/{identity}")
    require(rule.get("id") == identity and rule.get("target") == "tag" and rule.get("source") == REPOSITORY
            and rule.get("enforcement") == "active" and rule.get("bypass_actors") == []
            and rule.get("conditions") == {"ref_name": {"include": [f"refs/tags/{PREFIX}*"], "exclude": []}}
            and {item.get("type") for item in rule.get("rules", [])} == {"update", "deletion"},
            "Cannot establish immutable release approval recording rules")


def approval_record(authority):
    fields = ("stage", "intent_sha256", "run_id", "workflow_id", "controls", "controls_tree", "owner_id")
    result = {key: authority[key] for key in fields}
    require(result["stage"] in (REHEARSAL, PRODUCTION) and is_sha(result["intent_sha256"], 64), "Invalid release approval stage")
    return result


def tag_name(record):
    return f"{PREFIX}{record['intent_sha256']}"


def verify_use(api, authority, ruleset, *, created_sha=None):
    require_rules(api, ruleset)
    record = approval_record(authority)
    tag = tag_name(record)
    entry = approval_read(api, f"git/ref/tags/{tag}", created_sha)
    obj = entry.get("object", {})
    require(entry.get("ref") == f"refs/tags/{tag}" and obj.get("type") == "tag" and is_sha(obj.get("sha"))
            and (created_sha is None or obj["sha"] == created_sha),
            "Missing immutable record for this release approval")
    observed = approval_read(api, f"git/tags/{obj['sha']}", created_sha)
    require(observed.get("sha") == obj["sha"] and observed.get("tag") == tag
            and observed.get("object", {}).get("type") == "commit" and observed["object"].get("sha") == BASELINE_SOURCE
            and observed.get("message") == canonical(record), "Approval was reserved by a different owner dispatch")


def approval_read(api, endpoint, created_sha):
    """Retry propagation reads only after the exact tag was created in this run."""
    if created_sha is not None:
        for delay in (1, 2, 4):
            try:
                return api.get(endpoint)
            except HTTPError as error:
                if error.code != 404:
                    raise
            time.sleep(delay)
    return api.get(endpoint)


def post(endpoint, payload):
    from novaos_build101_receipts import parse

    data = subprocess.run(["gh", "api", "--method", "POST", f"repos/{REPOSITORY}/{endpoint}", "--input", "-"],
                          input=canonical(payload).encode(), stdout=subprocess.PIPE, check=True, timeout=45).stdout
    return parse(data)


def claim(api, authority, ruleset):
    require_rules(api, ruleset)
    record = approval_record(authority)
    tag = tag_name(record)
    annotated = post("git/tags", {"tag": tag, "object": BASELINE_SOURCE, "type": "commit", "message": canonical(record)})
    require(is_sha(annotated.get("sha")), "GitHub did not create the approval tag object")
    post("git/refs", {"ref": f"refs/tags/{tag}", "sha": annotated["sha"]})
    verify_use(api, authority, ruleset, created_sha=annotated["sha"])


def main():
    from novaos_build101_admission import hosted

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repo", type=Path)
    args = parser.parse_args()
    authority = hosted(args.repo)
    claim(GitHub(os.environ.get("GH_TOKEN", "")), authority, authority["approval_ruleset"])


if __name__ == "__main__":
    main()
