# Build 113 pre-shard partition — inactive review draft

**Not a compiled discovery plan, not formal evidence admission, not a workflow trigger, and not production signing or publication approval.** Exact product `13d4b78edb06244cdb654b8061a9ac16323f5fd9` / tree `29cda9f4fa685f9a3411fb7c51c04c6de0e3140f` remains unchanged on `build-113-stability`. This is a separate review branch, not a product or release candidate modification.

## Verified preparation

- Retrieved original Build 112 prepared input artifact 18160708243 again strictly for its original plan. GitHub catalog and bytes match SHA-256 `f83a756a83ab98347d607c2c115e4911bd91ef97a4ba4a3142218ed9881b97d5`. The exact `plan.json` digest `d0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921` and original wrapper/product source, tree and run IDs match the independent review record. This does not independently re-admit the original run or attest new APKs.
- Retain all 1,729 Android and 1,346 JVM identities from the prior approved plan. Add exactly six Android and sixteen JVM expected identities from the pinned Build 113 review record. Proposed totals 1,735 Android + 1,362 JVM = 3,097. All 157 focused identities present. All 33 required standalone Android cases are exactly one case per disposable batch. No prior fixture, assigned cases, weight, or shard changed.
- Two old whole-class selectors overlapped with the new cases: GuardianNotificationCompatibility77Test in shard 7 and ConversationSpectrum110UiTest in shard 8. Expand those two selectors only to their original exact methods (seven and one respectively) so newly added methods cannot run twice. Do not split or relax the actual fixture assertions.
- Place each of the six new Android cases into its own fresh batch, on the lowest estimated load. The populated What’s Up benchmark gets a conservative 60-second planning weight (earlier connected invocation was 52 seconds); others use the prior planner’s 12-second case + 12-second batch estimates. These are estimates, not actual Build 113 shard wall times.
- Deterministic reproduction against the exact old plan passed; negative checks rejected altered original plan, altered coverage record, duplicate class/method selection, unknown method, unknown class and duplicate shard assignment. All exact selectors were expanded against the expected combined inventory and checked for equality with assigned cases.

| Shard | Expected Android cases | Estimated minutes (planning only) | Retained dedicated fixture |
|---|---:|---:|---|
| 1 | 287 | 29.7 | evidence-locker |
| 2 | 137 | 29.7 | native-routes |
| 3 | 194 | 30.2 | process-restarts |
| 4 | 195 | 29.4 | sms-role |
| 5 | 245 | 29.7 | guardian |
| 6 | 195 | 29.6 | none |
| 7 | 252 | 29.8 | none |
| 8 | 230 | 29.4 | none |

JVM tests remain in the shared preparation stage, not duplicated across eight Android runners.

## Preflight receipts and open admission gates

Compiler/JVM run 53054905389 and exact two authority checks 53054905374 passed. Preserve the 42/42 cumulatively successful affected-source Android diagnostics and four performance benchmark receipts at their original source identities; do not promote them to final-source full certification. The isolated exact-source pre-shard risk run 53119234754 is running; as of preparation its prior-shard8-stop job 164490485269 passed. Restored-flight and failed-revoke jobs remained in progress. The permanent model archive was reconstructed and verified against the canonical assets/runtime in a separately scoped private repository diagnostic; package/runtime emulator results remain pending. The private archive repository remains separate; no model bytes or private runner credentials are present here.

Before protected full certification: complete the focused model-equipped final-source qualification and independent receipt review, actual compiled Android/JVM discovery, exact unsigned production-equivalent effective manifest and source-bound package checks, independent protected-scope and plan review, exact protected workflow/recipient fixture receipt bindings, and a fresh Build 113-specific owner authorization. The diagnostic workflows do not grant production or full-shard activation. Reconcile the compiled discovered identities and fixture map against this draft; any discrepancy is a blocker, not a reason to drop cases. Preserve prior evidence history but never count it as new-source full certification. No production credentials, signing, publishing, paid AI, or protected environment changes.

Reproduction with the authenticated original plan and exact coverage record:

```sh
python3 -B prepare_partition.py /private/authenticated-build112/plan.json expected-coverage.json /private/new-partition.json
```

The generated JSON intentionally has a distinct schema and omits formal run/APK/signer/qualification admission pins. It cannot substitute for compiled-discovery plan or final protected scope.
