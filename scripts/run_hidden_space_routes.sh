#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true ]]
full_driver=false
if [[ "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos108-shard2-recovery-v2 ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos100-whats-up-pr-first-checks-v11 ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos100-whats-up-full.yml@* ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build101-security ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build102-security ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos-security-shards.yml@* ]]; then
    bash scripts/verify_novaos_fixture_context.sh hidden
    full_driver=true
elif [[ "${GITHUB_WORKFLOW:-}" == "NovaOS Build 99 full Android 17 security" ]]; then
    bash scripts/verify_novaos99_full_context.sh
    full_driver=true
elif [[ "${GITHUB_EVENT_NAME:-}" == push ]]; then
    [[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- &&
        "${GITHUB_WORKFLOW:-}" == "Hidden Space Android 17" && "${GITHUB_REF:-}" == refs/heads/main ]]
else
    [[ "${GITHUB_EVENT_NAME:-}" == pull_request && ( "${GITHUB_HEAD_REF:-}" == feature/novaos-hidden-space-apps || "${GITHUB_HEAD_REF:-}" == feature/novaos-hidden-workspace-ux ) &&
        "${GITHUB_BASE_REF:-}" == main ]]
fi
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
evidence=app/build/hidden-space/routes
fixture_evidence=app/build/hidden-vpn1762
mkdir -p "$evidence"
git rev-parse HEAD > "$evidence/source-sha.txt"
bash scripts/verify_android17_device.sh "$evidence"
apk=app/build/outputs/apk/debug/app-debug.apk
package=$(python3 scripts/debug_apk_identity1762.py "$apk")
sha256sum "$apk" > "$evidence/apk-sha256.txt"
# The Build 99 driver already set this viewport. Avoid restarting launcher
# layout immediately before the live-route tests on that same emulator.
if [[ "$full_driver" == true ]]; then
    [[ $(adb shell wm size | tr -d '\r' | awk 'END {print $NF}') == 1200x1800 ]]
    [[ $(adb shell wm density | tr -d '\r' | awk 'END {print $NF}') == 160 ]]
else
    adb shell wm size 1200x1800
    adb shell wm density 160
fi
bash scripts/reset_native_browser_evidence1762.sh "$package"

adb_cfg=/data/local/tmp/hidden-vpn1762.conf
trap 'adb shell rm -f "$adb_cfg" >/dev/null 2>&1 || true' EXIT
if [[ "${HIDDEN_SPACE_VPN_READY:-}" == true ]]; then
    adb push "$RUNNER_TEMP/private-gallery-vpn1762/client.conf" "$adb_cfg"
    adb shell chmod 600 "$adb_cfg"
fi

copy_result() {
    local name=$1
    local -a matches
    mapfile -d '' matches < <(find app/build/outputs/connected_android_test_additional_output -type f -name "$name" -print0)
    [[ ${#matches[@]} == 1 ]] || { echo "Expected one fresh Android result for $name" >&2; return 1; }
    cp "${matches[0]}" "$fixture_evidence/$name"
}

run_cases() {
    local label=$1 selection=$2 status=0
    shift 2
    local reports=app/build/outputs/androidTest-results/connected
    # Only discard previous generated test reports, after the layout suite has archived its results.
    rm -rf "$reports" app/build/outputs/connected_android_test_additional_output
    # A system launcher ANR covered the app during the Build 99 VPN and Tor cases.
    # Recover only that exact focused dialog, before collecting fresh packet evidence.
    if [[ "$full_driver" == true ]]; then
        local launcher_anr='mCurrentFocus=.*Application Not Responding: com\.google\.android\.apps\.nexuslauncher[}]'
        local focus
        focus=$(adb shell dumpsys window displays) || return 1
        if grep -Eq "$launcher_anr" <<< "$focus"; then
            grep -E "$launcher_anr" <<< "$focus" > "$evidence/$label-launcher-anr.txt"
            adb shell am force-stop com.google.android.apps.nexuslauncher || return 1
            adb shell wm dismiss-keyguard || return 1
            for observation in {1..15}; do
                focus=$(adb shell dumpsys window displays) || return 1
                if ! grep -Eq "$launcher_anr" <<< "$focus"; then break; fi
                [[ $observation != 15 ]] || return 1
                sleep 1
            done
        fi
    fi
    local gradle=(./gradlew)
    if [[ -n "${NOVAOS_SECURITY_SHARD:-}" ]]; then gradle=(bash scripts/run_novaos_security_connected.sh); fi
    "${gradle[@]}" :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=$selection" \
        -Pandroid.enableAdditionalTestOutput=true "$@" --stacktrace || status=$?
    if [[ -d "$reports" ]]; then
        cp -R "$reports" "$evidence/$label"
    fi
    local additional=app/build/outputs/connected_android_test_additional_output
    if [[ -d "$additional" ]]; then
        cp -R "$additional" "$evidence/$label-additional"
    fi
    python3 scripts/verify_selected_android1762.py "$evidence/$label" "$selection" | tee "$evidence/$label-cases.txt" || status=1
    return "$status"
}

read_packets() {
    sudo chmod a+r "$fixture_evidence/traffic.pcap"
    sudo tcpdump -tttt -nn -vv -X -r "$fixture_evidence/traffic.pcap" > "$fixture_evidence/packets.txt" 2>&1
}

namespace=uk.co.traynor.privategallery.core.browser.hidden
status=0
if [[ "${HIDDEN_SPACE_VPN_READY:-}" == true ]]; then
    vpn_cases="$namespace.HiddenVpnLive1762Test,$namespace.HiddenVpnNetworkLoss1762Test"
    if run_cases vpn "$vpn_cases" "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$adb_cfg" \
            -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid &&
        copy_result vpn-native-revocation1762-result.json && copy_result vpn-network-loss1762-result.json &&
        sudo chmod a+r "$fixture_evidence/events.jsonl" && read_packets; then
        python3 scripts/verify_hidden_vpn_fixture1762.py "$fixture_evidence" | tee "$evidence/vpn-packet-result.txt" || status=1
    else
        status=1
    fi
else
    echo 'Disposable WireGuard fixture was unavailable.' >&2
    status=1
fi

if [[ "${HIDDEN_SPACE_TOR_READY:-}" == true ]]; then
    python3 scripts/tor_clock1762.py > "$evidence/tor-clock-before.json"
    if run_cases tor "$namespace.NativeTorIsolation1762Test" \
            "-Pandroid.testInstrumentationRunnerArguments.hiddenOnionProbeUrl=${HIDDEN_ONION_PROBE_URL:?}" \
            "-Pandroid.testInstrumentationRunnerArguments.hiddenOnionProbeExpected=${HIDDEN_ONION_PROBE_EXPECTED:?}" &&
        copy_result native-tor1762-result.json && copy_result native-tor1762-lock.json &&
        python3 scripts/tor_clock1762.py > "$evidence/tor-clock-after.json" && read_packets; then
        onion="$RUNNER_TEMP/private-gallery-onion-probe"
        python3 scripts/verify_native_tor1762.py "$fixture_evidence" "$onion" --require-production-lock --clock-directory "$evidence" |
            tee "$evidence/tor-packet-result.txt" || status=1
        cp "$onion/interactive-events.jsonl" "$evidence/tor-live-server-events.jsonl"
    else
        status=1
    fi
else
    echo 'Controlled Tor onion fixture was unavailable.' >&2
    status=1
fi
exit "$status"
