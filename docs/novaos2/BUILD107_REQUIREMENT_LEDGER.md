# Build 107 Wave E — requirement and acceptance ledger

Owner review draft. Source: 19 December project conversation, physical reports and released 106 repository. User-observed is not independently reproduced; partial is not pass; pending is not failure. All IDs open for 107. No tests executed in this planning step. No private message/photo content embedded. Source UI reference concepts: inline mockups in conversation (dark toned-down Whats Up provider bar, Companion reminder/protection panel, Driving categories, backup circle, Discover navigation, Test Centre cards, folder styles, Hidden photo sorter). Rejected generated Companion art is not a design target. The screenshots remain owner conversation evidence; not uploaded to repo. Future evidence must be redacted and owner-authorized.

| ID | Requirement | 106/intake status | 107 exit evidence |
|---|---|---|---|
| A01 | CI baseline, 8/16 benchmark, concurrency/budget, timing | New | Exact inventory equality, cold/warm wall and runner time; choose only after owner review |
| A02 | Parallel DAG, artifact provenance, safe retry, early lint/cache | Carry | Tampered/wrong SHA/variant/attempt and missing/duplicate jobs rejected; measured critical path |
| A03 | 106 receipts and original-key 107 release sequence | Gate | Recover final successful 106 receipt; populated 106→107 rehearsal and final owner approval |
| B01 | Refresh/loading bar/Intelligence swipe and navigation; intermittent ~3s launcher icon reload on return Home | Fail observed (owner, 19 Dec) | Repeated route/switch/Recents/fold; warm Home retains authorized icon snapshot and responsive controls; coalesce refreshes; no full reload, scroll/tab retained, auth retired correctly |
| B02 | Universal Design/background, toned-down palette, Christmas | Fail/partial | Cover/inner visual inventory; wallpaper persists across routes; snow opt-in; no rat |
| B03 | Primary/Hidden workspace transfer parity, unsolicited edit outside | Fail/partial | Both authenticated spaces; no stale dialog, transfer failure retains source, Hidden not discoverable |
| B04 | Unified settings, space cards, favourite photo, legacy/app libraries | Carry | All 106 modern workspace routes and independent layout/auth retained |
| B05 | Screenshot/privacy policy, notifications and Files | Fail reported | Ordinary authorized screen capture, sensitive and Recents denied; lock/focus race |
| B06 | Launcher badges, search, swipe-down, dock, icon placement | Pending/partial | Provider unread counts, no read receipts; actual Notifications not Control; fixed bottom |
| B07 | Folder preview clipping and options | Fail observed | Circle/square/glass no clipped Uber; 2x2/3x3; preserve folder/position |
| B08 | Widget host, YouTube Music, Desktop/Working, Lock Studio, App Lock | Carry pending | Real provider title/artist 4x1, resize, cutout, layout, role and per-profile auth |
| B09 | Nova Lens always on, hold toggle, cross-app permission | Partial entry found | 5s in-app toggle, persistent drag, protected screen denial, revoke, external feasibility/fallback |
| B10 | Driving Mode direct app access and redesign | Fail reported | Stationary/unknown GPS no Driving-only launch lock; Recents unnecessary; categories/dock; safe simulator |
| C01 | Three engine connectivity, provider selector, context and exact analysis | Failed/partial; deferred | Both actual configured providers and local; fictional multi-turn, source IDs/date/selection, no hallucination; explicit cost approval |
| C02 | VPS persistent memory and sync | New | Opt-in encrypted Primary context, offline, tombstone/revocation, no Hidden/health/keys |
| C03 | Permissions 107, once/hour/always/ask/deny, autonomy | Carry/new | Expiry/restart/revoke/account/provider/space races, prompt injection denied, send approval unchanged |
| D01 | What's Up navigation and conversation redesign | New/partial | Bottom providers All/WA/WA FE/Messenger/SMS; top actions, contrast, Fold |
| D02 | Trusted history, duplicate/group identity, native SMS/Dual Messenger | Fail or pending | Historical cutoff root cause, trusted safe vs held; SIM/role/capture/group/profile physical tests |
| D03 | Notification routing, unread, previews, links | Partial/new | Safe photo thumbnail if supplied, no fake/download; URLs open scoped; lock/redaction |
| D04 | Message selection/date range and grounded analysis | Fail reported | Multi-select and UK picker; exact source set; no invented names; no cloud if denied |
| D05 | Guardian tags and adaptive cooldown/Sanctuary | New | All captured eligible local messages tagged when on; no tag when off; confidence, feedback, caps, expiry and override |
| D06 | Companion popup, persistent actionable reminders | New | Opt-in overlay, bread example creates one task, complete/snooze; no lock/driving/sensitive overlay |
| E01 | Calendar Android visibility, combined dates and events | Partial observed | Persist Show setting and no contradictory empty; create/edit/delete and task link |
| E02 | Shared date/time picker | Fail observed | No clipped cover grid; clock selector no mandatory typing; cancel/locale/IME/rotation |
| E03 | Notes redesign and attachments | Partial | Encrypted draft restore, list/grid, folders/pins, attachment limit and safe content; no unapproved cloud |
| E04 | Tasks professional UI, real reminders | Partial | Calendar integration observed only; recurrence, reminder after restart, complete/snooze/widget |
| E05 | Files redesign and capture | Partial; screenshot fail | Scoped browse, operations, preview/dual pane, transfer safety, denial/revoke |
| E06 | Privacy Dashboard, permissions, Contacts/Clipboard/Share Hub | Partial | Distinguish grants/activity; actual data, redact history, scope and consent |
| E07 | Storage Intelligence, App Usage | Pending on 106 | Real capacity and usage, permission/revoke, duplicate byte verification |
| E08 | Health Connect/Health & Mind | Pending on 106 | Real records, revoke, private archive and restored data; no unsupported medical claims |
| E09 | Backup progress, recovery, portable restore, Evidence Locker | Fail progress; integrity pending | Measured steps and final integrity; wrong key, interruption, 105 archive reader and populated 106→107, lineage |
| E10 | Discover categories, export, AI-assisted Test Centre, updater | Partial presence | Persist real results by build, copy verified report/Markdown/JSON/PDF, explicit sync/attachment, signed roadmap/update |
| E11 | Sanctuary original exit and expiry | Pending on 106 | PIN+phrase+5s, interruption, emergency Phone, expiry/app restoration |
| F01 | Research models, licences and Android runtime | Investigation only | Model provenance, candidate licence approval, offline performance and adversarial tests |
| F02 | Hidden sensitive multi-model scan, review and destinations | New | Find possible nudity/women etc Device/authorized Primary/Hidden; review; Primary ordinary only |
| F03 | Encrypted index/transfer and incremental scan | New | Lock/revoke during scan, zero network, cache/log/backup isolation, verified copy before removal |
| F04 | Private Camera 2.0 | Carry | Both spaces, actual capabilities, camera switch, encrypted capture, cover/inner |
| F05 | Hidden Safety Camera and panic exit | Carry | Calculator/website inactive mic/camera, PIN, gesture opt-in, interrupted recording integrity, no indicator bypass |
| F06 | Preserve legacy and security | Carry | Full inherited tests, Tor/VPN/Evidence, gallery, app libraries and existing data |

## Historical crosswalk (not dropped)
The entire [Build 106 requirement ledger](BUILD106_REQUIREMENT_LEDGER.md) remains normative; the following maps all 50 owner tests to 107 IDs. The historical 105 [crosswalk](BUILD105_SPECIFICATION_CROSSWALK.md) items 1–20 and historical requests remain referenced for implementation admission. No count-based attribution of unnamed 19 requests; recover original evidence if available, retain as unknown rather than inventing. Each test remains separate in Test Centre.

| 106 test | Earlier owner result (from 106 ledger) | 107 IDs |
|---|---|---|
| 1. Main WhatsApp capture | Pass | D02 |
| 2. Notification fingerprint unlock | Pass | D02 |
| 3. AI provider selector | Pass, three choices | C01 |
| 4. Production Nova Brain and gateway | Failed, requested token and showed historical staging status, gateway unconfigured | C01 |
| 5. Behaviour Insights | Feature not found on device | C01/D05 |
| 6. Nova Lens | Partial, temporary gesture worked, entry hard to find | B09 |
| 7. Health Connect | Feature not found on device | E08 |
| 8. Storage Intelligence | Functional, visual refinement pending | E07 |
| 9. Swipe down | Partial, opened Controls instead of Notifications | B06 |
| 10. Icon placement | Top row passed, vertical scrolling and bottom clipping failed | B06 |
| 11. YouTube Music widget | Live resize passed, 4×1 title and artist absent | B08 |
| 12. Sanctuary early exit | Failed, phrase only | E11 |
| 13. Sanctuary blocking | Pass, restricted Home apps hidden, approved apps and Home unobstructed | E11/D05 |
| 14. Sanctuary expiry | Pass, normal Home and apps restored | E11 |
| 15. Desktop activation | Pass, inner Control Centre icon obstructed by cutout | B08 |
| 16. Desktop icon movement | Failed | B08 |
| 17. Desktop exit and restoration | Pass | B08 |
| 18. App search | Partial, inconsistent YouTube query aliases and ranking | B06 |
| 19. Trusted contact history | Partial, apparent 20 November cutoff, cause unverified | D02 |
| 20. Conversation identity | Failed, two Main entries for Minhaz with different trust states | D02 |
| 21. Notification routing and previews | Routing passed, trusted text absent, parent-app icon shown | D03 |
| 22. Default Conversations view | Pass | D01 |
| 23. What's Up Nova Mode | UI visible, assistant route failed | C01/D04 |
| 24. Message selection | Long press failed, alternative entry unverified | D04 |
| 25. Screenshot protection | Pass | B05 |
| 26. App Usage | Functional, visual refinement pending | E07 |
| 27. Fold layout isolation | Initial observation superseded by test 50 | B06/B08 |
| 28. Fold icon movement | Both layouts changed with separate layouts disabled, expected shared mode | B06/B08 |
| 29. Driving Mode landscape | Pass | B10 |
| 30. Working Mode | Basic settings only in the tested flow | B10/B08 |
| 31. Daily briefing | Local status displayed, basic content | C01/C02 |
| 32. Insights | Repeated briefing and basic Guardian counts, behaviour meter absent | C01/D05 |
| 33. Private briefing | Unlock passed, selected tab reset | B01 |
| 34. Calendar | Initially empty, unfinished UI | E01 |
| 35. Android Calendar integration | Android events appeared with contradictory empty state | E01 |
| 36. Tasks | Creation and save demonstrated, reopen persistence unconfirmed | E04 |
| 37. Notes | Creation and save demonstrated, prototype UI | E03 |
| 38. Files | Very limited functionality | E05 |
| 39. Contacts | Functional, visual refinement pending | E06 |
| 40. Clipboard | Functional, visual refinement pending | E06 |
| 41. Share Hub | Very limited functionality | E06 |
| 42. Health & Mind | Owner reported missing features | E08 |
| 43. Health feature inventory | Provisionally unconfirmed, reconcile source and Fold | E08 |
| 44. Themes | One4Home-style gallery requested, theme consistency unverified | B02 |
| 45. Recents utility resume | Failed, resumed Home | B01 |
| 46. App reopen | Returned Home, distinguish task resume from explicit Home launch | B01 |
| 47. Android back from Calendar | Returned directly Home | B01 |
| 48. Internal back and scroll restoration | Returned directly Home, scroll restoration unreached | B01 |
| 49. Launcher Settings | Inconsistent legacy components | B02/B04 |
| 50. Separate Fold layouts enabled | Pass, inner started empty and cover layout retained | B06/B08 |

## Remaining owner physical checks
Backup completion/integrity and recovery key, Sanctuary early exit, Health Connect, Storage Intelligence and App Usage, both provider live functional acceptance, actual SMS/MMS/Dual Messenger, widgets, Fold lifecycle, full 50-item retest. No destructive backup restoration against live owner data. Use synthetic populated fixture and separate approval for any real external paid generation. Build 106 installation is owner-reported; no assertion that every feature passed.

## Acceptance evidence template
Record ID, build/commit/tree, device/display/orientation, test case, preconditions, observed result, Pass/Fail/Partial/Blocked/Skip/Untested, repro, evidence refs/digest, source-bound run/job and whether physical/automated/owner report. Never include secrets, real messages, explicit photos or Hidden existence in public reports. Every skipped mandatory test requires formal explicit disposition; no implicit pass. Release admission must reconcile all IDs and historical evidence. 
