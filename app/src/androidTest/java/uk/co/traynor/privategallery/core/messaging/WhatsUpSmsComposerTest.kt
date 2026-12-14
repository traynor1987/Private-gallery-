package uk.co.traynor.privategallery.core.messaging

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.launcher.WhatsUpSmsComposer

class WhatsUpSmsComposerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aDraftRequiresSeparateReviewAndExplicitPhoneAppHandoff() {
        val target = SmsComposeTarget("example.messages", "Phone Messages")
        val handoffs = mutableListOf<Pair<String, String>>()
        compose.setContent {
            MaterialTheme {
                WhatsUpSmsComposer(target, onOpenMessages = { draft, app ->
                    assertEquals(target, app)
                    handoffs += draft.recipient to draft.message
                    null
                }, onClose = {})
            }
        }
        compose.onNodeWithText("Review draft").assertIsNotEnabled()
        compose.onNodeWithTag("whats-up-sms-recipient").performTextInput("+447700900001")
        compose.onNodeWithTag("whats-up-sms-message").performTextInput("Fictional SMS")
        compose.onNodeWithText("Review draft").performClick()
        compose.runOnIdle { assertEquals(0, handoffs.size) }
        compose.onNodeWithText("To +447700900001").assertExists()
        compose.onNodeWithText("Open Phone Messages").performClick()
        compose.runOnIdle { assertEquals(listOf("+447700900001" to "Fictional SMS"), handoffs) }
    }
}
