# Deploy the independent NovaOS OpenAI gateway on Cloudflare Workers

The Worker provides the same authenticated assistant contract that Build 105
uses for its **OpenAI API gateway** choice. Deploy it in a separate Cloudflare
Worker with its own D1 database, token and OpenAI project key. This deployment
uses a new allowance and leaves the Nova Brain VPS and its development ledger
alone.

Use an owner-supplied project key as the Worker’s `OPENAI_API_KEY` secret.
The Android app authenticates to the selected Worker with a separately
rotatable owner token. This keeps OpenAI credentials server-side and puts
every gateway request through the allowance ledger. OpenAI’s mobile key
guidance calls for routing these requests through a backend.

## Deploy with spending disabled

Run these commands from a reviewed checkout on a machine with Node.js 22.19
or later and access to your Cloudflare account. In the Cloudflare dashboard, enable
`workers.dev` for the account if needed. The example uses the generated
`workers.dev` HTTPS origin. A custom hostname is optional.

```bash
cd scripts/cloud_gateway_worker
node --test gateway.test.mjs
npx wrangler@4.173.1 login
npx wrangler@4.173.1 whoami
npx wrangler@4.173.1 d1 create nova-openai-gateway-ledger
cp wrangler.example.toml wrangler.toml
```

For an existing Worker, keep its configuration and D1 binding and skip the
database creation and template copy. In the ignored local `wrangler.toml`,
enter the database ID returned by D1
and keep `ANALYSIS_ENABLED = "false"`. The worker and database names are
examples. If you change either name, keep the binding and commands aligned.
Keep Workers observability and preview URLs disabled. The Worker and D1 ledger do not log or store message content. Cloudflare and
OpenAI process the exact text that the owner approves, and their platform
data controls still apply. Verify that account-level logging or forwarding
does not capture request bodies or Authorization headers.

```bash
npx wrangler@4.173.1 d1 migrations apply nova-openai-gateway-ledger --remote --config wrangler.toml
npx wrangler@4.173.1 deploy --config wrangler.toml
npx wrangler@4.173.1 secret put OWNER_TOKEN --config wrangler.toml
npx wrangler@4.173.1 secret put OPENAI_API_KEY --config wrangler.toml
```

Enter the values only at Wrangler's prompts. Generate a fresh owner token
with `openssl rand -hex 32` and keep it in your password manager. Set
`OPENAI_API_KEY` to a dedicated project key eligible for GPT-6 Luna on the
standard global Responses endpoint. Enter the **owner token** in NovaOS
when you connect the provider. Keep the OpenAI key within Cloudflare.
If you run Wrangler on a signed-in workstation, review the target Cloudflare
account and Worker name before the deployment.

## Verify and enable an approved allowance

From `scripts/cloud_gateway_worker`, run the shared verifier with the
Worker origin printed by Wrangler. Enter the owner token at a hidden prompt.
This command checks authentication, consent rejection and readiness flags
without asking OpenAI a question.

```bash
read -r -p 'Worker HTTPS origin: ' nova_gateway_origin
read -r -s -p 'Gateway owner token: ' nova_gateway_token
printf '\n'
python3 ../cloud_teacher/verify-assistant.py "$nova_gateway_origin" \
  --gateway-preflight --token-file <(printf '%s\n' "$nova_gateway_token")
unset nova_gateway_token
```

The preflight checks the Worker identity before sending its owner token.
Expect authenticated assistant status, `analysis_enabled: false` and
consent rejection. To enable paid traffic, preserve the current configured cumulative allowance and separate UTC monthly allowance (both in millionths of a US dollar). Legacy expiry and request count apply only to legacy routes; Build 109 manual chat and Build 108 automatic message analysis use the persistent monetary policy. Do not change the owner-approved monetary limits. For a first deployment use only figures explicitly approved by the owner. Each request
holds 264,000 microdollars ($0.264) before dispatch. This deliberately
conservative reservation uses the published full model context and capped
standard output. Replays, failed responses and ambiguous outcomes never
release a reservation automatically. An unresolved request is counted in
the UTC monthly allowance even after a month boundary. D1 stores UUIDs,
timestamps, reservations and outcome labels.

Set `ANALYSIS_ENABLED = "true"`, deploy to the same Worker and D1 binding,
then repeat the verifier above with `--require-gateway` in place of
`--gateway-preflight`. Android should report
the gateway authenticated and, on Build 109 with the updated deployment, show its remaining configured monetary allowance. Select
**OpenAI API gateway** in NovaOS and use **Test connection**, then send one
owner-approved fictional question and one contextual fictional follow-up.
Check that both replies are genuine, that the same D1 ledger contains exactly two distinct settled request IDs and that spending decreases only by their verified usage or conservatively retained reservations, with no VPS allowance change. Do not require two full reservation charges for successful verified usage. Keep private
messages out of deployment tests.

## Build 106 production verification

Run the same verifier with `--require-gateway --live-synthetic` after
configuration. It checks the separate Worker health route, owner
authentication and consent rejection, then uses at most four paid requests
to verify a two-turn conversation, selected-message analysis and an optional
reply draft. The script uses only fictional input and prints request IDs and
outcomes without logging credentials or content. Run it separately with the
Nova Brain production HTTPS origin, that server's own token file and
`--live-synthetic`. Review the allowance changes independently. A failed
paid check requires inspection of the existing ledger before another run.

On the integrated Android candidate, repeat the scenarios with fictional
messages in Ask Nova, What's Up Nova Mode and Guardian. Switch providers
within the conversation, review the exact approved content, and confirm a
follow-up begins without the earlier provider's transcript. Confirm
Local-only has no network traffic and that selected messages remain scoped
to the active conversation and account. Record source SHA, provider and
outcome without private excerpts.

## Pause, update or roll back

Set `ANALYSIS_ENABLED = "false"` and redeploy with the same D1 binding to
pause paid traffic. Before lowering quotas, leave the gateway disabled until
any in-flight requests have drained, then deploy the new values. Before
rolling back an executable version, check its allowance settings and keep
the same database. Preserve all rows, including in-flight and uncertain
reservations. Do not create a fresh database to recover spent allowance.
The Worker does not manage charges from other clients, paid Cloudflare usage
or OpenAI invoices.

- [Cloudflare Worker secrets](https://developers.cloudflare.com/workers/configuration/secrets/)
- [Cloudflare D1 migrations](https://developers.cloudflare.com/d1/reference/migrations/)
- [OpenAI API key safety](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety)
- [OpenAI GPT-6 Luna and published pricing](https://developers.openai.com/api/docs/models/gpt-6-luna)

## Build 108 automatic message budget

The separately enabled `/messages/analyze` route uses the same existing D1
ledger and configured cumulative and monthly monetary limits. Its authenticated
`/messages/status` reports `message_analysis_budget_only: true`, a null
request-count allowance and no legacy expiry check. Explicit
`MESSAGE_ANALYSIS_ENABLED = "true"` and overall paid-availability approval
remain mandatory; no endpoint is enabled by this documentation.

Automatic messages hold the unchanged full 264,000 microdollar upper bound
before provider dispatch. A validated exact GPT-6 Luna standard-tier response
with complete consistent token usage, zero cache writes/reads, no tool usage and
reasoning usage within the output total can settle that reservation using the
same reviewed rates as `cloud_teacher/protocol.py`, rounded up to a microdollar.
Missing settlement metadata, invalid advisories, failure or ambiguous outcomes
retain the full bound; unverified pricing or a usage overrun halts paid traffic.
Settled UUIDs remain in the ledger. The returned usage cost is an estimate from
reported tokens, not an independently verified invoice.

Keep the existing database and monetary configuration. Do not add money,
reset the ledger or enable live paid tests during source-only verification.
Any other client/provider charges are outside this gateway ledger.

## Build 109 manual Nova chat budget

The authenticated `/assistant/ask` route advertises `assistant_budget_only: true` and uses the same persistent monetary ledger as message analysis. Legacy request count and expiry settings no longer gate manual chat. The existing cumulative and UTC monthly dollar caps remain in force, along with the explicit `ANALYSIS_ENABLED` setting, owner token, per-request consent, duplicate UUID rejection, reservation and pricing halt. Keep the current D1 database and configured monetary values; updating the app alone cannot change a deployed Worker. Do not deploy or send paid traffic as part of source-only verification.

Manual chat uses the same conservative token-usage settlement as automatic message analysis. Incomplete or unverified usage retains the full reservation; this is not a verified provider invoice.
