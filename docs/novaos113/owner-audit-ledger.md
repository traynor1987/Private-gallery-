# Build 113 — Build 112 physical acceptance follow-up (draft)
Owner audit of 50 questions, 31 December 2026. Preserve Build 112 passing behavior. Source changes are not physical acceptance; no release signing, publication or paid AI. Working candidate identity 113 / 2.6.10 proposed (not freeze, release admission or publication). SMS and Friends investigation must preserve verified package UID, exact profile, notification visibility, explicit source/contact admission and OTP filtering; do not broaden capture merely to pass an audit.

## Priority acceptance tracker

| Audit item | Build 112 owner result | Build 113 action / evidence status |
|---|---|---|
| 1 What's Up unlock | Pass | Preserve, rerun affected authentication checks |
| 2 Conversation load | Fail | Metadata-first, encrypted incremental index, selective reader, cold-start and write performance; all four synthetic Android benchmarks passed through 73724ba; physical Fold validation outstanding |
| 3 All eligible SMS notifications | Fail | Unified SMS notification admission/parser and conservative source-wide fallback for missing stable conversation identity; focused CI passed; physical SMS verification outstanding |
| 4 Main WhatsApp | Pass | Preserve source separation |
| 5 WhatsApp FE | Fail | Conservative exact enrolled profile/account handling, source consent (explicit enrolled-only Friends settings switch) and isolation for notifications without stable conversation identity; physical dual-profile verification outstanding |
| 6 Messenger | Pass | Preserve |
| 7 Background capture | Pass | Preserve; new-message updates need populated physical test |
| 8 Automatic analysis while closed | Partial | Deferred analysis reconnect and Companion incoming path changed; end-to-end owner test outstanding |
| 9 History analysis lock | Fail | In-window progress/revoke confirmation avoids focus-induced self-lock; route-only restoration after authentication, paused journal requires explicit Resume; focused CI passed on integrated or follow-up candidate; physical acceptance pending |
| 10 Saved analysis | Pass | Preserve durable receipts; no duplicate provider sends |
| 11 Intelligence loads without scrolling | Partial | Status-first briefing and lifecycle-checked progressive archive read; focused CI passed; physical Fold pending |
| 12 Floating icon on Home | Pass | Preserve |
| 13 Outside launcher Companion appearance | Partial | Shared orb artwork with outside-launcher tint/elevation correction; physical overlay parity pending |
| 14 Drag and position | Pass | Preserve |
| 15 Conversational chat | Pass | Preserve |
| 16 Latest authorised message | Fail | Local latest-authorised query recognition and exact recency tie-break, still respects consent/lock/analysis preview; focused CI passed on integrated or follow-up candidate; physical acceptance pending |
| 17 Chat memory | Pass | Preserve |
| 18 Voice | Pass | Preserve |
| 19 Confirmed reminder | Fail | Local draft scheduling followups, explicit creation confirmation and no ambiguous time inference; focused CI passed; physical scheduled delivery pending |
| 20 Offline response | Fail | Bounded local utilities and offline query/reminder support; focused CI passed; physical disconnected-device test outstanding |
| 21 Conversation health meter | Partial | Independent aggregate reader and bounded availability retry, exact provider/thread scope and revocation; focused CI passed on integrated or follow-up candidate; physical acceptance pending |
| 22 Message analysis tags | Pass | Preserve |
| 23 Normal vs potentially harmful | Pass | Shared Home/outside popup states for exact verified shopping, normal, and caution/harmful results; live authorisation rechecks clear stale text. Requires active authorised outside session, notification access and opt-ins; physical acceptance pending |
| 24 Trusted shields | Pass | Preserve |
| 25 Sanctuary block | Pass | Preserve |
| 26 FE available during Sanctuary | Pass | Preserve |
| 27 Sanctuary exit protection | Pass | Preserve |
| 28 Emergency phone | Pass | Preserve |
| 29 Home unread | Pass | Preserve |
| 30 Dock unread | Pass | Preserve |
| 31 Folder unread | Pass | Preserve |
| 32 Library swipe | Pass | Preserve |
| 33 Dock animation | Pass | Preserve |
| 34 YouTube Music metadata | Fail | Media metadata fallback and reserved song caption space, native controls retained; focused CI passed; physical media test pending |
| 35 Widget move/resize | Partial | Placement preserves neighbouring projected shortcut/widget anchors and rejects collisions; new page selection; focused CI passed; physical Fold checks pending |
| 36 Home editing design | Fail | Clearer editing controls and explicit page/cell selection; physical visual acceptance and further design refinement remain open |
| 37 Notification Centre | Partial | Home banner/search/reminder swipe origins and edit/drag/pause gates corrected; focused CI passed on integrated or follow-up candidate; physical acceptance pending, Notification Centre compact grouped layout and All/Messages/Android filter added; targeted verification and physical visual acceptance pending |
| 38 Fold transition | Pass | Preserve cover/inner transitions |
| 39 Primary Space | Pass | Preserve |
| 40 Hidden Space | Pass | Preserve security boundary |
| 41 Media routing | Pass | Preserve |
| 42 Local photo search | Fail | Explicit safe diagnostics for missing, corrupt, unreadable and failed-runtime inputs; model-equipped verification and permanent authorised model-input storage #153 remain open |
| 43 Image editor | Pass | Preserve |
| 44 Private camera | Pass | Preserve |
| 45 Private downloads | Pass | Preserve |
| 46 Scheduled reminders | Skip | Not yet physically accepted; pair with item 19 |
| 47 Notes/calendar | Skip | Not yet physically accepted |
| 48 Health Connect | Skip | Not yet physically accepted |
| 49 Driving Mode | Skip | Not yet physically accepted, safely parked only |
| 50 Backup | Skip | Not yet physically accepted; retain encrypted backup/restore gates |

## Evidence controls
- Previous compiler/JVM passes: 53041995504, 53042777546, 53043127060, 53044651763, 53045274011.
- Initial 2,000-message synthetic Android benchmark 53044651759 passed (1/1). Legacy-shaped reference 714.440 ms, initial metadata 218.531 ms, warm index 15.720 ms. Not an exact Build 112 APK comparison or physical Fold result.
- Incremental index benchmark 53045274117 passed (1/1). Legacy-shaped reference 548.396 ms, initial metadata 201.940 ms, warm index 30.914 ms; incoming update 167.344 ms, one page rewritten and 14 retained.
- Selective-reader benchmark 53045985947 passed (full 82.020 ms, partial 12.380 ms, 35 decoded rows). Latest exact source 73724ba compiler 53046765751 and benchmark 53046765747 passed: reference 516.978 ms, full cold preparation 256.834 ms, first metadata 167.464 ms, warm index 34.926 ms, exact full read 59.800 ms vs selective 10.210 ms (27 decoded rows), incremental update 220.701 ms (one page rewritten/14 retained), read receipt 122.203 ms, append 128.703 ms, duplicate 62.075 ms. These are synthetic, not physical-device measurements. Preserve receipts; requalify affected paths.
- Source-controlled archive format, original encryption, tombstones, recovery snapshots and write verification retained. Full canonical writes/reads remain necessary for mutation and recovery; no claim of a paged disk migration.
- Outstanding acceptance and source version update must be reconciled before freezing Build 113. No production signing, publishing, or release promotion.

- Integrated owner-audit candidate 7b1142f runs: compiler/JVM 53048350277 and two-lane focused offline Android 53048350289. Follow-up changes only popup presentation and Home gesture/editing; rerun affected checks rather than unrelated prior benchmark lanes.

- Exact successful receipts: compiler/JVM 53048350277 and 53048747828; focused Android 53048350289 (19/19 Companion/capture/Intelligence, 7/7 history) and 53048747862 (8/8 popup/Home). These are source-bound synthetic debug diagnostics, not production certification. Preserve all receipts.
- Local model input inventory verifier added for issue #153: 17 synthetic host tests passed (new verifier and existing staging/package gates). Byte inventory verification alone does not approve a permanent storage origin or distribution. No real model bytes retrieved or uploaded.

- Notification Centre candidate e3af15a compiler/JVM 53052450595 and exact Android 53052450615 (6/6) passed. Combined affected-source focused evidence 40/40 (19+7+8+6), not a full exact final-source certification. Preserve individual receipts; physical visual/device acceptance remains outstanding.
- Original admitted Build 112 model bundle and metadata verified locally against independently recorded producer and exact canonical model/runtime pins: 34 files, four native libraries, SHA-256 9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055. Permanent storage approval and real durable retrieval still pending; do not claim local photo search fixed.

- Working version identity changes code 112 → 113 / name 2.6.9 → 2.6.10; Discover provisional next roadmap 114 with existing general items only. New source diagnostic checks require 113 / 2.6.10-TEST-ONLY. Keep the exact historical four benchmark workflow receipts at their original 112-version source; no benchmark rerun triggered solely by version metadata.
