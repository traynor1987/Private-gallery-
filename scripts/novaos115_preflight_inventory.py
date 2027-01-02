#!/usr/bin/env python3
"""Read-only compiled Android inventory preflight. Never admits release evidence."""
import hashlib
import json
import re
import sys
from pathlib import Path

DRAFT = Path(__file__).resolve().parents[1] / "docs/novaos115/preflight-3883753/provisional-partition.json"
PIN = "3c4e0f2e57b6ddc2bdf34f1666b6ad3f4b83dc9ab389350f075341b9464a943d"

def require(condition, reason):
    if not condition:
        raise ValueError(reason)

def discovered(output):
    cases = set()
    status = {}
    for line in output.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, _, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            status[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            if line == "INSTRUMENTATION_STATUS_CODE: 1":
                identity = status["class"] + "#" + status["test"]
                require(identity.startswith("uk.co.traynor.privategallery."), "Unexpected test namespace")
                require(identity not in cases, "Duplicate discovery identity")
                cases.add(identity)
            status.clear()
    require(cases and "INSTRUMENTATION_CODE: -1" in output, "Incomplete discovery")
    require(re.search(rf"(?m)^OK \({len(cases)} tests?\)\s*$", output), "Discovery count mismatch")
    return cases

def baseline():
    raw = DRAFT.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == PIN, "Pinned draft changed")
    data = json.loads(raw)
    cases = [case for s in data["shards"] for w in s["work"] for case in w["cases"]]
    require(len(cases) == len(set(cases)) == data["expected_android"] == 1776, "Partition mismatch")
    new = set(data["new_isolated_android"])
    require(len(new) == 33 and new <= set(cases), "Draft additions mismatch")
    return set(cases) - new, new

def main():
    old, draft_new = baseline()
    require(len(old) == 1743, "Historical Android count mismatch")
    actual = discovered(Path(sys.argv[1]).read_text())
    missing = sorted(old - actual)
    missing_draft = sorted(draft_new - actual)
    result = {"scope": "DISCOVERY_ONLY_NOT_TEST_PASS_OR_CERTIFICATION",
              "count": len(actual), "historical_count": len(old), "historical_missing": missing,
              "draft_additions_missing": missing_draft, "new_from_baseline": sorted(actual - old),
              "cases": sorted(actual), "pass": not missing and not missing_draft}
    Path(sys.argv[2]).write_text(json.dumps(result, sort_keys=True) + "\n")
    print(f"Compiled Android identities: {len(actual)}; historical missing: {len(missing)}; proposed missing: {len(missing_draft)}")
    require(result["pass"], "Required historical or proposed cases absent: independent review needed")

if __name__ == "__main__":
    main()
