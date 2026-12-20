# Isolated eight-shard preflight integration (not an active lane)

This recovery candidate is based on the exact runtime integration and
verification-only Gradle task guard correction:

- dev baseline 55d64aab760bb7815d2d5903bb3fcbb105728e32
- owned runtime integration 861488c6ee6b2cf070cdb066f7e3bbdc7d88d757
- corrected base 1aaaa73309bc4c3a074420d845c94bc04c8b136e
- shared model producer and identical four recipe blobs, plus its host tests,
  from 301d868ef5930b6eeb03173adfb88b66a348bf88
- protected collector draft 71d3fa2544929da2572fca16cf7e87ffd19bd20f

The actual admission remains pending, not edited. Model/runtime approval
record and exact final owner-independent boundary/preview record are absent.

## Safely integrated contract

New non-workflow entry point `scripts/prepare_novaos107_security_approved_inputs.sh`
has `check` (preflight only) and `prepare` modes. It requires canonical admission
first, then shared owned-runtime gate, then unbound exact scope gate. In the
current branch both modes deterministically refuse at the canonical pending
admission before accessing credentials, scratch paths, producers or output.
No workflow calls it and none of the existing Build 106 lanes are modified.
The dormant scope and model receipt verification helpers are included; neither
authorizes release.

When genuinely admitted and independently scope-reviewed, preparation calls
the exact reviewed runtime metadata acquisition plus local V6 source rebuild,
then the shared deterministic two-model producer. It exports only private,
runner-local approved model directory and exact AAR path; no publisher fallback,
diagnostic asset flag, source asset upload, paid AI or signing. The prepared
debug build uses both `novaPhotoModelApprovedAssets` and
`novaPhotoOwnedRuntimeAar`; independently verifies the canonical AAR-vs-APK
package report. Each shard recipient independently verifies the APK and exact
receipt against approved model/native pins. All six job guards are literal false,
all exact-source checkouts full depth. Prepare-only timeout is 240 minutes
(inactive 107 template) to accommodate the successful approximately 94-minute
native V6 repeat plus model and Android preparation. The original 106 timeout
and lane remain unchanged. Scratch cleanup is explicit, including failure.

## Host verification on this exact candidate surface

- Current canonical pending manifest: both `check` and `prepare` return exit 1
  with “Photo model distribution admission is not approved”.
- Negative host script test proves no producer/scope entry, no nonexistent
  scratch creation, no environment file creation while pending.
- 16 synthetic scope/package receipt tests: PASS.
- 8 retained inventory tests with actual repository record: PASS.
  SHA-256 773774e5b090dba9aa1e797368fd83d4004aabd9d7cb48fdb7294901937640cd;
  exact 1,537 Android / 998 JVM identities, fixtures preserved and substitution,
  duplicates, tampering, identity mismatch rejected.
- 4 shared producer tests: PASS.
- Shell/Python syntax: PASS.
- No Gradle, model rebuild, APK generation, device execution, active workflow
  activation, signing or publication was performed for this host preflight.

## Actionable blockers

1. Complete V7 run 50644041509 and independently evaluate both owned-runtime
   ABI evidence and model-equipped device receipts. Neither V6 nor V7
   diagnostic automatically admits redistribution. Exact reviewed candidate
   expected AAR digest 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e.
2. Actual approved canonical distribution record, independently reviewed
   runtime production pin record (including covered obligations and ABI bytes),
   and exact notice digests. No test or release build may pass while pending.
3. Frozen product/source security boundary and exact model-equipped focused
   preview authentication. Scope still UNBOUND; product boundary and preview
   content validators intentionally hard-fail. These must be implemented
   and independently reviewed against exact final authorized evidence.
4. Carry forward and review the full certified Build 106 overlay helper
   dependencies, original old-lane wiring and exact product delta when forming
   the final single-parent control commit. Current adapted legacy helpers
   remain under docs for review, not replacing active historical scripts.
5. Only then may the owner activate a separately reviewed guarded eight-shard
   lane; all evidence gates, source hashes, security floors, companion proof
   and original-attempt/retry controls remain mandatory. Production signing
   and publication are separate approvals.
