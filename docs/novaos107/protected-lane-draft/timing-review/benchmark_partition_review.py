"""Review-only 8/16 estimate; cannot authorize or run certification/CI."""
from collections import Counter
from hashlib import sha256
from pathlib import Path
import argparse
import json

from verify_novaos107_security_continuity import inventory, require

BASELINE_RECEIPT_SHA256 = "1d2d58206686df661d46032330b15bcbad4a9f525b02ad4f69fb85f020804728"
BASELINE_RECEIPT_ZIP_SHA256 = "ff83c1f9773b0ee0a13f1655eaacf618cc3bd68b9ea276a4ffc9ada4f65ab7c8"
SCOPE = "ESTIMATE_ONLY_NOT_RUN_NOT_CERTIFICATION"
FIXTURES = {None, "native-routes", "evidence-locker", "process-restarts", "guardian", "sms-role"}


def unique(pairs):
    out = {}
    for k, v in pairs:
        require(k not in out, "Duplicate JSON key")
        out[k] = v
    return out


def encoded(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":")).encode()


def whole_tasks(shards, n):
    require(type(shards) is list and [s.get("shard") for s in shards] == list(range(1, n + 1)),
            "Missing or duplicate shard")
    tasks = Counter()
    fixture_ids = set()
    cases = set()
    for shard in shards:
        require(set(shard) == {"shard", "estimated_ms", "work"} and shard["work"], "Invalid shard")
        fixtures = []
        total = 0
        for task in shard["work"]:
            require(set(task) == {"cases", "fixture", "selections", "weight_ms"}, "Unknown work shape")
            require(task["fixture"] in FIXTURES and type(task["weight_ms"]) is int and task["weight_ms"] > 0,
                    "Invalid fixture/estimate")
            require(type(task["cases"]) is list and task["cases"] and len(set(task["cases"])) == len(task["cases"])
                    and not cases.intersection(task["cases"]), "Missing/duplicate work case")
            require(type(task["selections"]) is list and all(type(x) is str for x in task["selections"]),
                    "Invalid selection")
            cases.update(task["cases"])
            total += task["weight_ms"]
            tasks[encoded(task)] += 1
            if task["fixture"] is not None:
                require(task["fixture"] not in fixture_ids, "Split/repeated dedicated fixture")
                fixture_ids.add(task["fixture"])
                fixtures.append(task["fixture"])
        require(len(fixtures) <= 1 and shard["estimated_ms"] == total,
                "Co-located dedicated fixtures or wrong estimated weight")
    return tasks


def estimate(raw):
    plan = json.loads(raw, object_pairs_hook=unique)
    android, jvm, _ = inventory(plan)  # original eight-shard canonical checks
    original = whole_tasks(plan["shards"], 8)
    work = [json.loads(k) for k in original.elements()]
    require(len(work) >= 16, "Not enough indivisible tasks for sixteen separate shards")
    heavy = sorted((w for w in work if w["fixture"] is not None), key=lambda w: (-w["weight_ms"],w["fixture"]))
    other = sorted((w for w in work if w["fixture"] is None), key=lambda w: (-w["weight_ms"],w["cases"][0]))
    alternate = [{"shard": i, "estimated_ms": 0, "work": []} for i in range(1,17)]
    def assign(shard, task):
        shard["work"].append(task)
        shard["estimated_ms"] += task["weight_ms"]
    for shard, task in zip(alternate, heavy):
        assign(shard, task)
    for task in other:
        assign(min(alternate,key=lambda s:(s["estimated_ms"],s["shard"])), task)
    require(whole_tasks(alternate,16)==original, "Different exact work/fixture/selection inventory")
    return {"scope":SCOPE,"source":plan["source"], "tree":plan["tree"],
            "original_plan_sha256":sha256(raw).hexdigest(),
            "android_cases":len(android), "jvm_cases":len(jvm),
            "exact_work_inventory_sha256":sha256(b"\n".join(sorted(original.elements()))).hexdigest(),
            "estimated_eight_max_ms":max(s["estimated_ms"] for s in plan["shards"]),
            "estimated_sixteen_max_ms":max(s["estimated_ms"] for s in alternate),
            "estimated_total_ms":sum(s["estimated_ms"] for s in alternate),
            "alternate_partition_review_only":alternate,
            "actual_cold_warm_wall_and_runner_time":None,"owner_choice":None}


def historical_receipt(raw):
    require(sha256(raw).hexdigest()==BASELINE_RECEIPT_SHA256,"Different independently downloaded Build106 receipt")
    r=json.loads(raw,object_pairs_hook=unique)
    require((r["run_id"],r["attempt"],r["decision"],r["android_cases"],r["jvm_cases"])==(50358989826,2,"PASS",1452,928),
            "Wrong historical receipt")
    require([s["shard"] for s in r["shards"]]==list(range(1,9)) and [s["shard"] for s in r["shards"] if s["attempt"]==2]==[6],
            "Unexpected effective retry inventory")
    return {"scope":"HISTORICAL_BUILD106_EFFECTIVE_TIMINGS_ONLY", "run":r["run_id"], "attempt":r["attempt"],
            "source":r["source"],"tree":r["tree"],"receipt_sha256":BASELINE_RECEIPT_SHA256,
            "zip_sha256":BASELINE_RECEIPT_ZIP_SHA256,"observed_elapsed_including_retry_seconds":r["elapsed_seconds"],
            "prepare_seconds":r["prepare"]["elapsed_seconds"],
            "effective_shard_runner_seconds":sum(s["elapsed_seconds"] for s in r["shards"]),
            "effective_android_step_seconds":sum(s["android_step_seconds"] for s in r["shards"]),
            "slowest_effective_shard_seconds":max(s["elapsed_seconds"] for s in r["shards"]),
            "full_runner_time_unknown":True, "cold_warm_classification_unknown":True}


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt",type=Path)
    p.add_argument("--eight-plan",type=Path)
    a=p.parse_args()
    result={"historical":historical_receipt(a.receipt.read_bytes())}
    if a.eight_plan:
        result["estimate"]=estimate(a.eight_plan.read_bytes())
    print(json.dumps(result,indent=2,sort_keys=True))
