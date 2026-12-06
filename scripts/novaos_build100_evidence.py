"""Offline review of the Build 100 CI evidence. Nothing here grants release authority.

Supply the actual GitHub run, attempt, job and artifact records and the original
upload-step logs fetched for those jobs. Also supply the latest full run and its
complete effective attempt job list. This module does not authenticate inputs or
fetch GitHub data. The current paths and receipt formats describe the provisional
Wave B workflows. Review their exact final-candidate definitions before reuse.
"""

from dataclasses import dataclass
from datetime import datetime
from hashlib import sha256
from io import BytesIO
import json
import re
from xml.etree import ElementTree as ET
from zipfile import ZipFile

from novaos_build97_gate import REPO, report_from, require
from novaos_build99_rehearsal import DEVELOPMENT_STEPS, FULL_STEPS, sha
from verify_novaos99_full_evidence import (
    BACKUP_CASES, GUARDIAN_REPORTS, LAUNCHER_CASES, PACKAGE, REFUSALS,
    TOR_CLASS, TOR_CONTROL_CASES, TOR_ORIGINS, VPN_CLASSES, discovered_cases,
)


BRANCH = "feature/novaos2-wave-b"
VERSION = "2.1.0"
CODE = 100
BASELINE = "d71feefd11e0d0472bb852b8b1541700c67df03c"
DEBUG_PACKAGE = PACKAGE + ".hiddenprototype"
FOCUSED_PATH = ".github/workflows/novaos2-api37.yml"
FULL_PATH = ".github/workflows/novaos99-full.yml"
FOCUSED_JOB = "verify"
FULL_JOB = "Full Android 17 security"
PREREQUISITE_JOB = "Exact-source Wave B focused prerequisite"
PREREQUISITE_STEP = "Require the exact focused Android 17 run"
DEBUG_JOB = "Populated Build 99 to 100 debug upgrade"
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


def verify_run(run, run_id, attempt, workflow, source, tree, conclusions):
    require(run.get("id") == run_id and run.get("run_attempt") == attempt
            and run.get("head_sha") == source and run.get("head_commit", {}).get("tree_id") == tree
            and run.get("head_branch") == BRANCH and run.get("event") == "push"
            and run.get("head_repository", {}).get("full_name") == REPO
            and run.get("path", "").split("@", 1)[0] == workflow
            and run.get("status") == "completed" and run.get("conclusion") in conclusions,
            f"Wrong source, workflow or conclusion for run {run_id} attempt {attempt}")


def verify_job(job, run_id, attempt, job_id, name, source, steps):
    require(job.get("run_id") == run_id and job.get("run_attempt") == attempt and job.get("id") == job_id
            and job.get("head_sha") == source and job.get("head_branch") == BRANCH and job.get("name") == name
            and job.get("status") == "completed" and job.get("conclusion") == "success",
            f"Missing successful {name} job {job_id} on attempt {attempt}")
    for step_name in sorted(steps):
        matched = [step for step in job["steps"] if step.get("name") == step_name]
        require(len(matched) == 1 and matched[0].get("status") == "completed"
                and matched[0].get("conclusion") == "success", f"Missing successful {name} step {step_name}")


def step_output(job, name, log):
    step = next(step for step in job["steps"] if step["name"] == name)
    start = datetime.fromisoformat(step["started_at"])
    end = datetime.fromisoformat(step["completed_at"])
    # GitHub's job metadata records UTC seconds, and the log has fractional seconds.
    return [message for stamp, message in re.findall(r"(?m)(?:^|\t)(\d{4}-\d\d-\d\dT[\d:.]+Z) ([^\r\n]+)", log)
            if start <= datetime.fromisoformat(stamp).replace(microsecond=0) <= end]


def verify_upload_log(job, log, upload_step, name, pin, size):
    prefixes = ("SHA256 digest of uploaded artifact zip is ", "Artifact download URL: ",
                f"Artifact {name} has been successfully uploaded!")
    witness = [message for message in step_output(job, upload_step, log) if message.startswith(prefixes)]
    require(witness == [
        f"SHA256 digest of uploaded artifact zip is {pin.sha256}",
        f"Artifact {name} has been successfully uploaded! Final size is {size} bytes. Artifact ID is {pin.artifact}",
        f"Artifact download URL: https://github.com/{REPO}/actions/runs/{pin.run}/artifacts/{pin.artifact}",
    ], f"Missing job upload witness for {name} artifact {pin.artifact} in job {job['id']}")


def verify_upload(evidence, name, upload_step):
    pin = evidence.pin
    metadata = evidence.artifact
    workflow_run = metadata.get("workflow_run", {})
    size = len(evidence.archive)
    require(metadata.get("id") == pin.artifact and metadata.get("name") == name
            and metadata.get("expired") is False and metadata.get("digest") == "sha256:" + pin.sha256
            and metadata.get("size_in_bytes") == size
            and workflow_run.get("id") == pin.run and workflow_run.get("head_sha") == evidence.job["head_sha"]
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


def debug_reports(archive, source, tree):
    receipt = key_values(report_from(archive, "receipt.txt"))
    require(receipt == {"source": source, "tree": tree, "baseline_source": BASELINE,
                        "transport": "disposable-debug-package-replacement", "api": "37", "result": "PASS"},
            "Wrong populated debug upgrade source, baseline or result")
    verify_api(archive, "android17-sdk.json")
    check_badging(archive, "baseline-badging.txt", 99, "2.0.0")
    check_badging(archive, "candidate-badging.txt", CODE, VERSION)
    signers = report_from(archive, "debug-signers.txt").splitlines()
    require(len(signers) == 3 and len(set(signers)) == 1 and sha(signers[0], 64), "Debug APK signers differ")
    for phase in ("hidden-seed", "launcher-seed", "hidden-verify", "hidden-restart", "launcher-restart"):
        require(instrumentation(report_from(archive, phase + ".txt"), 1) == 1, f"Failed debug upgrade {phase}")
    installed = report_from(archive, "installed-version.txt")
    require(re.search(r"(?m)^\s*versionCode=100\b", installed) and re.search(r"(?m)^\s*versionName=2\.1\.0\s*$", installed)
            and "INSTALL_FAILED_VERSION_DOWNGRADE" in report_from(archive, "downgrade.txt"),
            "Missing Build 100 installation or downgrade refusal")
    return {"baseline_code": 99, "candidate_code": CODE, "debug_only": True}


def check_focused_prerequisite(job, log, pin, source, tree):
    output = "\n".join(step_output(job, PREREQUISITE_STEP, log))
    receipts = [json.loads(record) for record in re.findall(r'(?ms)^\{\n  "source":.*?^\}$', output)]
    expected = {"source": source, "tree": tree, "run": pin.run, "attempt": pin.attempt, "artifact": pin.artifact,
                "digest": "sha256:" + pin.sha256, "decision": "PASS"}
    require(receipts == [expected] and all(positive_int(receipts[0][key]) for key in ("run", "attempt", "artifact")),
            "Effective full prerequisite did not consume the pinned focused evidence")


def verify_candidate_evidence(source, tree, *, focused, full, debug, latest_full, effective_jobs,
                              prerequisite_job_id, effective_debug_job_id, prerequisite_log, effective_debug_upload_log):
    """Verify pinned artifacts and the effective latest full attempt for one exact source tree."""
    require(sha(source) and sha(tree), "Candidate source and tree must be full Git SHAs")
    require(focused.pin.run != full.pin.run == debug.pin.run and debug.pin.attempt <= full.pin.attempt,
            "Focused, full and original debug runs are unrelated")
    verify_run(latest_full, full.pin.run, full.pin.attempt, FULL_PATH, source, tree, {"success"})
    jobs = effective_jobs.get("jobs", [])
    require(effective_jobs.get("total_count") == len(jobs), "Incomplete latest full attempt job list")
    effective = {}
    for name, job_id, steps in ((FULL_JOB, full.pin.job, FULL_STEPS),
                                (PREREQUISITE_JOB, prerequisite_job_id, {PREREQUISITE_STEP}),
                                (DEBUG_JOB, effective_debug_job_id, DEBUG_STEPS)):
        matching = [job for job in jobs if job.get("name") == name]
        require(len(matching) == 1 and positive_int(job_id), f"Missing unique effective {name} job")
        verify_job(matching[0], full.pin.run, full.pin.attempt, job_id, name, source, steps)
        effective[name] = matching[0]
    check_focused_prerequisite(effective[PREREQUISITE_JOB], prerequisite_log, focused.pin, source, tree)
    verify_upload_log(effective[DEBUG_JOB], effective_debug_upload_log, UPLOAD, "novaos-wave-b-debug-upgrade-evidence",
                      debug.pin, len(debug.archive))
    return {
        "focused": verify_lane(focused, source, tree, workflow=FOCUSED_PATH, job=FOCUSED_JOB,
                               steps=DEVELOPMENT_STEPS, artifact="novaos2-api37-evidence",
                               upload=UPLOAD, conclusions={"success"}, reports=focused_reports),
        "full": verify_lane(full, source, tree, workflow=FULL_PATH, job=FULL_JOB,
                            steps=FULL_STEPS, artifact="novaos-wave-b-full-security-evidence",
                            upload=FULL_UPLOAD, conclusions={"success"}, reports=full_reports),
        "debug": verify_lane(debug, source, tree, workflow=FULL_PATH, job=DEBUG_JOB,
                             steps=DEBUG_STEPS, artifact="novaos-wave-b-debug-upgrade-evidence",
                             upload=UPLOAD, conclusions={"success", "failure"}, reports=debug_reports),
    }
