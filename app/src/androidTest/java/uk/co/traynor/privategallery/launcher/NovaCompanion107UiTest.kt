package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.companion.CompanionPolicy

class NovaCompanion107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun defaultsOffAndPermissionLossDestroysExpandedState() {
        val optedIn = mutableStateOf(false)
        val foreground = mutableStateOf(true)
        val routes = mutableListOf<CompanionPolicy.Destination>()
        fun gate() = CompanionPolicy.State(optedIn.value, true, true, true, true,
            true, true, foreground.value)
        compose.setContent {
            Column {
                NovaCompanionSetting(optedIn.value, true) { optedIn.value = it }
                if (CompanionPolicy.canShow(gate())) {
                    NovaCompanion(
                        canNavigate = { CompanionPolicy.canNavigate(gate(), it) },
                        onDestination = { routes.add(it) },
                    )
                }
            }
        }
        compose.onNodeWithTag("nova-companion-bubble").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-setting").performClick()
        compose.onNodeWithTag("nova-companion-character", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("nova-companion-bubble").assertIsDisplayed().performClick()
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        compose.runOnIdle { foreground.value = false }
        compose.onNodeWithTag("nova-companion-bubble").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.runOnIdle { foreground.value = true }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithText("Ask Nova").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithText("New reminder").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithText("Reminders & today").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithText("Held messages").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(CompanionPolicy.Destination.ASK_NOVA, CompanionPolicy.Destination.NEW_REMINDER, CompanionPolicy.Destination.BRIEFING,
                CompanionPolicy.Destination.HELD), routes)
        }
    }
}
