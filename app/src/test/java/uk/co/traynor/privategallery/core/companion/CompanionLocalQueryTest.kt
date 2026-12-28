package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test

class CompanionLocalQueryTest {
    @Test fun localQuestionsAndRefreshNeverNeedCloudRouting() {
        assertEquals(CompanionLocalIntent.MESSAGES, CompanionLocalQuery.intent("Any messages?", null))
        assertEquals(CompanionLocalIntent.MISSED, CompanionLocalQuery.intent("What have I missed?", null))
        assertEquals(CompanionLocalIntent.TODAY, CompanionLocalQuery.intent("What's happening today?", null))
        assertEquals(CompanionLocalIntent.REMINDERS, CompanionLocalQuery.intent("What reminders do I have?", null))
        assertEquals(CompanionLocalIntent.MESSAGES, CompanionLocalQuery.intent("Now?", CompanionLocalIntent.MESSAGES))
        assertNull(CompanionLocalQuery.intent("Now?", null))
        assertNull(CompanionLocalQuery.intent("Tell me a story", null))
    }
    @Test fun unavailableIsNotAFalseZeroAndCountsRefresh() {
        assertTrue(CompanionLocalQuery.messages(null).contains("unavailable"))
        assertFalse(CompanionLocalQuery.messages(null).contains("0 eligible"))
        assertTrue(CompanionLocalQuery.messages(0).contains("0 eligible"))
        assertTrue(CompanionLocalQuery.messages(2).contains("2 eligible"))
        assertTrue(CompanionLocalQuery.messages(1).contains("1 eligible"))
        assertTrue(CompanionLocalQuery.notifications(null).contains("unavailable"))
    }
}
