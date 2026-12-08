"""Select the exact first successful focused run for a future authorized full lane."""

from http.client import RemoteDisconnected
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time

from collect_novaos_whats_up_pr_first import GitHub, opened_record, verify_run_identity
from novaos_build100_evidence import ArtifactPin, positive_int, verify_same_run_state
from novaos_build100_whats_up_pr_first import (
    CI_BRANCH, CI_REF, FOCUSED_PATH, WORKFLOWS, after, verify_artifact, verify_jobs,
)
from novaos_build100_intake import is_sha, require


REPO = "traynor1987/Private-gallery-"
REPO_ID = 1374324372
BRANCH = "review/novaos100-whats-up-intake"
FILENAME = "novaos100-whats-up-focused.yml"
WORKFLOW = ".github/workflows/" + FILENAME
ARTIFACT = "novaos100-whats-up-focused-evidence"
REQUIRED = frozenset({
    "Set up Android 17 and record source",
    "Check Sanctuary and protected storage boundaries",
    "Compile the debug app and run JVM tests",
    "Enable emulator hardware acceleration",
    "Run API 37 feature regressions",
    "Run What’s Up launcher feature cases",
    "Run What’s Up guardian feature cases",
    "Run What’s Up intelligence feature cases",
    "Verify exact What’s Up focused supplement",
    "Run actions/upload-artifact@v4",
})


def api(path, **fields):
    command = ["gh", "api", "--method", "GET", f"repos/{REPO}/{path}"]
    for key, value in fields.items():
        command.extend(["-f", f"{key}={value}"])
    return json.loads(subprocess.check_output(command, text=True, timeout=45))


def repository(repo):
    return isinstance(repo, dict) and repo.get("id") == REPO_ID and repo.get("full_name") == REPO


def only(page, collection, *, allow_empty=False):
    rows = page[collection]
    require(type(page["total_count"]) is int and page["total_count"] == len(rows) <= 1
            and (rows or allow_empty), f"Expected one complete focused {collection} record")
    return rows[0] if rows else None


def validate_run(run, source, tree, workflow_id, *, branch=BRANCH):
    require(positive_int(run.get("id")) and positive_int(workflow_id)
            and run.get("workflow_id") == workflow_id
            and type(run.get("run_attempt")) is int and run["run_attempt"] == 1
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == branch and run.get("event") == "push"
            and repository(run.get("repository")) and repository(run.get("head_repository"))
            and run.get("path") in {WORKFLOW, f"{WORKFLOW}@refs/heads/{branch}"},
            "Wrong focused run, ref, workflow, exact source or attempt")


def receipt(run, jobs, archives, source, tree, workflow_id, *, branch=BRANCH):
    validate_run(run, source, tree, workflow_id, branch=branch)
    require(run.get("status") == "completed" and run.get("conclusion") == "success",
            "Focused run did not complete successfully")
    run_id = run["id"]
    job = only(jobs, "jobs")
    require(positive_int(job.get("id")) and job.get("run_id") == run_id
            and type(job.get("run_attempt")) is int and job["run_attempt"] == 1
            and job.get("head_sha") == source and job.get("name") == "verify"
            and job.get("status") == "completed" and job.get("conclusion") == "success",
            "Wrong focused job, source or attempt")
    steps = job["steps"]
    names = [step["name"] for step in steps]
    require(len(set(names)) == len(names)
            and REQUIRED <= {step["name"] for step in steps if step.get("conclusion") == "success"},
            "Missing or duplicate focused job steps")
    archive = only(archives, "artifacts")
    owner = archive["workflow_run"]
    require(archive.get("name") == ARTIFACT and archive.get("expired") is False
            and positive_int(archive.get("id")) and positive_int(archive.get("size_in_bytes"))
            and re.fullmatch(r"sha256:[0-9a-f]{64}", archive.get("digest", ""))
            and owner.get("id") == run_id and owner.get("head_sha") == source
            and owner.get("head_branch") == branch
            and owner.get("repository_id") == owner.get("head_repository_id") == REPO_ID,
            "Wrong focused artifact or source")
    return {"source": source, "tree": tree, "run": run_id, "attempt": 1, "job": job["id"],
            "artifact": archive["id"], "digest": archive["digest"]}


PR_FIRST_AUTH_STEPS = frozenset({
    "Authenticate PR-first verification source",
    "Authenticate dedicated What’s Up feature groups",
    "Authenticate completed What’s Up feature groups",
})


def pr_first_focused(api, run, jobs, archives, *, source, tree, opened):
    verify_run_identity(run, workflow=FOCUSED_PATH, source=source, tree=tree)
    result = receipt(run, jobs, archives, source, tree, WORKFLOWS[FOCUSED_PATH], branch=CI_BRANCH)
    for name in PR_FIRST_AUTH_STEPS:
        checks = [step for step in jobs["jobs"][0]["steps"] if step["name"] == name]
        require(len(checks) == 1 and checks[0].get("status") == "completed"
                and checks[0].get("conclusion") == "success", f"Missing authenticated focused step: {name}")
    after(opened["observed_at"], run["created_at"], "PR opening and focused run creation")
    job = verify_jobs(run, jobs, FOCUSED_PATH, source)["verify"]
    artifact = only(archives, "artifacts")
    observed = api.get(f"actions/runs/{run['id']}/attempts/1")
    verify_run_identity(observed, workflow=FOCUSED_PATH, source=source, tree=tree)
    verify_same_run_state(observed, run)
    observed_artifact = api.get(f"actions/artifacts/{artifact['id']}")
    fields = ("id", "name", "size_in_bytes", "expired", "digest", "created_at", "workflow_run")
    require(all(observed_artifact.get(field) == artifact.get(field) for field in fields),
            "The focused artifact changed during collection")
    data = api.download(f"actions/artifacts/{artifact['id']}/zip", limit=128 << 20)
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=32 << 20).decode("utf-8")
    pin = ArtifactPin(run["id"], 1, job["id"], artifact["id"], result["digest"].removeprefix("sha256:"))
    verify_artifact("focused", run, job, artifact, data, log, pin)
    return result


def wait(source, tree, workflow_id, *, github=None, opened=None):
    read = github.get if github is not None else api
    branch = CI_BRANCH if github is not None else BRANCH
    expected = read(f"actions/workflows/{FILENAME}")
    require(expected["id"] == workflow_id and expected["path"] == WORKFLOW and expected["state"] == "active",
            "Trusted focused workflow ID is unavailable")
    deadline = time.monotonic() + 100 * 60
    recovered_disconnect = False
    while time.monotonic() < deadline:
        try:
            page = read(f"actions/workflows/{workflow_id}/runs", head_sha=source, branch=branch,
                        event="push", per_page=100)
        except RemoteDisconnected:
            if github is None or recovered_disconnect:
                raise
            recovered_disconnect = True
            print("Focused run lookup disconnected before a response; retrying within the existing deadline.",
                  file=sys.stderr, flush=True)
            time.sleep(max(0, min(30, deadline - time.monotonic())))
            continue
        run = only(page, "workflow_runs", allow_empty=True)
        if run:
            validate_run(run, source, tree, workflow_id, branch=branch)
            if run["status"] == "completed":
                jobs = read(f"actions/runs/{run['id']}/attempts/1/jobs", per_page=100)
                archives = read(f"actions/runs/{run['id']}/artifacts", per_page=100)
                if github is not None:
                    return pr_first_focused(github, run, jobs, archives, source=source, tree=tree, opened=opened)
                return receipt(run, jobs, archives, source, tree, workflow_id)
        time.sleep(30)
    raise ValueError("Exact focused prerequisite did not complete before the deadline")


def main():
    source, tree = sys.argv[1:]
    expected = os.environ.get("NOVAOS_WHATS_UP_FOCUSED_WORKFLOW_ID", "")
    require(is_sha(source) and is_sha(tree) and os.environ.get("GITHUB_SHA") == source
            and re.fullmatch(r"[1-9][0-9]*", expected), "Missing source or independently configured workflow ID")
    if os.environ.get("GITHUB_REF") == CI_REF:
        require(int(expected) == WORKFLOWS[FOCUSED_PATH], "Unexpected focused workflow ID for PR-first CI")
        opened = opened_record(os.environ.get("NOVAOS_WHATS_UP_OPENING", ""),
                               os.environ.get("NOVAOS_WHATS_UP_OPENING_SHA256", ""))
        require(opened["source"] == source and opened["tree"] == tree, "The focused prerequisite source moved")
        result = wait(source, tree, int(expected), github=GitHub(os.environ.get("GH_TOKEN", "")), opened=opened)
    else:
        result = wait(source, tree, int(expected))
    line = json.dumps(result, sort_keys=True, separators=(",", ":"))
    print("NOVAOS_FOCUSED_PREREQUISITE " + line, flush=True)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        output.write(f"receipt={line}\n")


if __name__ == "__main__":
    main()
