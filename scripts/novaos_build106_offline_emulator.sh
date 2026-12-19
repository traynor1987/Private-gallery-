#!/usr/bin/env bash
# Launch the emulator AND its private ADB daemon inside a loopback-only Linux network namespace.
set -euo pipefail
umask 077
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
mode=${1:?}
[[ "$mode" == preflight || "$mode" == exercise || "$mode" == focus ]]
avd=novaos106-disposable-offline
sdk=${ANDROID_HOME:?}
export PATH="$sdk/platform-tools:$sdk/emulator:$PATH"
test -x "$sdk/platform-tools/adb"
test -x "$sdk/emulator/emulator"
root=${RUNNER_TEMP:?}/nova106-offline
if [[ ${2:-} == inner ]]; then
    python3 -B scripts/novaos_build106_offline.py
    export ANDROID_SERIAL=emulator-5554
    adb start-server
    "$sdk/emulator/emulator" -avd "$avd" -port 5554 -cores 4 -memory 4096 \
      -no-window -gpu software -no-snapshot -noaudio -no-boot-anim -feature -HardwareDecoder \
      >"$root/emulator.log" 2>&1 &
    emulator_pid=$!
    trap 'adb emu kill >/dev/null 2>&1 || true; kill "$emulator_pid" 2>/dev/null || true; adb kill-server || true' EXIT
    [[ "$(readlink "/proc/$emulator_pid/ns/net")" == "$NOVA_OFFLINE_NS" ]]
    timeout 300 adb wait-for-device
    deadline=$((SECONDS+300))
    until [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; do
        (( SECONDS < deadline ))
        sleep 3
    done
    python3 -B scripts/novaos_build106_offline.py
    [[ "$(adb devices | awk 'NR>1 && $2=="device" {print $1}')" == emulator-5554 ]]
    if [[ "$mode" == preflight ]]; then
        PYTHONPATH=scripts python3 -B - <<'PY'
import subprocess
from novaos_build106_offline import guest_report, witness, require
def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], text=True, timeout=30).strip()
require(shell("getprop", "ro.kernel.qemu") == "1", "Expected emulator")
require(shell("getprop", "ro.build.version.sdk") == "37", "Expected API 37")
require(shell("getenforce") == "Enforcing", "Expected enforcing SELinux")
require({"package:uk.co.traynor.privategallery", "package:uk.co.traynor.privategallery.test"}.isdisjoint(shell("pm", "list", "packages").splitlines()), "Expected empty product state")
guest_report(shell)
witness()
print("OFFLINE PREFLIGHT PASS; no APK or signer used.", flush=True)
PY
    elif [[ "$mode" == focus ]]; then
        python3 -B scripts/novaos_build106_unsigned_focus_probe.py
    else
        python3 -B scripts/novaos_build106_disposable_rehearsal.py exercise
    fi
    python3 -B scripts/novaos_build106_offline.py
    exit
fi
[[ $# == 1 ]]
mkdir -m 0700 "$root"
export ANDROID_AVD_HOME="$root/avd"
mkdir -m 0700 "$ANDROID_AVD_HOME"
printf 'no\n' | "$sdk/cmdline-tools/22.0/bin/avdmanager" create avd --force -n "$avd" \
  -k 'system-images;android-37.0;google_apis;x86_64' --device pixel_2
test -s "$ANDROID_AVD_HOME/$avd.avd/config.ini"
printf '\nhw.ramSize=4096\nvm.heapSize=512\ndisk.dataPartition.size=8G\n' >> "$ANDROID_AVD_HOME/$avd.avd/config.ini"
ns="nova106-${GITHUB_RUN_ID:?}-${GITHUB_RUN_ATTEMPT:?}"
[[ "$ns" =~ ^nova106-[0-9]+-[0-9]+$ ]]
host_ns=$(readlink /proc/self/ns/net)
sudo ip netns add "$ns"
cleanup() {
    for sig in TERM KILL; do
        sudo ip netns pids "$ns" | xargs -r sudo kill -s "$sig" -- || true
        sleep 1
    done
    sudo ip netns del "$ns"
    rm -rf -- "$root"
}
trap cleanup EXIT
sudo ip -n "$ns" link set lo up
offline_ns=$(sudo ip netns exec "$ns" readlink /proc/self/ns/net)
[[ "$offline_ns" != "$host_ns" ]]
# Pass only runner identity and toolchain variables. No token, proxy or signing variables.
vars=(HOME PATH ANDROID_HOME ANDROID_AVD_HOME JAVA_HOME RUNNER_TEMP RUNNER_ENVIRONMENT
      GITHUB_ACTIONS GITHUB_REPOSITORY_ID GITHUB_REPOSITORY GITHUB_REF GITHUB_EVENT_NAME
      GITHUB_RUN_ATTEMPT GITHUB_ACTOR_ID GITHUB_ACTOR GITHUB_TRIGGERING_ACTOR GITHUB_JOB
      GITHUB_SHA GITHUB_WORKFLOW_SHA GITHUB_WORKFLOW_REF GITHUB_EVENT_PATH)
envs=()
for name in "${vars[@]}"; do
    [[ ! -v "$name" ]] || envs+=("$name=${!name}")
done
sudo ip netns exec "$ns" setpriv --reuid "$(id -u)" --regid "$(id -g)" --init-groups \
  --bounding-set=-all --inh-caps=-all --ambient-caps=-all --no-new-privs \
  env -i "${envs[@]}" NOVA_HOST_NS="$host_ns" NOVA_OFFLINE_NS="$offline_ns" \
  bash scripts/novaos_build106_offline_emulator.sh "$mode" inner
