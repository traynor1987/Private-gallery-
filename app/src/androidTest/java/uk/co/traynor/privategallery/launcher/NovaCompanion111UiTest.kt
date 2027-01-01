package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.novaColorScheme
import java.time.LocalDate
import java.time.LocalTime

/** Synthetic UI fixture. Only the existing on-device clock command is sent; no
 * provider request, notification body, real account or reminder write. */
class NovaCompanion111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 800 to 880 else 398 to 880
    }).around(compose)

    @Test fun coverBottomPanelKeepsComposerPinnedAndRestoresBubble() = checkPanel("cover")
    @Test fun innerBottomPanelKeepsComposerPinnedAndRestoresBubble() = checkPanel("inner")

    private fun checkPanel(display: String) {
        check(!java.io.File(compose.activity.noBackupFilesDir, "nova-launcher-conversation-v1.enc").exists()) {
            "Synthetic test requires chat memory to be off"
        }
        val routes = mutableListOf<String>()
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            MaterialTheme(colorScheme = novaColorScheme(NovaAppearanceStyle.PREMIUM, true)) {
                Box(Modifier.fillMaxSize().testTag("companion-fixture")) {
                    NovaCompanion(canNavigate = { true }, onDestination = { routes.add(it.name) })
                }
            }
        }
        val bubble = compose.onNodeWithTag("nova-companion-bubble")
        val before = bubble.fetchSemanticsNode().boundsInRoot
        bubble.performClick()
        val panel = compose.onNodeWithTag("nova-companion-panel").assertIsDisplayed()
        val root = compose.onNodeWithTag("companion-fixture").fetchSemanticsNode().boundsInRoot
        val bounds = panel.fetchSemanticsNode().boundsInRoot
        // Cover fills nearly all width, and inner also centers a responsive card.
        assertTrue(bounds.width >= root.width * if (display == "cover") .8f else .65f)
        assertTrue(bounds.bottom >= root.bottom - root.height * .08f)
        val input = compose.onNodeWithTag("companion-chat-input").assertIsDisplayed()
        val send = compose.onNodeWithTag("companion-chat-send").assertIsDisplayed()
        compose.onNodeWithTag("companion-voice-input").assertIsDisplayed()
        val composerY = input.fetchSemanticsNode().boundsInRoot.center.y
        compose.onNodeWithText("Remember future chats").assertDoesNotExist()
        compose.onNodeWithTag("companion-menu").performClick()
        compose.onNodeWithText("Remember future chats").assertDoesNotExist()
        compose.onNodeWithText("Notifications").assertDoesNotExist()
        compose.onNodeWithTag("companion-menu-permissions").performScrollTo().performClick()
        // Local read grants are not approval for cloud disclosure.
        compose.onNodeWithText("Local data access · independent of message AI sharing consent").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Local data access · never sent to AI").assertDoesNotExist()
        compose.onNodeWithTag("companion-menu-back").performScrollTo().performClick()
        compose.onNodeWithTag("companion-menu-ai_memory").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Remember future chats").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Message AI · captured context sharing").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Automatic notification analysis has its own consent.", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Revoke message AI permission").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("companion-menu-back").performScrollTo().performClick()
        compose.onNodeWithTag("companion-menu-tools").performScrollTo().performClick()
        compose.onNodeWithText("Notifications").performScrollTo().assertIsDisplayed()
        assertEquals(composerY, input.fetchSemanticsNode().boundsInRoot.center.y, 1f)
        send.assertIsDisplayed()
        compose.onNodeWithTag("companion-menu").performClick()
        // Keyboard may resize the panel; compose input and send remain visible.
        input.performClick()
        fun keyboardTop(): Int = compose.runOnIdle {
            val window = compose.activity.window
            val insets = window.decorView.rootWindowInsets
            val ime = android.view.WindowInsets.Type.ime()
            if (insets != null && insets.isVisible(ime) && insets.getInsets(ime).bottom > 0)
                window.windowManager.currentWindowMetrics.bounds.bottom - insets.getInsets(ime).bottom
            else -1
        }
        compose.waitUntil(10_000) { keyboardTop() > 0 }
        input.performTextInput("What time is it?")
        send.assertIsDisplayed().performClick()
        compose.onNodeWithText("You: What time is it?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Nova: ", substring = true).performScrollTo().assertIsDisplayed()
        input.performClick()
        // A system pan can leave Compose root coordinates looking correct.
        // Check the actual screen position after the IME animation as well.
        val decor = compose.activity.window.decorView
        fun screenY(): Int = compose.runOnIdle {
            val location = IntArray(2)
            decor.getLocationOnScreen(location)
            location[1]
        }
        compose.waitUntil(10_000) {
            val edge = keyboardTop()
            val box = panel.fetchSemanticsNode().boundsInWindow
            val y = screenY()
            edge > 0 && box.top + y >= 0 && edge - (box.bottom + y) in 0f..48f
        }
        captureNovaSystem("nova-111-companion-$display-chat")
        val edge = keyboardTop()
        val y = screenY()
        for (node in listOf(compose.onNodeWithTag("companion-minimize"),
                compose.onNodeWithText("Nova: ", substring = true), input, send)) {
            val rect = node.assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            assertTrue("Visible chat control above keyboard: $rect offset $y edge $edge",
                rect.top + y >= 0 && rect.bottom + y <= edge && rect.height > 0)
        }
        compose.onNodeWithTag("companion-minimize").performClick()
        panel.assertDoesNotExist()
        compose.waitForIdle()
        val after = bubble.fetchSemanticsNode().boundsInRoot
        assertEquals(before.center.x, after.center.x, 1f)
        assertEquals(before.center.y, after.center.y, 1f)
        bubble.performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("You: What time is it?").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("You: What time is it?").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertTrue(routes.isEmpty()) }
    }

    @Test fun coverEditableReminderNeverClaimsSaveBeforeConfirmation() {
        val due = LocalDate.now().plusDays(2)
        val draft = CompanionReminderDraft("Pick up milk", due, LocalTime.of(12, 30))
        val permitted = mutableStateOf(true)
        val confirmations = mutableListOf<CompanionReminderDraft>()
        var dismissed = false
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            MaterialTheme(colorScheme = novaColorScheme(NovaAppearanceStyle.PREMIUM, true)) {
                androidx.compose.material3.Surface(Modifier.systemBarsPadding()) {
                CompanionScheduleForm(draft, canConfirm = { permitted.value }, onConfirm = {
                    confirmations.add(it)
                    false  // No authenticated transition permitted in fixture.
                }, cancel = { dismissed = true })
                }
            }
        }
        compose.onNodeWithText("Pick up milk").assertIsDisplayed()
        compose.onNodeWithText("Nothing saved yet.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Edit").performClick()
        compose.onNodeWithTag("companion-reminder-title").performTextReplacement("Pick up a loaf")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Pick up a loaf").assertIsDisplayed()
        captureNovaSystem("nova-111-companion-reminder")
        compose.runOnIdle { permitted.value = false }
        compose.onNodeWithTag("companion-confirm-reminder").assertIsNotEnabled()
        compose.runOnIdle { permitted.value = true }
        compose.onNodeWithTag("companion-confirm-reminder").performClick()
        compose.onNodeWithText("Could not open secure confirmation. Nothing was saved.").assertIsDisplayed()
        compose.onNodeWithText("Dismiss").performClick()
        compose.runOnIdle {
            assertEquals(1, confirmations.size)
            assertEquals("Pick up a loaf", confirmations.single().title)
            assertTrue(dismissed)
        }
    }
}
