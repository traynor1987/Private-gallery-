"""Verify the offline contract for final Build 100 populated debug evidence.

The reviewed producer must hash the installed app and test base APKs for each
phase. The instrumented test emits a matching status marker after its data
assertions. The phase manifest also hashes the whole raw Android transcript.
An authenticated artifact/archive check must precede this parser. The older
engineering archives lack the phase markers and cannot satisfy this contract.
Protected rehearsal, production signing and public updater evidence require
their own authenticated producers and are outside this offline debug check.
"""

from hashlib import sha256
import json
import re

from novaos_build97_gate import CERTIFICATE, report_from, require


PACKAGE = "uk.co.traynor.privategallery"
DEBUG_PACKAGE = PACKAGE + ".hiddenprototype"
HIDDEN = PACKAGE + ".core.hidden.HiddenUpgrade94Test"
LAUNCHER = PACKAGE + ".launcher.LauncherProcess70Test"
HIDDEN_METHOD = "encryptedRecordsSurviveReplacement"
APK_SUFFIXES = {
    "baseline": "baseline/app/build/outputs/apk/debug/app-debug.apk",
    "candidate": "candidate/app/build/outputs/apk/debug/app-debug.apk",
    "test": "baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
}
PHASES = {
    "hidden-seed": ("baseline", 99, HIDDEN, HIDDEN_METHOD),
    "launcher-seed": ("baseline", 99, LAUNCHER, "seedConfiguredLauncher"),
    "hidden-verify": ("candidate", 100, HIDDEN, HIDDEN_METHOD),
    "hidden-restart": ("candidate", 100, HIDDEN, HIDDEN_METHOD),
    "launcher-restart": ("candidate", 100, LAUNCHER, "verifyConfiguredLauncherAfterProcessDeath"),
}


WAVE_B_WORKSPACE = "wave-b-debug-upgrade"
WHATS_UP_WORKSPACE = "whats-up-debug-upgrade"
BUILD105_WORKSPACE = "build105-debug-upgrade"
BUILD104_WORKSPACE = "build104-debug-upgrade"
BUILD103_WORKSPACE = "build103-debug-upgrade"
BUILD102_WORKSPACE = "build102-debug-upgrade"
BUILD101_WORKSPACE = "build101-debug-upgrade"


def upgrade_phases(workspace):
    require(workspace in {WAVE_B_WORKSPACE, WHATS_UP_WORKSPACE, BUILD101_WORKSPACE, BUILD102_WORKSPACE, BUILD103_WORKSPACE, BUILD104_WORKSPACE, BUILD105_WORKSPACE}, "Unknown populated upgrade scope")
    if workspace in {BUILD101_WORKSPACE, BUILD102_WORKSPACE, BUILD103_WORKSPACE, BUILD104_WORKSPACE, BUILD105_WORKSPACE}:
        offset = {BUILD101_WORKSPACE: 1, BUILD102_WORKSPACE: 2, BUILD103_WORKSPACE: 3, BUILD104_WORKSPACE: 4, BUILD105_WORKSPACE: 5}[workspace]
        return {phase: (role, code + offset, test_class, method) for phase, (role, code, test_class, method) in PHASES.items()}
    return PHASES


def apk_digests(report, *, workspace=WAVE_B_WORKSPACE):
    upgrade_phases(workspace)
    lines = report.splitlines()
    require(len(lines) == len(APK_SUFFIXES), "Expected exactly three debug APK SHA-256 entries")
    roots = set()
    digests = {}
    for (role, suffix), line in zip(APK_SUFFIXES.items(), lines, strict=True):
        entry = re.fullmatch(r"([0-9a-f]{64})  (/[A-Za-z0-9._/-]+)", line)
        require(entry is not None, f"Invalid SHA-256 entry for the {role} debug APK")
        digest, path = entry.groups()
        root, separator, relative = path.rpartition(f"/{workspace}/")
        require(separator and relative == suffix and root.startswith("/")
                and all(part not in {"", ".", ".."} for part in root[1:].split("/")),
                f"Wrong path for the {role} debug APK")
        roots.add(root)
        digests[role] = digest
    require(len(roots) == 1 and len(set(digests.values())) == len(APK_SUFFIXES),
            "Debug APK roles must share a build root and have distinct SHA-256 values")
    return digests


def unique_object(pairs):
    result = dict(pairs)
    require(len(result) == len(pairs), "Duplicate key in populated phase receipts")
    return result


def verify_transcript(report, phase, test_class, method, marker):
    statuses = []
    fields = {}
    lines = report.splitlines()
    for line in lines:
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, _, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            if key in {"class", "test", "upgradePhase"}:
                require(key not in fields, f"Duplicate Android status field for {phase}")
                fields[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE:"):
            statuses.append((line.removeprefix("INSTRUMENTATION_STATUS_CODE:").strip(), fields))
            fields = {}

    identity = {"class": test_class, "test": method}
    summaries = [line.rstrip() for line in lines if re.match(r"^OK \(\d+ tests?\)", line)]
    finished = [line for line in lines if line.startswith("INSTRUMENTATION_CODE:")]
    require(not fields and statuses == [("1", identity), ("2", {"upgradePhase": marker}), ("0", identity)]
            and summaries == ["OK (1 test)"] and finished == ["INSTRUMENTATION_CODE: -1"]
            and report.rstrip().endswith("\nINSTRUMENTATION_CODE: -1")
            and not any(line.startswith(("FAILURES!!!", "INSTRUMENTATION_FAILED", "INSTRUMENTATION_ABORTED"))
                        for line in lines), f"Missing exact Android method, phase marker or pass for {phase}")


def verify_debug_upgrade_receipts(archive, *, source, tree, workspace=WAVE_B_WORKSPACE):
    """Require exact phase, installed APK and method evidence for final admission."""
    require(all(isinstance(value, str) and re.fullmatch(r"[0-9a-f]{40}", value) for value in (source, tree)),
            "Expected exact Git source and tree for populated upgrade")
    phases = upgrade_phases(workspace)
    digests = apk_digests(report_from(archive, "apks.sha256"), workspace=workspace)
    signers = report_from(archive, "debug-signers.txt").splitlines()
    require(len(signers) == len(APK_SUFFIXES) and len(set(signers)) == 1
            and re.fullmatch(r"[0-9a-f]{64}", signers[0]) and signers[0] != CERTIFICATE,
            "Expected the same non-production signer for all three debug APKs")
    signer = signers[0]

    manifest = json.loads(report_from(archive, "phase-receipts.json"), object_pairs_hook=unique_object)
    require(isinstance(manifest, dict) and set(manifest) == {"schema", "source", "tree", "phases"}
            and type(manifest["schema"]) is int and manifest["schema"] == 1
            and manifest["source"] == source and manifest["tree"] == tree
            and isinstance(manifest["phases"], list) and len(manifest["phases"]) == len(phases),
            "Expected all populated phase receipts for the exact debug source and tree")
    for (phase, (role, version, test_class, method)), recorded in zip(phases.items(), manifest["phases"], strict=True):
        transcript = report_from(archive, phase + ".txt")
        expected = {
            "phase": phase,
            "installed_role": role,
            "installed_package": DEBUG_PACKAGE,
            "installed_version_code": version,
            "installed_apk_sha256": digests[role],
            "installed_test_package": DEBUG_PACKAGE + ".test",
            "installed_test_apk_sha256": digests["test"],
            "signer_sha256": signer,
            "instrumentation_class": test_class,
            "instrumentation_method": method,
            "transcript_sha256": sha256(transcript.encode()).hexdigest(),
        }
        require(recorded == expected and type(recorded["installed_version_code"]) is int,
                f"Wrong installed APK, instrumentation or transcript binding for {phase}")
        marker = f"{phase}:{role}:{version}:{digests[role]}:{digests['test']}"
        verify_transcript(transcript, phase, test_class, method, marker)

    return {"apk_sha256": digests, "signer_sha256": signer, "phase_binding": "verified"}
