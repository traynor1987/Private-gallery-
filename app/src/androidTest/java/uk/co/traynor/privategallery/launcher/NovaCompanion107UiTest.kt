package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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
            down(Offset(width * .05f, height * .5f))
            repeat(5) { moveBy(Offset(width * .18f, 0f)) }
            up()
        }
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), swaps) }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        bubble.performTouchInput {
            down(Offset(width * .95f, height * .5f))
            repeat(5) { moveBy(Offset(-width * .18f, 0f)) }
            up()
        }
        compose.runOnIdle { assertEquals(listOf(true), swaps) }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        bubble.performTouchInput {
            down(Offset(width * .5f, height * .5f))
            up()
        }
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        bubble.performTouchInput {
            down(Offset(width * .05f, height * .5f))
            repeat(5) { moveBy(Offset(width * .18f, 0f)) }
            up()
        }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf(true, false), swaps)
            assertEquals(emptyList<CompanionPolicy.Destination>(), routes)
        }
        bubble.performTouchInput {
            down(Offset(width * .5f, height * .5f))
            up()
        }
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-floating").performScrollTo().performClick()
        compose.onNodeWithText("Move to other side").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(true, false, true), swaps)
            assertEquals(emptyList<CompanionPolicy.Destination>(), routes)
        }
        val move = bubble.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "Move Companion to other side" }
        compose.runOnIdle {
            assertTrue(move.action())
            assertEquals(listOf(true, false, true, false), swaps)
            assertEquals(emptyList<CompanionPolicy.Destination>(), routes)
        }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
    }

    @Test fun dragUsesBothAxesWithoutLaunchingAnyDestination() {
        var x = 0f
        var y = 0f
        var ended = 0
        val routes = mutableListOf<CompanionPolicy.Destination>()
        compose.setContent {
            NovaCompanion(canNavigate = { true }, onDestination = { routes.add(it) },
                onMoveBy = { dx, dy -> x += dx; y += dy },
                onMoveEnd = { ended++ })
        }
        compose.onNodeWithTag("nova-companion-bubble").performTouchInput {
            down(Offset(width * .1f, height * .1f))
            repeat(4) { moveBy(Offset(width * .15f, height * .15f)) }
            up()
        }
        compose.runOnIdle {
            assertTrue(x > 0f && y > 0f)
            assertEquals(1, ended)
            assertTrue(routes.isEmpty())
        }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-chat-input").assertIsDisplayed()
    }

    @Test fun primaryAssistantActionsRemainVisibleWhileSecondaryToolsStartCollapsed() {
        compose.setContent {
            NovaCompanion(canNavigate = { true }, onDestination = { true })
        }
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithText("How can I help?").assertIsDisplayed()
        compose.onNodeWithTag("companion-chat-send").assertIsDisplayed()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithText("Remember future chats").assertDoesNotExist()
        compose.onNodeWithText("Notes").assertDoesNotExist()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Notes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("New reminder").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithText("Notes").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").assertIsDisplayed()
    }

    @Test fun minimizingKeepsCompletedDialogueOnlyInRamUntilNewChatOrPermissionLoss() {
        val visible = mutableStateOf(true)
        val memory = java.io.File(compose.activity.noBackupFilesDir, "nova-launcher-conversation-v1.enc")
        check(!memory.exists()) { "Offline test requires chat memory to be off" }
        compose.setContent {
            if (visible.value) NovaCompanion(canNavigate = { visible.value }, onDestination = { true })
        }
        val bubble = compose.onNodeWithTag("nova-companion-bubble")
        val input = compose.onNodeWithTag("companion-chat-input")
        fun open() {
            bubble.performClick()
            compose.onNodeWithTag("companion-menu").performClick()
            compose.onNodeWithTag("companion-menu-ai_memory").performScrollTo().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Remember future chats").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("companion-menu").performClick()
        }
        fun sendClock() {
            input.performTextInput("What time is it?")
            compose.onNodeWithTag("companion-chat-send").performClick()
            compose.onNodeWithText("You: What time is it?").performScrollTo().assertIsDisplayed()
        }
        open()
        sendClock()
        bubble.performClick() // manual minimize, not a navigation or protection change
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithText("You: What time is it?").assertDoesNotExist()
        open()
        compose.onNodeWithText("You: What time is it?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Nova: ", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithText("New chat").performScrollTo().performClick()
        bubble.performClick()
        open()
        compose.onNodeWithText("You: What time is it?").assertDoesNotExist()
        sendClock()
        bubble.performClick()
        compose.runOnIdle { visible.value = false }
        bubble.assertDoesNotExist()
        compose.runOnIdle { visible.value = true }
        open()
        compose.onNodeWithText("You: What time is it?").assertDoesNotExist()
        compose.runOnIdle { assertFalse(memory.exists()) }
    }

    @Test fun defaultsOffAndPermissionLossDestroysExpandedState() {
        val optedIn = mutableStateOf(false)
        val foreground = mutableStateOf(true)
        val startSide = mutableStateOf(false)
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
                        onStartSide = startSide.value,
                        onMoveSide = {
                            if (CompanionPolicy.canShow(gate())) startSide.value = !startSide.value
                        },
                    )
                }
            }
        }
        compose.onNodeWithTag("nova-companion-bubble").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-setting").performClick()
        compose.onNodeWithTag("nova-companion-character", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("nova-companion-bubble").assertIsDisplayed().performTouchInput {
            down(Offset(width * .5f, height * .5f))
            up()
        }
        compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        val staleMove = compose.onNodeWithTag("nova-companion-bubble").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions].single { it.label == "Move Companion to other side" }
        compose.runOnIdle { foreground.value = false }
        compose.onNodeWithTag("nova-companion-bubble").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(staleMove.action())
            assertEquals(false, startSide.value)
        }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.runOnIdle { foreground.value = true }
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Open full Ask Nova").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-panel").assertDoesNotExist()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("New reminder").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Reminders & today").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Held messages").performScrollTo().performClick()
        compose.onNodeWithTag("nova-companion-bubble").performClick()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Review messages").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(false, startSide.value)
            assertEquals(listOf(CompanionPolicy.Destination.ASK_NOVA, CompanionPolicy.Destination.NEW_REMINDER, CompanionPolicy.Destination.BRIEFING,
                CompanionPolicy.Destination.HELD, CompanionPolicy.Destination.MESSAGES), routes)
        }
    }
}
