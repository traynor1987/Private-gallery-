# NovaOS Build 106 requirement and acceptance ledger

Owner specification dated 16 December 2026, received as text after the original attachment failed to load. Build 106 targets NovaOS 2.5.0, package `uk.co.traynor.privategallery`, Android 17 / API 37 and Samsung Galaxy Z Fold.

## Source and release evidence

- [Build 105 release merge](https://github.com/traynor1987/Private-gallery-/commit/3efedd66dcf23c4e96c80fab0ae64397b521fa88), [PR #128](https://github.com/traynor1987/Private-gallery-/pull/128), [final candidate with the lint correction](https://github.com/traynor1987/Private-gallery-/commit/c5ad56aa487650bb0aa2b27d5652637da00d10c3) and [Build 105 source crosswalk](https://github.com/traynor1987/Private-gallery-/blob/3efedd66dcf23c4e96c80fab0ae64397b521fa88/docs/novaos2/BUILD105_SPECIFICATION_CROSSWALK.md). GitHub reports an empty file comparison between the lint-corrected candidate and the merge commit. The [eight-shard run](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375), [combined unsigned evidence](https://github.com/traynor1987/Private-gallery-/actions/runs/49532723869) and [original-key rehearsal receipt](https://github.com/traynor1987/Private-gallery-/actions/runs/49608230569) were recovered. The recovered production controls run verified its admission inputs. Independently verifying published asset bytes and the live updater remains open.
- The recovered [Wave D branch](https://github.com/traynor1987/Private-gallery-/tree/127def566fce82e8d4f01ae3b3cbab6e5ea17866) includes Lock Screen Studio and Privacy Dashboard implementations, models and tests. Its comparison with Build 105 has 14 branch-only commits and 294 Build 105-side commits. Review the branch delta and integrate individual features against the new baseline.
- [Issue #129](https://github.com/traynor1987/Private-gallery-/issues/129) records credential-free release lint/unsigned assembly and independently reviewed certification evidence reuse. Debug lint is an earlier developer check. The credential-free development release checks and remaining certification work are recorded below.
- Historical records use “remaining 19 development requests” for an AI request allowance. The original individual backlog entries remain unverified. Preserve the allowance, the Build 105 crosswalk items 1–19, and every named historical item below as separate records. The matching counts alone do not establish identity. No production provider calls were made for this reconciliation.

## Build 105 physical baseline and Build 106 retest

The baseline is owner-reported or screenshot-supported. All tests still require retest on the Build 106 candidate. Native SMS role and capture failed, Samsung Dual Messenger failed, Messenger capture worked, courier apps repeatedly asked for parked confirmation, lower Control Centre panels and the updater needed refinement.

| Test | Area | Build 105 owner result | Build 106 retest |
| --- | --- | --- | --- |
| 1 | Main WhatsApp capture | Pass | Pending. Live Main capture on Samsung |
| 2 | Notification fingerprint unlock | Pass | Pending. Physical fingerprint callback and notification re-entry |
| 3 | AI provider selector | Pass, three choices | Pending. All provider actions from the Fold settings menu |
| 4 | Production Nova Brain and gateway | Failed, requested token and showed historical staging status, gateway unconfigured | Pending. Production route authentication and gateway deployment |
| 5 | Behaviour Insights | Feature not found on device | Pending. Owner entry to local Behaviour Insights and live analysis |
| 6 | Nova Lens | Partial, temporary gesture worked, entry hard to find | Pending. Persistent Lens and actual cover/inner gestures |
| 7 | Health Connect | Feature not found on device | Pending. Health Connect consent, revocation and real records |
| 8 | Storage Intelligence | Functional, visual refinement pending | Pending. Device capacity, permission and safe-cleanup accuracy |
| 9 | Swipe down | Partial, opened Controls instead of Notifications | Pending. Owner swipe preference and the system-wide gesture boundary |
| 10 | Icon placement | Top row passed, vertical scrolling and bottom clipping failed | Pending. Measured normal Home fit, bottom-row drag and large text |
| 11 | YouTube Music widget | Live resize passed, 4×1 title and artist absent | Pending. Actual YouTube Music provider sizing and metadata |
| 12 | Sanctuary early exit | Failed, phrase only | Pending. Repeat PIN, phrase, hold and emergency access on Fold |
| 13 | Sanctuary blocking | Pass, restricted Home apps hidden, approved apps and Home unobstructed | Pending. Approved apps, denied apps and unobstructed Home |
| 14 | Sanctuary expiry | Pass, normal Home and apps restored | Pending. Actual expiry and original Home restoration |
| 15 | Desktop activation | Pass, inner Control Centre icon obstructed by cutout | Pending. Inner cutout clearance and Desktop activation |
| 16 | Desktop icon movement | Failed | Pending. Desktop free placement and edit workflow |
| 17 | Desktop exit and restoration | Pass | Pending. Desktop exit to original Fold Home |
| 18 | App search | Partial, inconsistent YouTube query aliases and ranking | Pending. YouTube query aliases and app filtering with actual installs |
| 19 | Trusted contact history | Partial, apparent 20 November cutoff, cause unverified | Pending. Historical hold cutoff and trusted-contact history |
| 20 | Conversation identity | Failed, two Main entries for Minhaz with different trust states | Pending. Duplicate real Main identity and distinct trust states |
| 21 | Notification routing and previews | Routing passed, trusted text absent, parent-app icon shown | Pending. Trusted previews and Samsung branding under locked/unlocked states |
| 22 | Default Conversations view | Pass | Pending. Normal Conversations entry and relaunch |
| 23 | What's Up Nova Mode | UI visible, assistant route failed | Pending. Authenticated production assistant route in Nova Mode |
| 24 | Message selection | Long press failed, alternative entry unverified | Pending. Actual long press and message selection |
| 25 | Screenshot protection | Pass | Pending. Screenshot and Recents protection after route changes |
| 26 | App Usage | Functional, visual refinement pending | Pending. Usage data, charts, permissions and device accuracy |
| 27 | Fold layout isolation | Initial observation superseded by test 50 | Pending. Physical layout isolation covered together with check 50 |
| 28 | Fold icon movement | Both layouts changed with separate layouts disabled, expected shared mode | Pending. Switch between intentional shared and separate layouts |
| 29 | Driving Mode landscape | Pass | Pending. Actual landscape body, orientation and cutouts |
| 30 | Working Mode | Basic settings only in the tested flow | Pending. Owner shift dashboard, tracker availability and presentation |
| 31 | Daily briefing | Local status displayed, basic content | Pending. Authorised calendar, tasks, shifts, weather and goals in the daily briefing |
| 32 | Insights | Repeated briefing and basic Guardian counts, behaviour meter absent | Pending. Clear differentiation of counts, activity and Behaviour Insights |
| 33 | Private briefing | Unlock passed, selected tab reset | Pending. Selected tab after private unlock, cover and inner |
| 34 | Calendar | Initially empty, unfinished UI | Pending. Calendar views, scope, navigation and layout |
| 35 | Android Calendar integration | Android events appeared with contradictory empty state | Pending. Foreground date requery, permission prompts and authorised provider events |
| 36 | Tasks | Creation and save demonstrated, reopen persistence unconfirmed | Pending. Persistence, recurrence and reminders after reopen |
| 37 | Notes | Creation and save demonstrated, prototype UI | Pending. Draft recovery, formatting and attachments |
| 38 | Files | Very limited functionality | Pending. Scoped file operations and permission revocation |
| 39 | Contacts | Functional, visual refinement pending | Pending. System theme and account-scoped usage |
| 40 | Clipboard | Functional, visual refinement pending | Pending. Intentional snippet capture, search and pins |
| 41 | Share Hub | Very limited functionality | Pending. Scoped text and attachment handoffs |
| 42 | Health & Mind | Owner reported missing features | Pending. Owner-visible Health and Mind routes and interactions |
| 43 | Health feature inventory | Provisionally unconfirmed, reconcile source and Fold | Pending. Exact feature inventory including data sources, sleep and trends |
| 44 | Themes | One4Home-style gallery requested, theme consistency unverified | Pending. Christmas palette, snowfall, Themes Gallery and accessibility |
| 45 | Recents utility resume | Failed, resumed Home | Pending. Recents task recreation and authentication for a core app |
| 46 | App reopen | Returned Home, distinguish task resume from explicit Home launch | Pending. Explicit Home launch versus reopening a core app task |
| 47 | Android back from Calendar | Returned directly Home | Pending. Android Back to linked parent or existing launcher surface |
| 48 | Internal back and scroll restoration | Returned directly Home, scroll restoration unreached | Pending. Internal Back, parent view and scroll restoration |
| 49 | Launcher Settings | Inconsistent legacy components | Pending. Universal shared controls and both-theme nested screen inventory |
| 50 | Separate Fold layouts enabled | Pass, inner started empty and cover layout retained | Pending. Separate Fold layout regression with populated coordinates |

## Requirement crosswalk

| Workstream | Requirement | Build 105 evidence and current status |
| --- | --- | --- |
| A | Sanctuary PIN, phrase and hold, emergency access, expiry and block policy | Existing implementation has optional PIN/hold preferences, explaining test 12. Preserve tests 13–14, unobstructed approved apps, and device-credential recovery. Physical retest required. Normal Gaming duration needs owner confirmation. |
| A | Utility task resume, Android and internal back, parent/scroll/tab restoration, secure drafts and authentication | Confirmed owner failures 33 and 45–48. Investigate task recreation and split-screen or pop-up support on Fold. |
| A | Upgrade, protected records, account separation, screenshot flags and Hidden Space secrecy | Screenshot protection passed test 25. All populated migrations and original-key rehearsal deferred to the prescribed gates. |
| B | Universal NovaOS Systems Premium components with Classic alternative | Partial shared theme; owner failed consistency in 49. Inventory every application, setting, submenu, dialog and control, then gather both-theme evidence. |
| C | Home workspace, landscape, dock, insets, safe migration and desktop cutout | Tests 10 and 15 identify defects. Preserve intentional gaps, cover and inner layouts. |
| C | Fold layout setup and backup/restore | Separate layouts already work in test 50. Improve explicit copy/blank/tablet setup and versioned layout export/import with a confirmation preview. Review existing portable schema first. |
| C | Widget Centre, stacks, movable system widgets and YouTube Music | Resize works. Provider rendering incomplete in test 11. Verify rendered sizes and provider metadata, build supported widget gallery and stacks, and use real battery, Wi-Fi, signal, Bluetooth and weather data. |
| C | App badges and universal search | Ranking defect in test 18. Scope badges, aliases, public and opted-in search to authorised data. Preserve Sanctuary and Hidden Space filtering. |
| D | Lock Screen Studio | Historical implementation recovered; integration and Fold previews pending. Review wallpapers, clocks, widgets and shortcuts within Android keyguard limits. |
| D | App Lock | Nova Home per-app, per-profile protection uses Android screen lock or strong fingerprint, authenticated policy changes and a fresh check for each supported launch. Verify credential fallback, cancellation, relock, profiles and external launch limitations on the Fold. |
| D | Privacy Dashboard and notification privacy | Historical branch implementation recovered. Verify grant versus activity signals, recommendations, supported Sanctuary status, sender-only/concealed previews and real lock-screen behaviour. |
| D | Themes Studio and Christmas Edition | Test 44 requests visual gallery. Audit existing themes, previews, icon packs and wallpaper picker. Cover both displays, saved themes, palettes, optional snowfall levels, reduced motion, battery saver and preserving icons/widgets/layout. |
| E | Nova Brain, OpenAI gateway, Local-only | Selector works. Production Brain authentication and live turns failed; gateway deployment/configuration outstanding. Keep local assistance, consent, accounting and explicit selection. |
| E | SMS/MMS and RCS | Build 105 crosswalk records debug role prototype and carrier acceptance pending. Verify production manifest, notification capture independently of role, role hand-back and Fold carrier functionality. Native RCS is platform-limited. |
| E | Samsung Dual Messenger, groups and existing capture | Main and Messenger worked, Samsung Friends capture failed. Verify live profile visibility, group handling, independent routing and safe cancellation. |
| E | Identity migration, historical reveal, previews and branding | Tests 19–21. Recover identity evidence before reconciling records. Preserve holds and account-specific trust. Check Android-controlled icon surfaces. |
| E | Guardian, Behaviour Insights and message analyses | Source crosswalk records selected/date-range analysis and Behaviour Insights scope. Device could not find insights or use long-press. Verify patterns, uncertainty and counts, local-first concealment explanations, selection, reply drafts, consent and actual end-to-end analysis. |
| F | Working data, Nova Intelligence, and Health & Mind | Briefing/Insights basic, tab reset. Verify calendar, tasks, shifts, weather and goals independently. Audit mood, CBT, journal, sleep, activity, weight, trends and Health Connect. Health Connect source crosswalk and device visibility differ. |
| F | Calendar, Tasks and Notes | Existing core apps need tested Calendar empty state, Android visibility/grid and integration, recurrence and reminders, notebook and draft workflow, attachments and safe size limits. |
| F | Nova Files, Contacts, Clipboard and Share Hub | Existing limited integrations. Expand within scoped storage and consent with usable search, previews, favourites, editing, attachments and explicit handoffs. |
| F | Storage Intelligence, App Usage and Nova Lens | Existing utilities need functional review and Premium presentation. Retest real storage accuracy, safe cleanup, charts and authorised usage statistics. Add discoverable temporary/persistent magnification within Android limits. |
| G | Driving Mode and Speed Buddy | Landscape passed. Fix repeated parked confirmations, real driving/parked evidence, speed/voice consistency, online fallback, courier background services and safe Phone use. |
| G | Working and Desktop Mode | Existing basic Working settings and successful Desktop activation/exit. Verify shift-tracker integration, develop shift dashboard, desktop placement/workspaces/taskbar and scoped widget support. |
| G | Media, floating video and Control Centre | Audit supported media sessions and PiP, continuity and controls. Preserve Control Centre top, support Notifications/Controls switch and lower-panel improvements within Android gesture limits. |
| H | Systems directory and Discover | Existing Systems is the visual reference. Add searchable public feature directory, What's New, Upcoming status, tutorials, version history, Test Centre, known issues and redacted opt-in diagnostics. Keep Wave E provisional and Hidden Space undiscoverable. |
| H | Premium updater and post-install welcome | Existing basic updater and archive review. Need real progress/speed/ETA when available, verification, error/cancel/retry, Android handover, confirmed-version welcome and original-key integrity. |
| I | Latency, CI caching, lint, shards, receipts and recovery | Initial read-only focused workflow change adds debug lint and an exact-key development dependency cache. Audit release lint, reusable artifacts and timed shard balance before certification. |
| Historical | Nova Store, Nova Arcade, Nova Browser V1, App Mode, intelligent folders, wallpaper picker, background audio, internal lock, Evidence Locker learning | Named recovery inventory. Inspect each current implementation and branch history. Tor expansion remains excluded. |
| Release | Verification, interface PDF, tutorials, release notes and owner gates | Pending. Full certification requires focused owner acceptance, then exact-source eight-shard and combined unsigned verification, independent review and protected rehearsal. Production requires explicit final approval. |

## Initial CI measurements

| Build 105 reference | Observed runner time | Finding |
| --- | --- | --- |
| [Focused job](https://github.com/traynor1987/Private-gallery-/actions/runs/49337280796/job/151822435092) | 13m 59s overall, 5m 35s Gradle | Dependency cache miss |
| [Security preparation](https://github.com/traynor1987/Private-gallery-/actions/runs/49396412520/job/152084487311) | 16m 43s overall, 11m 42s Gradle | Dependency cache miss, prepare/host work on the critical path |
| [Shard 8](https://github.com/traynor1987/Private-gallery-/actions/runs/49396412520/job/152084485692) | 36m 09s overall | Three Gradle invocations, with measured durations 19m 19s, 8m 33s and 3m 09s |
| [Main fast development](https://github.com/traynor1987/Private-gallery-/actions/runs/49610406214/job/152777837910) | 24s Gradle before failure | Cache miss followed by Maven Central HTTP 429 during plugin resolution |
| [Main Hidden Space CI](https://github.com/traynor1987/Private-gallery-/actions/runs/49610406237/job/152777831783) | Failed before build | Historical protected backup wiring pin rejected Build 105 SpacePreferences. Reconcile using independent scope evidence, without relaxing the check. |

The [first Build 106 run](https://github.com/traynor1987/Private-gallery-/actions/runs/49869942559) was superseded during branch setup. The [first product change](https://github.com/traynor1987/Private-gallery-/actions/runs/49870818188) exercises the debug lint and focused checks. Measure cold and same-input warm runs before drawing speed conclusions. Production paths must continue to verify authoritative source, workflow, toolchain, inventory and artifact hashes.

## First Build 106 implementation

| Change | Source | Verification still required |
| --- | --- | --- |
| Normal Sanctuary exit always requires the Primary Vault PIN, confirmation phrase and five-second hold. Older disabled PIN and hold preferences cannot opt out. The existing UI remains responsible for lifecycle proof reset and recovery. | `home2/SanctuaryChallenges.kt`; legacy preference case in `LauncherSanctuaryControls70Test` | API 37 regression and Fold tests 12–14 |
| Calendar names the empty NovaOS list independently of the transient Android Calendar list. | `home2/NovaCalendarScreen.kt` | Fold test 35; persistent Android visibility and calendar grid integration remain open |
| Lock Screen Studio opens from NovaOS Systems and uses Android's wallpaper support behind explicit confirmation. Clock and widget controls preview NovaOS styles. | `novaos2/NovaLockScreenStudio.kt` and `NovaLockStudioModel.kt` | JVM and API 37 regression, both Fold displays, actual wallpaper application, expanded widget and shortcut scope |
| Privacy Dashboard opens from NovaOS Systems. It reports NovaOS permission grants and protection status and links to Android privacy and permission controls. | `novaos2/NovaPrivacyDashboard.kt` and `NovaPrivacyStatus.kt` | JVM and API 37 regression and Fold checks. Historical global sensor activity is shown by Android's own dashboard. App Lock and notification privacy remain open |
| NovaOS Systems can filter its public directory and allowed shortcuts and retain the query and position on return to the hub. | `novaos2/NovaSystems.kt` | Verify search and back behaviour on both displays. Discovery articles, tutorials, roadmap, Test Centre and seasonal presentation remain open |
| Developer workflow checks debug lint and independently runs credential-free release lint and unsigned assembly in a disposable worktree. | `.github/workflows/novaos-build105-focused.yml` | Measure completed jobs. Keep developer artifacts out of production admission unless separately accepted under exact-source controls |

## Build 105 certification shard timing baseline

The final successful [Build 105 certification](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375) is the comparison cohort. Times run from the first to last timestamp in each runner log and exclude queue time. Every shard missed the dependency cache and ran a tracked Kotlin compilation from scratch even though preparation had retained both APKs. Subsequent calls in the same runner often reused their local outputs. The largest runtime difference between shards was 11m 37s.

| Shard | Runner time | Cache observation | Compiled debug Kotlin again |
| --- | --- | --- | --- |
| [1](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262652633) | 34m 29s | Miss | Yes |
| [2](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262653756) | 26m 38s | Miss | Yes |
| [3](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262714652) | 27m 20s | Miss | Yes |
| [4](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262654784) | 27m 44s | Miss | Yes |
| [5](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262653590) | 26m 12s | Miss | Yes |
| [6](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262653728) | 37m 02s | Miss | Yes |
| [7](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262654657) | 30m 05s | Miss | Yes |
| [8](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/job/152262652495) | 25m 25s | Miss | Yes |

The existing planner balances test and fixture estimates. Rebalance using runner and fixture timing after proving output equivalence. Replacing the shard's first Gradle-connected invocation requires the same packaged APKs, emulator and fixtures, exact class-and-method inventory, raw JUnit and diagnostic outputs, cleanup proofs, and retained input/output hashes. No change to the certification runner or production admissions has been applied.

The [Build 106 development run](https://github.com/traynor1987/Private-gallery-/actions/runs/49872057857) measures the focused debug job and its parallel release-variant preview. Record completed times and same-input warm-cache observations before claiming savings.

## Follow-up development and navigation evidence

The [targeted follow-up run](https://github.com/traynor1987/Private-gallery-/actions/runs/49873824110) covers the two restored Wave D surfaces, Health Connect entry and Christmas preference migration. This run uses the same API 37 development toolchain. Its release-preview job is intentionally gated to the main development branch.

| Area | Source-confirmed navigation | Physical check still required |
| --- | --- | --- |
| Lock Screen Studio | Home → Launcher settings → NovaOS systems → Lock Screen Studio | On cover and inner displays preview the clock and widgets, then apply a wallpaper only after confirmation. Confirm Android's lock screen separately. |
| Privacy Dashboard | Home → Launcher settings → NovaOS systems → Privacy Dashboard | Compare app permission grants with Android settings. Verify the copy action exports only the redacted status and masks the clipboard preview. |
| Health Connect | Home → Launcher settings → NovaOS systems → Nova Health & Mind → Open Health Connect → unlock Primary | Select one metric, deny it once, then explicitly grant read access and verify the displayed value against Health Connect. The existing path under Open Health & Mind → Data & sources remains available. |
| Christmas Edition | Home → Launcher settings → NovaOS systems → Themes Studio → Christmas palette | Choose a palette and optional snowfall intensity, preview cover and inner, and apply the theme. Test reduced motion, battery saver, fold/unfold, and returning to Home from another app. Set Christmas palette to Off and verify the previous wallpaper and workspace are restored. |
| App search | Home → Search apps | With both official YouTube apps installed, test `you`, `yt` and `YouTube Music`. Repeat under Sanctuary to confirm the existing rules still decide which apps can appear or open. |

The Home Integration job on the follow-up branch now reuses pinned dependency seeding and bounded HTTP 429 recovery from the verified preview workflow. The timing effect and historical protected-scope mismatch on main remain open.

### First Build 106 release-variant result

The [unsigned developer preview job](https://github.com/traynor1987/Private-gallery-/actions/runs/49872057857/job/153684846986) passed release lint, unsigned assembly, APK identity and unsigned archive checks for source `c40c0606f61d0c58e2c5bc8733edc6f669b33438`. The [CI archive](https://github.com/traynor1987/Private-gallery-/actions/runs/49872057857/artifacts/17034149923) binds the release preview to that source only.

| Cold run | Release lint and unsigned assembly | Whole runner job |
| --- | --- | --- |
| [Build 105 lint correction](https://github.com/traynor1987/Private-gallery-/actions/runs/49510743393/job/152424524516) | 14m 39s | 20m 10s, including a separate targeted JVM run |
| Build 106 first candidate | 9m 22s | 10m 47s, with debug JVM and Android work in a parallel job |

The two jobs used different source and runners. This establishes when release-variant feedback arrived. A same-input rerun is still needed to measure cache savings, and the newer follow-up requires its own release-variant result.

### Premium update preview

The next candidate work adds a full-screen transfer view within Updates & About. It uses the existing bytes, total, measured rate and verified transfer phase, with circular progress and an ETA when enough data is available. The verified file waits for an explicit continue action before NovaOS opens Android's installer. Existing package, build, original signer and download verification are retained. The post-install welcome and Discover links are still open. Run the API 37 interface check and rehearse the actual populated install before asking for owner acceptance.

### Discover NovaOS

NovaOS Systems → Discover NovaOS opens What’s New, Upcoming, Tutorials, Version history, Test Centre and Known issues. The Test Centre contains the 50 original physical checks and saves per-build owner Pass, Fail or Skip results on device. Its diagnostic preview copies only the build number, public check labels and owner-entered results after explicit confirmation. Device and interface review remain pending. Signed roadmap metadata and post-install discovery remain open.

## Continued implementation and verification

The preserved [9bec3438 Build 106 run](https://github.com/traynor1987/Private-gallery-/actions/runs/49876007623) passed debug lint, focused JVM checks, 74 Android emulator checks, release lint and unsigned assembly. Its [developer unsigned archive](https://github.com/traynor1987/Private-gallery-/actions/runs/49876007623/artifacts/17038945859) and [focused emulator evidence](https://github.com/traynor1987/Private-gallery-/actions/runs/49876007623/artifacts/17039281596) remain bound to that source and run.

The original master Markdown was recovered directly from the owner’s saved files on resumption. The earlier pasted specification and this ledger remain inputs to the acceptance crosswalk. Each entry below is a source implementation result. Owner Fold results in the physical table remain pending for Build 106.

| Workstream and owner check | Implementation | Evidence still needed |
| --- | --- | --- |
| A/F · 33 | Intelligence carries the chosen Briefing, Ask Nova or Insights destination in an allowlisted launcher action through the existing Primary authentication flow. Chat input and history do not travel with the request. Added Android routing and initial-state checks. | Enter from each tab, unlock, leave and reopen on both Fold displays. |
| A/F · 34–35 | Android Calendar visibility stays enabled when switching dates or time zones in the same foreground workspace. Leaving the foreground clears the opt-in. Each date refreshes the authorised provider rows. | Confirm calendar permission prompts, foreground date changes and clear-on-background on the Fold. Layout/grid integration remains open. |
| A · 45–48 | A standalone core app can reopen after task recreation using only its allowlisted destination and existing fresh authentication checks. Cross-app links retain an in-memory return path. Both Back controls use the same close logic. | Recreate activities, use Recents and Home separately, exercise linked Calendar/Tasks/Notes paths, and verify scroll restoration. |
| D/E · 21, 25 | Privacy Dashboard displays the configured lock-screen alert policy and opens Android notification settings. Guardian sender-only alerts omit body and assessment details when built. Added an API 37 policy regression. | Compare locked and unlocked alerts and sensitive-content restrictions on Samsung. Verify trusted histories, separate profiles, and branding independently. |
| H · Updater | A one-time welcome is eligible only when Android reports exactly the build recorded for installer handover. From normal Home it links to What’s New. Added exact-target checks for skipped, cancelled and successful version outcomes. | Exercise Android package replacement, reopening from Home and dismissal on both displays in the protected rehearsal. |
| I · Build and release latency | The credential-free release-variant job prepares pinned Android 17 and build tools without installing an emulator. Debug preview and certification setup continue to require their original emulator inputs. A local SDK Manager fixture passed. | Compare clean and warm developer runs. Certification shard imbalance, recompilation and exact-source evidence reuse remain open. |

The [first continuation workflow](https://github.com/traynor1987/Private-gallery-/actions/runs/49884686484) passed on `0339fc05`: 75 Android emulator cases, focused JVM tests, debug lint, release lint and unsigned assembly. This verifies the tab, Calendar and release-preview checkpoint. Later candidate changes require exact-source verification. [The current product revision cedfb649](https://github.com/traynor1987/Private-gallery-/actions/runs/49887992968) adds icon-only Home fitting, permitted utility search, the update welcome, navigation, and notification privacy. Later ledger-only commits do not alter that product revision. Full certification, independent review and the protected populated upgrade rehearsal remain behind their owner approval gates.

### Workstream I continuation measurements

The release-variant job for [0339fc05](https://github.com/traynor1987/Private-gallery-/actions/runs/49884686484/job/153729338558) passed, restored the same Gradle dependency key that missed on [9bec3438](https://github.com/traynor1987/Private-gallery-/actions/runs/49876007623/job/153706992514), and used the compile-only Android SDK mode.

| Release-preview observation | Cold 9bec3438 | Warm continuation |
| --- | --- | --- |
| Gradle dependency import | Cache miss | Exact key hit |
| Pinned SDK and Gradle setup | Approximately 1m 24s | Approximately 51s |
| Release lint and unsigned assembly | 13m 52s | 9m 21s |

Both runs used different source and fresh runners. The change in SDK setup removed emulator installation from the release variant. The comparison measures observed job behaviour rather than an isolated cache effect. No certification workflow ran.

### Interface review checkpoint

[Baseline interface review](https://chatgpt.com/library?file_id=libfile_fde3_f-2c37172a80ac8191b7d701d41c8188b1_e052ec8e72748191b06dda406731f0b5&account_id=personal) contains the 44 fictional screenshots from the preserved 9bec3438 evidence, grouped by surface and emulated display. The newest [candidate verification](https://github.com/traynor1987/Private-gallery-/actions/runs/49886819580) includes separate Christmas Home and Discover captures. The full both-theme, both-display nested interface review still needs coverage from the new source and the physical Fold.

### Production messaging audit

The Android default-SMS qualification components and permissions are in the debug manifest. `NativeMessagingRole.pilotAvailable()` also requires the prototype application ID, an emulator fingerprint/model, a telephony feature and the debug entry activity. The passing debug role tests therefore leave production eligibility open. A production admission change needs verification of manifest eligibility, owner consent, existing Google Messages hand-back, real carrier SMS/MMS and protected-draft behaviour. The Samsung Friends capture logic relies on observed secondary-profile notification callbacks and validated profile identity. If the Fold supplies none, it reports that condition without substituting Main or bypassing Android isolation.

### Original backlog source inventory

| Named feature | Current source evidence | Acceptance status |
| --- | --- | --- |
| Nova Store | The integrated Home routes `store` and `store:<entry>` in `home2/PreviewUi.kt`. | Existing route. Validate install/remove paths and available entries against the owner’s scope. |
| Nova Arcade | `home2/PreviewUi.kt` dispatches the Arcade and its 2048, Sudoku and Snake entries. | Existing routes. No new Fold/date compatibility evidence. |
| Nova Browser V1 | `home2/PreviewUi.kt` uses its standalone Browser V1 mode in Primary. Its existing Hidden entry is separately scoped through the native route. | Existing behaviour. Verify audio and navigation in the relevant owner path. Tor expansion is out of 106 scope. |
| App Mode | Distinct Launcher environments and app-level access decisions exist in `launcher/NovaLauncherScreen.kt`. | Reconcile the historical App Mode name against the intended workflow before treating it as equivalent to an existing environment. |
| Intelligent folders | Launcher smart-folder membership, expansion and filtering are implemented in `launcher/NovaLauncherScreen.kt` and the layout model. | Validate on both Fold displays with real app visibility and Sanctuary. |
| Wallpaper picker | The integrated Home owns wallpaper editor presentation in `home2/IntegratedHome.kt`. Launcher themes and Lock Screen Studio use separate paths. | Retest persistence and device-vs-Nova wallpaper behaviour. |
| Background audio | `home2/IntegratedHome.kt` coordinates media lifecycle; `home2/PreviewUi.kt` polls the media controllers. | Controller presence does not establish continuity during task switches or driving. Retest the actual transport. |
| Internal lock screen | Internal authentication and lock settings use the existing workspace route and authentication state. Lock Screen Studio supplies separate NovaOS previews. | Confirm the original expectation for a configurable internal lock screen and review its distinction from Android keyguard. |
| Evidence Locker learning | Guardian’s Intelligence entry points into authenticated evidence records. The baseline visual evidence shows local Behaviour Insights and owner review consent. | Verify correction feedback and account-scoped learning against protected evidence. No clinical score or automatic trust changes. |

The repository crosswalk and complete owner specification preserve this named inventory. The original independently numbered 19-item list remains unresolved against the historically reserved 19-request allowance.

### Desktop follow-up

Active Desktop Mode can reorder visible pins in the selected workspace through an icon’s long-press menu. The desktop grid and taskbar use the resulting pin order. The change and its focused emulator regression are isolated at [f31d7fc7](https://github.com/traynor1987/Private-gallery-/commit/f31d7fc7b06c6a3d8d42f616292aad732f9998cd) while the core candidate is running. [Targeted follow-up verification](https://github.com/traynor1987/Private-gallery-/actions/runs/49889510660) is pending. Arbitrary cell placement, cutout clearance and the owner’s physical Desktop workflow still need implementation or verification.

### Current continuation

| Workstream | Candidate change | Acceptance gap |
| --- | --- | --- |
| A · Baseline | Split the Notes test operation returning `Unit` from the next text input. [Exact focused run](https://github.com/traynor1987/Private-gallery-/actions/runs/49897776598) passed both preview jobs. | Preserve that run's evidence at its original source revision. |
| B/F · Premium | Shared NovaOS Systems headings and overview panels now appear in Health & Mind, Lock Screen Studio, Privacy Dashboard, Utilities, Storage and App Usage. Storage and usage bars show measured values. The new fixture captures explicitly set Premium and Classic. | Review actual captured surfaces and nested screens, then validate both Fold displays. The universal component migration and production integrations remain open. |
| E · Production AI | Ask Nova, What's Up Nova Mode and Guardian choose a persisted provider inline. A change invalidates pending consent and separates cloud follow-up context. Android and the deployment preflight check the Worker identity before sending its token. Both require authenticated manual-only policy. Seven independent Worker contract tests passed locally. The live verifier exercises two turns, analysis and a reply with fictional content. | Nova Brain's public health returned HTTP 200 and its assistant endpoint returned HTTP 404 before authentication. Use the existing Termux SSH route to compare the live local and public endpoints. The independent Worker requires Cloudflare provisioning. Live Android conversations remain mandatory. See [production AI setup](BUILD106_PRODUCTION_AI_SETUP.md). |
| E · SMS and Friends | The SMS notification listener recognises message-style events from the current default SMS app even when the category is absent. Existing source, UID, profile and consent checks still apply. | Fold capture, release SMS role and MMS delivery, and Samsung Dual Messenger evidence remain open. |
| G · Driving and Desktop | Interactive courier shortcuts require a fresh stopped reading and explicit parking confirmation. A parked stop can leave Driving Mode and open the courier while keeping the shift active. Desktop reordering applies to the current workspace. | Verify stationary, unknown and moving courier paths and the actual Fold launch. Arbitrary desktop cell placement remains open. |
| D/H · Scope | The Christmas, Discover, welcome and update checkpoints are preserved for integrated review. | App Lock, full nested Premium review and complete feature verification remain in scope. |

### Workstream I measured replay

The Build 105 certification aggregate retains a 21m 11s–33m 54s Android
step range. The earlier runner-wall comparison includes setup outside that
step. Collected 1,408 case timings from the 1,416 Android cases listed in
the eight passing shard receipts. The calibration checked the report XML
hashes and common receipt source/tree/plan. Untimed cases use the existing
baseline or new-case estimate. The scheduler retains every exact test,
fixture allocation constraint and isolation rule.

| Replay of the same 1,416 Android cases | Previous weighting | Measured weighting |
| --- | ---: | ---: |
| Longest estimated shard workload | 25m 15s | 21m 20s |
| Workload spread | 8m 07s | 1m 14s |

These values are a replay using the same measured workload before and after
assignment. They exclude common runner start and emulator setup. New hosted
certification timings require owner-authorised certification. The
preparation and shard recipients use an exact dependency cache with a
shared pinned key. This cache excludes APKs, Gradle local build outputs,
runner state, credentials and receipts. Exact prepared APK and plan
verification remains mandatory. The remaining compilation overhead and
live failed-stage recovery need measurement in an authorised run.


## Authenticated workspace modernisation

This is a Build 106 owner requirement. Keep the review of both spaces and their
synthetic fixture captures in the protected owner interface review. Public
directories, tutorials, release notes, notifications and search must not
describe or expose the concealed space or its entry.

| Owner requirement | Candidate implementation | Acceptance still required |
| --- | --- | --- |
| Modern Workspace as default | The authenticated Home host uses a NovaOS Systems-style dashboard with Private Gallery, existing collection and camera entry points, private tools and a dedicated bottom bar. Wider windows arrange the library and tools in two columns. | Verify cover, inner, rotation, split-screen and wider tablet conditions. Review nested native screens and ensure Home and Back return to their privacy-safe parent. |
| Legacy Home and independent appearance | The workspace selector stores the choice and modern colour mode in the current encrypted SpaceContext. Legacy Home still uses its existing pager, widgets, folders, shortcuts and wallpaper storage. | Switch both ways with populated layouts on both spaces, compare retained data and reopen after process restart. Use the legacy fixture route for tests that exercise the original launcher UI. |
| Authenticated search | The workspace search reads notes, tasks, calendar and eligible clipboard items from the captured space capability. Protected notes and sensitive clipboard entries remain excluded. This search is separate from launcher discovery. | Verify that a synthetic record from one space is unavailable in the other and on lock. Local Gallery intelligence remains in Build 107. |
| Favourite Photo | The concealed workspace has a heart shortcut with no thumbnail. Choose or replace the reference in the existing gallery, then reopen it in the existing authenticated full-screen viewer. Workspace appearance controls hide, show or remove the reference. Only the encrypted local reference and shortcut visibility are persisted. | Verify selection and replacement, one-tap viewer entry, cancellation, a deleted or unavailable photo, lock/background, exclusion from Recents and real upgrade persistence. Confirm both appearances remain usable. |

The focused encrypted-preference regression covers isolation, retirement,
reauthentication, replacement, hide and remove. End-to-end viewer behaviour,
the populated original-key upgrade and protected interface captures require
their own evidence. Wave E media intelligence is unchanged.


## Nova Backup & Restore 2.0

The current portable archive already authenticates and encrypts the complete
stream before presenting a restore plan. It verifies the bytes written to the
chosen provider, keeps a scoped history, and supports separate media, saved
app, and settings actions with recovery after interrupted settings promotion.
Primary also supports an optional scheduled backup while authorised. Different
spaces cannot preview or restore each other's archives.

| Requirement | Build 106 implementation or existing coverage | Evidence still required |
| --- | --- | --- |
| Versioned reader and migration | Reader 4 adds the workspace appearance, eligible private utility records and the optional Primary launcher section under a new manifest schema. Readers 1–3 remain recognised using their original schema and limits. Readers that lack the new section reject it before restoring. | Run legacy fixtures and authenticated malformed schema tests. |
| Fold, Home and widgets | The portable Primary section snapshots configured cover and inner Home layouts, folders, theme and seasonal settings. Widget provider, display, page and cell placement are included as reconfiguration information. Widget IDs and provider configuration remain on the originating Android installation. | Rehearse replacement-device restore, separate layouts, rebind third-party widgets and Android permissions on the Fold. |
| Independent workspaces | Modern Workspace, Legacy Home and modern colour mode are stored in the encrypted settings of the archive's original space. | Verify both owners, populated legacy preferences and wrong-owner rejection. Restoring media as new copies requires choosing the private favourite again. |
| Review and selective restore | Restore preview reports available launcher data and its widget placements. Nova Home layouts are an explicit restore action independent of vault media, saved app definitions and workspace settings. | Validate interruption, wrong credentials, corrupted archives and retries across all sections. The combined restore applies included sections in order and adds media last. If interrupted, review individual section history before resuming. Finer record-level selection remains open. |
| Destinations, schedule and verification | Existing Android document picker, verified history, storage overview, and optional Primary schedule are retained. Updates & About offers the existing encrypted backup flow before downloading an update when Primary is unlocked. | Verify SAF restore on another device and recovery key use. Review retention and storage management for multiple archive files. |
| Coverage and exclusions | The vault media, collections, audited Notes, Tasks, Calendar and eligible Clipboard records, portable layouts and preferences are covered. Outbound archives exclude snippets marked sensitive. UI describes widget rebinds and permission reconfiguration. No credentials, browser sessions or cross-space discovery are exported. | Additional launcher modes, third-party data, files outside the archive, and specialised utility/store coverage require further audit. Evidence Locker recovery requires a separate lineage-preserving adapter. |

The essential flow is **authenticated settings → Nova Backup → Create
backup**, select the destination and retain the separate recovery passphrase.
A verified archive can be previewed in its matching authenticated space.
The populated backup-and-restore rehearsal remains pending and needs its
own acceptance evidence. The focused replacement fixture seeds different
Fold layouts, a widget recipe, encrypted workspace appearance and media,
then checks wrong passphrase, corruption, wrong owner and safe restoration.


## Production and Test Edition delivery

Production retains the original package, key and updater approval controls.
Test Edition has an independent package, signer and UID, an explicit
test-only launcher preview and the same encrypted archive reader and
restore implementation. It omits device-wide integration permissions and
services. Its APK is retained in a separate development workflow.

See [installation and restoration instructions](BUILD106_TEST_EDITION.md).
Verify the effective APK manifest, test signer, APK hash, side-by-side
installation, a populated cross-edition restore and production state after
the rehearsal. The final owner acceptance and production publication are
separate release steps.


### Development evidence for the workspace and delivery checkpoint

[Source b476a381 and its focused Android run](https://github.com/traynor1987/Private-gallery-/actions/runs/49905583864)
passed release lint and unsigned assembly. The Android run reported 80 of
82 cases passing. Both the protected favourite photo route and the encrypted
reference/appearance regression passed in that run. The failures occurred
while capturing the Classic cover Lock Screen Studio and Desktop reorder
frames. The later fixture changes re-scroll to the clock after a theme
change and capture the Desktop workspace directly. Exact-source retesting
is required.

The owner checkpoint contains 64 original emulator images from that run,
including explicit Classic and Premium captures of the redesigned surfaces.
It carries its source and failure labels. The remaining nested screens,
protected workspace captures, physical Fold checks and the latest backup
and installation journeys still need evidence.

### Signed Build 106 Test Edition receipt

[Developer run 49915836660](https://github.com/traynor1987/Private-gallery-/actions/runs/49915836660)
built and independently test-signed the APK from
`9374275e31d03a5913148f0c07a707997761c5fe`. The signed output reports
package `uk.co.traynor.privategallery.testedition`, version code 106,
label NovaOS Test Edition and one test signer. The effective manifest
verified private provider authorities and excluded Android Home and
device-wide capture roles. The build produced no production release.

- [Signed Test Edition APK and receipts](https://github.com/traynor1987/Private-gallery-/actions/runs/49915836660/artifacts/17054397484)
- APK SHA-256 `79cf285dee7d04dd5f5fb630b8e206a50ea8e31627fdab6ba61e36d058978046`
- Test certificate SHA-256 `940b96ccee107611bf6993aa6943312da169cf96f331adb61efefa7cbe0671fc`

The downloaded APK matched its CI SHA-256 receipt. A populated
cross-edition restore and coexistence check on the owner's Fold remain
open. See the [Test Edition guide](BUILD106_TEST_EDITION.md) for the
rehearsal steps and Build 105 archive coverage.

### Follow-up Android regressions

The [16c9cdc5 focused run](https://github.com/traynor1987/Private-gallery-/actions/runs/49913195917)
passed the release lint and unsigned assembly job. Its Android job passed 82
of 84 cases, including the Classic Lock Screen Studio and Desktop evidence
fixes. It retained 65 emulator captures. The two failures were an invalid
one-app folder in the synthetic replacement archive and scroll overflow on
the compact cover Driving dashboard. Build 106 physical acceptance remains
open.

The [replacement archive regression](https://github.com/traynor1987/Private-gallery-/actions/runs/49914800974)
now verifies that a valid two-app folder persisted on the source before
exporting. The [compact Driving follow-up](https://github.com/traynor1987/Private-gallery-/actions/runs/49920274126)
places the parked-only GPS permission action in the speed card on compact
portrait displays. The Driving follow-up requires its own completed
results. It is later than the delivered Test Edition APK and does not
change the portable archive reader or restore implementation.

[Run 49914800974](https://github.com/traynor1987/Private-gallery-/actions/runs/49914800974)
passed all 84 focused Android cases, early lint, focused JVM tests, release
lint and unsigned assembly at source
`3466768d848b02f37dd5f78118a5ad70a5f991b2`. The replacement fixture used
different source and destination encryption keys and restored populated
media, separate cover and inner layouts, a two-app folder and encrypted
workspace appearance. It rejected the wrong recovery key, a corrupted
archive and a foreign space. It previewed the widget recipe without
copying its Android widget host binding. The release-preview and Android
receipts are retained in the run.

The tested source and the delivered APK source `9374275e` differ only in
the Test Edition CI workflow and verifier. This is an emulator
replacement-storage rehearsal. The installed Build 105 to Test Edition
rehearsal and coexistence check on the owner’s Fold are still pending.

### Notification Centre and Control Centre

The dedicated Notification Centre and the refined lower Control Centre passed 10 Android 17 and 24 JVM checks. The emulator run covered compact and expanded layouts. The owner’s physical checks remain open. See the [scope and verification receipts](BUILD106_NOTIFICATION_CENTRE.md).

## Recovered integrated source and Workstream I follow-up

The signed [Test Edition run](https://github.com/traynor1987/Private-gallery-/actions/runs/50012966964) used
`247ccd03aef54dcd50d241e6e525506401ef1008`, the same tree as integrated Android source
`f6119d535e8579d4590d41468e83365d1cbc0db4`. The [integrated focused run](https://github.com/traynor1987/Private-gallery-/actions/runs/49982139571)
passed 84 Android cases, 185 JVM cases, debug lint, release lint and unsigned assembly.
The signed Android journey passed the recovery key, workspace and populated restore.
The signed app uses the separate Test Edition package and does not replace the production app.

Build 105's passing certification placed the four Android SMS role cases in an ordered
fixture with an exact hand-back receipt. The Build 106 development planner had put
those cases into broad batches. The dedicated fixture, transcript verification and
aggregate receipt integration are restored from the certified Build 105 implementation.
The [actual Build 105 plan](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/artifacts/16836791980)
and [SMS role shard receipt](https://github.com/traynor1987/Private-gallery-/actions/runs/49445522375/artifacts/16841566810)
were checked against the final aggregate. The replay preserved all 33 work items,
five isolated fixtures, 1,416 Android cases and 901 JVM cases. Using the same measured
weights on the certified assignment and the optimised assignment, the estimated
longest shard fell from 26m 50s to 22m 04s and the spread from 10m 19s to 1m 59s.
This comparison supersedes the earlier four-fixture replay above.
Hosted Build 106 certification still awaits focused owner acceptance.

## Owner review follow-up and in-app updater admission

Focused owner acceptance is pending. The 38-page report contained three blank
fixture frames. The later passing 4434c8f archive rendered Storage Intelligence
on the inner display and Discover What's New on the cover. Sanctuary countdown
still needed a fresh capture. A dedicated emulator review now rejects blank
frames and encrypts synthetic protected workspace and centre images for owner review.

The candidate scope includes Desktop cell placement per workspace and display,
visual Themes Studio presets, the trusted-history representative selection fix,
Calendar and Tasks date pickers and an authenticated Share Hub destination for
sensitive Clipboard snippets. It still needs hosted verification and the device
and production work in the preceding crosswalk. Launcher and native integrations
require the production configuration and applicable Android permissions.
No inference from a contact's display name can establish duplicate identity.

Build 106 follows the established in-app updater process. The separate RC1
delivery proposal is withdrawn. Build 105 remains the live updater baseline.
Preserve the earlier source-bound screenshots, signed Test Edition receipts
and verification when they apply. No further Test Edition or manual APK
delivery is requested. The owner gates are focused acceptance, exact-source
eight-shard certification and combined unsigned verification, independent
review, protected original-key populated 105 to 106 rehearsal, and explicit
final production approval before release through the updater. The 50-device
review remains part of the evidence ledger. Record device-only checks that
require access to the original-key build and their availability through the
normal updater.

Permissions & Access links Launcher Settings, NovaOS Systems and Privacy
Dashboard to actual Android controls and existing Health Connect settings.
Nova Home App Lock adds per-package, per-profile screen-lock or fingerprint
confirmation to launcher icons, shortcuts and Desktop launch paths.
It requires authentication to change the rules and retains no unlock session.
Android Recents, notification launches and other apps' launches are outside a
third-party launcher's enforcement. Physical Fold verification remains open.
The shared permission policy and scoped grants, revocation and history require
the cross-feature changes tracked in [Build 107 Permissions & Access](BUILD107_PERMISSIONS_ACCESS.md).
The production SMS/MMS work remains in Build 106. The pilot now checks
protected receiver and service registration and its private transport
provider before asking Android for the role. Production role eligibility and
carrier acceptance remain open.

The 13m 47s lint and assembly run restored dependency files and executed all
53 Gradle tasks. The runner image version matched the earlier 9m 21s run.
The Kotlin log interval grew from 2m 43s to 4m 18s. The interval from lint
analysis to its report grew from 5m 08s to 7m 44s. These are log intervals with
overlapping tasks. A second dependency-cache hit on `2e8643db` took 11m 39s,
with the same cache key and all 53 tasks executed. The variation rules out a
missing dependency cache as a complete explanation. The developer workflow now preserves Gradle task profiles
and CPU, memory and image metadata on the same required lint and assembly run.
The 32.6% checkpoint observation and existing tight verification and reuse
rules remain recorded. The long-term target is a 50% reduction in total release
time with all mandatory checks retained.

### Utility navigation and verification continuation

[Build 106 source 4f6bec17](https://github.com/traynor1987/Private-gallery-/actions/runs/50047401469)
passed 89 focused Android cases, 194 JVM tests, debug lint, release lint and
unsigned developer assembly. The four additional SMS-role fixture transcripts
cover request, chooser, role ownership and hand-back on the Android emulator.
This evidence does not establish production eligibility, direct-boot delivery
or carrier MMS acknowledgment.

The same run retained its first actual Gradle task profile. Measured total
build time was 11m 05.55s on four CPUs. Lint analysis took 6m 44.56s and Kotlin
compilation took 3m 43.05s. Lint reporting took 1.158s. The aggregate
assembleRelease task performed no work itself; its dependencies did the
assembly. Task times overlap. Preserve the profile and distinguish task
attribution from regression causality.

The private workspace now retains one eligible core-app route and basic
navigation state while the captured Space authority remains valid. Leaving
a linked record can return to private search and the list position for the
parent workspace or core app. Internal Recents records app routes within
the originating authenticated workspace. Calendar and Tasks protect edits
consisting only of reminder or other settings before exiting the editor.
Cancelling a standalone utility credential request closes that entry.
Private titles, excerpts, drafts and credentials stay out of Android saved
instance state. Physical Fold Recents, rotation and background-lock checks
remain open. Focused Android coverage exercises reminder-only changes and
foreground Calendar return with live and retired workspace authority.

## Build 107 Wave E carry-forward

Owner intake on 17 December 2026. Schedule Private Camera 2.0 and the separate Hidden Space Safety Camera for Build 107 Wave E. Both extend the encrypted media work. Record them here while Build 106 continues through its existing security corrections and certification process. Camera implementation and physical acceptance are pending.

### Private Camera 2.0

- Refresh the existing Private Camera in Primary Space and Hidden Space using Samsung Camera as a usability reference and NovaOS’s own visual design. Use an immersive preview, swipeable Photo and Video modes, a large circular shutter and compact camera controls. Keep existing capture and settings functionality.
- Show flash, timer, aspect ratio, front and rear camera switching, supported modes and genuine optical or digital zoom only when the active camera and mode support them. Provide tap-to-focus and exposure adjustment where supported.
- Place a private gallery thumbnail inside the authenticated camera session. Save directly to the encrypted gallery belonging to that session. Lay out the preview and controls for both the cover and inner Fold displays.

### Hidden Space Safety Camera and emergency exit

- Add a separate Safety Camera card available exclusively within authenticated Hidden Space. Provide a minimal dark capture screen with adjustable brightness, a compact preview, clear recording status, large photo and video controls, and minimal motion.
- Provide an optional owner-configured calculator combination. The calculator behaves as a fully functional calculator. The combination initiates the existing Hidden Space PIN challenge and opens Safety Camera only after successful authentication. Keep the camera and microphone inactive on the calculator and all exit destinations.
- Provide an optional three-finger Panic Exit gesture. Immediately shield the capture screen and end interactive access to Hidden Space. Stop capture, finalise the recording safely, secure the result in encrypted Hidden storage, complete the session lock, then hand off to the owner’s selected destination.
- Store the selected destination and any website URL inside authenticated Hidden Space settings. Supported destinations are Nova Home, a fully functional Nova Calculator, a genuine owner-selected website and the Android lock screen. The calculator and website use their ordinary interactive functionality independently of the camera.
- Preserve original capture timestamps and evidence integrity. Verify encrypted storage before releasing recoverable capture data. Recover interrupted recordings where the container permits, with recovery accessible only from authenticated Hidden Space.
- Keep Android camera and microphone permissions and indicators visible as required by Android. Keep private capture evidence out of Device Gallery, notifications, system search and Recents previews. Keep the normal Private Camera available separately in both spaces.

### Wave E acceptance

| Area | Verify on both Fold displays |
| --- | --- |
| Private Camera | Confirm mode and capability accuracy, focus, exposure, zoom, switching, permissions, thumbnail protection and encrypted photo and video capture in each space. |
| Safety Camera entry | Verify the Hidden-only card and calculator combination, an ordinary calculator session with camera and microphone inactive, failed/cancelled PIN attempts and successful authenticated capture. |
| Emergency exit | While recording, verify the optional gesture with its setting enabled and disabled. Verify the lock transition, finalisation, encrypted storage and each configured destination. Check that the calculator and website work normally and that returning to Hidden Space requires authentication. |
| Interrupted recording and privacy | Interrupt a recording, verify recoverable media and original timestamps, inspect decrypted integrity within the authenticated space and verify isolation from Primary, Device Gallery, notifications, system search and Recents. |


## Fold, briefing, portable recovery and carrier follow-up

| Requirement | Integrated source | Remaining evidence or implementation |
| --- | --- | --- |
| Fold layout setup | Launcher Settings offers an explicitly confirmed cover copy, blank Home or rearrangement for the inner grid. Cover edits and Android widget bindings are independent. Existing inner widget bindings block replacement until the owner edits that layout. | Verify cover and inner on the physical Fold and verify grid and widget behaviour across unfolding and rotation. |
| Widget Centre and Design 2.0 | Widget Centre offers space-scoped search, page selection, supported sizes and adding directly to a compatible stack. Widget Centre and Fold setup use the shared Premium styling. | Universal design review and corrected protected screenshots are still open. Samsung and YouTube Music widget binding and rendering require Fold evidence. |
| Daily briefing | Authenticated Primary briefing reads the Health & Mind goal locally. A separate town search and selection enables current Open-Meteo model weather for the private session. This path shares neither device GPS nor private briefing content. | Verify the live weather flow and check cover and inner presentation. |
| Driving | A parked confirmation permits session-only Overpass queries of rounded map areas. The limit estimate uses fresh GPS, road geometry, heading and ambiguity checks. Unknown and changing limits stay distinct from GPS speed. | Verify physical road transitions and vendor network service. Speed Buddy's published app exposes a launcher activity, so importing its offline pack and owner corrections requires an explicit compatible interface. |
| Portable Desktop settings | Reader 5 adds a Primary-only Desktop section with preview, separate confirmed restore and verified read-back. Readers 1–4 remain supported. No Android account, widget binding, credentials or policy authority enters the section. | Run the reader 5 replacement-device fixture and verify restore on the Fold. Audit remaining portable settings and third-party exclusions. |
| Evidence Locker recovery | An authenticated encrypted Evidence archive can be copied and its destination verified byte-for-byte. The recovery copy preserves the source archive's original lineage. | A live catalogue restore with lineage-preserving reconciliation remains open. Verify the encrypted recovery copy fixture and Android document provider handoff. |
| Discover roadmap | The versioned roadmap resource is bound to the matching app build and packaged under the normal APK signature. Its schema rejects an incompatible build and unknown content fields. | Verify the resource inside the authorised original-key delivery when signing is approved. A separately published signed roadmap feed would require its own approved trust source. |
| Native SMS/MMS | Reviewed immediate MMS receives a durable carrier dispatch and result state after exact Android Inbox publication. In-flight retries can reconcile an already-encrypted download without fetching the carrier again. | Production role registration remains gated. Verify Fold and both carriers, including reboot before first unlock, hand-back, carrier routing, deferred transactions and RCS continuity. |

Earlier passing evidence remains archived for its source. The focused run on `c089e1f2` reached all 91 Android regressions and its release preview passed. The single failing Calendar assertion checked the surface before asynchronous lease retirement completed. The test now waits for the retired surface to disappear. The updated source and every new fixture need their own results. Certification, the protected original-key rehearsal and updater publication remain owner-controlled.


### Recovered capture and live service evidence

- Storage Intelligence and Discover have nonblank fixture images in [run 50019647206](https://github.com/traynor1987/Private-gallery-/actions/runs/50019647206/artifacts/17100508604). The baseline Sanctuary image was blank. The isolated [countdown recapture](https://github.com/traynor1987/Private-gallery-/actions/runs/50034880917/artifacts/17107291113) verified the on-screen timer and produced a nonblank image after the fixture stopped clipping the card.
- The [protected synthetic interface archive](https://github.com/traynor1987/Private-gallery-/actions/runs/50032323149/artifacts/17106970510) is encrypted to the existing owner certificate. That run had one failed Sanctuary capture. The isolated countdown result is preserved independently.
- Open-Meteo returned current conditions and town search data during a developer test with a public example location. The configured European Overpass provider returned a complete, timestamped extract for the same public example. Android connectivity, matched speed estimates and Samsung layout behaviour still require device evidence.
- Unsigned release lint and assembly passed in 10m 48s at `f72cb8f1` in [run 50090779357](https://github.com/traynor1987/Private-gallery-/actions/runs/50090779357). The earlier 32.6% measurement is retained as a historical comparison. Timing after the remaining source changes is separate.

### Android completion follow-up from `bc8fd8ea`

The exact `bc8fd8ea` baseline passed [93 focused Android regressions and 211 JVM tests](https://github.com/traynor1987/Private-gallery-/actions/runs/50096633039/artifacts/17139464186). Its [unsigned release lint and assembly receipt](https://github.com/traynor1987/Private-gallery-/actions/runs/50096633039/artifacts/17138232676) measured 10m 38.07s, with overlapping 3m 37.63s Kotlin compilation and 6m 27.60s lint analysis. The earlier observed 32.6% improvement, optimized security shard allocation, early lint, failed-stage recovery and exact-source evidence rules remain applicable. The 50 passing Nova Brain service tests and seven independent Cloudflare Worker tests cover service code. They do not establish live production deployment.

| Requirement | Follow-up Android source | Remaining verification |
| --- | --- | --- |
| Production SMS role | Original production package declares Android's guarded role components. They stay disabled until authenticated owner consent opens the Android role chooser. Inbound writes and outgoing access check the live role and default package. Incoming reminders have no sender or message body and respect Sanctuary. | Exact release build and physical Vodafone and EE delivery, multipart SMS, role admission, reboot before first unlock and hand-back. Android handles pre-unlock carrier buffering. RCS remains with the carrier and its supported app. |
| Deferred MMS | Explicitly reviewed retrieval uses M-Acknowledge.ind after verified Android Inbox publication, using the retrieval token even if the notice used the same token. Unknown tokens do not produce a response. SIM, exact source notice and durable single-flight response state still gate transport. Android selects the SIM’s configured MMSC or the exact verified WAP location if the carrier requires it. No automatic download or paid send. | Physical tests across both carriers for same and different transaction IDs, receipt status, resume and duplicate handling. |
| Speed Buddy | The parked driving-source control can request fresh estimates locally from the original-key Speed Buddy companion. The connection requires matching signing certificates in both directions. It exports the limit and timestamp only. A stale or unavailable limit can fall back to the separately approved map lookup. [Companion development source](https://github.com/traynor1987/Speedbuddy/commit/f42e7d61e034b0c0fb88b002043226bd23a8ec55) | The companion build and database checks passed. Development-branch signing was suppressed. A compatible companion release requires its own authorization, followed by a physical paired driving check. The currently installed companion may not expose the endpoint. |
| Evidence Locker | Explicit same-vault recovery from a fully authenticated archive restores absent originals by their source UUID, reconciles existing originals by authenticated digest, retains historical fingerprints, records the recovery in the encrypted audit and rejects conflicts. | Both-vault runtime recovery fixture, real SAF document provider, an interrupted retry and owner evidence review. Portable archive selection still governs which records are present. |
| Design 2.0 | Shared Premium surfaces added to the protected archive review, Android message history and Launcher page/recovery settings. | Exact-source interface regression results, followed by protected visual checks on the cover and inner display. |
| Production AI | Existing separate Nova Brain and OpenAI integration paths and service test evidence remain. | Owner's authorized VPS repair and independent Worker deployment, followed by endpoint and in-app consent, multi-turn, excerpt and suggested-reply checks for both providers. |

Build 105 remains the updater baseline. Eight-shard certification follows focused owner acceptance. The original-key populated upgrade rehearsal and production merge, signing and publication use their existing protected controls.
