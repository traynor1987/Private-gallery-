# Build 106 production AI setup and verification

## Nova Brain production

The documented production origin is `https://brain.jamestraynor.co.uk`. A
credential-free check on 16 December 2026 at 20:43 UK time returned HTTP 200 and
`{"status":"ok"}` from `/health`. The public `/assistant/ask` returned an
Nginx HTML 404. The repository version of
[the Nginx site](../../scripts/cloud_teacher/nginx-brain.conf) already routes
both paths to the same loopback deployment. Compare the active site and live
container with the reviewed config before changing them. The 404 predates
authentication and does not establish whether the private upstream is
outdated, in staging, or configured for paid requests.

An authorised VPS administrator can compare local and public `/assistant/ask`
on the existing service, preserving its token, original production allowance
and state volume. A local 401 and public 404 isolate the proxy routing. A local
404 points to an upstream that lacks the route. Use the existing
[production repair procedure](../../scripts/cloud_teacher/PRODUCTION-TERMUX.md)
over the approved SSH route. Verify locally before changing the live virtual
host. Run the authenticated verifier after its live health and assistant
status agree. No staging environment or preview allowance is required.

## Independent OpenAI provider

1. Sign in to Cloudflare on an authorised machine and open the Build 106
   checkout. Follow the [Worker and D1 commands](../../scripts/cloud_gateway_worker/DEPLOYMENT.md)
   with spending disabled. Wrangler will print the Worker's HTTPS origin.
2. At Wrangler's secret prompts, set a dedicated OpenAI project key and a
   freshly generated Worker owner token. Keep the project key in Cloudflare.
   Save the owner token in your password manager. Use a distinct token from
   Nova Brain.
3. Run the authenticated preflight using the Worker HTTPS origin and its
   token file. Confirm health, authentication and a rejected unapproved
   request. Configure the approved expiry, request allowance and both
   spending limits. Redeploy the same Worker over the same D1 ledger.
4. On NovaOS open the AI provider connection settings, select **OpenAI API
   gateway**, and save the Worker HTTPS origin and the Worker owner token.
   **Test connection** checks the connection and reported policy. The OpenAI
   project key stays in Cloudflare.
5. Run the [production synthetic checks](../../scripts/cloud_gateway_worker/DEPLOYMENT.md#build-106-production-verification)
   against each provider separately. In Ask Nova, What's Up Nova Mode and
   Guardian's **Analyse with Nova**, use **AI provider** to switch without
   leaving the current conversation. Test OpenAI with Nova Brain unavailable.
   Use fictional messages through the consent prompt to verify selected-message
   analysis and a suggested reply. Confirm Local-only stays offline.

The historical `openai-gateway.jamestraynor.co.uk` hostname documented for
the old Docker gateway did not connect during the public probe on 16 December.
The Build 106 OpenAI route uses the independent Cloudflare Worker origin.
The existing old gateway configuration can be retained as historical evidence.

## Acceptance evidence

Record the exact Android candidate SHA, provider, production origin, checks
performed, request UUIDs and confirmed outcomes. Keep credentials, selected
message contents and model outputs out of the public record. Successful
authenticated status checks and simulated-provider tests verify contracts.
Live, consented Android replies are required for provider acceptance.
