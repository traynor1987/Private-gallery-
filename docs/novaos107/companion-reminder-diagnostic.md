# Exact Companion reminder isolated diagnostic

The ordinary debug app has NOVAOS_TEST_EDITION=false. The specific encrypted Primary draft/persistence test intentionally requires Test Edition to prevent Android alarm and ongoing-notification effects. Run the data-free route case in ordinary debug, and the encrypted save/completion/scheduler test separately under the explicit disposable debug identity `uk.co.traynor.privategallery.companionreminderdiagnostic`. No changes to test assumptions or security gates are required. The property rejects release credentials, approved/diagnostic model assets, rehearsal, legacy and other diagnostic properties and blocks release/rehearsal/publish tasks. The standard debug keystore is disposable, not the product key.

On a fresh isolated verified API 37 emulator (no installed NovaOS packages, owner data or tokens):
```sh
./gradlew -PnovaosCompanionReminderDiagnostic=true assembleDebug assembleDebugAndroidTest
./gradlew -PnovaosCompanionReminderDiagnostic=true connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#authenticatedDraftRequiresSaveAndPersistsThroughExistingTaskStore'
```
Require exact APK/test APK identity and one executed XML test, no skipped/failure/error. Verify BuildConfig.NOVAOS_TEST_EDITION=true for this dedicated debug app; no ordinary debug or protected release identity is admitted. Test Edition's existing scheduler and persistent-notification guards must remain unchanged. This is evidence of encrypted reminder save and completion schedule-index persistence, not real OS alarm delivery, persistent notification behavior, or production certification. No signing beyond the isolated build's auto-generated debug key, no publication, no APK delivery.

The dedicated debug identity does not require the rehearsalEdition release-model packaging gate; this diagnostic never invokes or weakens that gate. Ordinary development and all release variants keep their previous semantics.
