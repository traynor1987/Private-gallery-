# Build 107 — Phase A disposition and development admission (19 December 2026)

Owner directed us to choose the best next step after the terminal benchmark audit.
Decision: keep the established eight-shard release path as the production baseline;
16 shards are **not approved for release certification**. Preserve the diagnostic
trial and reviewed inactive repairs without re-running any job. New product
development is independent of experimental benchmark admission.

- Build 106 production main/tag: c043f704f42d86ba4993eef914b2c333ad1533ac.
- Historical certification source: 1f9d67a69c69d468a8b7a75c2c384749bcd08113.
- Terminal run 50514740598, attempt 1, head 4feff89101d94aca031202fdd900a8f5bbad8d36:
  13 passing receipts, 1,248 verified unique cases, 4,606 rehashed files, 3 failed
  shards, no aggregate. 1,452 historical Android and 928 JVM cases preserved.
- Reviewed diagnostic findings: 197bfcfeacdd74d3ebe9d034f30ea779e51d724c
  on planning/novaos107-fixture-ownership-repair.
- Observed matrix 29m02s vs historical 35m57s (~19.3% shorter); combined runner
  log spans 352.49min vs 245.58min historic eight successful job minutes or
  272.48min historical nine execution log spans. Not equivalent workload/runner
  conditions, no valid success or exact billing measure.
- Shard2 registration repair prepared; shard11/14 diagnostic observations only,
  no claimed functional resolution.

Ruling: do not adopt the incomplete 16-shard arm — retaining the known eight-shard
path avoids destabilising release controls; potential wall-time opportunity is
deferred, not discarded. Continue the already approved Build 107 master scope
via separately owned branches based on exact released source + documentation.
No diagnostic workflow or overlay should enter product workstreams. Any receipt
reuse must be authenticated and allowed by the specific gate, not merely cached.

Ruling: start with B01 responsiveness, B07 folder appearance, C01 AI groundwork;
they can be designed independently; common routing/auth/shared files reserved
for a single integration owner. B10 Driving, screenshot security, Guardian
autonomy and encrypted transfer changes follow separately reviewed contracts.
No product or security weakening, backend changes, spending or production action
without the governing approvals. Existing eight-shard scope still required for
new-source certification. Build 106 live updater final-gate evidence remains
an outstanding admission item unless independently recovered, not passed by
assumption. Owner installed 106; do not rerun its certification.

No Android SDK, Gradle or Kotlin compiler detected in the current local execution
workspace. Do not claim RED/GREEN or compile success for source-only review.
Prepare test-first workstreams and narrowly scoped unsigned development verification
for separate approval before any new hosted runs; no test APK delivery.
