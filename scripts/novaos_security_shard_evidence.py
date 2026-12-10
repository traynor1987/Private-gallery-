"""Read-only aggregation for the proposed NovaOS Android 17 shard workflow."""

from hashlib import sha256
from io import BytesIO
import json
from pathlib import PurePosixPath
import re
from stat import S_IFLNK, S_IFMT
from zipfile import ZipFile

from novaos_build100_admission import same_repository
from novaos_build100_evidence import unique_receipt_object
from novaos_security_shards import SHARDS
from verify_novaos99_full_evidence import exact_cases, require

WORKFLOW_PATH = ".github/workflows/novaos-security-shards.yml"
MANDATORY_STEPS = {
    "Verify shared security inputs", "Run Android security shard",
    "Remove disposable security fixtures", "Verify shard results", "Retain shard evidence",
}
BINDINGS = ("source", "tree", "run_id", "baseline_sha256", "discovery_sha256",
            "app_sha256", "instrumentation_sha256", "toolchain_sha256")


def job_name(shard):
    return f"Android 17 security shard {shard}"


def artifact_name(shard, attempt):
    return f"novaos-security-shard-{shard}-attempt-{attempt}"


def read_archive(raw, metadata):
    require(metadata["size_in_bytes"] == len(raw)
            and metadata["digest"] == "sha256:" + sha256(raw).hexdigest(),
            "Shard archive digest or size mismatch")
    with ZipFile(BytesIO(raw)) as archive:
        members = archive.infolist()
        names = {member.filename for member in members}
        require(len(names) == len(members) and "receipt.json" in names and len(names) > 1,
                "Missing evidence files or duplicate shard archive entries")
        for member in members:
            path = PurePosixPath(member.filename)
            require(not path.is_absolute() and ".." not in path.parts and "\\" not in member.filename
                    and S_IFMT(member.external_attr >> 16) != S_IFLNK,
                    "Unsafe shard archive entry")
        require(archive.getinfo("receipt.json").file_size <= 1024 * 1024, "Oversized shard receipt")
        receipt = json.loads(archive.read("receipt.json"), object_pairs_hook=unique_receipt_object)
        file_index = receipt.get("files")
        require(isinstance(file_index, dict)
                and set(file_index) == {member.filename for member in members if not member.is_dir()} - {"receipt.json"},
                "Incomplete shard evidence file index")
        for name, digest in file_index.items():
            with archive.open(name) as item:
                checksum = sha256()
                for block in iter(lambda: item.read(1024 * 1024), b""):
                    checksum.update(block)
                require(checksum.hexdigest() == digest, f"Unexpected shard evidence bytes: {name}")
    return receipt


def latest_jobs(run, attempts):
    current = run["run_attempt"]
    require(type(current) is int and 1 <= current <= 51
            and sorted(attempts) == list(range(1, current + 1)), "Missing Actions job attempt inventory")
    names = {job_name(shard) for shard in range(1, SHARDS + 1)}
    observed = {}
    for attempt, page in sorted(attempts.items()):
        jobs = page["jobs"]
        require(page["total_count"] == len(jobs), "Incomplete Actions jobs page")
        seen = set()
        for job in jobs:
            name = job["name"]
            if name not in names:
                continue
            require(name not in seen and job["run_id"] == run["id"] and job["run_attempt"] == attempt,
                    "Duplicate or mismatched Actions shard job")
            seen.add(name)
            observed[name] = (attempt, job)
    require(set(observed) == names, "At least one mandatory shard job is missing")
    return observed


def verify(plan_bytes, expected_plan, run, expected_workflow_id, expected_ref, attempts, catalog, download):
    """Use authenticated GitHub run, job and artifact responses, supplied by the caller."""
    plan = json.loads(plan_bytes, object_pairs_hook=unique_receipt_object)
    plan_digest = sha256(plan_bytes).hexdigest()
    require(plan == expected_plan, "Plan differs from the verified source, inventories or test inputs")
    require(plan["schema"] == 1 and run["id"] == plan["run_id"] and run["head_sha"] == plan["source"]
            and run["head_branch"] == expected_ref and run["workflow_id"] == expected_workflow_id
            and run["path"] == WORKFLOW_PATH and run["event"] == "push"
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository")),
            "Unexpected Actions security run")
    jobs = latest_jobs(run, attempts)
    artifacts = catalog["artifacts"]
    require(catalog["total_count"] == len(artifacts), "Incomplete Actions artifact listing")
    receipts = []
    ids = set()
    for shard in plan["shards"]:
        number = shard["shard"]
        attempt, job = jobs[job_name(number)]
        steps = {step["name"] for step in job["steps"] if step["conclusion"] == "success"}
        require(job["status"] == "completed" and job["conclusion"] == "success"
                and MANDATORY_STEPS <= steps, f"Shard {number} did not pass all required steps")
        name = artifact_name(number, attempt)
        matching = [item for item in artifacts if item["name"] == name]
        require(len(matching) == 1, f"Missing or duplicated shard artifact: {name}")
        artifact = matching[0]
        require(artifact["expired"] is False and type(artifact["id"]) is int and artifact["id"] > 0
                and re.fullmatch(r"sha256:[a-f0-9]{64}", artifact.get("digest") or "")
                and artifact["id"] not in ids, f"Expired, invalid or reused shard artifact: {name}")
        ids.add(artifact["id"])
        receipt = read_archive(download(artifact["id"]), artifact)
        require(all(receipt.get(key) == plan[key] for key in BINDINGS)
                and receipt.get("plan_sha256") == plan_digest and receipt.get("shard") == number
                and receipt.get("attempt") == attempt and receipt.get("decision") == "PASS",
                f"Stale or mismatched shard evidence: {name}")
        cases = receipt["android_cases"]
        require(isinstance(cases, list) and len(set(cases)) == len(cases), "Duplicate shard results")
        exact_cases(set(cases), {case for task in shard["work"] for case in task["cases"]}, name)
        receipts.append({"shard": number, "job_id": job["id"], "attempt": attempt, "artifact_id": artifact["id"],
                         "artifact_digest": artifact["digest"], "android_cases": len(cases)})
    return {"plan_sha256": plan_digest, **{key: plan[key] for key in BINDINGS},
            "shards": receipts, "jvm_cases": len(plan["jvm_cases"])}
