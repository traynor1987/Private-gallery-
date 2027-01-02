#!/usr/bin/env python3
"""Offline exact inventory/partition preparation. Never authorizes certification."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET
import zipfile

SHA40 = re.compile(r"[0-9a-f]{40}")
SHA64 = re.compile(r"[0-9a-f]{64}")
PRIOR_WRAPPER = "21673410713545e068c05b38a77b00d8d894bd90"
PRIOR_RUN = 53202161987
PRIOR_SHARED = "1964c5404be2dac8622fade369b68190f1eabf3231f68d427b057223d1b4a46c"
PRIOR_PLAN = "a47ea96f9d2051de46a9ba9504be947d3bad802fc798bcbfe051584918ca651f"
PARTITION_TOOL = "6a2dabbc87e56899c53bd80416833e272b716f5ae6aa2478e63144192823cdb0"

def need(test, reason):
    if not test:
        raise ValueError(reason)

def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def unique(pairs):
    out = {}
    for key, value in pairs:
        need(key not in out, "Duplicate JSON key")
        out[key] = value
    return out

def read_json(path):
    return json.loads(path.read_bytes(), object_pairs_hook=unique)

def identities(values):
    need(isinstance(values, list) and all(isinstance(v, str) and
         re.fullmatch(r"[\w.$]+#[\w$ .()\[\],:-]+", v) for v in values), "Invalid case identities")
    need(len(values) == len(set(values)), "Duplicate case")
    return set(values)

def parse_provenance(path, source, tree, expected_scope=None):
    pairs = [line.split("=", 1) for line in path.read_text().splitlines() if line]
    need(all(len(p) == 2 for p in pairs), "Invalid provenance")
    d = unique(pairs)
    need(d.get("product") == source and d.get("product_tree") == tree and
         d.get("workflow_commit") == source, "Diagnostic not bound to exact product source/tree")
    if expected_scope is not None:
        need(d.get("scope") == expected_scope, "Wrong run mode; preview is not normal debug certification discovery")
    need(re.fullmatch(r"[1-9][0-9]*", d.get("run", "")) and d.get("attempt") == "1",
         "Invalid run provenance")
    return d

def android_cases(path):
    d = read_json(path)
    need(d["scope"] == "NORMAL_DEBUG_DISCOVERY_ONLY_NOT_TEST_PASS_OR_CERTIFICATION" and d["pass"] is True and
         d["historical_count"] == 1743 and not d["historical_missing"] and not d["draft_additions_missing"],
         "Incomplete compiled Android inventory")
    cases = identities(d["cases"])
    need(len(cases) == d["count"], "Compiled Android count mismatch")
    return cases

def jvm_cases(directory):
    reports = sorted(directory.rglob("TEST-*.xml"))
    need(reports, "Missing full JVM XML")
    cases = []
    for report in reports:
        root = ET.parse(report).getroot()
        need(root.tag == "testsuite", "Unexpected JVM report type")
        found = list(root.iter("testcase"))
        need(int(root.get("tests", -1)) == len(found), "JVM suite count mismatch")
        need(all(int(root.get(k, 0)) == 0 for k in ("failures", "errors", "skipped")), "Nonpassing JVM suite")
        for case in found:
            need(all(case.find(k) is None for k in ("failure", "error", "skipped")), "Nonpassing JVM case")
            cases.append(case.attrib["classname"]+"#"+case.attrib["name"])
    return identities(cases)

def historical(shared):
    need(digest(shared) == PRIOR_SHARED, "Wrong historical shared archive")
    with zipfile.ZipFile(shared) as z:
        raw = z.read("plan.json")
    need(hashlib.sha256(raw).hexdigest() == PRIOR_PLAN, "Wrong historical plan hash")
    p = json.loads(raw, object_pairs_hook=unique)
    need(p["source"] == PRIOR_WRAPPER and p["run_id"] == PRIOR_RUN, "Wrong prior wrapper/run")
    aa = identities([case for s in p["shards"] for w in s["work"] for case in w["cases"]])
    jj = identities(p["jvm_cases"])
    need(len(aa) == 1743 and len(jj) == 1404, "Wrong prior case counts")
    return aa, jj

def classify(old_a, old_j, actual_a, actual_j, review, source, tree):
    need(SHA40.fullmatch(source) and SHA40.fullmatch(tree), "Invalid product identity")
    need(old_a <= actual_a and old_j <= actual_j, "Historical test missing")
    added_a, added_j = actual_a-old_a, actual_j-old_j
    need(set(review) == {"scope","source","tree","new_android_ordinary","new_jvm",
                        "unresolved_fixture_cases"} and
         review["scope"] == "SOURCE_REVIEW_PREPARATION_ONLY" and
         review["source"] == source and review["tree"] == tree, "Stale or invalid review input")
    need(not review["unresolved_fixture_cases"], "Unresolved new dedicated fixture")
    need(identities(review["new_android_ordinary"]) == added_a and
         identities(review["new_jvm"]) == added_j, "New case review does not exactly cover compiled additions")
    return {
        "status":"PROVISIONAL_SOURCE_STATIC_INVENTORY_NOT_COMPILED_OR_CERTIFIED",
        "source":source,"tree":tree,"prior_shared_sha256":PRIOR_SHARED,"prior_plan_sha256":PRIOR_PLAN,
        "prior_wrapper":PRIOR_WRAPPER,"prior_run":PRIOR_RUN,"removed_or_unmatched":[],
        "expected_android":len(actual_a),"expected_jvm":len(actual_j),
        "new_android":sorted(added_a),"new_jvm":sorted(added_j)
    }

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--shared",type=Path,required=True)
    p.add_argument("--android",type=Path,required=True)
    p.add_argument("--provenance",type=Path,required=True)
    p.add_argument("--jvm",type=Path,required=True)
    p.add_argument("--jvm-provenance",type=Path,required=True)
    p.add_argument("--source",required=True)
    p.add_argument("--tree",required=True)
    p.add_argument("--review",type=Path,required=True)
    p.add_argument("--partition-tool",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    a=p.parse_args()
    pr=parse_provenance(a.provenance,a.source,a.tree,"NORMAL_DEBUG_CERTIFICATION_PREFLIGHT_NO_RELEASE_AUTHORITY")
    jr=parse_provenance(a.jvm_provenance,a.source,a.tree,"NORMAL_DEBUG_CERTIFICATION_PREFLIGHT_NO_RELEASE_AUTHORITY")
    old_a,old_j=historical(a.shared)
    actual_a,actual_j=android_cases(a.android),jvm_cases(a.jvm)
    provisional=classify(old_a,old_j,actual_a,actual_j,read_json(a.review),a.source,a.tree)
    # The historical planner preserves all five fixture groups, checks selector
    # expansion and keeps the previously failing S2/S4 workload unchanged.
    need(digest(a.partition_tool)==PARTITION_TOOL, "Unreviewed partition planner")
    spec=importlib.util.spec_from_file_location("prior_draft_partition",a.partition_tool)
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    result=module.draft(a.shared,provisional)
    result["status"]="COMPILED_INVENTORY_PARTITION_DRAFT_NOT_CERTIFICATION"
    result["android_discovery_run"]=int(pr["run"])
    result["jvm_run"]=int(jr["run"])
    result["android_inventory_sha256"]=digest(a.android)
    result["review_sha256"]=digest(a.review)
    result["jvm_xml_sha256"]={str(x.relative_to(a.jvm)):digest(x) for x in sorted(a.jvm.rglob("TEST-*.xml"))}
    with a.output.open("x") as f:
        json.dump(result,f,sort_keys=True,indent=2);f.write("\n")
    print("Prepared draft:", result["expected_android"], "Android identities,",result["expected_jvm"],"JVM identities; not certification.")
if __name__=="__main__":
    main()
