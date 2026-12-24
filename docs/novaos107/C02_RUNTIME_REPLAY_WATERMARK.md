# C02 — process-only Primary memory replay watermark

Source baseline: `7020f58292c361272b5d833b69f9de25733b9f7b` (Build 107 development; not a frozen/certified release).

This strengthens the existing **unwired synthetic-only** local memory fixture. No network, production dispatcher, owner UI, server, device identity, sync, credentials or paid AI are introduced.

- A bounded process-lifetime watermark is scoped to the canonical existing Primary encrypted Space storage root. It records storage revision, consent revision, enabled status and a keyed fingerprint of the canonical snapshot. The random HMAC key is ephemeral; no plaintext record or unkeyed data digest is retained in the watermark.
- A successful authenticated observation establishes the expected exact revision and content. Older ciphertext, unexpected newer revisions, and same-revision substitutions are denied. Deleting the file cannot reinitialize an observed scope during that process.
- Mutations reserve the next exact revision **before** disk I/O. An uncertain failed write/retirement cannot return to the earlier snapshot in this process. A revoked watermark cannot reserve subsequent writes. The bounded scope map refuses additional scopes instead of evicting existing watermarks.
- No key-management, ciphertext format, backup policy, release gates or production routing changes. The only existing SpaceContext addition is an internal canonical-path accessor guarded by current access.

## Verification boundary

Host JDK 21 compiler, Java 17 source/target, local JUnit annotation stub. All three standalone policy/codec/watermark test entry points executed:
- Existing policy: 378 assertions, four methods.
- Existing codec: 387 assertions, three methods.
- New watermark: 31 assertions, three methods; initial no-protection API skeleton failed the deletion/reinitialization regression before implementing the watermark. Then all 796 assertions passed.

A new Android instrumentation fixture exercises real encrypted file replay, deletion, same-revision encrypted substitution and revocation across reopened contexts. It is authored, **not Android-compiled/run here**. Exact-candidate compiler/runtime acceptance remains required. No protected workflow dispatched.

## Remaining risks and blockers

This is **not a durable or hardware-backed anti-rollback anchor**: process death/restart, multiple processes, rollback of the first snapshot before it is observed, and broader filesystem/OS compromise are not covered. Its fail-closed reservation can block otherwise legitimate recovery until restart after a disk-write failure; restart also loses the process watermark. Do not consider this an acceptable production recovery policy. Existing local authority claims remain synthetic; a real dispatcher must mint and recheck authority, prevent use of retained snapshots after retirement and bind consent/owner to a trusted authenticated session. Actual records must not be supplied to this prototype. Durable trusted consent/generation anchoring, safe recovery/re-consent, server transport/identity/conflict handling, retention/deletion/export and full end-to-end acceptance remain open. C02 remains incomplete.
