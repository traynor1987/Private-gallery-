# Repair the existing Nova Brain assistant route from Termux

This runbook upgrades the existing Nova Brain service at
`https://brain.jamestraynor.co.uk`. It preserves the production SQLite ledger,
credentials, credit-cycle settings and the previous image. The 19 remaining
fictional development slots belong to an independent preview ledger. This
procedure never opens that preview or uses its credentials, settings or ledger.

## 1. Connect and verify the existing deployment

Open Termux and connect with the existing approved SSH account, key and host
fingerprint. The actual production host may differ from the historical VPS if
Nova Brain has moved. Use the existing SSH host alias or the approved address
of the machine currently serving Nova Brain.

```bash
ssh YOUR_EXISTING_NOVA_BRAIN_SSH_HOST
```

Run the rest **inside that SSH session**, with Bash on the VPS. Confirm the
server identity and ask sudo to cache authentication for this session.

```bash
sudo -v
. /etc/os-release
printf 'Host OS %s %s\n' "$ID" "$VERSION_ID"
sudo docker compose version
sudo docker ps --filter label=com.docker.compose.service=teacher \
  --format '{{.Names}} {{.Image}} {{.Ports}}'
sudo nginx -t
```

### Check which route needs repair

Run both requests in the SSH session. These unauthenticated GET requests
neither read a token nor spend the allowance.

```bash
curl --noproxy '*' -sS --max-time 10 -o /dev/null \
  -w 'Local assistant: %{http_code}\n' http://127.0.0.1:8787/assistant/ask
curl -sS --max-time 10 -o /dev/null \
  -w 'Public assistant: %{http_code}\n' https://brain.jamestraynor.co.uk/assistant/ask
```

If local is 401 and public is 404, repair just the active HTTPS site.

```bash
sudo nginx -T 2>&1 | awk '
  /^# configuration file / { file = $0 }
  /server_name[[:space:]]+brain[.]jamestraynor[.]co[.]uk[[:space:]]*;/ { print file }
' | sort -u
read -r -p 'Existing Nova Brain HTTPS site file: ' nova_brain_site_input
nova_brain_site=$(sudo realpath -e -- "$nova_brain_site_input") &&
  sudo test -f "$nova_brain_site" &&
  nova_brain_proxy_backup=$(sudo mktemp -d /var/backups/nova-brain-proxy.XXXXXXXX) &&
  sudo cp -a -- "$nova_brain_site" "$nova_brain_proxy_backup/nginx-brain.conf" &&
  sudoedit "$nova_brain_site"
```

In the existing anchored location allowlist, add `assistant/ask`. For the
standard site, the result is
`location ~ ^/(health|guardian/(status|analyze)|assistant/ask)$ {`.
Keep the existing location body including authorization forwarding, TLS,
logging policy, rate limits and the verified local upstream.

```bash
if [[ -z "${nova_brain_site:-}" || -z "${nova_brain_proxy_backup:-}" ]] ||
   ! sudo test -s "$nova_brain_proxy_backup/nginx-brain.conf"; then
  printf 'Missing site backup. Complete the previous step first.\n' >&2
elif sudo nginx -t; then
  sudo systemctl reload nginx
else
  sudo cp -a -- "$nova_brain_proxy_backup/nginx-brain.conf" "$nova_brain_site"
  sudo nginx -t
fi
curl -sS --max-time 10 -o /dev/null \
  -w 'Public assistant: %{http_code}\n' https://brain.jamestraynor.co.uk/assistant/ask
```

Use the no-spend authenticated checks in step 4 after the public route returns
401. A loopback 404 calls for the existing container and state checks below.
Any other loopback result calls for checking the discovered port and service
before editing the proxy.

For a funded rollout, `deploy.sh` and `rollback.sh` require Ubuntu 24.04 or
26.04. Ubuntu 24.10 is supported by this repository only for private loopback
staging without spending. If the active funded host still uses 24.10 or any
other unsupported release, stop before making changes. A supported-host
migration must preserve the existing production database and server identity.

The commands below use the repository defaults. The live container must be
the standard `nova-cloud-teacher` Compose project with a Docker-managed
`/state` volume, credentials under `/etc/nova-cloud-teacher`, and loopback
port 8787. If discovery shows a custom project, proxy, state mount, port or
credential directory, adapt the commands to the verified existing identities
before deploying. Starting a second Compose project would create a different
ledger. Keep xtrace off and leave credentials on the server.

```bash
set -euo pipefail

nova105_config=/etc/nova-cloud-teacher
nova105_host_port=8787
nova105_origin=https://brain.jamestraynor.co.uk
nova105_project=nova-cloud-teacher
nova105_repo=traynor1987/Private-gallery-
[[ "${ID}:${VERSION_ID}" == ubuntu:24.04 || "${ID}:${VERSION_ID}" == ubuntu:26.04 ]]
sudo test -s "$nova105_config/settings.env"
sudo test -s "$nova105_config/secrets/owner-token"
sudo test -s "$nova105_config/secrets/openai-key"

mapfile -t nova105_containers < <(sudo docker ps -q \
  --filter "label=com.docker.compose.project=$nova105_project" \
  --filter label=com.docker.compose.service=teacher)
[[ "${#nova105_containers[@]}" -eq 1 ]]
nova105_container=${nova105_containers[0]}
nova105_previous_image=$(sudo docker inspect --format '{{.Config.Image}}' "$nova105_container")
[[ "$nova105_previous_image" =~ ^nova-cloud-teacher:[0-9a-f]{40}$ ]]
nova105_previous_tag=${nova105_previous_image#*:}
sudo docker image inspect "$nova105_previous_image" >/dev/null
sudo docker port "$nova105_container" 8787/tcp | grep -Fx "127.0.0.1:$nova105_host_port"

nova105_volume=$(sudo docker inspect --format \
  '{{range .Mounts}}{{if and (eq .Destination "/state") (eq .Type "volume")}}{{.Name}}{{end}}{{end}}' \
  "$nova105_container")
[[ "$nova105_volume" == nova-cloud-teacher_state ]]
nova105_state=$(sudo docker volume inspect --format '{{.Mountpoint}}' "$nova105_volume")
nova105_token_dir=$(sudo docker inspect --format \
  '{{range .Mounts}}{{if and (eq .Destination "/run/secrets") (eq .Type "bind")}}{{.Source}}{{end}}{{end}}' \
  "$nova105_container")
[[ "$nova105_token_dir" == "$nova105_config/secrets" ]]
sudo test -s "$nova105_state/budget.db"
printf 'Previous image %s\nProduction state volume %s\n' "$nova105_previous_image" "$nova105_volume"
```

## 2. Preserve the database and pin the reviewed source

Use the confirmed, reviewed Build 105 backend source SHA. Substitute the full
GitHub commit SHA supplied with the deployment authorization. The checkout
command never targets the app's production branch for a write.

```bash
read -r -p 'Reviewed backend commit SHA: ' nova105_commit
[[ "$nova105_commit" =~ ^[0-9a-f]{40}$ ]]
nova105_checkout="$HOME/nova-brain-${nova105_commit:0:12}"
git init "$nova105_checkout"
git -C "$nova105_checkout" remote add origin "https://github.com/$nova105_repo.git"
git -C "$nova105_checkout" fetch --depth=1 origin "$nova105_commit"
git -C "$nova105_checkout" checkout --detach FETCH_HEAD
[[ "$(git -C "$nova105_checkout" rev-parse HEAD)" == "$nova105_commit" ]]
[[ -z "$(git -C "$nova105_checkout" status --porcelain)" ]]
```

If a GitHub checkout requires authentication, use your existing authorized
GitHub authentication. Keep access tokens out of the URL and terminal history.

Back up the running ledger through SQLite's online backup API. The live
database is opened read-only. Keep the backup root-owned and private. This
snapshot is for recovery and audit. An image rollback must continue to use
the live database, including any newer reservations.

```bash
nova105_backup=$(sudo mktemp -d /var/backups/nova-brain-build105.XXXXXXXX)
sudo python3 - "$nova105_state/budget.db" "$nova105_backup/budget.db" <<'PY'
import os
import sqlite3
import sys
from contextlib import closing
from pathlib import Path

os.umask(0o077)
live, saved = map(Path, sys.argv[1:])
with closing(sqlite3.connect(f"{live.resolve().as_uri()}?mode=ro", uri=True, timeout=10)) as source:
    with closing(sqlite3.connect(saved, timeout=10)) as snapshot:
        source.backup(snapshot, pages=128)
        if snapshot.execute("PRAGMA quick_check").fetchall() != [("ok",)]:
            raise SystemExit("Backup verification failed. Keep the current deployment.")
print("Production ledger snapshot verified.")
PY
printf 'Ledger snapshot and proxy backup directory %s\n' "$nova105_backup"
```

Identify the **existing** HTTPS site file containing the
`brain.jamestraynor.co.uk` server block. Review the deployed NGINX configuration
locally and keep it out of chat. Resolve a `sites-enabled` symlink to the
actual source file so the backup cannot be accidentally loaded as a site.

```bash
sudo nginx -T 2>&1 | awk '
  /^# configuration file / { file = $0 }
  /server_name[[:space:]]+brain[.]jamestraynor[.]co[.]uk[[:space:]]*;/ { print file }
' | sort -u
read -r -p 'Existing HTTPS site source file: ' nova105_site_input
nova105_site=$(sudo realpath -e -- "$nova105_site_input")
sudo test -f "$nova105_site"
sudo cp -a -- "$nova105_site" "$nova105_backup/nginx-brain.conf"
```

## 3. Upgrade the existing container and repair the public route

Keep the existing owner token, OpenAI key, SQLite volume, funded cycle,
request limit and cumulative allowance. OpenAI lists GPT-5 mini as shut
down on 11 December 2026. Back up the live settings before migrating to
GPT-6 Luna. The production OpenAI project must have access to the new model.
Leave paid analysis disabled if the current cycle is expired, halted or
cannot cover the revised reservation. Do not replenish it through deployment.

```bash
sudo cp -a -- "$nova105_config/settings.env" "$nova105_backup/settings.env"
sudoedit "$nova105_config/settings.env"
```

Update the existing values in place. Use a reservation of at least 211,000
microdollars for this output cap. Keep any higher existing reservation only
if it remains within the currently approved allowance.

```dotenv
NOVA_CLOUD_TEACHER_MODEL=gpt-6-luna
NOVA_CLOUD_MAX_OUTPUT_TOKENS=1000
NOVA_CLOUD_REASONING_EFFORT=low
NOVA_CLOUD_MAX_REQUEST_MICRO_USD=211000
NOVA_CLOUD_ANALYSIS_APPROVED=false
NOVA_CLOUD_AUTOMATIC_APPROVED=false
```

Start with paid analysis and automatic uploads off so an existing Guardian
queue cannot spend before readiness is confirmed. Leave the funded cycle ID,
expiry, confirmed funds and cumulative spending caps as they were. The hosted
status probe reports whether enough of the approved allowance remains for the
new reservation.

```bash
cd "$nova105_checkout/scripts/cloud_teacher"
sudo env NOVA_CONFIG_DIR="$nova105_config" NOVA_HOST_PORT="$nova105_host_port" \
  COMPOSE_PROJECT_NAME="$nova105_project" bash deploy.sh

nova105_after=$(sudo docker ps -q \
  --filter "label=com.docker.compose.project=$nova105_project" \
  --filter label=com.docker.compose.service=teacher)
[[ -n "$nova105_after" ]]
[[ "$(sudo docker inspect --format '{{.Config.Image}}' "$nova105_after")" == "nova-cloud-teacher:$nova105_commit" ]]
[[ "$(sudo docker inspect --format \
  '{{range .Mounts}}{{if eq .Destination "/state"}}{{.Name}}{{end}}{{end}}' "$nova105_after")" == "$nova105_volume" ]]

sudo python3 verify-assistant.py "http://127.0.0.1:$nova105_host_port" \
  --token-file "$nova105_config/secrets/owner-token"
```

If the HTTPS route still returns 404, edit only the existing Nova Brain
HTTPS virtual host.

```bash
sudoedit "$nova105_site"
```

Extend its anchored allowlist to include the exact assistant path. The
repository example keeps the existing location body, authorization forwarding,
rate limiting, TLS and request body limit.

```nginx
location ~ ^/(health|guardian/(status|analyze)|assistant/ask)$ {
    # Keep the site's existing rate, proxy and timeout directives here.
}
```

Keep the existing `Authorization` header forwarding, equivalent to
`proxy_set_header Authorization $http_authorization;`, and the verified
loopback upstream. Keep access logging disabled for this private API. Leave
unrelated virtual hosts and catch-all handling alone. If `nginx -t` fails,
restore the saved site file before any reload.

```bash
sudo nginx -t
sudo systemctl reload nginx
sudo python3 verify-assistant.py "$nova105_origin" \
  --token-file "$nova105_config/secrets/owner-token"
```

## 4. Confirm readiness without sending a question

The supplied verifier expects an unauthenticated GET to be rejected with
HTTP 401, an authenticated GET to advertise the assistant, and a POST
without consent or message content to return HTTP 400. These probes never
reserve budget or call OpenAI. Send the output only if troubleshooting
requires it. It contains readiness flags, not credentials.

The authenticated status below additionally confirms that the hosted
assistant advertises Build 105's extended context and reports the current
production allowance. It performs one GET. The token is read from its file
and never placed in a shell history entry or argument value.

```bash
sudo python3 - "$nova105_origin" "$nova105_config/secrets/owner-token" <<'PY'
import json
import sys
from pathlib import Path
from urllib.request import ProxyHandler, Request, build_opener
from server import NoRedirect

origin, token_path = sys.argv[1:]
url = origin.rstrip("/") + "/assistant/ask"
headers = {"Authorization": "Bearer " + Path(token_path).read_text().strip(),
           "Accept": "application/json", "Cache-Control": "no-store"}
with build_opener(ProxyHandler({}), NoRedirect()).open(Request(url, headers=headers), timeout=10) as reply:
    body = reply.read(32769)
    if len(body) > 32768:
        raise SystemExit("Unexpected assistant status response size.")
    status = json.loads(body)
budget = status.get("budget") or {}
report = {
    "authenticated": status.get("status") == "authenticated",
    "model": status.get("model"),
    "request_reservation_micro_usd": budget.get("request_reservation_micro_usd"),
    "remaining_micro_usd": budget.get("remaining_micro_usd"),
    "assistant_available": status.get("assistant_available") is True,
    "assistant_context_max_chars": status.get("assistant_context_max_chars"),
    "analysis_enabled": status.get("analysis_enabled") is True,
    "approved_requests_remaining": budget.get("approved_requests_remaining"),
    "expired": budget.get("expired"),
    "paid_requests_halted": budget.get("paid_requests_halted"),
}
print(json.dumps(report))
if not report["authenticated"] or not report["assistant_available"] or report["assistant_context_max_chars"] != 4096:
    raise SystemExit("The endpoint has not confirmed Build 105 assistant readiness.")
PY
```

In NovaOS, select **Nova Brain Server** and use **Test assistant route**.
That uses the existing saved production connection and does not transmit a
message. The route may authenticate while analysis is intentionally disabled.

If the production ledger is current and can cover the reviewed reservation,
enable manual paid analysis only when ready to run the approved fictional
Android check. Set `NOVA_CLOUD_ANALYSIS_APPROVED=true`, keep
`NOVA_CLOUD_AUTOMATIC_APPROVED=false`, and rerun the same `deploy.sh` command
from step 3 against the same Compose project. Verify the authenticated route
first. Use the owner-approved production verification allowance to send a
fictional Ask Nova question and a contextual follow-up. Then verify a
reviewed fictional excerpt in Guardian and a reviewed fictional conversation
selection in What’s Up. Check the production reservation count after each
approved transfer. If an outcome is uncertain, check the ledger before
retrying. Keep automatic uploads disabled. Each Build 105 cloud transfer
requires fresh approval. The 19 fictional development slots belong to the
separate development ledger.

## Roll back the server or proxy if needed

Use the verified previous image tag and the same live SQLite volume and
credentials. Restore the backed-up server settings first. If they select a
retired model, disable paid analysis before starting the old image. Restore the proxy file if its change caused the
failure. Leave the ledger snapshot available for recovery. Never restore a
pre-deployment snapshot over a ledger with newer reservations.

```bash
sudo cp -a -- "$nova105_backup/settings.env" "$nova105_config/settings.env"
sudoedit "$nova105_config/settings.env"
# Set NOVA_CLOUD_ANALYSIS_APPROVED=false if the restored model was retired.
cd "$nova105_checkout/scripts/cloud_teacher"
sudo env NOVA_CONFIG_DIR="$nova105_config" NOVA_HOST_PORT="$nova105_host_port" \
  COMPOSE_PROJECT_NAME="$nova105_project" bash rollback.sh "$nova105_previous_tag"
sudo cp -a -- "$nova105_backup/nginx-brain.conf" "$nova105_site"
sudo nginx -t
sudo systemctl reload nginx
```

A process or SSH failure can end the shell while the service is still
running. The previous image tag and backup directory were printed above.
Reconnect, re-establish the verified paths and use those saved values.
