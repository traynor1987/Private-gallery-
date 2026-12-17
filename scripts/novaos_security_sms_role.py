"""Run the ordered, disposable Android SMS role fixture and verify every case."""

from pathlib import Path
import re
import subprocess
import sys

from novaos_build100_whats_up import passing_transcript
from verify_novaos99_full_evidence import PACKAGE, require

SMS_TEST_CLASS = f"{PACKAGE}.core.messaging.NativeMessagingRoleAndroidTest"
SMS_METHODS = ("prepareAndroidRoleRequest", "selectPreviewInAndroidRoleChooser",
               "previewHoldsAndroidRoleAndSendPermission", "roleLossRestoresFallbackAndRetiresPreviewComponents")
SMS_CASES = frozenset(f"{SMS_TEST_CLASS}#{method}" for method in SMS_METHODS)
PILOT = f"{PACKAGE}.hiddenprototype"
PREVIOUS = re.compile(r"(?m)^INSTRUMENTATION_STATUS: nova105_previous_sms_app=(\S+)\s*$")


def verify_sms_role(directory):
    previous = PREVIOUS.findall((directory / f"{SMS_METHODS[0]}.txt").read_text())
    require(len(previous) == 1 and previous[0] != PILOT
            and (previous[0] == "__none__" or re.fullmatch(r"[A-Za-z][A-Za-z0-9_.]*", previous[0])),
            "Invalid previous Android SMS app")
    for method in SMS_METHODS:
        transcript = (directory / f"{method}.txt").read_text()
        if method == SMS_METHODS[0]:
            transcript, count = re.subn(
                r"(?m)^INSTRUMENTATION_STATUS: nova105_previous_sms_app=[^\n]+\nINSTRUMENTATION_STATUS_CODE: 0\s*\n",
                "", transcript)
            require(count == 1, "Missing previous-holder status event")
        passing_transcript(transcript, {f"{SMS_TEST_CLASS}#{method}"})
    require((directory / "hand-back.txt").read_text().strip() == previous[0], "Missing Android SMS hand-back")
    return set(SMS_CASES)


def run(directory):
    for prop, expected in (("ro.kernel.qemu", "1"), ("ro.build.version.sdk", "37")):
        actual = subprocess.check_output(["adb", "shell", "getprop", prop], text=True).strip()
        require(actual == expected, "SMS role verification requires an Android 17 emulator")
    directory.mkdir()

    def instrument(method, *extra):
        with (directory / f"{method}.txt").open("x") as output:
            subprocess.run(["adb", "shell", "am", "instrument", "-w", "-r", "-e", "class",
                            f"{SMS_TEST_CLASS}#{method}", *extra,
                            f"{PILOT}.test/androidx.test.runner.AndroidJUnitRunner"], check=True, stdout=output)
        transcript = (directory / f"{method}.txt").read_text()
        if method != SMS_METHODS[0]:
            passing_transcript(transcript, {f"{SMS_TEST_CLASS}#{method}"})
        return transcript

    before = instrument(SMS_METHODS[0])
    previous, = PREVIOUS.findall(before)
    require(previous != PILOT and (previous == "__none__" or re.fullmatch(r"[A-Za-z][A-Za-z0-9_.]*", previous)),
            "Invalid previous Android SMS app")
    try:
        instrument(SMS_METHODS[1])
        instrument(SMS_METHODS[2])
    finally:
        action, holder = ("remove", PILOT) if previous == "__none__" else ("add", previous)
        subprocess.run(["adb", "shell", "cmd", "role", f"{action}-role-holder", "--user", "0",
                        "android.app.role.SMS", holder, "0"], check=True)
    instrument(SMS_METHODS[3], "-e", "nova105PreviousSmsApp", previous)
    (directory / "hand-back.txt").write_text(previous + "\n")
    verify_sms_role(directory)


if __name__ == "__main__":
    run(Path(sys.argv[1]))
