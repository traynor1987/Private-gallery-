package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

class ConversationRecentTrend111Test {
    private val now = 40L * 86_400_000L
    private fun row(id: String, time: Long = now) = GuardianInboxRow(id, time, GuardianInboxSection.READY, 0L)
    private val ordinary = ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL)
    private val kind = ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC)

    @Test fun sparseCloudCoverageNeverMeansNeutral() {
        val rows = (1..398).map { row("$it") }
        val results = (1..8).associate { "$it" to ordinary }
        val trend = conversationRecentTrend(rows, results, now)
        assertTrue(trend.sparseOverall)
        assertNull(trend.score)
        assertNull(trend.needle)
        val inconclusive = rows.associate { it.id to ConversationMessageEvidence(ConversationEvidenceKind.INCONCLUSIVE) }
        assertNull(conversationRecentTrend(rows, inconclusive, now).score)
    }

    @Test fun recentTrendCanRecoverWithoutDeletingCumulativeConcern() {
        val harms = listOf(row("harm", now - 2 * 86_400_000L))
        val before = mapOf("harm" to concerningMessageEvidence(75))
        assertEquals(75, conversationRecentTrend(harms, before, now).score)
        val support = (1..5).map { row("kind-$it") }
        val later = harms + support
        val results = before + support.associate { it.id to kind }
        assertEquals(-50, conversationRecentTrend(later, results, now).score)
        assertEquals(75L, conversationEvidenceTotals(later, results, now).all.points)
        assertEquals(75L, conversationEvidenceTotals(later + harms, results, now).all.points)
        assertEquals(-125, conversationRecentTrend(later, results, now + 6 * 86_400_000L).score)
    }

    @Test fun overlappingLabelsDoNotMultiplyDistinctHarmFamiliesAndBoundsHold() {
        assertEquals(50, weightedConversationHarm(listOf("GUILT", "EMOTIONAL_PRESSURE", "GUILT")))
        assertEquals(100, weightedConversationHarm(listOf("INSULT", "PASSIVE_AGGRESSION", "GUILT", "EMOTIONAL_PRESSURE")))
        assertEquals(0, weightedConversationHarm(listOf("GREETING", "UNKNOWN")))
        val rows = (1..30).map { row("$it") }
        val harmful = rows.associate { it.id to concerningMessageEvidence(75) }
        assertEquals(500, conversationRecentTrend(rows, harmful, now).score)
        assertEquals(2250L, conversationEvidenceTotals(rows, harmful, now).all.points)
        assertEquals(-500, conversationRecentTrend(rows, rows.associate { it.id to kind }, now).score)
    }
}
