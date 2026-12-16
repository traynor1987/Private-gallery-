"""Exercise the exact signed Test Edition APK through its Android launcher."""
import argparse
from pathlib import Path
import re
import subprocess
import time
from xml.etree import ElementTree as ET

PACKAGE = "uk.co.traynor.privategallery.testedition"
DUMP = "/data/local/tmp/novaos-test-edition-views.xml"


def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, text=True, capture_output=True, timeout=120)


def wait_for_label(label, timeout=75):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = adb("shell", "uiautomator", "dump", DUMP, check=False)
        if result.returncode == 0 and "dumped to" in result.stdout:
            root = ET.fromstring(adb("exec-out", "cat", DUMP).stdout)
            for node in root.iter("node"):
                if node.get("package") == PACKAGE and node.get("text") == label:
                    return node
        time.sleep(1)
    raise AssertionError(f"Test Edition did not display {label!r}")


def check_workspace(apk):
    # Always use a disposable API 37 emulator. Never remove another app package.
    assert adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1"
    assert adb("shell", "getprop", "ro.build.version.sdk").stdout.strip() == "37"
    adb("uninstall", PACKAGE, check=False)
    assert not adb("shell", "pm", "path", PACKAGE, check=False).stdout.strip()
    adb("install", str(apk))
    adb("logcat", "-b", "crash", "-c")
    start = adb("shell", "am", "start", "-W", "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LAUNCHER", "-p", PACKAGE)
    assert "TestEditionLauncherActivity" in start.stdout, start.stdout
    node = wait_for_label("Open Test Workspace")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    wait_for_label("Set up NovaOS")
    print("Fresh Test Edition opened its first-launch PIN screen.")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("apk", type=Path)
    cli.add_argument("evidence", type=Path)
    arguments = cli.parse_args()
    arguments.evidence.mkdir(parents=True, exist_ok=True)
    try:
        check_workspace(arguments.apk)
    finally:
        crashes = adb("logcat", "-b", "crash", "-d", check=False).stdout
        (arguments.evidence / "crashes.txt").write_text(crashes)
        print(crashes, end="")
