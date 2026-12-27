package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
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
}
