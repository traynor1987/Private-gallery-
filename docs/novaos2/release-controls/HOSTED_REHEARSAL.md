# Build 100 protected rehearsal

The rehearsal uses the original repository signer from PR #88, an owner-only
push to `release-controls/novaos-build100`, and the existing NovaOS updater.
Production signing and publication are separate stages.

The exact workflow is prepared in `hosted-rehearsal.template.yml`. Activation
requires a separately approved controls change that copies it byte-for-byte
to `.github/workflows/novaos-build100-protected.yml` on the controls ref.

## Admission

- Independently review the exact workflow and controls commit in a controls
  pull request with the protected ref as its base. Record the eligible
  non-owner reviewer's GitHub review of that commit.
- On the protected ref, the owner authorizes one rehearsal by pushing a single
  child of that reviewed commit. The only changed file is
  `.novaos-build100-rehearsal-authorization.json`. The commit message includes
  `[novaos-build100-rehearsal-authorization]`. The marker records the schema
  and stage, exact PR #117 and its ID, source and tree, exact controls commit
  and tree, the controls diff digest against `76851a178`, plus the controls PR,
  review and reviewer IDs. The workflow verifies the real push and first
  attempt, the review and current eligibility, and the existing controls
  branch protection.
- Replay the pinned, successful verification archives and check the live
  release baseline. The source stays at
  `2c4b3d89548a5c6376555816ba9c59f6a54907a4` with tree
  `33b4c35967e53cfb64d90687d2ef42fd5616c4a8`. The focused run is
  `48327149036`. The full and populated unsigned upgrade evidence comes
  from `48327149000`. Recheck the same authority, evidence and prepared
  hashes immediately before the only step that references signing credentials.

## Rehearsal

Verify the original certificate from the same repository signing credentials
used by PR #88. Sign the frozen APK and the reviewed instrumentation fixture
on the disposable GitHub runner. Install the authentic Build 99 APK, seed
synthetic encrypted state, and upgrade through the in-app updater on Android
17. Verify package identity, the installed APK and fixture hashes, Tor and OCR
packaging, backup exclusions, encrypted state, default Home retention,
restart and downgrade refusal. Upload only the successful JSON receipt.
Original-key use requires separate owner authorization after review.

## Future infrastructure

Audit and isolate repository-wide signing credential access separately.
Verify a recoverable encrypted owner backup of the original keystore and its
associated credentials by comparing its public certificate with the
published Build 99 certificate in an owner-controlled recovery check.
