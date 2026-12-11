"""Verify and retain the Build 102 Android captures and their source receipt."""

import json
import shutil
import subprocess
import sys
from hashlib import file_digest, sha256
from pathlib import Path
from struct import unpack
from xml.etree import ElementTree as ET

PACKAGE = "uk.co.traynor.privategallery.launcher"
LAUNCHER_TEST = f"{PACKAGE}.NovaOsBuild102PreviewTest"
EXPECTED_TESTS = {
    f"{LAUNCHER_TEST}#capturesCoverHomeEditorAndWidgetStudio",
    f"{LAUNCHER_TEST}#capturesControlCentreAndSystems",
    f"{LAUNCHER_TEST}#capturesDrivingMode",
    f"{LAUNCHER_TEST}#capturesInnerHomeAndDesktop",
    f"{LAUNCHER_TEST}#capturesAskNova",
    f"{PACKAGE}.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays",
}
CAPTURES = {
    "cover-home": 398,
    "edit-home": 398,
    "widget-studio": 398,
    "control-centre": 398,
    "novaos-systems": 398,
    "driving-mode": 398,
    "inner-home": 790,
    "desktop-mode": 790,
    "ask-nova": 398,
    "cover-conversations": 398,
    "cover-overview": 398,
    "cover-thread": 398,
    "cover-hidden": 398,
    "cover-revealed": 398,
    "inner-dark": 790,
}
ANDROID_OUTPUT = Path("app/build/outputs")
PNG_HEADER = b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR"


def collect(output: Path, apk: Path) -> None:
    reports = sorted((ANDROID_OUTPUT / "androidTest-results/connected/debug").rglob("TEST-*.xml"))
    cases = [case for report in reports for case in ET.parse(report).iter("testcase")]
    observed = [f"{case.attrib['classname']}#{case.attrib['name']}" for case in cases]
    if (len(observed) != len(EXPECTED_TESTS) or set(observed) != EXPECTED_TESTS
            or any(case.find(tag) is not None for case in cases for tag in ("failure", "error", "skipped"))):
        raise ValueError(f"Expected every focused Android preview test to pass, found {observed!r}")

    additional = ANDROID_OUTPUT / "connected_android_test_additional_output"
    captures = {}
    for name, width in CAPTURES.items():
        filename = f"{name}.png"
        paths = list(additional.rglob(filename))
        if len(paths) != 1:
            raise ValueError(f"Expected one Android capture for {filename}, found {len(paths)}")
        data = paths[0].read_bytes()
        if (len(data) < 8192 or not data.startswith(PNG_HEADER)
                or unpack(">II", data[16:24]) != (width, 880)):
            raise ValueError(f"Invalid or incomplete {width}x880 Android capture for {filename}")
        captures[filename] = (paths[0], sha256(data).hexdigest())
    if len({digest for _, digest in captures.values()}) != len(captures):
        raise ValueError("Repeated capture in Android preview set")

    source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"], text=True).splitlines()
    with apk.open("rb") as stream:
        apk_sha256 = file_digest(stream, "sha256").hexdigest()
    for index, report in enumerate(reports, start=1):
        shutil.copyfile(report, output / f"android-{index}.xml")
    for name, (path, _) in captures.items():
        shutil.copyfile(path, output / name)
    receipt = {
        "schema": 1,
        "purpose": "fictional Android preview",
        "source": source,
        "tree": tree,
        "debug_apk_sha256": apk_sha256,
        "result": "PASS",
        "screenshots": {name: digest for name, (_, digest) in captures.items()},
    }
    (output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")


if __name__ == "__main__":
    collect(Path(sys.argv[1]), Path(sys.argv[2]))
