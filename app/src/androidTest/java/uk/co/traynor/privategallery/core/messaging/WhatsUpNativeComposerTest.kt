package uk.co.traynor.privategallery.core.messaging

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ReleaseScreenshots62
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.launcher.WhatsUpCarrierMmsReview
import uk.co.traynor.privategallery.launcher.WhatsUpNativeComposer
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class WhatsUpNativeComposerTest {
    private val compose = createComposeRule()

    @get:Rule
    val rules = RuleChain.outerRule(BrowserViewportRule {
        if (it == "coverDarkReviewRequiresExplicitSend") 398 to 880 else 760 to 440
    }).around(compose)

    @Test fun coverDarkReviewRequiresExplicitSend() {
        val submitted = mutableListOf<Triple<String, String, Int>>()
        var approval: (() -> Boolean)? = null
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
                WhatsUpNativeComposer(listOf(NativeSmsSim(7, 0, "Fictional SIM")), false, { true }, emptyList(), null,
                    onSend = { draft, approved ->
                        assertTrue(approved())
                        approval = approved
                        submitted += Triple(draft.recipient, draft.message, draft.subscriptionId)
                        null
                    }, onClose = {})
            }
        }
        compose.onNodeWithText("Review message").performScrollTo().assertIsNotEnabled()
        fillReview()
        compose.runOnIdle { assertTrue(submitted.isEmpty()) }
        capture("native-sms-review-cover-dark")
        compose.onNodeWithTag("native-compose-send").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(Triple("+447700900001", "Fictional native SMS", 7)), submitted)
            assertFalse(checkNotNull(approval)())
        }
    }

    @Test fun innerLightReviewDoesNotSubstituteAnotherSim() {
        val sims = mutableStateOf(listOf(NativeSmsSim(7, 0, "Fictional SIM"), NativeSmsSim(8, 1, "Second SIM")))
        compose.setContent {
            PrivateGalleryTheme(AppTheme.LIGHT, useSystemAppearanceMode = false) {
                WhatsUpNativeComposer(sims.value, false, { true }, emptyList(), null,
                    onSend = { _, _ -> error("The selected SIM was removed.") }, onClose = {})
            }
        }
        compose.onNodeWithTag("native-compose-sim-7").performScrollTo().performClick()
        fillReview()
        capture("native-sms-review-inner-light")
        compose.runOnIdle { sims.value = sims.value.drop(1) }
        compose.onNodeWithText("The selected SIM is unavailable.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("native-compose-send").performScrollTo().assertIsNotEnabled()
    }

    @Test fun carrierMmsReviewKeepsTheReadersWindowFocusedUntilConfirmation() {
        val downloaded = mutableStateOf(false)
        var confirmations = 0
        var cancellations = 0
        lateinit var readerView: android.view.View
        compose.setContent {
            val view = LocalView.current
            SideEffect { readerView = view }
            WhatsUpCarrierMmsReview(7, downloaded.value, onCancel = { cancellations++ },
                onConfirm = { confirmations++ })
        }
        compose.onNodeWithText("SIM account 7").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(readerView.hasWindowFocus())
            assertEquals(0, confirmations)
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertEquals(1, cancellations)
            assertEquals(0, confirmations)
            downloaded.value = true
        }
        compose.onNodeWithText("Add MMS to Android inbox?").assertIsDisplayed()
        compose.onNodeWithText("Add to inbox").performClick()
        compose.runOnIdle {
            assertTrue(readerView.hasWindowFocus())
            assertEquals(1, confirmations)
        }
    }

    private fun fillReview() {
        compose.onNodeWithTag("native-compose-recipient").performScrollTo().performTextInput("+447700900001")
        compose.onNodeWithTag("native-compose-message").performScrollTo().performTextInput("Fictional native SMS")
        compose.onNodeWithText("Review message").performScrollTo().performClick()
        compose.onNodeWithText("To +447700900001").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("native-compose-reviewed-message").assertIsDisplayed()
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
            ReleaseScreenshots62.capture(compose.onRoot(), name)
        }
    }
}
