#!/usr/bin/env bash
# Owner-approved fixed fictional request. No paid mode on the main service.
set -euo pipefail
cd "$(dirname "$0")"
trap 'echo "One-shot stopped at line $LINENO. Do not retry; inspect ledger." >&2' ERR
[[ $# == 0 && $EUID == 0 ]]
[[ -z "$(git status --porcelain --untracked-files=no -- .)" ]]
. ./host-policy.sh
host_preflight legacy
export NOVA_IMAGE_TAG=72f6364be94366db7da32348effb10b6241872de
export NOVA_LEGACY_PAID_TEST=false
container=nova-cloud-teacher-legacy-socket-teacher-1
volume=nova-cloud-teacher_state
old=nova-cloud-teacher-teacher-1
prior=(docker compose -f compose.legacy-socket.yaml -f compose.legacy-luna-disabled.yaml)
compose=("${prior[@]}" -f compose.legacy-luna-approved.yaml)
exec 9>/run/lock/nova-brain-legacy-test.lock
flock -n 9
[[ "$(docker inspect --format '{{.Config.Image}} {{.State.Running}}' "$container")" == "nova-cloud-teacher:$NOVA_IMAGE_TAG true" ]]
[[ "$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/state"}}{{.Name}}{{end}}{{end}}' "$container")" == "$volume" ]]
[[ "$(docker inspect --format '{{.Config.Image}} {{.State.Running}}' "$old")" == "nova-cloud-teacher:22303c0d0afd9823efea71b9f33090c960d460a9 true" ]]
docker exec "$old" python -c 'import os; assert not os.environ.get("NOVA_CLOUD_CREDIT_CYCLE")'
[[ ! -L /var/lib/nova-brain-legacy/socket && "$(stat -c '%u:%g:%a' /var/lib/nova-brain-legacy/socket)" == 10001:0:2700 ]]
while read -r other; do
    [[ -z "$other" || "$other" == "$old" || "$other" == "$container" ]] || exit 1
done < <(docker ps --filter "volume=$volume" --format '{{.Names}}')
check_isolation() {
    docker inspect --format '{{json .HostConfig.PortBindings}} {{.HostConfig.NetworkMode}} {{.HostConfig.Privileged}} {{.HostConfig.ReadonlyRootfs}}' "$container" |
        python3 -c 'import json,sys; ports,mode,privileged,readonly=sys.stdin.read().split(); assert not json.loads(ports) and mode=="nova-cloud-teacher-legacy-socket_default" and privileged=="false" and readonly=="true"'
}
one_shot() {
    docker exec -i "$container" python - "$1" < luna_one_shot.py
}
check_isolation
# Exact old state required. A rerun after the 2-request configuration or any
# additional reservation stops here before reconfiguration or provider access.
one_shot before
legacy_paid_preflight
"${compose[@]}" config --format json | python3 -c '
import json,sys
s=json.load(sys.stdin)["services"]["teacher"]
e=s["environment"]
expected={"NOVA_CLOUD_TEACHER_MODEL":"gpt-6-luna","NOVA_CLOUD_REASONING_EFFORT":"none",
"NOVA_CLOUD_MAX_OUTPUT_TOKENS":"1000","NOVA_CLOUD_MAX_REQUEST_MICRO_USD":"211000",
"NOVA_CLOUD_CREDIT_CYCLE":"nova-brain-owner-test-2026-12-18","NOVA_CLOUD_CREDIT_EXPIRY":"1797897600",
"NOVA_CLOUD_APPROVED_REQUEST_LIMIT":"2","NOVA_CLOUD_ANALYSIS_APPROVED":"false",
"NOVA_CLOUD_AUTOMATIC_APPROVED":"false","NOVA_CLOUD_BUDGET_DB":"/state/budget.db",
"NOVA_CLOUD_TEACHER_TOKEN_FILE":"/run/secrets/owner-token","OPENAI_API_KEY_FILE":"/run/secrets/openai-key"}
expected.update({k:"5000000" for k in ("NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD","NOVA_CLOUD_LIMIT_MICRO_USD",
"NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD","NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD")})
if any(e.get(k)!=v for k,v in expected.items()) or s.get("ports") or s.get("privileged") or s.get("read_only") is not True:
    sys.exit("Unexpected cumulative-approval configuration")
'
# Reuse the exact already verified image. Only approval count changes; no build.
if ! "${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher; then
    "${prior[@]}" up -d --no-build --wait --wait-timeout 90 teacher || "${prior[@]}" stop teacher || true
    echo 'Disabled service recreation failed; no request made. Do not retry.' >&2
    exit 1
fi
check_isolation
one_shot ready
# No automatic retries, even when provider outcome is uncertain.
result=0
one_shot run || result=$?
one_shot after || result=1
exit "$result"
