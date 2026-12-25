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
