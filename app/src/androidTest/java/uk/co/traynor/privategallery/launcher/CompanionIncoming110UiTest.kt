package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.CloudLesson
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory

/** No provider, real notification, credential, body or paid call. The production
 * pane receives independently controlled fake exact-status and advisory loaders. */
class CompanionIncoming110UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun pendingDoesNotPreviewAndSavedLowerConcernIsNeutral() {
        val unlocked = mutableStateOf(true)
        val status = mutableStateOf(CompanionIncomingAnalysis.PENDING)
        val result = mutableStateOf(ScopedMessageAdvisory(
            CloudLesson("LOW_RISK", emptyList(), "LOW", "Synthetic shopping request.", null),
            setOf("SHOPPING"),
        ))
        val row = GuardianInboxRow("synthetic-row", 100L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK, senderName = "Synthetic sender",
            patterns = emptySet(), localModelVersion = 2, partialCapture = false,
            assessmentReason = GuardianAssessmentReason.ROUTINE, practicalIntents = setOf(Intent.SHOPPING))
        compose.setContent {
            MaterialTheme {
                CompanionNotificationReviewPane(
                    authenticated = unlocked.value, canReview = { unlocked.value },
                    unlock = {}, close = {}, sourceLabel = { "Synthetic source" },
                    load = { listOf(row) }, prepare = { _, _ -> null }, open = { _, _ -> false },
                    loadAnalysisStatus = { id, allowed ->
                        check(id == row.id && allowed()); status.value
                    },
                    loadAdvisories = { ids, allowed ->
                        check(ids == setOf(row.id) && allowed()); mapOf(row.id to result.value)
                    },
                )
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("companion-notification-select").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("companion-notification-select").performClick()
        fun waitFor(text: String) {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }
        waitFor(CompanionIncomingAnalysis.PENDING.label)
        compose.onNodeWithTag("companion-cloud-summary").assertDoesNotExist()
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
        compose.onNodeWithText("Synthetic sender", substring = true).assertDoesNotExist()

        compose.runOnIdle { status.value = CompanionIncomingAnalysis.LOWER }
        waitFor("Nova AI · Neutral")
        compose.onNodeWithText("Nova AI · Neutral").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Nova AI · Possible concern").assertDoesNotExist()
        compose.onNodeWithText("Nova AI · Potentially harmful").assertDoesNotExist()

        compose.runOnIdle {
            result.value = ScopedMessageAdvisory(CloudLesson("UPSETTING", listOf("GUILT"), "LOW", "Synthetic pressure.", null), emptySet())
            status.value = CompanionIncomingAnalysis.CAUTION
        }
        waitFor(CompanionIncomingAnalysis.CAUTION.label)
        waitFor("Nova AI · Possible concern")
        compose.onNodeWithText("Nova AI · Potentially harmful").assertDoesNotExist()
        compose.runOnIdle {
            result.value = ScopedMessageAdvisory(CloudLesson("UPSETTING", listOf("THREAT"), "LOW", "Synthetic threat.", null), emptySet())
            status.value = CompanionIncomingAnalysis.HARMFUL
        }
        waitFor(CompanionIncomingAnalysis.HARMFUL.label)
        waitFor("Nova AI · Potentially harmful")
        compose.onNodeWithText("Nova AI · Possible concern").assertDoesNotExist()

        compose.runOnIdle { status.value = CompanionIncomingAnalysis.UNAVAILABLE }
        waitFor(CompanionIncomingAnalysis.UNAVAILABLE.label)
        compose.onNodeWithTag("companion-cloud-summary").assertDoesNotExist()
        compose.onNodeWithTag("companion-practical-summary").performScrollTo().assertIsDisplayed()

        compose.runOnIdle { unlocked.value = false }
        compose.onNodeWithTag("companion-notification-unlock").assertIsDisplayed()
        compose.onNodeWithTag("companion-cloud-summary").assertDoesNotExist()
        compose.onNodeWithTag("companion-practical-summary").assertDoesNotExist()
    }
}
