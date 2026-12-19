# NovaOS Build 107 Wave E Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking. This is the master phase plan for owner approval; each bounded subsystem must receive a reviewed detailed implementation/test plan after source inspection, before code changes.

**Goal:** Deliver a reliable NovaOS 107 with improved release throughput, fixed 106 regressions, unified AI, adaptive protection, modern utilities and private local photo sorting.
**Architecture:** Maintain existing Android encrypted storage, auth and signing boundaries. Separate capability broker, typed provider adapters, local message assessment, local photo inference and presentation; merge independent domains only after contract tests.
**Tech Stack:** Kotlin/Compose, existing Gradle/Android API 37, Python CI scripts/GitHub Actions, existing Nova Brain VPS and Cloudflare Worker, evaluated ONNX Android adapter.
**Spec:** [master spec](../../novaos2/BUILD107_WAVE_E_MASTER.md), [ledger](../../novaos2/BUILD107_REQUIREMENT_LEDGER.md), [model review](../../novaos2/BUILD107_PHOTO_INTELLIGENCE_RESEARCH.md).

## Global constraints
Version code 107, proposed display version 2.6.0, package uk.co.traynor.privategallery, Android 17/API 37, Fold cover/inner + landscape. Preserve all 106 original product and eight-shard evidence, exact baseline c043f704f42d86ba4993eef914b2c333ad1533ac. No product changes, tests, builds, workflow changes/triggers, paid requests, deployments or release actions until plan approval and applicable gates. No test APKs. Never weaken authentication, encryption, consent, explicit sends or original-key production custody. User chooses parallel independent work. No dependency without pinned licence/security clearance.

## Review focus
- Crash/revoke/lock during encrypted transfer or index pipeline: originals preserved, sessions retired and no plaintext leakage (F02/F03, B03, E09).
- New message that quotes an instruction, mismatched profile or uncertain provider reply: no command dispatch, invented analysis or automatic protection without authorized evidence (C01/C03/D02/D05).
- Network timeout after paid reservation: reusing same ID never charges again; no silent fallback (C01).
- Unknown/stale GPS and repeated fold/lifecycle transitions: no Driving-specific app denial, replicated layouts only when intended; no unsafe phone use (B01/B10).
- Missing/tampered/duplicate shard receipt, stale APK or wrong workflow: evidence collector rejects, no signing/publish (A01–A03).

## Sequence and isolation
A first. B UI regression streams and C provider/consent read-only design can prepare in parallel after A admission; B direct launcher work and C capability/provider interfaces need integration review. D messaging depends on C consent, source binding and correct identity; Companion depends on C + E reminders, Guardian autonomous action depends on validated D classification and existing Sanctuary. E utilities parallel by screens after shared date/time/theme contracts. F research may run in parallel after A approval; F implementation waits model licences, auth/transfer boundaries and approved benchmarks. F Camera independent except shared space/privacy files. Shared files MainActivity, manifest, Gradle, routing, backup schema, theme, auth, security scopes and final workflows are single-writer integration lanes; use narrow branches, no overlapping writes. Each workstream starts with source/fixture discovery and a focused test plan; handoff identifies exact interfaces and paths from actual current code rather than guessing. Test-first steps below are phase milestones; actual detailed unit test names/commands locked in subplans once branches are authorized. No speculative code now.

## Phase A — infrastructure and admission (A01–A03)
Existing paths: .github/workflows/novaos-security-shards.yml, .github/workflows/fast-development.yml, scripts/novaos_security_shards.py, scripts/novaos_security_shard_runtime.py, scripts/novaos_security_shard_evidence.py, scripts/collect_novaos_security_shards.py, scripts/tests/test_novaos_security_shard_wiring.py. Recover 106 protected controls branch and actual receipt before touching controls; historical workflow in tag is not necessarily final active production workflow.
- [ ] Recover protected source/tree, 106 eight-shard inventory, accepted evidence and final successful production receipt; report gaps, don't retry.
- [ ] Implement separate proposed planner test contract: partition(testIds, durationMap, shardCount) returns deterministic manifest; assert flattened multiset equals original exactly for 8/16 including uneven/affinity inputs, duplicate IDs rejected.
- [ ] Add evidence negative tests: missing/duplicate shard, wrong SHA/tree/config/workflow/attempt/APK hash, expired/untrusted artifact all fail closed; existing tests retained.
- [ ] After focused review and separate authorization to run benchmark, compare same exact synthetic/unsigned inputs and cold/warm caches; record metrics and queue/account budget; choose 8 or 16 only after owner review.
- [ ] Design independent prepare/lint/JVM/UI/unsigned verification DAG with explicit dependencies, no signing secret access, artifact digest and exact provenance; benchmark safe reuse, do not waive any mandatory checks. Commit isolated controls only after approval. Independently review and formally activate at later gate.

## Phase B — foundation and launcher (B01–B10/E11)
Existing: MainActivity.kt, launcher/NovaLauncherActivity.kt, NovaLauncherScreen.kt, LauncherSettings.kt, LauncherFolderPanel.kt, NovaLens.kt, NovaNotificationGesture.kt, novaos2/NovaControlCentre.kt, novaos2/working/NovaDrivingHome.kt, home2/PrivateWorkspaceDashboard.kt, core/security/ScreenPrivacyPreference.kt, core/vault/PhoneVaultTransfer.kt. Paths relative to app/src/main/java/uk/co/traynor/privategallery/.
- [ ] Reproduce screen refresh, swipe load, route/Recents, fold and auth-retirement before minimal lifecycle fix; assert no stale edit-outside dialog, no retained protected UI, preserve selected tab.
- [ ] Define shared visual/date contracts with E; prove wallpaper/theme/snow, folder icon nonclipping, both layouts, actual unread provider badge, gesture/Control route, widget/desktop regression. Review 106 screenshots against measured non-clipped layouts.
- [ ] Test privacy matrix across ordinary utility/authorized Primary/Hidden/locked/credentials/notification/Recents; patch scope only, reject global secure flag disable.
- [ ] Driving test stationary/stale/no GPS and repeated launch across approved apps, verify no Driving-only denial/Recents dependency and no bypass of independent lock. Test dashboard simulated/parked landscape/cover/inner; owner reviews proposed no-lock scope.
- [ ] Lens toggle and persistent magnifier test, protected refusal and permission revoke; spike Android external magnification/gesture feasibility; document supported fallback, don't request broad access unnecessarily. Separate Sanctuary PIN/phrase/hold/expiry tests.
- [ ] Commit focused fixes independently; verify existing launcher/platform Android tests plus new regressions.

## Phase C — unified AI and scoped grants (C01–C03)
Existing intelligence/IntelligenceCloud.kt, IntelligenceRequest.kt, IntelligenceData.kt, IntelligenceCommands.kt, IntelligenceScreen.kt, launcher/NovaBrainConnectionSettings.kt, core/editor/AiConsentStore.kt, existing backend contracts located from AI setup document. New interfaces proposed: ProviderAdapter.generate(ApprovedRequest): ProviderResult; MemoryStore.query(ScopedQuery): ScopedMemory; CapabilityBroker.authorize(ActionRequest): Decision with expiry, source scope and revision. Names provisional for approved detailed plan.
- [ ] Test exact source IDs/range, no fabricated sender, provider selection, local-only and uncertain generation/retry idempotency using fakes; verify denial makes zero network calls.
- [ ] Implement adapters against existing contract; test selected provider, fictional two-turn recall and error locally; only separately approved minimum paid live test using existing tokens privately and original ledger.
- [ ] Test memory sync opt-in, encryption, revocation, delete/tombstone, lock and Hidden refusal; design VPS migration/rollback and consent preview, deploy only if separately authorized.
- [ ] Implement audited broker with scoped grant once/hour/always/ask/deny; fail on changed account/provider/space or stale decision. Treat captured text as data, not instruction. Verify exact destination and every send confirmation. No unrestricted agent OS access.
- [ ] Integrate local commands through broker; review both providers' real evidence before enabling any autonomous action.

## Phase D — messaging, Guardian and Companion (D01–D06)
Existing launcher/WhatsUpScreen.kt, WhatsUpConversations.kt, WhatsUpNovaMode.kt, GuardianInboxActivity.kt, GuardianSafeNotifications.kt, core/guardian/GuardianCaptureStore.kt, GuardianCapturePolicy.kt, core/sanctuary/SanctuaryLauncherPolicy.kt. Add isolated assessment, action and protection state contracts; D consumes C broker and E reminder interface.
- [ ] Fixtures: trusted historical held vs safe, duplicate groups, Android profile identity, missing photo, malicious/unsupported URL, locked view, selected date bounds. Reproduce physical SMS/Dual capture on Fold with owner consent, fix without cross-profile merge. Verify safe original notification dismissal and no RCS role takeover.
- [ ] Implement UI provider bottom nav and compact thread/list, screenshot/privacy state, exact selected/date range, low-resolution preview only if supplied and link confirmation. Verify cover/inner and capture without read receipts.
- [ ] Add source-bound local assessment test for low/important/caution/high/severe/unknown, disabled state, no fabricated facts; calibrated confidence and feedback.
- [ ] Introduce bounded Adaptive Sanctuary tests: cap duration, main only, Friends/Phone/essential available, expiry no forced reveal, owner override, no auto-extension from uncertain message, DND fallback, no protection based on injection. Start Suggest mode until audited evidence and explicit opt-in.
- [ ] Implement Companion panel and reminder action consumed from E; exact bread example creates one task, notification persists, complete/snooze, denied overlay and no sensitive/driving popup. Reconcile permission, auth and action history; owner physical acceptance.

## Phase E — utility and test UX (E01–E10)
Existing home2/CoreWorkspaceDateField.kt, NovaCalendarScreen.kt, NovaCalendarLibrary.kt, NovaNotesLibrary.kt, NovaNotesDraft.kt, NovaTaskLibrary.kt, NovaTasksScreen.kt, NovaReminderSchedule.kt, NovaReminderReceiver.kt, NovaFilesScreen.kt, NovaFilesAccess.kt, BackupDashboard.kt, BackupUi.kt, core/backup/BackupCoordinator.kt, novaos2/NovaDiscover.kt, NovaPrivacyDashboard.kt, NovaStorageIntelligence.kt.
- [ ] Shared picker contract date/local time/zone/confirm/cancel validated on cover and inner; test overlapping date grid and keyboard-free clock, invalid manual input and DST. Apply to all clients after contract approval.
- [ ] Calendar visibility preference persists permission-scoped; combined events/tasks, no false empty, month navigation and edits. Notes draft and attachments encrypted, safe size limits, full editor. Tasks stable idempotent reminder ID, persistence/recurrence/complete/snooze, widget and calendar; propose ReminderAction.create(approved request): Result for Companion.
- [ ] Files tests scoped paths, move failure, revoked document grant, preview, duplication and vault handoff; implement professional dashboard/dual pane. Contacts, Share, Clipboard, storage, App Usage, actual Health Connect and Privacy Dashboard with real grants/data and revocation; maintain H&M consent.
- [ ] Backup verify progress by real stage/bytes/file count, cancellation, wrong key, previous readers, archive integrity and no plaintext; populated synthetic restore separate from owner device, Evidence Locker lineage. Preserve recovery key confirmation.
- [ ] Test Centre result model: buildId/testId/status/notes/redacted evidence ref, explicit save and export, no invented passes, status counts; JSON/Markdown/plain copy/PDF and consented AI; preserve all 50 test IDs and additional ledger IDs, signed roadmap and updater verification. Test restart and previous build report. Integrate documentation and screenshots. Commit each isolated utility slice.

## Phase F — local photo intelligence and cameras (F01–F06)
Existing core/vault/PhoneVaultTransfer.kt, core/camera/VaultCameraController.kt, CameraOptions.kt, ui/VaultCameraScreen.kt, home2/HiddenWorkspacePrivacy.kt, MainActivity.kt and existing encrypted gallery storage. Proposed new package core/photoinsight for model interfaces, adapter runtime, scan coordinator and encrypted index; no package yet. Consume existing auth/transfer and approved model pack.
- [ ] Verify licences/SHA/SBOM/ABI and clear candidate decision with owner; run only approved unsigned offline synthetic benchmark, compare sizes, p50/p95/thermal, accuracy; reject unavailable/unsafe model gracefully. No unapproved models.
- [ ] Red tests for no-network, lock/revoke, invalid index, tampered pack, large image, duplicate, primary leakage; assert zero source deletion on destination failure, retry safe. Build separate adapters and encrypted index, bounded session; ordinary Primary search excludes sensitive routes.
- [ ] Hidden sorting UI shows possible matches, source selection separately authenticated, Primary or Hidden destination, review/select all/deselect, safe move/copy. Owner approval before using actual private media.
- [ ] Private Camera supported capability and same-space encrypted capture; separate Safety Camera authenticated calculator entry, inactive outside capture, explicit Android indicators and panic exit after final storage; camera failure/recovery fixture and both displays. Protect original evidence.
- [ ] Preserve full legacy inventory; test Tor, VPN, Evidence Locker and all prior protected paths rather than editing unrelated code.

## Integration and release (separately authorized)
- [ ] Integrate source with reviewed scope; reconcile every ledger ID and inherited checklist; focused tests, actual Fold cover/inner visual evidence and owner acceptance; measure total CI time. Document genuine blockers and explicit disposition.
- [ ] Ask owner to authorize exact-source full certification using validated 8 or 16 manifest; independent review and all mandatory jobs complete. No automatic retries, only controls-permitted reuse.
- [ ] Ask separate owner approval for protected populated original-key 106→107 rehearsal, verify receipt and original certificate/data. Ask separate final production merge/sign/publish approval. Verify live manifest, package/version, APK hash and certificate then tell owner installable. Stop on any failed mandatory control.

## Owner decisions before implementation
Approve master scope or specify prioritization; authorize Phase A read-only recovery and later separately approve unsigned benchmark; confirm version label, autonomy default (recommended Suggest until proven reliable), screenshot and Driving-only lock scope, model licence/size/accuracy criteria, and parallel workstream execution. No production authorization implied. Proposed contracts/test location names must be bound to exact implementation subplans; no claim all individual test signatures are written now.
