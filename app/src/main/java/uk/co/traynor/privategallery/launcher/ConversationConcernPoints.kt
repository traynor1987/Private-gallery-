package uk.co.traynor.privategallery.launcher

/** A provisional, non-clinical evidence score. Neutral or unassessed messages
 * contribute zero, never dilute prior points, and a privacy hold is not evidence.
 * Multiple tags on a single message do not multiply its severity. */
internal fun conversationConcernPoints(patterns: Collection<String>): Int =
    patterns.maxOfOrNull { pattern ->
        when (pattern) {
            "THREAT", "COERCION" -> 75
            "INSULT", "GASLIGHTING", "EMOTIONAL_PRESSURE", "BLAME_SHIFTING" -> 50
            "GUILT", "REPEATED_DEMAND", "BOUNDARY_PRESSURE", "PASSIVE_AGGRESSION", "REPEATED_CONTACT" -> 25
            else -> 0
        }
    } ?: 0

internal fun conversationConcernTotal(messages: Iterable<Collection<String>>): Long =
    messages.sumOf { conversationConcernPoints(it).toLong() }



internal data class ConcernPeriod(val points: Long, val concerning: Int)
internal data class ConversationEvidenceTotals(
    val retained: Int, val cloudReviewed: Int, val all: ConcernPeriod,
    val last7: ConcernPeriod, val previous7: ConcernPeriod, val last30: ConcernPeriod,
)

/** Each unique capture contributes its strongest evidence once. A cloud reassessment replaces
 * the provisional local score, but never an explicit owner's decision. Weeks use elapsed time. */
internal fun conversationEvidenceTotals(
    messages: List<uk.co.traynor.privategallery.core.guardian.GuardianInboxRow>,
    cloudPoints: Map<String, Int>, nowMillis: Long,
): ConversationEvidenceTotals {
    val rows = messages.distinctBy { it.id }
    val points = rows.map { row ->
        val assessed = if (row.assessmentReason == uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason.CONCERNING_CUE &&
            row.assessment == uk.co.traynor.privategallery.core.guardian.GuardianAssessment.UPSETTING)
            conversationConcernPoints(row.patterns.orEmpty().map { it.name }) else 0
        val local = if (row.localHistoryReviewSaved) row.localHistoryConcernPoints else assessed
        row.time to when (row.ownerLabel) {
            uk.co.traynor.privategallery.core.guardian.GuardianAssessment.LOW_RISK -> 0
            uk.co.traynor.privategallery.core.guardian.GuardianAssessment.UPSETTING -> maxOf(assessed, local)
            else -> cloudPoints[row.id] ?: local
        }
    }
    val day = 86_400_000L
    fun period(start: Long, end: Long): ConcernPeriod {
        val available = points.filter { it.first >= start && it.first < end }.map { it.second }
        return ConcernPeriod(available.sumOf { it.toLong() }, available.count { it > 0 })
    }
    return ConversationEvidenceTotals(rows.size, rows.count { it.id in cloudPoints },
        ConcernPeriod(points.sumOf { it.second.toLong() }, points.count { it.second > 0 }),
        period(nowMillis - day * 7, nowMillis + 1), period(nowMillis - day * 14, nowMillis - day * 7),
        period(nowMillis - day * 30, nowMillis + 1))
}
