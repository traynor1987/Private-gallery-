# C02 — isolated Primary local-memory storage foundation

Source baseline: `6b03f71280d8a9f5e9a4d13b90addb2a2a461d2d` (Build 107 development; not a frozen/certified release).

This is an unwired, synthetic-only addition to the previously implemented memory policy. It does not itself complete C02 (consent-gated server memory sync).

## What was added

- A bounded versioned binary snapshot codec in `PrimaryMemoryPolicy`: canonical ID ordering, explicit stable codes, strict UTF-8, maximum 256 retained records and 768 UTF-8 bytes per active value, no duplicate IDs, no trailing data, no unknown fields/operations/kinds, no invalid revisions or nonempty tombstones. It uses no I/O.
- `PrimaryMemoryLocalStore` accepts only a live Primary `SpaceContext`. Its unique private namespace uses existing authenticated encrypted storage, vault key, AAD scope, atomic encrypted promotion and retirement checks. No changes to key management, authentication, encryption, backup allowlists or release gates.
- Explicit initialization is required, and the stored consent revision and policy generation must match current supplied authority. Changes require exact reviewed records plus an expected storage revision; stale writes fail without overwriting newer state. Explicit generation reset discards prior active entries/tombstones logically, while explicit local revocation disables access and preserves encrypted state. Neither action claims secure physical deletion.
- The dedicated namespace is intentionally absent from the portable backup allowlist. No user-facing route, receiver, service, provider, network, server, account or AI invocation is added.

## Verification and evidence boundary

Host JDK 21 compiler with Java 17 source/target, compiling the pure Java policy and its test classes using only a local JUnit annotation stub; their standalone test entry points executed:
- Existing `PrimaryMemoryPolicyTest`: 378 assertions in four methods passed.
- New `PrimaryMemoryStorageCodecTest`: 387 assertions in three methods passed.

Added Android instrumentation fixture `PrimaryMemoryLocalStoreTest` with isolated temporary directories, synthetic evidence access keys/owner/consent, re-open and retirement, stale revision and review rejection, reset, revocation, malformed storage, ciphertext marker check, backup exclusion and Hidden refusal. These tests are **authored, not run or Android-compiled here**. They need exact-candidate Android compilation/instrumentation before any runtime claim. No protected workflow was dispatched.

## Deliberately not wired — C02 remains open

Caller-supplied policy authority/reviews are synthetic claims, not real authenticated or owner-confirmed tokens. A production dispatcher must mint them from the current authenticated owner/session and explicit consent UI and recheck them at publication; callers must not retain/read snapshots across reauthentication. Do not pass actual records to this prototype. Existing encrypted preferences necessarily decode temporary immutable strings, so this does not promise zeroization of all heap plaintext. In-process CAS does not guarantee multi-process coordination or detect replay/deletion of the entire encrypted file. A trusted rollback-resistant consent/generation anchor and safe reset/deletion/recovery policy are missing. Revocation cannot establish remote deletion or erase old encrypted backups/file blocks.

Server protocol, identity/device mapping, key establishment, transport, remote authorization and replay protection, conflict/consent semantics across devices, retry/recovery, audit, retention/deletion, export and real end-to-end acceptance remain outstanding. None is silently deferred or considered passed. No server/deployment/credentials/network traffic, actual owner content, paid AI, production signing or publication occurred in this branch.
