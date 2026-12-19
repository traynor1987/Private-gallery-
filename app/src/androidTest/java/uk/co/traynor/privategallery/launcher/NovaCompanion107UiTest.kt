package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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

    @Test fun inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens() {
        val startSide = mutableStateOf(false)
        val swaps = mutableListOf<Boolean>()
        val routes = mutableListOf<CompanionPolicy.Destination>()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                NovaCompanion(
                    canNavigate = { true },
                    onDestination = { routes.add(it) },
                    onStartSide = startSide.value,
                    onMoveSide = {
                        startSide.value = !startSide.value
                        swaps.add(startSide.value)
                    },
                )
            }
        }
        val bubble = compose.onNodeWithTag("nova-companion-bubble")
        bubble.performTouchInput {
            swipe(Offset(width * .05f, height * .5f), Offset(width * .95f, height * .5f), durationMillis = 250)
        }
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), swaps) }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        bubble.performTouchInput {
            swipe(Offset(width * .95f, height * .5f), Offset(width * .05f, height * .5f), durationMillis = 250)
        }
        compose.runOnIdle { assertEquals(listOf(true), swaps) }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        bubble.performClick()
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        bubble.performTouchInput {
            swipe(Offset(width * .05f, height * .5f), Offset(width * .95f, height * .5f), durationMillis = 250)
        }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(true, false), swaps)
            assertEquals(emptyList<CompanionPolicy.Destination>(), routes)
        }
        bubble.performClick()
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
    }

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
