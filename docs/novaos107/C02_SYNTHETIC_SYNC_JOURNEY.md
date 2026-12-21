# C02 — isolated encrypted memory sync journey

Source base: a7af9afadd63e3de2a7ac8e5b1152199722e8b0f. User-facing memory consent remains unavailable in the app. This patch implements and exercises a synthetic end-to-end transport/storage contract, not a deployed service or full C02 acceptance.

## Implemented

- Java protocol stages exactly one immutable, explicitly confirmed Primary memory snapshot against exact current consent/session authority, local revision, owner and acknowledged stream cursor. It encodes only previously reviewed allowed record kinds using the existing bounded memory codec. AES-GCM encrypts with a supplied synthetic key, a fresh provider nonce and authenticated version/stream/generation/revision metadata. Ordinary retry reuses the same exact sealed request; it cannot generate another envelope while one is pending.
- Receipt acceptance binds exact stream, generation, revision, SHA-256 of the ciphertext, active state, unchanged local revision and live authority; terminal local retirement refuses any late receipt or reopened request. Explicit synthetic decode authenticates the envelope and owner but never writes or enables memory. There are no paid provider calls.
- Isolated Python SQLite store provides transactional conditional writes, idempotent current-receipt retry, explicit reads, generation reset and terminal revoke (even before an uncertain first write); conflicting generations, gaps, duplicate identities, malformed fields and oversize input fail closed. A revoke racing an upload wins at the storage boundary regardless of order. The current row's ciphertext is removed; this is not an erasure assurance for prior SQLite journal/filesystem copies, backups or remote replicas. Maximum 32 streams including terminal tombstones, never eviction/reuse.
- Loopback-only synthetic handler exercises actual authenticated TLS with the existing authorization mechanism. Only `/memory/synthetic` exists here; this file is not imported by the deployed backend, Docker image, nginx configs or Android app. The committed wire fixture is actual Java output from the synthetic owner/key/test marker, not personal data. The server cannot prove that arbitrary supplied bytes are meaningfully encrypted, so the real endpoint must remain inaccessible until a trusted reviewed client is integrated.

## Verification

- Three Java host methods, 40 assertions passed under JDK 21 with Java 17 source/target (JDK 17 system modules not installed). Exact existing PrimaryMemoryPolicy blob fef0f3efbf498c16e632d0805554c289375e172e used. No Android runtime result claimed.
- 5 new Python unittest cases pass, including an actual loopback TLS route using a Java-generated sealed ciphertext, owner authorization, duplicate JSON rejection, idempotency, read, crash/reopen, conflicting revisions, first-put/revoke races, and refusal of paid paths (mock upstream never called).
- All 55 existing+new backend Python tests pass locally (existing server.py and other backend code unchanged).
- Run synthetic backend test locally: `cd scripts/cloud_teacher && PYTHONDONTWRITEBYTECODE=1 python3 -m unittest -v test_memory_sync`. No external access, production token or paid account required.

## Not yet admitted

Do not deploy or wire this fixture to real owner records. The existing process-lifetime local watermark cannot establish durable rollback protection across restart or OS/app-data restoration. Need independent reviewed durable client witness and actual authenticated dispatcher, proper key custody/recovery and device binding, atomic encrypted outbox + receipt journal across restart (without automatically re-enabling revoked consent), server deployment/HTTPS authentication and retention/backup policy review, exact-source Android and physical acceptance. The backend's ordinary SQLite restart persistence does not establish remote rollback resistance. No server route deployment, external receipt, production signing or AI cost incurred. C01 production provider connectivity remains a separate physical/configured acceptance limitation; this protocol carries no provider credentials or cloud analysis.
