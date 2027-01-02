#!/usr/bin/env python3
"""Read-only source-inventory planning ONLY. Never authorizes CI or certification."""
import argparse, copy, hashlib, json, re, sys, zipfile
from collections import defaultdict
from pathlib import Path

H = lambda raw: hashlib.sha256(raw).hexdigest()
def require(ok, message):
    if not ok: raise ValueError(message)

def expand(selector, byclass):
    identities=[]
    for token in selector.split(","):
        members = [token] if "#" in token else sorted(byclass[token])
        require(members, "Empty selector: "+token)
        identities.extend(members)
    return identities

def draft(shared, provisional):
    require(H(shared.read_bytes()) == provisional["prior_shared_sha256"], "Wrong historical shared archive")
    with zipfile.ZipFile(shared) as archive:
        raw=archive.read("plan.json")
    require(H(raw)==provisional["prior_plan_sha256"], "Wrong historical plan")
    old=json.loads(raw)
    require(old["source"]==provisional["prior_wrapper"] and old["run_id"]==provisional["prior_run"], "Wrong historical wrapper/run")
    require(provisional["status"]=="PROVISIONAL_SOURCE_STATIC_INVENTORY_NOT_COMPILED_OR_CERTIFIED", "Wrong inventory classification")
    require(not provisional["removed_or_unmatched"], "Missing source case(s); stop for review")
    require([s["shard"] for s in old["shards"]]==list(range(1,9)), "Eight historical shards required")
    olda=[c for s in old["shards"] for w in s["work"] for c in w["cases"]]
    oldj=old["jvm_cases"]
    require(len(olda)==len(set(olda))==1743 and len(oldj)==len(set(oldj))==1404, "Historical case counts changed")
    na, nj = provisional["new_android"], provisional["new_jvm"]
    require(len(na)==len(set(na)) and len(nj)==len(set(nj)) and not set(na)&set(olda) and not set(nj)&set(oldj), "New case duplicates old source or itself")
    require(all(re.fullmatch(r"[\w.]+#[\w$ ]+",s) for s in na+nj), "Unrecognized source test identifier")
    require(len(olda)+len(na)==provisional["expected_android"] and len(oldj)+len(nj)==provisional["expected_jvm"], "Unexpected provisional totals")
    byclass=defaultdict(set)
    for c in olda: byclass[c.split("#")[0]].add(c)
    byclass_new=copy.deepcopy(byclass)
    added_classes=set()
    for c in na:
        cls=c.split("#")[0]
        byclass_new[cls].add(c)
        added_classes.add(cls)
    shards=copy.deepcopy(old["shards"])
    rewrites=[]
    fixtures_before=[]
    for shard in shards:
        for work in shard["work"]:
            if work["fixture"]:
                require(not any("#" not in sel and sel in added_classes for b in work["selections"] for sel in b.split(",")), "Review changed fixture selector")
                fixtures_before.append(copy.deepcopy(work))
                continue
            for i,batch in enumerate(work["selections"]):
                tokens=batch.split(",")
                rewritten=[]
                for token in tokens:
                    if token in added_classes:
                        replacement=sorted(byclass[token])
                        require(replacement, "Unexpected new-only class in old selector")
                        rewritten.extend(replacement)
                        rewrites.append({"shard":shard["shard"],"class":token,"replacement":replacement})
                    else: rewritten.append(token)
                work["selections"][i]=",".join(rewritten)
            selected=[c for b in work["selections"] for c in expand(b,byclass_new)]
            require(len(selected)==len(set(selected)) and set(selected)==set(work["cases"]), "Old selectors no longer expand exactly")
    # Preserve original shard 2 and 4 workload; add other tests as single-case app-data-clear batches.
    # Old measured time estimates remain historical; budget each new case 12s + 12s batch overhead.
    for case in sorted(na):
        s=min((s for s in shards if s["shard"] not in (2,4)),key=lambda s:(s["estimated_ms"],s["shard"]))
        s["work"].append({"cases":[case],"fixture":None,"selections":[case],"weight_ms":24000})
        s["estimated_ms"]+=24000
    fixtures_after=[w for s in shards for w in s["work"] if w["fixture"]]
    require(fixtures_after==fixtures_before, "Original fixtures altered")
    seen=[]
    for s in shards:
        require(sum(w["weight_ms"] for w in s["work"])==s["estimated_ms"],"Wrong shard estimate")
        require(sum(w["fixture"] is not None for w in s["work"])<=1, "Mixed dedicated fixtures")
        for w in s["work"]:
            seen.extend(w["cases"])
            if not w["fixture"]:
                expanded=[c for b in w["selections"] for c in expand(b,byclass_new)]
                require(len(expanded)==len(set(expanded)) and set(expanded)==set(w["cases"]), "Selector expansion mismatch")
    require(len(seen)==len(set(seen)) and set(seen)==set(olda)|set(na), "Android partition gap or duplicate")
    return {"status":"DRAFT_ONLY_UNREVIEWED_UNCOMPILED_NOT_CERTIFICATION","source":provisional["source"],"tree":provisional["tree"],
      "expected_android":len(seen),"expected_jvm":len(oldj)+len(nj),"prior_shared_sha256":provisional["prior_shared_sha256"],
      "prior_plan_sha256":provisional["prior_plan_sha256"],"prior_run":old["run_id"],
      "new_isolated_android":na,"new_jvm":nj,"rewritten_class_selectors":rewrites,
      "jvm_case_identities":sorted(set(oldj)|set(nj)),"shards":shards}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("prior_shared",type=Path)
    parser.add_argument("inventory",type=Path)
    args=parser.parse_args()
    provisional=json.loads(args.inventory.read_bytes())
    json.dump(draft(args.prior_shared,provisional),sys.stdout,indent=2,sort_keys=True)
    print()
if __name__=="__main__":
    main()
