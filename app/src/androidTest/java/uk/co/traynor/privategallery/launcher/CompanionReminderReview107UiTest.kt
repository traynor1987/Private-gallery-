package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory
import uk.co.traynor.privategallery.core.brain.CloudLesson
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

class CompanionReminderReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun messageReminderRequiresExactDateTimeAndSeparateAuthenticatedHandoff() {
        val allowed = mutableStateOf(true)
        val tomorrow = java.time.LocalDate.now().plusDays(1).toString()
        var transfers = 0
        compose.setContent {
            CompanionReminderReview(canReview = { allowed.value },
                prepare = {
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Can you buy bread?" }.orElse(null)
                }, openApproved = { error("Unscheduled transfer forbidden in this lane") },
                scheduleApproved = { excerpt, draft, automatic ->
                    assertEquals("buy bread", excerpt)
                    assertEquals("buy bread", draft.title)
                    assertEquals(tomorrow, draft.date.toString())
                    assertEquals("12:30", draft.time.toString())
                    assertEquals(false, automatic)
                    transfers++
                    true
                })
        }
        compose.onNodeWithText("Create reminder").performClick()
        val confirm = compose.onNodeWithTag("companion-open-approved-reminder")
        confirm.assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, transfers) }
        compose.onNodeWithTag("companion-message-reminder-date").performTextInput(tomorrow)
        compose.onNodeWithTag("companion-message-reminder-time").performTextInput("12:30")
        confirm.assertIsEnabled()
        compose.runOnIdle { assertEquals(0, transfers) }
        confirm.performClick()
        compose.runOnIdle { assertEquals(1, transfers); allowed.value = false }
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
    }

    @Test fun shoppingCueCannotReadOrTransferBeforeExplicitReview115() {
        val allowed = mutableStateOf(false)
        var reads = 0
        var transfers = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { allowed.value }, shoppingCue = true,
                prepare = {
                    reads++
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Can you buy bread?" }.orElse(null)
                },
                openApproved = { transfers++; true },
            )
        }
        compose.onNodeWithTag("companion-shopping-reminder-cue").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, transfers); allowed.value = true }
        compose.onNodeWithTag("companion-shopping-reminder-cue").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, transfers) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithTag("companion-reminder-excerpt").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, transfers); allowed.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.onNodeWithTag("companion-shopping-reminder-cue").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, transfers) }
    }

    @Test fun selectedNotificationPaneRequiresAuthenticationAndSeparateReviewAndTransfer() {
        val authenticated = mutableStateOf(false)
        val allowed = mutableStateOf(false)
        val row = companionRow("synthetic", 100L)
        var loads = 0
        var reads = 0
        var transfers = 0
        compose.setContent {
            CompanionNotificationReviewPane(
                authenticated = authenticated.value,
                canReview = { authenticated.value && allowed.value },
                unlock = { authenticated.value = true; allowed.value = true },
                close = {},
                sourceLabel = { "Synthetic source" },
                load = { loads++; listOf(row) },
                prepare = { selected, stillSelected ->
                    assertEquals(row.id, selected.id)
                    if (!stillSelected()) null else {
                        reads++
                        CompanionMessageReminderPolicy.suggestSelectedNotification(true,true,true,true,false) {
                            "Can you buy bread?"
                        }.orElse(null)
                    }
                },
                open = { suggestion, stillSelected ->
                    if (!stillSelected()) false else {
                        assertEquals("buy bread", suggestion.excerpt())
                        transfers++
                        true
                    }
                },
            )
        }
        compose.onNodeWithTag("companion-notification-select").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, loads); assertEquals(0, reads) }
        compose.onNodeWithTag("companion-notification-unlock").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("companion-notification-select").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("companion-notification-select").performClick()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, transfers) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithText("buy bread").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, transfers) }
        compose.onNodeWithTag("companion-open-approved-reminder").performClick()
        compose.runOnIdle { assertEquals(2, reads); assertEquals(1, transfers); allowed.value = false }
        compose.onNodeWithTag("companion-notification-select").assertDoesNotExist()
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
    }

    private fun companionRow(id: String, time: Long) = GuardianInboxRow(id, time, GuardianInboxSection.READY, 0L,
        assessment = uk.co.traynor.privategallery.core.guardian.GuardianAssessment.LOW_RISK,
        patterns = emptySet(), partialCapture = false, localModelVersion = 2,
        assessmentReason = uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason.ROUTINE,
        practicalIntents = setOf(uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent.SHOPPING))

    @Test fun attentionHandoffWaitsForUnlockThenSelectsExactSourceWithoutBodyRead() {
        val authenticated = mutableStateOf(false)
        val other = companionRow("different-synthetic", 500L)
        val exact = companionRow("exact-synthetic", 100L)
        var claims = 0
        var reads = 0
        compose.setContent {
            CompanionNotificationReviewPane(
                authenticated = authenticated.value,
                canReview = { authenticated.value },
                unlock = { authenticated.value = true }, close = {},
                sourceLabel = { if (it.id == exact.id) "Exact source" else "Unrelated source" },
                load = { listOf(other, exact) },
                prepare = { _, _ -> reads++; null },
                open = { _, _ -> error("No owner transfer") },
                claimAttention = { claims++; exact.id },
            )
        }
        compose.runOnIdle { assertEquals(0,claims); assertEquals(0,reads) }
        compose.onNodeWithTag("companion-notification-unlock").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("companion-practical-summary").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("This message appears to contain a shopping request.").assertIsDisplayed()
        compose.onNodeWithTag("companion-notification-select").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1,claims); assertEquals(0,reads) }
        compose.runOnIdle { authenticated.value = false }
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
    }

    @Test fun staleAttentionSourceDoesNotFallBackToDifferentMessage() {
        val other = companionRow("different-synthetic", 500L)
        compose.setContent {
            CompanionNotificationReviewPane(
                authenticated = true, canReview = { true }, unlock = {}, close = {},
                sourceLabel = { "Unrelated source" }, load = { listOf(other) },
                prepare = { _, _ -> error("No exact source selected") },
                open = { _, _ -> error("No owner transfer") },
                claimAttention = { "missing-synthetic" },
            )
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("companion-attention-unavailable").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
        compose.onNodeWithTag("companion-notification-select").assertIsDisplayed()
    }

    @Test fun explicitLocalReviewShowsPracticalSummaryButNeverAutomaticallyTransfers() {
        val allowed = mutableStateOf(true)
        var reads = 0
        var transfers = 0
        val row = GuardianInboxRow("exact-synthetic", 100L, GuardianInboxSection.READY, 0L,
            assessment = uk.co.traynor.privategallery.core.guardian.GuardianAssessment.LOW_RISK,
            senderName = "Synthetic sender",
            patterns = emptySet(),
            partialCapture = false,
            localModelVersion = 2,
            assessmentReason = uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason.ROUTINE,
            practicalIntents = setOf(uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent.SHOPPING,
                uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent.REMINDER))
        compose.setContent {
            CompanionNotificationReviewPane(
                authenticated = true, canReview = { allowed.value }, unlock = {}, close = {},
                sourceLabel = { "Synthetic source" }, load = { listOf(row) },
                prepare = { selected, stillSelected ->
                    assertEquals(row.id, selected.id)
                    if (!stillSelected()) null else {
                        reads++
                        CompanionMessageReminderPolicy.suggestSelectedNotification(true,true,true,true,false) {
                            "Can you buy bread?"
                        }.orElse(null)
                    }
                },
                open = { _, stillSelected -> if (!stillSelected()) false else { transfers++; true } },
            )
        }
        compose.onNodeWithTag("companion-notification-review-now").assertIsDisplayed()
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, transfers) }
        compose.onNodeWithTag("companion-notification-review-now").performClick()
        compose.onNodeWithTag("companion-practical-summary").assertIsDisplayed()
        compose.onNodeWithText("This message appears to contain a shopping request.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("buy bread").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, transfers); allowed.value = false }
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, transfers) }
    }

    @Test fun withdrawnAccessRetiresInFlightSuggestionEvenAfterAccessReturns() {
        val allowed = mutableStateOf(true)
        val finish = CompletableDeferred<Unit>()
        var reads = 0
        var routeRequests = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { allowed.value },
                prepare = {
                    reads++
                    withContext(NonCancellable) { finish.await() }
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false),
                    ) { "Please buy bread." }.orElse(null)
                },
                openApproved = { routeRequests++; true },
            )
        }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.runOnIdle { assertEquals(1, reads); allowed.value = false }
        compose.onNodeWithTag("companion-review-reminder").assertDoesNotExist()
        compose.runOnIdle { allowed.value = true; finish.complete(Unit) }
        compose.onNodeWithTag("companion-review-reminder").assertIsDisplayed()
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithText("buy bread").assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, reads); assertEquals(0, routeRequests) }
    }

    @Test fun automaticOfferRequiresLiveConsentAndViewportAndExplicitTransfer() {
        val consent = mutableStateOf(false)
        val viewport = mutableStateOf(false)
        var autoReads = 0
        var transfers = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { true }, prepare = { error("Manual source was not selected") },
                openApproved = { error("Manual transfer was not selected") },
                automaticOffer = consent.value, automaticAllowed = { viewport.value },
                prepareAutomatic = {
                    autoReads++
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Can you buy bread?" }.orElse(null)
                },
                openAutomatic = { assertEquals("buy bread", it); transfers++; true }, recheckAutomatic = { true },
            )
        }
        compose.runOnIdle { viewport.value = true }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, autoReads); viewport.value = false; consent.value = true }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, autoReads); viewport.value = true }
        compose.onNodeWithText("Nova Companion found a possible reminder").assertIsDisplayed()
        compose.onNodeWithText("buy bread").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, autoReads); assertEquals(0, transfers); viewport.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { viewport.value = true }
        compose.onNodeWithTag("companion-open-approved-reminder").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(2, autoReads); assertEquals(1, transfers); consent.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
    }

    @Test fun automaticOfferRevocationDiscardsInFlightResult() {
        val consent = mutableStateOf(true)
        val finish = CompletableDeferred<Unit>()
        var reads = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { true }, prepare = { error("Manual source not selected") }, openApproved = { false },
                automaticOffer = consent.value, automaticAllowed = { true },
                prepareAutomatic = {
                    reads++
                    withContext(NonCancellable) { finish.await() }
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Please buy bread." }.orElse(null)
                }, openAutomatic = { error("No transfer authorized") }, recheckAutomatic = { true },
            )
        }
        compose.runOnIdle { assertEquals(1, reads); consent.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { finish.complete(Unit) }
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
    }

    @Test fun incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle() {
        val archiveRead = mutableStateOf(false)
        var reads = 0
        var transfers = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { true }, prepare = { error("Manual source not selected") }, openApproved = { false },
                automaticOffer = true, automaticAllowed = { archiveRead.value },
                prepareAutomatic = {
                    reads++
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Can you buy bread?" }.orElse(null)
                }, openAutomatic = { transfers++; true },
                recheckAutomatic = { archiveRead.value },
            )
        }
        // The visible body already exists; do not consume the offer attempt on unread metadata.
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, reads); archiveRead.value = true }
        compose.onNodeWithTag("companion-reminder-excerpt").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, transfers); archiveRead.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, transfers) }
    }

    @Test fun perSourceRevocationRetiresVisibleOfferWithoutChangingViewportOrGlobalConsent() {
        val sourceAllowed = java.util.concurrent.atomic.AtomicBoolean(true)
        var transfers = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { true }, prepare = { error("Manual source not selected") }, openApproved = { false },
                automaticOffer = true, automaticAllowed = { true },
                prepareAutomatic = {
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                    ) { "Please buy bread." }.orElse(null)
                }, openAutomatic = { transfers++; true },
                recheckAutomatic = { sourceAllowed.get() },
            )
        }
        compose.onNodeWithTag("companion-reminder-excerpt").assertIsDisplayed()
        compose.runOnIdle { sourceAllowed.set(false) }
        // This is not mutable Compose state: only the per-source recheck detects the loss.
        compose.mainClock.advanceTimeBy(1000)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("companion-reminder-excerpt").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, transfers) }
    }

    @Test fun ownerMustRequestReviewThenExplicitlyOpenApprovedRoute() {
        val allowed = mutableStateOf(true)
        var reads = 0
        var routeRequests = 0
        compose.setContent {
            CompanionReminderReview(
                canReview = { allowed.value },
                prepare = {
                    reads++
                    CompanionMessageReminderPolicy.suggest(
                        CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false),
                    ) { "Can you collect my parcel tomorrow?" }.orElse(null)
                },
                openApproved = { excerpt ->
                    assertEquals("collect my parcel tomorrow", excerpt)
                    routeRequests++
                    true
                },
            )
        }
        compose.onNodeWithTag("companion-review-reminder").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, reads); assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithText("collect my parcel tomorrow").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(0, routeRequests) }
        compose.onNodeWithTag("companion-open-approved-reminder").performClick()
        compose.runOnIdle { assertEquals(1, routeRequests) }
        compose.onNodeWithTag("companion-review-reminder").performClick()
        compose.onNodeWithTag("companion-reminder-excerpt").assertIsDisplayed()
        compose.runOnIdle { allowed.value = false }
        compose.onNodeWithTag("companion-reminder-excerpt").assertDoesNotExist()
        compose.onNodeWithTag("companion-open-approved-reminder").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, routeRequests) }
    }

    @Test fun contextualOfferRequiresMatchingSavedLowerAssessmentAndFreshExactSource() {
        val row = companionRow("synthetic-reminder", 100L)
        val status = mutableStateOf(CompanionIncomingAnalysis.PENDING)
        val allowed = mutableStateOf(true)
        val reads = java.util.concurrent.atomic.AtomicInteger(0)
        val transfers = java.util.concurrent.atomic.AtomicInteger(0)
        val date = java.time.LocalDate.now().plusDays(1).toString()
        compose.setContent {
            CompanionNotificationReviewPane(
                authenticated = true, canReview = { allowed.value }, unlock = {}, close = {},
                sourceLabel = { "Synthetic only" }, load = { listOf(row) },
                claimAttention = { row.id },
                loadAnalysisStatus = { id, stillSelected ->
                    check(id == row.id && stillSelected())
                    status.value
                },
                loadAdvisories = { ids, stillSelected ->
                    check(ids == setOf(row.id) && stillSelected())
                    mapOf(row.id to ScopedMessageAdvisory(
                        CloudLesson("LOW_RISK", emptyList(), "LOW", "Synthetic shopping request.", null),
                        setOf("SHOPPING")))
                },
                prepare = { selected, stillSelected ->
                    check(selected.id == row.id)
                    if (!stillSelected()) null else {
                        reads.incrementAndGet()
                        CompanionMessageReminderPolicy.suggestSelectedNotification(true,true,true,true,false) {
                            "Can you buy bread?"
                        }.orElse(null)
                    }
                },
                open = { _, _ -> error("Legacy Tasks route must not be used") },
                openScheduled = { draft, stillAllowed ->
                    check(stillAllowed())
                    assertEquals("buy bread", draft.title)
                    assertEquals(date, draft.date.toString())
                    assertEquals("12:30", draft.time.toString())
                    transfers.incrementAndGet()
                    true
                },
            )
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("companion-incoming-analysis-status").fetchSemanticsNodes().isNotEmpty()
        }
        val form = compose.onNodeWithTag("companion-schedule-form")
        val confirm = compose.onNodeWithTag("companion-confirm-reminder")
        form.assertDoesNotExist()
        assertEquals(0, reads.get())
        compose.runOnIdle { status.value = CompanionIncomingAnalysis.LOWER }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("companion-schedule-form").fetchSemanticsNodes().isNotEmpty()
        }
        confirm.performScrollTo().assertIsNotEnabled()
        assertEquals(0, transfers.get())
        // A new inconclusive state retires the automatically derived draft even if
        // the old cached advisory still mentions shopping.
        compose.runOnIdle { status.value = CompanionIncomingAnalysis.INSUFFICIENT }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("companion-schedule-form").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(0, transfers.get())
        compose.runOnIdle { status.value = CompanionIncomingAnalysis.LOWER }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("companion-schedule-form").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("companion-reminder-date").performScrollTo().performTextInput(date)
        compose.onNodeWithTag("companion-reminder-time").performScrollTo().performTextInput("12:30")
        confirm.performScrollTo().assertIsEnabled()
        val before = reads.get()
        assertEquals(0, transfers.get())
        confirm.performClick()
        compose.waitUntil(10_000) { transfers.get() == 1 }
        assertEquals(before + 1, reads.get())
        compose.runOnIdle { allowed.value = false }
        form.assertDoesNotExist()
    }
}
