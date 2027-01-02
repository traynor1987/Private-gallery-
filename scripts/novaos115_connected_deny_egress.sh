#!/usr/bin/env bash
# Dedicated synthetic acceptance only. Run in a newly created Linux network
# namespace containing only loopback, with the disposable emulator and its ADB
# server launched inside that same namespace. Never run against a physical phone.
# All three APKs are prebuilt disposable debug packages; no production signer.
set -euo pipefail
umask 077
[[ $# == 5 ]] || { echo "usage: $0 app.apk test.apk sms-fixture.apk expected-sha256-file output-dir" >&2; exit 2; }
app=$1; testapk=$2; helper=$3; hashes=$4; out=$5
: "${ANDROID_HOME:?}" "${ANDROID_SERIAL:?}" "${NOVA_EMULATOR_PID:?}" "${NOVA_ADB_PID:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${CI:-}" == true ]]
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ && "$NOVA_EMULATOR_PID" =~ ^[0-9]+$ && "$NOVA_ADB_PID" =~ ^[0-9]+$ ]]
[[ -z "${ADB_SERVER_SOCKET:-}" && -z "${ANDROID_ADB_SERVER_PORT:-}" && -z "${ADB_SERVER_PORT:-}" ]]
for v in OPENAI_API_KEY GH_TOKEN GITHUB_TOKEN; do [[ -z "${!v:-}" ]] || { echo "Credential present" >&2; exit 1; }; done
[[ ! -e "$out" && ! -L "$out" ]]
mkdir -m 700 "$out"
pk=uk.co.traynor.privategallery.hiddenprototype
tp=$pk.test
fp=uk.co.traynor.nova.fixture.sms
listener="$pk/uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener"
case_name=uk.co.traynor.privategallery.core.companion.CompanionCapturedConnectedPositive115AndroidTest#realSmsReviewApprovalExactFollowUpAndRevocationReachOnlyRecordingWire
role=android.app.role.SMS
chain=NOVA115_NO_EGRESS
adb_cmd() { adb -s "$ANDROID_SERIAL" "$@"; }
guest() { adb_cmd shell "$@" | tr -d '\r'; }
host_fence() {
  [[ "$(readlink /proc/self/ns/net)" == "$(readlink "/proc/$NOVA_EMULATOR_PID/ns/net")" ]] || return 1
  [[ "$(readlink -f "/proc/$NOVA_EMULATOR_PID/exe")" == "$(realpath "$ANDROID_HOME")"/emulator/qemu/*/qemu-system-* ]] || return 1
  [[ "$(readlink /proc/self/ns/net)" == "$(readlink "/proc/$NOVA_ADB_PID/ns/net")" ]] || return 1
  [[ "$(readlink -f "/proc/$NOVA_ADB_PID/exe")" == "$(realpath "$ANDROID_HOME/platform-tools/adb")" ]] || return 1
  local listener
  listener=$(ss -H -lntp 'sport = :5037')
  [[ "$listener" == *"pid=$NOVA_ADB_PID,"* && "$listener" != *$'\n'* ]] || return 1
  python3 - <<'PY'
import json, subprocess
def query(*args):
    return json.loads(subprocess.check_output(["ip","-j",*args]))
links=query("link","show")
assert len(links)==1 and links[0]["ifname"]=="lo" and "UP" in links[0]["flags"], "namespace has a non-loopback link"
for family in ("-4","-6"):
    routes=query(family,"route","show","table","all")
    assert all(r.get("dev")=="lo" for r in routes), "namespace has a non-loopback route"
PY
}
host_fence
[[ "$(adb devices | awk 'NR>1 && NF>=2 {print $1":"$2}')" == "$ANDROID_SERIAL:device" ]]
[[ "$(guest getprop ro.kernel.qemu)" == 1 && "$(guest getprop ro.build.version.sdk)" == 37 ]]
[[ "$(guest am get-current-user)" == 0 ]]
# Root is necessary only for the disposable emulator's guest firewall, never
# for NovaOS capture or permissions. Namespace isolation is independently
# checked in addition to both guest firewall families.
adb_cmd root
adb_cmd wait-for-device
[[ "$(guest id -u)" == 0 ]]
host_fence
for fw in iptables ip6tables; do
  guest "$fw" -w -N "$chain"
  guest "$fw" -w -A "$chain" -o lo -j RETURN
  guest "$fw" -w -A "$chain" -j DROP
  guest "$fw" -w -I OUTPUT 1 -j "$chain"
done
guest_fence() {
  local fw
  for fw in iptables ip6tables; do
    [[ "$(guest "$fw" -w -S OUTPUT | awk '/^-A OUTPUT / {print; exit}')" == "-A OUTPUT -j $chain" ]] || return 1
    [[ "$(guest "$fw" -w -S "$chain")" == $'-N NOVA115_NO_EGRESS\n-A NOVA115_NO_EGRESS -o lo -j RETURN\n-A NOVA115_NO_EGRESS -j DROP' ]] || return 1
  done
}
guest_fence
# Ensure Android still reports a real default network; never set or fake it.
default_network=$(guest dumpsys connectivity | grep -m1 'Active default network:' || true)
[[ -n "$default_network" && "$default_network" != *"none"* ]]
# Reserved documentation addresses only. Network namespace already has no
# outside link even if guest rule proof fails. No external service is contacted.
guest ping -c 1 -W 1 192.0.2.1 >"$out/no-egress-v4.txt" 2>&1 && { echo "Unexpected IPv4 response" >&2; exit 1; }
guest ping -6 -c 1 -W 1 2001:db8::1 >"$out/no-egress-v6.txt" 2>&1 && { echo "Unexpected IPv6 response" >&2; exit 1; }
guest_fence
guest iptables -w -nvx -L "$chain" > "$out/guest-v4-counters.txt"
guest ip6tables -w -nvx -L "$chain" > "$out/guest-v6-counters.txt"
awk '$3=="DROP" && $1>0 {found=1} END {exit !found}' "$out/guest-v4-counters.txt"
printf 'namespace loopback only; IPv4 and IPv6 guest OUTPUT deny; real active default network observed; no AI credentials\n' > "$out/isolation.txt"
# Refuse already-installed app/fixture/test; no user data is reused.
installed=$(guest pm list packages --user 0)
[[ -n "$installed" ]]
for p in "$pk" "$tp" "$fp"; do
  if grep -Fx "package:$p" <<< "$installed"; then echo "Existing package: $p" >&2; exit 1; fi
done
python3 - "$hashes" "$app" "$testapk" "$helper" <<'PYHASH'
import re,sys
from pathlib import Path
raw=Path(sys.argv[1]).read_text()
paths=[]
for line in raw.splitlines():
    m=re.fullmatch(r"[a-f0-9]{64} [ *](.+)",line)
    assert m, "invalid digest record"
    paths.append(m.group(1))
assert len(paths)==3 and sorted(paths)==sorted(sys.argv[2:]), "wrong APK digest inventory"
PYHASH
sha256sum -c --strict "$hashes" >"$out/apk-hashes.txt"
analyzer="$ANDROID_HOME/cmdline-tools/22.0/bin/apkanalyzer"
signer="$ANDROID_HOME/build-tools/36.0.0/apksigner"
[[ -x "$analyzer" && -x "$signer" ]]
for v in "$app:$pk" "$testapk:$tp" "$helper:$fp"; do
  a=${v%:*}; p=${v##*:}
  [[ "$("$analyzer" manifest application-id "$a")" == "$p" ]]
  "$signer" verify --print-certs "$a" | grep -F 'CN=Android Debug' >/dev/null
done
permissions=$("$analyzer" manifest permissions "$helper")
if grep -F 'android.permission.INTERNET' <<< "$permissions"; then echo "Fixture has INTERNET permission" >&2; exit 1; fi
# Install only the non-network helper first and ask real Telephony for the
# current holder. This avoids relying on API-dependent role shell list commands.
adb_cmd install -t "$helper"
actual_sms_holder() {
  local transcript holder
  transcript=$(guest am instrument -w -r "'$fp/.FixtureRoleComponents\$RoleProbe'") || return 1
  [[ "$(grep -c '^INSTRUMENTATION_CODE: -1$' <<<"$transcript")" == 1 ]] || return 1
  holder=$(sed -n 's/^INSTRUMENTATION_RESULT: nova_role_holder=//p' <<<"$transcript")
  [[ "$holder" == __none__ || "$holder" =~ ^[A-Za-z][A-Za-z0-9_.]*$ ]] || return 1
  printf '%s\n' "$holder"
}
prev=$(actual_sms_holder)
[[ "$prev" == __none__ || "$prev" =~ ^[A-Za-z][A-Za-z0-9_.]*$ ]]
[[ "$prev" != "$fp" && "$prev" != "$pk" ]]
enabled_before=$(guest settings get secure enabled_notification_listeners)
cleanup() {
  local rc=$?
  trap - EXIT
  set +e
  guest cmd notification disallow_listener "$listener" 0 >/dev/null || rc=1
  guest cmd role remove-role-holder --user 0 "$role" "$fp" 0 >/dev/null
  if [[ "$prev" != __none__ ]]; then guest cmd role add-role-holder --user 0 "$role" "$prev" 0 >/dev/null || rc=1; fi
  restored=$(actual_sms_holder) || rc=1
  [[ "$restored" == "$prev" ]] || rc=1
  enabled_after=$(guest settings get secure enabled_notification_listeners)
  case ":$enabled_after:" in *":$listener:"*|*":$pk/.core.guardian.GuardianNotificationListener:"*) rc=1;; esac
  if [[ "$enabled_after" == "$enabled_before" || ( "$enabled_after" == "" && "$enabled_before" == null ) ]]; then
    echo 'listener-restored=yes' >"$out/listener-handback.txt"
  else
    echo 'listener-restored=no' >"$out/listener-handback.txt"
    rc=1
  fi
  printf 'role-restored=%s\n'  "$([[ "$restored" == "$prev" ]] && echo yes || echo no)" >"$out/role-handback.txt"
  for p in "$tp" "$pk" "$fp"; do
    if [[ -n "$(guest pm path "$p" || true)" ]]; then guest pm uninstall "$p" >/dev/null || rc=1; fi
  done
  host_fence || rc=1
  guest_fence || rc=1
  # Never remove either network fence. The caller must destroy this AVD and
  # its entire isolated namespace, including ADB, after the evidence is read.
  exit "$rc"
}
trap cleanup EXIT
adb_cmd install -t "$app"
adb_cmd install -t "$testapk"
guest cmd role add-role-holder --user 0 "$role" "$fp" 0
[[ "$(actual_sms_holder)" == "$fp" ]]
printf 'real SMS role holder=%s\n' "$fp" >"$out/role-admission.txt"
guest pm grant "$fp" android.permission.POST_NOTIFICATIONS
guest cmd notification allow_listener "$listener" 0
enabled=$(guest settings get secure enabled_notification_listeners)
case ":$enabled:" in
  *":$listener:"*|*":$pk/.core.guardian.GuardianNotificationListener:"*) ;;
  *) echo "Guardian listener grant did not take effect" >&2; exit 1 ;;
esac
echo "real Guardian listener granted" >"$out/listener-admission.txt"
host_fence; guest_fence
guest am instrument -w -r -e novaos115ConnectedDenyEgress 1 -e class "$case_name" "$tp/androidx.test.runner.AndroidJUnitRunner" > "$out/test-transcript.txt"
python3 - "$out/test-transcript.txt" "$case_name" <<'PY'
import re,sys
text=open(sys.argv[1]).read()
cls,case=sys.argv[2].split("#")
assert re.search(r"(?m)^OK \(1 test\)\s*$",text)
assert "INSTRUMENTATION_CODE: -1" in text
assert "INSTRUMENTATION_STATUS: class="+cls in text
assert "INSTRUMENTATION_STATUS: test="+case in text
assert len(re.findall(r"(?m)^INSTRUMENTATION_STATUS_CODE: 1\s*$",text))==1
assert len(re.findall(r"(?m)^INSTRUMENTATION_STATUS_CODE: 0\s*$",text))==1
assert not re.search(r"(?m)^INSTRUMENTATION_STATUS_CODE: -[1-9]",text)
PY
host_fence; guest_fence
