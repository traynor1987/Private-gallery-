# F05 — visible Camera stop-and-lock boundary

Base product: `5969120d851281e03c522ec1a456251678440cae`.

The ordinary, visibly previewed Camera gets an explicit **Stop and lock**
action. It is available regardless of recording or finalisation state,
and only when a real lock authority is provided. It is not a capture action,
does not use the alternate camera modes, and does not add permissions or
change Android privacy indicators. The existing full MainActivity lock
callback closes the camera, invalidates access, stops input and recording,
and revokes authenticated access. It does not navigate via normal camera exit.

The existing controller retains responsibility for CameraX finalisation and
capture-journal verification with the capture-only key. If import into the
authenticated vault cannot finish, retained bytes are handled by the existing
recovery flow. The action locks immediately and does not wait for, predict,
or claim a completed encrypted save. Controller completion revision is not
a save receipt. The visible prompt explicitly warns pending capture may
need recovery after unlocking.

This is the safe stop-and-lock affordance, not a claim that every pending
capture can be saved before lock. Actual finalisation, verification,
retention on failure, neutral lock routing and no hardware persistence must
still be qualified on a physical test device. Do not delay lock or bypass
re-authentication to satisfy a save-before-lock interpretation.

Verification:
- Existing host CapturePolicyChecks: 13 passed.
- Existing host CameraFocusPolicyChecks: 16 passed.
- New synthetic Compose test checks absent control without visible mode or
  callback, single callback invocation, and honest recovery warning.
  The new test is not executed here (Android/Kotlin toolchain unavailable).
- No device/camera activation, Test Edition dispatch, production signing,
  publication, workflow change, or owner private media.
