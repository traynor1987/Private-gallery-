#!/usr/bin/env bash
# Diagnostic only. This never creates a shard receipt or writes to production.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "$GITHUB_REPOSITORY" == traynor1987/Private-gallery- && "$GITHUB_REF" == refs/heads/diagnostic/novaos109-tor-exact-apk-v1 ]]
[[ "$(git -C frozen rev-parse HEAD)" == f1f04ebbefd8f55f188da3b78431fcec9de6f2ce ]]
[[ "$(git -C frozen rev-parse HEAD^{tree})" == d2ff9f65f8f7582ffcb923a69b3e3b9a9fa2c834 ]]
cd frozen
out="$GITHUB_WORKSPACE/diagnostics"
mkdir -p "$out"
pkg=uk.co.traynor.privategallery.hiddenprototype
testpkg="$pkg.test"
adb shell getprop ro.kernel.qemu | tr -d '\r' | grep -x 1
bash scripts/verify_android17_device.sh "$out"
adb shell wm size 1200x1800
adb shell wm density 160
adb install -t "$RUNNER_TEMP/nova109-exact/app-debug.apk"
adb install -t "$RUNNER_TEMP/nova109-exact/app-debug-androidTest.apk"
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" mkdir -p files/nova109-tor
device_out="/data/user/0/$pkg/files/nova109-tor"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
capture_pidfile="$out/relay-capture.pid"
# TCP control summaries only; no request or message bodies are written to artifacts.
sudo sh -c 'echo $$ > "$1"; exec tcpdump -l -i any -nn -tttt "tcp and (tcp[tcpflags] & (tcp-syn|tcp-fin|tcp-rst) != 0)"' sh "$capture_pidfile" > "$out/relay-control.txt" 2> "$out/relay-capture.log" &
capture_wrapper=$!
stop_capture() {
  if [[ -s "$capture_pidfile" ]]; then
    pid=$(cat "$capture_pidfile")
    if [[ "$pid" =~ ^[0-9]+$ ]] && [[ "$(ps -p "$pid" -o comm= | xargs)" == tcpdump ]]; then
      sudo kill -INT "$pid" || true
    fi
  fi
  wait "$capture_wrapper" || true
}
trap stop_capture EXIT
for n in {1..30}; do
  if grep -q 'listening on' "$out/relay-capture.log"; then break; fi
  sleep 1
done
grep -q 'listening on' "$out/relay-capture.log"
python3 scripts/tor_clock1762.py > "$out/tor-clock-before.json"
set +e
adb shell am instrument -w -r -e class uk.co.traynor.privategallery.core.browser.hidden.NativeTorIsolation1762Test \
  -e hiddenOnionProbeUrl "$HIDDEN_ONION_PROBE_URL" -e hiddenOnionProbeExpected "$HIDDEN_ONION_PROBE_EXPECTED" \
  -e additionalTestOutputDir "$device_out" "$testpkg/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
instrument_status=${PIPESTATUS[0]}
set -e
python3 scripts/tor_clock1762.py > "$out/tor-clock-after.json"
for name in native-tor1762-lock.json native-tor1762-result.json; do
  adb exec-out run-as "$pkg" cat "files/nova109-tor/$name" > "$out/$name"
  python3 -m json.tool "$out/$name" >/dev/null
done
# Observe the same independently measured closure window without treating
# this incomplete diagnostic as a substitute for full packet/sink certification.
python3 - "$out" "$RUNNER_TEMP/private-gallery-onion-probe" <<'PY'
import json, sys, time
from pathlib import Path
from scripts.tor_clock1762 import bounds
from scripts.verify_native_tor1762 import close_observation, CLOSE_WINDOW_MS
out, onion = map(Path, sys.argv[1:])
markers = {
    'Hidden session lock': json.loads((out/'native-tor1762-lock.json').read_text()),
    'Abrupt Tor transport loss': json.loads((out/'native-tor1762-result.json').read_text()),
}
clock = bounds(out, markers.values())
deadline = max(m['trigger_elapsed_ns'] + clock[1] + CLOSE_WINDOW_MS * 1_000_000 for m in markers.values())
while time.monotonic_ns() < deadline:
    time.sleep(.1)
events = [json.loads(line) for line in (onion/'interactive-events.jsonl').read_text().splitlines() if line]
(out/'tor-live-server-events.jsonl').write_text('\n'.join(map(json.dumps, events))+'\n')
results = {}
for label, marker in markers.items():
    try:
        results[label] = {'closure_ms': close_observation(events, marker, label, clock), 'pass': True}
    except AssertionError as exc:
        results[label] = {'pass': False, 'reason': str(exc)}
(out/'tor-closure-diagnostic.json').write_text(json.dumps(results, indent=2)+'\n')
print(json.dumps(results, indent=2))
if not all(row['pass'] for row in results.values()):
    raise SystemExit(1)
PY
[[ "$instrument_status" == 0 ]]
tr -d '\r' < "$out/instrumentation.txt" | grep -Fx 'OK (3 tests)'
! grep -Eq 'INSTRUMENTATION_STATUS_CODE: -[1-4]|FAILURES!!!' "$out/instrumentation.txt"
