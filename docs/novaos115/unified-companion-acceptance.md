# Build 115 unified premium and Companion acceptance (development only)

## Baseline and isolation
Released Build 114 product 1bc8af6488ab8e867715de33c0d8501969922a1d, main b1651b17e72cfc71ca10ad2cfed4848ee91de998. Integrate all final product changes into existing premium preview bce744682a98fbfb618ea443ad2e764895d6bccd; preserve previous commits and 114 publication. No production signing, publishing, paid AI, or release admission. Retain Build 114's exact protected-scope gate unchanged; the new 115 changes intentionally require a fresh independently reviewed exact scope inventory before the development gate can pass. Do not reuse the 114 admission for 115. Preview version remains 114 until reviewed version bump; no installable release.

Build 114 production run 53305192427 signing and publication passed. Its post-publication Android navigation check failed reaching Updates & About; separately verify live updater and UI, do not automatically republish. Physical Fold acceptance remains separate.

## Requirements and evidence
| Area | State | Required evidence |
|---|---|---|
| Updates & About + discreet private entry | Existing preview, not accepted | Real version/component metadata, distinct version/build targets, original timed sequence, invalid/expired/reset and independent authentication; cover/inner and normal navigation |
| Premium Settings and Nova Space display name | Existing preview, not accepted | All existing controls reachable incl nested screens, no internal storage/key or security boundary change, accessible search/labels |
| Notification Centre / Control Centre | Existing preview, not accepted | Separate gestures/routes, real ranking and counts, filters/actions, privacy; live device/media state; cover/inner |
| Sanctuary and What's Up | Existing preview, not accepted | Live protected countdown, actual restrictions, protected exit + emergency access, genuine saved analysis and conversation source separation, no fabricated score |
| Home visual editor, compact/expanded media widget and status clock | Existing preview, not accepted | Layout/position/dock preserved, actual supported media actions and metadata, dual/single SIM, Wi-Fi, DND, reduced motion, font scale, fold and restart |
| Updater download flow | Existing preview, not accepted | Actual bytes/speed/ETA, background and pause/resume, identity validated partial downloads, corrupt/wrong cert/version blocked, Android install confirmation, older packages |
| Photo Search | Separate planning branch, outstanding | Local-only incremental indexing, encrypted progress, consent/revocation, safe vault move and cover/inner grid |
| Natural-language Companion | Outstanding | Everyday wording routes to authorised context, not counts or generic provider; explicit count remains count; source-specific query never falls back to another source; ambiguous follow-up requires clarification without live eligible context; offline/revoked/locked denied; no extra cloud consent |
| Send/processing states | Outstanding | Immediate user turn, animated three dots or static reduced-motion indicator, completed/failed/cancelled/interrupted explicit, safe retry only if charge/request state permits; no stale turn resurrection, protected results transient |
| Proactive Companion | Outstanding | Opt-in, real capture event, numbered unread badge, private expanded card or collapsed popup, normal/shopping/link/harmful/severe; dedupe, lock/hidden/restricted exclusions; actual reminder confirmation |
| Integrated tests | Outstanding | Offline synthetic fixture provider, no credentials or paid traffic; normal/link/bread/harm/severe across main WhatsApp, Friends WhatsApp, Messenger, SMS; natural earlier-context follow-up after unrelated message; revoke/lock/background/restart/interruption/recovery; both Fold viewports, Home and permitted overlay; physical Fold separately |

The exact final 114 architecture (receipt-bound context, scoped consent, domain AI review, authority retirement, capture policies) must remain intact. Existing count-only routing for "any new messages" and unrecognised "check my messages" are confirmed in CompanionLocalQuery.kt. The new UX must not widen grants or disclose content automatically. Add regression tests before behavioural implementation, including negative source/consent cases. Review the existing feature branch's scope changes before replacing any exact admission pins; failure is a blocker rather than permission to skip the gate. All screenshots must come from actual synthetic app UI or authorised physical testing, not concept art.
