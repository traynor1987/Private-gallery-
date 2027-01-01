"""Build 114 exact compiled-inventory planner and continuity check; never grants certification."""
import argparse, hashlib, json
from pathlib import Path
from verify_novaos107_security_continuity import inventory, require, HEX40

PRODUCT = "1bc8af6488ab8e867715de33c0d8501969922a1d"
TREE = "edc03a40b182d2265e87fd67f1b861004414c3bf"
RECORD_HASH = "352c5f9b29df3e5e36efc946e05963ddc2be3b2ae00300c15e4a10e01506ce99"
PRIOR_ANDROID = "b6e71d88c8e2b4f0748d609fc0c53c2d27d0f36241bffea5325386bb1bbd08f8"
REPO = Path(__file__).resolve().parents[1]
RECORD = REPO / "docs/novaos114/certification-preparation/expected-coverage.json"
PIN = RECORD_HASH
PARTITION = REPO / "docs/novaos114/certification-preparation/partition-draft.json"
PARTITION_HASH = "b208a078b32d11dba2cc325a92924199f06a0a9c4fc505ad4e71206ff709c937"
PRIOR_JVM = "84d323f35ac8467fab14157abb7df6be6c6e279b85f0c26608a1316bdb28ec8a"

def digest(raw):
    return hashlib.sha256(raw).hexdigest()

def canonical(value):
    return digest(json.dumps(value, sort_keys=True, separators=(",", ":")).encode())

def unique(pairs):
    out = {}
    for k, v in pairs:
        require(k not in out, "Duplicate JSON key")
        out[k] = v
    return out

def load(raw):
    return json.loads(raw, object_pairs_hook=unique)

def reviewed_partition(android, jvm, partition_raw=None):
    """Admit no planned cases without exact equality to freshly compiled discovery."""
    raw = PARTITION.read_bytes() if partition_raw is None else partition_raw
    require(digest(raw) == PARTITION_HASH, "Unreviewed Build114 partition")
    p = load(raw)
    require((p["product_source"], p["product_tree"], p["coverage_record_sha256"]) ==
            (PRODUCT, TREE, PIN), "Wrong partition product or inventory pin")
    expected_a = [c for shard in p["shards"] for work in shard["work"] for c in work["cases"]]
    require(len(expected_a) == len(set(expected_a)) == 1743 and set(expected_a) == set(android),
            "Compiled Android discovery differs from reviewed Build114 partition")
    require(len(p["jvm_case_identities"]) == len(set(p["jvm_case_identities"])) == 1404 and
            set(p["jvm_case_identities"]) == set(jvm),
            "Compiled JVM results differ from reviewed Build114 partition")
    require([s["shard"] for s in p["shards"]] == list(range(1, 9)), "Wrong partition shard count")
    for s in p["shards"]:
        require(s["work"] and s["estimated_ms"] == sum(w["weight_ms"] for w in s["work"]),
                "Wrong retained shard weights")
        require(sum(w["fixture"] is not None for w in s["work"]) <= 1,
                "Dedicated fixtures require separate disposable runners")
    return p["shards"]

def standalone_cases(android, record_raw=None):
    record = RECORD.read_bytes() if record_raw is None else record_raw
    require(digest(record) == PIN, "Wrong authenticated expected inventory record")
    r = load(record)
    standalone = set(r["new_android"]) | set(r["prior_standalone_android"])
    for cls in r["prior_standalone_classes"]:
        standalone.update(c for c in android if c.startswith(cls + "#"))
    require(len(standalone) == 48 and standalone <= set(android), "Unexpected standalone inventory")
    return standalone

def verify(raw, record, source, tree, run):
    require(digest(record) == RECORD_HASH, "Wrong authenticated expected inventory record")
    r = json.loads(record, object_pairs_hook=unique)
    p = json.loads(raw, object_pairs_hook=unique)
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run > 0, "Invalid wrapper binding")
    require((p["source"], p["tree"], p["run_id"]) == (source, tree, run), "Wrong wrapper/run")
    require((p["product_source"], p["product_tree"]) == (PRODUCT, TREE), "Wrong exact Build 114 product")
    android, jvm, counts = inventory(p)
    require(p["shards"] == reviewed_partition(android, jvm), "Actual plan differs from reviewed exact partition")
    a, j = set(r["new_android"]), set(r["new_jvm"])
    require(len(a) == 8 and len(j) == 42 and a <= android.keys() and j <= jvm, "Missing exact new cases")
    focused = set(r["candidate_focused_android"])
    require(len(focused) == 188 and focused <= android.keys(), "Missing focused cases")
    olda = {k: v for k, v in android.items() if k not in a}
    oldj = jvm - j
    require(len(olda) == 1735 and canonical(olda) == PRIOR_ANDROID, "Prior Android identity/fixture changed")
    require(len(oldj) == 1362 and canonical(sorted(oldj)) == PRIOR_JVM, "Prior JVM identity changed")
    require(len(android) == 1743 and len(jvm) == 1404 and all(android[k] is None for k in a), "Unexpected inventory")
    works = [w for shard in p["shards"] for w in shard["work"]]
    standalone = standalone_cases(android, record)
    for c in standalone:
        hits = [w for w in works if c in w["cases"]]
        require(len(hits) == 1 and hits[0]["fixture"] is None and hits[0]["cases"] == hits[0]["selections"] == [c], "Missing disposable batch: " + c)
    byclass = {}
    for c in android:
        byclass.setdefault(c.split("#", 1)[0], set()).add(c)
    fixture_units = [{k: w[k] for k in ("fixture", "cases", "selections")} for w in works if w["fixture"] is not None]
    fixture_units.sort(key=lambda w: (w["fixture"], w["cases"]))
    require(len(fixture_units) == 5 and canonical(fixture_units) == "fa4d0a6cf817f8409a79b03a09b2b1417b13787c54c076420f45915f4b8d5704", "Dedicated fixture work changed")
    for w in works:
        if w["fixture"] is not None:
            continue
        selected = []
        for s in (selector for batch in w["selections"] for selector in batch.split(",")):
            hits = {s} if "#" in s and s in android else byclass.get(s, set())
            require(bool(hits), "Unknown selector: " + s)
            selected.extend(hits)
        require(len(selected) == len(set(selected)) and set(selected) == set(w["cases"]), "Selector coverage differs from assigned work")
    return {"scope": "compiled-plan-continuity-only-not-certification", "source": source, "tree": tree, "run": run,
            "plan_sha256": digest(raw), "expected_record_sha256": RECORD_HASH, "android": len(android), "jvm": len(jvm),
            "focused": len(focused), "standalone": len(standalone), "shard_counts": counts}

def verify_candidate(plan_raw, source, tree, run, record_raw=None):
    return verify(plan_raw, RECORD.read_bytes() if record_raw is None else record_raw, source, tree, run)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("plan", type=Path)
    p.add_argument("--record", type=Path, default=RECORD)
    p.add_argument("--source", required=True)
    p.add_argument("--tree", required=True)
    p.add_argument("--run", type=int, required=True)
    a = p.parse_args()
    print(json.dumps(verify(a.plan.read_bytes(), a.record.read_bytes(), a.source, a.tree, a.run), sort_keys=True))
if __name__ == "__main__":
    main()
