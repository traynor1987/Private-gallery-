"""Collect and verify Build 101 evidence using authenticated read-only Actions requests."""

import argparse
from datetime import datetime, timezone
from hashlib import sha256
from io import BytesIO
import json
import os
from pathlib import Path
import re
from struct import unpack
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import GitHub
from novaos_build100_admission import REPO_ID, same_repository
from novaos_build100_evidence import ArtifactPin, positive_int, unique_receipt_object, utc_timestamp, verify_upload_log
from novaos_security_companions import JOBS as COMPANION_JOBS
import novaos_security_shard_evidence as evidence
from novaos_security_shard_runtime import (
    BINDINGS, OUT, STAGE, SUMMARY, context, full_proof, materialize_prepare, verify_compose_seed,
    plan_directory, read_json, verify_apk_metadata, verify_input_hashes, write_json,
)
from novaos_security_shards import SHARDS
from verify_novaos99_full_evidence import exact_cases, require, xml_cases

PREVIEW_BRANCH = "review/novaos-build101-preview"
PREVIEW_WORKFLOW = ".github/workflows/novaos-build101-preview.yml"
PREVIEW_JOB = "Build 101 fictional Android preview"
PREVIEW_ARTIFACT = "novaos-build101-fictional-preview"
PREVIEW_UPLOAD = "Retain verified fictional Android screenshots"
PREVIEW_STEPS = {"Run focused Build 101 Android preview", PREVIEW_UPLOAD}
PREVIEW_TESTS = {
    "uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText",
    "uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays",
    "uk.co.traynor.privategallery.Android37Recents101Test#actualRecentsCannotExposeOwnedDialogImageWhenScreenshotsAllowed",
    "uk.co.traynor.privategallery.Android37Recents101Test#screenshotsAllowedForegroundButActualRecentsCannotExposeRenderedPhoto",
    "uk.co.traynor.privategallery.PrivacyViewerRepair1751Test#hiddenVisibleOverridesUnderlyingPrimaryGalleryScreenshotPreference",
    "uk.co.traynor.privategallery.ui.AiEditorProfessionalTest#bothSourcesCanBeReplacedWithoutChangingExactPromptAndResultCanBeDiscarded",
    "uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDockRemainsStationaryDuringAndAfterSwipeAndLibraryScroll",
    "uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDrawerReturnRevealsDockOverMultipleFrames",
}
PREVIEW_SHOTS = {"cover-conversations.png", "cover-thread.png", "cover-hidden.png", "cover-revealed.png",
                 "inner-dark.png"}
PREPARE_JOB = "Prepare shared Android 17 security inputs"
PREPARE_ARTIFACT = "novaos-security-inputs-attempt-1"
PREPARE_UPLOAD = "Retain shared security inputs"
PREPARE_STEPS = {"Require verified focused preview", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", PREPARE_UPLOAD}
DOWNLOAD_LIMIT = 256 << 20


def positive_env(name):
    value = os.environ.get(name, "")
    require(re.fullmatch(r"[1-9][0-9]*", value), f"Missing verified {name}")
    return int(value)


def owner_run(api, run_id, source, tree, branch, workflow, *, completed):
    run = api.get(f"actions/runs/{run_id}")
    require(run.get("id") == run_id and positive_int(run.get("workflow_id"))
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == branch and run.get("event") == "push"
            and evidence.matching_path(run.get("path"), workflow, branch)
            and all(same_repository(run.get(key)) for key in ("repository", "head_repository")),
            "Unexpected Actions workflow, repository, ref or source")
    registered = api.get(f"actions/workflows/{run['workflow_id']}")
    require(registered.get("id") == run["workflow_id"] and registered.get("path") == workflow
            and registered.get("state") == "active", "Wrong Actions workflow registration")
    if completed:
        require(run.get("status") == "completed" and run.get("conclusion") == "success",
                "The focused preview has not passed")
    else:
        require(run.get("run_attempt") == positive_env("GITHUB_RUN_ATTEMPT")
                and run.get("status") == "in_progress", "The security run is not on the current attempt")
    return run


def pages(api, endpoint, key):
    total = None
    rows = []
    for page in range(1, 11):
        document = api.get(endpoint, per_page=100, page=page)
        if total is None:
            total = document["total_count"]
        require(type(total) is int and 0 <= total <= 1000 and document["total_count"] == total,
                f"Unstable or oversized {key} inventory")
        batch = document[key]
        require(isinstance(batch, list) and len(batch) == min(100, total - len(rows)),
                f"Incomplete {key} page")
        rows.extend(batch)
        if len(rows) == total:
            ids = [row["id"] for row in rows]
            require(all(positive_int(value) for value in ids) and len(set(ids)) == len(rows),
                    f"Repeated or invalid {key} ID")
            return {"total_count": total, key: rows}
    raise ValueError(f"Incomplete {key} inventory")


def jobs(api, run, attempt):
    result = pages(api, f"actions/runs/{run['id']}/attempts/{attempt}/jobs", "jobs")
    require(all(row["run_attempt"] == attempt and row["run_id"] == run["id"]
                and row["head_sha"] == run["head_sha"] and row["head_branch"] == run["head_branch"]
                for row in result["jobs"]), "Unexpected GitHub job attempt, run or source")
    names = [row["name"] for row in result["jobs"]]
    require(len(set(names)) == len(names), "Duplicate GitHub Actions job name")
    return result


def successful(rows, name, steps):
    matched = [job for job in rows if job["name"] == name]
    require(len(matched) == 1 and evidence.successful_job(matched[0], steps),
            f"Missing successful mandatory Actions job or step: {name}")
    return matched[0]


def artifact_for(catalog, name):
    matching = [row for row in catalog["artifacts"] if row["name"] == name]
    require(len(matching) == 1, f"Missing or competing artifact: {name}")
    return matching[0]


def authenticate_artifact(api, run, job, observed, name, upload):
    row = api.get(f"actions/artifacts/{observed['id']}")
    meta_fields = ("id", "name", "size_in_bytes", "digest", "expired", "created_at")
    require(all(row.get(field) == observed.get(field) for field in meta_fields)
            and positive_int(row.get("id")) and positive_int(row.get("size_in_bytes"))
            and row["name"] == name and row["expired"] is False
            and re.fullmatch(r"sha256:[a-f0-9]{64}", row.get("digest") or "")
            and row["size_in_bytes"] <= DOWNLOAD_LIMIT,
            f"Artifact metadata differs or has expired: {name}")
    owner = row["workflow_run"]
    require(owner["id"] == run["id"] and owner["head_sha"] == run["head_sha"]
            and owner["head_branch"] == run["head_branch"]
            and owner["repository_id"] == owner["head_repository_id"] == REPO_ID,
            f"Artifact belongs to a different run, repository or source: {name}")
    created = utc_timestamp(row["created_at"], "artifact creation")
    started = utc_timestamp(job["started_at"], "owning job start")
    completed = utc_timestamp(job["completed_at"], "owning job completion")
    require(utc_timestamp(run["created_at"], "run creation") <= started <= created <= completed,
            f"Artifact creation is outside the owning job's execution: {name}")
    pin = ArtifactPin(run["id"], job["run_attempt"], job["id"], row["id"], row["digest"].split(":")[1])
    log = api.download(f"actions/jobs/{job['id']}/logs", limit=64 << 20).decode()
    verify_upload_log(job, log, upload, name, pin, row["size_in_bytes"])
    payload = api.download(f"actions/artifacts/{row['id']}/zip", limit=DOWNLOAD_LIMIT)
    require(len(payload) == row["size_in_bytes"] and sha256(payload).hexdigest() == pin.sha256,
            f"Downloaded artifact bytes differ from the authenticated job: {name}")
    return payload, pin


def read_preview(payload, source, tree):
    with ZipFile(BytesIO(payload)) as archive:
        members = archive.infolist()
        require(len(members) == len({member.filename for member in members})
                and sum(member.file_size for member in members) <= 64 << 20
                and archive.getinfo("receipt.json").file_size <= 1 << 20,
                "Unexpected focused preview archive members")
        receipt = json.loads(archive.read("receipt.json"), object_pairs_hook=unique_receipt_object)
        screenshots = receipt["screenshots"]
        require(receipt["schema"] == 1 and receipt["source"] == source and receipt["tree"] == tree
                and receipt["result"] == "PASS" and isinstance(screenshots, dict)
                and set(screenshots) == PREVIEW_SHOTS, "Missing exact passing focused preview screenshots")
        require(len(set(screenshots.values())) == len(screenshots), "Focused preview reused an image")
        for name, digest in screenshots.items():
            data = archive.read(name)
            require(len(data) >= 8192 and data.startswith(b"\x89PNG\r\n\x1a\n")
                    and unpack(">II", data[16:24]) == (790 if name.startswith("inner") else 398, 880)
                    and sha256(data).hexdigest() == digest,
                    f"Focused preview screenshot bytes or viewport differ: {name}")
        reports = [member.filename for member in members if re.fullmatch(r"android-[1-9][0-9]*[.]xml", member.filename)]
        with TemporaryDirectory(prefix="novaos-preview-") as temporary:
            for name in reports:
                (Path(temporary) / f"TEST-{name}").write_bytes(archive.read(name))
            exact_cases(xml_cases(Path(temporary)), PREVIEW_TESTS, "Focused preview Android tests")
        return sorted(screenshots)


def preview(api, source, tree):
    run_id = positive_env("NOVAOS_BUILD101_PREVIEW_RUN")
    artifact_id = positive_env("NOVAOS_BUILD101_PREVIEW_ARTIFACT")
    digest = os.environ.get("NOVAOS_BUILD101_PREVIEW_SHA256", "")
    require(re.fullmatch(r"[a-f0-9]{64}", digest), "Missing independently pinned focused preview archive digest")
    run = owner_run(api, run_id, source, tree, PREVIEW_BRANCH, PREVIEW_WORKFLOW, completed=True)
    attempt = run["run_attempt"]
    require(type(attempt) is int and 1 <= attempt <= 51, "Invalid focused preview attempt")
    job = successful(jobs(api, run, attempt)["jobs"], PREVIEW_JOB, PREVIEW_STEPS)
    catalog = pages(api, f"actions/runs/{run_id}/artifacts", "artifacts")
    observed = artifact_for(catalog, PREVIEW_ARTIFACT)
    require(observed["id"] == artifact_id and observed["digest"] == "sha256:" + digest,
            "Focused preview artifact differs from its independent pin")
    payload, pin = authenticate_artifact(api, run, job, observed, PREVIEW_ARTIFACT, PREVIEW_UPLOAD)
    return {"source": source, "tree": tree, "run_id": run_id, "job_id": pin.job, "artifact_id": pin.artifact,
            "artifact_digest": row_digest(pin), "screenshots": read_preview(payload, source, tree)}


def row_digest(pin):
    return "sha256:" + pin.sha256


def receive_prepare(api, run, source, tree, first_attempt, catalog):
    job = successful(first_attempt["jobs"], PREPARE_JOB, PREPARE_STEPS)
    observed = artifact_for(catalog, PREPARE_ARTIFACT)
    payload, pin = authenticate_artifact(api, run, job, observed, PREPARE_ARTIFACT, PREPARE_UPLOAD)
    shared = evidence.read_archive(payload, observed, STAGE)
    verify_apk_metadata(STAGE)
    verify_compose_seed(STAGE / "novaos100-compose-seed")
    plan = plan_directory(STAGE, source, tree, str(run["id"]))
    verify_input_hashes(STAGE, plan)
    require(shared.get("schema") == 1 and shared.get("decision") == "PASS" and shared.get("attempt") == 1
            and all(shared.get(key) == plan[key] for key in BINDINGS)
            and read_json(STAGE / "plan.json") == plan, "Shared plan differs from its verified inputs")
    return plan, job, pin


def authorized_retry(api, run):
    if run["run_attempt"] > 1:
        earlier = dict(run, run_attempt=run["run_attempt"] - 1)
        attempts = {index: jobs(api, earlier, index) for index in range(1, run["run_attempt"])}
        name = evidence.job_name(int(os.environ["NOVAOS_SECURITY_SHARD"]))
        _, previous = evidence.latest_jobs(earlier, attempts)[name]
        require(previous["conclusion"] in evidence.RERUNNABLE, f"Only a failed shard can be rerun: {name}")


def authorized_companion_retry(api, run, mode):
    if run["run_attempt"] == 1:
        return
    name = COMPANION_JOBS[mode]
    earlier = dict(run, run_attempt=run["run_attempt"] - 1)
    attempts = {attempt: jobs(api, run, attempt) for attempt in range(1, run["run_attempt"])}
    original = evidence.original_attempt_jobs(earlier, attempts)
    for attempt in reversed(original):
        matching = [row for row in original[attempt]["jobs"] if row["name"] == name]
        if matching:
            previous, = matching
            allowed = evidence.RERUNNABLE | ({"skipped"} if mode == "focused_comparison" else set())
            require(previous["status"] == "completed" and previous["conclusion"] in allowed,
                    f"Only a failed or previously gated companion can be rerun: {name}")
            return
    raise ValueError(f"No first-attempt companion job exists: {name}")


def timings(job, step=None):
    row = job if step is None else next(row for row in job["steps"] if row["name"] == step)
    start = utc_timestamp(row["started_at"], "runtime start")
    end = utc_timestamp(row["completed_at"], "runtime completion")
    require(start <= end, "Runtime timestamps are in reverse order")
    return (end - start).total_seconds()


def aggregate(api, run, source, tree, first, catalog):
    current = run["run_attempt"]
    require(type(current) is int and 1 <= current <= 51, "Invalid current Actions attempt")
    attempts = {1: first}
    attempts.update({attempt: jobs(api, run, attempt) for attempt in range(2, current + 1)})
    attempts = evidence.original_attempt_jobs(run, attempts)
    require(all(row["name"] != PREPARE_JOB for attempt, page in attempts.items() if attempt > 1 for row in page["jobs"]),
            "Shared inputs must come from the original preparation job")
    plan, producer, pin = receive_prepare(api, run, source, tree, first, catalog)
    focused = preview(api, source, tree)
    require(read_json(STAGE / OUT / "focused-preview.json") == focused,
            "The shared inputs used a different focused preview")
    latest = evidence.latest_jobs(run, attempts)
    witnesses = {evidence.artifact_name(index, attempt): job
                 for index in range(1, SHARDS + 1)
                 for attempt, job in (latest[evidence.job_name(index)],)}

    def download(artifact_id):
        observed, = [row for row in catalog["artifacts"] if row["id"] == artifact_id]
        name = observed["name"]
        return authenticate_artifact(api, run, witnesses[name], observed, name, evidence.SHARD_UPLOAD)[0]

    with TemporaryDirectory(prefix="novaos-security-") as temporary:
        scratch = Path(temporary)
        result = evidence.verify((STAGE / "plan.json").read_bytes(), plan, run, run["workflow_id"],
                                 evidence.BRANCH, attempts, catalog, download, unpack=scratch)
        result["fixtures"] = full_proof(
            scratch / "complete", STAGE, {i: scratch / f"shard-{i}" for i in range(1, SHARDS + 1)}, plan)
    for row in result["shards"]:
        _, job = latest[evidence.job_name(row["shard"])]
        row["elapsed_seconds"] = timings(job)
        row["android_step_seconds"] = timings(job, "Run Android security shard")
    now = datetime.now(timezone.utc)
    start = utc_timestamp(producer["started_at"], "shared preparation job start")
    require(now >= start, "Aggregation time precedes preparation")
    result.update(schema=1, decision="PASS", attempt=current,
                  android_cases=sum(item["android_cases"] for item in result["shards"]),
                  focused_preview=focused, prepare={"job_id": pin.job, "attempt": pin.attempt,
                  "artifact_id": pin.artifact, "artifact_digest": row_digest(pin),
                  "elapsed_seconds": timings(producer)},
                  elapsed_seconds=(now - start).total_seconds(), build100_android_step_seconds=9331,
                  attempt_history=[{"attempt": attempt, "shards": [
                      {"name": job["name"], "job_id": job["id"], "conclusion": job["conclusion"]}
                      for job in page["jobs"] if job["name"] in {evidence.job_name(i) for i in range(1, SHARDS + 1)}
                  ]} for attempt, page in attempts.items()])
    SUMMARY.mkdir()
    write_json(SUMMARY / "receipt.json", result)
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as summary:
        summary.write(f"## Android 17 security\n\n{result['android_cases']} Android cases and "
                      f"{result['jvm_cases']} JVM cases passed.\n\n"
                      f"Shared preparation through aggregation took {result['elapsed_seconds'] / 60:.1f} minutes.\n\n"
                      "| Shard | Run attempt | Job minutes | Android step minutes |\n"
                      "| --- | --- | --- | --- |\n")
        for row in result["shards"]:
            summary.write(f"| {row['shard']} | {row['attempt']} | {row['elapsed_seconds'] / 60:.1f} | "
                          f"{row['android_step_seconds'] / 60:.1f} |\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preview", "shard", "aggregate", *COMPANION_JOBS))
    mode = parser.parse_args().mode
    api = GitHub(os.environ.pop("GH_TOKEN", ""))
    source, tree, run_text = context("prepare" if mode == "preview" else mode)
    run = owner_run(api, int(run_text), source, tree, evidence.BRANCH, evidence.WORKFLOW_PATH, completed=False)
    if mode == "preview":
        OUT.mkdir(parents=True, exist_ok=True)
        write_json(OUT / "focused-preview.json", preview(api, source, tree))
        return
    require(type(run["run_attempt"]) is int and 1 <= run["run_attempt"] <= 51, "Invalid Actions attempt")
    first = jobs(api, run, 1)
    catalog = pages(api, f"actions/runs/{run['id']}/artifacts", "artifacts")
    if mode == "aggregate":
        aggregate(api, run, source, tree, first, catalog)
    else:
        if mode == "shard":
            authorized_retry(api, run)
        else:
            authorized_companion_retry(api, run, mode)
        receive_prepare(api, run, source, tree, first, catalog)
        materialize_prepare(STAGE)


if __name__ == "__main__":
    main()
