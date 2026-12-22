#!/usr/bin/env python3
"""Immutable Build 107 coverage continuity receipt, not security certification."""
import argparse
from hashlib import sha256
import json
from pathlib import Path

from verify_novaos107_security_continuity import continuous, inventory, require, HEX40

PIN = "773774e5b090dba9aa1e797368fd83d4004aabd9d7cb48fdb7294901937640cd"
RECORD = Path(__file__).resolve().parents[1] / "docs/novaos107/build107-required-coverage-inventory.json"


def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"Duplicate key {key}")
        result[key] = value
    return result


def canonical_digest(value):
    return sha256(json.dumps(value, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def retained_inventory(raw, expected_digest=PIN):
    require(sha256(raw).hexdigest() == expected_digest, "Untrusted retained inventory")
    record = json.loads(raw, object_pairs_hook=unique_pairs)
    require(record["schema"] == 1 and record["scope"] == "coverage-only-not-certification",
            "Wrong retained inventory scope")
    require(record["prior_run"] == 50358989826 and record["v20_run"] == 50620012031 and
            record["v22_run"] == 50627121306, "Wrong evidence runs")
    android = {}
    for cls, methods in record["v22_android_by_class"].items():
        for method, fixture in methods:
            case = f"{cls}#{method}"
            require(case not in android, f"Duplicate Android case {case}")
            android[case] = fixture
    jvm = [f"{cls}#{method}" for cls, methods in record["v22_jvm_by_class"].items()
           for method in methods]
    require(len(android) == 1537 and len(jvm) == len(set(jvm)) == 998, "Wrong V22 inventory counts")
    new_android = record["new_android"]
    new_jvm = record["new_jvm"]
    require(len(new_android) == len(set(new_android)) == 85 and set(new_android) <= android.keys(),
            "Wrong newly discovered Android inventory")
    require(len(new_jvm) == len(set(new_jvm)) == 70 and set(new_jvm) <= set(jvm),
            "Wrong newly discovered JVM inventory")
    old_android = {key: value for key, value in android.items() if key not in new_android}
    old_jvm = sorted(set(jvm) - set(new_jvm))
    require(len(old_android) == 1452 and canonical_digest(old_android) == record["prior_android_sha256"],
            "Wrong historical Android cases or fixtures")
    require(len(old_jvm) == 928 and canonical_digest(old_jvm) == record["prior_jvm_sha256"],
            "Wrong historical JVM cases")
    return android, set(jvm), record["shard_counts"]


# V23 renamed exactly this V22-added test, retaining every assertion and the
# ordinary fixture. Never alter the pinned historical record or the Build 106 set.
# Reviewed against V22 and frozen V23 source and V6 discovery run 51072209721.
PREVIOUS_REVIEW_CASE = "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#ownerMustRequestReviewThenExplicitlyOpenBlankRoute"
CURRENT_REVIEW_CASE = "uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#ownerMustRequestReviewThenExplicitlyOpenApprovedRoute"


def required_current_inventory(raw):
    android, jvm, counts = retained_inventory(raw)
    require(PREVIOUS_REVIEW_CASE in android and CURRENT_REVIEW_CASE not in android
            and android[PREVIOUS_REVIEW_CASE] is None
            and PREVIOUS_REVIEW_CASE in json.loads(raw)["new_android"],
            "Unexpected V22 companion review identity or fixture")
    android[CURRENT_REVIEW_CASE] = android.pop(PREVIOUS_REVIEW_CASE)
    return android, jvm, counts


def verify_candidate(record_raw, plan_raw, source, tree, run):
    required = required_current_inventory(record_raw)
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run > 0,
            "Invalid independently reviewed candidate identity")
    plan = json.loads(plan_raw, object_pairs_hook=unique_pairs)
    require((plan.get("source"), plan.get("tree"), plan.get("run_id")) == (source, tree, run),
            "Unexpected final candidate identity")
    candidate = inventory(plan)
    continuous(required, candidate)
    return {"scope": "coverage-continuity-only-not-certification",
            "source": source, "tree": tree, "run": run,
            "plan_sha256": sha256(plan_raw).hexdigest(),
            "inventory_sha256": PIN,
            "required_android": len(required[0]), "required_jvm": len(required[1]),
            "candidate_android": len(candidate[0]), "candidate_jvm": len(candidate[1]),
            "shard_counts": candidate[2]}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("plan", type=Path)
    p.add_argument("--source", required=True)
    p.add_argument("--tree", required=True)
    p.add_argument("--run", required=True, type=int)
    args = p.parse_args()
    print(json.dumps(verify_candidate(RECORD.read_bytes(), args.plan.read_bytes(), args.source,
                                      args.tree, args.run), indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
