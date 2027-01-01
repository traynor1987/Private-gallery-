# Build 114 direct installation — inactive preparation

No signing authorization or publication route is activated by these notes.

- Preserve Build 113 release controls on release-controls/novaos-build101; last reviewed head 0734b9713d696297d4cee4584fcdf0a0d6c3f12e. Do not use the existing production publication route for a download-only candidate.
- Exact candidate must first pass correction regression, source review, fresh qualification, unsigned package, all eight shards, formal aggregation and populated upgrade fixture.
- Reauthenticate retained exact unsigned bytes, baseline certificate and all upgrade receipts. Protected rehearsal remains in the established novaos-build100-original-key-rehearsal environment with original owner marker and independent custody checks. The rehearsal retains only its approved metadata.
- For a later direct signed APK, implement a **separate** reviewed single-purpose owner approval marker and workflow. Require exact source/tree, authenticated aggregate and rehearsal, exact unsigned hash, signing certificate and signed upgrade byte identity, pre-merge open PR/main baseline, independent audit and marker-free preflight.
- No publish job, updater token, release-app credential, contents:write, main merge, or update-manifest mutation. Signing environment and signer certificate cannot change.
- Delivery destination, retention and visibility require explicit owner choice before enabling it. The public repository's Actions artifacts are not private. Existing private model storage has no APK signing/delivery authorization.
- The pre-correction baseline 5777117... has 186/186 Android checks and 13/13 model-focused JVM checks; public unsigned diagnostic is green. Those are historical evidence, not approval of future corrected bytes.
- Privacy test-only run 53194308898 must reproduce the actual retirement failure (and local-control pass). Corrected candidate must then pass fresh review and testing.
