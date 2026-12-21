# C02 V13 successor: memory-only deployment preparation

V13 already connects the reviewed Primary memory UI to the witnessed outbox,
authenticated HTTPS transport and exact receipt. Its production admission
constant remains false. The existing repository deployment instructions point
to a historical owner VPS and dedicated NGINX virtual host, but neither live
host state nor deployment/SSH/owner-token access is available to this workstream.

Source deficiencies corrected here: exact memory proxy routes, route-local
opaque body cap (existing 32 KiB paid-route cap unchanged), separate persistent
private database volume, clean-image checks including memory implementation,
supported-host requirement for memory configuration, staging-model rejection
and rollback checks refusing an active memory-enabled service. No default
approval, TLS weakening, opening of staging, paid AI call, live deployment or
signed/published output. Standard staging volume/credentials remain unchanged.

Actual local evidence: 63 Python unittest cases pass, including previous
57 and six new deployment/verification cases. The new integration qualifier
starts actual handler/configuration (not mocked) in six isolated processes with
a generated synthetic token and Java sealed fixture only, covering default off,
ordinary staging off, staging-model off, no funded budget or paid credential,
authenticated capability, exact upload/idempotence, restart/read, terminal
revocation and second restart with revoked replay rejection. The existing
loopback TLS integration remains among the 63. Shell syntax checks pass.
Docker and NGINX executables are unavailable locally, so their real deployment
syntax, named-volume permissions and supported-host configuration have not been
verified at runtime. Static source contract tests are not substitutes for those
checks. The read-only VPS status verifier is authored and tested with mocked
responses; it has not been pointed at the actual VPS or read actual owner secrets.

Remaining: verify current owner VPS host/OS/TLS/proxy/access independently;
obtain separate live deployment authorisation, qualify an isolated disposable
synthetic VPS environment, then verify actual approved Android device acceptance
and independently review durable rollback/retention policy. Same-device local
witness and ordinary database process restarts are not hardware or whole-system
rollback proofs. No C02 certification or production admission is asserted.
