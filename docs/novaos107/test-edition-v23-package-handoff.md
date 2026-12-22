# Build 107 V23 isolated Test Edition — staged package handoff

**Inactive preparation only; no workflow, signer, APK upload, or release.**
Frozen product: `45bfd6d3bd332e8a409dfa043df01da1d93296b7`, tree `26d23deb7f6bae282ef942ae458c528e7f7ebfdd`.
Use a separate reviewed, owner-activated exact-source workflow. Do not alter the
frozen candidate, normal certification branch, Build 106 or repository visibility.

## Reusable evidence and input acquisition

* V21 restricted Test Edition restoration instrumentation and effective manifest
  compilation passed: run 50620515074, job 156196873965, source
  1d1163ac4520926e5ddaa96af46242850a7a40d1, artifact 17363604911 SHA-256
  52bd90a75897d5d46e5b893a4a4bd46796eef23f477f0d3e4886277f2f35623b.
  This was not a packaged/installed Test Edition journey.
* V23 model/runtime admission is approved for the narrowly defined temporary
  standard public-repository qualification assets only.
* The already authenticated input producer run 50860394209, original job
  156980411552, metadata artifact 17473934747 and bundle artifact 17474357042
  provide the exact 33 model/tokenizer/notice files and owned two-ABI AAR.
  Reuse them only through the exact independently reviewed consumer and subject
  to the existing protected prerequisite; do not re-export models or recompile runtime.
* The successful V23 package witness wrapper
  20182c09b2002d96b7b09739808467fabe46f854 supplies
  scripts/qualification_producer_receipt.py (blob
  60520492b9e5bde1b34ac40a09e61fbd9077c644),
  scripts/qualification_input_bundle.py (blob
  072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2), and
  scripts/qualification-producer-pin.json (blob
  0222b42219ce78e48473048dc7742fef9f6cd947).
  Reuse their immutable bytes on a separately reviewed package lane; no changes to
  the input admission, artifact checks, scope gates or signing controls. Invoke
  `python3 -B scripts/qualification_producer_receipt.py "$RUNNER_TEMP/nova107-test-inputs" "$RUNNER_TEMP/nova107-test-evidence" scripts/qualification-producer-pin.json`
  with actions:read only and a short-lived token confined to that step, after
  all prerequisite/owner checks pass. Input destination must be absent;
  evidence directory must be newly created. Never upload retrieved assets anew.

## Unsigned preparation (blocked on exact lane review, not an owner installer)

The existing rehearsalEdition build type is non-debuggable, version 107 /
2.6.0-Test-Edition, application ID uk.co.traynor.privategallery.testedition,
and signingConfig=null. In the exact pinned Android/Java/Gradle runner setup,
after genuine canonical admission and authenticated producer reuse, use
only the existing rehearsalEdition variant and no signing configuration.
Use `verifyReleasePhotoModelAdmission`, `assembleRehearsalEdition`, and the
reviewed `lintRehearsalEdition` gate (capture real status and apply
`scripts/verify_novaos107_test_edition.py --lint`). Exact Gradle arguments:
```sh
--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" \
-PnovaosTestEditionJourney=true -PnovaosJourneyVariant=rehearsalEdition \
"-PnovaPhotoModelApprovedAssets=$RUNNER_TEMP/nova107-test-inputs/assets" \
"-PnovaPhotoOwnedRuntimeAar=$RUNNER_TEMP/nova107-test-inputs/onnxruntime.aar" \
-Pkotlin.incremental=false --no-daemon --console=plain --max-workers=2 \
-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" \
-Pkotlin.compiler.execution.strategy=in-process
```
Require exactly one new regular unsigned APK, bounded ZIP and no signing block
or JAR signature material (reuse the reviewed `verify_unsigned_zip` routine
from exact derivative 756f9e8affc2d1e67f101c29ab72a66916cb36e3 rather than
reimplementing). Require apksigner's explicit unsigned result, 16KiB alignment,
decoded effective manifest verified by `scripts/verify_novaos107_test_edition.py`,
and actual admitted asset/native byte verification by
`scripts/photointelligence/verify_packaged_models.py`.
Hash immutable APK before/after inspection; no APK or instrumentation uploads.
Retain only bounded identity/manifest/isolation/model and cleanup receipt texts.
A metadata-only unsigned qualification is not installable and would discard APK
at runner cleanup. Do not spend another build merely to throw away bytes
unless expressly needed for actual qualification.

## Exact deliverable path remains gated

Existing `scripts/build_novaos107_test_edition.sh` and
`scripts/prepare_novaos107_verified_test_edition.sh` already implement the
separate disposable Test Edition key, exact signed package/instrumentation
pair, restricted lint and real API 37 fresh launch, PIN/recovery, encrypted
Primary/Hidden restoration and restored opt-in refusal. Use the existing
full signed journey on the actual delivered APK only after authorization
for the isolated disposable signer. Never sign with production key.
The draft `novaos107-test-edition-rebuilt-workflow.template.yml` requires an
explicit reviewed private owner-retention record and repository.private=true
before retaining an installer. As of 22 December 2026 the repository is public.
Do not change visibility, upload an owner APK to public Actions, or relax
this gate. An authorized private delivery destination and exact retention
review are needed before an actual deliverable can be retained. Owner's Fold
restore from genuine prior backup remains distinct from synthetic journey.

Expected Test Edition isolation includes no Internet, HOME/SMS authority,
notification interception, overlay/usage access, outside Companion, automatic
Sanctuary, or background reminders/notification delivery; restored preferences
cannot grant authority. Keep these restrictions and the exact encrypted-space
backup semantics unchanged.
