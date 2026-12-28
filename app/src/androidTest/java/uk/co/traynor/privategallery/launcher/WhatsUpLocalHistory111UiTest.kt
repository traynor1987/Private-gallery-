package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.novaColorScheme
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import java.time.LocalDate
import java.time.ZoneId

/** Fictional local assessments only; no provider configured and no gateway route. */
class WhatsUpLocalHistory111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule { method ->
        if (method == "coverLocalRangeRequiresFreshConfirmation") 398 to 880 else 800 to 880
    }).around(compose)

    @Test fun coverLocalRangeRequiresFreshConfirmation() = checkRangeConsent(false)
    @Test fun innerLocalRangeRequiresFreshConfirmation() = checkRangeConsent(true)

    private fun checkRangeConsent(wide: Boolean) {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val row = GuardianInboxRow("today", at(0), GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:fictional"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row, row.copy(id = "older", time = at(10)),
            row.copy(id = "protected", section = GuardianInboxSection.PROTECTED, whatsUpHeld = true,
                assessment = GuardianAssessment.UPSETTING)), false)
        val submitted = mutableListOf<String>()
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            MaterialTheme(colorScheme = novaColorScheme(NovaAppearanceStyle.PREMIUM, true)) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.systemBarsPadding()) {
                CompositionLocalProvider(LocalNovaPremium provides true) {
                WhatsUpHistoryReviewWizard(entries, { true }, { ids, expanded, allowed ->
                    assertTrue(allowed())
                    assertTrue(!expanded)
                    submitted.addAll(ids)
                    LocalHistoryReviewBatch(ids.size, 0, 0)
                }, {})
                }
                }
            }
        }
        captureNovaSystem(if (wide) "whats-up-111-history-inner" else "whats-up-111-history-cover")
        val list = compose.onNodeWithTag("whats-up-local-review-list")
        fun reveal(tag: String): SemanticsNodeInteraction {
            list.performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        reveal("whats-up-history-start").assertIsNotEnabled()
        reveal("whats-up-local-protected").assertIsOff()
        reveal("whats-up-history-consent").performClick().assertIsOn()
        reveal("whats-up-local-range").performClick()
        compose.onNodeWithText("Today").performClick()
        reveal("whats-up-history-count").assertTextContains("1 eligible", substring = true)
        reveal("whats-up-history-consent").assertIsOff()
        reveal("whats-up-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(submitted.isEmpty()) }
        reveal("whats-up-history-consent").performClick()
        reveal("whats-up-history-start").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { submitted.isNotEmpty() }
        compose.runOnIdle { assertEquals(listOf("today"), submitted) }
    }
}
