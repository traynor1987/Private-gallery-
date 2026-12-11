#!/usr/bin/env bash
set -euo pipefail

job=${GITHUB_JOB:?}
bash scripts/verify_novaos_security_context.sh "$job"
export NOVAOS_SECURITY_COMPANION=$job
pkg=uk.co.traynor.privategallery.hiddenprototype
prepared=app/build/full99
focused=app/build/build101-focused-companion
final_four=app/build/build99-reproduction
comparison=app/build/build99-comparison

device() {
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    [[ "$(adb shell getenforce | tr -d '\r')" == Enforcing ]]
    bash scripts/verify_android17_device.sh "$1"
    cmp "$1/build-fingerprint.txt" security-inputs/app/build/full99/build-fingerprint.txt
    python3 -B scripts/novaos_security_shard_runtime.py verify-toolchain
    sha256sum --check "$prepared/debug-inputs.sha256"
}

wave_a() {
    bash scripts/run_novaos2_api37.sh --wave-a
    for path in app/build/novaos2/*; do
        cp -a "$path" "$focused/wave-a/"
    done
    adb exec-out run-as "$pkg" cat cache/novaos2-wave-a-timings.txt > "$focused/wave-a/wave-a-emulator-samples.txt"
}

focus_group() {
    local group=$1
    [[ "$job" == focused_api37 ]]
    local serial avd destination packages
    serial=$(adb get-serialno | tr -d '\r')
    [[ "$serial" =~ ^emulator-[0-9]+$ ]]
    export ANDROID_SERIAL=$serial
    avd=$(adb emu avd name | tr -d '\r' | head -n1)
    [[ "$avd" == "build101-focus-$group" ]]
    mkdir -p "$focused"
    git rev-parse HEAD HEAD^{tree} > "$focused/source.txt"
    destination="$focused/$group"
    mkdir "$destination"
    printf '%s\n' "$serial" "$avd" > "$destination/emulator.txt"
    device "$destination"
    packages=$(adb shell pm list packages | tr -d '\r')
    ! grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' <<< "$packages"
    python3 -B scripts/novaos_security_shard_runtime.py install > "$destination/installed-apks.txt"
    cp "$prepared/debug-inputs.sha256" "$destination/debug-inputs.sha256"
    if [[ "$group" == wave-a ]]; then
        wave_a
    else
        local selector
        selector=$(python3 -B scripts/novaos_security_companions.py "$group")
        adb shell wm dismiss-keyguard
        timeout 12m adb shell am instrument -w -r -e class "$selector" \
            "$pkg.test/androidx.test.runner.AndroidJUnitRunner" |
            tr -d '\r' > "$destination/instrumentation.txt"
    fi
    sha256sum --check "$prepared/debug-inputs.sha256"
}

start_vpn() {
    [[ "$job" == final_four ]]
    sudo apt-get update -qq
    sudo apt-get install -y -qq wireguard-tools tcpdump iptables python3-cryptography tor curl
    bash scripts/setup_hidden_vpn_fixture1762.sh
}

stop_vpn() {
    [[ "$job" == final_four ]]
    local status=0
    bash scripts/cleanup_hidden_vpn_fixture1762.sh || status=1
    mkdir -p "$final_four"
    local snapshot
    snapshot=$(sudo ip -o link show && sudo ip -o address show dev lo && sudo iptables-save) || status=1
    grep -E 'pg1762|203[.]0[.]113[.](10|11)(/32)?([[:space:]]|$)' <<< "$snapshot" > "$final_four/fixture-leftovers.txt" || [[ $? == 1 ]] || status=1
    [[ ! -s "$final_four/fixture-leftovers.txt" ]] || status=1
    printf '%s\n' "$status" > "$final_four/fixture-cleanup-status.txt"
    ((status == 0))
}

case "$job:${1:-}" in
    final_four:start-vpn) start_vpn ;;
    final_four:stop-vpn) stop_vpn ;;
    final_four:run)
        device "$final_four"
        FOUR_ORIGINAL=false bash scripts/run_build99_final_four.sh
        ;;
    focused_comparison:run)
        device "$comparison"
        PREPARE_FULLSCREEN=true VERIFY_FRESH_FIXTURES=true bash scripts/run_build99_focus_comparison.sh
        ;;
    focused_api37:wave-a|focused_api37:whats-up|focused_api37:guardian|focused_api37:intelligence)
        focus_group "$1"
        ;;
    *) exit 2 ;;
esac
