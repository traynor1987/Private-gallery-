#!/usr/bin/env bash
# Dedicated hosted diagnostic; no root, host network, or paid provider is
# available to the emulator/test processes. Never point this at an actual phone.
set -euo pipefail
umask 077
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
out="$RUNNER_TEMP/companion-positive-receipt"
if [[ "${1:-}" == inside ]]; then
    [[ "$#" == 1 && "$(id -u)" != 0 ]]
    # Verify that inherited/cached ADB cannot be used, and prove loopback only
    # before the emulator is even started.
    [[ "$(ip -j link show | python3 -c 'import sys,json;l=json.load(sys.stdin);assert len(l)==1 and "UP" in l[0]["flags"];print(l[0]["ifname"])')" == lo ]]
    [[ -z "$(ss -H -lnt 'sport = :5037')" ]]
    export ANDROID_SERIAL=emulator-5554
    adb="$ANDROID_HOME/platform-tools/adb"
    "$adb" -P 5037 nodaemon server >"$RUNNER_TEMP/connected-adb.log" 2>&1 &
    export NOVA_ADB_PID=$!
    trap 'kill "$NOVA_ADB_PID" 2>/dev/null || true' EXIT
    for n in $(seq 1 25); do
      kill -0 "$NOVA_ADB_PID"
      if ss -H -lntp 'sport = :5037' | grep -Fq "pid=$NOVA_ADB_PID,"; then break; fi
      sleep 1
    done
    ss -H -lntp 'sport = :5037' | grep -Fq "pid=$NOVA_ADB_PID,"
    "$ANDROID_HOME/emulator/emulator" -avd novaos115-connected-positive -port 5554 -no-window -gpu software -no-snapshot -wipe-data -noaudio -no-boot-anim -feature -HardwareDecoder -no-metrics -cores 4 -memory 4096 -partition-size 8192 >"$RUNNER_TEMP/connected-emulator.log" 2>&1 &
    launch_pid=$!
    trap 'kill "$launch_pid" "$NOVA_ADB_PID" 2>/dev/null || true' EXIT
    timeout 600 "$adb" -s "$ANDROID_SERIAL" wait-for-device
    # The SDK launcher may exec or spawn qemu; bind exact actual qemu process
    # in this namespace, not the wrapper PID.
    mapfile -t candidates < <(python3 - "$ANDROID_HOME" <<'PY'
import os,sys
from pathlib import Path
base=str(Path(sys.argv[1]).resolve()/"emulator"/"qemu")+"/"
for p in Path("/proc").glob("[0-9]*"):
    try:
        exe=os.readlink(p/"exe")
        if exe.startswith(base) and Path(exe).name.startswith("qemu-system-") and os.readlink(p/"ns/net")==os.readlink("/proc/self/ns/net"):
            print(p.name)
    except OSError: pass
PY
)
    [[ "${#candidates[@]}" == 1 ]]
    export NOVA_EMULATOR_PID="${candidates[0]}"
    trap 'kill "$NOVA_EMULATOR_PID" "$launch_pid" "$NOVA_ADB_PID" 2>/dev/null || true' EXIT
    booted=0
    for n in $(seq 1 150); do
      kill -0 "$NOVA_EMULATOR_PID" "$NOVA_ADB_PID"
      if [[ "$("$adb" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; then booted=1; break; fi
      sleep 5
    done
    test "$booted" = 1
    "$adb" shell input keyevent KEYCODE_WAKEUP
    "$adb" shell wm dismiss-keyguard
    "$adb" shell input keyevent KEYCODE_HOME
    "$adb" shell svc power stayon true
    "$adb" shell settings put global window_animation_scale 0
    "$adb" shell settings put global transition_animation_scale 0
    "$adb" shell settings put global animator_duration_scale 0
    bash scripts/verify_android17_device.sh "$out/device"
    timeout --kill-after=30s 600 bash scripts/novaos115_connected_deny_egress.sh \
      app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
      "$RUNNER_TEMP/companion-positive-helper/sms-fixture.apk" "$out/debug-apk-sha256.txt" "$out/test"
    [[ "$(cat "$out/test/role-handback.txt")" == role-restored=yes ]]
    [[ "$(cat "$out/test/listener-handback.txt")" == listener-restored=yes ]]
    exit 0
fi
[[ "$#" == 0 && "$(id -u)" != 0 && -z "${ADB_SERVER_SOCKET:-}" && -z "${ANDROID_ADB_SERVER_PORT:-}" ]]
ns="nova115-positive-$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT"
[[ "$ns" =~ ^nova115-positive-[0-9]+-[0-9]+$ ]]
sudo -n ip netns add "$ns"
destroy() {
    local rc=$?
    trap - EXIT
    set +e
    # Destroy entire sandbox, not merely runner's emulator process. No
    # external interface is ever added and neither guest fence is removed.
    mapfile -t pids < <(sudo -n ip netns pids "$ns")
    if (( ${#pids[@]} )); then sudo -n kill -KILL "${pids[@]}" 2>/dev/null; fi
    for n in $(seq 1 10); do
        [[ -z "$(sudo -n ip netns pids "$ns")" ]] && break
        sleep 1
    done
    [[ -z "$(sudo -n ip netns pids "$ns")" ]] || rc=1
    sudo -n ip netns delete "$ns" || rc=1
    if sudo -n ip netns list | grep -Fq "$ns"; then rc=1; else echo 'namespace-destroyed=yes' >"$out/namespace-destroyed.txt"; fi
    exit "$rc"
}
trap destroy EXIT
sudo -n ip -n "$ns" link set lo up
# No veth, NAT, forwarding or physical interface in the namespace.
# With a minimal environment, neither the Android app nor helper process
# inherits repository, runner or cloud credentials from this launch.
sudo -n ip netns exec "$ns" sudo -n -u "$(id -un)" env -i \
  HOME="$HOME" USER="$(id -un)" PATH="$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:/usr/local/bin:/usr/bin:/bin" \
  JAVA_HOME="$JAVA_HOME" ANDROID_HOME="$ANDROID_HOME" ANDROID_SDK_ROOT="$ANDROID_HOME" \
  RUNNER_TEMP="$RUNNER_TEMP" GITHUB_ACTIONS=true RUNNER_ENVIRONMENT=github-hosted CI=true \
  bash scripts/novaos115_connected_namespace.sh inside
