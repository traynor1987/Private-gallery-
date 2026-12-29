# Build 112 shard 8 recovery boundary — inactive draft

This is not a release/certification receipt or authorization. It preserves the
original frozen source, original security run and every existing check. It is a
proposed boundary for a separate recovery lane without rerunning shards 1–7.

## Verified baseline

- Frozen original source/tree `75add727673a17ea3704eabe88094828d80b9a87` / `b6b56a5447adafb6283f224015bb5e8a58a984a3`.
- Normal run 52556203433 attempt 2: successful shards 1–7; failed shard 8.
- Original prepared input archive, recipient archive and all seven evidence
  archives downloaded and independently SHA-256 checked; every indexed file
  verified and every retained Android case matched the exact original plan.
- Original plan SHA-256 `d0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921`.
- 1,499 retained Android cases; 230 shard-8 cases in seven batches; 1,346 JVM
  cases. All counts are disjoint exact inventory, not an aggregate PASS.
- Correction `e47a1f00901f1d2a614adba7b4ea0ed80f534255`: one test selector only.
  Android 17 diagnostic 52579371569 / artifact 18171071105 passed exactly one
  case, with no skipped cases. Artifact SHA-256 checked.
- Original normal debug pair uses versionCode 71 / versionName
  1.7.38.7-TEST-ONLY, not the source-only focused debug preview variant.
  Original APKs are signed with the same disposable debug certificate.
  The original shared archive has no signing key; do not obtain, recreate or
  bypass it, and do not re-sign an original artifact.

## Recovery gate (not yet implemented or authorized for execution)

1. Authenticate original run, actor, triggering actor and GitHub repository,
   workflow, every producing job/attempt and upload log, every artifact byte,
   plan and original recipient check using the existing collector. The local
   byte/inventory check and record are preparation, not substitute authority.
2. Independently verify exact correction/source tree and allowed recovery
   overlay; no product source, model assets, release controls, Gradle config,
   security checks or other test assertions may change.
3. Prepare a separately owner-pinned recovery-only workflow. Reuse exact
   approved producer 52520375183, artifact 18151696824/metadata 18150049514;
   do not regenerate inputs. Build only a fresh matched disposable debug
   app/instrumentation pair if permitted. Verify exact original toolchain,
   normal debug variant, manifest and product payload. The proposed comparator
   checks all ZIP member names and uncompressed bytes and compression type;
   no signature or resource exclusions, verifies original and recovered
   debug signer pairing. It reports equivalence, not byte identity.
   A mismatch is a hard failure, not a reason to bypass a check.
4. Prove the corrected test APK was compiled from the exact test-only source,
   independently rediscover the complete original Android case inventory, and
   retain actual compiled test classes and build/metadata hashes.
5. Execute exactly the seven authenticated shard-8 batches (230 cases), using
   original normal fixture setup/cleanup, toolchain, storage, media, origin,
   VPN/Tor, exact report and no-skips checks. Preserve the complete original
   plan and original evidence as read-only; bind a separate recovery execution
   plan to the actual new APK pair, source/tree and run, not invented original
   execution identity. No live AI, production signing, or publication.
6. Independently review dual-provenance evidence admission. The standard
   collector requires one original exact source/tree/run, app hash,
   instrumentation hash and plan digest. It cannot accept new pair receipts.
   Recovered evidence must remain separately identified, never overwrite the
   original receipts or authorize a release unless an explicitly reviewed
   recovery admission is approved. No routine rerun of the original failing
   APK, no weakening of the established gate.

The comparator and its tests only implement the package-equivalence boundary.
They do not implement the owner-authenticated recovery workflow or new evidence
admission. Neither is active; no production branch, signing, variables or
standard certification workflow has been changed.
