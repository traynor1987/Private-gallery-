# Build 106 production AI setup and verification

## Nova Brain on the existing VPS

The production origin is `https://brain.jamestraynor.co.uk`. The 17 December
2026 public check found HTTP 200 and JSON at `/health`, and HTTP 404 and HTML
at `/assistant/ask` before authentication. The checked-in NGINX site already
allows both routes and proxies them to `127.0.0.1:8787`. The public result
alone cannot distinguish a live proxy configuration from an older upstream.

1. Open Termux and reconnect using your saved Nova Brain SSH command or host
   alias. The historical Termux deployment was documented as
   `ssh ubuntu@79.137.32.206`. Use that entry only if it still matches your
   existing trusted Termux host. Check the remembered server identity before
   proceeding. This step uses your existing local SSH key.
2. From the VPS, identify the running service and run the two read-only
   route checks below. They need no token and make no paid request.

   ```bash
   sudo docker ps --filter label=com.docker.compose.service=teacher \
     --format '{{.Names}} {{.Image}} {{.Ports}}'
   sudo nginx -t
   curl -sS --max-time 10 -o /dev/null -w 'Local assistant: %{http_code}\n' \
     http://127.0.0.1:8787/assistant/ask
   curl -sS --max-time 10 -o /dev/null -w 'Public assistant: %{http_code}\n' \
     https://brain.jamestraynor.co.uk/assistant/ask
   ```

3. If the local response is 401 and the public response is 404, correct the
   `/assistant/ask` allowlist entry in the existing HTTPS site, validate with
   `sudo nginx -t`, and reload. If the local response is also 404, check
   the running image against the reviewed backend before changing NGINX.
   If discovery shows a different project, port, mount, or server identity,
   resolve that existing deployment first. Use the exact commands in the
   [Termux repair runbook](../../scripts/cloud_teacher/PRODUCTION-TERMUX.md),
   including saving the site configuration, verifying the existing SQLite
   backup before a container upgrade, and keeping the current image for
   rollback. Standard defaults are Compose project `nova-cloud-teacher`,
   state volume `nova-cloud-teacher_state` and configuration directory
   `/etc/nova-cloud-teacher`. Leave the existing approvals, keys and budget
   ledger in place. Deploy on the existing funded host only if it meets the
   runbook's supported OS requirement.
4. From the reviewed checkout's `scripts/cloud_teacher` directory, run
   `sudo python3 verify-assistant.py https://brain.jamestraynor.co.uk`.
   It reads the existing owner-token file on the VPS and checks authentication
   and consent rejection without spending. In NovaOS, select **Nova Brain
   Server** and tap **Test assistant route**. Keep secrets in Termux, on the
   VPS, and in NovaOS's secure connection screen.

## Independent OpenAI Worker on Cloudflare

1. On a computer with Node.js, open the reviewed checkout and sign in to the
   Cloudflare account with Wrangler. Create a dedicated D1 ledger and set its
   returned ID in the local `wrangler.toml`. Keep `ANALYSIS_ENABLED = "false"`
   and follow the [Worker commands](../../scripts/cloud_gateway_worker/DEPLOYMENT.md)
   to apply migrations and deploy. Use the generated Worker HTTPS address.
2. At Wrangler's private prompts, enter a fresh Worker owner token and a
   dedicated OpenAI project key. Keep the project key within Cloudflare and
   keep the owner token in your password manager. Nova Brain credentials and
   the VPS are outside this deployment.
3. Run the Worker verifier with `--gateway-preflight` while spending is
   disabled. It checks the public Worker identity before it sends the owner
   token. It then checks authenticated status, manual-only policy and consent
   rejection. Apply the owner-approved finite allowance and use
   `--require-gateway` for the second check.
4. In NovaOS, select **OpenAI API gateway**, enter the Worker HTTPS address
   and owner token, and tap **Test connection**. Android checks the Worker
   identity before presenting the token and checks authenticated manual-only
   policy before enabling cloud analysis. Use a separate Worker origin and
   token from the Nova Brain production connection.

## Build 106 acceptance

Record the Android candidate SHA, provider, production origin and check
outcomes without private excerpts. On each provider, verify one fictional
conversation and follow-up, a consented selected-message analysis, and a
suggested reply. Confirm that the Worker works with Nova Brain unavailable,
that provider switching keeps transcripts separate, and that Local-only stays
offline. Verify the results in Ask Nova, What's Up Nova Mode and Guardian.
The backend and Worker contract checks support this step. Production AI
acceptance requires live, consented Android replies on both providers.
