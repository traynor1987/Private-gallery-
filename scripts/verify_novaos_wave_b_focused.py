#!/usr/bin/env python3
"""Wait for the independent focused workflow on this exact Wave B push."""

import json
import os
import re
import subprocess
import sys
import time

REPO = "traynor1987/Private-gallery-"
BRANCH = "feature/novaos2-wave-b"
WORKFLOW = ".github/workflows/novaos2-api37.yml"
REQUIRED = {
    "Set up Android 17 and record source",
    "Check Sanctuary and protected storage boundaries",
    "Compile the debug app and run JVM tests",
    "Run API 37 feature regressions",
    "Run actions/upload-artifact@v4",
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def api(path, **fields):
    command = ["gh", "api", "--method", "GET", f"repos/{REPO}/{path}"]
    for key, value in fields.items():
        command.extend(["-f", f"{key}={value}"])
    return json.loads(subprocess.check_output(command, text=True, timeout=45))


def wait(source, tree):
    deadline = time.monotonic() + 48 * 60
    while time.monotonic() < deadline:
        page = api("actions/workflows/novaos2-api37.yml/runs",
                   head_sha=source, branch=BRANCH, event="push", per_page=10)
        runs = page["workflow_runs"]
        require(page["total_count"] == len(runs) and len(runs) <= 1,
                "Expected at most one focused run for this source")
        if runs:
            run = runs[0]
            require(run["head_sha"] == source and run["head_commit"]["tree_id"] == tree
                    and run["head_branch"] == BRANCH and run["event"] == "push"
                    and run["head_repository"]["full_name"] == REPO
                    and run["path"].split("@", 1)[0] == WORKFLOW, "Wrong focused run identity")
            if run["status"] == "completed":
                require(run["conclusion"] == "success", f"Focused run {run['id']} failed: {run['conclusion']}")
                return run
        time.sleep(30)
    raise TimeoutError("Exact-source focused Wave B run did not complete in time")


def verify(run):
    jobs = api(f"actions/runs/{run['id']}/attempts/{run['run_attempt']}/jobs", per_page=100)
    require(len(jobs["jobs"]) == jobs["total_count"] == 1, "Incomplete focused job record")
    job = jobs["jobs"][0]
    require(job["name"] == "verify" and job["conclusion"] == "success", "Focused job did not pass")
    passed = {step["name"] for step in job["steps"] if step["conclusion"] == "success"}
    require(REQUIRED <= passed, f"Missing successful focused steps: {sorted(REQUIRED - passed)}")
    records = api(f"actions/runs/{run['id']}/artifacts", per_page=100)
    require(len(records["artifacts"]) == records["total_count"] == 1, "Incomplete focused artifact record")
    archive = records["artifacts"][0]
    require(archive["name"] == "novaos2-api37-evidence" and not archive["expired"]
            and re.fullmatch(r"sha256:[a-f0-9]{64}", archive["digest"])
            and archive["workflow_run"]["id"] == run["id"]
            and archive["workflow_run"]["head_sha"] == run["head_sha"], "Wrong focused archive")
    return archive


if __name__ == "__main__":
    source, tree = sys.argv[1:]
    require(os.environ["GITHUB_SHA"] == source and re.fullmatch(r"[a-f0-9]{40}", source)
            and re.fullmatch(r"[a-f0-9]{40}", tree), "Invalid source or tree")
    focused = wait(source, tree)
    evidence = verify(focused)
    print(json.dumps({"source": source, "tree": tree, "run": focused["id"],
                      "attempt": focused["run_attempt"], "artifact": evidence["id"],
                      "digest": evidence["digest"], "decision": "PASS"}, indent=2))
