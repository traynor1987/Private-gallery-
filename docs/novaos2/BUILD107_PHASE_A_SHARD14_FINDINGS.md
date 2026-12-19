## Shard 14: failure on real Android device-credential acceptance (unresolved)

- Benchmark 50514740598 attempt 1, job 155867269557, diagnostic head
  4feff89101d94aca031202fdd900a8f5bbad8d36; pinned historical source
  1f9d67a69c69d468a8b7a75c2c384749bcd08113.
- Toolchain verification and fixture setup/cleanup succeeded. First 63-case
  broad batch passed; second 65-case broad batch returned exactly 1 failure.
  Console 2026-12-19T17:27:58.9139617Z:
  `uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy70Test.deviceCredentialAuthorisesOnlyTheWorkspacePause`.
  `java.lang.IllegalStateException: device credential paused Android app protection`
  at await line 279, invoked by test line 149, withSession line 239.
  Gradle reported 1 failure at 17:29:59.0154927Z and script exit 1.
- Historical shard 7 attempt 1 batch 3 ran the byte-identical 65-case class
  selection with the same pinned APKs. The test's JUnit XML recorded PASS in
  10.679 seconds. Within-class order was identical: credential test first,
  followed by panic, approvals, Android settings/phone, persistent shield.
  The immediately preceding test was WhatsUpSmsComposerTest's explicit
  phone handoff in both runs.
- The preceding batch differs: benchmark shard14 batch1 63 Home2, Mind,
  SpacePreferences, Wallpaper, AdaptiveVideo cases; historic shard7 batch2
  61 private workspace, backup and lifecycle cases. Reviewed preceding Home2,
  MindForegroundLifecycle, SpacePreferences, WallpaperStore, WallpaperUi
  and AdaptiveVideoPlayback sources. No direct system lock/PIN-setting write
  found; test-level IME/back actions are not proof of causal contamination.
  broad_batches resets wm size/density, wakes/discards keyguard, reinstalls and
  clears app data, stock-home preflights each batch; no evidence establishes
  which system state differed during authentication.

### What the exact assertion means

Historical instrumentation source
app/src/androidTest/java/uk/co/traynor/privategallery/core/sanctuary/SanctuaryLauncherPolicy70Test.kt
requires API37 debug disposable emulator, no pre-existing secure screen lock,
sets a synthetic screen PIN; waits for isDeviceSecure; starts a fresh
Sanctuary session; presses the workspace pause control; awaits real system
BiometricPrompt focus continuously for >=1s; asserts both nonessential apps
still blocked; submits the PIN via input keyevents and ENTER; requires
launcherProtectionActive=false within 15s (the failed wait). Then it must
verify both can launch, no actual app approvals were changed, and a fresh
session is protected again; its finally clears the synthetic screen lock.

Historical product SanctuaryWorkspacePause.kt calls real Android BiometricPrompt
with DEVICE_CREDENTIAL only. Only a non-cancelled credential-authentication
success on a live Activity for the currently active session can complete the
in-process timed pause; authorization requires the actual pending request,
matching session and unexpired request. Error path cannot grant pause.

This failure means authorization was not observed during the fixed 15s window;
it does NOT establish whether input failed, prompt failed/cancelled, whether a
system callback was delivered, whether a delivered callback was rejected, or
whether state propagation was late. It is not a reason to loosen security.

### Historical positive-control markers for bounded diagnostics

Artifact novaos-security-shard-7-attempt-1.zip (historical, preserved):
app/build/full99/broad-results/batch-3/build101-security(AVD) - 17/
logcat-uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy70Test-deviceCredentialAuthorisesOnlyTheWorkspacePause.txt

Historical observed SystemUI events (wall-clock on emulator):
- 19:10:09.102 PromptSelectorInteractor authenticationState updated: 0
- 19:10:09.324 Surface Creating surface for consumer VRI[BiometricPrompt]
- 19:10:12.498 AuthContainerView pendingCallback: 7
- 19:10:12.804 WindowManager BiometricPrompt window no longer has a surface
- locksettings set/clear operations and SystemServiceRegistry stacks also
  logged in passing run, therefore not independently evidence of failure.

Do not infer an Android callback semantic from numeric value alone. The passing
instrumented assertion, not the log markers, is the positive control. In failed
run no such per-test logcat was uploaded; the job stops before the existing
retain step and aggregate properly skipped.

### Proposed diagnostic-only correction (no product or security changes)

Retain bounded *allowlisted* per-failed-case event categories/counts and numeric
callback/state codes (not raw Android logs, no user content or credentials)
from the existing Gradle failed-case diagnostics before failure propagation.
Emit the same summary only on failed batch to the CI log, separately
distinguished from successful receipts, preserving nonzero status. No changed
selection, PIN submission, timeout, test assertion, permission, application,
instrumentation APK, fixture security, workflow trigger or aggregate gate.

A hosted fix is not yet justified; exact historical failure reproduction would
require separately approved diagnostic admission. No CI rerun or new release
action performed. 
