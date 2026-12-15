package uk.co.traynor.privategallery.core.messaging

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ReleaseScreenshots62
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.launcher.WhatsUpSmsComposer
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class WhatsUpSmsComposerTest {
    private val compose = createComposeRule()

    // Match the cover draft review; the security emulator defaults to a desktop-width display.
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule { 375 to 850 }).around(compose)

    @Test fun aDraftRequiresSeparateReviewAndExplicitPhoneAppHandoff() {
        val target = SmsComposeTarget("example.messages", "Phone Messages")
        val handoffs = mutableListOf<Pair<String, String>>()
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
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
        ReleaseScreenshots62.assertHeadingContrast(compose.onNodeWithTag("whats-up-sms-title-area").performScrollTo(), .16f)
        ReleaseScreenshots62.assertHeadingContrast(compose.onNodeWithTag("whats-up-sms-review-title").performScrollTo())
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (instrumentation.targetContext.packageName.endsWith(".hiddenprototype") &&
            InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
            ReleaseScreenshots62.capture(compose.onNodeWithTag("whats-up-sms-composer"), "sms-draft-review-cover")
        }
        compose.onNodeWithText("Open Phone Messages").performClick()
        compose.runOnIdle { assertEquals(listOf("+447700900001" to "Fictional SMS"), handoffs) }
    }
}
