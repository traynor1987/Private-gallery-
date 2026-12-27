# NovaOS Build 111 — development acceptance ledger

Base: released 2.6.7 / 110, `b575b62397ac9aaf5549bfc669a9cc51607d88fe`. Development only; version 111 / proposed 2.6.8. No merge, production signature, updater publication, provider charge, ledger clearing or live gateway change is authorised. This document is not certification evidence.

| Workstream | Required physical/synthetic acceptance | Evidence required before frozen candidate admission |
|---|---|---|
| Guardian / Nova Brain | Ordinary and untrusted incoming messages; explicitly consented eligible hidden history; clear excluded reason; exact source/context; gateway refusal/unconfirmed distinct; no duplicate provider submission; receipt and encrypted advisory persist after restart; meaningful Companion preview | Synthetic provider fixture, Android restart + scope tests, fresh consent on expansion, no real provider call |
| Conversation health | Compact header and card; −500..500 signed recent trend; separate accumulating distinct harmful evidence; sparse/inconclusive status; details; prior concern not erased by supportive or routine messages | Scoring vectors and Android rendered cover/fold tests |
| What's Up / Ask Nova | Compact composer, review sheet and seven range selections, exact authorised source/request preview, omission counts, provider confirmation, relevant reminder confirm + Undo, real Companion turns/memory/drag | Focused Compose tests; scheduled reminder persistence; screenshot assertions; no auto replies |
| Launcher badges | Reliable numeric count or dot for all supported apps, Home/dock/folders/library, grouping/dismissal/settings, protected original suppression, Main/Dual separation and What’s Up unread maintained | Nomi.ai/Messenger-style synthetic metadata tests, cover/fold/pager regression |
| Offline photos | Admitted on-device model bytes, grid of in-memory thumbnails, secure swipe preview/direct selection, exact revision, confirmed verified encrypted transfer (Hidden read-only), no plaintext caches | Model provenance, protected screen lifecycle/panic, stale-source refusal, transfer verification, cover/fold screenshot |
| VPN setup | Explicit official IPVanish portal in external system browser, existing Android lockdown unchanged, picker import, strict full-tunnel validation, atomic encrypted selection and old profile retained on invalid input/failure | Bounded input/invalid/expired/reopen tests; physical login/download/handshake without recording credentials |
| Regressions | Music title/artist, notification routes, Companion layout, intelligence preloading, legacy scope / Kotlin heap, smooth fixed dock and widget | Actual logs and focused regression fixtures; no weakened protected gates |
| Message Intelligence | Separate Automatic and History cards, active approval distinct from selection, provider/spending, authorised counts/range, explicit save/revoke and separate history consent, progress with pause/resume, real exclusion details | Compose and synthetic history tests; no paid calls |

## Release gates

- Preserve Build 110 stable; do not change the live Worker, settings, quota or paid account.
- Keep existing passing certification evidence as provenance; changed executable surface requires exact-candidate focused tests and normal certification admission before any production release.
- Freeze one integrated source only once workstream corrections are reviewed and compiled. Unsigned candidate with approved model assets; test-only installation needs separate existing test signing controls. Record exact SHA, artifact digest, results and screenshots; no invented passing evidence.
- Nova Store Calculator pilot intentionally follows these core fixes, as requested by the owner.

## Integrated development checkpoint (not a release candidate)

- Guardian: new separate opt-in for eligible unflagged low-context incoming captures, never a trust override. Explicit holds, cooling, concealment, sensitive/unsupported text, unverified provenance and paused content remain excluded. Old consent stays narrow. Exact encrypted durable result can finalize an interrupted receipt locally, without a second provider submission. Live Luna configuration, complimentary tokens, quota, ledger and cache remain untouched; upstream/Android live settlement on the owner's real conversation is not yet proven.
- Conversation: signed recent seven-day trend from distinct assessed behaviours, with a 60% decisive-evidence coverage threshold; cumulative concern remains independent. These provisional design constants need owner acceptance. Compact review uses the exact previewed eligible message IDs and payload size limits; full historical review is a distinct per-capture queue. Message-specific reminder confirmation uses the existing authenticated in-app creation route and Undo.
- Companion: chat-first input, tools collapsed, authorised on-device memory still limited to 32 exchanges. Home voice entry retained; outside-app input remains typed. Existing protected boundaries and session permissions unchanged. No live chat test.
- Launcher: seven exact local synthetic Java notification badge policy checks passed. Android badge rendering/notification delivery, music session controls and Fold screenshots remain unverified. Counts are reliable active notification counts, not fabricated unread counts. What’s Up retains its independent unread inventory.
- Photo sorter: existing admitted model asset pins retained, thumbnail grid and swipe preview use ephemeral memory only. Hidden review remains read-only; transfers preserve current authenticated destination/source checks. Actual model inference and secure transfer acceptance not yet executed.
- VPN: official provider portal opened using a regular external browser, then Android file picker imports a bounded, validated WireGuard profile atomically. No automated credential capture, VPN lockdown bypass or live provider login test.
- Intelligence: safe immediate visual card preview replaces blank swipe placeholder; real private data is still loaded only following activation. Performance needs device assessment.
- Legacy protected-scope failure: released Build 110 [run 52143928537, job 161239044457](https://github.com/traynor1987/Private-gallery-/actions/runs/52143928537/job/161239044457), reports "Unexpected protected backup wiring: .../core/home2/SpacePreferences.kt" at scripts/verify_sanctuary_browser_scope.py line 182. Old Build 99/code 81 baseline is stale; a separate exact-scope security review is required before updating it. No bypass or arbitrary rebaseline included.
- Legacy Kotlin heap failure: [run 52143928559, job 161239045384](https://github.com/traynor1987/Private-gallery-/actions/runs/52143928559/job/161239045384), compileDebugKotlin Java heap space. Development workflow now explicitly configures 6 GiB Kotlin daemon and one worker; verification outstanding.

### Evidence checklist at integration

- [x] Exact release base and isolated development branch
- [x] Source implementation for all eight workstreams; focused fixtures authored
- [x] Local badge-policy harness (7/7)
- [ ] Independent cross-workstream review and exact compiler/JVM results
- [ ] Focused Android synthetic acceptance, including original regression inventory
- [ ] Real untrusted conversation / gateway / encrypted receipt round trip (separate approval for any paid requests)
- [ ] Real cover and Fold screenshots, photo model execution, notification and VPN device checks
- [ ] Independent protected-scope correction/review and exact-candidate certification
- [ ] Frozen unsigned Build 111 package for physical acceptance

Owner-authorised focused synthetic checks can be triggered by an ordinary owner commit to this development-only ledger. No production action is implied.

## Points 9–11 — consistent premium NovaOS design

The prior integrated source at 86a89149 first failed compilation on two inaccessible read-only Guardian source preference calls and a Compose BoxScope receiver for a reminder. The minimal correction at 56cac294 is independently committed on this development branch; [compiler and focused JVM/protocol checks passed](https://github.com/traynor1987/Private-gallery-/actions/runs/52178672345). Android focused tests for that source were running at the time of this design checkpoint. Those results are not automatically credited to the new executable source.

| Requirement | Implemented source changes | Still to verify |
|---|---|---|
| 9. Unified What's Up | Compact routing dropdowns, service-specific cards and status, trusted contact search/filter and trust menu, SMS role card with existing recovery and role chooser, separated automatic/cloud history/on-device tabs and range-specific exact local consent. Main/Friends WhatsApp capture remains managed in Guardian; role, routing, Android permission, lock screen, trust and provider consent remain distinct. | Existing routing/role/capture/trust regressions, date range confirmation tests on both viewport sizes, actual device role and capture, final screenshot comparison. |
| 10. Launcher settings | Searchable seven-category root, existing Systems/Permissions entry points, grouped display/grid/dock/widget/badge controls, compact gesture/Lens/Companion sessions, Themes Studio, Library/folders, Sanctuary, recovery and notification compatibility. See [complete menu and preserved-control inventory](launcher-design-audit.md). | New search and preference isolation tests, existing Home/layout, default restore, folder and protected exit checks; physical Fold and Android prompts. |
| 11. Shared NovaOS design | Fixed premium navy/teal palette, reusable cards/rows/status, accessible headings and hit targets, grouped/searchable authorised Primary/Hidden workspace, ordinary native settings and nested section styling, media and album controls, private apps, legacy overview, Systems/Permissions/Utilities cards. Existing Classic colours and dark/light/system selection remain. | Large-text cover and unfolded tests, Hidden entry/gallery isolation tests, actual gallery and protected navigation, full screenshot review. Purpose-built camera, media editor, browser, PIN and security confirmation layouts retain their existing logic and appropriate specialised design; shared theme/chrome applies where already adopted. An exhaustive per-screen visual audit of untouched specialist screens is not yet complete. |

The local fixed-palette contrast calculation passed all 18 primary/background/surface pairs at 4.5:1 or higher; simulated card gradient checks also passed. New synthetic UI cases assert large-text click ownership, unavailable access status, original Android route and exact consent, and include explicitly fictional screenshot requests. Screenshots from the real Hidden Space remain protected; no screenshot restriction is bypassed. Only allowlisted synthetic debug screenshot names may be retained by the offline verification workflow; absent files must be reported as unavailable. No actual PNGs or Fold screenshots are claimed by this source checkpoint.

Points 1–8 remain in scope, including actual analysis persistence, gateway limitations and the independent protected-scope audit. No production merge, original-key signing, publication, data change or additional paid requests. Final unsigned package and certification are not yet admitted.
