# C02: Primary memory owner review and authenticated sealed sync (V12 successor)

The new Compose panel is connected to the actual witnessed encrypted outbox and explicit
queue/send/review/revoke actions. Opening the production review remains informational:
`PRODUCTION_ADMITTED` is deliberately false. Synthetic Android fixture construction is
separate and not exposed by a setting. The synthetic controller verifies individually
approved preference/task/summary, exact durable receipt, same-device read and local
terminal revoke with separate authenticated remote revocation. One stream/one record,
no automatic sync or AI context, no raw messages/Hidden/health/journal/credentials/media,
no cross-device decryption or general restore. Explicit remote revoke acknowledgement
is per current request, not persisted as a second terminal witness update.

Transport preflights an authenticated HTTPS capability, checks exact response shape,
sends only opaque ciphertext/cursor or revocable random stream ID and verifies exact
receipt. No paid analysis route, no redirects, no automatic retries, no secret export.
The owner-configured VPS bearer authorizes only the separately purpose-reviewed requests
using the existing per-provider configuration. Local consent/review does not enable AI.
Foreground/retirement guard checks apply before transport writes and after response;
an in-flight request already transmitted cannot be recalled by a local lock.

Server implementation is separate from analysis/accounting. It is disabled by default,
requires explicit approved environment configuration, denies staging and uses a
separate private database. No deployment, live owner token, production admission,
reverse proxy route, source/model admission, signing, or publication has occurred.
Existing VPS deployment configuration is unchanged; its endpoint/proxy routing,
private persistent DB placement/migration, owner authentication, retention/deletion
and restart behavior must be independently approved/verified. Android witness fixtures
still need actual compile/device/restart evidence; AndroidKeyStore markers are not
proof of hardware-backed whole-device rollback resistance.

Evidence in isolated host: 57 backend unittest cases, including actual local
TLS authenticated memory status/put/idempotent retry/read/revoke and no AI charges;
47 retained durable outbox Java checks executed against modified class. New Android
transport and controller tests authored (four transport methods and one controller
method), not run in this environment. No certification credit before actual admission.
