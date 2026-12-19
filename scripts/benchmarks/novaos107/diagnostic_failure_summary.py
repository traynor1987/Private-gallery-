"""Emit allowlisted failure observations, never raw XML/logcat or acceptance evidence."""
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

CASES = {
    ("uk.co.traynor.privategallery.novaos2.desktop.DesktopModeUiTest",
     "coverKeyboardShortcutSelectsGamingInTheProductionShell"): "desktop-gaming",
    ("uk.co.traynor.privategallery.core.browser.hidden.HiddenNativePresentation1762Test",
     "nativeChildUsesParentThemeAndHiddenCapturePolicyWithoutCrossProcessPreferenceRead"): "hidden-native-presentation",
    ("uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy70Test",
     "deviceCredentialAuthorisesOnlyTheWorkspacePause"): "sanctuary-credential",
}
PREFIX = r"^\d\d-\d\d \d\d:\d\d:\d\d\.\d+\s+\d+\s+\d+\s+[VDIWEF]\s+"
EVENTS = {
    "landscape_840x392_font2_dpi160": re.compile(PREFIX + r"PerDisplayTaskbarResource:\s*onConfigurationChanged: \{2\.0 [^\r\n]*\bw840dp h392dp 160dpi\b"),
    "cover_375x850_font1_dpi160": re.compile(PREFIX + r"PerDisplayTaskbarResource:\s*onConfigurationChanged: \{1\.0 [^\r\n]*\bw375dp h850dp 160dpi\b"),
    "prompt_surface_created": re.compile(PREFIX + r"Surface\s*:\s*Creating surface for consumer VRI\[BiometricPrompt\]"),
    "prompt_surface_gone": re.compile(PREFIX + r"WindowManager\s*:\s*container Window\{[^\r\n]* BiometricPrompt\}does not have a surface"),
    "callback_code_7": re.compile(PREFIX + r"AuthContainerView\s*:\s*pendingCallback: 7\s*$"),
    "authentication_state_0": re.compile(PREFIX + r"PromptSelectorInteractor\s*:\s*authenticationState updated: 0\s*$"),
}
MAX_BYTES = 16 * 1024**2
MAX_FILES = 128

def safe_read(path, root):
    if path.is_symlink() or not path.is_file() or not path.resolve().is_relative_to(root):
        raise ValueError("not a regular in-scope file")
    with path.open("rb") as f:
        data = f.read(MAX_BYTES + 1)
    if len(data) > MAX_BYTES:
        raise ValueError("oversized diagnostics")
    return data

def summarize(root):
    root = root.resolve()
    out = dict(mode="failure-observation-only", reports_read=0, report_errors=0,
               failed_cases=0, known_cases=[])
    # AGP writes top-level TEST-*.xml and per-device logs below that directory.
    reports = sorted(root.glob("TEST-*.xml"))
    if len(reports) > MAX_FILES:
        out["report_errors"] += 1
        return out
    for report in reports:
        try:
            xml = ET.fromstring(safe_read(report, root))
        except (OSError, ValueError, ET.ParseError):
            out["report_errors"] += 1
            continue
        out["reports_read"] += 1
        for test in xml.iter("testcase"):
            if test.find("failure") is None and test.find("error") is None:
                continue
            out["failed_cases"] += 1
            key = (test.get("classname"), test.get("name"))
            if key not in CASES:
                continue
            row = dict(case=CASES[key], log_status="unavailable", events={})
            out["known_cases"].append(row)
            logs = list(root.glob("*/logcat-" + key[0] + "-" + key[1] + ".txt"))
            if len(logs) != 1:
                continue
            try:
                log = safe_read(logs[0], root).decode("utf-8", errors="replace")
            except (OSError, ValueError):
                continue
            row["log_status"] = "read"
            for line in log.splitlines():
                for name, pattern in EVENTS.items():
                    if pattern.search(line):
                        row["events"][name] = row["events"].get(name, 0) + 1
    return out

if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1])), sort_keys=True))
