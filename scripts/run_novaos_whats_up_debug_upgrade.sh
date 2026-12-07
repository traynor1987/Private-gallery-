#!/usr/bin/env bash
set -euo pipefail
bash scripts/verify_novaos_whats_up_context.sh debug

baseline=d71feefd11e0d0472bb852b8b1541700c67df03c
root="$PWD"
work="$RUNNER_TEMP/whats-up-debug-upgrade"
out="$root/app/build/whats-up-debug-upgrade"
package=uk.co.traynor.privategallery.hiddenprototype
tools="$ANDROID_HOME/build-tools/36.0.0"
baseline_apk="$work/baseline/app/build/outputs/apk/debug/app-debug.apk"
candidate_apk="$work/candidate/app/build/outputs/apk/debug/app-debug.apk"
test_apk="$work/baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
records="$work/phase-records"
test_sources=app/src/androidTest/java/uk/co/traynor/privategallery

prepare() {
    mkdir "$work" "$work/baseline" "$work/candidate" "$records"
    mkdir -p "$out"
    [[ ! -e "$out/phase-receipts.json" && ! -e "$out/receipt.txt" ]]
    git merge-base --is-ancestor "$baseline" HEAD
    git archive "$baseline" | tar -x -C "$work/baseline"
    git archive HEAD | tar -x -C "$work/candidate"
    # Only the temporary debug builds receive the nominal release codes, keeping the isolated package and debug signer.
    python3 - "$work" <<'PY'
from pathlib import Path
import sys

work = Path(sys.argv[1])
for folder, code, name in (("baseline", 99, "2.0.0"), ("candidate", 100, "2.1.0")):
    gradle = work / folder / "app/build.gradle.kts"
    original = gradle.read_text()
    changes = {
        "output.versionCode.set(71)": f"output.versionCode.set({code})",
        'output.versionName.set("1.7.38.7-TEST-ONLY")': f'output.versionName.set("{name}")',
    }
    for old, new in changes.items():
        if original.count(old) != 1:
            raise ValueError(f"Unexpected debug version override in {folder}")
        original = original.replace(old, new, 1)
    gradle.write_text(original)
PY
    bash scripts/prime_gradle95_ci.sh
    (cd "$work/baseline" && bash .github/scripts/retry_gradle_plugin_resolution.sh &&
        ./gradlew assembleDebug --no-daemon --console=plain)
    sha256sum "$baseline_apk" > "$work/isolated-baseline.sha256"
    # Copy only the reviewed test files from the exact candidate archive. Keep one
    # baseline-compatible instrumentation build on both sides of the replacement.
    mkdir -p "$work/baseline/$test_sources/core/hidden" "$work/baseline/$test_sources/upgrade"
    cp "$work/candidate/scripts/fixtures/Build100HiddenUpgrade94Test.kt" \
        "$work/baseline/$test_sources/core/hidden/HiddenUpgrade94Test.kt"
    cp "$work/candidate/scripts/fixtures/Build100LauncherProcess70Test.kt" \
        "$work/baseline/$test_sources/launcher/LauncherProcess70Test.kt"
    cp "$work/candidate/scripts/fixtures/Build100InstalledApkWitness.kt" \
        "$work/baseline/$test_sources/upgrade/Build100InstalledApkWitness.kt"
    (cd "$work/baseline" && ./gradlew assembleDebugAndroidTest --no-daemon --console=plain)
    sha256sum --check "$work/isolated-baseline.sha256"
    (cd "$work/candidate" && bash .github/scripts/retry_gradle_plugin_resolution.sh &&
        ./gradlew assembleDebug --no-daemon --console=plain)
    "$tools/aapt2" dump badging "$baseline_apk" > "$out/baseline-badging.txt"
    "$tools/aapt2" dump badging "$candidate_apk" > "$out/candidate-badging.txt"
    grep -Fq "package: name='$package' versionCode='99' versionName='2.0.0'" "$out/baseline-badging.txt"
    grep -Fq "package: name='$package' versionCode='100' versionName='2.1.0'" "$out/candidate-badging.txt"
    for apk in "$baseline_apk" "$candidate_apk" "$test_apk"; do
        signer=$("$tools/apksigner" verify --verbose --print-certs "$apk")
        grep -Fxq 'Number of signers: 1' <<< "$signer"
        sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$signer"
    done > "$out/debug-signers.txt"
    [[ $(wc -l < "$out/debug-signers.txt") == 3 && $(sort -u "$out/debug-signers.txt" | wc -l) == 1 ]]
    grep -Eq '^[a-f0-9]{64}$' "$out/debug-signers.txt"
    sha256sum "$baseline_apk" "$candidate_apk" "$test_apk" > "$out/apks.sha256"
}

run_case() {
    python3 scripts/record_novaos_whats_up_upgrade.py "$out" "$records" phase "$1"
}

exercise() {
    ANDROID_SERIAL=$(adb get-serialno | tr -d '\r')
    [[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
    export ANDROID_SERIAL
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
    [[ "$(adb shell getenforce | tr -d '\r')" == Enforcing ]]
    [[ -z "$(adb shell pm list packages "$package" | tr -d '\r')" ]]
    sha256sum --check "$out/apks.sha256"
    adb install --no-streaming "$baseline_apk"
    adb install --no-streaming -t "$test_apk"
    run_case hidden-seed
    run_case launcher-seed
    adb install --no-streaming -r "$candidate_apk"
    run_case hidden-verify
    adb shell am force-stop --user 0 "$package"
    local pid_report pid_status=0
    pid_report=$(adb shell pidof "$package" 2>&1) || pid_status=$?
    [[ "$pid_status" == 1 && -z "${pid_report//$'\r'/}" ]]
    run_case hidden-restart
    run_case launcher-restart
    if adb install --no-streaming -r "$baseline_apk" > "$out/downgrade.txt" 2>&1; then
        echo "Android unexpectedly allowed the fixture downgrade" >&2
        exit 1
    fi
    grep -Fq INSTALL_FAILED_VERSION_DOWNGRADE "$out/downgrade.txt"
    adb shell dumpsys package "$package" | grep -E 'versionCode=100|versionName=2\.1\.0' > "$out/installed-version.txt"
    grep -Fq 'versionCode=100 ' "$out/installed-version.txt"
    grep -Fq 'versionName=2.1.0' "$out/installed-version.txt"
    python3 scripts/record_novaos_whats_up_upgrade.py "$out" "$records" assemble "$GITHUB_SHA" "$(git rev-parse HEAD^{tree})"
    printf 'source=%s\ntree=%s\nbaseline_source=%s\ntransport=disposable-debug-package-replacement\napi=37\nresult=PASS\n' \
        "$GITHUB_SHA" "$(git rev-parse HEAD^{tree})" "$baseline" > "$out/receipt.txt"
}

[[ $# == 1 ]]
case "$1" in
    prepare) prepare ;;
    exercise) exercise ;;
    *) exit 1 ;;
esac
