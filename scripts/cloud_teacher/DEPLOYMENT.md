# Nova Brain Cloud Teacher on James's VPS

The service uses an isolated Compose project, local port 8787 and a dedicated NGINX virtual host. Keep it loopback-only on the current Ubuntu 24.10 host. Before public activation, migrate to a supported Ubuntu LTS with security updates. Back up the VPS, Portainer state, NGINX configuration and any databases before migration. A side-by-side migration lets you verify the replacement before changing DNS.

## Loopback staging without OpenAI calls

From your own terminal, connect using your existing SSH access.

```sh
ssh ubuntu@79.137.32.206
sudo ss -ltn '( sport = :8787 )'
git clone --branch feature/novaos-sanctuary-integration https://github.com/traynor1987/Private-gallery-.git nova-cloud-source
cd nova-cloud-source/scripts/cloud_teacher
sudo install -d -m 0700 /etc/nova-cloud-teacher
sudo install -d -o 10001 -g 10001 -m 0700 /etc/nova-cloud-teacher/secrets
printf '%s\n' 'NOVA_CLOUD_TEACHER_MODEL=staging' | sudo tee /etc/nova-cloud-teacher/settings.env >/dev/null
sudo chmod 0600 /etc/nova-cloud-teacher/settings.env
openssl rand -hex 32 | sudo sh -c 'umask 077; cat > /etc/nova-cloud-teacher/secrets/owner-token; chown 10001:10001 /etc/nova-cloud-teacher/secrets/owner-token'
sudo bash deploy.sh
curl --fail --silent --show-error http://127.0.0.1:8787/health
```

Use the initial setup commands only for a fresh configuration. Keep an existing settings file and token during upgrades. Check that port 8787 is unused first. If you use another port, set `NOVA_HOST_PORT` for both deploy and rollback and change the upstream in the dedicated NGINX file. Use a current Docker Engine with loopback port publishing support. The image is tagged by repository commit. Keep the preceding image for rollback.

## Isolated staging on Ubuntu 24.10

From the existing checkout, run the commands below on the VPS. Use a current Docker Engine with loopback-only publishing support (28.0 or later). Staging uses its own Compose project and binds to `127.0.0.1:8788`. If that port is occupied, supply a free port with `sudo env NOVA_STAGING_PORT=YOUR_PORT bash deploy-staging.sh`.

```sh
cd ~/nova-cloud-source/scripts/cloud_teacher
sudo bash deploy-staging.sh
curl --fail --silent --show-error http://127.0.0.1:8788/health
curl --silent --output /dev/null --write-out '%{http_code}\n' http://127.0.0.1:8788/guardian/status
sudo sh -c 'printf "Authorization: Bearer %s\n" "$(cat /etc/nova-cloud-teacher/secrets/owner-token)"' |
  curl --fail --silent --show-error --header @- http://127.0.0.1:8788/guardian/status
```

Expect health status `ok`, HTTP 401 without authentication, and authenticated status with `analysis_enabled: false` and `budget: null`. The existing owner token is mounted read-only. Staging skips funded settings and mounts neither the OpenAI key nor the production budget volume. Keep NGINX pointed at its existing upstream. Stop staging with `sudo bash deploy-staging.sh down`. The production deploy and rollback scripts retain their funded-host checks.

## HTTPS after the OS migration

Confirm the domain points to the supported host, including any AAAA record. Check `sudo nginx -T` for an existing server block for this domain. Use a new site file and preserve all existing sites.

1. Create `/var/www/nova-cloud-acme`. Add a temporary HTTP-only server block for `brain.jamestraynor.co.uk` in its own sites-available file. Use the port 80 block from `nginx-brain.conf`, with its catch-all location returning 404 until TLS is ready. Enable only that site and run `sudo nginx -t && sudo systemctl reload nginx`.
2. With Certbot installed on the supported host and port 80 reachable, run `sudo certbot certonly --webroot -w /var/www/nova-cloud-acme -d brain.jamestraynor.co.uk`.
3. Replace only the temporary site file with `nginx-brain.conf`. Run `sudo nginx -t && sudo systemctl reload nginx`. Confirm `curl --fail https://brain.jamestraynor.co.uk/health` works. Configure the Certbot deploy hook to reload NGINX after successful renewal and run `sudo certbot renew --dry-run`.

## Enable analysis only when authorised

Create `/etc/nova-cloud-teacher/secrets/openai-key` using a secure editor on the VPS. Set ownership to `10001:10001` and mode `0600`. Keep secrets outside the checkout. Configure a supported OpenAI model and set the following non-secret values in `settings.env`.

- `NOVA_CLOUD_CREDIT_CYCLE` is the unique funded cycle identifier. Keep it stable through redeployments.
- `NOVA_CLOUD_CREDIT_EXPIRY` is the actual expiry as Unix seconds.
- `NOVA_CLOUD_CONFIRMED_CREDIT_MICRO_USD` is the verified available credit in millionths of a dollar.
- Set `NOVA_CLOUD_TEACHER_MODEL=gpt-6-luna` for the production migration. Keep the existing ledger database, funded cycle identifier, expiry, approved request limit and spending cap.
- `NOVA_CLOUD_MAX_OUTPUT_TOKENS` defaults to 1000 and accepts 16 through 128000. This includes reasoning tokens.
- `NOVA_CLOUD_REASONING_EFFORT` is optional. GPT-6 Luna accepts `none`, `low`, `medium`, `high`, `xhigh` and `max`. Set `low` for short advisory responses or omit it to use the model default.
- `NOVA_CLOUD_MAX_REQUEST_MICRO_USD` must cover the request bound. For GPT-6 Luna it is `210000 + NOVA_CLOUD_MAX_OUTPUT_TOKENS` microdollars, including a full input context at long-context Standard pricing and the whole output cap. Use at least `211000` with the default output cap and keep the existing cumulative approved ceiling. If the current remaining allowance cannot cover the new bound, leave analysis disabled. [OpenAI pricing](https://developers.openai.com/api/docs/pricing)
- Luna requests disable prompt caching, tool use and provider response storage. Missing usage or an upstream failure retains the whole reservation. Unexpected cache activity, model, tier or tools halt new paid requests for pricing review.
- `NOVA_CLOUD_LIMIT_MICRO_USD` is optional and can lower the default $90 ceiling.

Run `sudo bash deploy.sh` again. Test authenticated status first. A successful health check does not call OpenAI. Use only a synthetic message for the first approved analysis. The SQLite volume retains reservations across restarts. Never remove it during routine deployment or rollback. NGINX access logs and container logs are disabled for this service.

## Ask Nova on the existing Nova Brain VPS

The same service handles `GET /assistant/ask` to check route availability, authentication
and spending status, and `POST /assistant/ask` for a single owner-confirmed question.
The app uses **Check cloud chat** on the Intelligence dashboard to run the GET.
The GET carries no question and creates no reservation. Guardian keeps its existing routes.

From the existing source checkout, use a clean worktree of the reviewed Intelligence
commit. On staging, run `sudo bash deploy-staging.sh` from that worktree's
`scripts/cloud_teacher` directory, then verify the private loopback port.

```sh
sudo python3 verify-assistant.py http://127.0.0.1:8788
```

For an authorised rollout on the supported funded host, use the existing `deploy.sh`
from that same directory. Keep the current owner token, settings, host port and
SQLite volume. Back up the existing Nova Brain NGINX site file outside
`sites-enabled`. Extend its existing exact route allowlist to include
`/assistant/ask` and keep the shared rate limit, authorization header, TLS and
upstream. The checked-in `nginx-brain.conf` shows the route. Validate with
`sudo nginx -t` before reloading NGINX. Use the existing rollback procedure and
restore the backed-up site file if the route check fails and you need to undo the
rollout. A backend update on its own cannot fix a proxy 404.

```sh
sudo python3 verify-assistant.py https://brain.jamestraynor.co.uk
```

The verifier uses the owner-token file on the VPS. It expects an unauthenticated
GET rejection, an authenticated GET with the chat capability, and an authenticated
POST rejected for lack of consent. It prints only readiness flags. A successful
staging verification reports `staging: true` and `analysis_enabled: false` and
spent no allowance. On a funded host, paid chat also requires the existing
analysis approval and enough remaining budget. Confirm a single synthetic
question in the app only after the owner approves that paid check.

## C02 encrypted Primary memory: deployment preparation, not admission

The memory service is separate from paid analysis. The reviewed source adds exact
`/memory/status` and `/memory/sync` proxy locations (only the latter has a
300 KiB opaque-body limit), an independently mounted owner-only
`memory-state` volume and a fixed private database path. Existing service routes,
TLS/authentication, rate limits, budget volume and paid-analysis gates remain as
before. Standard staging and a staging-model configuration refuse memory, even if
an approval flag is accidentally present. Production memory is also off unless
the owner separately authorises the deployment and its non-secret
`NOVA_CLOUD_MEMORY_SYNC_APPROVED=true` setting.

Before any VPS change:

- Confirm the existing host has migrated to a supported Ubuntu LTS; do not infer
  the current OS from historical setup notes. Verify existing DNS, certificate,
  route allowlist, owner access and encrypted backup/retention policy.
- Use a clean exact reviewed revision. Run `python3 qualify-memory-local.py` first
  in this directory: this creates a disposable local token and database, tests
  actual server process restarts, exact authenticated sealed receipt and terminal
  revocation, and never reads owner settings, contacts a VPS or enables paid AI.
- Preserve the existing budget/owner-token configuration and service. No new
  paid setting, funded credit, analysis permission or OpenAI key is required by
  memory. Never place settings or tokens in the repository.
- The checked-in proxy and Compose files are deployment preparation only; review
  the proposed site change, run `nginx -t` and obtain deployment authorisation
  before applying/reloading that site. Keep actual production memory disabled
  until the isolated VPS and Android device acceptance/retention/rollback gates pass.

For an explicitly authorised **read-only** verification on the VPS, use the
existing owner token file locally. The verifier sends GET only, prints booleans
only, and refuses redirects/proxies and unrecognised origins:

```sh
sudo python3 verify-memory-status.py --expect disabled
sudo python3 verify-memory-status.py --origin https://brain.jamestraynor.co.uk --expect disabled
```

Once separate deployment approval and isolated end-to-end qualification are
recorded, the operator may configure the memory approval flag and review the
fixed volume permissions/retention separately. The same status verifier with
`--expect enabled` verifies authenticated capability, **not** actual data safety,
storage rollback protection or release admission. An enabled capability alone
cannot activate the app; its independent production gate remains closed pending
qualified device/restart evidence. Do not use owner memory for the first test.

Before image rollback, remove the opt-in setting, redeploy the reviewed
memory-off image (or stop the service), verify disabled, then use the ordinary
rollback procedure. The rollback script refuses the opt-in setting or a running
memory-enabled service. Preserve the `memory-state` volume separately from the
budget volume; never remove it or restore an older copy as ordinary rollback.
A retained SQLite database and normal process restart do not prove protection
against whole-disk/VPS snapshot or Android keyring rollback. Remote deletion
does not establish erasure of old snapshots, backups or replicas.

## Historical independent Ubuntu gateway

Build 106 uses the [independent Cloudflare Worker](../cloud_gateway_worker/DEPLOYMENT.md).
The Ubuntu procedure below is retained as historical deployment context.

Deploy this optional route on an independently hosted Ubuntu LTS instance with
its own DNS and HTTPS certificate. The example virtual host uses
`openai-gateway.jamestraynor.co.uk`. Set up DNS and provision the certificate
for that name using the HTTPS steps above and the independent gateway webroot
in `nginx-openai-gateway.conf`. The gateway only exposes the authenticated
`/assistant/ask` route over HTTPS.

Create `/etc/nova-openai-gateway/settings.env` and a private `secrets` directory
with the permissions above. Generate a fresh random `secrets/owner-token` for
Android, and create a separate OpenAI project credential as
`secrets/openai-key`. Use a fresh gateway credit-cycle ID, credit expiry,
confirmed credit, spending cap, and owner-approved request count. Configure
the existing reviewed GPT-5 mini model parameters and enable manual paid
analysis only when authorised. Keep both credentials outside the checkout.
The deploy script binds only to loopback port 8790 and selects the dedicated
`nova-openai-gateway` Compose project and ledger volume. Compose explicitly
disables automatic uploads. Retain this ledger during redeployments and
rollbacks.

```sh
sudo bash deploy-openai-gateway.sh up
sudo nginx -t
sudo python3 verify-assistant.py https://openai-gateway.jamestraynor.co.uk \
  --require-gateway --token-file /etc/nova-openai-gateway/secrets/owner-token
```

Enable the dedicated NGINX site and reload NGINX after its configuration check
passes, before running the public readiness probe. The probe checks
authentication, manual-only mode, remaining request allowance and rejection
when consent is withheld. It spends no requests. Only an approved synthetic
Android request can confirm that the provider key and cloud response work
end to end. Use the gateway HTTPS origin and gateway bearer token in Android.
The OpenAI key stays on the gateway, following
[OpenAI's API key safety guidance](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety).
Run `sudo bash deploy-openai-gateway.sh rollback PREVIOUS_COMMIT_SHA` to restore
a reviewed gateway image with the same isolated ledger.

## Rollback

Run `sudo bash rollback.sh PREVIOUS_COMMIT_SHA` using the same config directory and host port. Use an image from this deployment series. Rollback keeps the SQLite volume and current configuration, including any existing spending reservations. To take the service offline, disable only its NGINX site, validate and reload NGINX, then stop only the Cloud Teacher Compose service.

## Reading reservation activity

Authenticated `/guardian/status` reports the configured reservation per request and daily and month-to-date reservations in UTC. These are conservative upper bounds, not OpenAI billing or confirmed charges. Failed upstream calls can still be billed and retain their reservation. Activity starts when this version first records a reservation. Earlier reservations still count toward the funded-cycle limit. UTC day and month changes affect reporting only. They never refill a funded cycle.

To clean up the temporary smoke-test container, first confirm its exact name with `sudo docker ps --filter name=nova-teacher-check`. If it is running, use `sudo docker stop nova-teacher-check`. A container started with `--rm` removes itself after stopping. The persistent staging service belongs to a separate Compose project and can keep running.

## Code83 paid-analysis readiness (not activation instructions)

The source now has a separate paid-availability gate. Existing funded configuration
or a saved key alone does not enable analysis: NOVA_CLOUD_ANALYSIS_APPROVED defaults
off. Do not set it to true until the owner has approved a cost-limited synthetic
trial after deployment, privacy, security and budget checks. This requirement does
not change deploy.sh supported-host restrictions or the forced-off staging image.

On an authorized supported funded deployment, the same /guardian/status reports the
existing SQLite ledger without needing approval or loading the OpenAI key. The
monthly maximum is 100000000 micro-USD (UTC), independent of funded-cycle IDs. The
existing tighter funded-cycle maximum remains90000000. The initial analysis allowance
NOVA_CLOUD_ANALYSIS_ALLOWANCE_MICRO_USD defaults250000 and the persistent
NOVA_CLOUD_APPROVED_REQUEST_LIMIT defaults1. Existing recorded spending is not reset
to make room. A higher approved operating allowance/request count requires owner
review; no Android request can change these server settings. Monthly limits can be
lowered with NOVA_CLOUD_MONTHLY_LIMIT_MICRO_USD, never raised above100000000 by clients.

Back up the existing database using SQLite's supported backup mechanism before the
additive schema migration. Preserve its volume, funded cycles and all legacy rows.
Old reservations without usage/outcome receipts remain conservative exposure; they
are not silently forgiven at rollover. Investigate them against actual provider
records before any administrative reconciliation. The API exposes no ledger-reset
or client-cost-override operation.

Approved requests carry UUID request_id plus the exact approved message/consent.
Identical retries cannot trigger another provider call. Legacy clients without UUID
receive stable owner-keyed identities. No excerpt or advisory is saved in the server
ledger; only keyed digest, UUID, dates, financial bounds and state. Missing usage
retains the full reservation. Returned usage costs use reviewed standard text rates,
not a provider invoice or live credit balance; unknown pricing halts paid dispatch.
Reasoning tokens are included in output usage, not added twice.

The OpenAI request uses store=false and no tools/background requests. This does not
assert Zero Data Retention: provider abuse-monitoring retention may still apply per
account policy. A local history deletion cannot delete provider records or erase
the security-critical spending ledger. No WhatsApp/evidence/private feedback is
automatically uploaded.


Automatic Guardian requests also require `NOVA_CLOUD_AUTOMATIC_APPROVED=true`. Leave
it unset while verifying the funded ledger, authentication, provider access and
the approved initial live test. Staging always reports automatic analysis
disabled. The existing `/guardian/analyze` endpoint validates the automatic
excerpt and spends against the same SQLite ledger and request-ID reservation as
manual requests.

## Build 108 automatic message budget

The separately approved `/messages/analyze` route uses the same existing
budget database, monetary ceiling, confirmed funding and UTC monthly exposure
as the other routes. It does not enforce the legacy approval-count or expiry
configuration; the authenticated `/messages/status` advertises
`message_analysis_budget_only: true`, null approved requests and no legacy
expiry. Legacy Guardian teacher routes retain their existing gates.
The overall paid-availability and `NOVA_CLOUD_MESSAGE_ANALYSIS_APPROVED` switches
remain mandatory; this does not enable any deployed service.

Unknown outcomes retain the same upper bound and verified reported usage settles
the reservation as before. Existing configured dollar values must be preserved.
No deployment, budget increase, ledger restart or paid synthetic request is
authorised by this note.


## Build 109 manual Nova chat budget

The authenticated `/assistant/ask` route now advertises `assistant_budget_only: true` and a null legacy request count. Manual chat still requires exact owner-approved content and the enabled analysis service. Its existing funded-cycle ceiling, separate UTC monthly ceiling, reservation bound, duplicate identity and pricing halt remain unchanged. Guardian teacher and isolated Owner Preview routes keep their previous count/expiry rules. Preserve the deployed ledger and owner-approved monetary settings. Do not increase the budget or use live requests to test a source-only change.
