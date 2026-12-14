#!/usr/bin/env python3
"""Collect populated debug upgrade receipts on the selected disposable API 37 emulator."""

import argparse
from hashlib import file_digest, sha256
from io import BytesIO
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from novaos_build97_gate import CERTIFICATE
from novaos_build100_upgrade_receipts import (
    BUILD101_WORKSPACE, BUILD102_WORKSPACE, BUILD103_WORKSPACE, BUILD104_WORKSPACE, BUILD105_WORKSPACE, DEBUG_PACKAGE, PHASES, WHATS_UP_WORKSPACE, apk_digests, upgrade_phases,
    verify_debug_upgrade_receipts, verify_transcript,
)


TEST_PACKAGE = DEBUG_PACKAGE + ".test"
RUNNER = TEST_PACKAGE + "/androidx.test.runner.AndroidJUnitRunner"
BASE_PATH = re.compile(r"package:(/data/app/[A-Za-z0-9_./=~+-]+/base\.apk)")


def adb_text(adb, *arguments):
    return subprocess.check_output([*adb, *arguments], timeout=30).decode("utf-8").strip()


def disposable_adb():
    serial = adb_text(("adb",), "get-serialno")
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Expected a selected Android emulator")
    adb = ("adb", "-s", serial)
    if (adb_text(adb, "shell", "getprop", "ro.kernel.qemu") != "1"
            or adb_text(adb, "shell", "getprop", "ro.build.version.sdk") != "37"
            or adb_text(adb, "shell", "getenforce") != "Enforcing"):
        raise ValueError("Expected an enforcing disposable Android 17 emulator")
    return adb


def installed_digest(adb, package):
    lines = adb_text(adb, "shell", "cmd", "package", "path", "--user", "0", package).splitlines()
    match = BASE_PATH.fullmatch(lines[0]) if len(lines) == 1 else None
    if match is None or any(part in {"", ".", ".."} for part in match[1][1:].split("/")):
        raise ValueError(f"Expected one installed base APK for {package}")
    with tempfile.TemporaryFile() as installed:
        subprocess.run([*adb, "exec-out", "cat", match[1]], stdout=installed, timeout=90, check=True)
        if not installed.tell():
            raise ValueError(f"Empty installed APK read for {package}")
        installed.seek(0)
        return file_digest(installed, "sha256").hexdigest()


def observe_installed(adb, version, app_digest, test_digest):
    package_info = adb_text(adb, "shell", "dumpsys", "package", DEBUG_PACKAGE)
    versions = re.findall(r"(?m)^\s*versionCode=(\d+)(?:\s|$)", package_info)
    if versions != [str(version)]:
        raise ValueError(f"Unexpected installed app version for debug upgrade phase {version}")
    observed_app = installed_digest(adb, DEBUG_PACKAGE)
    observed_test = installed_digest(adb, TEST_PACKAGE)
    if (observed_app, observed_test) != (app_digest, test_digest):
        raise ValueError("Installed app or instrumentation APK differs from the prepared bytes")
    return observed_app, observed_test


def prepared_inputs(reports, workspace=WHATS_UP_WORKSPACE):
    digests = apk_digests((reports / "apks.sha256").read_text(encoding="utf-8"), workspace=workspace)
    signers = (reports / "debug-signers.txt").read_text(encoding="utf-8").splitlines()
    if (len(signers) != 3 or len(set(signers)) != 1 or not re.fullmatch(r"[0-9a-f]{64}", signers[0])
            or signers[0] == CERTIFICATE):
        raise ValueError("Expected three matching non-production signer observations")
    return digests, signers[0]


def record_phase(phase, reports, records, workspace=WHATS_UP_WORKSPACE):
    role, version, test_class, method = upgrade_phases(workspace)[phase]
    digests, signer = prepared_inputs(reports, workspace)
    adb = disposable_adb()
    app_digest, test_digest = observe_installed(adb, version, digests[role], digests["test"])
    instrument = [*adb, "shell", "am", "instrument", "--user", "0", "-w", "-r",
                  "-e", "build100InstalledApkWitness", "true"]
    if phase.startswith("hidden-"):
        instrument.extend(("-e", "phase", phase.removeprefix("hidden-")))
    instrument.extend(("-e", "class", f"{test_class}#{method}", RUNNER))
    transcript_path = reports / f"{phase}.txt"
    with transcript_path.open("xb") as transcript:
        result = subprocess.run(instrument, stdout=transcript, timeout=420, check=False)
    raw = transcript_path.read_bytes()
    result.check_returncode()
    marker = f"{phase}:{role}:{version}:{app_digest}:{test_digest}"
    verify_transcript(raw.decode("utf-8"), phase, test_class, method, marker)
    observe_installed(adb, version, app_digest, test_digest)

    record = {
        "phase": phase,
        "installed_role": role,
        "installed_package": DEBUG_PACKAGE,
        "installed_version_code": version,
        "installed_apk_sha256": app_digest,
        "installed_test_package": TEST_PACKAGE,
        "installed_test_apk_sha256": test_digest,
        "signer_sha256": signer,
        "instrumentation_class": test_class,
        "instrumentation_method": method,
        "transcript_sha256": sha256(raw).hexdigest(),
    }
    with (records / f"{phase}.json").open("x", encoding="utf-8") as output:
        json.dump(record, output, sort_keys=True)


def assemble(reports, records, source, tree, workspace=WHATS_UP_WORKSPACE):
    # This is after the runner's rejected downgrade check. Confirm the same APKs survived it.
    downgrade = (reports / "downgrade.txt").read_bytes()
    if b"INSTALL_FAILED_VERSION_DOWNGRADE" not in downgrade:
        raise ValueError("Missing Android downgrade rejection")
    profile = upgrade_phases(workspace)
    candidate_code = profile["hidden-verify"][1]
    digests, signer = prepared_inputs(reports, workspace)
    app, instrumentation = observe_installed(disposable_adb(), candidate_code, digests["candidate"], digests["test"])
    phases = [json.loads((records / f"{phase}.json").read_bytes()) for phase in profile]
    manifest = json.dumps({"schema": 1, "source": source, "tree": tree, "phases": phases}, sort_keys=True)
    check = BytesIO()
    with ZipFile(check, "w") as archive:
        for name in ("apks.sha256", "debug-signers.txt", *(f"{phase}.txt" for phase in profile)):
            archive.writestr(name, (reports / name).read_bytes())
        archive.writestr("phase-receipts.json", manifest)
    with ZipFile(check) as archive:
        verify_debug_upgrade_receipts(archive, source=source, tree=tree, workspace=workspace)
    if workspace in {BUILD101_WORKSPACE, BUILD102_WORKSPACE, BUILD103_WORKSPACE, BUILD104_WORKSPACE, BUILD105_WORKSPACE}:
        with (reports / "after-downgrade.json").open("x") as output:
            json.dump({"version_code": candidate_code, "app_sha256": app, "instrumentation_sha256": instrumentation,
                       "signer_sha256": signer, "downgrade_sha256": sha256(downgrade).hexdigest()}, output, sort_keys=True)
    target = reports / "phase-receipts.json"
    if target.exists():
        raise ValueError("Unexpected existing phase receipt")
    with tempfile.TemporaryDirectory(dir=reports, prefix=".phase-receipts-") as pending:
        temporary = Path(pending) / target.name
        temporary.write_text(manifest, encoding="utf-8")
        os.replace(temporary, target)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reports", type=Path)
    parser.add_argument("records", type=Path)
    parser.add_argument("--workspace", choices=(WHATS_UP_WORKSPACE, BUILD101_WORKSPACE, BUILD102_WORKSPACE, BUILD103_WORKSPACE, BUILD104_WORKSPACE, BUILD105_WORKSPACE), default=WHATS_UP_WORKSPACE)
    subcommands = parser.add_subparsers(dest="command", required=True)
    run = subcommands.add_parser("phase")
    run.add_argument("name", choices=PHASES)
    combine = subcommands.add_parser("assemble")
    combine.add_argument("source")
    combine.add_argument("tree")
    args = parser.parse_args()
    try:
        if args.command == "phase":
            record_phase(args.name, args.reports, args.records, args.workspace)
        else:
            assemble(args.reports, args.records, args.source, args.tree, args.workspace)
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        parser.exit(1, f"Populated debug receipt rejected: {error}\n")


if __name__ == "__main__":
    main()
