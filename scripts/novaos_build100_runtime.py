"""Replay the protected archive checks for the exact Wave B runtime receipts.

This is the archive-side check. The same frozen hosted run must also pass the
complete CI verifier while its test APK bytes are still available to that job.
The archive does not contain either APK. This module never builds or signs one.
"""

import argparse
import hashlib
from io import BytesIO
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import BadZipFile, ZipFile

from novaos_build97_gate import report_from, require
from novaos_build99_rehearsal import verify_integrated_tor
from novaos_build100_intake import commit_tree, is_sha
from verify_android17_media_environment import validate as validate_media
from verify_release1711_gate import restart_cases


def archived_json(archive, name):
    return json.loads(report_from(archive, name))


def expect_text(archive, name, value):
    require(report_from(archive, name).strip() == value, f"Wrong raw witness {name}")


def passed_one(archive, name, *, require_raw_code=False):
    transcript = report_from(archive, name)
    require(len(re.findall(r"(?m)^OK \(1 test\)\s*$", transcript)) == 1
            and (not require_raw_code or "INSTRUMENTATION_CODE: -1" in transcript)
            and not re.search(r"(?m)^INSTRUMENTATION_STATUS_CODE: -[1-4]\s*$|^FAILURES!!!", transcript),
            f"Missing or failed raw device case {name}")


def verify_device_reports(archive, report, source):
    for phase in ("before", "after"):
        validate_media(archived_json(archive, f"full99/media-{phase}.json"), source)

    routes = "hidden-space/routes"
    expect_text(archive, routes + "/source-sha.txt", source)
    debug_apk = report["debug_apk_sha256"]
    require(is_sha(debug_apk, 64), "Missing exact test APK digest")
    expect_text(archive, routes + "/apk-sha256.txt",
                debug_apk + "  app/build/outputs/apk/debug/app-debug.apk")
    for route in ("vpn", "tor"):
        name = routes + f"/{route}-packet-result.txt"
        require(report_from(archive, name).startswith("PASS:"), f"Missing actual {route} routing witness")

    expect_text(archive, "evidence179/source-sha.txt", source)
    owned = archived_json(archive, "evidence179/route-proof.json")
    require(owned["source_sha"] == source and owned["decision"] == "PASS"
            and owned["original_exit_status"] == 0 and owned["android_cases"] == report["owned_route_cases"],
            "Missing exact Evidence Locker route execution")

    launcher_path = "home2-evidence/launcher-process-70"
    launcher = dict(line.split("=", 1) for line in report_from(archive, launcher_path + "/receipt.txt").splitlines())
    require(launcher["source"] == source and launcher["api"] == "37" and launcher["result"] == "PASS"
            and launcher["old_pid"].isdigit() and launcher["new_pid"].isdigit()
            and launcher["old_pid"] != launcher["new_pid"], "Missing two-process launcher witness")
    for phase in ("seed", "verify"):
        passed_one(archive, launcher_path + f"/{phase}.txt", require_raw_code=True)

    backup = "home2-evidence/backup-restart62/"
    names = [name for name in archive.namelist() if name.endswith(backup + "receipt.json")]
    require(len(names) == 1, "Missing or duplicate raw backup restart receipt")
    prefix = names[0].removesuffix("receipt.json")
    files = {name.removeprefix(prefix): archive.read(name) for name in archive.namelist()
             if name.startswith(prefix) and not name.endswith("/")}
    require(restart_cases(files, source) == 8, "Missing all eight raw backup restart boundaries")

    for phase in ("process-seed", "process-verify", "camera-process-seed", "camera-process-verify"):
        passed_one(archive, f"acceptance-diagnostics/hidden-browser-preflight/{phase}.txt")


def verify_archived_runtime(data, source, tree, archive_sha256):
    require(is_sha(source) and is_sha(tree) and is_sha(archive_sha256, 64)
            and hashlib.sha256(data).hexdigest() == archive_sha256,
            "Raw runtime inputs do not match the exact full archive pin")
    require(commit_tree(Path.cwd(), source) == tree, "Raw runtime source tree differs")
    with ZipFile(BytesIO(data)) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate members in full runtime archive")
        report = archived_json(archive, "full99/receipt.json")
        expected = {"source_sha": source, "source_tree": tree, "version_code": 100, "version_name": "2.1.0",
                    "api_level": 37, "decision": "PASS", "debug_apk_version_code": 71,
                    "debug_apk_version_name": "1.7.38.7-TEST-ONLY"}
        require(all(report.get(key) == value for key, value in expected.items()),
                "Full raw runtime receipt does not match the frozen Build 100 tree")
        for name, value in (("source-sha", source), ("source-tree", tree),
                            ("sdk", "37"), ("runtime-exit-status", "0")):
            expect_text(archive, f"full99/{name}.txt", value)
        # Use the actual Build 99 protected verifier unchanged. Its repository
        # reads consume the verified candidate's tracked provenance from Git.
        verify_integrated_tor(archive, report, source)
        verify_device_reports(archive, report, source)
    return {"source": source, "tree": tree, "archive_sha256": archive_sha256, "raw_runtime": "PASS"}


def verify_runtime_evidence(repository, data, source, tree, archive_sha256):
    """Run the protected verifier in the specified repository without process-global chdir."""
    result = subprocess.run(
        [sys.executable, "-B", str(Path(__file__).resolve()), source, tree, archive_sha256],
        cwd=Path(repository).resolve(), input=data, capture_output=True,
        env={"PATH": os.environ.get("PATH", os.defpath), "GIT_NO_REPLACE_OBJECTS": "1",
             "GIT_NO_LAZY_FETCH": "1", "GIT_ALLOW_PROTOCOL": "", "GIT_TERMINAL_PROMPT": "0",
             "PYTHONNOUSERSITE": "1"},
    )
    require(result.returncode == 0, result.stderr.decode(errors="replace").strip() or "Raw runtime check failed")
    proof = json.loads(result.stdout)
    require(proof == {"source": source, "tree": tree, "archive_sha256": archive_sha256, "raw_runtime": "PASS"},
            "Raw runtime verifier returned a different identity")
    return proof


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source")
    parser.add_argument("tree")
    parser.add_argument("archive_sha256")
    args = parser.parse_args()
    try:
        print(json.dumps(verify_archived_runtime(sys.stdin.buffer.read(), args.source, args.tree, args.archive_sha256)))
    except (ValueError, KeyError, OSError, BadZipFile, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Raw runtime verification failed: {error}\n")


if __name__ == "__main__":
    main()
