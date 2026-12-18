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

From the existing checkout, run the commands below on the VPS. Use a current Docker Engine with loopback-only publishing support (28.0 or later), or the isolated legacy mode below. Staging uses its own Compose project and binds to `127.0.0.1:8788`. If that port is occupied, supply a free port with `sudo env NOVA_STAGING_PORT=YOUR_PORT bash deploy-staging.sh`.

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

## Owner-authorised legacy local compatibility (Ubuntu 24.10 / Docker 27.5.1)

Ubuntu 24.10 is end-of-life. This mode is NOT a public HTTPS deployment or
a substitute for OS security updates. Docker before 28 can expose even
localhost-published ports to adjacent network hosts:
https://docs.docker.com/engine/network/port-publishing/
The legacy files publish no ports and bind inside the container to its own
127.0.0.1. Do not use host networking, add port mappings, or change NGINX.
The staging project additionally has no network, paid credential or ledger.

Start isolated staging first (no production changes):

```sh
sudo bash deploy-staging.sh up --legacy-local
sudo env NOVA_STAGING_IMAGE_TAG="$(git rev-parse HEAD)" docker compose -p nova-cloud-teacher-staging -f compose.staging-legacy.yaml exec -T teacher python -c 'from urllib.request import urlopen; print(urlopen("http://127.0.0.1:8787/health").status)'
sudo env NOVA_STAGING_IMAGE_TAG="$(git rev-parse HEAD)" docker compose -p nova-cloud-teacher-staging -f compose.staging-legacy.yaml ps
sudo env NOVA_STAGING_IMAGE_TAG="$(git rev-parse HEAD)" docker compose -p nova-cloud-teacher-staging -f compose.staging-legacy.yaml exec -T teacher python - http://127.0.0.1:8787 --token-file /run/secrets/owner-token < verify-assistant.py
sudo bash deploy-staging.sh down --legacy-local
```

Compose requires an image tag even for exec/ps: export
`NOVA_STAGING_IMAGE_TAG=$(git rev-parse HEAD)` for commands above (use
`sudo env NOVA_STAGING_IMAGE_TAG="$NOVA_STAGING_IMAGE_TAG" docker compose ...`
if sudo strips it). No paid test is performed.

The legacy production-project mode is a **local-only replacement**;
it deliberately removes the published port, so existing NGINX may return
502. Do not run it while the existing route must remain available. Preserve
and verify the current image tag, configuration and existing ledger backup
first; do not delete volumes, reset cycles, or restore an older ledger.
It uses the same project, image naming and state volume. No automatic
paid analysis is allowed. Start with `sudo bash deploy.sh --legacy-local`;
rollback with `sudo bash rollback.sh PREVIOUS_COMMIT_SHA --legacy-local`
using a reviewed prior image from the same series. Rollback disables paid
analysis. Normal public deploy/rollback require supported Ubuntu LTS and
Docker Engine 28+.

A separate owner-approved local fictional request can be prepared only
after validating the real ledger, expiry, provider credit, all configured
caps (at most 5,000,000 micro-USD), and one approved request remaining.
`sudo bash deploy.sh --legacy-local-paid-test` is an explicit opt-in, not a funding operation.
Do not create a new credit cycle or retry an uncertain request. Requests
must be sent inside the container, using its existing credential file
without printing it; there is no public endpoint in legacy mode.

## Legacy socket cutover candidate (owner-approved single fictional test only)

This is a separate Compose project with an outbound bridge and **only a
filesystem Unix socket** for requests. There are no published TCP ports.
It retains all existing backend authentication and accounting. It uses the
existing external state volume, and refuses to start if the old reviewed
container has a configured credit cycle or an unexpected container is using
that volume. The old service, configuration, image and NGINX remain untouched.

The observed organization balance on 18 December 2026 was USD 105; the
USD 100 subscription grant expires December 23. This test deliberately
expires at 00:00 UTC December 22 and limits the existing owner approval
to USD 5 and one manual request. The cycle, UUID and expiry are fixed.
Do not rotate the cycle, delete the ledger or retry an uncertain outcome.

From a clean worktree of this reviewed commit:

```sh
sudo bash legacy-socket-test.sh
```

This builds a new, initially paid-disabled backend, checks UNIX health,
the owner authentication, budget, one-request ceiling and lack of published
ports. No provider request is made. On success, the owner can execute:

```sh
sudo bash legacy-socket-test.sh --one-fictional-test
```

It enables exactly the fixed one request in the owner-local socket, calls
the API with fictional material, prints only the fictional result and
accounting, then disables paid analysis even on an error. A failed
disable triggers stop; do not retry the request. It intentionally refuses
paid operation once the socket directory is opened for NGINX.

### HTTPS cutover, after local success

Ubuntu 24.10 remains unsupported; this does not make its kernel or host
security equivalent to supported Ubuntu. No Docker port is published by
the new backend. NGINX retains the existing TLS certificate, hostname,
path allowlist, rate limits, consent enforcement and authorization forwarding.
Inspect the live virtual host before changing it; do not replace unrelated
sites. The intended upstream directive (no URI suffix in a regex location) is:

```nginx
proxy_pass http://unix:/var/lib/nova-brain-legacy/socket/brain.sock:;
```

Before applying, confirm actual NGINX worker user/group, existing site path,
and the observed upstream; ensure the new service is paid-disabled.
Set the socket directory group to the verified worker group, mode 2750
and socket group the same, mode 0660. Never use world-writable socket
permissions. Verify worker access using a local health GET only.
Back up the actual site outside sites-enabled; extend the existing exact
route allowlist only if needed for /assistant/ask. Validate via nginx -t,
reload and run the existing read-only HTTPS assistant verifier, never
--live-synthetic (it allows multiple paid requests).
If cutover fails, restore the site backup, validate, reload and leave the
new service paid-disabled. After confirmed cutover, stop only the old
container to retire its legacy TCP port; preserve its image and the shared
state volume. Rollback must not restore an old ledger or start another
funded cycle. Review the old Docker port exposure before any rollback.

### Legacy socket test: provider failure diagnosis (18 December 2026)

The existing owner-approved fictional request has been consumed. The captured
VPS ledger showed `uncertain`, bound `102000` micro-USD, actual `NULL`, and
zero approved requests remaining. Keep analysis disabled and retain this row.
Do not run the paid test again, change its request ID, reset its cycle, change
its funding, or infer a refund from an HTTP error. The existing service and
credential configuration are unchanged by this diagnostic patch.

OpenAI's [deprecation register](https://developers.openai.com/api/docs/deprecations)
lists GPT-5 mini and its snapshot as shut down on 11 December 2026. A successful
GET model lookup is not a successful Responses POST. Retirement is a strong
explanation for the uncertain result, but its exact HTTP status or timeout
cannot be reconstructed from the existing ledger. No live generation was
performed to verify this hypothesis. A supported-model migration needs separate
review of model-specific pricing, request bound and consent before paid use;
do not silently substitute a model or re-enable the spent approval.

Authenticated, consented requests that reach the provider now expose only
fixed diagnostic stages: `provider_http` (numeric upstream status only),
`provider_timeout`, `provider_transport`, `response_size`, `response_json`,
`response_incomplete`, `response_shape`, `response_text`, or
`response_lesson`. Pricing incompatibility reports `pricing_unverified` and
still halts the ledger; missing or invalid usage reports `usage_unverified`
and retains the full reservation. The local client prints only allowlisted
error stages and numeric HTTP status, never the upstream error body, message,
credential or headers. Existing HTTP error names and codes are retained.
The 15-second upstream socket timeout and 25-second local client timeout
are unchanged; socket timeouts are not an end-to-end wall-clock deadline.
Do not retry an ambiguous outcome. Diagnostics only apply to future calls:
they do not retroactively classify or modify the consumed request.

Offline verification: `python3 -m unittest discover -v` in this directory.
The provider path is exercised with mocked HTTP responses and a temporary
SQLite ledger; no provider network access or real credentials are used.

### GPT-6 Luna migration (paid-disabled only)

The approved GPT-5 mini request is spent, not refunded. Do **not** re-run the
historical paid test. The backend's existing Luna request construction disables
storage, implicit prompt caching and tools. Current pricing documents list
standard short-context rates of $0.10 input and $0.50 output per million
tokens. Keep the conservative full-context request bound of 211000 micro-USD;
the original uncertain 102000 reservation is not increased or reconciled.

The Luna compatibility fix recognizes only the documented image generation and
web search zero-usage envelope; any nonzero, unknown, malformed or unexpected
tool invocation still halts pricing. See
https://developers.openai.com/api/docs/models/gpt-6-luna and
https://developers.openai.com/api/reference/resources/responses/methods/retrieve.

From the clean reviewed backend worktree, run **only**:

```sh
sudo bash legacy-luna-prepare.sh
```

The script checks the exact spent request in the existing SQLite volume via
read-only access, the old service and isolation, the full original funded
cycle configuration, and forces manual/automatic analysis off. It builds
before replacing only the local socket container; on failure it attempts
rollback to the previous image and disabled configuration. No changes to the
old service, original settings file, NGINX, credential files or ledger funding.
It verifies the migrated model and that the old bound, request identity and
zero remaining approvals survive. It never makes a provider request. Docker
execution and Unix socket verification still require the VPS. HTTPS cutover and
paid generation remain unverified; neither is performed by this script.

### Owner-approved second, fixed fictional Luna request

Owner approval on 18 December 2026 permits **one** additional fictional
request (bound 211000 micro-USD), cumulative count two in the same original
cycle. The original uncertain 102000 micro-USD remains intact. Maximum
combined exposure is 313000 micro-USD within the existing 5000000 ceiling.
No new cycle, funding, credentials or provider test approval is created.

From the clean new backend commit, run only:

```sh
sudo bash legacy-luna-one-test.sh
```

This requires the migrated container's exact reviewed image
`72f6364be94366db7da32348effb10b6241872de`, original host and state volume,
private socket directory, and the exact single old reservation. The normal
container is recreated with cumulative count two but **always paid-disabled**;
the old original service is not disturbed. The script uses a private socket
pair inside a short-lived docker exec process to exercise the unchanged
authenticated HTTP Handler with a fixed fictional request and UUID.
No listener or network port is opened, and the main service never loads
the provider key. Only the private process enables its own context and
discards it on exit. Existing ledger logic counts the reservation atomically
before provider access. Success reconciles verified usage; unknown outcomes
retain the full bound. The script verifies both rows and paid-disabled status
afterward. A rerun is refused after configuration or reservation consumption;
do not rotate the request ID or undo the approval count.

The script uses the already installed image with no rebuild and no changes
to the original settings/credentials or NGINX. If recreation fails before
the request, it attempts disabled-service rollback. Do not roll back the
ledger. If any failure or interruption occurs, inspect current status
read-only; do not rerun the test. No live request was made during development.
Offline provider-mocked verification exercises the actual handler through the
private socketpair with a temporary SQLite ledger.

### Post-Luna HTTPS cutover (no new paid approval)

Only after commit 03f9e975's successful fixed fictional test: the deployed
image remains 72f6364b, the current cycle has two consumed approvals and
102029 micro-USD exposure (102000 uncertain + 29 calculated usage). The
provider invoice is not verified. The paid and automatic flags remain false.

From the clean, reviewed backend worktree, run:
```sh
sudo python3 legacy_https_cutover.py apply
```
The script requires the actual active dedicated NGINX configuration to match
the reviewed template (including the older exact allowlist), or the exact
observed static landing-page fallback at /var/www/brain.jamestraynor.co.uk
with index.html and try_files $uri $uri/ =404. Otherwise it stops before making
changes. The existing static site is not edited. It changes only the upstream, disables proxy retries
and caching and adds the assistant route if necessary. It preserves TLS,
authentication forwarding, rate limits, certificate renewal route, and other
sites. It shares the socket only with the actual non-root NGINX worker group.
It saves a root-only backup in /var/lib/nova-brain-https-cutover, checks the
hostname certificate through loopback and normal DNS, checks unauthenticated
denial, consent denial, and the exact paid-disabled ledger state. It stops
the old TCP container only after these checks; on failure it attempts to
restore the previous site and private socket permissions. No rebuild,
provider call, ledger modification, or new request approval is performed.

Do not rerun on failure. If the script refuses a different live NGINX site,
inspect that dedicated configuration before preparing a narrower patch.
If later rollback is genuinely needed, the following restores the previous
site and old TCP container without restoring ledger data:
```sh
sudo python3 legacy_https_cutover.py rollback
```
That old loopback-published Docker port has the pre-28 same-L2 exposure
limitation; rollback is not an equivalent isolation posture. Do not delete
the backup or recreate the test cycle. The host is still unsupported.

### Proposed bounded single-owner manual operating window (approval required)

After the successful Unix-socket cutover at 658fec90, the existing cycle
expires at 00:00 UTC on December 22, 2026. The proposed operating policy
uses the existing $5 ceiling, not another $5 or a renewed cycle. Preserve
102029 micro-USD exposure and the two consumed request IDs. Allow at most
20 additional owner-consented requests (22 cumulative), each reserving
211000 micro-USD; if all remain uncertain, total exposure is 4322029.
No automatic upload/analysis, no provider retries, no publication.
This is an explicit, short-lived single-owner legacy exception, not the
supported-host production policy. Ubuntu 24.10 remains unsupported.

Review the proposal offline with:
```sh
python3 legacy_manual_activation.py plan
```
Do not activate until the authenticated owner separately approves this exact
window and reconfirms sufficient unexpired provider credits after accounting
for other consumers, including the independent Cloudflare Worker. The
existing configured allowance is not independent proof of current funding.
The following is the owner-approved activation command only AFTER approval:
```sh
sudo python3 legacy_manual_activation.py activate approve-20-manual-requests-within-existing-5-usd-until-2026-12-22
```
This checks the existing image, resolved Compose configuration, current
socket isolation, prior NGINX backup, unchanged TLS configuration, current
funded window and both historical reservation rows. It recreates only the
socket teacher using the same image, volume and credentials, with no
build or pull. It changes only the cumulative count and manual paid-mode
flag. GET checks and a consent-denied POST verify the live HTTPS policy;
no consent-true/provider request is performed by this utility. A short
backend restart is expected. Do not submit real requests during activation.
If interrupted, check the service before use; an abrupt host interruption
cannot guarantee automatic rollback.

Disable or roll back to the paid-disabled Unix socket service with:
```sh
sudo python3 legacy_manual_activation.py disable
```
This preserves the existing cumulative approval count, ledger and HTTPS.
On failed disabled recreation it stops the socket container rather than
leave paid analysis enabled. Emergency immediate stop:
```sh
sudo docker stop nova-cloud-teacher-legacy-socket-teacher-1
```
Never use the pre-cutover TCP rollback as a paid-mode rollback. Never reset
the ledger, use a new cycle, extend expiry or run the old fictional test.
The Worker is independently funded; this proposal is VPS-only, not an
aggregate provider account spending limit. Its status can be checked using
the existing non-paid verifier and its separate owner token.
