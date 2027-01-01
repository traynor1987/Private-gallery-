"""Authenticated evidence contracts for the NovaOS Android 17 shard workflow."""

from hashlib import sha256
from io import BytesIO
import json
from pathlib import PurePosixPath
import re
from stat import S_IFDIR, S_IFMT, S_IFREG
from zipfile import ZipFile

from novaos_build100_admission import same_repository
from novaos_build100_evidence import positive_int, unique_receipt_object, utc_timestamp
from novaos_security_shards import SHARDS
from verify_novaos99_full_evidence import exact_cases, require

WORKFLOW_PATH = ".github/workflows/novaos-security-shards.yml"
BRANCH = "review/novaos-build101-security"
BUILD102_BRANCH = "review/novaos-build102-security"
BUILD103_BRANCH = "review/novaos-build103-security"
BUILD104_BRANCH = "review/novaos-build104-security"
BUILD106_BRANCH = "review/novaos-build106-final-recovery-security"
BUILD109_BRANCH = "review/novaos-build109-certified-security-v3"
BUILD111_BRANCH = "review/novaos-build111-certified-security-v4"
BUILD112_BRANCH = "review/novaos-build112-certified-security-v1"
BUILD113_BRANCH = "review/novaos-build113-certified-security-v1"
BUILD114_BRANCH = "review/novaos-build114-certified-security-v1"
SECURITY_BUILDS = {BRANCH: 101, BUILD102_BRANCH: 102, BUILD103_BRANCH: 103, BUILD104_BRANCH: 104, BUILD106_BRANCH: 106, BUILD109_BRANCH: 109, BUILD111_BRANCH: 111, BUILD112_BRANCH: 112, BUILD113_BRANCH: 113, BUILD114_BRANCH: 114}
AGGREGATE_JOB = "Aggregate Android 17 security shards"
AGGREGATE_UPLOAD = "Retain aggregate evidence"
RERUNNABLE = {"failure", "cancelled", "timed_out", "startup_failure", "action_required"}
SHARD_UPLOAD = "Retain shard evidence"
MANDATORY_STEPS = {
    "Verify shared security inputs", "Run Android security shard",
    "Remove disposable security fixtures", "Verify shard results", SHARD_UPLOAD,
}
BINDINGS = ("source", "tree", "run_id", "baseline_sha256", "discovery_sha256",
            "app_sha256", "instrumentation_sha256", "toolchain_sha256")


def job_name(shard):
    return f"Android 17 security shard {shard}"


def artifact_name(shard, attempt):
    return f"novaos-security-shard-{shard}-attempt-{attempt}"


def matching_path(path, workflow, branch):
    return path in (workflow, f"{workflow}@refs/heads/{branch}")


def read_archive(raw, metadata, destination=None):
    require(metadata["size_in_bytes"] == len(raw)
            and metadata["digest"] == "sha256:" + sha256(raw).hexdigest(),
            "Shard archive digest or size mismatch")
    with ZipFile(BytesIO(raw)) as archive:
        members = archive.infolist()
        names = {member.filename for member in members}
        require(len(names) == len(members) and "receipt.json" in names and len(names) > 1,
                "Missing evidence files or duplicate shard archive entries")
        require(sum(member.file_size for member in members) <= 1024 << 20, "Oversized uncompressed evidence")
        for member in members:
            path = PurePosixPath(member.filename)
            kind = S_IFMT(member.external_attr >> 16)
            require(not path.is_absolute() and path.parts and ".." not in path.parts and "\\" not in member.filename
                    and member.filename == path.as_posix() + ("/" if member.is_dir() else "")
                    and kind in (0, S_IFDIR if member.is_dir() else S_IFREG) and not member.flag_bits & 1,
                    "Unsafe shard archive entry")
        require(archive.getinfo("receipt.json").file_size <= 1024 * 1024, "Oversized shard receipt")
        receipt = json.loads(archive.read("receipt.json"), object_pairs_hook=unique_receipt_object)
        file_index = receipt.get("files")
        require(isinstance(file_index, dict)
                and set(file_index) == {member.filename for member in members if not member.is_dir()} - {"receipt.json"},
                "Incomplete shard evidence file index")
        if destination is not None:
            destination.mkdir()
        for name, digest in file_index.items():
            with archive.open(name) as item:
                checksum = sha256()
                target = None
                if destination is not None:
                    path = destination / name
                    path.parent.mkdir(parents=True, exist_ok=True)
                    target = path.open("xb")
                try:
                    for block in iter(lambda: item.read(1024 * 1024), b""):
                        checksum.update(block)
                        if target is not None:
                            target.write(block)
                finally:
                    if target is not None:
                        target.close()
                require(checksum.hexdigest() == digest, f"Unexpected shard evidence bytes: {name}")
        if destination is not None:
            (destination / "receipt.json").write_bytes(archive.read("receipt.json"))
    return receipt


def original_attempt_jobs(run, attempts):
    """Keep the original execution when GitHub relists it in a partial rerun."""
    current = run["run_attempt"]
    require(type(current) is int and 1 <= current <= 51
            and sorted(attempts) == list(range(1, current + 1)), "Missing Actions job attempt inventory")
    executions = {}
    original_pages = {}
    ids = set()
    carried_fields = ("status", "conclusion", "started_at", "completed_at", "steps",
                      "runner_id", "runner_name", "runner_group_name", "labels")
    for attempt, page in sorted(attempts.items()):
        jobs = page["jobs"]
        require(page["total_count"] == len(jobs), "Incomplete Actions jobs page")
        seen = set()
        original = []
        for job in jobs:
            name = job["name"]
            require(name not in seen and positive_int(job.get("id")) and job["id"] not in ids
                    and job["run_id"] == run["id"] and job["run_attempt"] == attempt
                    and job["head_sha"] == run["head_sha"] and job["head_branch"] == run["head_branch"],
                    "Duplicate or mismatched Actions job")
            ids.add(job["id"])
            seen.add(name)
            previous = executions.get(name)
            if previous is not None:
                start = utc_timestamp(job.get("started_at"), f"{name} start")
                previous_start = utc_timestamp(previous.get("started_at"), f"{name} previous start")
                previous_end = utc_timestamp(previous.get("completed_at"), f"{name} previous completion")
                # GitHub may re-materialize a never-executed, gated Build 101
                # job with a fresh creation/start time and the original skipped
                # completion time. These three legacy jobs cannot execute on
                # the Build 109 and Build 111 branches and supply no certification evidence.
                # Keep the original placeholder, never a synthetic execution.
                legacy_skips = {
                    "Build 101 prepared API 37 comparison",
                    "Build 101 final-four API 37 reproduction",
                    "Build 101 focused API 37 companion",
                }
                if (run["head_branch"] in (BUILD109_BRANCH, BUILD111_BRANCH, BUILD112_BRANCH, BUILD113_BRANCH, BUILD114_BRANCH) and name in legacy_skips
                        and start > previous_start > previous_end
                        and all(row.get("status") == "completed" and row.get("conclusion") == "skipped"
                                and row.get("steps") == [] and row.get("created_at") == row.get("started_at")
                                and all(key in row and row[key] is None for key in
                                        ("runner_id", "runner_name", "runner_group_id", "runner_group_name"))
                                for row in (previous, job))
                        and all(job.get(key) == previous.get(key) for key in
                                ("completed_at", "labels"))):
                    continue
                if start == previous_start:
                    require(previous["status"] == "completed" and previous_start <= previous_end
                            and all(job.get(key) == previous.get(key) for key in carried_fields),
                            f"Relisted Actions job differs from its original execution: {name}")
                    continue
                require(previous_start <= previous_end <= start, f"Actions job has overlapping executions: {name}")
            executions[name] = job
            original.append(job)
        original_pages[attempt] = {"total_count": len(original), "jobs": original}
    return original_pages


def latest_jobs(run, attempts):
    names = {job_name(shard) for shard in range(1, SHARDS + 1)}
    observed = {}
    for attempt, page in original_attempt_jobs(run, attempts).items():
        for job in page["jobs"]:
            name = job["name"]
            if name not in names:
                continue
            if attempt > 1:
                require(name in observed and observed[name][1]["conclusion"] in RERUNNABLE,
                        f"Only a failed shard can be rerun: {name}")
            observed[name] = (attempt, job)
    require(set(observed) == names, "At least one mandatory shard job is missing")
    return observed


def successful_job(job, steps):
    if job["status"] != "completed" or job["conclusion"] != "success":
        return False
    for name in steps:
        rows = [step for step in job["steps"] if step["name"] == name]
        if len(rows) != 1 or rows[0].get("status") != "completed" or rows[0]["conclusion"] != "success":
            return False
    return True


def verify(plan_bytes, expected_plan, run, expected_workflow_id, expected_ref, attempts, catalog, download,
           *, unpack=None):
    """Use authenticated GitHub run, job and artifact responses, supplied by the caller."""
    plan = json.loads(plan_bytes, object_pairs_hook=unique_receipt_object)
    plan_digest = sha256(plan_bytes).hexdigest()
    require(plan == expected_plan, "Plan differs from the verified source, inventories or test inputs")
    require(plan["schema"] == 1 and run["id"] == plan["run_id"] and run["head_sha"] == plan["source"]
            and run["head_branch"] == expected_ref and run["workflow_id"] == expected_workflow_id
            and matching_path(run["path"], WORKFLOW_PATH, expected_ref) and run["event"] == "push"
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
        require(successful_job(job, MANDATORY_STEPS), f"Shard {number} did not pass all required steps")
        name = artifact_name(number, attempt)
        matching = [item for item in artifacts if item["name"] == name]
        require(len(matching) == 1, f"Missing or duplicated shard artifact: {name}")
        artifact = matching[0]
        require(artifact["expired"] is False and type(artifact["id"]) is int and artifact["id"] > 0
                and re.fullmatch(r"sha256:[a-f0-9]{64}", artifact.get("digest") or "")
                and artifact["id"] not in ids, f"Expired, invalid or reused shard artifact: {name}")
        ids.add(artifact["id"])
        receipt = read_archive(download(artifact["id"]), artifact, unpack / f"shard-{number}" if unpack else None)
        require(receipt.get("schema") == 1 and all(receipt.get(key) == plan[key] for key in BINDINGS)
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


