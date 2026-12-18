#!/usr/bin/env bash
# Single-owner local test. Does not change NGINX, old settings or old container.
set -euo pipefail
cd "$(dirname "$0")"
[[ $# -eq 0 || ( $# -eq 1 && "$1" == --one-fictional-test ) ]] || { echo "Usage: legacy-socket-test.sh [--one-fictional-test]" >&2; exit 2; }
[[ $EUID == 0 ]] || { echo 'Run with sudo.' >&2; exit 1; }
[[ -z "$(git status --porcelain -- Dockerfile server.py protocol.py budget.py compose.legacy-socket.yaml legacy-socket-test.sh legacy_socket_client.py host-policy.sh legacy_config_check.py)" ]]
. ./host-policy.sh
host_preflight legacy
export NOVA_IMAGE_TAG="$(git rev-parse HEAD)"
export NOVA_LEGACY_PAID_TEST=false
compose=(docker compose --file compose.legacy-socket.yaml)
old=nova-cloud-teacher-teacher-1
expected=nova-cloud-teacher:22303c0d0afd9823efea71b9f33090c960d460a9
new=nova-cloud-teacher-legacy-socket-teacher-1
volume=nova-cloud-teacher_state
config=/etc/nova-brain-legacy-test
sockdir=/var/lib/nova-brain-legacy/socket
umask 077
exec 9>/run/lock/nova-brain-legacy-test.lock
flock -n 9
[[ "$(docker inspect --format '{{.Config.Image}} {{.State.Running}}' "$old")" == "$expected true" ]]
docker image inspect "$expected" >/dev/null
docker volume inspect "$volume" >/dev/null
# Original reviewed image can only allocate a budget when its startup env has a cycle.
docker exec "$old" python -c 'import os; assert not os.environ.get("NOVA_CLOUD_CREDIT_CYCLE")'
[[ "$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/state"}}{{.Name}}{{end}}{{end}}' "$old")" == "$volume" ]]
while read -r container; do
    [[ -z "$container" || "$container" == "$old" || "$container" == "$new" ]] || { echo 'Unexpected ledger user; stopping.' >&2; exit 1; }
done < <(docker ps --filter "volume=$volume" --format '{{.Names}}')
# A conservative local expiry precedes the verified Dec 23 grant expiration.
[[ "$(date +%s)" -lt 1797897600 ]] || { echo 'Funding window expired; do not reset cycle.' >&2; exit 1; }
install -d -o root -g root -m 0700 "$config"
install -d -o root -g root -m 0755 /var/lib/nova-brain-legacy
if [[ ! -e "$sockdir" ]]; then
    install -d -o 10001 -g root -m 2700 "$sockdir"
fi
[[ ! -L "$sockdir" && "$(stat -c '%u:%g:%a' "$sockdir")" == 10001:0:2700 ]] || {
    echo 'Socket directory already opened for proxy or changed; paid test refused.' >&2; exit 1;
}
tmp=$(mktemp "$config/settings.XXXXXX")
trap 'rm -f "$tmp"' EXIT
cat > "$tmp" <<'CONFIG'
NOVA_CLOUD_TEACHER_MODEL=gpt-5-mini
NOVA_CLOUD_REASONING_EFFORT=low
NOVA_CLOUD_MAX_OUTPUT_TOKENS=1000
NOVA_CLOUD_CREDIT_CYCLE=nova-brain-owner-test-2026-12-18
NOVA_CLOUD_CREDIT_EXPIRY=1797897600
NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD=5000000
NOVA_CLOUD_LIMIT_MICRO_USD=5000000
NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD=5000000
NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD=5000000
NOVA_CLOUD_MAX_REQUEST_MICRO_USD=102000
NOVA_CLOUD_APPROVED_REQUEST_LIMIT=1
NOVA_CLOUD_ANALYSIS_APPROVED=false
NOVA_CLOUD_AUTOMATIC_APPROVED=false
CONFIG
if [[ -e "$config/settings.env" ]]; then
    cmp -s "$tmp" "$config/settings.env" || { echo 'Existing test settings differ; no overwrite.' >&2; exit 1; }
else
    install -m 0600 "$tmp" "$config/settings.env"
fi
rm -f "$tmp"
trap - EXIT
legacy_paid_preflight
"${compose[@]}" config --quiet
if ! docker image inspect "nova-cloud-teacher:$NOVA_IMAGE_TAG" >/dev/null 2>&1; then
    "${compose[@]}" build --pull teacher
fi
"${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher
"${compose[@]}" exec -T teacher python legacy_socket_client.py verify
check_isolation() {
    docker inspect --format '{{json .HostConfig.PortBindings}} {{.HostConfig.NetworkMode}} {{.HostConfig.Privileged}}' "$new" |
        python3 -c 'import json,sys; ports,mode,privileged=sys.stdin.read().split(); assert not json.loads(ports) and mode=="nova-cloud-teacher-legacy-socket_default" and privileged=="false"'
}
check_isolation
if [[ "${1:-}" == --one-fictional-test ]]; then
    disable() {
        local result=$?
        trap - EXIT
        export NOVA_LEGACY_PAID_TEST=false
        if ! "${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher; then
            "${compose[@]}" stop teacher || true
            echo 'Could not restore disabled service; stop/check required.' >&2
            exit 1
        fi
        exit "$result"
    }
    trap disable EXIT
    export NOVA_LEGACY_PAID_TEST=true
    legacy_paid_preflight
    "${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher
    check_isolation
    "${compose[@]}" exec -T teacher python legacy_socket_client.py one-fictional-test
elif [[ -n "${1:-}" ]]; then
    echo 'Usage: legacy-socket-test.sh [--one-fictional-test]' >&2; exit 2
fi
