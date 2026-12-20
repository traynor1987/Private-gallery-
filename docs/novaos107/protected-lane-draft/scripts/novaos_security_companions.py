"""Verify the exact-source API 37 final-four, focused and comparison evidence."""

from collections import defaultdict
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

from novaos_build100_whats_up import GROUPS, passing_transcript
from novaos_security_shard_evidence import BINDINGS, SECURITY_BUILDS, read_archive
from novaos_security_shard_runtime import (
    APP, BUILD, OUT, STAGE, TEST, artifact_manifest, context, copy_proof, read_json, write_json,
)
from novaos_security_shards import expand
from verify_novaos99_full_evidence import PACKAGE, discovered_cases, exact_cases, require, same_text, sha256_file, xml_cases

JOBS = {
    "final_four": "Build 101 final-four API 37 reproduction",
    "focused_api37": "Build 101 focused API 37 companion",
    "focused_comparison": "Build 101 prepared API 37 comparison",
}
LANE = {"final_four": "final_four", "focused_api37": "focused_companion", "focused_comparison": "focused_comparison"}
CHECKS = {
    "final_four": {"isolated_cases", "combined_cases", "editor_and_privacy_sequences", "extended_groups",
                   "cover_and_inner", "vpn_fixture_cleanup"},
    "focused_companion": {"wave_a", "capture_focus", "timings", "whats_up", "guardian", "intelligence"},
    "focused_comparison": {"immersive_tutorial", "exact_groups", "launcher_recovery_policy"},
}
REPORTS = {
    "final_four": BUILD / "build99-reproduction",
    "focused_companion": BUILD / "build101-focused-companion",
    "focused_comparison": BUILD / "build99-comparison",
}
DEVICES = ("wave-a", "whats-up", "guardian", "intelligence")
FOCUSED_TESTS = {
    "whats-up": GROUPS["launcher"] | {
        f"{PACKAGE}.launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays"
    },
    "guardian": GROUPS["guardian"],
    "intelligence": GROUPS["intelligence"],
}
WAVE_CLASSES = {f"{PACKAGE}.{name}" for name in (
    "novaos2.ControlCentreAndroid17Test", "novaos2.NovaSystemsFoundationTest", "novaos2.NovaWaveAIntegrationTest",
    "launcher.LauncherThemesStudioUiTest", "HiddenDiscoverabilityRegressionTest",
    "core.hidden.HiddenCredentialSeparationTest", "core.sanctuary.SanctuaryLauncherPolicy70Test",
    "core.update.Updater85RuntimeTest", "core.update.Updater86UiTest",
)}
WAVE_B_CLASSES = {f"{PACKAGE}.{name}" for name in (
    "novaos2.WaveBNavigationTest", "novaos2.desktop.DesktopModeUiTest", "novaos2.working.WorkingModeUiTest",
)}
WAVE_106_CLASSES = {f"{PACKAGE}.novaos2.{name}" for name in (
    "NovaUtilitiesApi37Test", "NovaHealthMindUiTest", "NotificationCentreAndroid17Test",
    "NovaLockScreenStudioUiTest", "NovaPrivacyDashboardUiTest",
)}
WAVE_SHOTS = {
    "control-cover-collapsed.png", "control-cover.png", "control-inner.png", "themes-cover-original.png",
    "themes-cover.png", "themes-home-cover-floating.png", "themes-home-cover-nova.png",
    "themes-home-cover-rounded.png", "themes-home-inner-floating.png", "themes-home-inner-nova.png",
    "themes-home-inner-rounded.png", "themes-inner.png", "wave-a-control-cover-swiped.png",
    "wave-a-control-inner-from-home.png", "wave-a-studio-inner-from-home.png",
}
WAVE_106_SHOTS = {
    "lock-premium-cover.png", "lock-classic-cover.png", "lock-premium-inner.png", "lock-classic-inner.png",
    "privacy-premium-cover.png", "privacy-classic-cover.png", "privacy-premium-inner.png", "privacy-classic-inner.png",
    "health-premium-cover.png", "health-weekly-premium-inner.png",
    "utilities-premium-cover.png", "utilities-premium-inner.png", "storage-premium-inner.png",
    "discover-whats-new-cover.png", "discover-upcoming-inner.png",
}
WAVE_TIMINGS = {"cover_swipe_to_notification_ms", "cover_control_debug_proportional_kib", "inner_tap_to_control_ms",
                "inner_apply_theme_ms"}
FOCUS = re.compile(r"mCurrentFocus=Window\{\S+ u\d+ uk[.]co[.]traynor[.]privategallery[.]hiddenprototype/[^\s}]+\}")


def staged_inputs(path, receipt):
    same_text(path, f"{receipt['app_sha256']}  {APP}\n{receipt['instrumentation_sha256']}  {TEST}")


def group_table(script):
    listing = subprocess.check_output(["bash", f"scripts/{script}", "--list-cases"], text=True)
    groups = dict(row.split("\t") for row in listing.splitlines())
    require(len(groups) == len(listing.splitlines()), "Duplicate Android checkpoint group")
    return groups


def device_proof(folder, fingerprint):
    same_text(folder / "sdk.txt", "37")
    require(re.fullmatch(r"17(?:[.][0-9]+)*", (folder / "android-release.txt").read_text().strip()),
            "Unexpected companion Android version")
    same_text(folder / "build-fingerprint.txt", fingerprint)


def final_four(root, receipt, classes):
    groups = group_table("run_build99_final_four.sh")
    reports = root / REPORTS["final_four"]
    source = (reports / "source.txt").read_text().splitlines()
    require(source[:2] == [receipt["source"], receipt["tree"]] and len(source) == 4, "Wrong final-four source")
    staged_inputs(reports / "debug-inputs.sha256", receipt)
    device_proof(reports, receipt["build_fingerprint"])
    same_text(reports / "fixture-cleanup-status.txt", "0")
    require((root / BUILD / "hidden-vpn1762" / "ready").is_file(), "The final-four WireGuard fixture did not start")
    require((root / BUILD / "hidden-vpn1762" / "traffic.pcap").stat().st_size >= 24,
            "Missing original final-four WireGuard capture")
    require(not (reports / "fixture-leftovers.txt").read_text().strip(), "Final-four WireGuard state survived cleanup")
    require({path.name for path in reports.iterdir() if path.is_dir()} == groups.keys(),
            "The required isolated, combined, transition, extended or viewport groups are missing")
    results = {}
    for label, selection in groups.items():
        group = reports / label
        same_text(group / "selection.txt", selection)
        same_text(group / "status.txt", "0")
        actual = xml_cases(group)
        exact_cases(actual, expand(selection, classes), f"Final-four {label}")
        preflight = (group / "preflight-receipt.txt").read_text()
        require(re.fullmatch(r"observations=(?:[1-9]|[12][0-9]|30)\nresult=focused-launcher\n", preflight)
                and re.search(r"mCurrentFocus=.*com[.]google[.]android[.]apps[.]nexuslauncher",
                              (group / "preflight-window.txt").read_text())
                and "Application Not Responding" not in (group / "preflight-window.txt").read_text()
                and "mWakefulness=Awake" in (group / "preflight-power.txt").read_text(),
                f"Missing awake focused Home frame for {label}")
        for sample in ("focus-during.txt", "window-after.txt", "power-after.txt"):
            require((group / sample).stat().st_size > 0, f"Missing final-four {label} {sample}")
        display = (group / "display.txt").read_text()
        size, density = ("720x1600", "320") if label == "cover" else (
            ("1768x2208", "320") if label == "inner" else ("1200x1800", "160"))
        require(f"Override size: {size}" in display and f"Override density: {density}" in display,
                f"Wrong final-four {label} display")
        results[label] = len(actual)
    return results


def focused_comparison(root, receipt, classes):
    groups = group_table("run_build99_focus_comparison.sh")
    reports = root / REPORTS["focused_comparison"]
    same_text(reports / "source.txt", f"{receipt['source']}\n{receipt['tree']}")
    same_text(reports / "tutorial-state.txt", "confirmed")
    device_proof(reports, receipt["build_fingerprint"])
    require(re.search(r"mCurrentFocus=|mFocusedApp=", (reports / "focus.txt").read_text()),
            "No original prepared API 37 focus observations")
    directories = set(groups) | {f"{label}-recovery" for label in groups}
    require({path.name for path in reports.iterdir() if path.is_dir()} == directories,
            "Prepared API 37 comparison is missing a selected regression group")
    results = {}
    for label, selection in groups.items():
        group = reports / label
        recovery = reports / f"{label}-recovery"
        same_text(group / "selection.txt", selection)
        same_text(group / "exit-status.txt", "0")
        staged_inputs(recovery / "command-inputs.sha256", receipt)
        first = recovery / "infrastructure-attempt-1"
        if first.exists():
            retry = (first / "receipt.txt").read_text()
            require(re.fullmatch(r"first_exit=[1-9][0-9]*\nreason=external-google-launcher-anr\n"
                                 r"maximum_retries=1\nretry_exit=0\n", retry),
                    f"Unrecognized comparison retry: {label}")
            staged_inputs(first / "apk-sha256.txt", receipt)
        actual = xml_cases(group)
        exact_cases(actual, expand(selection, classes), f"Prepared API 37 {label}")
        results[label] = len(actual)
    return results


def focused_companion(root, receipt, classes, *, build=101):
    reports = root / REPORTS["focused_companion"]
    same_text(reports / "source.txt", f"{receipt['source']}\n{receipt['tree']}")
    require({path.name for path in reports.iterdir() if path.is_dir()} == set(DEVICES),
            "Missing a fresh focused emulator group")
    results = {}
    serials = set()
    wave_classes = WAVE_CLASSES | WAVE_B_CLASSES if build in (102, 103, 104, 106, 107) else WAVE_CLASSES
    if build in (106, 107):
        wave_classes = wave_classes | WAVE_106_CLASSES
    require(wave_classes <= classes.keys(), "Missing mandatory NovaOS systems test discovery")
    for name in DEVICES:
        group = reports / name
        serial, avd = (group / "emulator.txt").read_text().splitlines()
        require(re.fullmatch(r"emulator-[0-9]+", serial) and serial not in serials
                and avd == f"build101-focus-{name}", "Focused jobs did not use distinct disposable emulator identities")
        serials.add(serial)
        device_proof(group, receipt["build_fingerprint"])
        staged_inputs(group / "debug-inputs.sha256", receipt)
        same_text(group / "installed-apks.txt", f"{receipt['app_sha256']}\n{receipt['instrumentation_sha256']}")
        expected = (set().union(*(classes[cls] for cls in wave_classes)) if name == "wave-a" else FOCUSED_TESTS[name])
        results[name] = passing_transcript((group / "instrumentation.txt").read_text(), expected)
    verify_wave_a(reports / "wave-a", wave_classes, build=build)
    return results


def verify_wave_a(wave, wave_classes=WAVE_CLASSES, *, build=101):
    exact_cases(set((wave / "test-selection.txt").read_text().splitlines()), wave_classes, "NovaOS systems focused groups")
    samples = dict(line.split("=", 1) for line in (wave / "wave-a-emulator-samples.txt").read_text().splitlines())
    historical_timings = WAVE_TIMINGS - {"cover_swipe_to_notification_ms"} | {"cover_swipe_to_control_ms"}
    allowed_timings = (WAVE_TIMINGS,) if build in (106, 107) else (WAVE_TIMINGS, historical_timings)
    require(samples.keys() in allowed_timings
            and all(re.fullmatch(r"[1-9][0-9]*", value) for value in samples.values()),
            "Missing Wave A timing or memory sample")
    pictures = {path.name for path in (wave / "screenshots").iterdir() if path.is_file()}
    required_shots = WAVE_SHOTS | WAVE_106_SHOTS if build in (106, 107) else WAVE_SHOTS
    require(required_shots <= pictures, "Missing NovaOS systems device captures")
    focus = [line.split("\t", 1) for line in (wave / "capture-focus.tsv").read_text().splitlines()]
    require(len(focus) == len(pictures) and {shot for shot, _ in focus} == pictures and
            all(FOCUS.fullmatch(window) for _, window in focus), "Wave A screenshot lost fixture window ownership")
    for shot in pictures:
        require((wave / "screenshots" / shot).read_bytes().startswith(b"\x89PNG\r\n\x1a\n"),
                f"Invalid Wave A PNG: {shot}")


VALIDATORS = {"final_four": final_four, "focused_comparison": focused_comparison}


def verify_contents(root, receipt, *, build=101):
    lane = receipt["lane"]
    require(sha256_file(root / OUT / "discovery.txt") == receipt["discovery_sha256"],
            "Companion discovery differs from the shared APK inventory")
    require(read_json(root / OUT / "toolchain-proof.json") == {"sha256": receipt["toolchain_sha256"], "decision": "PASS"},
            "Companion toolchain did not match the prepared run")
    classes = defaultdict(set)
    for identity in discovered_cases((root / OUT / "discovery.txt").read_text()):
        classes[identity.split("#")[0]].add(identity)
    if lane == "focused_companion":
        return focused_companion(root, receipt, classes, build=build)
    return VALIDATORS[lane](root, receipt, classes)


def verify_archive(payload, metadata, lane, *, build=101):
    with TemporaryDirectory(prefix="novaos-companion-") as temporary:
        root = Path(temporary) / "evidence"
        receipt = read_archive(payload, metadata, root)
        require(receipt["schema"] == 1 and receipt["lane"] == lane and receipt["decision"] == "PASS"
                and receipt["checks"] == dict.fromkeys(CHECKS[lane], "PASS"), "Wrong companion receipt")
        require(receipt["groups"] == verify_contents(root, receipt, build=build), "Companion groups differ from their raw evidence")
        return receipt


def retain(job, source, tree, run_id):
    lane = LANE[job]
    plan = read_json(STAGE / "plan.json")
    require((source, tree, int(run_id)) == (plan["source"], plan["tree"], plan["run_id"]), "Unexpected companion plan")
    root = Path("security-companion-evidence")
    root.mkdir()
    copy_proof(REPORTS[lane], root)
    copy_proof(OUT / "toolchain-proof.json", root)
    if lane == "final_four":
        copy_proof(BUILD / "hidden-vpn1762", root)
    shutil.copy2(STAGE / OUT / "discovery.txt", root / OUT / "discovery.txt")
    receipt = {"schema": 1, "lane": lane, "attempt": int(os.environ["GITHUB_RUN_ATTEMPT"]),
               "plan_sha256": sha256_file(STAGE / "plan.json"),
               "build_fingerprint": (STAGE / OUT / "build-fingerprint.txt").read_text().strip(),
               **{key: plan[key] for key in BINDINGS}}
    build = SECURITY_BUILDS[os.environ["GITHUB_REF"].removeprefix("refs/heads/")]
    receipt["groups"] = verify_contents(root, receipt, build=build)
    receipt.update(decision="PASS", checks=dict.fromkeys(CHECKS[lane], "PASS"), files=artifact_manifest(root))
    write_json(root / "receipt.json", receipt)


def main():
    if len(sys.argv) == 2 and sys.argv[1] in FOCUSED_TESTS:
        print(",".join(sorted(FOCUSED_TESTS[sys.argv[1]])))
    elif sys.argv[1:] == ["retain"]:
        job = os.environ["GITHUB_JOB"]
        require(job in LANE, "Unexpected companion proof job")
        retain(job, *context(job))
    else:
        raise SystemExit("Expected a focused group or retain")


if __name__ == "__main__":
    main()
