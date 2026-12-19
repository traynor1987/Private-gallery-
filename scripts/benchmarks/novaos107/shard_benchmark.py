#!/usr/bin/env python3
"""Read-only allocation replay of the certified Build 106 inputs; never certification."""
import argparse
from collections import Counter
from copy import deepcopy
import hashlib
import json
from pathlib import Path
import zipfile

PREPARE_SHA = "d8f3b91f649b7061b30bc01b8b37c9a8e67efe84cfc543e8025ba6766da7d92b"
AGGREGATE_SHA = "ff83c1f9773b0ee0a13f1655eaacf618cc3bd68b9ea276a4ffc9ada4f65ab7c8"
PLAN_SHA = "f06e8f1b9441557d14393cb8823c8e6fc8cdc8ea46a98a8441ba432b4db9f93b"
CERT_SOURCE = "1f9d67a69c69d468a8b7a75c2c384749bcd08113"
CERT_TREE = "e845310dd643eb05b8a1f10762f30ff1b8bb8e4f"
PRODUCT_TREE = "d015e32604f3a4ed66fd9fbc7ceeb39b27d31c7e"
PRODUCT_SOURCE = "88fd2d80ae1ef844f070fd18cf13e729b21e51f2"
RUN = 50358989826

def require(predicate,message):
    if not predicate: raise ValueError(message)

def sha_file(path):
    with Path(path).open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def canonical(value):
    return json.dumps(value,sort_keys=True,separators=(",",":"),ensure_ascii=True)

def strict_object(items):
    result={}
    for k,v in items:
        require(k not in result,"Duplicate JSON field")
        result[k]=v
    return result

def read_json(raw):
    return json.loads(raw,object_pairs_hook=strict_object)

def read_member(z,name):
    matches=[i for i in z.infolist() if i.filename==name]
    require(len(matches)==1 and matches[0].file_size<8*1024*1024,"Missing, ambiguous or oversized receipt")
    return z.read(matches[0])

def inspect(layout,count):
    require(type(count) is int and count in (8,16),"Only 8 or 16 trial shards")
    require([s["shard"] for s in layout]==list(range(1,count+1)),"Invalid shard cardinality/order")
    all_cases=set();fixtures=set();units=Counter()
    for shard in layout:
        tasks=shard["work"]
        require(tasks,"Empty shard")
        require(sum(t["fixture"] is not None for t in tasks)<=1,"Dedicated fixtures must have separate runners")
        weight=0
        for t in tasks:
            require(set(t)=={"cases","fixture","selections","weight_ms"},"Unexpected work unit schema")
            cases=t["cases"]; selections=t["selections"]; fixture=t["fixture"]
            require(isinstance(cases,list) and cases and all(isinstance(c,str) and c.count("#")==1 for c in cases),"Invalid case")
            require(len(set(cases))==len(cases) and not all_cases.intersection(cases),"Duplicate case")
            require(isinstance(selections,list) and all(isinstance(s,str) and s for s in selections)
                    and len(set(selections))==len(selections),"Invalid selections")
            require(type(t["weight_ms"]) is int and t["weight_ms"]>0,"Invalid weight")
            if fixture is not None:
                require(isinstance(fixture,str) and fixture and fixture not in fixtures,"Duplicate fixture")
                fixtures.add(fixture)
            else:
                require(selections,"Broad batch missing selector")
            all_cases.update(cases);weight+=t["weight_ms"];units[canonical(t)]+=1
        require(type(shard["estimated_ms"]) is int and weight==shard["estimated_ms"],"Shard weight differs")
    return all_cases,units

def validate_layout(plan,layout,count):
    original=inspect(plan["shards"],8)
    require(inspect(layout,count)==original,"Case or complete work-unit inventory differs")

def repartition(plan,count):
    require(type(count) is int and count in (8,16),"Only 8 or 16 trial shards")
    inspect(plan["shards"],8)
    if count==8: return deepcopy(plan["shards"])
    work=deepcopy([t for s in plan["shards"] for t in s["work"]])
    require(len(work)>=count,"Insufficient atomic units")
    fixtures=sorted((t for t in work if t["fixture"] is not None),key=lambda t:(-t["weight_ms"],t["fixture"]))
    broad=sorted((t for t in work if t["fixture"] is None),key=lambda t:(-t["weight_ms"],canonical(t)))
    require(len(fixtures)<=count,"Insufficient isolated fixture runners")
    layout=[{"shard":i,"estimated_ms":0,"work":[]} for i in range(1,count+1)]
    def add(s,t):
        s["work"].append(t);s["estimated_ms"]+=t["weight_ms"]
    for s,t in zip(layout,fixtures):add(s,t)
    for t in broad:add(min(layout,key=lambda s:(s["estimated_ms"],s["shard"])),t)
    validate_layout(plan,layout,count)
    return layout

def load_certified_inputs(prepare,aggregate):
    require(sha_file(prepare)==PREPARE_SHA,"Prepare ZIP digest differs")
    require(sha_file(aggregate)==AGGREGATE_SHA,"Aggregate ZIP digest differs")
    with zipfile.ZipFile(prepare) as z:
        raw=read_member(z,"plan.json"); prep=read_json(read_member(z,"receipt.json"))
    with zipfile.ZipFile(aggregate) as z:
        agg=read_json(read_member(z,"receipt.json"))
    digest=hashlib.sha256(raw).hexdigest()
    require(digest==PLAN_SHA==agg["plan_sha256"],"Plan digest differs")
    p=read_json(raw)
    require(p["source"]==CERT_SOURCE and p["tree"]==CERT_TREE and p["run_id"]==RUN
            and p["product_tree"]==PRODUCT_TREE and p["product_source"]==PRODUCT_SOURCE,"Wrong certified source")
    require(prep["decision"]==agg["decision"]=="PASS" and prep["attempt"]==1 and agg["attempt"]==2,"Unexpected receipt state")
    keys=("schema","source","tree","run_id","app_sha256","instrumentation_sha256","toolchain_sha256","baseline_sha256","discovery_sha256")
    require(all(p[k]==prep[k]==agg[k] for k in keys),"Preparation/aggregate binding differs")
    require(all(p[k]==agg[k] for k in ("product_source","product_tree","scope_sha256")),"Scope differs")
    cases,_=inspect(p["shards"],8)
    require(len(cases)==agg["android_cases"]==1452 and len(set(p["jvm_cases"]))==len(p["jvm_cases"])==agg["jvm_cases"]==928,"Inventory differs")
    require([s["shard"] for s in agg["shards"]]==list(range(1,9)),"Missing historical shard evidence")
    for s,row in zip(p["shards"],agg["shards"]):
        require(row["android_cases"]==sum(len(t["cases"]) for t in s["work"]),"Receipt count mismatch")
    return p,agg,digest

def verify_trial(layout,binding,receipts):
    """Structural diagnostic receipt validation only; hosted metadata/artifact auth is separate."""
    fields={"plan_sha256","source","tree","toolchain_sha256","app_sha256","instrumentation_sha256",
            "workflow_sha256","run_id","attempt","arm"}
    require(set(binding)==fields and type(binding["attempt"]) is int and binding["attempt"]==1 and type(binding["arm"]) is int and type(binding["run_id"]) is int and binding["run_id"]>0,"Invalid trial binding")
    import re
    for k in fields-{"run_id","attempt","arm"}:
        require(isinstance(binding[k],str) and re.fullmatch("[0-9a-f]{40}" if k in {"source","tree"} else "[0-9a-f]{64}",binding[k]),"Invalid digest")
    inspect(layout,binding["arm"])
    require(len(receipts)==len(layout),"Missing or extra trial receipt")
    by_shard={};jobs=set()
    for r in receipts:
        require(all(type(r.get(k)) is type(binding[k]) and r.get(k)==binding[k] for k in fields) and r.get("mode")=="benchmark-only"
                and r.get("result")=="PASS","Diagnostic receipt binding/status differs")
        shard=r.get("shard");job=r.get("job_id")
        require(type(shard) is int and shard not in by_shard and type(job) is int and job>0 and job not in jobs,"Duplicate or malformed job/shard")
        by_shard[shard]=r;jobs.add(job)
    for s in layout:
        r=by_shard.get(s["shard"])
        require(r is not None and r.get("cases")==sorted(c for t in s["work"] for c in t["cases"]),"Trial exact case inventory differs")

def summarize(plan,receipt,digest):
    def arm(n):
        shards=repartition(plan,n)
        return {"max_estimated_ms":max(s["estimated_ms"] for s in shards),
                "total_estimated_ms":sum(s["estimated_ms"] for s in shards),
                "assignments":[{"shard":s["shard"],"estimated_ms":s["estimated_ms"],
                  "cases":sum(len(t["cases"]) for t in s["work"]),
                  "fixtures":[t["fixture"] for t in s["work"] if t["fixture"]],
                  "work_unit_sha256":[hashlib.sha256(canonical(t).encode()).hexdigest() for t in s["work"]]} for s in shards]}
    return {"mode":"planning-only-not-certification","historical_plan_sha256":digest,
            "historical_run":receipt["run_id"],"android_cases":receipt["android_cases"],"jvm_cases":receipt["jvm_cases"],
            "work_units":sum(len(s["work"]) for s in plan["shards"]),
            "eight":arm(8),"sixteen":arm(16),
            "historical_successful_shard_job_seconds":[s["elapsed_seconds"] for s in receipt["shards"]],
            "historical_prepare_seconds":receipt["prepare"]["elapsed_seconds"],
            "historical_wall_seconds_including_retry":receipt["elapsed_seconds"]}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prepare",type=Path);parser.add_argument("aggregate",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    plan,receipt,digest=load_certified_inputs(args.prepare,args.aggregate)
    with args.output.open("x") as f:
        json.dump(summarize(plan,receipt,digest),f,indent=2,sort_keys=True);f.write("\n")

if __name__=="__main__":main()
