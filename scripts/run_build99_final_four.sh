#!/usr/bin/env bash
# Reproduce the four failed methods on the real disposable VPN fixture, then run them in one process.
set -euo pipefail
out=app/build/build99-reproduction
package=uk.co.traynor.privategallery.hiddenprototype
ns=uk.co.traynor.privategallery
config=/data/local/tmp/hidden-vpn1762.conf
apk=app/build/outputs/apk/debug/app-debug.apk
reports=app/build/outputs/androidTest-results/connected
list_cases=false
if [[ $# == 1 && "$1" == --list-cases ]]; then
    list_cases=true
    FOUR_ORIGINAL=false
else
    [[ $# == 0 ]]
    mkdir -p "$out"
    test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
    test "$(python3 scripts/debug_apk_identity1762.py "$apk")" = "$package"
    bash scripts/verify_android17_device.sh "$out"
    [[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
    git rev-parse HEAD 'HEAD^{tree}' HEAD:app HEAD:app/src/main > "$out/source.txt"
    sha256sum "$apk" app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > "$out/debug-inputs.sha256"
    adb shell settings put secure immersive_mode_confirmations confirmed
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    adb shell wm size 1200x1800
    adb shell wm density 160
    adb push "$RUNNER_TEMP/private-gallery-vpn1762/client.conf" "$config"
    adb shell chmod 600 "$config"
    trap 'adb shell rm -f "$config" >/dev/null' EXIT
fi

prepare_focused_launcher() {
    local dest=$1
    local state="$dest/preflight-window.txt"
    local power="$dest/preflight-power.txt"
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    adb shell input keyevent KEYCODE_HOME
    for observation in {1..30}; do
        adb shell dumpsys window displays > "$state"
        adb shell dumpsys power > "$power"
        if grep -Eq 'mCurrentFocus=.*com\.google\.android\.apps\.nexuslauncher' "$state" &&
            ! grep -Eq 'Application Not Responding' "$state" &&
            grep -Eq 'mWakefulness=Awake' "$power"; then
            printf 'observations=%s\nresult=focused-launcher\n' "$observation" > "$dest/preflight-receipt.txt"
            return
        fi
        sleep 1
    done
    printf 'observations=30\nresult=focus-unavailable\n' > "$dest/preflight-receipt.txt"
    return 1
}

case_run() {
    local name=$1 selection=$2 status=0
    if [[ "$list_cases" == true ]]; then
        printf '%s\t%s\n' "$name" "$selection"
        return 0
    fi
    local dest="$out/$name"
    mkdir "$dest"
    if [[ "${NOVAOS_SECURITY_COMPANION:-}" == final_four ]]; then
        # Define each recorded display even if the preceding test resized it.
        case "$name" in
            cover) adb shell wm size 720x1600; adb shell wm density 320 ;;
            inner) adb shell wm size 1768x2208; adb shell wm density 320 ;;
            *) adb shell wm size 1200x1800; adb shell wm density 160 ;;
        esac
    fi
    adb shell wm size > "$dest/display.txt"
    adb shell wm density >> "$dest/display.txt"
    echo "$selection" > "$dest/selection.txt"
    adb install --no-streaming -r "$apk" || return 1
    [[ $(adb shell pm clear "$package" | tr -d '\r') == Success ]] || return 1
    # connectedDebugAndroidTest leaves an instrumentation transition behind on some API 37
    # AVD boots. Start each independent case from a recorded, focused Home frame so a
    # fail-closed app window is not mistaken for an application privacy or input failure.
    prepare_focused_launcher "$dest" || return 1
    rm -rf "$reports" app/build/outputs/connected_android_test_additional_output
    (
        while true; do
            date -u +%FT%TZ
            adb shell dumpsys window displays | grep -E 'mCurrentFocus=|mFocusedApp=' || true
            sleep 1
        done
    ) > "$dest/focus-during.txt" &
    local focus_observer=$!
    local connected=(./gradlew :app:connectedDebugAndroidTest --console=plain)
    if [[ "${NOVAOS_SECURITY_COMPANION:-}" == final_four ]]; then
        connected=(bash scripts/run_novaos_security_connected.sh :app:connectedDebugAndroidTest --console=plain)
    fi
    "${connected[@]}" \
        "-Pandroid.testInstrumentationRunnerArguments.class=$selection" \
        "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$config" \
        -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid \
        -Pandroid.enableAdditionalTestOutput=true || status=$?
    kill "$focus_observer" 2>/dev/null || true
    wait "$focus_observer" 2>/dev/null || true
    if [[ -d "$reports" ]]; then
        cp -a "$reports/." "$dest/" || return 1
        python3 scripts/verify_selected_android1762.py "$dest" "$selection" > "$dest/accounting.txt" || status=1
    else
        status=1
    fi
    adb shell dumpsys window displays > "$dest/window-after.txt" || status=1
    adb shell dumpsys power > "$dest/power-after.txt" || status=1
    echo "$status" > "$dest/status.txt"
    return "$status"
}

gallery="$ns.CollectionDialogs1762Test#largeMediaListCanScrollAndSelectInDarkTheme"
privacy="$ns.PrivacyViewerRepair1751Test#screenshotPreferenceSurvivesRecreationAndBackgroundReturn"
hidden="$ns.core.browser.hidden.HiddenLibraryParcelPressure1762Test#maximalLibraryTraversesActualClaimedChildBinderWithoutTransactionTooLarge"
toolbar="$ns.ui.BrowserPolishTest#realPageScrollHidesThenRevealsChromeWithoutRecreatingWebView"
four="$gallery,$privacy,$hidden,$toolbar"
failed=0
case_run gallery "$gallery" || failed=1
case_run screenshot "$privacy" || failed=1
case_run hidden-settings "$hidden" || failed=1
case_run toolbar "$toolbar" || failed=1
case_run together "$four" || failed=1

# A preceding batch-7 test opens a synthetic external editor. Exercise its teardown and
# the screenshot-eligible recreation in the same app sandbox as the release suite.
editor="$ns.ExternalEditingLifecycle176Test#explicitEditorReturnRenewsOnlyUiAndOldHiddenIoStaysRevoked"
case_run editor-then-recreation "$editor,$privacy" || failed=1
# Exercise the preceding screenshot-lifecycle methods from the failing release batch, on one installation.
case_run privacy-lifecycle "$ns.PrivacyViewerRepair1751Test" || failed=1
if [[ "$FOUR_ORIGINAL" != true ]]; then
    case_run gallery-storage "$ns.CollectionDialogs1762Test,$ns.ui.GalleryPagingStabilityTest,$ns.core.vault.VaultDocumentRepositoryTest,$ns.core.hidden.HiddenRepositoryTest#encryptedSortAndDatesSurviveReconcileAndEmptyVaultInitialization,$ns.core.hidden.HiddenRepositoryTest#primaryCiphertextMetadataAndFavouriteRemainByteForByteUnchanged,$ns.core.hidden.HiddenRestoreAccessTest#collectionCoversPinsAndBulkMembershipRemainIndependentAcrossRestart" || failed=1
    case_run hidden-privacy "$ns.core.browser.hidden.HiddenBrowserIsolationTest,$ns.ui.HiddenBrowserCapturePolicy1762Test,$ns.core.browser.hidden.HiddenLibraryParcelPressure1762Test" || failed=1
    case_run browser-behavior "$ns.ui.BrowserPolishTest" || failed=1
    case_run launcher-guardian "$ns.launcher.LauncherHomeLibraryPager73UiTest#coverGuardianIsLeftOfHomeAndDoesNotExposeAnInboxOrDock,$ns.launcher.LauncherHomeLibraryPager73UiTest#foldGuardianDisplaysTheRealPanicSnapshotAndCanBeDisabled,$ns.launcher.GuardianInbox77UiTest#privateInboxStartsLockedEvenWhenArchiveContainsMessages" || failed=1
    # Use the same cover and inner sizes as the existing Hidden Space verification.
    if [[ "$list_cases" == false ]]; then
        adb shell wm density 320
        adb shell wm size 720x1600
    fi
    case_run cover "$four" || failed=1
    if [[ "$list_cases" == false ]]; then adb shell wm size 1768x2208; fi
    case_run inner "$four" || failed=1
fi
exit "$failed"
