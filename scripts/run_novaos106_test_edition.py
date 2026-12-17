"""Exercise the exact signed Test Edition APK through its Android launcher."""
import argparse
from pathlib import Path
import re
import subprocess
import time
from xml.etree import ElementTree as ET

PACKAGE = "uk.co.traynor.privategallery.testedition"
DUMP = "/data/local/tmp/novaos-test-edition-views.xml"


def adb(*args, check=True, timeout=120):
    result = subprocess.run(["adb", *args], text=True, capture_output=True, timeout=timeout)
    if check and result.returncode != 0:
        raise RuntimeError(f"{result.args!r} failed: {result.stdout}{result.stderr}")
    return result


def crash_log():
    return adb("logcat", "-b", "crash", "-d", check=False).stdout


def wait_for_label(label, timeout=75):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = adb("shell", "uiautomator", "dump", DUMP, check=False)
        if result.returncode == 0 and "dumped to" in result.stdout:
            root = ET.fromstring(adb("exec-out", "cat", DUMP).stdout)
            for node in root.iter("node"):
                if node.get("package") == PACKAGE and node.get("text") == label:
                    return node
        if f"Process: {PACKAGE}," in crash_log():
            raise AssertionError(f"Test Edition crashed before displaying {label!r}")
        time.sleep(1)
    raise AssertionError(f"Test Edition did not display {label!r}")


def install_fresh(apk, package=PACKAGE):
    # Both variants are tested only on a disposable emulator.
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    assert adb("shell", "getprop", "ro.build.version.sdk").stdout.strip() == "37"
    adb("uninstall", package, check=False)
    assert not adb("shell", "pm", "path", package, check=False).stdout.strip()
    assert "Success" in adb("install", str(apk)).stdout
    assert adb("shell", "pm", "path", package).stdout.startswith("package:")


def check_workspace(apk):
    install_fresh(apk)
    adb("logcat", "-b", "crash", "-c")
    component = f"{PACKAGE}/uk.co.traynor.privategallery.TestEditionLauncherActivity"
    start = adb("shell", "am", "start", "-W", "-n", component,
                "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
    assert "Status: ok" in start.stdout, start.stdout + start.stderr
    node = wait_for_label("Open Test Workspace")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    wait_for_label("Set up NovaOS")
    print("Fresh Test Edition opened its first-launch PIN screen.")


def check_backup_journey(apk, tests, evidence, package=PACKAGE):
    install_fresh(apk, package)
    assert "Success" in adb("install", str(tests)).stdout
    result = adb(
        "shell", "am", "instrument", "-w", "-r", "-e", "class",
        "uk.co.traynor.privategallery.core.backup.TestEditionFirstLaunchTest",
        f"{package}.test/androidx.test.runner.AndroidJUnitRunner",
        check=False, timeout=300,
    )
    output = result.stdout + result.stderr
    (evidence / "pin-and-backup.txt").write_text(output)
    print(output, end="")
    assert result.returncode == 0 and "OK (1 test)" in output and "INSTRUMENTATION_CODE: -1" in output


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("apk", type=Path)
    cli.add_argument("evidence", type=Path)
    cli.add_argument("--tests", type=Path)
    cli.add_argument("--production-config", action="store_true")
    arguments = cli.parse_args()
    arguments.evidence.mkdir(parents=True, exist_ok=True)
    try:
        if arguments.production_config:
            if arguments.tests is None:
                cli.error("--production-config requires --tests")
            check_backup_journey(arguments.apk, arguments.tests, arguments.evidence, "uk.co.traynor.privategallery")
        else:
            check_workspace(arguments.apk)
            if arguments.tests:
                check_backup_journey(arguments.apk, arguments.tests, arguments.evidence)
    finally:
        crashes = crash_log()
        (arguments.evidence / "crashes.txt").write_text(crashes)
        print(crashes, end="")
