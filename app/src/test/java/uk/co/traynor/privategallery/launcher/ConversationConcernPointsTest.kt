package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.*

class ConversationConcernPointsTest {
    @Test fun neutralConversationNeverDilutesEvidence() {
        val one = listOf(listOf("INSULT"))
        assertEquals(50L, conversationConcernTotal(one))
        assertEquals(50L, conversationConcernTotal(one + List(100) { emptyList<String>() }))
        assertEquals(0L, conversationConcernTotal(List(100) { emptyList<String>() }))
    }
    @Test fun strongestCueWinsAndUnknownTagsAreNotPoints() {
        assertEquals(75, conversationConcernPoints(listOf("THREAT", "INSULT", "GUILT")))
        assertEquals(25, conversationConcernPoints(listOf("PASSIVE_AGGRESSION")))
        assertEquals(0, conversationConcernPoints(listOf("GREETING", "SHOPPING", "UNKNOWN")))
    }

    @Test fun entireHistoryAndWeekTrendsUseSavedEvidenceOnlyOnce() {
        val day = 86_400_000L
        val now = 40 * day
        val base = GuardianInboxRow("recent", now - day, GuardianInboxSection.READY, 0L,
            localHistoryReviewSaved = true, localHistoryConcernPoints = 75)
        val previous = base.copy(id = "previous", time = now - 8 * day)
        val old = base.copy(id = "old", time = now - 35 * day)
        val neutral = base.copy(id = "neutral", localHistoryConcernPoints = 0)
        val rows = listOf(base, previous, old, neutral, old) +
            (0 until 1700).map { neutral.copy(id = "normal-$it") }
        val totals = conversationEvidenceTotals(rows,
            mapOf("recent" to 50, "previous" to 0, "old" to 25), now)
        assertEquals(1704, totals.retained)
        assertEquals(3, totals.cloudReviewed)
        assertEquals(75L, totals.all.points)
        assertEquals(2, totals.all.concerning)
        assertEquals(50L, totals.last7.points)
        assertEquals(0L, totals.previous7.points)
        assertEquals(50L, totals.last30.points)
    }
}
