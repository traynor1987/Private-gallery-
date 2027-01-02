package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import java.util.UUID
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.CloudTeacherStatus
import uk.co.traynor.privategallery.core.guardian.*

class MessageIntelligence110UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun dashboardShowsRealFixtureTotalsAndBudgetWithoutGrantingOrSending() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val row = GuardianInboxRow("one", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person-key:synthetic"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row, row.copy(id = "two", time = 20L)), false)
        var statusReads = 0
        var grants = 0
        val budget = CloudTeacherStatus("gpt-5-mini", false, true, 99_000_000L, 99_000_000L, 99_000_000L,
            98_000_000L, 102_000L, 99_000_000L, 1_000_000L, 98_000_000L, null, null,
            false, false, true)
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("Unexpected review") }, {},
                    remote = RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, null, false) },
                        grant = { _, _, _, _ -> grants++; true },
                        revoke = { error("Nothing to revoke") },
                        review = { _, _, _, _ -> error("No paid call") },
                        plan = { _, _, _, _, _ -> error("No approved scope") },
                        budget = { selected, allowed ->
                            assertEquals(choice, selected)
                            check(allowed())
                            statusReads++
                            RemoteMessageReviewBudget(budget, 1000L, true)
                        }),
                    initialDestination = MessageIntelligenceDestination.DASHBOARD)
            }
        }
        compose.onNodeWithTag("whats-up-intelligence-tab-history").performClick()
        // Without an approved scope the local number is labelled listed, not eligible.
        compose.onNodeWithTag("whats-up-intelligence-retained").assertTextEquals("2 listed")
        val list = compose.onNodeWithTag("whats-up-cloud-review-list")
        list.performScrollToNode(hasTestTag("whats-up-spending-ceiling"))
        compose.onNodeWithTag("whats-up-spending-ceiling").assertTextEquals("\$99 spending ceiling")
        list.performScrollToNode(hasTestTag("whats-up-cloud-history-start"))
        compose.onNodeWithTag("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, statusReads); assertEquals(0, grants) }
        compose.onNodeWithTag("whats-up-intelligence-tab-automatic").performClick()
        list.performScrollToNode(hasTestTag("whats-up-cloud-grant-consent"))
        compose.onNodeWithTag("whats-up-cloud-grant-consent").assertIsOff()
        list.performScrollToNode(hasTestTag("whats-up-cloud-grant"))
        compose.onNodeWithTag("whats-up-cloud-grant").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, grants) }
    }
    @Test fun premiumProgressShowsRestoredActualCountsAndDoesNotDispatchUntilExplicitResume() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            checkNotNull(choice.selectionRevision), checkNotNull(choice.connectionRevision), setOf("synthetic-conversation"))
        val journal = OwnerHistoryJournal(scope.id, List(253) { "synthetic-pending-$it" }, 289,
            saved = 33, skipped = 0, unavailable = 1, unconfirmed = 3)
        val budget = CloudTeacherStatus("gpt-5-mini", false, true, 99_000_000L, 99_000_000L, 99_000_000L,
            93_190_000L, 5_810_000L, 99_000_000L, 5_810_000L, 93_190_000L, null, null,
            false, false, true)
        var dispatches = 0
        var cleared = false
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalNovaPremium provides true) {
                    WhatsUpHistoryReviewWizard(emptyList(), { true }, { _, _, _ -> error("Unexpected local review") }, {},
                        remote = RemoteMessageReviewActions(
                            status = { RemoteMessageReviewStatus(choice, true, scope, true) },
                            grant = { _, _, _, _ -> error("No new consent") },
                            revoke = { error("No consent revocation") },
                            review = { _, _, _, _ -> dispatches++; error("Never dispatch a restored queue without Resume") },
                            plan = { _, _, _, _, _ -> HistoryReviewPlan(emptyMap()) },
                            budget = { selected, allowed ->
                                assertEquals(choice, selected)
                                check(allowed())
                                RemoteMessageReviewBudget(budget, 1000L, true)
                            },
                            loadJournal = { journal },
                            saveJournal = { value -> cleared = value == null; true }),
                        initialDestination = MessageIntelligenceDestination.HISTORY)
                }
            }
        }
        compose.onNodeWithTag("whats-up-history-progress-modal").assertIsDisplayed()
        compose.onNodeWithTag("whats-up-history-progress-status").assertTextEquals("Paused")
        compose.onNodeWithTag("whats-up-history-progress-percent").assertTextEquals("12%")
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextEquals("36 of 289 checked · 253 remaining")
        compose.onNodeWithTag("whats-up-history-metric-saved").assertTextEquals("33")
        compose.onNodeWithTag("whats-up-history-metric-skipped").assertTextEquals("0")
        compose.onNodeWithTag("whats-up-history-metric-unavailable").assertTextEquals("1")
        compose.onNodeWithTag("whats-up-history-metric-unconfirmed").assertTextEquals("3")
        compose.onNodeWithText("Unavailable pending item is still in the queue.").assertExists()
        compose.onNodeWithTag("whats-up-history-progress-budget").assertTextEquals("\$93.19 remaining")
        compose.onNodeWithTag("whats-up-history-progress-eta").assertTextEquals("Estimated time left · Available when resumed")
        compose.onNodeWithText("Protected analysis session").assertExists()
        compose.runOnIdle { assertEquals(0, dispatches) }
        compose.onNodeWithText("Stop").assertIsDisplayed().performClick()
        compose.onNodeWithTag("whats-up-history-progress-modal").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(true, cleared)
            assertEquals(0, dispatches)
        }
    }

    @Test fun refreshEligibilityRecoversInactiveStatusWithoutGrantingOrDispatching() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val row = GuardianInboxRow("one", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person-key:synthetic"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row), false)
        val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            checkNotNull(choice.selectionRevision), checkNotNull(choice.connectionRevision), setOf(entries.single().stableId))
        var active = false
        var dispatches = 0
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("No local review") }, {},
                    remote = RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, scope, active) },
                        grant = { _, _, _, _ -> error("No new consent") },
                        revoke = { error("No revocation") },
                        review = { _, _, _, _ -> dispatches++; error("No dispatch") },
                        plan = { _, _, _, _, _ -> HistoryReviewPlan(mapOf("one" to HistoryCaptureStatus.READY)) }),
                    initialDestination = MessageIntelligenceDestination.HISTORY)
            }
        }
        compose.onNodeWithTag("whats-up-intelligence-retained").assertTextEquals("1 listed")
        val list = compose.onNodeWithTag("whats-up-cloud-review-list")
        list.performScrollToNode(hasTestTag("whats-up-history-refresh-eligibility"))
        compose.onNodeWithTag("whats-up-history-refresh-eligibility").assertIsEnabled()
        compose.runOnIdle { active = true }
        compose.onNodeWithTag("whats-up-history-refresh-eligibility").performClick()
        list.performScrollToNode(hasTestTag("whats-up-intelligence-retained"))
        compose.onNodeWithTag("whats-up-intelligence-retained").assertTextEquals("1 retained")
        list.performScrollToNode(hasTestTag("whats-up-cloud-history-consent"))
        compose.onNodeWithTag("whats-up-cloud-history-consent").assertIsEnabled().assertIsOff()
        list.performScrollToNode(hasTestTag("whats-up-cloud-history-start"))
        compose.onNodeWithTag("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, dispatches) }
    }

    @Test fun failedJournalReadCanRecoverAndBackShowsExactPausedQueue() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            checkNotNull(choice.selectionRevision), checkNotNull(choice.connectionRevision), setOf("synthetic-conversation"))
        val journal = OwnerHistoryJournal(scope.id, listOf("one"), 1)
        var readable = false
        var dispatches = 0
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(emptyList(), { true }, { _, _, _ -> error("No local review") }, {},
                    remote = RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, scope, true) },
                        grant = { _, _, _, _ -> error("No new consent") },
                        revoke = { error("No revocation") },
                        review = { _, _, _, _ -> dispatches++; error("No dispatch") },
                        plan = { _, _, _, _, _ -> HistoryReviewPlan(emptyMap()) },
                        loadJournal = { if (readable) journal else error("Synthetic transient read failure") },
                        saveJournal = { error("Do not change paused journal") }),
                    initialDestination = MessageIntelligenceDestination.HISTORY)
            }
        }
        compose.onNodeWithTag("whats-up-history-journal-readiness").assertExists()
        compose.onNodeWithTag("whats-up-history-retry-journal").assertIsEnabled()
        compose.runOnIdle { readable = true }
        compose.onNodeWithTag("whats-up-history-retry-journal").performClick()
        compose.onNodeWithTag("whats-up-history-progress-modal").assertIsDisplayed()
        compose.onNodeWithTag("whats-up-history-progress-status").assertTextEquals("Paused")
        compose.onNodeWithTag("whats-up-history-progress-back").performClick()
        compose.onNodeWithTag("whats-up-history-progress-modal").assertDoesNotExist()
        compose.onNodeWithTag("whats-up-history-queue-readiness").assertTextEquals("Paused · 1 remaining")
        compose.onNodeWithTag("whats-up-cloud-history-start").assertIsEnabled()
        val list = compose.onNodeWithTag("whats-up-cloud-review-list")
        list.performScrollToNode(hasTestTag("whats-up-history-refresh-eligibility"))
        compose.onNodeWithTag("whats-up-history-refresh-eligibility").assertIsEnabled()
        list.performScrollToNode(hasTestTag("whats-up-cloud-history-consent"))
        compose.onNodeWithTag("whats-up-cloud-history-consent").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, dispatches) }
    }

    @Test fun changedScopeCannotResumeSavedReviewButCanExplicitlyStopIt() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            checkNotNull(choice.selectionRevision), checkNotNull(choice.connectionRevision), setOf("synthetic-conversation"))
        val journal = OwnerHistoryJournal(UUID.randomUUID().toString(), listOf("one"), 1)
        var dispatches = 0
        var cleared = false
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(emptyList(), { true }, { _, _, _ -> error("No local review") }, {},
                    remote = RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, scope, true) },
                        grant = { _, _, _, _ -> error("No new consent") },
                        revoke = { error("No revocation") },
                        review = { _, _, _, _ -> dispatches++; error("No dispatch") },
                        plan = { _, _, _, _, _ -> HistoryReviewPlan(emptyMap()) },
                        loadJournal = { journal },
                        saveJournal = { value -> cleared = value == null; true }),
                    initialDestination = MessageIntelligenceDestination.HISTORY)
            }
        }
        compose.onNodeWithTag("whats-up-history-progress-modal").assertIsDisplayed()
        compose.onNodeWithText("Resume").assertIsNotEnabled()
        compose.onNodeWithTag("whats-up-history-progress-back").performClick()
        compose.onNodeWithTag("whats-up-history-queue-readiness").assertTextEquals("Paused · 1 remaining")
        compose.onNodeWithTag("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag("whats-up-history-stop-remaining"))
        compose.onNodeWithTag("whats-up-history-stop-remaining").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(true, cleared); assertEquals(0, dispatches) }
    }
}
