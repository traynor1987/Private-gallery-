#!/usr/bin/env bash
# Run on a separately provisioned, disposable emulator for each group.
set -euo pipefail
[[ $# == 1 ]]
bash scripts/verify_novaos_whats_up_context.sh focused-offline
group=$1
selection=$(python3 -B scripts/novaos_build100_whats_up.py selection "$group")
serial=$(adb get-serialno | tr -d '\r')
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
export ANDROID_SERIAL=$serial
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$(adb shell getenforce | tr -d '\r')" == Enforcing ]]
avd=$(adb emu avd name | tr -d '\r' | head -n1)
[[ "$avd" == "novaos-whats-up-$group" ]]
root=app/build/novaos2/whats-up-focused
mkdir -p "$root"
git rev-parse HEAD HEAD^{tree} > "$root/source.txt"
out="$root/$group"
mkdir "$out"
printf '%s\n' "$serial" "$avd" > "$out/emulator.txt"
bash scripts/verify_android17_device.sh "$out"
app=app/build/outputs/apk/debug/app-debug.apk
test=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=$(python3 scripts/debug_apk_identity1762.py "$app")
[[ "$package" == uk.co.traynor.privategallery.hiddenprototype ]]
packages=$(adb shell pm list packages | tr -d '\r')
if grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' <<< "$packages"; then
    echo "Expected a fresh disposable app sandbox" >&2
    exit 1
fi
sha256sum "$app" "$test" > "$out/debug-inputs.sha256"
adb shell wm dismiss-keyguard
adb install --no-streaming "$app" | tee "$out/install-app.txt"
adb install --no-streaming "$test" | tee "$out/install-test.txt"
grep -Fxq Success "$out/install-app.txt"
grep -Fxq Success "$out/install-test.txt"
timeout 8m adb shell am instrument -w -r -e class "$selection" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" |
    tr -d '\r' | tee "$out/instrumentation.txt"
python3 -B scripts/novaos_build100_whats_up.py check-group "$group" "$out/instrumentation.txt"
sha256sum --check "$out/debug-inputs.sha256"
