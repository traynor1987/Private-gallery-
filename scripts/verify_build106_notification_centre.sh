#!/usr/bin/env bash
set -euo pipefail

package=uk.co.traynor.privategallery.hiddenprototype
namespace=uk.co.traynor.privategallery
evidence=app/build/notification-centre-evidence
mkdir -p "$evidence"
git rev-parse HEAD HEAD^{tree} > "$evidence/source.txt"
bash scripts/verify_android17_device.sh "$evidence"
trap 'adb logcat -d -b crash > "$evidence/crashes.txt" || true' EXIT
adb shell wm dismiss-keyguard
apk=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
sha256sum "$apk" "$tests" > "$evidence/apk-sha256.txt"
adb install --no-streaming "$apk"
adb install --no-streaming "$tests"
selection="$namespace.novaos2.NotificationCentreAndroid17Test,$namespace.launcher.LauncherHomeLibraryPager73UiTest#coverNotificationSwipeFromHomeHeaderKeepsHorizontalGuardianNavigation"
selection+=",$namespace.novaos2.ControlCentreAndroid17Test#innerGuardianSummaryOnlyExpandsCategoryExplanations"
selection+=",$namespace.novaos2.ControlCentreAndroid17Test#coverPrivacyReportsNovaOsGrantsAndUsesNativeFallback"
selection+=",$namespace.launcher.WhatsUpLauncherTest#notificationSwipeOpensAuthenticatedCentre"
owner_review="${NOVAOS106_OWNER_REVIEW:-false}"
countdown_only="${NOVAOS106_COUNTDOWN_ONLY:-false}"
expected=10
screens=()
if [[ "$countdown_only" == true ]]; then
    selection="$namespace.launcher.LauncherSanctuaryControls70Test#innerShowsCountdownAndPauseStateWithoutReplacingTheMode"
    expected=1
    screens=(sanctuary-premium-inner-countdown)
elif [[ "$owner_review" == true ]]; then
    selection+=",$namespace.novaos2.NovaUtilitiesApi37Test#innerStorageAndAppUsageUseReadableLightPremiumChrome"
    selection+=",$namespace.novaos2.NovaUtilitiesApi37Test#coverDiscoverOpensTheOwnerChecklist"
    selection+=",$namespace.launcher.LauncherSanctuaryControls70Test#innerShowsCountdownAndPauseStateWithoutReplacingTheMode"
    selection+=",$namespace.Build106OwnerWorkspaceReviewTest"
    expected=15
    screens=(storage-premium-inner discover-whats-new-cover sanctuary-premium-inner-countdown)
fi

runner_status=0
adb shell am instrument -w -r -e class "$selection" -e novaos106OwnerInterfaceReview "$owner_review" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$evidence/instrumentation.txt" || runner_status=$?

if (( ${#screens[@]} > 0 )); then
    mkdir -p "$evidence/screens"
    for picture in "${screens[@]}"; do
        if adb shell run-as "$package" test -s "cache/novaos2-captures/$picture.png"; then
            adb exec-out run-as "$package" cat "cache/novaos2-captures/$picture.png" > "$evidence/screens/$picture.png"
        fi
    done
fi
if [[ "$owner_review" == true && "$countdown_only" != true ]]; then
    private_images=$(mktemp -d "${RUNNER_TEMP:?}/novaos106-owner.XXXXXX")
    trap 'rm -rf -- "$private_images"; adb logcat -d -b crash > "$evidence/crashes.txt" || true' EXIT
    if adb shell run-as "$package" test -d cache/novaos106-owner-review; then
        while read -r filename; do
            [[ "$filename" =~ ^[a-z0-9-]+\.png$ ]] || continue
            adb exec-out run-as "$package" cat "cache/novaos106-owner-review/$filename" > "$private_images/$filename"
        done < <(adb shell run-as "$package" ls cache/novaos106-owner-review | tr -d '\r')
        tar -C "$private_images" -czf - . | openssl cms -encrypt -binary -aes-256-gcm \
            -outform DER -out "$evidence/owner-interface.cms" .github/fixtures/novaos106-owner-review.pem
    fi
fi

((runner_status == 0))
grep -Eq "^OK \($expected tests?\)[[:space:]]*$" "$evidence/instrumentation.txt"
! grep -Eq '^INSTRUMENTATION_STATUS_CODE: -[1-4][[:space:]]*$' "$evidence/instrumentation.txt"
if (( ${#screens[@]} > 0 )); then
    [[ $(find "$evidence/screens" -name '*.png' | wc -l) == "${#screens[@]}" ]]
fi
if [[ "$owner_review" == true && "$countdown_only" != true ]]; then
    [[ $(find "$private_images" -name '*.png' | wc -l) == 16 ]]
    [[ -s "$evidence/owner-interface.cms" ]]
fi
