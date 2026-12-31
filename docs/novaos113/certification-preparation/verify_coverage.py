#!/usr/bin/env python3
"""Inactive Build 113 coverage preflight. No workflow, authorization or certification.

Requires byte-identical prior original plan from authenticated Build 112 inputs.
The frozen candidate must separately pass exact discovery, review and admission;
this only checks inventory continuity and disposable batch boundaries.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "scripts"))
from verify_novaos107_security_continuity import HEX40, inventory, require

RECORD = Path(__file__).with_name("expected-coverage.json")
RECORD_SHA = "6527af3fa16ad995a38caaf425521ac76cd73c0efc8fc38a8051b1dd166877b0"


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def unique(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate JSON key: " + key)
        result[key] = value
    return result


def decode(raw):
    return json.loads(raw, object_pairs_hook=unique)


def record(raw):
    require(sha(raw) == RECORD_SHA, "Unreviewed draft coverage record")
    return decode(raw)


def verify_identity(plan, source, tree, product, product_tree, run):
    require(all(isinstance(x, str) and HEX40.fullmatch(x)
                for x in (source, tree, product, product_tree))
            and type(run) is int and run > 0, "Invalid identity pin")
    require((plan.get("source"), plan.get("tree"), plan.get("product_source"),
             plan.get("product_tree"), plan.get("run_id")) ==
            (source, tree, product, product_tree, run), "Plan identity mismatch")


def verify_case_continuity(prior, candidate, new_android, new_jvm,
                           prior_standalone, standalone_classes):
    old_a, old_j, _ = inventory(prior)
    new_a, new_j, counts = inventory(candidate)
    expected_a, expected_j = set(new_android), set(new_jvm)
    require(not expected_a.intersection(old_a), "Draft Android addition collides with prior case")
    require(not expected_j.intersection(old_j), "Draft JVM addition collides with prior case")
    require(set(new_a) == set(old_a) | expected_a,
            f"Android inventory delta differs: missing={sorted((set(old_a)|expected_a)-set(new_a))}, "
            f"unreviewed={sorted(set(new_a)-(set(old_a)|expected_a))}")
    require(new_j == old_j | expected_j,
            f"JVM inventory delta differs: missing={sorted((old_j|expected_j)-new_j)}, "
            f"unreviewed={sorted(new_j-(old_j|expected_j))}")
    require(all(new_a[case] == fixture for case, fixture in old_a.items()),
            "Retained Android fixture mapping changed")
    standalone = set(prior_standalone) | expected_a
    standalone.update(case for case in old_a if any(case.startswith(cls + "#") for cls in standalone_classes))
    require(standalone <= new_a.keys(), "Missing retained or added standalone test")
    work = [unit for shard in candidate["shards"] for unit in shard["work"]]
    # Retain explicit per-case isolation from Build 112, and require all
    # Build 113 additions to run as their own fresh disposable batch.
    for case in sorted(standalone):
        matches = [unit for unit in work if case in unit["cases"]]
        require(len(matches) == 1 and matches[0]["fixture"] is None
                and matches[0]["cases"] == matches[0].get("selections") == [case],
                "Standalone disposable boundary changed: " + case)
    return {"candidate_android": len(new_a), "candidate_jvm": len(new_j),
            "added_android": len(expected_a), "added_jvm": len(expected_j),
            "standalone_android": len(standalone), "shard_counts": counts}


def verify(prior_raw, candidate_raw, source, tree, product, product_tree, run,
           *, record_raw=None):
    expected = record(RECORD.read_bytes() if record_raw is None else record_raw)
    p = expected["prior"]
    require(sha(prior_raw) == p["plan_sha256"], "Untrusted prior original plan bytes")
    prior, candidate = decode(prior_raw), decode(candidate_raw)
    verify_identity(prior, p["source"], p["tree"], p["product_source"], p["product_tree"], p["run"])
    verify_identity(candidate, source, tree, product, product_tree, run)
    require(source != p["source"] and tree != p["tree"] and product != p["product_source"]
            and product_tree != p["product_tree"] and run != p["run"], "Prior evidence is not a new candidate")
    old_a, old_j, _ = inventory(prior)
    require((len(old_a), len(old_j)) == (p["android_count"], p["jvm_count"]),
            "Unexpected prior admitted case inventory")
    candidate_android, _, _ = inventory(candidate)
    focused = set(expected["candidate_focused_android"])
    require(len(focused) == 157 and focused <= candidate_android.keys(), "Missing exact focused Android case")
    result = verify_case_continuity(prior, candidate, expected["new_android"], expected["new_jvm"],
                                    expected["prior_standalone_android"], expected["prior_standalone_classes"])
    return {
        "scope": "draft-coverage-continuity-only-not-certification-or-admission",
        "source": source, "tree": tree, "product_source": product, "product_tree": product_tree,
        "run": run, "candidate_plan_sha256": sha(candidate_raw),
        "prior_plan_sha256": p["plan_sha256"], "prior_mixed_admission_run": p["mixed_admission_run"],
        "draft_record_sha256": RECORD_SHA, "focused_android": len(focused), **result,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prior_plan", type=Path)
    parser.add_argument("candidate_plan", type=Path)
    parser.add_argument("--source", required=True)
    parser.add_argument("--tree", required=True)
    parser.add_argument("--product-source", required=True)
    parser.add_argument("--product-tree", required=True)
    parser.add_argument("--run", required=True, type=int)
    args = parser.parse_args()
    print(json.dumps(verify(args.prior_plan.read_bytes(), args.candidate_plan.read_bytes(),
                            args.source, args.tree, args.product_source, args.product_tree,
                            args.run), sort_keys=True, indent=2))


if __name__ == "__main__":
    main()
