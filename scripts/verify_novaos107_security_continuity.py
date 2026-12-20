#!/usr/bin/env python3
"""Coverage preflight only; never certifies, signs, publishes or executes tests.

Require the exact protected Build 106 input plan and V20 discovery evidence,
then check a newly generated final plan against both. Always retain and run
the existing protected certification gates on the final source/APK bytes.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile

PRIOR_ZIP = "d8f3b91f649b7061b30bc01b8b37c9a8e67efe84cfc543e8025ba6766da7d92b"
PRIOR_PLAN = "f06e8f1b9441557d14393cb8823c8e6fc8cdc8ea46a98a8441ba432b4db9f93b"
V20_ZIP = "02ed7417bfe63b33b74c8b498f490d6a4e6fbf208e785a8261df738c844716e1"
V20_PLAN = "ba4b78b6144479c1c17e78d3c6e1317c9fe96eb6f1d72968e1deb7b72221136f"
BASELINE = "a2158f524979aea67b7b15bd882f209fe98152031ffb5f81a381a9ad6b721917"
V20_SOURCE = "5c0b39606adf2f873a7c67eacb9e2cfb21c0d8ad"
V20_TREE = "0437bad300b366ed200d5306a1db39133f79b6ca"
FIXTURES = {None, "evidence-locker", "native-routes", "process-restarts", "sms-role", "guardian"}
CASE = re.compile(r"[A-Za-z0-9_.$]+#[A-Za-z0-9_$]+")
JVM_CASE = re.compile(r"[A-Za-z0-9_.$]+#[^\x00-\x1f\x7f]+")
HEX40 = re.compile(r"[a-f0-9]{40}")
HEX64 = re.compile(r"[a-f0-9]{64}")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(path):
    with Path(path).open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def identity(raw, expected):
    require(hashlib.sha256(raw).hexdigest() == expected, "Plan SHA mismatch")
    return json.loads(raw)


def unique_entry(z, name):
    values = [entry for entry in z.infolist() if entry.filename == name]
    require(len(values) == 1 and values[0].file_size <= 2_000_000, f"Unexpected {name} inventory")
    return z.read(values[0])


def inventory(plan):
    require(plan.get("schema") == 1, "Unexpected plan schema")
    require(plan.get("baseline_sha256") == BASELINE, "Prior planner baseline changed")
    for key in ("source", "tree"):
        require(isinstance(plan.get(key), str) and HEX40.fullmatch(plan[key]), f"Invalid {key}")
    for key in ("app_sha256", "instrumentation_sha256", "discovery_sha256", "toolchain_sha256"):
        require(isinstance(plan.get(key), str) and HEX64.fullmatch(plan[key]), f"Invalid {key}")
    require(type(plan.get("run_id")) is int and plan["run_id"] > 0, "Invalid run ID")
    shards = plan.get("shards")
    require(isinstance(shards, list) and len(shards) == 8, "Expected exactly eight shards")
    require([s.get("shard") for s in shards] == list(range(1, 9)), "Shard IDs missing or repeated")
    android = {}
    shard_counts = []
    for shard in shards:
        works = shard.get("work")
        require(isinstance(works, list) and bool(works), "Empty shard")
        count = 0
        for work in works:
            fixture = work["fixture"]
            require(fixture in FIXTURES, f"Unknown fixture {fixture}")
            cases = work["cases"]
            require(isinstance(cases, list) and bool(cases), "Empty work")
            for case in cases:
                require(isinstance(case, str) and CASE.fullmatch(case), f"Invalid case {case}")
                require(case not in android, f"Duplicate Android case {case}")
                android[case] = fixture
                count += 1
        shard_counts.append(count)
    jvm = plan.get("jvm_cases")
    require(isinstance(jvm, list) and bool(jvm), "Empty JVM inventory")
    require(all(isinstance(c, str) and JVM_CASE.fullmatch(c) for c in jvm), "Invalid JVM case")
    require(len(jvm) == len(set(jvm)), "Duplicate JVM case")
    return android, set(jvm), shard_counts


def continuous(before, after):
    ba, bj, _ = before
    aa, aj, _ = after
    require(ba.keys() <= aa.keys(), f"Missing Android cases: {sorted(ba.keys()-aa.keys())}")
    require(bj <= aj, f"Missing JVM cases: {sorted(bj-aj)}")
    moved = sorted(c for c in ba if ba[c] != aa[c])
    require(not moved, f"Changed existing fixture assignment: {moved}")


def trusted_plans(prior, v20):
    require(sha(prior) == PRIOR_ZIP, "Untrusted Build 106 ZIP")
    require(sha(v20) == V20_ZIP, "Untrusted V20 ZIP")
    with ZipFile(prior) as z:
        old = identity(unique_entry(z, "plan.json"), PRIOR_PLAN)
    with ZipFile(v20) as z:
        current = identity(unique_entry(z, "preparation-plan.json"), V20_PLAN)
        expected_android = unique_entry(z, "android-discovery-inventory.txt").decode().splitlines()
        expected_jvm = unique_entry(z, "jvm-inventory.txt").decode().splitlines()
    require(old["run_id"] == 50358989826, "Unexpected prior run")
    require(current["run_id"] == 50620012031 and current["source"] == V20_SOURCE and
            current["tree"] == V20_TREE, "Unexpected V20 source/run")
    before, after = inventory(old), inventory(current)
    require((len(before[0]), len(before[1])) == (1452, 928), "Unexpected prior case counts")
    require((len(after[0]), len(after[1])) == (1537, 998), "Unexpected V20 case counts")
    require(sorted(after[0]) == sorted(expected_android), "V20 discovery and plan differ")
    require(sorted(after[1]) == sorted(expected_jvm), "V20 JVM inventory and plan differ")
    continuous(before, after)
    return before, after


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("prior_zip", type=Path)
    p.add_argument("v20_zip", type=Path)
    p.add_argument("--candidate-plan", type=Path)
    p.add_argument("--candidate-source")
    p.add_argument("--candidate-tree")
    p.add_argument("--candidate-run", type=int)
    args = p.parse_args()
    prior, v20 = trusted_plans(args.prior_zip, args.v20_zip)
    output = {"scope": "coverage-continuity-only-not-certification",
              "build106": {"android": len(prior[0]), "jvm": len(prior[1])},
              "v20": {"android": len(v20[0]), "jvm": len(v20[1]), "shard_counts": v20[2]}}
    if args.candidate_plan is not None:
        require(args.candidate_source and args.candidate_tree and args.candidate_run,
                "Candidate source, tree and run must be pinned explicitly")
        final = json.loads(args.candidate_plan.read_bytes())
        require((final["source"], final["tree"], final["run_id"]) ==
                (args.candidate_source, args.candidate_tree, args.candidate_run), "Wrong candidate identity")
        after = inventory(final)
        continuous(prior, after)
        continuous(v20, after)
        output["candidate"] = {"android": len(after[0]), "jvm": len(after[1]), "shard_counts": after[2],
                               "source": final["source"], "tree": final["tree"], "run": final["run_id"],
                               "plan_sha256": sha(args.candidate_plan)}
    else:
        require(not any((args.candidate_source, args.candidate_tree, args.candidate_run)),
                "Candidate identity without plan")
    print(json.dumps(output, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
