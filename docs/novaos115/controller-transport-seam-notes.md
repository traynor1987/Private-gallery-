# Controller transport seam (115 incremental acceptance)

Baseline inspected: `1595b98f382c9fc554aa171ed0204af42c255090`.

The assistant question controller now accepts a constructor-scoped internal `IntelligenceRequestTransport` dependency. The original three-argument constructor remains the production entry; it uses the existing tracked HTTPS client and cancellation exactly as before. The only substitution is raw assistant GET, POST and gateway-health I/O. `IntelligenceRequest.execute` still constructs the real `IntelligenceCloud`, its default budget policy, request binding, exact payload and response validation. There is no changed Android network test, provider selection, listener, source enrollment, archive, consent, review or result authority.

The existing actual-controller offline negative test injects a fail-closed raw wire observer and verifies zero calls even after local permission revocation and a natural earlier follow-up. The new JVM `IntelligenceCloudTest#rawTransportSeamRetainsBudgetConsentAndReplyValidation` uses a fictional .invalid origin, no network, and the same raw-wire seam; it verifies invalid gateway identity, blocked monetary allowance, exact serialised question/context/id, live permission at pre-write, late reply rejection, invalid reply ID and buffer zeroing. It does not exercise live Android admission or actual provider budgets. Its authority supplier is deliberately unit-level only.

Suggested exact checks (run with the normal existing CI protections):
```sh
./gradlew -PnovaosBuild102Preview=true :app:testDebugUnitTest --tests 'uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest'
./gradlew -PnovaosBuild102Preview=true :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=uk.co.traynor.privategallery.core.companion.CompanionCapturedAdmission115AndroidTest#offlineNaturalQuestionCannotExposeCaptureAndRevocationRetiresDeniedResult'
```

This is not a positive actual-controller fixture. Existing offline CI cannot produce a positive captured-context review and must not be changed to fake one. Follow the dedicated connected-but-deny-egress acceptance design in `controller-positive-acceptance-plan.md` for actual controller validation: genuine listener/source/advisory/consent, exact review/approval, unrelated archive revision, original follow-up deadline and exact receipt, and late reply after real revocation. The new seam applies only to submitted assistant requests; it does not substitute explicit connection-readiness checks or background automatic analysis transport, which require separate safe fixture control. Do not invoke these real checks/dispatch in a fixture lacking independently verified egress isolation.

Local exact-source diff and whitespace validation only; Android SDK, Gradle and Kotlin compiler unavailable. No remote operations, signed build, real external call or paid AI made.
