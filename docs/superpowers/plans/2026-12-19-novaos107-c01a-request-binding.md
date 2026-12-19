# Build 107 C01A — Frozen provider and approved-context request identity Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the shared assistant request boundary reject a changed provider, connection choice or exact approved context under an existing paid ledger request ID, while allowing the legitimate unchanged retry.

**Architecture:** Reuse the present IntelligenceQuestion / IntelligenceRequest / IntelligenceCloud path and existing fake transport tests. Atomically bind a question's immutable request identity to the effective provider, provider-choice revisions, HTTPS origin and a request-local opaque fingerprint of the exact approved text; reject a contradiction before network access. Leave selection, source authorization, ledger, HTTP/protocol and UI behavior otherwise unchanged.

**Tech Stack:** Kotlin/JVM JUnit, existing fake BrainResponse/IntelligenceCloud transport, Java MessageDigest, existing Kotlin AtomicReference, Android API 37 / Gradle.

**Spec:** `docs/novaos2/BUILD107_WAVE_E_MASTER.md` and `docs/novaos2/BUILD107_REQUIREMENT_LEDGER.md`, C01/C03/D04; master implementation `docs/superpowers/plans/2026-12-19-novaos-build107-wave-e.md`; all present at planning branch `7e9e8b6e909d9e08b6cc27f5460059042175f87d`. Production source baseline `c043f704f42d86ba4993eef914b2c333ad1533ac`.

## Global Constraints

- Version code 107 (proposed version 2.6.0) is the later integration lane's responsibility; do not edit package/version here.
- Preserve exact Build 106 product and eight-shard security evidence. This plan is a new isolated development candidate, not a fix to any historical APK or certification.
- No backend deploy, credentials, paid requests, cloud connectivity tests, signing, workflow trigger, production merge, or publication. No Test Edition APKs.
- No MainActivity, manifest, Gradle, shared routing or workflow edits. No additional dependency. Do not change existing budgets, token storage, HTTP/HTTPS checks or server protocol; no automatic cloud fallback/admission.
- No hidden/health data or raw captured content/credential in new state/logs/backup. No unrestricted agent OS access, generated command execution, or auto-action. Preserve current preflight, cancellation, revocation, exact authorization and manual consent gates.
- This evidence-only groundwork can be reviewed independently of user-facing AI acceptance, provider deployment, and D messaging changes.

## Read-only source finding

Inspected exact released baseline through GitHub:
- `app/src/main/java/uk/co/traynor/privategallery/core/brain/AssistantProvider.kt`: enum has NOVA_BRAIN, OPENAI_GATEWAY, LOCAL_ONLY; choice includes selectionRevision and connectionRevision; switching/connectionWillChange advances these revisions. `NovaBrainConnectionStore.kt` keeps encrypted independent credentials, checks host/token separation and advances connection revision before save/clear. Do not change.
- `intelligence/IntelligenceRequest.kt` lines 13–23, 47–74: IntelligenceQuestion stores request UUID and atomic Pair(origin, nullable choice). execute allows approvedText independent of question.text; current bind does not cover effective provider when choice is null or approvedText. A subsequent execute with the same question object and same route but different approvedText can call authenticated status and post a different message with the original ID. Inconsistent explicit provider/choice also has no boundary refusal. Both are code-level findings, not claims of a user-triggered production incident; current UI call sites normally use matching explicit choice and contextful Ask Nova requests are not offered retry.
- `IntelligenceCloud.kt`: status verifies gateway health/service identity and manual-only policy before authenticated use; ask checks current permit, authenticated budget, advertised context max 600–4096, sends `approvedCloudPayload`, only accepts assistant_prediction + exact UUID/model/plain bounded answer, zeroes payload/response arrays. UNKNOWN_OUTCOME/ALREADY_RESERVED behavior already exists. No new provider abstraction needed now.
- `IntelligenceScreen.kt` lines 423–448: builds recent same-choice context, previews exact payload, explicitly confirms, creates request using choice and permits only current resumed/private/workspace state; retry retains question only when payload==question.text. `launcher/WhatsUpNovaMode.kt` lines 117–138 creates NovaConsent from date/scope rows and prepare map, preserves full bounded source body for revalidation, previews rendered actual payload, then manual approve dispatch. `launcher/GuardianInboxActivity.kt` lines 1465–1504 and 1774–1828 revalidates captured bodies, active thread/row/policy/reveal and current provider before each send. Existing consent paths unchanged.
- D04 source provenance is **not solved** by this plan: novaAnalysisConsent truncates each outbound excerpt to at most 480 chars, keeps original bounded body in on-device revalidation map, and renders dates without stable quote labels. Response is plain prediction. A future D04 subplan must retain separate raw revalidation and exact rendered/source alias maps with source labels bound locally; no raw capture IDs or hidden content sent, no invented date/sender/quote, no assumption that model obeys labels. That task owns `WhatsUpNovaMode.kt` and Guardian integration and requires its own scope review; do not edit them here.
- Exact first-task locations and existing tests establish a narrow additional guarantee rather than replacing working Build 106 provider/preflight logic.

## Review Focus

- Contextful request loses response: changed approved text under same in-memory ID never reaches another status lookup or POST; identical text + same route uses same ID.
- Explicit provider conflicts with selected choice: fail before credential read, status or gateway health.
- Legacy caller with null choice retries across providers on same origin: no second provider check/dispatch.
- Revisions and origin change, local-only, cancellation, revoked choice, unknown paid outcome and unauthenticated gateway: existing regression tests retained unchanged.
- Fingerprint treats exact Kotlin String as input, including Unicode code units (no lossy normalization); never retains actual approved context separately or persists digest/salt; no sensitive data/debugging output. Verify redaction and unchanged actual transport payload through code review.

---

### Task 1: Freeze scope at the shared request boundary

**Files:**
- Modify `app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceRequest.kt`.
- Modify tests `app/src/test/java/uk/co/traynor/privategallery/intelligence/IntelligenceCloudTest.kt`.
- No other files.

**Interfaces:**
- Consumes existing `AssistantProviderChoice(provider: AssistantProvider, selectionRevision: String?, connectionRevision: String?)`, `IntelligenceQuestion(text: String, id: String = UUID.randomUUID().toString())`, `IntelligenceRequest.execute(read, allowed, client, approvedText)`, `IntelligenceCloud` fake transport constructor, and existing `CloudFailure` enum.
- Produces updated internal `IntelligenceQuestion.bind(origin: String, choice: AssistantProviderChoice? = null, approvedText: String = text, provider: AssistantProvider = choice?.provider ?: AssistantProvider.NOVA_BRAIN): Boolean`. Existing direct callers using origin and choice still compile/default text and provider.
- Question is the retry identity object; deliberately no global registry or persisted state. Arbitrary separately constructed objects sharing a UUID and server-side durable ledger protection are outside this bounded patch and not claimed to be solved. Production question IDs are generated UUIDs.

- [ ] **Step 1 — Apply RED tests first.** Prepared test-only candidate (see the development admission record for its exact commit) modifies only the existing fake-provider test file. Three tests:
  - `oneLedgerIdRejectsChangedApprovedContextButAllowsExactRetry`: first POST loses response with IOException; second attempt changes only fictional quote A to quote B and must leave checks/POST count at 1; third identical context must lookup status then POST same original UUID and identical text; 409 maps to ALREADY_RESERVED.
  - `contradictoryProviderChoiceRefusesBeforeCredentialReadOrNetwork`: choice OPENAI_GATEWAY and explicit NOVA_BRAIN, zero reads, zero network, cloud false.
  - `choiceLessRetryCannotCrossProviderOnSameOrigin`: default NOVA_BRAIN attempt then explicit OPENAI_GATEWAY, same question/ID/origin and null choice; once original loses response, second must make no gateway health/status/POST; counted fake transport.
  These names and assertions are prepared against exact existing status fixtures, not new APIs or mocks of the binding logic. The RED patch is a proposal and has not been compiled or executed.

- [ ] **Step 2 — Run only the bounded test class in approved development environment.** `./gradlew :app:testDebugUnitTest --tests 'uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest' --no-daemon --console=plain`. Expected RED on baseline: first test sees additional status/POST; second reads credential/status/posts; third gateway health/status/POST is observed. Existing tests stay green. Do not count missing SDK, failed dependency resolution or compilation as RED. Local workspace presently lacks Android SDK/Gradle/Kotlin tooling and no GitHub runner currently authorized for this patch, so stop at reviewed test proposal until a real permitted test environment is available.

- [ ] **Step 3 — Implement smallest change.** Replace AtomicReference<Pair<...>> with AtomicReference of private immutable binding record `origin, choice, provider, approvedContextFingerprint`. Keep compareAndSet(null, binding) or equality to the existing binding, not replacement or reset. Reject contradictory choice/provider in bind (no write). Use request-local random salt, e.g. `UUID.randomUUID().toString().toByteArray(Charsets.UTF_8)`, and standard SHA-256 of salt + exact String UTF-16 code units in order (update two bytes per char; avoid normalization or unpaired surrogate replacement); represent digest with value equality (e.g., hex string) rather than ByteArray reference equality. No extra stored raw transcript/context or credential, no serialization/logging, no new public API; private record toString redacted. In execute, after existing active/allowed guard compute `effectiveProvider = provider ?: AssistantProvider.NOVA_BRAIN`. Before local/credential checks, if choice != null and choice.provider != effectiveProvider, return non-cloud failure "The AI provider or connection changed. Review the question again." Existing local-only shortcut unchanged for matching choice. After obtaining configuration, call `question.bind(configuration.origin, choice, approvedText, effectiveProvider)`; if false return non-cloud failure "The approved question or AI connection changed. Start a new question." Do this before status/health; unchanged active/read/allowed gates and current origin/connection/revision checks remain. Preserve client.ask payload exactly and same question.id, unknown-outcome handling, and no background or alternative network. Do not change client/status/HTTP methods, budgets, UI, or source-selection policy.

- [ ] **Step 4 — Verify focused GREEN.** Same command as Step 2, expected all tests in class pass. Explicitly inspect existing tests `retryCannotFollowAProviderOrCredentialChange`, `interruptedRequestsKeepOneLedgerIdentityAndNeverFollowAChangedServer`, `localModeMakesNoRequestAndGatewayRequiresManualOnlyReadiness`, `providerRevocationDuringGatewayHealthPreventsAuthenticatedStatus`, `cancellationAndRevocationPreventDispatchAndLatePublication`, `cancellationDuringTheLastConnectionReadPreventsPrivateDispatch`, and `exactApprovedQuestionIsTheOnlyContentAndReplyRemainsPlainText`. Add an unconditional focused binding regression for distinct Unicode code-unit sequences (including distinct unpaired surrogate code units), and unchanged retry equality; no normalize/truncate at binding. All real networking replaced by existing transport fakes; no paid calls. No claim of complete provider connectivity.

- [ ] **Step 5 — Focused adjacent regression verification.** `./gradlew :app:testDebugUnitTest --tests 'uk.co.traynor.privategallery.intelligence.*' --tests 'uk.co.traynor.privategallery.core.brain.CloudTeacherProtocolTest' --no-daemon --console=plain`. Expected all scoped suites pass, original ledger/budget/request-body contracts intact. Full development/certification inventory is a later approved gate, never count this bounded check as full pass.

- [ ] **Step 6 — Commit isolated source + test only after genuine GREEN and independent review.** `git add app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceRequest.kt app/src/test/java/uk/co/traynor/privategallery/intelligence/IntelligenceCloudTest.kt && git commit -m "Bind assistant retry identity to approved provider and context"`. Use a narrow branch off exact production baseline, separate from fixture diagnostic/planning branches. No push to production, release action, certification reruns or activation.

## Exit gates and handoff

Review exact diff against C01/C03 and original source; prove fake transport count and identical payload and UUID; confirm no additional UI/credential/consent/storage changes. If Android toolchain blocked, report test unexecuted and hold implementation, not verified. Later reviewed tasks: D04 source alias/date/sender integrity, C01 provider readiness and two-turn acceptance, C02 opt-in memory, C03 grant broker, separately authorized live paid checks. This first subplan does not resolve all C01 or D04. No product files changed, no remote mutation, no tests run while drafting.
