package uk.co.traynor.privategallery.intelligence

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule

/** Incoming pager content is a static, non-actionable shell until settled. */
class IntelligenceIncomingUiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule(fontScale = 1.15f) {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    @Test fun coverIncomingBriefingHasNoFakeProgressOrActions() = assertStaticIncoming(false)

    @Test fun innerProtectedIncomingBriefingHasNoFakeProgressOrActions() = assertStaticIncoming(true)

    private fun assertStaticIncoming(protected: Boolean) {
        var actionCount = 0
        compose.setContent {
            IntelligenceScreen(
                active = false,
                guardianVisible = true,
                protectedBySanctuary = protected,
                openPrivate = { actionCount++ },
                openDestination = { actionCount++; true },
                apps = emptyList(),
                openApp = { actionCount++; true },
                openEvidence = { actionCount++; true },
            )
        }

        compose.onNodeWithTag("intelligence-incoming-briefing").assertIsDisplayed()
        compose.onNodeWithText("Nova Intelligence").assertIsDisplayed()
        compose.onNodeWithText("Daily briefing").assertIsDisplayed()
        compose.onNodeWithTag("intelligence-input").assertDoesNotExist()
        compose.onNodeWithTag("intelligence-connection").assertDoesNotExist()
        compose.onNodeWithText("Unlock private briefing").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, actionCount) }

        // Use the real Compose progress semantics, not a screenshot or a tag
        // that could be missing in the present implementation.
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            useUnmergedTree = true,
        ).assertCountEquals(0)
    }
}
