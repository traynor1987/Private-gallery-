"""Inactive Build 113 compiled-plan continuity check; never grants certification."""
import argparse, hashlib, json
from pathlib import Path
from verify_novaos107_security_continuity import inventory, require, HEX40

PRODUCT = "13d4b78edb06244cdb654b8061a9ac16323f5fd9"
TREE = "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
RECORD_HASH = "6527af3fa16ad995a38caaf425521ac76cd73c0efc8fc38a8051b1dd166877b0"
PRIOR_ANDROID = "c47d74dac002c01f0fa0a74e8488f5e48335f4e5a5234653bee5a7dc5f00b671"
PRIOR_JVM = "bc21c2f4ec95f3de32f40f620212d2e4199de5e470b18835273606a094775edd"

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

def verify(raw, record, source, tree, run):
    require(digest(record) == RECORD_HASH, "Wrong authenticated expected inventory record")
    r = json.loads(record, object_pairs_hook=unique)
    p = json.loads(raw, object_pairs_hook=unique)
    require(HEX40.fullmatch(source) and HEX40.fullmatch(tree) and type(run) is int and run > 0, "Invalid wrapper binding")
    require((p["source"], p["tree"], p["run_id"]) == (source, tree, run), "Wrong wrapper/run")
    require((p["product_source"], p["product_tree"]) == (PRODUCT, TREE), "Wrong exact Build 113 product")
    android, jvm, counts = inventory(p)
    a, j = set(r["new_android"]), set(r["new_jvm"])
    require(len(a) == 6 and len(j) == 16 and a <= android.keys() and j <= jvm, "Missing exact new cases")
    focused = set(r["candidate_focused_android"])
    require(len(focused) == 157 and focused <= android.keys(), "Missing focused cases")
    olda = {k: v for k, v in android.items() if k not in a}
    oldj = jvm - j
    require(len(olda) == 1729 and canonical(olda) == PRIOR_ANDROID, "Prior Android identity/fixture changed")
    require(len(oldj) == 1346 and canonical(sorted(oldj)) == PRIOR_JVM, "Prior JVM identity changed")
    require(len(android) == 1735 and len(jvm) == 1362 and all(android[k] is None for k in a), "Unexpected inventory")
    works = [w for shard in p["shards"] for w in shard["work"]]
    standalone = a | set(r["prior_standalone_android"])
    for cls in r["prior_standalone_classes"]:
        standalone.update(c for c in android if c.startswith(cls + "#"))
    require(len(standalone) == 33, "Unexpected standalone inventory")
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

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("plan", type=Path)
    p.add_argument("record", type=Path)
    p.add_argument("--source", required=True)
    p.add_argument("--tree", required=True)
    p.add_argument("--run", type=int, required=True)
    a = p.parse_args()
    print(json.dumps(verify(a.plan.read_bytes(), a.record.read_bytes(), a.source, a.tree, a.run), sort_keys=True))
if __name__ == "__main__":
    main()
