#!/usr/bin/env bash
# Migrate only an already-consumed owner-local test; no paid requests.
set -euo pipefail
cd "$(dirname "$0")"
[[ $# == 0 && $EUID == 0 ]]
[[ -z "$(git status --porcelain -- .)" ]]
. ./host-policy.sh
host_preflight legacy
export NOVA_IMAGE_TAG="$(git rev-parse HEAD)"
export NOVA_LEGACY_PAID_TEST=false
compose=(docker compose -f compose.legacy-socket.yaml -f compose.legacy-luna-disabled.yaml)
container=nova-cloud-teacher-legacy-socket-teacher-1
volume=nova-cloud-teacher_state
old=nova-cloud-teacher-teacher-1
exec 9>/run/lock/nova-brain-legacy-test.lock
flock -n 9
[[ "$(docker inspect --format '{{.State.Running}}' "$container")" == true ]]
[[ "$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/state"}}{{.Name}}{{end}}{{end}}' "$container")" == "$volume" ]]
[[ "$(docker inspect --format '{{.Config.Image}} {{.State.Running}}' "$old")" == "nova-cloud-teacher:22303c0d0afd9823efea71b9f33090c960d460a9 true" ]]
docker exec "$old" python -c 'import os; assert not os.environ.get("NOVA_CLOUD_CREDIT_CYCLE")'
while read -r other; do
    [[ -z "$other" || "$other" == "$old" || "$other" == "$container" ]] || exit 1
done < <(docker ps --filter "volume=$volume" --format '{{.Names}}')
check_isolation() {
    docker inspect --format '{{json .HostConfig.PortBindings}} {{.HostConfig.NetworkMode}} {{.HostConfig.Privileged}}' "$container" |
        python3 -c 'import json,sys; ports,mode,privileged=sys.stdin.read().split(); assert not json.loads(ports) and mode=="nova-cloud-teacher-legacy-socket_default" and privileged=="false"'
}
check_isolation
previous_image=$(docker inspect --format '{{.Config.Image}}' "$container")
previous_model=$(docker exec "$container" python -c 'import os; print(os.environ["NOVA_CLOUD_TEACHER_MODEL"])')
[[ "$previous_image" =~ ^nova-cloud-teacher:[0-9a-f]{40}$ ]]
[[ "$previous_model" == gpt-5-mini || "$previous_model" == gpt-6-luna ]]
docker exec -i "$container" python - verify-preserved "$previous_model" < legacy_socket_client.py
legacy_paid_preflight
"${compose[@]}" config --format json | python3 -c '
import json,sys
e=json.load(sys.stdin)["services"]["teacher"]["environment"]
expected={"NOVA_CLOUD_TEACHER_MODEL":"gpt-6-luna","NOVA_CLOUD_REASONING_EFFORT":"none",
"NOVA_CLOUD_MAX_OUTPUT_TOKENS":"1000","NOVA_CLOUD_MAX_REQUEST_MICRO_USD":"211000",
"NOVA_CLOUD_CREDIT_CYCLE":"nova-brain-owner-test-2026-12-18","NOVA_CLOUD_CREDIT_EXPIRY":"1797897600",
"NOVA_CLOUD_APPROVED_REQUEST_LIMIT":"1","NOVA_CLOUD_ANALYSIS_APPROVED":"false",
"NOVA_CLOUD_AUTOMATIC_APPROVED":"false","NOVA_CLOUD_BUDGET_DB":"/state/budget.db",
"NOVA_CLOUD_TEACHER_TOKEN_FILE":"/run/secrets/owner-token","OPENAI_API_KEY_FILE":"/run/secrets/openai-key"}
expected.update({k:"5000000" for k in ("NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD","NOVA_CLOUD_LIMIT_MICRO_USD",
"NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD","NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD")})
if any(e.get(k)!=v for k,v in expected.items()): sys.exit("Migration configuration mismatch; refusing to continue")
' 
if ! docker image inspect "nova-cloud-teacher:$NOVA_IMAGE_TAG" >/dev/null 2>&1; then
    "${compose[@]}" build --pull teacher
fi
rollback() {
    result=$?
    trap - EXIT
    if [[ $result != 0 ]]; then
        export NOVA_IMAGE_TAG="${previous_image#*:}"
        prior=(docker compose -f compose.legacy-socket.yaml)
        if [[ "$previous_model" == gpt-6-luna ]]; then
            prior+=(-f compose.legacy-luna-disabled.yaml)
        fi
        if ! "${prior[@]}" up -d --no-build --wait --wait-timeout 90 teacher; then
            "${prior[@]}" stop teacher || true
        fi
        echo 'Migration failed; paid analysis remains disabled. Inspect before continuing.' >&2
    fi
    exit "$result"
}
trap rollback EXIT
"${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher
check_isolation
"${compose[@]}" exec -T teacher python legacy_socket_client.py verify-preserved gpt-6-luna
trap - EXIT
