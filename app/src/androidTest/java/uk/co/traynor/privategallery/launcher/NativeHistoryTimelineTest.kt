package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.messaging.*
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class NativeHistoryTimelineTest {
    private val compose = createComposeRule()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule { 398 to 880 }).around(compose)

    @Test fun mixedTimelinePreservesScopeAndRevealRequiresExactOwnerAction() {
        val scope = NativeSmsThreadKey(20, 7)
        val sms = listOf(
            NativeSmsRecord(8, 20, "+447700900001", "Synthetic older text", 8_000, 7, 1, 0),
            NativeSmsRecord(9, 20, "+447700900002", "Synthetic newer text", 12_000, 7, 1, 0),
            NativeSmsRecord(10, 20, null, "Other SIM", 20_000, 8, 1, 0),
            NativeSmsRecord(11, 21, null, "Other thread", 21_000, 7, 1, 0),
        )
        val mms = listOf(NativeMmsRecord(NativeMmsCursor(10, 9), 1, NativeMmsKind.RETRIEVED, null))
        val timeline = nativeHistoryTimeline(scope, sms, mms)
        assertEquals(listOf("sms-9", "mms-9", "sms-8"), timeline.map { it.key.stableId })
        assertFalse(timeline.toString().contains("Synthetic"))
        assertEquals(listOf("mms-9", "sms-8"),
            nativeHistoryTimeline(scope, sms + sms[1], mms).map { it.key.stableId })
        val owner = mutableStateOf(true)
        val revealed = mutableStateOf<Long?>(null)
        val chosen = mutableListOf<Long>()
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
                val currentOwner = owner.value
                val currentReveal = revealed.value
                LazyColumn(Modifier.fillMaxSize()) {
                    nativeHistoryTimelineItems(timeline, false, currentReveal, { currentOwner },
                        onToggleSms = { revealed.value = if (revealed.value == it) null else it },
                        onReviewMms = { chosen += it; revealed.value = null })
                }
            }
        }
        val first = compose.onNodeWithTag("native-history-sms-9")
        val middle = compose.onNodeWithTag("native-history-mms-9")
        val last = compose.onNodeWithTag("native-history-sms-8")
        first.assertIsDisplayed()
        middle.assertIsDisplayed()
        last.assertIsDisplayed()
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top < middle.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(middle.fetchSemanticsNode().boundsInRoot.top < last.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText("Synthetic newer text").assertDoesNotExist()
        compose.onNodeWithText("Other SIM").assertDoesNotExist()
        compose.onNodeWithText("Other thread").assertDoesNotExist()
        compose.onNodeWithTag("native-history-sms-reveal-9").performClick()
        compose.onNodeWithText("Synthetic newer text").assertIsDisplayed()
        compose.onNodeWithText("Synthetic older text").assertDoesNotExist()
        compose.onNodeWithTag("native-history-mms-review-9").performClick()
        compose.runOnIdle { assertEquals(listOf(9L), chosen) }
        compose.onNodeWithText("Synthetic newer text").assertDoesNotExist()
        compose.runOnIdle { owner.value = false }
        compose.onNodeWithTag("native-history-sms-reveal-9").assertIsNotEnabled()
        compose.onNodeWithTag("native-history-mms-review-9").assertIsNotEnabled()
    }
}
