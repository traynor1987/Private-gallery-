#!/usr/bin/env bash
set -euo pipefail

repo=traynor1987/Private-gallery-
ref=refs/heads/diagnostics/novaos-build100-vpn-readiness
workflow=.github/workflows/novaos-build100-evidence-diagnostic.yml
candidate=d7c8957b5033c29c3c1ebd3f7df30658b4d850a7
repair=02481d3f5d9060d1f6507e70c1a7a0c86ed8a15d
test_source=310f84735110888ea0dd76c0f58b3198c71be9b4
test_tree=c2c0100f0b98159e8f0da093ca119bbbd3e459cc
test_path=app/src/androidTest/java/uk/co/traynor/privategallery/core/evidence/EvidenceOwnedRoute179Test.kt
selector=uk.co.traynor.privategallery.core.evidence.EvidenceOwnedRoute179Test#privateUnixTorPostCancellationAndAuthorityRevocationNeverFallback
out=app/build/build100-evidence-diagnostic

[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted &&
   "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == "$repo" &&
   "${GITHUB_REF:-}" == "$ref" && "${GITHUB_WORKFLOW_REF:-}" == "$repo/$workflow@$ref" ]]
[[ "$(realpath .)" == "$GITHUB_WORKSPACE/candidate" && "$(git -C ../diagnostic rev-parse HEAD)" == "$GITHUB_SHA" ]]

case "${1:-}" in
    source)
        [[ "$(git rev-parse HEAD)" == "$candidate" && -z "$(git status --porcelain)" ]]
        git fetch --no-tags origin "$repair"
        blob=$(git rev-parse "$repair:$test_path")
        [[ "$blob" == 3e7680f1c40d1fe227f0b78fc8bbc6b42eecb560 ]]
        git update-index --cacheinfo "100644,$blob,$test_path"
        [[ "$(git write-tree)" == "$test_tree" ]]
        actual=$(
            GIT_AUTHOR_NAME=Codex GIT_AUTHOR_EMAIL=codex@openai.com GIT_AUTHOR_DATE='1796823663 +0000' \
            GIT_COMMITTER_NAME=Codex GIT_COMMITTER_EMAIL=codex@openai.com GIT_COMMITTER_DATE='1796823663 +0000' \
                git commit-tree "$test_tree" -p "$candidate" -m 'Prime the Android Evidence fixture Tor circuit before the measured POST'
        )
        [[ "$actual" == "$test_source" ]]
        git checkout-index --force -- "$test_path"
        git checkout --detach "$test_source"
        [[ -z "$(git status --porcelain)" ]]
        mkdir -p "$out"
        printf 'diagnostic only\ncandidate %s\nrepair %s\nsource %s\ntree %s\nworkflow %s\ncase %s\n' \
            "$candidate" "$repair" "$test_source" "$test_tree" "$GITHUB_SHA" "$selector" > "$out/context.txt"
        ;;
    exercise)
        [[ "$(git rev-parse HEAD)" == "$test_source" && "$(git rev-parse HEAD^{tree})" == "$test_tree" ]]
        [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
        bash scripts/verify_android17_device.sh "$out"
        sha256sum --check "$out/debug-inputs.sha256"
        adb shell input keyevent KEYCODE_WAKEUP
        adb shell wm dismiss-keyguard
        adb shell settings put secure immersive_mode_confirmations confirmed
        # Complete package installation and test discovery before starting the
        # exact clock invocation. A clock failure during emulator setup must not
        # cancel its worker minutes before the measured case starts.
        app_apk=app/build/outputs/apk/debug/app-debug.apk
        test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
        app_id=$(cat "$out/debug-package.txt")
        [[ "$app_id" == uk.co.traynor.privategallery.hiddenprototype ]]
        adb install --no-streaming -r "$app_apk"
        adb install --no-streaming -r "$test_apk"
        timeout 60s adb shell am instrument -w -r -e log true -e class "$selector" \
            "$app_id.test/androidx.test.runner.AndroidJUnitRunner" > "$out/selected-discovery.txt"
        grep -Fx 'OK (1 test)' "$out/selected-discovery.txt"
        fixture_config=/data/local/tmp/hidden-vpn1762.conf
        local_config=$(mktemp "$RUNNER_TEMP/evidence179-unused-vpn.XXXXXXXX")
        trap 'rm -f -- "$local_config"; adb shell rm -f "$fixture_config" >/dev/null 2>&1 || true' EXIT
        # The Tor case parses a VPN profile but never starts its tunnel.
        client_key=$(wg genkey)
        unused_peer=$(wg genkey | wg pubkey)
        printf '[Interface]\nPrivateKey = %s\nAddress = 10.91.0.2/32\nDNS = 10.91.0.1\n\n[Peer]\nPublicKey = %s\nEndpoint = 203.0.113.11:51820\nAllowedIPs = 0.0.0.0/0\n' \
            "$client_key" "$unused_peer" > "$local_config"
        unset client_key unused_peer
        adb push "$local_config" "$fixture_config"
        adb shell chmod 600 "$fixture_config"
        python3 scripts/ci_onion_probe.py --verify diagnostic-before
        date +%s.%N > "$out/start-epoch.txt"
        status=0
        clock_output=app/build/evidence179/clock/tor_revoke
        python3 scripts/evidence179_clock.py --case tor_revoke --source-sha "$test_source" --output "$clock_output" -- \
            timeout --signal=TERM --kill-after=30s 15m ./gradlew :app:connectedDebugAndroidTest \
            "-Pandroid.testInstrumentationRunnerArguments.class=$selector" \
            "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$fixture_config" \
            "-Pandroid.testInstrumentationRunnerArguments.evidence179OnionHttpsUrl=${EVIDENCE179_ONION_HTTPS_URL:?}" \
            "-Pandroid.testInstrumentationRunnerArguments.evidence179SourceSha=$test_source" \
            --stacktrace || status=$?
        if [[ -d "$clock_output" ]]; then cp -a "$clock_output" "$out/clock"; fi
        printf '%s\n' "$status" > "$out/invocation-status.txt"
        reports=app/build/outputs/androidTest-results/connected/debug
        additional=app/build/outputs/connected_android_test_additional_output
        if [[ -d "$reports" ]]; then cp -a "$reports" "$out/junit"; fi
        if [[ -d "$additional" ]]; then cp -a "$additional" "$out/android-output"; fi
        ((status == 0)) || exit "$status"
        python3 scripts/verify_selected_android1762.py "$out/junit" "$selector"
        python3 scripts/wait_evidence179_peer_close.py --case tor_revoke
        date +%s.%N > "$out/end-epoch.txt"
        python3 - "$out" "$test_source" <<'PY'
from pathlib import Path
from sys import argv
import os

from scripts import evidence179_clock, verify_evidence179_routes as routes

out, source = Path(argv[1]), argv[2]
fixture = Path(os.environ["RUNNER_TEMP"]) / "private-gallery-onion-probe"
(receipt,) = (out / "android-output").rglob("evidence179-route-tor_revoke.json")
value = routes.read(receipt)
events = routes.lines(fixture / "evidence179-events.jsonl")
routes.check_events(events)
routes.require(all(event["nonce"] == value["nonce"] for event in events), "Foreign origin observation")
clocks, _ = evidence179_clock.load_case(out / "clock", value, source)
window = {name: float((out / f"{name}-epoch.txt").read_text()) for name in ("start", "end")}
onion = routes.read(fixture / "evidence179-tls-readiness.json")["hostname"]
routes.check_case(value, events, [], onion, source, clocks, window)
print("PASS: isolated Android Tor revocation and independent controlled-origin closure")
PY
        sha256sum --check "$out/debug-inputs.sha256"
        ;;
    *) exit 64 ;;
esac
