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
        assertEquals(50, conversationConcernPoints(listOf("HOSTILE_COMMAND")))
        assertEquals(0, conversationConcernPoints(listOf("GREETING", "SHOPPING", "UNKNOWN")))
    }

    @Test fun entireHistoryAndWeekTrendsUseSavedEvidenceOnlyOnce() {
        val day = 86_400_000L
        val now = 40 * day
        val base = GuardianInboxRow("recent", now - day, GuardianInboxSection.READY, 0L,
            localHistoryReviewSaved = true, localHistoryConcernPoints = 75, localHistoryAssessment = GuardianAssessment.UPSETTING)
        val previous = base.copy(id = "previous", time = now - 8 * day)
        val old = base.copy(id = "old", time = now - 35 * day)
        val neutral = base.copy(id = "neutral", localHistoryConcernPoints = 0, localHistoryAssessment = GuardianAssessment.LOW_RISK)
        val rows = listOf(base, previous, old, neutral, old) +
            (0 until 1700).map { neutral.copy(id = "normal-$it") }
        val totals = conversationEvidenceTotals(rows,
            mapOf("recent" to concerningMessageEvidence(50), "previous" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL), "old" to concerningMessageEvidence(25)), now)
        assertEquals(1704, totals.retained)
        assertEquals(3, totals.cloudReviewed)
        assertEquals(75L, totals.all.points)
        assertEquals(2, totals.all.concerning)
        assertEquals(50L, totals.last7.points)
        assertEquals(0L, totals.previous7.points)
        assertEquals(50L, totals.last30.points)
    }
    @Test fun actualEvidenceSeparatesEmpatheticNeutralConcernHarmAndUnknown() {
        val now = 1000L
        val row = GuardianInboxRow("base", now, GuardianInboxSection.READY, 0L)
        val rows = (1..6).map { row.copy(id = it.toString()) }
        val evidence = mapOf(
            "1" to ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC),
            "2" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL),
            "3" to concerningMessageEvidence(75, uncertain = true),
            "4" to concerningMessageEvidence(75),
            "5" to ConversationMessageEvidence(ConversationEvidenceKind.INCONCLUSIVE),
        )
        val totals = conversationEvidenceTotals(rows, evidence, now)
        assertEquals(5, totals.reviewed)
        ConversationEvidenceKind.entries.forEach { assertEquals(1, totals.count(it)) }
        assertEquals(100L, totals.all.points)
        assertEquals(25L, totals.cautionPoints)
        assertEquals(75L, totals.harmfulPoints)
        val many = (1..1700).map { row.copy(id = "normal-$it", assessment = GuardianAssessment.LOW_RISK,
            assessmentReason = GuardianAssessmentReason.ROUTINE) }
        val extended = conversationEvidenceTotals(rows + many, evidence, now)
        assertEquals(totals.all, extended.all)
        assertEquals(totals.cautionPoints, extended.cautionPoints)
        assertEquals(totals.harmfulPoints, extended.harmfulPoints)
    }

    @Test fun privacyHoldAndOwnerLabelAloneAreNotAnalysedHarm() {
        val row = GuardianInboxRow("held", 0L, GuardianInboxSection.PROTECTED, 100L,
            ownerLabel = GuardianAssessment.UPSETTING, whatsUpHeld = true)
        val totals = conversationEvidenceTotals(listOf(row), emptyMap(), 0L)
        assertEquals(0, totals.reviewed)
        assertEquals(0L, totals.all.points)
        assertEquals(1, totals.count(ConversationEvidenceKind.UNASSESSED))
    }
    @Test fun contradictoryCloudDoesNotEraseKnownLocalCueOrClaimSafety() {
        val row = GuardianInboxRow("local-harm", 0L, GuardianInboxSection.PROTECTED, 0L,
            assessment = GuardianAssessment.UPSETTING, assessmentReason = GuardianAssessmentReason.CONCERNING_CUE,
            patterns = setOf(NovaBrainPattern.HOSTILE_COMMAND))
        val cloud = ScopedMessageAdvisory(uk.co.traynor.privategallery.core.brain.CloudLesson(
            "LOW_RISK", listOf("INSULT"), "LOW", "Synthetic conflicting advisory", null), setOf("EMPATHETIC"))
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE, cloud.conversationEvidence().kind)
        val totals = conversationEvidenceTotals(listOf(row), mapOf(row.id to cloud.conversationEvidence()), 0L)
        assertEquals(50L, totals.all.points)
        assertEquals(1, totals.count(ConversationEvidenceKind.HARMFUL))
        assertEquals(1, totals.cloudReviewed)
    }

    @Test fun legacyHintOnlyAndMalformedSavedAssessmentCannotCreateHarmPoints() {
        val row = GuardianInboxRow("old", 0L, GuardianInboxSection.PENDING, 0L,
            localHistoryPatterns = setOf(NovaBrainPattern.THREAT))
        assertEquals(ConversationEvidenceKind.UNASSESSED, localConversationEvidence(row).kind)
        assertEquals(0, localConversationEvidence(row.copy(localHistoryReviewSaved = true,
            localHistoryConcernPoints = 75)).points)
    }
    @Test fun spectrumNeedleNeverDilutesConcernAndDoesNotInventSafeCentre() {
        val unknown = GuardianInboxRow("unassessed", 0L, GuardianInboxSection.PENDING, 0L)
        val neutral = unknown.copy(id = "ordinary", assessment = GuardianAssessment.LOW_RISK,
            assessmentReason = GuardianAssessmentReason.ROUTINE)
        fun totals(rows: List<GuardianInboxRow>, cloud: Map<String, ConversationMessageEvidence> = emptyMap()) =
            conversationEvidenceTotals(rows, cloud, 0L)
        assertEquals(null, conversationSpectrumPosition(totals(listOf(unknown))))
        assertEquals(null, conversationSpectrumPosition(totals(listOf(unknown), mapOf(unknown.id to ConversationMessageEvidence(ConversationEvidenceKind.INCONCLUSIVE)))))
        assertEquals(.5f, conversationSpectrumPosition(totals(listOf(neutral))))
        val empathy = mapOf(unknown.id to ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC))
        assertEquals(.4f, conversationSpectrumPosition(totals(listOf(unknown), empathy)))
        val harmful = unknown.copy(id = "harm", assessment = GuardianAssessment.UPSETTING,
            assessmentReason = GuardianAssessmentReason.CONCERNING_CUE, patterns = setOf(NovaBrainPattern.THREAT))
        val before = conversationSpectrumPosition(totals(listOf(harmful)))
        assertEquals(.875f, before)
        val ordinary = (1..1700).map { neutral.copy(id = "normal-$it") }
        assertEquals(before, conversationSpectrumPosition(totals(listOf(harmful, unknown) + ordinary, empathy)))
        val additional = harmful.copy(id = "another-harm")
        assertEquals(1f, conversationSpectrumPosition(totals(listOf(harmful, additional, unknown) + ordinary, empathy)))
    }
}
