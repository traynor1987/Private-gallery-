#!/usr/bin/env bash
set -euo pipefail
out=app/build/build99-comparison
list_cases=false
if [[ $# == 1 && "$1" == --list-cases ]]; then
    list_cases=true
    VERIFY_FRESH_FIXTURES=true
else
    [[ $# == 0 ]]
    [[ ${GITHUB_ACTIONS:-} == true ]]
    [[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
    [[ $(adb shell getprop ro.build.version.sdk | tr -d '\r') == 37 ]]
    mkdir -p "$out"
    git rev-parse HEAD HEAD^{tree} > "$out/source.txt"
    adb shell wm size 1200x1800
    adb shell wm density 160
    adb shell wm dismiss-keyguard
    if [[ ${PREPARE_FULLSCREEN:?} == true ]]; then
      adb shell settings put secure immersive_mode_confirmations confirmed
      [[ $(adb shell settings get secure immersive_mode_confirmations | tr -d '\r') == confirmed ]]
    fi
    adb shell settings get secure immersive_mode_confirmations > "$out/tutorial-state.txt"
    # Observe window ownership on a disposable device without recording UI contents.
    while true; do
      adb shell dumpsys window displays | grep -E 'mCurrentFocus=|mFocusedApp=' >> "$out/focus.txt" || true
      sleep 1
    done &
    observer=$!
    trap 'kill "$observer" 2>/dev/null || true' EXIT
fi
ns=uk.co.traynor.privategallery
cases="$ns.EncryptedVideoContinuity1751Test,$ns.core.vault.RecentlyDeleted177Test,$ns.core.vault.VaultDocumentRepositoryTest,$ns.core.hidden.HiddenRecentlyDeleted177Test#independentRetentionRestoreMembershipAndThumbnailRecovery,$ns.ui.BrowserProfessionalUiTest"
run_cases() {
    local label=$1 selection=$2 result=0
    if [[ "$list_cases" == true ]]; then
        printf '%s\t%s\n' "$label" "$selection"
        return 0
    fi
    local reports=app/build/outputs/androidTest-results/connected
    rm -rf "$reports"
    local connected=(./gradlew :app:connectedDebugAndroidTest)
    if [[ "${NOVAOS_SECURITY_COMPANION:-}" == focused_comparison ]]; then
        connected=(bash scripts/run_novaos_security_connected.sh :app:connectedDebugAndroidTest)
    fi
    bash scripts/run_android17_checked_command.sh "$out/$label-recovery" -- "${connected[@]}" \
        "-Pandroid.testInstrumentationRunnerArguments.class=$selection" --console=plain || result=$?
    if [[ -d "$reports" ]]; then
        mkdir -p "$out/$label"
        cp -a "$reports/." "$out/$label/"
        if [[ "${NOVAOS_SECURITY_COMPANION:-}" == focused_comparison ]]; then
            printf '%s\n' "$selection" > "$out/$label/selection.txt"
            printf '%s\n' "$result" > "$out/$label/exit-status.txt"
        fi
        python3 scripts/verify_selected_android1762.py "$out/$label" "$selection" || result=1
    else
        result=1
    fi
    return "$result"
}
failed=0
if [[ ${VERIFY_FRESH_FIXTURES:-false} == true ]]; then
    run_cases browser_repair "$ns.HomeOwnedWindowPanicTest#browserMenuReturnsToAuthenticatedNovaHome,$ns.ui.BrowserProfessionalUiTest" || exit 1
    run_cases route_reporting "$ns.core.evidence.EvidenceRouteCleanupReportingTest" || exit 1
    run_cases notices "$ns.ui.BrowserV2ModernWebTest#nativeConfirmDialogCompletesWithoutReplacingParentPage,$ns.ui.BrowserBetaNoticeTest,$ns.ui.HiddenBrowser17LayoutTest,$ns.ui.HiddenRestoreDialogTest,$ns.ui.BrowserV2HomeRenderTest,$ns.ui.BrowserV2InitialPresentationTest,$ns.ui.BrowserPolishTest,$ns.ui.BrowserConsent1752Test,$ns.core.media.BrowserVideoAssistantTest" || failed=1
    run_cases hidden_vault "$ns.ui.HiddenVaultIntegrationTest" || failed=1
    run_cases screenshot_review "$ns.ui.PrivateAppScreenshot49Test" || failed=1
    run_cases drawer "$ns.ui.PrivateAppsDrawer50Test" || failed=1
    run_cases professional_ui "$ns.ui.ProfessionalUiTest" || failed=1
    run_cases landscape_modals "$ns.ui.RemainingMediaModals1762Test" || failed=1
    run_cases diagnostics "$ns.ui.BrowserRuntimeDiagnosticsTest#clearingCurrentTraceRetainsClearlySeparatedPreviousFatalEvidence" || failed=1
    run_cases hidden_host_routing "$ns.ui.HiddenHostRoutingTest#primaryGalleryIsOriginalPhoneGalleryEvenWithStaleSourceSelection,$ns.ui.HiddenHostRoutingTest#authenticatedHiddenTransitionToBrowserKeepsAuthorityAndNeverStartsUnavailableMode,$ns.ui.HiddenHostRoutingTest#foregroundCreatesFreshBrowserOwnerWithoutRestoringTabs" || failed=1
    run_cases screenshot_recreation "$ns.PrivacyViewerRepair1751Test#screenshotPreferenceSurvivesRecreationAndBackgroundReturn" || failed=1
    run_cases gallery_video "$ns.core.media.PrivateVideoPlayerTest#galleryContentUriPlaybackAndCleanup" || failed=1
    run_cases authenticated_home "$ns.HomeNavigation1710Test,$ns.NovaNavigation17101Test,$ns.NovaBrowserApps17102Test" || failed=1
    run_cases launcher "$ns.LauncherWorkspace70Test#directPrimaryVaultHidesOnlyInternalNavigationUntilReturningHome" || failed=1
    run_cases gallery "$ns.PrimaryGalleryDeviceRepair1762Test" || failed=1
    run_cases theme "$ns.ui.HiddenBrowserCapturePolicy1762Test#parentSelectedThemeIsAuthoritativeAndIndependentOfHiddenCaptureOptIn,$ns.ui.HiddenBrowserCapturePolicy1762Test#overlappingDrawerOwnersKeepCaptureProtectedUntilAFreshEligibleFrame" || failed=1
fi
run_cases common "$cases" || failed=1
exit "$failed"
