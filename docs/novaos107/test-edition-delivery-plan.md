# Build 107 Test Edition owner-delivery gate (20 December 2026)

The actual candidate has version code 107 and version name 2.6.0; the intended
separate package is `uk.co.traynor.privategallery.testedition`, version name
`2.6.0-Test-Edition`. Main Build 106 remains unchanged. This is a preparation
record, not an installable APK or permission to distribute unresolved model/native
assets.

1. Complete independent model/native redistribution review and update the canonical
   manifest with exact required notices and approval receipt. Never bypass the
   existing Gradle admission tasks. A model-free owner package still includes
   ONNX Runtime; it is not an acceptable workaround.
2. On a single exact guarded private GitHub branch, obtain immutable public model
   candidate bytes and exact approved notices in a temporary local directory.
   Run `scripts/prepare_novaos107_test_edition_assets.sh <local-input> <new-output>`;
   it calls the existing Python staging verifier and refuses pending admission
   before any model file processing or key generation.
3. Use the isolated rehearsalEdition-only portion of the established Build 106
   Test Edition procedure, with the exact approved asset path passed as
   `-PnovaPhotoModelApprovedAssets=<new-output>`, `-PnovaosTestEditionJourney=true`,
   `-PnovaosJourneyVariant=rehearsalEdition`. Only :app:assembleRehearsalEdition,
   :app:assembleRehearsalEditionAndroidTest and lintRehearsalEdition are intended.
   No production task, production credentials, stable updater or release job.
4. Sign both independent Test Edition APK and instrumentation with one separate
   ephemeral test-only key, verify APK signature and one signer, 16 KiB alignment,
   package and exact version with aapt2, and use
   `scripts/verify_novaos107_test_edition.py` for the effective manifest.
   Assert no Companion outside service, HOME role, notification capture,
   overlay/usage access, Internet or privileged production routes. Compare packaged
   model/notice and native library bytes against approved pins.
5. Run the real existing fresh workspace/PIN/recovery/portable restore journey
   and exact Test Edition lint gate using the same signed APK that would be delivered.
   Retain source SHA, test-only cert fingerprint, APK SHA and actual results. Only
   upload the exact owner installer after all these checks succeed. No production
   signing, publication or paid AI requests.
6. Owner Fold testing: Primary and Hidden archives imported separately; verify
   restored gallery/media, notes/tasks, layout, PIN/recovery and no impact on the
   daily Build 106. Outside-app overlay and actual notification-listener Guardian
   are intentionally disabled in Test Edition and must be accepted separately
   on an authorised device configuration. Test Edition keys may differ from the
   previous Test Edition; export old test data before uninstall if needed.

### Owner isolation update (20 December 2026)
Test Edition is a backup/restore workspace, not a second live NovaOS. Floating Home/outside Companion, notification capture, default Home/SMS roles, automatic Guardian Sanctuary and background reminder/briefing delivery are disabled by effective component/permission exclusion and runtime gates. Production preferences and backup formats remain unchanged; restoring opt-ins does not grant device authority in the Test Edition. Run the exact merged-manifest verifier and TestEditionIsolation107Test (both encrypted spaces, replacement key, retained settings and runtime refusal) alongside the existing first-launch journey after model admission. No package or distribution gate is waived.

After valid admission, invoke the same new post-package verifier documented in wave-e-model-packaging-gate.md against the exact signed Test Edition APK before owner delivery; retain its JSON with the actual restoration and isolation results. Production candidate must pass the same byte verification, plus existing production security certification and original-key rehearsal. No production credentials are used by this checker.

### Exact isolated journey runner (20 December 2026)
After genuine model approval and established independent Test Edition signing, run:
```sh
python3 scripts/run_novaos107_test_edition.py "$SIGNED_TEST_APK" "$MATCHING_TEST_INSTRUMENTATION" "$EXACT_ORT_AAR" "$NEW_EVIDENCE_DIR"
```
This fails closed on pending admission, verifies APK and instrumentation alignment, same separate single signer (rejects the production certificate), effective installer/target identity and packaged photo assets before any emulator action. It requires the isolated GitHub-hosted API 37 emulator, refuses if the production package is installed, runs the original first-launch and backup journey and both new exact isolation/dual-space methods on fresh disposable installs, rejects skipped or duplicate results, verifies unchanged APK bytes and retains a separate receipt. Four synthetic host contracts passed; actual signed variant installation remains pending. No production route exists in this driver.

### Preparation-only Test Edition builder
After real admission, the isolated exact-source CI workflow can invoke:
```sh
bash scripts/build_novaos107_test_edition.sh "$LOCAL_APPROVED_INPUTS" "$EXACT_ORT_AAR" "$NEW_PRIVATE_OUTPUT"
```
It fails before reading inputs or creating keys when admission is pending. It assembles only rehearsalEdition and its instrumentation, enforces the existing restricted lint gate, uses a disposable independent test key, checks the exact app/target identity, matching non-production signer, alignment and packaged model/native bytes; no signing key is retained in the private output. The private output **must not be delivered** until the exact signed journey above succeeds; the script does not publish or run production tasks. Shell syntax and pending-admission refusal verified locally; positive real assembly remains gated.

V21 (run 50620515074 job 156196873965, source 1d1163ac4520926e5ddaa96af46242850a7a40d1) passed actual restricted restoration instrumentation compilation and effective manifest. Artifact 17363604911 independently downloaded/rehashed to 52bd90a75897d5d46e5b893a4a4bd46796eef23f477f0d3e4886277f2f35623b; all nine host tests passed. No APK assembly/signing or installed restoration execution occurred.

### Single-run private preparation (20 December 2026)
Once the canonical distribution admission is genuinely approved and the exact isolated CI environment is ready, invoke:
```sh
bash scripts/prepare_novaos107_verified_test_edition.sh "$LOCAL_APPROVED_INPUTS" "$EXACT_ORT_AAR"
```
The orchestrator first verifies a clean exact checkout and pending admission refusal; then uses the reviewed Test Edition builder and isolated API 37 signed journey in the same runner, validates the complete receipt against both actual APK digests and exact source, and retains only the new private working directory upon success. Failed preparations remove their private output. It has no upload, production signing, publication or paid inference path. Pending canonical refusal, shell syntax, synthetic successful receipt and mismatched receipt cleanup passed locally. Positive tests used dummy files and a disposable mock builder/journey, not actual APKs, actual signing or distribution approval. The actual pipeline must be reviewed and run after real admission; production-to-test owner backup acceptance remains outstanding.
