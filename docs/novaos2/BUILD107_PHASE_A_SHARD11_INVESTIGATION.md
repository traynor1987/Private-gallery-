# Build 107 Phase A — shard 11 diagnostic investigation (not a pass)

Run 50514740598, attempt 1, head 4feff89101d94aca031202fdd900a8f5bbad8d36,
job 155867269376; exact historical source 1f9d67a69c69d468a8b7a75c2c384749bcd08113.
Start and removal of disposable security fixtures succeeded. The run failed in
"Run Android benchmark shard"; retain-shard and upload did not execute.

## Two different failures, not one

- 17:17:10.5391235Z: DesktopModeUiTest.coverKeyboardShortcutSelectsGamingInTheProductionShell FAILED.
  The exact assertion: `java.lang.AssertionError: Action performScrollTo() failed.`
  Reason: expected exactly one node matching Text + EditableText contains 'Pin app'
  (ignoreCase: false), but none existed. 65-case broad selection completed with
  one failure. Historical exact APK evidence: shard 3 attempt 1 batch 1 passed,
  including this case (3.735 s). This is the first batch in both allocations.
- One-case selection AiEditorProfessionalTest.bothSourcesCanBeReplacedWithoutChangingExactPromptAndResultCanBeDiscarded succeeded.
- 17:22:30.5048689Z: HiddenNativePresentation1762Test.nativeChildUsesParentThemeAndHiddenCapturePolicyWithoutCrossProcessPreferenceRead FAILED.
  `java.lang.AssertionError: Actual native 840x392 chrome at OS two-times text`.
  Stack: waitFor line 60, actualChrome line 34, case line 110. Historical shard 6
  attempt 2 batch 4 passed (13.139 s). In new shard 11 it is batch 3. Its immediate
  predecessor (AiEditorProfessionalTest individual case) is identical; older
  batches differ. The logs show no exact failed subcondition of this composite
  predicate. No security result is claimed for either case.

## Analysis and correction boundaries

DesktopModeUiTest.kt lines 87–110 initializes an empty desktop config, enters the
cover shell, sends Alt+3, waits until persisted preset == GAMING at line 105,
then queries and scrolls to 'Pin app' at line 106. The production NovaDesktopMode.kt lines 157–165
persist the config asynchronously with withContext(Dispatchers.IO) before
updating the Compose state; lines 180–203 and 264–269 derive the Pin app control
from settings and the current compact panel. Therefore the test's persistent
condition may precede UI recomposition. The missing node establishes the
failure, but no live UI tree was retained to distinguish a real rendering
failure from this plausible synchronization race. Do not change the test now
or claim the race proved. In a separately admitted future instrumentation
candidate, waiting (bounded) for the exact Pin app node to exist/appear after
the successful persistent preset assertion before performing the existing
scroll/assert would preserve the intended check; it changes the historical
instrumentation APK and thus is not valid as an exact-APK benchmark overlay.

HiddenNativePresentation1762Test.kt lines 33–54 require the exact 840x392
active-window bounds, no active IME, a visible enabled editable address of
at least 48x48 within bounds, all six specified visible clickable enabled
controls with 48x48 minimum and containment, and a visible WebView of at least
48x48 contained within bounds. Lines 57–60 suppress intermediate exceptions
and wait 30 s, then fail with the generic message. The test reached line
110 after prior density/font scale checks, authenticated VPN, default-secure
policy, controlled navigation, portrait 320x640 geometry, authenticated
capture opt-in and shell resize to 840x392. Subsequent dark/light policy and
lock revocation assertions did not execute. Do not alter sizes, controls,
assertions, timeout or capture policy. Historical logcat confirms that on
the passing run the Android configuration really changed to 840x392
dp, 160dpi and fontScale 2.0 at 20:10:39.233 on 18 December. The failed job
does not provide corresponding geometry or predicate-level logs; repeated
GPU color buffer messages also occur on successful cases and are not proof.

Both selections verified toolchain and APK hashes. Broad batches reset display
size/density, wake and clear target app and reset home, but other Android-wide
state is not explicitly reset. BrowserViewportRule restores size, density and
font scale where it changes them; no persistent un-restored state has been
established. Therefore a reset to unproven state is not a verified fix.

## Safe preparation now

Retain diagnostic failure reports using an independently reviewed,
branch-restricted mechanism separate from successful benchmark receipts
(e.g. exact allowlisted per-batch failure XML-derived case/class/assertion
identity, exit status and non-sensitive Android display configuration;
no screenshots, no raw sensitive logs, no failure acceptance and no change
to aggregate admission). Live view state is destroyed by existing test
finally blocks and Gradle uninstall, so post-test evidence cannot establish
all predicate details. If exact historical instrumented APK cannot provide
enough data, an expressly authorized isolated diagnostic build may add
predicate-specific bounded diagnostic reporting without changing any
assertion, then exercise the same tests; do not mix such results with
exact-APK benchmark evidence or certification. No GitHub reruns, changes
to historical instrumentation or product source, paid requests or signing
performed for this investigation.
