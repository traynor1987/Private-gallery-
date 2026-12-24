# Build 107 B01 — Home-return artwork and responsiveness investigation

Status: SOURCE-DIAGNOSED / RED fixture prepared, not run. This branch is not an integrated product candidate or a verified fix.

## Fixed baseline and evidence

Released Build 106 commit `c043f704f42d86ba4993eef914b2c333ad1533ac`. Owner reported circa three seconds when returning to Home and displayed a screenshot with normal artwork already present. This establishes a perceived delay, not what occupies those seconds. Do not conflate imagery, catalogue readiness, and tap-to-launch latency. No physical Fold trace, frame timestamp, or reproduced delay is in the repository evidence.

- `NovaLauncherActivity.kt` unmodified blob `b000ea786ab509508170a37e34fc414ad6937412`: 427–440 increments `homeGeneration` only for explicit Android Home-intent reset; 442–461 starts a catalogue refresh and installs package/profile callbacks; 277–294 starts another catalogue refresh on STARTED/session/policy emissions. On resume, 463–475 refreshes workspace/protection and refreshes catalogue if the role changed or there are no apps. At 629–674 catalogue job replacement cancels prior work and performs discovery, policy and shortcut lookup on IO, then replaces results; no rawApps clearing while pending. If Sanctuary active, 485–501 deliberately clears old policy results and gates private/blocked surfaces. The two start paths may overlap, but removing them without device evidence risks stale profile changes and fail-open behavior.
- `NovaLauncherScreen.kt` released blob `3d95253131917cd82a19a6ea38a32f28cefff4f9`, 599–639: Home subtree is keyed by display and homeGeneration. Returning via explicit Home can remount it; Back from app via Recents may instead preserve composition. Do not reset or retain private subtrees differently.
- `LauncherAppDirectory.kt` released blob `021033c4f2ff300a24c4890f6c0b1d4544fef6e7`: personal-app revision comes from queried package lastUpdateTime; secondary profiles use profile-specific identity and source revision, cannot expose the Android private profile. At 222–243 artwork cache is process-local LRU(96) indexed by exact component/revision/density. At 307–311 every remount starts `produceState(null)` and requires Dispatchers.IO to retrieve even a cached icon. This is a source-proven unnecessary asynchronous first composition on exact cache hits; the visible fallback branch has a letter and the correct profile badge. It is NOT evidence of a three-second delay by itself.
- `NovaLauncherActivity.kt:728–780` first resolves target in current catalogue then independently rechecks Sanctuary and App Lock before launch (796–828 confirms auth/lifecycle before proceeding). Native launcher callbacks at `LauncherAppDirectory.kt:188–216` validate component/package and current profile. `SanctuaryLauncherPolicy.kt:78–84` refreshes current session/settings/essential packages before evaluating the exact target. Synchronous fresh policy and lock reads are a plausible tap-latency contributor, not measured. Never skip them or use an artwork cache hit as launch authorization.

## Test-first fixture in this branch

Only two Kotlin files touched: behavior-neutral extraction `rememberLauncherAppArtwork` in `LauncherAppDirectory.kt` (same key, initial null, Dispatchers.IO, same actual loader), plus `LauncherWarmArtworkTest` instrumentation. The loader seam keeps the coroutine suspended deliberately so a warm IO hit cannot race first-state observation. A real public personal emulator icon prewarms the existing 96-unit cache. Four methods:

1. `exactWarmPersonalArtworkStartsWithCachedBitmap` should be RED on the unchanged behavior: the actual rendering helper first supplies null, rather than the known same cached instance.
2. `changedRevisionOrDensityStartsWithoutStaleArtwork` must be green for both distinct keys.
3. `profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork` must be green for valid secondary key and synthetic in-memory invalid collisions (profile/package), with real loading held; this doesn't test asynchronous malformed inputs, which the actual catalogue never admits.
4. `zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork` must be green; revision 0 is unknown.

No Android SDK/compiler available in current scratch, no assertion executed, and no real GREEN is claimed. Baseline security/instrumentation tests untouched. If permitted later, run on disposable exact API 37 debug emulator only:

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest --no-daemon --console=plain
```

This specific fresh RED run must observe 1 expected first-composition assertion failure and 3 passing negative cases, not fixture, compilation, idle-timeout, or setup failures. Preserve XML/run and test-source hashes. Failure to identify a resolvable public personal fixture means fixture invalid, not a product RED.

## Minimal GREEN proposal after actual RED and independent review

Add memory-only point lookup inside existing LRU for positive-revision personal component, no profile metadata or '#' suffix, no built-ins, and a parsable exact component whose package matches the current admitted app. Return only existing key `Triple(component, iconRevision, densityDpi)`. Do not initiate PM, disk, network, catalogue discovery, new caches, prefetch, or profile calls in composition. Seed existing `produceState` initial image from that lookup while preserving exact async loader and state key. Do not authorize a launch by this lookup; current caller's visibility checks remain upstream. Secondary/unknown revision keys do not receive synchronous seed. Do not cache or prewarm private data or extend existing artwork lifetime.

Verify exact 4-case GREEN and run existing LauncherLibrary73UiTest/LauncherHomeLibraryPager73UiTest and profile/visibility regressions. No dropped assertions. Compare main/tag unchanged, protect frozen Build106 evidence. If the actual RED does not match, diagnose rather than implement blindly.

## Physical Fold acceptance and branch decisions

Use installed public test apps only. Collect three repetitions each on cover and inner display: process-cold Home, warm explicit Home from same external app, Recents/back return, Home from Nova settings, then fold/unfold. Compare outside Sanctuary and protected mode, with owner-controlled test app only.

Report (milliseconds, no app names/content): input-to-first Home shell, input-to-first visible full icon grid, time-to-first-tappable Home controls, tap-to-app first frame, catalogue job start/end/cancel count, and policy check duration/status. Use local Android frame timing or a consented sanitized screen recording of a synthetic fixture; no private messages, labels, or screenshots transferred. Separate cold actual LRU misses, warm hit, policy-denied tap, and no-tap; a blocked app remains a successful protection result. Record p50 and worst of repeated trials; use a fixed honest end-to-end baseline, no asserted milliseconds without measurements.

- Immediate correct warm icons but sluggish taps: focus catalogue/launch policy/AppLock path, not art. Add safe timing spans only after approved review; never bypass or defer authorization.
- Warm exact art still flashes fallback: continue artwork-state RED/GREEN and physical verification.
- Duplicate catalogue jobs dominate: trace refresh triggers/cancellation/publication before proposing coalescing. Preserve profile callbacks, settings revocation, Sanctuary fail-closed semantics, current explicit Home identity, and actual fresh discovery/launch authorization. Reproduce before changing.
- Cold misses: asynchronous load remains expected; no global eager loading.

Acceptance only when warm Home is visibly stable and promptly tappable in actual cover/inner repeated trials, with same security and exact launch identities and no route reset regressions. This branch does not change release controls, workflow, baseline APK or historical security evidence, and does not claim B01 fully closed.
