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
adb shell am instrument -w -r -e class "$selection" "$package.test/androidx.test.runner.AndroidJUnitRunner" \
    | tee "$evidence/instrumentation.txt"
grep -Eq '^OK \(10 tests\)[[:space:]]*$' "$evidence/instrumentation.txt"
! grep -Eq '^INSTRUMENTATION_STATUS_CODE: -[1-4][[:space:]]*$' "$evidence/instrumentation.txt"
