# E11 Sanctuary manual exit independent evidence continuity

Exact integrated source: `2ca764e2eb9ca3fb753d0710ddc171986f3008d0`.

Original requirement ledger E11 (normative source 7e9e8b6e909d9e08b6cc27f5460059042175f87d) requests Primary Vault PIN + exact confirmation phrase + five-second hold, interruption safety, emergency Phone availability, expiry and normal-app restoration.

Independent evidence readback: [run 50543492397](https://github.com/traynor1987/Private-gallery-/actions/runs/50543492397), job 155956388434, completed success. The reviewed diagnostic script at e9a2caf79860d0ef196110da738ef3c999d3b3ba admits source 1dce15f1d78e32a1ba76e09406984bcdd4fd6a0d, requires exactly one named Hidden Prototype test, and the job log verifies exactly one executed `LauncherSanctuaryControls70Test#coverEarlyExitDropsPinPhraseAndHoldOnPauseAndKeepsPhoneAvailable`, without failure. It exercises wrong PIN, short hold, correct PIN and full hold, Activity pause/resume clearing all steps, emergency Phone from confirmation, and no unintended session end. It is one historical emulator result, not an exact integrated rerun or physical acceptance.

The four reviewed files SanctuaryChallenges.kt, SanctuaryChallengeRules.kt, LauncherSanctuary.kt and LauncherSanctuaryControls70Test.kt have byte-identical blobs between the admitted historical source and this exact integrated candidate. SanctuaryHome.kt differs only in the added later Guardian navigation for no active session; manual attempt reset, final proof and emergency Phone handling remain unchanged. SanctuaryState.kt differs in Guardian-reviewed bounded start, not its end/expiry/finish behavior. Current additional authored tests cover legacy false PIN/hold settings, final confirmation, exact live attempt and session, expiry while dialog open, distinct expired vs ended history, stale confirmation against a replacement session, and Android emergency Phone exemption. This review does not claim those tests ran on this exact SHA; final eight-shard and physical Fold acceptance remain necessary.

No concrete E11 feature regression was identified in this source. Existing authenticated Android-device-credential recovery is separate from ordinary manual exit and remains available; it was not weakened, removed or expanded. No new exit or enforcement code was introduced.

## V9 readback and remaining acceptance (2026-12-20)

Exact V9 source `3693d0b94a002b00ea74d37ad9fcff9451b72470` (tree `7e806808f208126cee0835c4b6ba39b9d7234338`): GitHub recursive tree comparison confirms the following 13 files have identical blob hashes to the 2ca764e2 review source, including all four original manual-exit files. The prior one-fixture result was independently re-read from job 155956388434: one test started and finished, build successful, APK checks successful, exact one executed Hidden Prototype Sanctuary fixture verified. V9's model-free compilation run 50769999203/job 156670064132 reports successful ordinary debug/instrumentation compilation and retained foundation JVM tests. Neither is a V9 Sanctuary device rerun.

- `SanctuaryLauncherPolicy70Test.kt`: `3cb4160999cfe16f2e382a8e1953a6aa26d32338`
- `LauncherSanctuaryControls70Test.kt`: `8b253d63185f8c059e60ca5e80a00ef04d62fa13`
- `SanctuaryDnd.kt`: `c3e62641133b36131a4fe3f39351c9f6e9861ee1`
- `SanctuaryGuardian.kt`: `8776dcd2241abadaf60f84e3cbb147ddd0f296dd`
- `SanctuaryGuardianService.kt`: `57a6f8615921121424340e5dad4842f351cb61f3`
- `SanctuaryLauncherPolicy.kt`: `d2d4778e097801216437ade4d2a9bfc87b5b7081`
- `SanctuaryState.kt`: `97750e1d73e0a79d3e581ea9e340b8ba8749316f`
- `SanctuaryChallengeRules.kt`: `fc53140624d0a7c1a3cae58e4fe4bf4fa8aef8f6`
- `SanctuaryChallenges.kt`: `1900189130626b2e7638d55807cd2c4b73fd2593`
- `SanctuaryHome.kt`: `935304ff80cca85bfa5c5fa492f5d65e67146376`
- `LauncherSanctuary.kt`: `15a3c722cbbee2aabbab77273ddee449ee729258`
- `SanctuaryDndTest.kt`: `1875343dc9dfba55584b1ff9d4af43f81207a1c7`
- `SanctuaryStoreTest.kt`: `1be5627733ed811fac0b46349270cbac7a3ecef1`

No production exit change is warranted by these results. The additional JVM regression exercises expiry while durable history storage is unavailable, visible active state becoming null (the launcher/Guardian policy consults refresh), restart while writes fail, refusal to discard uncommitted expiry by starting another session, exactly one expired history entry after write recovery, and refusal of the stale confirmation against a replacement. It is authored, not yet executed on this successor. Existing code keeps the exact phrase, Primary credential, full five-second hold, current attempt/session/lifecycle gate, and the explicit final confirmation. Android device-credential recovery remains distinct and does not expand ordinary exit. Guardian process or DND cleanup may be delayed by Android restrictions, and no overlay can guarantee real device enforcement without physical evidence.

### Focused next-run and Fold acceptance

Perform on a disposable admitted test package while preserving the production package and data. The restoration-only Test Edition cannot qualify these role/enforcement journeys. No real owner data, emergency calls, or new app/role grants in generic synthetic CI. Record candidate/tree/APK SHA, package, API, One UI, display posture and each outcome; failed or untested cases remain open.

- JVM: `SanctuaryChallengeRulesTest`, `SanctuaryStoreTest` (including expiry write failure), `SanctuaryDndTest`, `SanctuaryHomeTransitionTest`, `SanctuaryForegroundPolicyTest`, `SanctuaryPauseAuthorizationTest`.
- Targeted Android: `LauncherSanctuaryControls70Test#coverEarlyExitRequiresConfiguredHoldAndFinalConfirmation`, `#coverEarlyExitDropsPinPhraseAndHoldOnPauseAndKeepsPhoneAvailable`, `#innerExpiryRetiresAnOpenManualExitWithoutReportingEarlyEnd`, `SanctuaryLauncherPolicy70Test#androidSettingsAndPhoneStayExemptDuringProtection`, `#deviceCredentialAuthorisesOnlyTheWorkspacePause`, `#persistentShieldBlocksExternalAppAndClearsOnNovaLauncherHome`; include original `SanctuaryUiTest#startsPanicSessionAndRequiresTypedConfirmationToEnd` and restoration/Guardian fixtures in their correct shard.
- Physical cover and inner: wrong/valid Primary PIN, exact phrase, short/released hold, full hold and separate final confirmation; dismiss and verify deadline unchanged. Fold/unfold, background/Recents, lock, incoming interruption, and Phone access from review and confirmation must retire uncommitted steps. Re-enter and require all steps. Test only opening the dialer/emergency UI, never placing an emergency call.
- Capture remaining time before and after background, reboot and wall-time change, compare original deadline and truthful Guardian service availability. Let the short disposable session expire during an open confirmation: no manual-ended event, no stale confirmation able to end a replacement, normal launcher/app access restored. Let an independently started session expire while an approved app remains foreground and while Guardian has redirected a blocked app to Home; never unexpectedly reopen the blocked app. Test grant revocation / force-stop and record Android cleanup limitations, including DND ownership release without modifying owner rules.
- Verify existing Android Settings, Phone, and lock-screen emergency routes remain usable throughout. End/expire the disposable session and confirm unrelated Android apps, retained tabs/sessions and the original DND settings remain intact. No claim of real Fold restoration until owner-owned result evidence.
