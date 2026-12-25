package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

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
}
