package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPopup113Test {
    @Test fun sharedPopupOnlyShowsVerifiedLowerPreviewAndExactPracticalAction() {
        val shopping = "Can you pick up some bread?"
        val ordinary = "What are you doing?"
        val lower = CompanionIncomingAnalysis.LOWER
        assertEquals(shopping, lower.popupBody(true, true, shopping))
        assertEquals("Set reminder", lower.popupAction(true))
        assertEquals(ordinary, lower.popupBody(true, false, ordinary))
        assertEquals("View", lower.popupAction(false))
        assertEquals("A message may contain a reminder.", lower.popupBody(false, true, shopping))
        assertEquals("New message · review privately", lower.popupBody(false, false, ordinary))
        assertFalse(lower.popupVisible(false, false))

        // Stale caller data cannot turn a harmful or unconfirmed result into
        // a reminder, or disclose a previously approved message.
        CompanionIncomingAnalysis.values().filter { it != lower }.forEach {
            assertFalse(it.popupBody(true, true, shopping).contains(shopping))
            assertFalse(it.popupAction(true) == "Set reminder")
        }
        assertEquals("Potentially harmful message. Review when ready.",
            CompanionIncomingAnalysis.HARMFUL.popupBody(true, true, shopping))
        assertEquals("Review safely", CompanionIncomingAnalysis.HARMFUL.popupAction(true))
        assertTrue(CompanionIncomingAnalysis.HARMFUL.popupVisible(false, false))
    }
}
