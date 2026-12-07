"""Offline review of the Build 100 CI evidence. Nothing here grants release authority.

Supply the actual GitHub run, attempt, job and artifact records and the original
upload-step logs fetched for those jobs. Also supply the bounded run inventory,
every run's complete ordered attempt history and original failed-job logs. This
module cannot authenticate or prove the completeness of a supplied failure record.
The current paths and receipt formats describe the provisional Wave B workflows.
Review their exact final-candidate definitions before reuse.
"""

from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal
from hashlib import sha256
from io import BytesIO
import json
import re
from xml.etree import ElementTree as ET
from zipfile import ZipFile

from novaos_build97_gate import REPO, report_from, require
from novaos_build99_rehearsal import DEVELOPMENT_STEPS, FULL_STEPS, sha
from novaos_build100_upgrade_receipts import WAVE_B_WORKSPACE, verify_debug_upgrade_receipts
from verify_novaos99_full_evidence import (
    BACKUP_CASES, GUARDIAN_REPORTS, LAUNCHER_CASES, PACKAGE, REFUSALS,
    TOR_CLASS, TOR_CONTROL_CASES, TOR_ORIGINS, VPN_CLASSES, discovered_cases,
)


BRANCH = "feature/novaos2-wave-b"
REPO_ID = 1374324372
VERSION = "2.1.0"
CODE = 100
BASELINE = "d71feefd11e0d0472bb852b8b1541700c67df03c"
DEBUG_PACKAGE = PACKAGE + ".hiddenprototype"
FOCUSED_PATH = ".github/workflows/novaos2-api37.yml"
FULL_PATH = ".github/workflows/novaos99-full.yml"
WORKFLOW_IDS = {FOCUSED_PATH: 432116773, FULL_PATH: 432809641}
FILTERED_RUN_LIMIT = 1000
FOCUSED_JOB = "verify"
FULL_JOB = "Full Android 17 security"
PREREQUISITE_JOB = "Exact-source Wave B focused prerequisite"
PREREQUISITE_STEP = "Require the exact focused Android 17 run"
DEBUG_JOB = "Populated Build 99 to 100 debug upgrade"
REPRODUCTION_JOB = "final_four / reproduce"
COMPARISON_JOB = "focused_regressions / API 37 candidate-prepared"
LANE_JOBS = {FOCUSED_PATH: {FOCUSED_JOB},
             FULL_PATH: {PREREQUISITE_JOB, DEBUG_JOB, REPRODUCTION_JOB, COMPARISON_JOB, FULL_JOB}}
RUN_CONCLUSIONS = {"success", "failure", "cancelled"}
JOB_CONCLUSIONS = RUN_CONCLUSIONS | {"skipped"}
UPLOAD = "Run actions/upload-artifact@v4"
FULL_UPLOAD = "Upload Build 99 full security evidence"
DEBUG_STEPS = {
    "Set up Android 17 and verify unsigned upgrade context",
    "Build the two isolated debug packages from their pinned sources",
    "Prepare fresh emulator",
    "Verify populated Hidden and launcher state through update and restart",
    UPLOAD,
}
FOCUSED_GROUPS = {
    "LauncherThemesStudioUiTest", "ControlCentreAndroid17Test", "NovaWaveAIntegrationTest",
    "HiddenCredentialSeparationTest", "HiddenDiscoverabilityRegressionTest",
    "SanctuaryLauncherPolicy70Test", "Updater85RuntimeTest", "Updater86UiTest",
    "WaveBNavigationTest", "DesktopModeUiTest", "WorkingModeUiTest",
}
WAVE_B_CASES = {f"{PACKAGE}.novaos2.{case}" for case in (
    "WaveBNavigationTest#desktopWorkspaceAndActiveShiftKeepIndependentStateDuringNavigation",
    "WaveBNavigationTest#stationaryWorkingModeHandlesNearbyDevicesPermissionChanges",
    "working.WorkingModeUiTest#coverDrivingHidesEditingAndFinishingPersistsTheShift",
    "working.WorkingModeUiTest#coverMissingTrackerExplainsUnavailableSourceAndOffersNoUnboundWidget",
    "working.WorkingModeUiTest#innerScheduledWorkingShiftStartsOnceWithoutDriving",
    "working.WorkingModeUiTest#coverVehicleSettingsMaskIdentifierAndUseAProtectedChooser",
    "desktop.DesktopModeUiTest#innerSplitPersistsAcrossCoverTransitionAndUsesNativeAppRoute",
    "desktop.DesktopModeUiTest#coverKeyboardShortcutSelectsGamingInTheProductionShell",
    "desktop.DesktopModeUiTest#AndroidPlacementUsesLauncherIntentAndDeniesUnavailableOrPrivateTargets",
    "desktop.DesktopModeUiTest#taskbarChecksForegroundAndReportsRejectedPlacement",
    "desktop.DesktopModeUiTest#savedPresetAndCoverPanelSurviveStateRestoration",
)}


@dataclass(frozen=True)
class ArtifactPin:
    run: int
    attempt: int
    job: int
    artifact: int
    sha256: str


@dataclass(frozen=True)
class ArtifactEvidence:
    pin: ArtifactPin
    run: dict
    job: dict
    artifact: dict
    # The upload step's original log from the supplied owning job, not an aggregate run log.
    upload_log: str
    archive: bytes


def positive_int(value):
    return type(value) is int and value > 0


def utc_timestamp(value, label):
    require(isinstance(value, str) and re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z", value),
            f"Missing or invalid UTC timestamp for {label}")
    return datetime.fromisoformat(value)


def run_times(run, captured_at):
    created, started, updated = (utc_timestamp(run.get(field), f"run {field}")
                                 for field in ("created_at", "run_started_at", "updated_at"))
    require(created <= started <= updated <= captured_at, "Run timestamps are out of order or after inventory capture")
    return created, started, updated


def job_times(job, created, updated):
    started = job.get("started_at")
    completed = job.get("completed_at")
    if started is None and completed is None and not job["steps"]:
        require(job["conclusion"] in {"skipped", "cancelled"}, "A job execution is missing its timestamps")
    else:
        started = utc_timestamp(started, "job started_at")
        completed = utc_timestamp(completed, "job completed_at")
        require(created <= started <= completed <= updated, "Job timestamps are outside its run history")


def verify_same_run_state(observed, expected):
    identity = ("id", "run_number", "run_attempt", "created_at", "run_started_at", "updated_at", "status", "conclusion")
    require(all(type(observed.get(field)) is type(expected.get(field))
                and observed.get(field) == expected.get(field) for field in identity),
            "Run state differs between the inventory and attempt snapshots")


def verify_run(run, run_id, attempt, workflow, source, tree, conclusions):
    require(isinstance(run, dict) and positive_int(run.get("id")) and positive_int(run.get("run_attempt"))
            and run["id"] == run_id and run["run_attempt"] == attempt
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == BRANCH and run.get("event") == "push"
            and all(isinstance(run.get(key), dict) and positive_int(run[key].get("id"))
                    and run[key]["id"] == REPO_ID and run[key].get("full_name") == REPO
                    for key in ("repository", "head_repository"))
            and positive_int(run.get("workflow_id")) and run["workflow_id"] == WORKFLOW_IDS[workflow]
            and run.get("path") in (workflow, f"{workflow}@refs/heads/{BRANCH}")
            and run.get("status") == "completed" and run.get("conclusion") in conclusions,
            f"Wrong source, workflow or conclusion for run {run_id} attempt {attempt}")


def job_matches(job, run_id, attempt, source):
    return (isinstance(job, dict) and all(positive_int(job.get(key)) for key in ("id", "run_id", "run_attempt"))
            and job["run_id"] == run_id and job["run_attempt"] == attempt and job.get("head_sha") == source
            and job.get("head_branch") == BRANCH and job.get("status") == "completed")


def verify_job(job, run_id, attempt, job_id, name, source, steps):
    require(job_matches(job, run_id, attempt, source) and job["id"] == job_id
            and job.get("name") == name and job.get("conclusion") == "success",
            f"Missing successful {name} job {job_id} on attempt {attempt}")
    for step_name in sorted(steps):
        matched = [step for step in job["steps"] if step.get("name") == step_name]
        require(len(matched) == 1 and matched[0].get("status") == "completed"
                and matched[0].get("conclusion") == "success", f"Missing successful {name} step {step_name}")


def step_output(job, name, log):
    step = next(step for step in job["steps"] if step["name"] == name)
    start = utc_timestamp(step.get("started_at"), "step started_at")
    end = utc_timestamp(step.get("completed_at"), "step completed_at")
    require(utc_timestamp(job.get("started_at"), "job started_at") <= start <= end
            <= utc_timestamp(job.get("completed_at"), "job completed_at"), "Step log window is outside its job")
    return timed_output(log, start, end)


def timed_output(log, start, end):
    # GitHub's job metadata records UTC seconds, and the log has fractional seconds.
    return [message for stamp, message in re.findall(r"(?m)(?:^|\t)(\d{4}-\d\d-\d\dT[\d:.]+Z) ([^\r\n]+)", log)
            if start <= datetime.fromisoformat(stamp).replace(microsecond=0) <= end]


def upload_success_message(name, pin, size):
    return f"Artifact {name} has been successfully uploaded! Final size is {size} bytes. Artifact ID is {pin.artifact}"


def verify_upload_log(job, log, upload_step, name, pin, size):
    prefixes = ("SHA256 digest of uploaded artifact zip is ", "Artifact download URL: ",
                f"Artifact {name} has been successfully uploaded!")
    witness = [message for message in step_output(job, upload_step, log) if message.startswith(prefixes)]
    require(witness == [
        f"SHA256 digest of uploaded artifact zip is {pin.sha256}",
        upload_success_message(name, pin, size),
        f"Artifact download URL: https://github.com/{REPO}/actions/runs/{pin.run}/artifacts/{pin.artifact}",
    ], f"Missing job upload witness for {name} artifact {pin.artifact} in job {job['id']}")


def verify_upload(evidence, name, upload_step):
    pin = evidence.pin
    metadata = evidence.artifact
    workflow_run = metadata.get("workflow_run", {})
    size = len(evidence.archive)
    integer_fields = (metadata.get("id"), metadata.get("size_in_bytes"), workflow_run.get("id"),
                      workflow_run.get("repository_id"), workflow_run.get("head_repository_id"))
    require(all(positive_int(value) for value in integer_fields)
            and metadata["id"] == pin.artifact and metadata.get("name") == name
            and metadata.get("expired") is False and metadata.get("digest") == "sha256:" + pin.sha256
            and metadata.get("size_in_bytes") == size
            and workflow_run.get("id") == pin.run and workflow_run.get("head_sha") == evidence.job["head_sha"]
            and workflow_run.get("repository_id") == REPO_ID and workflow_run.get("head_repository_id") == REPO_ID
            and workflow_run.get("head_branch") == BRANCH, f"Wrong or expired {name} artifact metadata")
    require(sha256(evidence.archive).hexdigest() == pin.sha256, f"Archive SHA-256 mismatch for {name}")
    verify_upload_log(evidence.job, evidence.upload_log, upload_step, name, pin, size)


def verify_lane(evidence, source, tree, *, workflow, job, steps, artifact, upload, conclusions, reports):
    pin = evidence.pin
    require(all(positive_int(value) for value in (pin.run, pin.attempt, pin.job, pin.artifact))
            and sha(pin.sha256, 64), "An evidence pin must name an exact run, attempt, job, artifact and SHA-256")
    verify_run(evidence.run, pin.run, pin.attempt, workflow, source, tree, conclusions)
    verify_job(evidence.job, pin.run, pin.attempt, pin.job, job, source, steps)
    verify_upload(evidence, artifact, upload)
    with ZipFile(BytesIO(evidence.archive)) as archive:
        require(len(archive.namelist()) == len(set(archive.namelist())), "Duplicate members in verification archive")
        return reports(archive, source, tree)


def verify_api(archive, path):
    sdk = json.loads(report_from(archive, path))
    require(sdk.get("api_level") == 37 and sdk.get("preview") is False, "Android SDK is not stable API 37")


def key_values(report):
    pairs = [line.split("=", 1) for line in report.splitlines()]
    result = dict(pairs)
    require(len(result) == len(pairs), "Duplicate receipt key")
    return result


def instrumentation(report, minimum):
    summaries = re.findall(r"(?m)^OK \((\d+) tests?\)[ \t\r]*$", report)
    require(len(summaries) == 1 and int(summaries[0]) >= minimum
            and not re.search(r"(?m)^INSTRUMENTATION_STATUS_CODE: -\d+[ \t\r]*$|^FAILURES!!!", report)
            and "INSTRUMENTATION_CODE: -1" in report, "Incomplete, failed or skipped Android case")
    return int(summaries[0])


def passing_cases(archive, folder):
    files = [name for name in archive.namelist()
             if f"/{folder}/" in "/" + name and re.search(r"/TEST-[^/]+\.xml$", name)]
    require(files, f"Missing JUnit reports in {folder}")
    identities = set()
    for name in files:
        document = ET.fromstring(archive.read(name))
        require(document.tag in {"testsuite", "testsuites"}, f"Wrong JUnit document type in {name}")
        for suite in document.iter():
            if suite.tag in {"testsuite", "testsuites"}:
                require(int(suite.attrib["tests"]) == sum(1 for _ in suite.iter("testcase"))
                        and all(int(suite.get(key, 0)) == 0 for key in ("errors", "failures", "skipped")),
                        f"Failed, errored, skipped or miscounted JUnit reports in {name}")
        for case in document.iter("testcase"):
            identity = f'{case.attrib["classname"]}#{case.attrib["name"]}'
            require(identity not in identities and not any(case.find(key) is not None
                    for key in ("error", "failure", "skipped")), f"Duplicate or non-passing case {identity}")
            identities.add(identity)
    return identities


def verify_restart(receipt, source, before, after):
    require(receipt.get("source") == source and receipt.get("api") == "37" and receipt.get("result") == "PASS"
            and all(re.fullmatch(r"[1-9][0-9]*", receipt.get(key, "")) for key in (before, after))
            and receipt[before] != receipt[after], "Missing two-process restart proof")


def focused_reports(archive, source, tree):
    require(report_from(archive, "novaos2/source.txt").splitlines() == [source, tree]
            and report_from(archive, "novaos2/sdk.txt").strip() == "37", "Wrong focused source, tree or device SDK")
    verify_api(archive, "novaos2/android17-sdk.json")
    transcript = report_from(archive, "novaos2/instrumentation.txt")
    android = instrumentation(transcript, 44)
    require(FOCUSED_GROUPS <= set(re.findall(r"(?m)^INSTRUMENTATION_STATUS: class=[\w.]+\.(\w+)$", transcript)),
            "Missing mandatory focused Android groups")
    jvm = len(passing_cases(archive, "testDebugUnitTest"))
    require(jvm >= 809, "Focused JVM coverage fell below the reviewed Build 100 baseline")
    for folder in GUARDIAN_REPORTS.values():
        require("1/1 PASS" in report_from(archive, folder + "/result.txt"), f"Failed Guardian checkpoint {folder}")
    launcher = key_values(report_from(archive, "launcher-process-70/receipt.txt"))
    verify_restart(launcher, source, "old_pid", "new_pid")
    wave_b = key_values(report_from(archive, "novaos2/wave-b-restart/receipt.txt"))
    verify_restart(wave_b, source, "seed_pid", "verify_pid")
    require(sha(wave_b.get("records_sha256"), 64), "Missing encrypted Wave B restart record digest")
    for phase, pid in (("seed", "seed_pid"), ("verify", "verify_pid")):
        phase_report = report_from(archive, f"novaos2/wave-b-restart/{phase}.txt")
        marker = f"INSTRUMENTATION_STATUS: waveBMarker={wave_b[pid]}:{wave_b['records_sha256']}"
        require(instrumentation(phase_report, 1) == 1 and marker in phase_report.splitlines(),
                f"Missing Wave B restart marker for {phase}")
    return {"android_cases": android, "jvm_cases": jvm}


def check_badging(archive, path, code, version):
    expected = f"package: name='{DEBUG_PACKAGE}' versionCode='{code}' versionName='{version}'"
    require(any(line == expected or line.startswith(expected + " ")
                for line in report_from(archive, path).splitlines()), f"Unexpected debug package identity in {path}")


def full_reports(archive, source, tree):
    receipt = json.loads(report_from(archive, "full99/receipt.json"))
    expected = {"source_sha": source, "source_tree": tree, "version_code": CODE, "version_name": VERSION,
                "api_level": 37, "decision": "PASS", "debug_apk_version_code": 71,
                "debug_apk_version_name": "1.7.38.7-TEST-ONLY", "backup_restart_boundaries": 8,
                "guardian_checkpoints": len(GUARDIAN_REPORTS)}
    require(all(receipt.get(key) == value for key, value in expected.items()), "Wrong full Build 100 receipt")
    for name, expected_text in (("source-sha", source), ("source-tree", tree), ("sdk", "37"),
                                ("runtime-exit-status", "0")):
        require(report_from(archive, f"full99/{name}.txt").strip() == expected_text, f"Wrong full {name} evidence")
    verify_api(archive, "full99/android17-sdk.json")
    check_badging(archive, "full99/debug-apk-badging.txt", 71, "1.7.38.7-TEST-ONLY")
    discovery = discovered_cases(report_from(archive, "full99/discovery.txt"))
    broad = passing_cases(archive, "full99/broad-results")
    require(WAVE_B_CASES <= set(receipt["wave_b_cases"]) <= broad
            and (TOR_CONTROL_CASES | REFUSALS | TOR_ORIGINS.keys()) <= broad,
            "Missing reviewed Wave B or integrated Tor coverage")
    require(receipt["tor_refusal_cases"] == sorted(REFUSALS)
            and receipt["tor_origin_completed_gets"].keys() == TOR_ORIGINS.keys()
            and all(positive_int(value) for value in receipt["tor_origin_completed_gets"].values()),
            "Missing passing integrated Tor refusal or origin receipts")
    vpn = passing_cases(archive, "hidden-space/routes/vpn")
    tor = passing_cases(archive, "hidden-space/routes/tor")
    require({case.partition("#")[0] for case in vpn} == set(VPN_CLASSES)
            and {case.partition("#")[0] for case in tor} == {TOR_CLASS}, "Missing native VPN or Tor runtime classes")
    owned = passing_cases(archive, "evidence179/android-results")
    guardian = set()
    for classname, folder in GUARDIAN_REPORTS.items():
        proof = passing_cases(archive, folder + "/reports")
        require(len(proof) == 1 and next(iter(proof)).partition("#")[0] == classname,
                f"Wrong Guardian checkpoint in {folder}")
        guardian.update(proof)
    groups = [broad, vpn, tor, owned, guardian, LAUNCHER_CASES, BACKUP_CASES]
    require(set.union(*groups) == discovery and sum(map(len, groups)) == len(discovery),
            "Full Android discovery and executed case inventories differ")
    jvm = passing_cases(archive, "testDebugUnitTest")
    counts = {"android_cases": len(discovery), "broad_cases": len(broad),
              "owned_route_cases": len(owned), "jvm_cases": len(jvm)}
    floors = {"android_cases": 1335, "broad_cases": 1171, "owned_route_cases": 153, "jvm_cases": 809}
    require(all(receipt.get(key) == value and value >= floors[key] for key, value in counts.items()),
            "Full coverage does not match the reports or falls below the reviewed Build 100 baseline")
    return counts


def debug_reports(archive, source, tree, *, workspace=WAVE_B_WORKSPACE):
    receipt = key_values(report_from(archive, "receipt.txt"))
    require(receipt == {"source": source, "tree": tree, "baseline_source": BASELINE,
                        "transport": "disposable-debug-package-replacement", "api": "37", "result": "PASS"},
            "Wrong populated debug upgrade source, baseline or result")
    verify_api(archive, "android17-sdk.json")
    check_badging(archive, "baseline-badging.txt", 99, "2.0.0")
    check_badging(archive, "candidate-badging.txt", CODE, VERSION)
    phase_evidence = verify_debug_upgrade_receipts(archive, source=source, tree=tree, workspace=workspace)
    installed = report_from(archive, "installed-version.txt")
    require(re.search(r"(?m)^\s*versionCode=100\b", installed) and re.search(r"(?m)^\s*versionName=2\.1\.0\s*$", installed)
            and "INSTALL_FAILED_VERSION_DOWNGRADE" in report_from(archive, "downgrade.txt"),
            "Missing Build 100 installation or downgrade refusal")
    return {"baseline_code": 99, "candidate_code": CODE, "debug_only": True, **phase_evidence}


def timestamp_interval(value, label):
    """Represent the precision of the actual supplied observation without truncating runner logs."""
    require(isinstance(value, str) and re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z", value),
            f"Missing or invalid UTC timestamp for {label}")
    whole, _, fraction = value[:-1].partition(".")
    start = Decimal(int(utc_timestamp(whole + "Z", label).timestamp()))
    if fraction:
        start += Decimal("0." + fraction)
    return start, start + Decimal(1).scaleb(-len(fraction))


def precise_step_output(job, name, log):
    matching = [step for step in job["steps"] if step["name"] == name]
    require(len(matching) == 1 and matching[0].get("status") == "completed"
            and matching[0].get("conclusion") == "success", f"Missing successful step for timestamped log: {name}")
    step = matching[0]
    start, _ = timestamp_interval(step.get("started_at"), "step start")
    end, end_ceiling = timestamp_interval(step.get("completed_at"), "step completion")
    job_start, _ = timestamp_interval(job.get("started_at"), "job start")
    job_end, job_ceiling = timestamp_interval(job.get("completed_at"), "job completion")
    require(job_start <= start <= end <= job_end, "Timestamped step window is outside its job")
    dated = []
    pattern = re.compile(r"(?:^|\t)(\d{4}-\d\d-\d\dT[\d:.]+Z) (.+)$")
    for line_number, line in enumerate(log.splitlines()):
        match = pattern.search(line)
        if not match:
            continue
        stamp, message = match.groups()
        interval = timestamp_interval(stamp, "log emission")
        if start <= interval[0] and interval[1] <= min(end_ceiling, job_ceiling):
            dated.append((line_number, interval, message))
    return step, dated


def unique_receipt_object(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "Duplicate key in the prerequisite PASS receipt")
    return obj


def prerequisite_receipt(job, log):
    step, dated = precise_step_output(job, PREREQUISITE_STEP, log)
    output = "\n".join(message for _, _, message in dated)
    matches = list(re.finditer(r'(?ms)^\{\n  "source":.*?^\}$', output))
    require(len(matches) == 1, "Expected one timestamped prerequisite receipt inside its successful step and job")
    match = matches[0]
    first = output.count("\n", 0, match.start())
    last = output.count("\n", 0, match.end())
    receipt = dated[first:last + 1]
    require([number for number, _, _ in receipt] == list(range(receipt[0][0], receipt[-1][0] + 1)),
            "Prerequisite receipt crosses noncontiguous timestamped log lines")
    times = [stamp for _, stamp, _ in receipt]
    require(times == sorted(times), "Prerequisite receipt log timestamps are out of order")

    # A runner's post-checkout cleanup can begin in the reported completion
    # second. Use its exact log marker when API second precision overlaps.
    following = next((item for item in job["steps"][job["steps"].index(step) + 1:]
                      if item.get("started_at") and item.get("conclusion") != "skipped"), None)
    closed = times[-1][1]
    completion, _ = timestamp_interval(step["completed_at"], "prerequisite step completion")
    require_boundary = closed > completion
    if following is not None:
        next_start, next_ceiling = timestamp_interval(following["started_at"], "following prerequisite job step")
        if require_boundary or closed > next_start:
            cleanup = [(number, stamp) for number, stamp, message in dated if message == "Post job cleanup."
                       and next_start <= stamp[0] and stamp[1] <= next_ceiling]
            require(following["name"] == "Post Run actions/checkout@v4" and len(cleanup) == 1
                    and receipt[-1][0] < cleanup[0][0] and closed <= cleanup[0][1][0],
                    "Prerequisite PASS is ambiguous or after its runner step ended")
    else:
        require(not require_boundary, "Prerequisite PASS is ambiguous or after its runner step ended")
    return json.loads(match.group(), object_pairs_hook=unique_receipt_object), times[0][0], closed


def check_focused_prerequisite(job, log, focused, source, tree, jobs):
    pin = focused.pin
    receipt, opened, closed = prerequisite_receipt(job, log)
    expected = {"source": source, "tree": tree, "run": pin.run, "attempt": pin.attempt, "artifact": pin.artifact,
                "digest": "sha256:" + pin.sha256, "decision": "PASS"}
    require(receipt == expected and all(positive_int(receipt[key]) for key in ("run", "attempt", "artifact")),
            "Effective full prerequisite did not consume the pinned focused evidence")
    _, focused_completed = timestamp_interval(focused.run.get("updated_at"), "focused run completion")
    _, artifact_available = timestamp_interval(focused.artifact.get("created_at"), "focused artifact availability")
    success_message = upload_success_message("novaos2-api37-evidence", pin, len(focused.archive))
    _, focused_upload = precise_step_output(focused.job, UPLOAD, focused.upload_log)
    witnessed = [stamp[1] for _, stamp, message in focused_upload if message == success_message]
    require(len(witnessed) == 1, "Missing one timestamped upload-success witness for the pinned focused archive")
    require(max(focused_completed, artifact_available, witnessed[0]) <= opened,
            "Prerequisite PASS predates the focused run completion or artifact availability")

    by_name = {item["name"]: item for item in jobs}
    for earlier, later in ((PREREQUISITE_JOB, DEBUG_JOB), (PREREQUISITE_JOB, REPRODUCTION_JOB),
                           (REPRODUCTION_JOB, COMPARISON_JOB), (COMPARISON_JOB, FULL_JOB)):
        downstream_floor, _ = timestamp_interval(by_name[later].get("started_at"), f"{later} start")
        _, upstream_ceiling = timestamp_interval(by_name[earlier].get("completed_at"), f"{earlier} completion")
        require(max(closed, upstream_ceiling) <= downstream_floor,
                f"Dependent job {later} does not provably follow its reviewed prerequisite")


def attempt_jobs(pages, workflow, run, attempt, source, cancelled):
    require(isinstance(pages, list) and pages, f"Missing job pages for run {run} attempt {attempt}")
    jobs = {}
    names = set()
    total = None
    for page in pages:
        require(isinstance(page, dict) and type(page.get("total_count")) is int and page["total_count"] >= 0
                and isinstance(page.get("jobs"), list), "Invalid attempt job page")
        count = page["total_count"]
        if total is None:
            total = count
        require(total == count and (page["jobs"] or (cancelled and total == 0 and len(pages) == 1)),
                "Inconsistent or empty attempt job page")
        for job in page["jobs"]:
            require(job_matches(job, run, attempt, source) and isinstance(job.get("conclusion"), str)
                    and job["conclusion"] in JOB_CONCLUSIONS and isinstance(job.get("steps"), list)
                    and isinstance(job.get("name"), str) and job["name"] in LANE_JOBS[workflow],
                    f"Wrong job identity or conclusion for run {run} attempt {attempt}")
            require(job["id"] not in jobs and job["name"] not in names, "Duplicate attempt job ID or name")
            jobs[job["id"]] = job
            names.add(job["name"])
    require(len(jobs) == total and (cancelled or names == LANE_JOBS[workflow]),
            f"Incomplete attempt job inventory for run {run} attempt {attempt}")
    return jobs


def verify_attempt_outcomes(run, jobs, outcomes):
    require(isinstance(outcomes, list), "Attempt outcomes must be a list")
    required = {}
    for job_id, job in jobs.items():
        require(all(isinstance(step, dict) and step.get("status") == "completed"
                    and isinstance(step.get("conclusion"), str) and step["conclusion"] in JOB_CONCLUSIONS
                    for step in job["steps"]), "Invalid or unknown completed attempt step outcome")
        failed = [step.get("name") for step in job["steps"] if step.get("conclusion") == "failure"
                  and step.get("status") == "completed"]
        cancelled_steps = [step.get("name") for step in job["steps"] if step["conclusion"] == "cancelled"]
        bad = failed + cancelled_steps
        require((failed or job["conclusion"] != "failure")
                and all(isinstance(name, str) and name for name in bad)
                and all(sum(step.get("name") == name for step in job["steps"]) == 1 for name in bad),
                f"Missing exact failed or cancelled step for prior job {job_id}")
        required.update({(job_id, step): "failure" for step in failed})
        required.update({(job_id, step): "cancelled" for step in cancelled_steps})
        if job["conclusion"] == "cancelled":
            required[job_id, None] = "cancelled"
    if run["conclusion"] == "success":
        require(not required and all(job["conclusion"] == "success" for job in jobs.values()),
                "Successful attempt has a non-passing job or step")
    elif run["conclusion"] == "failure":
        require("failure" in required.values(), "Failed attempt is missing failed-job evidence")
    elif "cancelled" not in required.values():
        required[None, None] = "cancelled"

    accounted = set()
    for outcome in outcomes:
        require(isinstance(outcome, dict) and outcome.keys() == {"job", "step", "classification", "log"}
                and (outcome["job"] is None or positive_int(outcome["job"]))
                and (outcome["step"] is None or isinstance(outcome["step"], str))
                and isinstance(outcome["classification"], str) and outcome["classification"].strip()
                and isinstance(outcome["log"], str), "Invalid attempt disposition")
        key = outcome["job"], outcome["step"]
        require(key in required and key not in accounted, "Unexpected or duplicate attempt disposition")
        accounted.add(key)
        if required[key] == "cancelled":
            require(outcome["classification"] == "cancelled", "Cancelled attempt disposition differs")
        else:
            job_id, step = key
            require(step_output(jobs[job_id], step, outcome["log"]),
                    f"Missing raw failed-job log in the recorded step window for job {job_id}")
    require(accounted == required.keys(), "An earlier failed or cancelled attempt is unaccounted for")
    require("cancelled" not in required.values(), "Cancelled attempt has no verified causal evidence format")
    # The original log and reported cause remain in the pinned CI packet. A
    # timestamped fragment or caller's label cannot establish the entire cause.
    require("failure" not in required.values(),
            f"Failed run {run['id']} attempt {run['run_attempt']} requires an authenticated independent "
            "disposition covering the complete failed step")


def verify_attempt_history(history, latest, source, tree, workflow, captured_at, seen_jobs):
    run_id, last_attempt = latest["id"], latest["run_attempt"]
    require(isinstance(history, list) and len(history) == last_attempt,
            f"Incomplete ordered attempt history for run {run_id}")
    attempts = []
    previous_end = None
    for attempt, row in enumerate(history, 1):
        require(isinstance(row, dict) and row.keys() == {"run", "job_pages", "outcomes"}, "Invalid attempt ledger entry")
        run = row["run"]
        verify_run(run, run_id, attempt, workflow, source, tree, RUN_CONCLUSIONS)
        require(run.get("run_number") == latest["run_number"] and run.get("created_at") == latest["created_at"],
                "An attempt has a different run number or creation time")
        created, started, ended = run_times(run, captured_at)
        require(previous_end is None or previous_end <= started, "Run attempts are out of chronological order")
        previous_end = ended
        if attempt == last_attempt:
            verify_same_run_state(run, latest)
        jobs = attempt_jobs(row["job_pages"], workflow, run_id, attempt, source, run["conclusion"] == "cancelled")
        require(not seen_jobs.intersection(jobs), "Attempt history repeats a job ID across attempts or runs")
        seen_jobs.update(jobs)
        for job in jobs.values():
            # An effective rerun job can be carried from the same run's original attempt.
            job_times(job, created, ended)
        verify_attempt_outcomes(run, jobs, row["outcomes"])
        attempts.append((run, jobs))
    return attempts


def run_inventory_scope(workflow, source, tree, captured_at, page_size):
    """Describe the complete bounded GitHub query without a lower time or status filter."""
    return {"repository_id": REPO_ID, "workflow_id": WORKFLOW_IDS[workflow], "head_sha": source, "tree": tree,
            "branch": BRANCH, "event": "push", "created": "<=" + captured_at, "per_page": page_size}


def inventory_runs(inventory, workflow, source, tree, captured):
    require(isinstance(inventory, dict) and inventory.keys() == {"scope", "pages", "prior_attempts"},
            "Incomplete workflow run inventory")
    scope = inventory["scope"]
    require(isinstance(scope, dict) and positive_int(scope.get("per_page")) and scope["per_page"] <= 100,
            "Invalid run inventory scope or page size")
    page_size = scope["per_page"]
    require(scope == run_inventory_scope(workflow, source, tree, captured, page_size),
            "Run inventory scope differs from the exact bounded query or adds a filter")
    captured_at = utc_timestamp(captured, "inventory capture")
    pages = inventory["pages"]
    require(isinstance(pages, list) and pages, "Missing workflow run inventory pages")
    runs = {}
    run_numbers = set()
    total = None
    for index, page in enumerate(pages, 1):
        require(isinstance(page, dict) and page.keys() == {"page", "total_count", "workflow_runs"}
                and positive_int(page["page"]) and page["page"] == index and positive_int(page["total_count"])
                and isinstance(page["workflow_runs"], list), "Invalid or out-of-order run inventory page")
        if total is None:
            total = page["total_count"]
            require(total < FILTERED_RUN_LIMIT, "Run inventory reached GitHub's filtered search cap")
            require(len(pages) == (total + page_size - 1) // page_size, "Incomplete or extra run inventory pages")
        require(page["total_count"] == total and len(page["workflow_runs"]) == min(page_size, total - len(runs)),
                "Run inventory page count changed or a page was truncated")
        for run in page["workflow_runs"]:
            require(isinstance(run, dict) and positive_int(run.get("run_number")), "Missing workflow run number")
            verify_run(run, run.get("id"), run.get("run_attempt"), workflow, source, tree, RUN_CONCLUSIONS)
            run_times(run, captured_at)
            require(run["id"] not in runs and run["run_number"] not in run_numbers,
                    "Duplicate run ID or number in the inventory")
            runs[run["id"]] = run
            run_numbers.add(run["run_number"])
    require(len(runs) == total, "Run inventory count does not match the captured total")
    ordered = sorted(runs.values(), key=lambda run: run["run_number"])
    created_times = [utc_timestamp(run["created_at"], "run created_at") for run in ordered]
    require(created_times == sorted(created_times), "Workflow run numbers disagree with creation order")
    return runs


def verify_lane_inventory(inventory, history, latest, pin, workflow, source, tree, captured, seen_runs, seen_jobs):
    verify_run(latest, pin.run, pin.attempt, workflow, source, tree, {"success"})
    runs = inventory_runs(inventory, workflow, source, tree, captured)
    if workflow == FOCUSED_PATH:
        require(len(runs) == 1, "Focused prerequisite requires exactly one eligible focused run")
    require(not seen_runs.intersection(runs), "A workflow run occurs in both CI lanes")
    seen_runs.update(runs)
    require(max(runs.values(), key=lambda run: run["run_number"])["id"] == pin.run,
            "Selected evidence is missing or superseded by a later same-source workflow run")
    verify_same_run_state(latest, runs[pin.run])
    prior = inventory["prior_attempts"]
    require(isinstance(prior, list), "Invalid prior run attempt inventories")
    histories = {pin.run: history}
    for entry in prior:
        require(isinstance(entry, dict) and entry.keys() == {"run_id", "attempts"} and positive_int(entry["run_id"])
                and entry["run_id"] in runs and entry["run_id"] not in histories,
                "Missing, foreign, or duplicate prior run attempt history")
        histories[entry["run_id"]] = entry["attempts"]
    require(histories.keys() == runs.keys(), "A prior same-source run is missing its complete attempt history")
    captured_at = utc_timestamp(captured, "inventory capture")
    attempts = {run_id: verify_attempt_history(histories[run_id], run, source, tree, workflow, captured_at, seen_jobs)
                for run_id, run in runs.items()}
    return attempts[pin.run]


def same_json(observed, expected):
    # Compare JSON values without Python treating booleans, floats and integers as equal.
    return json.dumps(observed, sort_keys=True, allow_nan=False) == json.dumps(expected, sort_keys=True, allow_nan=False)


def verify_focused_artifact_inventory(focused, inventory):
    url = f"https://api.github.com/repos/{REPO}/actions/runs/{focused.pin.run}/artifacts"
    require(isinstance(inventory, dict) and inventory.keys() == {"url", "per_page", "total_count", "artifacts"}
            and inventory["url"] == url and type(inventory["per_page"]) is int and inventory["per_page"] == 100,
            "Expected the unfiltered artifact inventory for the pinned focused run")
    require(type(inventory["total_count"]) is int and isinstance(inventory["artifacts"], list)
            and inventory["total_count"] == len(inventory["artifacts"]) == 1,
            "Focused prerequisite requires exactly one artifact in the complete focused run inventory")
    require(same_json(inventory["artifacts"][0], focused.artifact),
            "The sole focused artifact record differs from the pinned artifact metadata")


def verify_origin_attempt(evidence, attempts, captured_at):
    run, jobs = attempts[evidence.pin.attempt - 1]
    verify_same_run_state(evidence.run, run)
    require(same_json(jobs.get(evidence.pin.job), evidence.job),
            f"Originating artifact job {evidence.pin.job} differs from its attempt ledger")
    started = utc_timestamp(evidence.job.get("started_at"), "artifact job started_at")
    completed = utc_timestamp(evidence.job.get("completed_at"), "artifact job completed_at")
    created = utc_timestamp(evidence.artifact.get("created_at"), "artifact created_at")
    updated = utc_timestamp(evidence.artifact.get("updated_at"), "artifact updated_at")
    require(utc_timestamp(run.get("run_started_at"), "originating run_started_at") <= started <= created <= completed
            and created <= updated <= captured_at,
            "Artifact timestamps are outside the owning job or inventory capture")


def verify_candidate_evidence(source, tree, *, focused, full, debug, latest_focused, latest_full, attempt_history,
                              run_inventory, focused_artifact_inventory, effective_jobs,
                              prerequisite_job_id, effective_debug_job_id,
                              prerequisite_log, effective_debug_upload_log):
    """Verify supplied run continuity and archive bytes without authenticating observations."""
    require(sha(source) and sha(tree), "Candidate source and tree must be full Git SHAs")
    require(all(positive_int(pin.attempt) for pin in (focused.pin, full.pin, debug.pin))
            and focused.pin.run != full.pin.run == debug.pin.run and debug.pin.attempt <= full.pin.attempt,
            "Focused, full and original debug runs are unrelated")
    require(isinstance(attempt_history, dict) and attempt_history.keys() == {"focused", "full"},
            "Missing the focused and full attempt histories")
    require(isinstance(run_inventory, dict) and run_inventory.keys() == {"captured_at", "focused", "full"},
            "Missing the complete focused and full workflow run inventories")
    captured = run_inventory["captured_at"]
    captured_at = utc_timestamp(captured, "inventory capture")
    seen_runs, seen_jobs = set(), set()
    focused_attempts = verify_lane_inventory(run_inventory["focused"], attempt_history["focused"], latest_focused,
                                              focused.pin, FOCUSED_PATH, source, tree, captured, seen_runs, seen_jobs)
    verify_focused_artifact_inventory(focused, focused_artifact_inventory)
    full_attempts = verify_lane_inventory(run_inventory["full"], attempt_history["full"], latest_full, full.pin,
                                          FULL_PATH, source, tree, captured, seen_runs, seen_jobs)
    jobs = effective_jobs.get("jobs", [])
    require(positive_int(effective_jobs.get("total_count")) and effective_jobs["total_count"] == len(jobs),
            "Incomplete latest full attempt job list")
    effective = {}
    for name, job_id, steps in ((FULL_JOB, full.pin.job, FULL_STEPS),
                                (PREREQUISITE_JOB, prerequisite_job_id, {PREREQUISITE_STEP}),
                                (DEBUG_JOB, effective_debug_job_id, DEBUG_STEPS)):
        matching = [job for job in jobs if job.get("name") == name]
        require(len(matching) == 1 and positive_int(job_id), f"Missing unique effective {name} job")
        verify_job(matching[0], full.pin.run, full.pin.attempt, job_id, name, source, steps)
        effective[name] = matching[0]
    check_focused_prerequisite(effective[PREREQUISITE_JOB], prerequisite_log, focused, source, tree,
                               full_attempts[-1][1].values())
    verify_upload_log(effective[DEBUG_JOB], effective_debug_upload_log, UPLOAD, "novaos-wave-b-debug-upgrade-evidence",
                      debug.pin, len(debug.archive))
    result = {
        "focused": verify_lane(focused, source, tree, workflow=FOCUSED_PATH, job=FOCUSED_JOB,
                               steps=DEVELOPMENT_STEPS, artifact="novaos2-api37-evidence",
                               upload=UPLOAD, conclusions={"success"}, reports=focused_reports),
        "full": verify_lane(full, source, tree, workflow=FULL_PATH, job=FULL_JOB,
                            steps=FULL_STEPS, artifact="novaos-wave-b-full-security-evidence",
                            upload=FULL_UPLOAD, conclusions={"success"}, reports=full_reports),
        "debug": verify_lane(debug, source, tree, workflow=FULL_PATH, job=DEBUG_JOB,
                             steps=DEBUG_STEPS, artifact="novaos-wave-b-debug-upgrade-evidence",
                             upload=UPLOAD, conclusions={"success"}, reports=debug_reports),
    }
    ledger_jobs = full_attempts[-1][1]
    require(len(jobs) == len(ledger_jobs) and len({job.get("id") for job in jobs}) == len(jobs)
            and all(positive_int(job.get("id")) and same_json(job, ledger_jobs.get(job["id"])) for job in jobs),
            "Effective full jobs differ from the latest attempt ledger")
    for evidence, attempts in ((focused, focused_attempts), (full, full_attempts), (debug, full_attempts)):
        verify_origin_attempt(evidence, attempts, captured_at)
    return result
