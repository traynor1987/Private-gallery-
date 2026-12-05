#!/usr/bin/env bash
set -euo pipefail

# This independent diagnostic is never an admission or release workflow.
# The guarded production-lane fixture setup, tests and app are untouched.
repo=traynor1987/Private-gallery-
ref=refs/heads/diagnostics/novaos-build100-vpn-readiness
workflow=.github/workflows/novaos-build100-vpn-diagnostic.yml
case "${NOVAOS_VPN_DIAGNOSTIC_CASE:-}" in
    build100)
        candidate=07f04450cc50ae07a25a301b8f43f20020d3965e
        tree=3520c6f0b61aaa1033b6b6151954a05c3659b25c
        ;;
    build99-control)
        candidate=e88d3670e900dc82fe26ee8985eca855f087e197
        tree=1b1f57ea8780c20cfa2927ffe80980b6817eaf36
        ;;
    *) exit 64 ;;
esac
case_name=uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnLive1762Test#nativeChildPostsFormsUploadsAndRevokesOnOwnedVpn
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted &&
   "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == "$repo" &&
   "${GITHUB_REF:-}" == "$ref" && "${GITHUB_WORKFLOW_REF:-}" == "$repo/$workflow@$ref" ]]
[[ "$(realpath .)" == "$GITHUB_WORKSPACE/candidate" &&
   "$(git rev-parse HEAD)" == "$candidate" && "$(git rev-parse HEAD^{tree})" == "$tree" ]]
[[ "$(git -C ../diagnostic rev-parse HEAD)" == "$GITHUB_SHA" ]]
out=app/build/build100-vpn-diagnostic
observations="$(realpath -m "$out/fixture")"
fixture="$RUNNER_TEMP/build100-vpn-diagnostic"
guest_conf=/data/local/tmp/hidden-vpn1762.conf

start_fixture() {
    umask 077
    mkdir "$fixture"
    mkdir -p "$observations"
    wg genkey > "$fixture/server.key"
    wg genkey > "$fixture/client.key"
    local server_public client_public dns
    server_public=$(wg pubkey < "$fixture/server.key")
    client_public=$(wg pubkey < "$fixture/client.key")
    dns=$(awk '/^nameserver / { print $2; exit }' /etc/resolv.conf)
    [[ "$dns" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]
    sudo ip link add pg1762 type wireguard
    sudo ip address add 10.91.0.1/24 dev pg1762
    sudo ip address add 203.0.113.10/32 dev lo
    sudo ip address add 203.0.113.11/32 dev lo
    sudo wg set pg1762 listen-port 51820 private-key "$fixture/server.key" peer "$client_public" allowed-ips 10.91.0.2/32
    sudo ip link set pg1762 up
    sudo sysctl -n net.ipv4.ip_forward > "$fixture/ip-forward.before"
    sudo sysctl -w net.ipv4.ip_forward=1 > "$observations/ip-forward.txt"
    # The reserved test origin accepts requests only through this isolated peer.
    sudo iptables -I INPUT -d 203.0.113.10/32 ! -i pg1762 -j REJECT
    sudo iptables -I FORWARD -i pg1762 -s 10.91.0.2/32 -j ACCEPT
    sudo iptables -I FORWARD -o pg1762 -d 10.91.0.2/32 -j ACCEPT
    sudo iptables -t nat -A POSTROUTING -s 10.91.0.2/32 ! -o pg1762 -j MASQUERADE
    /usr/bin/python3 scripts/create_hidden_vpn_fixture_tls1762.py "$fixture" --trusted-ca app/src/debug/res/raw/hidden_vpn_fixture_ca.crt
    sudo /usr/bin/python3 scripts/hidden_vpn_fixture1762.py --evidence "$observations" --forward-dns "$dns" --tls-cert "$fixture/fixture.crt" --tls-key "$fixture/fixture.key" > "$observations/fixture.log" 2>&1 &
    local server_pid=$!
    touch "$fixture/server.started"
    sudo python3 scripts/evidence179_processes.py register --identity "$fixture/server.identity.json" --parent "$server_pid" --executable python3 --argument "$observations" --argument scripts/hidden_vpn_fixture1762.py --output "$observations/fixture.log"
    sudo tcpdump -i any -nn -U -s 256 '(host 203.0.113.10 or host 2001:db8::10 or port 53 or udp port 51820)' -w "$observations/traffic.pcap" > "$observations/capture.log" 2>&1 &
    local capture_pid=$!
    touch "$fixture/capture.started"
    sudo python3 scripts/evidence179_processes.py register --identity "$fixture/capture.identity.json" --parent "$capture_pid" --executable tcpdump --argument "$observations/traffic.pcap" --output "$observations/traffic.pcap" --output "$observations/capture.log"
    {
        printf '[Interface]\nPrivateKey = '
        cat "$fixture/client.key"
        printf 'Address = 10.91.0.2/32\nDNS = 10.91.0.1\n\n[Peer]\nPublicKey = %s\nEndpoint = 203.0.113.11:51820\nAllowedIPs = 0.0.0.0/0\nPersistentKeepalive = 5\n' "$server_public"
    } > "$fixture/client.conf"
    for ((attempt=0; attempt<30; attempt++)); do
        [[ ! -f "$observations/ready" ]] || return 0
        sleep .5
    done
    echo "Synthetic VPN origin/DNS failed to start" >&2
    return 1
}

stop_fixture() {
    [[ -d "$fixture" ]] || return 0
    local status=0
    sudo wg show pg1762 latest-handshakes > "$observations/handshakes.txt" 2>/dev/null || true
    sudo iptables -L INPUT -nv > "$observations/input-firewall.txt" 2>/dev/null || true
    if [[ -f "$fixture/capture.identity.json" ]]; then
        sudo python3 scripts/evidence179_processes.py stop --identity "$fixture/capture.identity.json" --signal INT || status=1
        sudo tcpdump -nn -tt -q -r "$observations/traffic.pcap" > "$observations/packets.txt" || status=1
        sudo rm -f -- "$observations/traffic.pcap"
    elif [[ -f "$fixture/capture.started" ]]; then
        echo "Unverified capture identity. Hosted runner teardown will stop it." >&2
        status=1
    fi
    if [[ -f "$fixture/server.identity.json" ]]; then
        sudo python3 scripts/evidence179_processes.py stop --identity "$fixture/server.identity.json" --signal TERM || status=1
    elif [[ -f "$fixture/server.started" ]]; then
        echo "Unverified server identity. Hosted runner teardown will stop it." >&2
        status=1
    fi
    sudo iptables -D INPUT -d 203.0.113.10/32 ! -i pg1762 -j REJECT 2>/dev/null || true
    sudo iptables -D FORWARD -i pg1762 -s 10.91.0.2/32 -j ACCEPT 2>/dev/null || true
    sudo iptables -D FORWARD -o pg1762 -d 10.91.0.2/32 -j ACCEPT 2>/dev/null || true
    sudo iptables -t nat -D POSTROUTING -s 10.91.0.2/32 ! -o pg1762 -j MASQUERADE 2>/dev/null || true
    sudo ip link delete pg1762 2>/dev/null || true
    sudo ip address delete 203.0.113.10/32 dev lo 2>/dev/null || true
    sudo ip address delete 203.0.113.11/32 dev lo 2>/dev/null || true
    if [[ -f "$fixture/ip-forward.before" ]]; then
        local before
        before=$(cat "$fixture/ip-forward.before")
        if [[ "$before" == 0 || "$before" == 1 ]]; then
            sudo sysctl -w "net.ipv4.ip_forward=$before" > "$observations/ip-forward-after.txt" || status=1
        else
            status=1
        fi
    fi
    sudo rm -f -- "$fixture/"{server.key,client.key,client.conf,fixture.key,fixture.crt,fixture-ca.crt} "$observations/traffic.pcap"
    sudo chmod -R a+rX "$observations"
    return "$status"
}

# Uses the existing full-lane stock launcher preflight before any test starts.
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

exercise() {
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    bash scripts/verify_android17_device.sh "$out"
    sha256sum --check "$out/debug-inputs.sha256"
    adb shell wm size 1200x1800
    adb shell wm density 160
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    adb shell settings put secure immersive_mode_confirmations confirmed
    if stock_home_preflight > "$out/launcher-preflight.txt" 2>&1; then
        echo "Stock launcher foreground and awake" >> "$out/launcher-preflight.txt"
    else
        cat "$out/launcher-preflight.txt" >&2
        return 1
    fi
    adb shell date -u > "$out/device-time.txt"
    date -u > "$out/runner-time.txt"
    adb shell dumpsys webviewupdate > "$out/webview.txt"
    openssl x509 -in "$fixture/fixture.crt" -noout -dates -ext subjectAltName > "$out/fixture-certificate.txt"
    trap 'adb shell rm -f "$guest_conf" >/dev/null 2>&1 || true' EXIT
    adb push "$fixture/client.conf" "$guest_conf"
    adb shell chmod 600 "$guest_conf"
    local status=0
    # No onion-dependent cases are selected in this diagnostic.
    ./gradlew :app:connectedDebugAndroidTest \
        "-Pandroid.testInstrumentationRunnerArguments.class=$case_name" \
        "-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=$guest_conf" \
        -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid \
        -Pandroid.enableAdditionalTestOutput=true -Pkotlin.incremental=false \
        --no-daemon --console=plain --stacktrace || status=$?
    sha256sum --check "$out/debug-inputs.sha256" || status=1
    printf '%s\n' "$status" > "$out/gradle-status.txt"
    local reports=app/build/outputs/androidTest-results/connected/debug
    if [[ -d "$reports" ]]; then cp -a "$reports" "$out/junit"; else status=1; fi
    local additional=app/build/outputs/connected_android_test_additional_output
    if [[ -d "$additional" ]]; then cp -a "$additional" "$out/ui-evidence"; fi
    if ((status != 0)); then
        adb logcat -d -b crash > "$out/runtime-crash.raw" || true
        python3 scripts/sanitize_android_crash_log.py "$out/runtime-crash.raw" "$out/runtime-crash.txt"
        rm -f "$out/runtime-crash.raw"
        return "$status"
    fi
    python3 scripts/verify_selected_android1762.py "$out/junit" "$case_name" | tee "$out/selected-case.txt"
}

case "${1:-}" in
    verify)
        mkdir -p "$out"
        printf 'diagnostic only\nsource %s\ntree %s\nworkflow %s\ncase %s\n' \
            "$candidate" "$tree" "$GITHUB_SHA" "$case_name" > "$out/context.txt"
        ;;
    start) start_fixture ;;
    exercise) exercise ;;
    stop) stop_fixture ;;
    *) exit 64 ;;
esac
