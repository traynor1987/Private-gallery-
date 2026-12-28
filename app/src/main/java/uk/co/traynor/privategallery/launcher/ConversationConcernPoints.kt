package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory

/** Strongest observed cue once per message; no ordinary message subtracts concern. */
internal fun conversationConcernPoints(patterns: Collection<String>): Int =
    patterns.maxOfOrNull { pattern ->
        when (pattern) {
            "THREAT", "COERCION" -> 75
            "INSULT", "HOSTILE_COMMAND", "GASLIGHTING", "EMOTIONAL_PRESSURE", "BLAME_SHIFTING" -> 50
            "GUILT", "REPEATED_DEMAND", "BOUNDARY_PRESSURE", "PASSIVE_AGGRESSION", "REPEATED_CONTACT" -> 25
            else -> 0
        }
    } ?: 0

internal fun conversationConcernTotal(messages: Iterable<Collection<String>>): Long =
    messages.sumOf { conversationConcernPoints(it).toLong() }

internal enum class ConversationEvidenceKind(val label: String) {
    EMPATHETIC("Empathetic"), NEUTRAL("Neutral"), CAUTION("Possible concern"), HARMFUL("Potentially harmful"),
    INCONCLUSIVE("Inconclusive"), UNASSESSED("Not analysed"),
}

/** Deliberately aggregate-safe: no message text, summary, pattern names or identity. */
internal data class ConversationMessageEvidence(
    val kind: ConversationEvidenceKind,
    val points: Int = 0,
    // Trend may combine independent cue families, not overlapping labels; cumulative
    // history retains the conservative strongest-cue-per-message accounting.
    val trendPoints: Int = points,
)

/** Distinct wording families count at most once per message. Overlapping tags
 * (e.g. guilt/emotional pressure) are not independent evidence of separate acts. */
internal fun weightedConversationHarm(patterns: Collection<String>): Int {
    val families = listOf(
        setOf("THREAT", "COERCION"),
        setOf("INSULT", "HOSTILE_COMMAND", "PASSIVE_AGGRESSION"),
        setOf("GASLIGHTING", "BLAME_SHIFTING"),
        setOf("EMOTIONAL_PRESSURE", "GUILT"),
        setOf("REPEATED_DEMAND", "BOUNDARY_PRESSURE", "REPEATED_CONTACT"),
    )
    val tags = patterns.toSet()
    return families.sumOf { family -> conversationConcernPoints(tags.intersect(family)) }.coerceAtMost(150)
}

private val unassessed = ConversationMessageEvidence(ConversationEvidenceKind.UNASSESSED)
private val neutral = ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL)
private val inconclusive = ConversationMessageEvidence(ConversationEvidenceKind.INCONCLUSIVE)

internal fun concerningMessageEvidence(points: Int, uncertain: Boolean = false): ConversationMessageEvidence = when {
    points <= 0 -> inconclusive
    uncertain || points < 50 -> ConversationMessageEvidence(ConversationEvidenceKind.CAUTION, minOf(points, 25))
    else -> ConversationMessageEvidence(ConversationEvidenceKind.HARMFUL, minOf(points, 75))
}

/** LOW_RISK is routine/neutral, not evidence of empathy. Green requires the explicit
 * empathetic model tag with no contrary cue and not high uncertainty. Legacy results
 * never get reinterpreted as empathetic and no message content is inspected here. */
internal fun ScopedMessageAdvisory.conversationEvidence(): ConversationMessageEvidence {
    val points = conversationConcernPoints(lesson.patterns)
    return when {
        lesson.assessment == "LOW_RISK" -> when {
            lesson.uncertainty == "HIGH" || points > 0 -> inconclusive
            "EMPATHETIC" in intents && points == 0 -> ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC)
            else -> neutral
        }
        points > 0 -> {
            val uncertain = lesson.assessment == "UNCERTAIN" || lesson.uncertainty == "HIGH"
            concerningMessageEvidence(points, uncertain).copy(
                trendPoints = if (uncertain) minOf(points, 25) else maxOf(points, weightedConversationHarm(lesson.patterns)))
        }
        else -> inconclusive
    }
}

internal fun localConversationEvidence(row: GuardianInboxRow): ConversationMessageEvidence {
    val assessed = when {
        row.assessment == GuardianAssessment.UPSETTING && row.assessmentReason == GuardianAssessmentReason.CONCERNING_CUE ->
            concerningMessageEvidence(conversationConcernPoints(row.patterns.orEmpty().map { it.name })).let { result ->
                result.copy(trendPoints = maxOf(result.points, weightedConversationHarm(row.patterns.orEmpty().map { it.name })))
            }
        row.assessment == GuardianAssessment.LOW_RISK && (row.assessmentReason != null || (row.localModelVersion ?: 0) in 1..2) -> neutral
        row.assessment != null && (row.assessmentReason != null || (row.localModelVersion ?: 0) in 1..2) -> inconclusive
        else -> unassessed
    }
    val local = if (row.localHistoryReviewSaved) when {
        row.localHistoryConcernPoints > 0 && row.localHistoryAssessment == GuardianAssessment.UPSETTING ->
            concerningMessageEvidence(row.localHistoryConcernPoints)
        row.localHistoryAssessment == GuardianAssessment.LOW_RISK -> neutral
        else -> inconclusive
    } else assessed
    return when (row.ownerLabel) {
        GuardianAssessment.LOW_RISK -> if (local.kind == ConversationEvidenceKind.UNASSESSED) local else neutral
        GuardianAssessment.UPSETTING -> if (assessed.points > local.points) assessed else if (local.points > 0) local else if (local.kind == ConversationEvidenceKind.UNASSESSED) local else inconclusive
        else -> local
    }
}

internal fun conversationMessageEvidence(row: GuardianInboxRow, cloud: ConversationMessageEvidence?): ConversationMessageEvidence {
    val local = localConversationEvidence(row)
    return when (row.ownerLabel) {
        GuardianAssessment.LOW_RISK -> if (local.kind == ConversationEvidenceKind.UNASSESSED && cloud == null) local else neutral
        GuardianAssessment.UPSETTING -> if (local.kind == ConversationEvidenceKind.UNASSESSED && cloud != null) inconclusive else local
        else -> when {
            cloud == null || cloud.kind == ConversationEvidenceKind.UNASSESSED -> local
            cloud.kind == ConversationEvidenceKind.INCONCLUSIVE && local.points > 0 -> local
            else -> cloud
        }
    }
}

internal data class ConcernPeriod(val points: Long, val concerning: Int)
internal data class ConversationEvidenceTotals(
    val retained: Int, val cloudReviewed: Int, val all: ConcernPeriod,
    val last7: ConcernPeriod, val previous7: ConcernPeriod, val last30: ConcernPeriod,
    val counts: Map<ConversationEvidenceKind, Int>, val cautionPoints: Long, val harmfulPoints: Long,
) {
    fun count(kind: ConversationEvidenceKind): Int = counts[kind] ?: 0
    val reviewed: Int get() = retained - count(ConversationEvidenceKind.UNASSESSED)
}

/** Needle position on the owner-facing spectrum, 0 = empathetic, .5 = neutral,
 * 1 = harmful. Harm always has priority; neither empathy nor ordinary traffic
 * can subtract or average away concern points. Null means no classified evidence. */
internal fun conversationSpectrumPosition(totals: ConversationEvidenceTotals): Float? = when {
    totals.all.points > 0 -> .5f + .5f * (totals.all.points.coerceAtMost(100L) / 100f)
    totals.count(ConversationEvidenceKind.EMPATHETIC) > 0 -> .5f - .5f *
        (totals.count(ConversationEvidenceKind.EMPATHETIC).coerceAtMost(5) / 5f)
    totals.count(ConversationEvidenceKind.NEUTRAL) > 0 -> .5f
    else -> null
}

/** Cloud result replaces provisional local result once per capture, not owner decisions.
 * Periods use elapsed time. Concern is a sum, not an average or relationship diagnosis. */
internal fun conversationEvidenceTotals(
    messages: List<GuardianInboxRow>,
    cloudEvidence: Map<String, ConversationMessageEvidence>, nowMillis: Long,
): ConversationEvidenceTotals {
    val rows = messages.distinctBy { it.id }
    val evidence = rows.map { row -> row.time to conversationMessageEvidence(row, cloudEvidence[row.id]) }
    val day = 86_400_000L
    fun period(start: Long, end: Long): ConcernPeriod {
        val available = evidence.filter { it.first >= start && it.first < end }.map { it.second.points }
        return ConcernPeriod(available.sumOf { it.toLong() }, available.count { it > 0 })
    }
    val all = evidence.map { it.second }
    return ConversationEvidenceTotals(rows.size, rows.count { it.id in cloudEvidence },
        ConcernPeriod(all.sumOf { it.points.toLong() }, all.count { it.points > 0 }),
        period(nowMillis - day * 7, nowMillis + 1), period(nowMillis - day * 14, nowMillis - day * 7),
        period(nowMillis - day * 30, nowMillis + 1), all.groupingBy { it.kind }.eachCount(),
        all.filter { it.kind == ConversationEvidenceKind.CAUTION }.sumOf { it.points.toLong() },
        all.filter { it.kind == ConversationEvidenceKind.HARMFUL }.sumOf { it.points.toLong() })
}

/** An independently signed seven-day score: ordinary wording contributes zero,
 * empathetic evidence -25, and evidenced harm positive weights. Cumulative concern
 * remains separate. This measures retained, classified cues, never a person's health
 * or a diagnosis. Coverage uses decisive AI results, not local or inconclusive guesses. */
internal data class ConversationRecentTrend(val score: Int?, val recentRetained: Int, val recentDecisive: Int,
    val allRetained: Int, val allDecisive: Int) {
    val sparseOverall: Boolean get() = allRetained == 0 || allDecisive.toLong() * 5 < allRetained.toLong() * 3
    val needle: Float? get() = score?.let { (it + 500) / 1000f }
}
internal fun conversationRecentTrend(
    messages: List<GuardianInboxRow>, cloudEvidence: Map<String, ConversationMessageEvidence>, nowMillis: Long,
): ConversationRecentTrend {
    val rows = messages.distinctBy { it.id }
    val decisive = setOf(ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL,
        ConversationEvidenceKind.CAUTION, ConversationEvidenceKind.HARMFUL)
    fun classified(row: GuardianInboxRow) = cloudEvidence[row.id]?.kind in decisive
    val recent = rows.filter { it.time <= nowMillis && it.time >= nowMillis - 7L * 86_400_000 }
    val reliable = recent.count(::classified)
    val enough = recent.isNotEmpty() && reliable.toLong() * 5 >= recent.size.toLong() * 3
    val score = if (!enough) null else recent.sumOf { row ->
        val result = conversationMessageEvidence(row, cloudEvidence[row.id])
        when {
            result.kind == ConversationEvidenceKind.EMPATHETIC -> -25
            result.points > 0 -> result.trendPoints.coerceIn(0, 150)
            else -> 0
        }.toLong()
    }.coerceIn(-500L, 500L).toInt()
    return ConversationRecentTrend(score, recent.size, reliable, rows.size, rows.count(::classified))
}

/** Exact period coverage uses the same decisive classification and elapsed boundaries as the recent score. */
internal data class ConversationPeriodCoverage(val retained: Int, val decisive: Int) {
    val percentage: Int get() = if (retained == 0) 0 else (100L * decisive / retained).toInt()
}
internal fun conversationPeriodCoverage(
    messages: List<GuardianInboxRow>, cloudEvidence: Map<String, ConversationMessageEvidence>,
    startInclusive: Long, endInclusive: Long,
): ConversationPeriodCoverage {
    val rows = messages.distinctBy { it.id }.filter { it.time in startInclusive..endInclusive }
    val decisiveKinds = setOf(ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL,
        ConversationEvidenceKind.CAUTION, ConversationEvidenceKind.HARMFUL)
    return ConversationPeriodCoverage(rows.size, rows.count { cloudEvidence[it.id]?.kind in decisiveKinds })
}
