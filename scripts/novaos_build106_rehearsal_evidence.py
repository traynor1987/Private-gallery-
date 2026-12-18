"""Authenticate the exact Build 106 aggregate and its preserved shard receipts. No signing."""
from hashlib import sha256
import json
from pathlib import Path

PIN_PATH = Path(__file__).resolve().parents[1] / "docs/novaos2/release-controls/build106-security-evidence-pin.json"

def require(condition, message):
    if not condition:
        raise ValueError(message)

def unique(pairs):
    value = {}
    for key, item in pairs:
        require(key not in value, "Duplicate evidence field")
        value[key] = item
    return value

PIN = json.loads(PIN_PATH.read_bytes(), object_pairs_hook=unique)

def validate_receipt(receipt):
    require(type(receipt) is dict and receipt.get("schema") == 1 and receipt.get("decision") == "PASS",
            "Missing passing aggregate")
    for name in ("source", "tree", "product_source", "product_tree", "run_id", "attempt",
                 "scope_sha256", "app_sha256", "instrumentation_sha256", "plan_sha256",
                 "android_cases", "jvm_cases", "focused_preview", "prepare"):
        require(receipt.get(name) == PIN[name], f"Aggregate binding differs: {name}")
    rows = receipt.get("shards", [])
    require(isinstance(rows, list) and len(rows) == 8, "Missing one or more security shards")
    for actual, expected in zip(rows, PIN["shards"], strict=True):
        require(isinstance(actual, dict) and all(actual.get(k) == v for k,v in expected.items()),
                "Shard source, job, attempt, digest or count differs")
    require([row["shard"] for row in rows] == list(range(1,9))
            and sum(row["android_cases"] for row in rows) == 1452
            and [row["attempt"] for row in rows] == [1,1,1,1,1,2,1,1], "Incorrect retry history or coverage")
    require(receipt["fixtures"]["api_level"] == 37 and
            receipt["fixtures"]["tor_origin_completed_gets"].get(
              "uk.co.traynor.privategallery.HiddenMainBrowserLifecycle1762Test#realMainVpnTorVpnSwitchRetiresOldProcessAndDoesNotRestoreCookies") == 1
            and len(receipt["fixtures"]["tor_refusal_cases"]) == 2,
            "Protected live Tor evidence missing")
    return receipt

def read_receipt(raw):
    require(sha256(raw).hexdigest() == PIN["receipt_sha256"], "Pinned aggregate receipt bytes differ")
    return validate_receipt(json.loads(raw, object_pairs_hook=unique))

def authenticate(api):
    from novaos_build100_evidence import ArtifactPin
    from novaos_build104_receipts import artifact, attempt_jobs, latest_job, verified_run
    from novaos_build104_dispatch import owner

    p = PIN
    run = verified_run(api,p["run_id"],p["workflow_id"],p["workflow"],p["source"],p["tree"],p["branch"],"push")
    require(owner(run["actor"]) and owner(run["triggering_actor"]) and run["run_attempt"] == 2,
            "Security run is not the owner-authenticated completed attempt")
    inventory = attempt_jobs(api,run)
    job = latest_job(api,run,"Aggregate Android 17 security shards",
                     {"Authenticate and aggregate security evidence","Retain aggregate evidence"},inventory=inventory)
    require(job["id"] == p["aggregate_job"] and job["run_attempt"] == 2, "Wrong aggregate job")
    pin = ArtifactPin(run["id"],2,job["id"],p["aggregate_artifact"],p["aggregate_sha256"])
    raw = artifact(api,run,job,pin,"novaos-security-aggregate-attempt-2",
                   "Retain aggregate evidence",{"receipt.json"},256 << 10)["receipt.json"]
    receipt = read_receipt(raw)
    for row in receipt["shards"]:
        name = f"Android 17 security shard {row['shard']}"
        j = latest_job(api,run,name,{"Run Android security shard","Verify shard results","Retain shard evidence"},inventory=inventory)
        require((j["id"],j["run_attempt"]) == (row["job_id"],row["attempt"]), "Shard job changed")
        metadata = api.get(f"actions/artifacts/{row['artifact_id']}")
        require(metadata["digest"] == row["artifact_digest"] and metadata["expired"] is False
                and metadata["workflow_run"]["id"] == run["id"]
                and metadata["workflow_run"]["head_sha"] == p["source"], "Shard artifact provenance changed")
    for name in ("Build 101 final-four API 37 reproduction","Build 101 focused API 37 companion",
                 "Build 101 prepared API 37 comparison"):
        latest_job(api,run,name,set(),inventory=inventory)
    require(api.get(f"actions/runs/{run['id']}") == run,"Security run changed during admission")
    return p["receipt_sha256"]

if __name__ == "__main__":
    import os
    from collect_novaos_whats_up_pr_first import GitHub
    print(authenticate(GitHub(os.environ["GH_TOKEN"])))
