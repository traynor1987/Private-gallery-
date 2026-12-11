#!/usr/bin/env bash
# Disposable debug app and instrumentation only. The published product stays untouched.
set -euo pipefail
umask 077
python3 -B scripts/novaos_build102_debug_upgrade.py context
baseline=c0c0cabe9f19f43da94cccd93d8e228ac738597e
work="${RUNNER_TEMP:?}/build102-debug-upgrade"
out="$PWD/app/build/build102-debug-upgrade"
package=uk.co.traynor.privategallery.hiddenprototype
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
baseline_apk="$work/baseline/app/build/outputs/apk/debug/app-debug.apk"
candidate_apk="$work/candidate/app/build/outputs/apk/debug/app-debug.apk"
test_apk="$work/baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
records="$work/phase-records"

prepare() {
    test -s "$out/focused-preview.json"
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    local init="$RUNNER_TEMP/novaos100-compose-seed.gradle"
    mkdir "$work" "$work/baseline" "$work/candidate" "$records"
    git --no-replace-objects archive "$baseline" | tar -x -C "$work/baseline"
    git --no-replace-objects archive "$NOVAOS_BUILD102_SOURCE" | tar -x -C "$work/candidate"
    python3 -B scripts/novaos_build102_debug_upgrade.py prepare-sources "$work"
    (cd "$work/baseline" && bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$init" &&
        ./gradlew --init-script "$init" assembleDebug --no-daemon --console=plain)
    sha256sum "$baseline_apk" > "$work/isolated-baseline.sha256"
    python3 -B scripts/novaos_build102_debug_upgrade.py fixture "$work"
    (cd "$work/baseline" && ./gradlew --init-script "$init" assembleDebugAndroidTest --no-daemon --console=plain)
    sha256sum --check --status "$work/isolated-baseline.sha256"
    (cd "$work/candidate" && bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$init" &&
        ./gradlew --init-script "$init" assembleDebug -PnovaosBuild102Preview=true --no-daemon --console=plain)
    "$tools/aapt2" dump badging "$baseline_apk" > "$out/baseline-badging.txt"
    "$tools/aapt2" dump badging "$candidate_apk" > "$out/candidate-badging.txt"
    "$tools/aapt2" dump badging "$test_apk" > "$out/test-badging.txt"
    "$tools/aapt" dump xmltree "$test_apk" AndroidManifest.xml > "$out/test-manifest.txt"
    grep -Fq "package: name='$package' versionCode='101' versionName='2.1.1'" "$out/baseline-badging.txt"
    grep -Fq "package: name='$package' versionCode='102' versionName='2.2.0-TEST-ONLY'" "$out/candidate-badging.txt"
    grep -Fq "package: name='$package.test'" "$out/test-badging.txt"
    grep -Fq "=\"$package\"" "$out/test-manifest.txt"
    for apk in "$baseline_apk" "$candidate_apk" "$test_apk"; do
        local signer
        signer=$("$tools/apksigner" verify --verbose --print-certs "$apk")
        grep -Fxq 'Number of signers: 1' <<< "$signer"
        sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$signer"
    done > "$out/debug-signers.txt"
    [[ $(wc -l < "$out/debug-signers.txt") == 3 && $(sort -u "$out/debug-signers.txt" | wc -l) == 1 ]]
    grep -Eq '^[a-f0-9]{64}$' "$out/debug-signers.txt"
    if grep -Fxq 94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17 "$out/debug-signers.txt"; then
        echo 'Original production certificate refused in the debug upgrade' >&2
        return 1
    fi
    sha256sum "$baseline_apk" "$candidate_apk" "$test_apk" > "$out/apks.sha256"
}

record() {
    python3 -B scripts/record_novaos_whats_up_upgrade.py "$out" "$records" --workspace build102-debug-upgrade "$@"
}

exercise() {
    ANDROID_SERIAL=$(adb get-serialno | tr -d '\r')
    [[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
    export ANDROID_SERIAL
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
    [[ "$(adb shell getenforce | tr -d '\r')" == Enforcing ]]
    [[ -z "$(adb shell pm list packages "$package" | tr -d '\r')" ]]
    sha256sum --check --status "$out/apks.sha256"
    adb install --no-streaming "$baseline_apk"
    adb install --no-streaming -t "$test_apk"
    record phase hidden-seed
    record phase launcher-seed
    adb install --no-streaming -r "$candidate_apk"
    record phase hidden-verify
    adb shell am force-stop --user 0 "$package"
    local pid_report pid_status=0
    pid_report=$(adb shell pidof "$package" 2>&1) || pid_status=$?
    [[ "$pid_status" == 1 && -z "${pid_report//$'\r'/}" ]]
    printf '{"package":"%s","operation":"force-stop","pidof_exit":1,"pidof_stdout":""}\n' "$package" > "$out/restart.json"
    record phase hidden-restart
    record phase launcher-restart
    if adb install --no-streaming -r "$baseline_apk" > "$out/downgrade.txt" 2>&1; then
        echo 'Android unexpectedly allowed the debug fixture downgrade' >&2
        return 1
    fi
    grep -Fq INSTALL_FAILED_VERSION_DOWNGRADE "$out/downgrade.txt"
    adb shell dumpsys package "$package" | grep -E '^[[:space:]]*(versionCode=|versionName=)' > "$out/installed-version.txt"
    record assemble "$NOVAOS_BUILD102_SOURCE" "$NOVAOS_BUILD102_TREE"
}

[[ $# == 1 ]]
case "$1" in
    prepare) prepare ;;
    exercise) exercise ;;
    *) exit 1 ;;
esac
