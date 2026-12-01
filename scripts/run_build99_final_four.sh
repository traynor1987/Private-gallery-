#!/usr/bin/env bash
# Reproduce the four failed methods on the real disposable VPN fixture, then run them in one process.
set -euo pipefail
out="$PWD/app/build/build99-reproduction"
package=uk.co.traynor.privategallery.hiddenprototype
ns=uk.co.traynor.privategallery
config=/data/local/tmp/hidden-vpn1762.conf
apk=app/build/outputs/apk/debug/app-debug.apk
reports=app/build/outputs/androidTest-results/connected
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

case_run() {
    local name=$1 selection=$2 status=0
    local dest="$out/$name"
    mkdir "$dest"
    adb shell wm size > "$dest/display.txt"
    adb shell wm density >> "$dest/display.txt"
    echo "$selection" > "$dest/selection.txt"
    adb install --no-streaming -r "$apk" || return 1
    [[ $(adb shell pm clear "$package" | tr -d '\r') == Success ]] || return 1
    rm -rf "$reports" app/build/outputs/connected_android_test_additional_output
    ./gradlew :app:connectedDebugAndroidTest --console=plain \
        "-Pandroid.testInstrumentationRunnerArguments.class=$selection" \
        "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$config" \
        -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid \
        -Pandroid.enableAdditionalTestOutput=true || status=$?
    if [[ -d "$reports" ]]; then
        cp -a "$reports/." "$dest/" || return 1
        python3 scripts/verify_selected_android1762.py "$dest" "$selection" > "$dest/accounting.txt" || status=1
    else
        status=1
    fi
    echo "$status" > "$dest/status.txt"
    return "$status"
}

gallery="$ns.CollectionDialogs1762Test#largeMediaListCanScrollAndSelectInDarkTheme"
privacy="$ns.PrivacyViewerRepair1751Test#screenshotPreferenceSurvivesRecreationAndBackgroundReturn"
hidden="$ns.core.browser.hidden.HiddenLibraryParcelPressure1762Test#maximalLibraryTraversesActualClaimedChildBinderWithoutTransactionTooLarge"
toolbar="$ns.ui.BrowserPolishTest#realPageScrollHidesThenRevealsChromeWithoutRecreatingWebView"
four="$gallery,$privacy,$hidden,$toolbar"
editor="$ns.ExternalEditingLifecycle176Test#explicitEditorReturnRenewsOnlyUiAndOldHiddenIoStaysRevoked"
failed=0
if [[ "${PROTECTION_AUDIT:-false}" == true ]]; then
    case_run candidate-hidden "$hidden" || failed=1
    case_run candidate-four "$four" || failed=1

    # Compare against the authentic Build 97 source in a disposable checkout. Only
    # instrumentation files are overlaid. These observations cannot satisfy a release gate.
    candidate=$PWD
    baseline=6b7f1bbe40db3f213ff087833f37e05954e1c792
    original=acda0237e33a01250e61b3cf70632135849de939
    reference="$RUNNER_TEMP/build97-feature-reference"
    test_root=app/src/androidTest/java/uk/co/traynor/privategallery
    test "$(git rev-parse 'refs/tags/v1.7.51^{commit}')" = "$baseline"
    git worktree add --detach "$reference" "$baseline"
    cd "$reference"
    for file in CollectionDialogs1762Test.kt PrivacyViewerRepair1751Test.kt ExternalEditingLifecycle176Test.kt core/browser/hidden/HiddenLibraryParcelPressure1762Test.kt; do
        git show "$original:$test_root/$file" > "$test_root/$file"
    done
    for file in ui/BrowserNoticeFixture.kt ui/BrowserPolishTest.kt; do
        cp "$candidate/$test_root/$file" "$test_root/$file"
    done
    git diff --exit-code "$baseline" -- . ':!app/src/androidTest'
    git rev-parse HEAD 'HEAD^{tree}' HEAD:app/src/main > "$out/build97-source.txt"
    sha256sum "$test_root/CollectionDialogs1762Test.kt" "$test_root/PrivacyViewerRepair1751Test.kt" \
        "$test_root/ExternalEditingLifecycle176Test.kt" "$test_root/core/browser/hidden/HiddenLibraryParcelPressure1762Test.kt" \
        "$test_root/ui/BrowserNoticeFixture.kt" "$test_root/ui/BrowserPolishTest.kt" > "$out/build97-harness.sha256"
    ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -Pkotlin.incremental=false --console=plain
    sha256sum "$apk" app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > "$out/build97-apks.sha256"
    test "$(python3 scripts/debug_apk_identity1762.py "$apk")" = "$package"
    case_run build97-four "$four" || failed=1
    case_run build97-editor-recreation "$editor,$privacy" || failed=1
    adb shell wm density 320
    adb shell wm size 720x1600
    case_run build97-toolbar-cover "$toolbar" || failed=1
    adb shell wm size 1768x2208
    case_run build97-toolbar-inner "$toolbar" || failed=1
    exit "$failed"
fi
case_run gallery "$gallery" || failed=1
case_run screenshot "$privacy" || failed=1
case_run hidden-settings "$hidden" || failed=1
case_run toolbar "$toolbar" || failed=1
case_run together "$four" || failed=1

# A preceding batch-7 test opens a synthetic external editor. Exercise its teardown and
# the screenshot-eligible recreation in the same app sandbox as the release suite.
case_run editor-then-recreation "$editor,$privacy" || failed=1
# Exercise the preceding screenshot-lifecycle methods from the failing release batch, on one installation.
case_run privacy-lifecycle "$ns.PrivacyViewerRepair1751Test" || failed=1
if [[ "$FOUR_ORIGINAL" != true ]]; then
    case_run gallery-storage "$ns.CollectionDialogs1762Test,$ns.ui.GalleryPagingStabilityTest,$ns.core.vault.VaultDocumentRepositoryTest,$ns.core.hidden.HiddenRepositoryTest#encryptedSortAndDatesSurviveReconcileAndEmptyVaultInitialization,$ns.core.hidden.HiddenRepositoryTest#primaryCiphertextMetadataAndFavouriteRemainByteForByteUnchanged,$ns.core.hidden.HiddenRestoreAccessTest#collectionCoversPinsAndBulkMembershipRemainIndependentAcrossRestart" || failed=1
    case_run hidden-privacy "$ns.core.browser.hidden.HiddenBrowserIsolationTest,$ns.ui.HiddenBrowserCapturePolicy1762Test,$ns.core.browser.hidden.HiddenLibraryParcelPressure1762Test" || failed=1
    case_run browser-behavior "$ns.ui.BrowserPolishTest" || failed=1
    case_run launcher-guardian "$ns.launcher.LauncherHomeLibraryPager73UiTest#coverGuardianIsLeftOfHomeAndDoesNotExposeAnInboxOrDock,$ns.launcher.LauncherHomeLibraryPager73UiTest#foldGuardianDisplaysTheRealPanicSnapshotAndCanBeDisabled,$ns.launcher.GuardianInbox77UiTest#privateInboxStartsLockedEvenWhenArchiveContainsMessages" || failed=1
    # Use the same cover and inner sizes as the existing Hidden Space verification.
    adb shell wm density 320
    adb shell wm size 720x1600
    case_run cover "$four" || failed=1
    adb shell wm size 1768x2208
    case_run inner "$four" || failed=1
fi
exit "$failed"
