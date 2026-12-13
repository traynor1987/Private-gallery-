"""Verify the Build 104 Android test stages and retain the preview receipt."""

import argparse
import json
import shutil
import subprocess
from hashlib import file_digest, sha256
from pathlib import Path
from struct import unpack
from xml.etree import ElementTree as ET

PACKAGE = "uk.co.traynor.privategallery.launcher"
SYSTEMS = "uk.co.traynor.privategallery.novaos2"
LAUNCHER_TEST = f"{PACKAGE}.NovaOsBuild102PreviewTest"
SNAPSHOT_TESTS = {
    "uk.co.traynor.privategallery.ui.GalleryProfessional171Test#coverLightCollectionsAndSelection",
    "uk.co.traynor.privategallery.ui.GalleryProfessional171Test#innerDarkCollectionsAndSelection",
    "uk.co.traynor.privategallery.ui.NovaAppearance104Test#capturesUtilityAndUpdaterWithFictionalData",
    "uk.co.traynor.privategallery.ui.NovaAppearance104Test#switchesSharedTokensWithoutChangingHomeAndPersistsChoice",
    "uk.co.traynor.privategallery.home2.SanctuaryAppearance104Test#savedGamingDurationAndActiveSession",
    f"{PACKAGE}.WhatsUpLauncherTest#guardianDashboardAndInbox",
    f"{PACKAGE}.WhatsUpLauncherTest#notificationSwipeOpensAuthenticatedCentre",
    f"{PACKAGE}.WhatsUpLauncherTest#bulkVisibilityAndOpeningPreference",
    f"{PACKAGE}.NovaLauncher103GridTest#coverTopRowAndPageDrag",
    f"{PACKAGE}.NovaLauncher103GridTest#foldTopRowAndPageDrag",
    f"{PACKAGE}.NovaLauncherWidget103Test#resizesBoundWidgetAndRetainsPlacementAcrossFold",
    f"{LAUNCHER_TEST}#capturesCoverHomeEditorAndWidgetStudio",
    f"{LAUNCHER_TEST}#capturesControlCentreAndSystems",
    f"{LAUNCHER_TEST}#capturesDrivingMode",
    f"{LAUNCHER_TEST}#capturesInnerHomeAndDesktop",
    f"{LAUNCHER_TEST}#capturesAskNova",
    f"{PACKAGE}.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays",
}
GUARDIAN_ANALYSIS_TESTS = {f"{PACKAGE}.WhatsUpLauncherTest#capturesGuardianAnalysisConsent"}
FUNCTIONAL_TESTS = {
    f"{PACKAGE}.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader",
    f"{PACKAGE}.WhatsUpLauncherTest#nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread",
    "uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest#coverColdAndRepeatSwipesShowBriefingBeforeReleaseAndAfterStateRestoration",
    "uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest#innerSwipesKeepBriefingVisibleAfterUnfoldAndRefold",
    "uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest#coverAskNovaLocalRetryAndClear",
    "uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest#coverCloudDisconnectedLeavesOfflineCommandsAvailable",
    "uk.co.traynor.privategallery.intelligence.IntelligenceWorkspaceTest#savedChatsAreIsolatedAndRemainManageableAfterReopen",
    f"{PACKAGE}.WhatsUpLauncherTest#brandedAuthenticationSearchAndAccountFilters",
    f"{PACKAGE}.WhatsUpLauncherTest#messagingStyleIdentityReconcilesOnlyWitnessedDirectMessages",
    f"{PACKAGE}.LauncherThemesStudioUiTest#innerHomeRendersAllThreeThemesAndRetainsAppearanceOnWindowResize",
    f"{PACKAGE}.LauncherLibrary73UiTest#coverRanksXFirstAndSubmitsTheBestAllowedSearchResult",
    f"{PACKAGE}.LauncherHomeLibraryPager73UiTest#coverSwipesAcrossEveryHomePageBeforeLibraryAndBack",
    f"{PACKAGE}.LauncherHomeLibraryPager73UiTest#foldSwipesBetweenItsLastHomePageAndLibrary",
    f"{SYSTEMS}.desktop.DesktopModeUiTest#desktopStartPinsPersistByWorkspaceAndTaskbarDispatchesTheSelectedComponent",
    f"{PACKAGE}.LauncherVisualEdit102UiTest#placesShortcutInEmptyCellAndKeepsGap",
    f"{PACKAGE}.LauncherVisualEdit102UiTest#resizesWidgetFromVisualGridAndRetainsBindingIdentity",
    f"{PACKAGE}.LauncherVisualEdit102UiTest#changesOneDisplayAndPreservesPopulatedLegacyPreferences",
    f"{PACKAGE}.NovaLauncher72GesturesTest#holdAndMoveReordersDirectlyOnHomeAndSurvivesStoreReopen",
    f"{PACKAGE}.NovaLauncher72GesturesTest#rightToLeftInsertionFollowsTheDisplayedOrder",
    f"{PACKAGE}.NovaLauncherPlatform70Test#deniedNativeWidgetBindingRemovesUnownedHostId",
    f"{PACKAGE}.WhatsUpLauncherTest#overviewAndExactLinkKeepTrustAndContentWithinTheirAccounts",
    f"{PACKAGE}.WhatsUpLauncherTest#openingAConversationClearsOnlyItsLocalBadge",
    f"{PACKAGE}.WhatsUpLauncherTest#settingsSaveEachNotificationRoutingChoice",
    f"{SYSTEMS}.ControlCentreAndroid17Test#coverQuickActionsKeepAndroidInternetRotationAndSoundRoutes",
    f"{SYSTEMS}.ControlCentreAndroid17Test#coverArrangementIsEncryptedAndInnerStaysIndependent",
    f"{SYSTEMS}.NovaWaveAIntegrationTest#coverSwipeAndThemeContrastRespectSanctuary",
    f"{SYSTEMS}.working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools",
}
INTELLIGENCE_UI_TEST = "uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest"
OWNER_PREVIEW_TESTS = {
    name for name in FUNCTIONAL_TESTS if name.startswith(INTELLIGENCE_UI_TEST + "#")
} | {
    f"{INTELLIGENCE_UI_TEST}#ownerPreviewComposerRequiresTheFixedQuestionAndExplicitConsent",
    "uk.co.traynor.privategallery.home2.SanctuaryGuardianUiTest#foregroundServiceBlocksAndRevocationRemovesRealWindow",
}

CAPTURES = {
    "cover-home": 398,
    "edit-home": 398,
    "widget-studio": 398,
    "control-centre": 398,
    "novaos-systems": 398,
    "driving-mode": 398,
    "driving-communication": 398,
    "inner-home": 790,
    "desktop-mode": 790,
    "ask-nova": 398,
    "cover-conversations": 398,
    "cover-overview": 398,
    "cover-thread": 398,
    "cover-nova-conversation": 398,
    "inner-nova-conversation": 790,
    "cover-hidden": 398,
    "cover-revealed": 398,
    "inner-dark": 790,
}
ADDITIONAL_CAPTURES = (
    "intelligence-briefing", "ask-nova-local-reply",
    "appearance-premium", "appearance-classic", "premium-calculator", "premium-updater",
    "grid-392-840-LIGHT", "collections-392-840-LIGHT", "grid-840-900-DARK", "collections-840-900-DARK",
    "sanctuary-selector", "sanctuary-active", "cover-guardian-dashboard", "cover-guardian-inbox",
    "widget-cover-handles", "widget-cover-live", "widget-inner-handles", "widget-inner-live",
    "cover-before-reveal", "cover-after-reveal-before-conceal", "cover-after-conceal",
    "cover-trusted-history-and-new", "cover-opening-settings", "grid-cover-before",
    "grid-cover-top-row", "grid-inner-before", "grid-inner-top-row", "widget-before",
    "widget-resized", "widget-unfolded",
    "cover-notification-centre",
)
ANDROID_OUTPUT = Path("app/build/outputs")
PNG_HEADER = b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR"


def verify_reports(root: Path, expected: set[str], stage: str) -> list[Path]:
    reports = sorted(root.rglob("TEST-*.xml"))
    cases = [case for report in reports for case in ET.parse(report).iter("testcase")]
    observed = [f"{case.attrib['classname']}#{case.attrib['name']}" for case in cases]
    failed = [
        name for name, case in zip(observed, cases, strict=True)
        if any(case.find(tag) is not None for tag in ("failure", "error", "skipped"))
    ]
    if len(observed) != len(expected) or set(observed) != expected or failed:
        raise ValueError(
            f"{stage} reports did not contain one pass per test. Expected {sorted(expected)!r}, "
            f"observed {observed!r}, failed or skipped: {failed!r}"
        )
    return reports


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return file_digest(stream, "sha256").hexdigest()


def collect(output: Path, apk: Path, test_apk: Path, guardian_analysis: bool = False) -> None:
    functional_tests = set() if guardian_analysis else FUNCTIONAL_TESTS
    snapshot_tests = GUARDIAN_ANALYSIS_TESTS if guardian_analysis else SNAPSHOT_TESTS
    capture_widths = {"cover-guardian-analysis-consent": 398} if guardian_analysis else CAPTURES
    additional_captures = () if guardian_analysis else ADDITIONAL_CAPTURES
    functional = verify_reports(output / "functional-tests", functional_tests, "Functional")
    reports = verify_reports(ANDROID_OUTPUT / "androidTest-results/connected/debug", snapshot_tests, "Snapshot")

    additional = ANDROID_OUTPUT / "connected_android_test_additional_output"
    captures = {}
    for name, width in capture_widths.items():
        filename = f"{name}.png"
        paths = list(additional.rglob(filename))
        if len(paths) != 1:
            raise ValueError(f"Expected one Android capture for {filename}, found {len(paths)}")
        data = paths[0].read_bytes()
        if (len(data) < 8192 or not data.startswith(PNG_HEADER)
                or unpack(">II", data[16:24]) != (width, 880)):
            raise ValueError(f"Invalid or incomplete {width}x880 Android capture for {filename}")
        captures[filename] = (paths[0], sha256(data).hexdigest())
    if len({digest_hex for _, digest_hex in captures.values()}) != len(captures):
        raise ValueError("Repeated capture in Android preview set")

    for name in additional_captures:
        filename = f"{name}.png"
        paths = list(additional.rglob(filename))
        if len(paths) != 1 or not paths[0].read_bytes().startswith(PNG_HEADER):
            raise ValueError(f"Missing or invalid Android evidence for {name}")
        captures[filename] = (paths[0], digest(paths[0]))
    source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"], text=True).splitlines()
    snapshot_reports = []
    for index, report in enumerate(reports, start=1):
        target = output / f"android-{index}.xml"
        shutil.copyfile(report, target)
        snapshot_reports.append(target)
    for name, (path, _) in captures.items():
        shutil.copyfile(path, output / name)
    receipt = {
        "schema": 1,
        "purpose": "fictional Android preview",
        "source": source,
        "tree": tree,
        "debug_apk_sha256": digest(apk),
        "test_apk_sha256": digest(test_apk),
        "result": "PASS",
        "functional_tests": sorted(functional_tests),
        "snapshot_tests": sorted(snapshot_tests),
        "android_reports": {report.relative_to(output).as_posix(): digest(report)
                            for report in [*functional, *snapshot_reports]},
        "screenshots": {name: digest_hex for name, (_, digest_hex) in captures.items()},
    }
    (output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    tests = commands.add_parser("tests")
    tests.add_argument("stage", choices=["functional", "snapshot", "owner-preview", "guardian-analysis"])
    owner_preview = commands.add_parser("verify-owner-preview")
    owner_preview.add_argument("output", type=Path)
    owner_preview.add_argument("apk", type=Path)
    owner_preview.add_argument("test_apk", type=Path)
    functional = commands.add_parser("verify-functional")
    functional.add_argument("output", type=Path)
    receipt = commands.add_parser("collect")
    receipt.add_argument("output", type=Path)
    receipt.add_argument("apk", type=Path)
    receipt.add_argument("test_apk", type=Path)
    receipt.add_argument("--guardian-analysis", action="store_true")
    args = parser.parse_args()
    if args.command == "tests":
        tests = {"functional": FUNCTIONAL_TESTS, "snapshot": SNAPSHOT_TESTS, "owner-preview": OWNER_PREVIEW_TESTS,
                 "guardian-analysis": GUARDIAN_ANALYSIS_TESTS}[args.stage]
        print(",".join(sorted(tests)))
    elif args.command == "verify-owner-preview":
        reports = verify_reports(args.output / "owner-preview-tests", OWNER_PREVIEW_TESTS, "Owner Preview")
        source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"], text=True).splitlines()
        receipt = {
            "schema": 1,
            "purpose": "Ask Nova Owner Preview and Sanctuary window follow-up on Android",
            "source": source,
            "tree": tree,
            "debug_apk_sha256": digest(args.apk),
            "test_apk_sha256": digest(args.test_apk),
            "result": "PASS",
            "tests": sorted(OWNER_PREVIEW_TESTS),
            "android_reports": {report.relative_to(args.output).as_posix(): digest(report) for report in reports},
        }
        (args.output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")
    elif args.command == "verify-functional":
        verify_reports(args.output / "functional-tests", FUNCTIONAL_TESTS, "Functional")
    else:
        collect(args.output, args.apk, args.test_apk, args.guardian_analysis)


if __name__ == "__main__":
    main()
