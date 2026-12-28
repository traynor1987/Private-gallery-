"""Exact Build 111 certification history replay, using the certified normalizer.
Source: 52b79152cc74eb1025e12704c2d432d7b96d51d2:
scripts/novaos_security_shard_evidence.py (original_attempt_jobs).
The legacy placeholder exception is restricted to this one pinned run.
"""
from novaos_build100_evidence import positive_int, utc_timestamp
from novaos_build100_intake import require
from novaos_build104_receipts import page_items
from novaos_build111_rehearsal_pins import CERT_RUN, CERT_BRANCH, CERT_SOURCE

BUILD109_BRANCH = "review/novaos-build109-certified-security-v3"
BUILD111_BRANCH = CERT_BRANCH

def _original_attempt_jobs(run, attempts):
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
                if (run["head_branch"] in (BUILD109_BRANCH, BUILD111_BRANCH) and name in legacy_skips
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


def certification_attempt_jobs(api, run):
    require(run["id"] == CERT_RUN and run["head_sha"] == CERT_SOURCE
            and run["head_branch"] == CERT_BRANCH and run["run_attempt"] == 3,
            "Wrong run for Build 111 certification history")
    pages = {}
    for attempt in range(1, 4):
        page = api.get(f"actions/runs/{CERT_RUN}/attempts/{attempt}/jobs", per_page=100)
        page_items(page, "jobs")
        pages[attempt] = page
    return {attempt: page["jobs"] for attempt, page in _original_attempt_jobs(run, pages).items()}
