#!/usr/bin/env bash
# Isolated recipient of the shared Build 101 debug APKs and case plan.
set -euo pipefail

out=app/build/full99
debug=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
config=/data/local/tmp/hidden-vpn1762.conf
reports=app/build/outputs/androidTest-results/connected/debug
additional=app/build/outputs/connected_android_test_additional_output
avd=build101-security

fixture_tools() {
    sudo apt-get update -qq
    sudo apt-get install -y -qq wireguard-tools tcpdump iptables python3-cryptography python3-venv tor curl
    python3 -m venv "$RUNNER_TEMP/build99-fixture-python"
    "$RUNNER_TEMP/build99-fixture-python/bin/python" -m pip install --disable-pip-version-check cryptography==50.0.2
    echo "$RUNNER_TEMP/build99-fixture-python/bin" >> "$GITHUB_PATH"
    export PATH="$RUNNER_TEMP/build99-fixture-python/bin:$PATH"
    bash scripts/setup_hidden_vpn_fixture1762.sh
    local status=0
    python3 scripts/ci_onion_probe.py --evidence179 || status=$?
    if ((status != 0)); then
        # Preserve the Build 100 bounded retry for descriptor publication.
        python3 scripts/ci_onion_probe.py --stop
        sleep 15
        python3 scripts/ci_onion_probe.py --evidence179
    fi
}

build() {
    local -a build_args=()
    if [[ "$GITHUB_REF" == refs/heads/review/novaos-build109-certified-security-v3 || "$GITHUB_REF" == refs/heads/review/novaos-build111-certified-security-v4 || "$GITHUB_REF" == refs/heads/review/novaos-build112-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build113-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
        bash scripts/prepare_novaos107_security_approved_inputs.sh check
        [[ -d "${NOVAOS107_APPROVED_ASSET_ROOT:?Missing approved source assets}" && ! -L "$NOVAOS107_APPROVED_ASSET_ROOT" ]]
        [[ -f "${NOVAOS107_EXACT_ORT_AAR:?Missing approved exact ORT runtime}" && ! -L "$NOVAOS107_EXACT_ORT_AAR" ]]
        # Reuse the exact compiler allocation proven by V23 focused qualification
        # (50927712193) and unsigned package verification (51022078787).
        # Runner-only settings: preserve product gradle.properties and all tasks.
        build_args=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8"
                    -Pkotlin.compiler.execution.strategy=in-process --max-workers=2
                    verifyReleasePhotoModelAdmission "-PnovaPhotoModelApprovedAssets=$NOVAOS107_APPROVED_ASSET_ROOT"
                    "-PnovaPhotoOwnedRuntimeAar=$NOVAOS107_EXACT_ORT_AAR")
    fi
    bash scripts/prime_gradle95_ci.sh
    init="$RUNNER_TEMP/novaos100-compose-seed.gradle"
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$init"
    ./gradlew --init-script "$init" "${build_args[@]}" testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest \
        -Pkotlin.incremental=false --no-daemon --console=plain 2>&1 | tee "$out/gradle-build.txt"
    apk=app/build/outputs/apk/debug/app-debug.apk
    python3 scripts/debug_apk_identity1762.py "$apk" > app/build/full99/debug-package.txt
    "$ANDROID_HOME/build-tools/36.0.0/aapt2" dump badging "$apk" > app/build/full99/debug-apk-badging.txt
    python3 scripts/verify_backup_exclusions.py --apk "$apk" --aapt2 "$ANDROID_HOME/build-tools/36.0.0/aapt2"
    if [[ "$GITHUB_REF" == refs/heads/review/novaos-build109-certified-security-v3 || "$GITHUB_REF" == refs/heads/review/novaos-build111-certified-security-v4 || "$GITHUB_REF" == refs/heads/review/novaos-build112-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build113-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
        # Preserve the legacy tracked-weight, size and LFS-pointer exclusions.
        # Builds 109 and 111 admit exactly two reviewed photo models, not arbitrary APK weights.
        python3 -B scripts/verify_local_ai_distribution.py
        python3 -B scripts/photointelligence/verify_packaged_models.py "$apk" "$NOVAOS107_EXACT_ORT_AAR" > "$out/photo-package-verification.json"
        python3 -B scripts/novaos_build107_package_receipt.py "$apk" "$out/photo-package-verification.json"
    else
        python3 scripts/verify_local_ai_distribution.py "$apk"
    fi
    python3 scripts/verify_hidden_tor_distribution.py "$apk" app/build/full99/tor-distribution.json
    python3 scripts/verify_evidence179_distribution.py "$apk" x86_64 app/build/full99/ocr-distribution.json
    "$ANDROID_HOME/build-tools/36.0.0/zipalign" -c -P 16 -v 4 "$apk" > app/build/full99/debug-alignment.txt
    sha256sum "$apk" app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > app/build/full99/debug-inputs.sha256
    if [[ "$GITHUB_REF" == refs/heads/review/novaos-build109-certified-security-v3 || "$GITHUB_REF" == refs/heads/review/novaos-build111-certified-security-v4 || "$GITHUB_REF" == refs/heads/review/novaos-build112-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build113-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
        bash scripts/run_novaos_security_connected.sh --verify-task-graph 2>&1 | tee -a "$out/gradle-build.txt"
        python3 -B scripts/novaos107_connected_classes.py pack
    fi
}

host_checks() {
    {
      bash scripts/check_camera.sh
      bash scripts/check_hidden_foundation.sh
      bash scripts/check_hidden_browser.sh
      bash scripts/check_video_container.sh
      bash scripts/check_home2_host.sh
      bash scripts/check_private_apps178.sh
      bash scripts/check_backup_schedule_host.sh
      bash scripts/check_evidence179.sh
      bash scripts/check_evidence179_ai_json.sh
      bash scripts/check_evidence179_archive.sh
      bash scripts/verify_production_vpn_path.sh
      bash scripts/verify_socks_stage_diagnostics.sh
      bash scripts/verify_tor_control_events.sh
      bash scripts/verify_controlled_onion_readiness.sh
      bash scripts/no_secret_scan.sh
      python3 scripts/verify_backup_exclusions.py
      local version_context=owner-repair-build101
      if [[ "$GITHUB_REF" == refs/heads/review/novaos-build102-security ]]; then
          version_context=wave-b-build102
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build103-security ]]; then
          version_context=wave-b-build103
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build104-security ]]; then
          version_context=build104
      fi
      if [[ "$GITHUB_REF" == refs/heads/review/novaos-build106-final-recovery-security ]]; then
          python3 -B scripts/novaos_build106_scope.py
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
          python3 -B scripts/novaos_build114_scope.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts -p verify_novaos107_retained_inventory_test.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build111_collector.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos111_recipient_ocr.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build114_coverage.py
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build113-certified-security-v1 ]]; then
          python3 -B scripts/novaos_build113_scope.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts -p verify_novaos107_retained_inventory_test.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build111_collector.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos111_recipient_ocr.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build113_coverage.py
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build112-certified-security-v1 ]]; then
          python3 -B scripts/novaos_build112_scope.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts -p verify_novaos107_retained_inventory_test.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build111_collector.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos111_recipient_ocr.py
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build111-certified-security-v4 ]]; then
          # Recheck the exact 111 frozen scope against the preceding authenticated receipt.
          python3 -B scripts/novaos_build111_scope.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts -p verify_novaos107_retained_inventory_test.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_build111_collector.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos111_recipient_ocr.py
      elif [[ "$GITHUB_REF" == refs/heads/review/novaos-build109-certified-security-v3 ]]; then
          # Recheck frozen scope against the already authenticated collector receipt.
          python3 -B scripts/novaos_build109_scope.py
          PYTHONPATH=scripts python3 -m unittest discover -s scripts -p verify_novaos107_retained_inventory_test.py
      else
          python3 scripts/verify_sanctuary_browser_scope.py --version-context "$version_context"
      fi
      PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts/tests -p test_novaos99_full_evidence.py
      PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts/tests -p test_build99_broad_batches.py
      PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts/tests -p test_ci_onion_probe_recovery.py
      PYTHONPATH=scripts python3 -m unittest discover -s scripts/tests -p test_novaos_security_shard_wiring.py
      node --test scripts/tests/*.test.cjs
    } 2>&1 | tee app/build/full99/host-security.txt
}

stock_home_preflight() {
    local launcher=com.google.android.apps.nexuslauncher
    local recovered=false home_ready=false focus power
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    for attempt in {1..30}; do
        focus=$(adb shell dumpsys window displays | tr -d '\r' | awk '/mCurrentFocus=/ { print }')
        power=$(adb shell dumpsys power | tr -d '\r' | awk '/^[[:space:]]*mWakefulness=/ { print }')
        if [[ "$focus" == *"Application Not Responding: $launcher}"* && "$recovered" == false ]]; then
            recovered=true
            adb shell am force-stop --user current "$launcher"
            adb shell am start --user current -a android.intent.action.MAIN -c android.intent.category.HOME -p "$launcher"
        elif [[ "$focus" == *'Application Not Responding'* ]]; then
            echo "Unexpected or persistent emulator ANR before Build 99 security batch: $focus" >&2
            return 1
        elif [[ "$focus" == *" u0 $launcher/"* && "$power" == *'mWakefulness=Awake'* ]]; then
            home_ready=true
            break
        elif ((attempt == 1)); then
            adb shell input keyevent KEYCODE_HOME
        fi
        sleep 1
    done
    [[ "$home_ready" == true ]]
}


device_cleanup() {
    local status=$?
    trap - EXIT
    adb shell rm -f "$config" || status=1
    if ((status != 0)); then
        adb logcat -d -b crash > "$out/runtime-crash.raw" || true
        python3 scripts/sanitize_android_crash_log.py "$out/runtime-crash.raw" "$out/runtime-crash.txt" || true
        rm -f "$out/runtime-crash.raw"
    fi
    printf '%s\n' "$status" > "$out/runtime-exit-status.txt"
    exit "$status"
}

device_before() {
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    bash scripts/verify_android17_device.sh "$out"
    adb shell wm size 1200x1800
    adb shell wm density 160
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    adb shell settings put secure immersive_mode_confirmations confirmed
    [[ $(adb shell settings get secure immersive_mode_confirmations | tr -d '\r') == confirmed ]]
    if [[ "$GITHUB_REF" == refs/heads/review/novaos-build111-certified-security-v4 || "$GITHUB_REF" == refs/heads/review/novaos-build112-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build113-certified-security-v1 || "$GITHUB_REF" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
        adb shell settings put secure show_ime_with_hard_keyboard 1
        [[ $(adb shell settings get secure show_ime_with_hard_keyboard | tr -d '\r') == 1 ]]
    fi
    python3 scripts/verify_android17_media_environment.py "$out/media-before.json"
    python3 scripts/ci_emulator_storage.py "$out/storage-before.json" --avd "$avd" --require-budget
    sha256sum --check "$out/debug-inputs.sha256"
}

device_after() {
    python3 scripts/verify_android17_media_environment.py "$out/media-after.json"
    python3 scripts/ci_emulator_storage.py "$out/storage-after.json" --avd "$avd"
    sha256sum --check "$out/debug-inputs.sha256"
}

discover() {
    trap device_cleanup EXIT
    python3 -B scripts/novaos_security_shard_runtime.py capture-toolchain
    device_before
    python3 scripts/verify_build99_arm64_runtime.py docs/novaos2/review/tor-release-provenance.json "$out/arm64"
    python3 -B scripts/novaos_security_shard_runtime.py install
    stock_home_preflight
    adb shell am instrument -w -r -e log true "$runner" > "$out/discovery.txt"
    device_after
}

broad_batches() {
    adb push "$RUNNER_TEMP/private-gallery-vpn1762/client.conf" "$config"
    adb shell chmod 600 "$config"
    python3 scripts/ci_emulator_storage.py "$out/storage-before-broad.json" --avd "$avd" --require-budget
    python3 scripts/ci_onion_probe.py --verify full
    local broad_status=0 batch=0 selection dest status
    local -a selections
    mapfile -t selections < "$out/broad-batches.txt"
    for selection in "${selections[@]}"; do
        batch=$((batch + 1))
        dest="$out/broad-results/batch-$batch"
        mkdir -p "$dest"
        adb shell wm size 1200x1800
        adb shell wm density 160
        adb shell input keyevent KEYCODE_WAKEUP
        adb shell wm dismiss-keyguard
        adb install --no-streaming -r "$debug"
        [[ $(adb shell pm clear "$app_id" | tr -d '\r') == Success ]]
        stock_home_preflight
        rm -rf "$reports" "$additional"
        status=0
        python3 scripts/build99_tor_origin.py begin "$selection" "$dest"
        if [[ -f "$dest/origin-begin.json" ]]; then
            adb shell input keyevent KEYCODE_WAKEUP
            adb shell wm dismiss-keyguard
        fi
        bash scripts/run_android_instrumentation_with_diagnostics.sh \
            "-Pandroid.testInstrumentationRunnerArguments.class=$selection" \
            "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$config" \
            -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid \
            -Pandroid.testInstrumentationRunnerArguments.hiddenTorControlDiagnostics=true \
            -Pandroid.enableAdditionalTestOutput=true || status=$?
        if [[ -d "$reports" ]]; then cp -a "$reports/." "$dest/"; else status=1; fi
        python3 scripts/build99_tor_origin.py end "$selection" "$dest" || status=1
        printf '%s\n' "$status" > "$dest/gradle-status.txt"
        if ((status != 0)); then broad_status=1; fi
    done
    ((broad_status == 0 && batch > 0))
}

run_probe() {
    [[ "$GITHUB_JOB" == recipient_probe && "$GITHUB_RUN_ATTEMPT" == 1 ]]
    trap device_cleanup EXIT
    python3 -B scripts/novaos_security_shard_runtime.py verify-toolchain
    device_before
    python3 -B scripts/novaos_security_shard_runtime.py install
    stock_home_preflight
    python3 -B scripts/novaos107_recipient_probe.py select
    broad_batches
    device_after
}

run_shard() {
    trap device_cleanup EXIT
    python3 -B scripts/novaos_security_shard_runtime.py verify-toolchain
    device_before
    python3 -B scripts/novaos_security_shard_runtime.py install
    stock_home_preflight
    fixture=$(python3 -B scripts/novaos_security_shard_runtime.py select)
    case "$fixture" in
        native-routes|evidence-locker|process-restarts|sms-role|guardian|'') ;;
        *) echo "Invalid authenticated shard fixture selector" >&2; return 1 ;;
    esac
    if [[ "$fixture" == native-routes ]]; then
        python3 scripts/ci_onion_probe.py --verify preflight
        HIDDEN_SPACE_VPN_READY=true HIDDEN_SPACE_TOR_READY=true bash scripts/run_hidden_space_routes.sh
    fi
    broad_batches
    case "$fixture" in
        native-routes|'') ;;
        evidence-locker)
            # The route trace owns a new WireGuard capture, isolated from broad traffic.
            bash scripts/cleanup_hidden_vpn_fixture1762.sh
            mv -T app/build/hidden-vpn1762 "$out/broad-vpn-observations"
            mv -T "$RUNNER_TEMP/private-gallery-vpn1762" "$RUNNER_TEMP/build101-broad-vpn-state"
            mkdir -p app/build/evidence179
            python3 - <<'PY_CAPTURE'
import json
from pathlib import Path
import time
with Path("app/build/evidence179/capture-start.json").open("x") as output:
    json.dump({"epoch": time.time()}, output)
PY_CAPTURE
            bash scripts/setup_hidden_vpn_fixture1762.sh
            bash scripts/run_evidence179.sh
            ;;
        process-restarts)
            python3 -B scripts/novaos_security_shard_runtime.py install
            bash scripts/run_hidden_process_fixtures.sh
            bash scripts/run_launcher70_restart.sh
            python3 scripts/run_backup_restart62.py
            ;;
        sms-role)
            # Gradle uninstalls both debug packages after the broad instrumentation batches.
            python3 -B scripts/novaos_security_shard_runtime.py install | tee "$out/sms-role-install.txt"
            adb shell input keyevent KEYCODE_WAKEUP
            adb shell wm dismiss-keyguard
            adb shell am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME \
                -p com.google.android.apps.nexuslauncher > "$out/sms-role-home.txt"
            if ! stock_home_preflight; then
                echo "Stock Home did not regain focus before the SMS role fixture" >&2
                adb shell dumpsys window displays | awk '/mCurrentFocus=/ { print }' >> "$out/sms-role-home.txt"
                return 1
            fi
            python3 -B scripts/novaos_security_sms_role.py "$out/sms-role"
            ;;
        guardian)
            bash scripts/run_guardian_notification_pipeline93.sh
            adb shell wm size 1200x1800
            adb shell wm density 160
            bash scripts/run_guardian_notification_pipeline93.sh GuardianFoldNotificationTest guardian-fold-notification
            ;;
        *) exit 1 ;;
    esac
    device_after
}

remove_fixtures() {
    local status=0
    if [[ -f app/build/evidence179/capture-start.json ]]; then
        bash scripts/cleanup_evidence179_routes.sh || status=1
    else
        python3 scripts/ci_onion_probe.py --stop || status=1
        bash scripts/cleanup_hidden_vpn_fixture1762.sh || status=1
    fi
    printf '%s\n' "$status" > "$out/fixture-cleanup-status.txt"
    ((status == 0))
}

case "${1:-}" in
    build|host_checks|discover) bash scripts/verify_novaos_security_context.sh prepare ;;
    fixture_tools|run_probe|run_shard|remove_fixtures) bash scripts/verify_novaos_security_context.sh shard ;;
    *) exit 2 ;;
esac
mkdir -p "$out"
if [[ "$1" == discover || "$1" == run_shard || "$1" == run_probe ]]; then
    app_id=$(python3 scripts/debug_apk_identity1762.py "$debug")
    [[ "$app_id" == uk.co.traynor.privategallery.hiddenprototype ]]
    runner=$app_id.test/androidx.test.runner.AndroidJUnitRunner
fi
"$1"

