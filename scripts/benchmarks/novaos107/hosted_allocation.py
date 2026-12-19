"""Adapt the diagnostic allocation to actual runner prerequisites, not certification."""
import argparse
import json
from pathlib import Path
from shard_benchmark import load_certified_inputs, repartition, validate_layout, require, canonical

def hosted_layout(plan):
    layout = repartition(plan, 16)
    for dest in layout:
        if any(unit["selections"] for unit in dest["work"]):
            continue
        # The existing runner requires >=1 broad batch, even on fixture jobs.
        # Transfer a whole non-fixture batch; the donor must still have a batch.
        candidates = [(unit["weight_ms"], donor["shard"], canonical(unit), donor, unit)
                      for donor in layout
                      if sum(bool(unit["selections"]) for unit in donor["work"]) >= 2
                      for unit in donor["work"] if unit["fixture"] is None and unit["selections"]]
        require(candidates, "No indivisible broad batch available for fixture runner")
        _, _, _, donor, unit = min(candidates, key=lambda x: x[:3])
        donor["work"].remove(unit)
        donor["estimated_ms"] -= unit["weight_ms"]
        dest["work"].append(unit)
        dest["estimated_ms"] += unit["weight_ms"]
    validate_layout(plan, layout, 16)
    require(all(any(unit["selections"] for unit in row["work"]) for row in layout),
            "Every hosted shard must run a broad batch")
    return layout

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("prepare",type=Path)
    p.add_argument("aggregate",type=Path)
    p.add_argument("out",type=Path)
    a=p.parse_args()
    plan,_,digest=load_certified_inputs(a.prepare,a.aggregate)
    layout=hosted_layout(plan)
    with a.out.open("x") as f:
        json.dump({"mode":"benchmark-only-allocation","historical_plan_sha256":digest,
                   "shards":layout},f,indent=2,sort_keys=True)
        f.write("\n")

if __name__=="__main__":
    main()
