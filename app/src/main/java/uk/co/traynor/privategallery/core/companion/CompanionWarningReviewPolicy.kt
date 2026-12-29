package uk.co.traynor.privategallery.core.companion

import uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback

/** Exact owner feedback may suppress a proactive interruption; it is not a
 * change to an assessment or to Guardian/Whats Up protection. */
internal object CompanionWarningReviewPolicy {
    fun attention(saved: CompanionIncomingAnalysis, feedback: NovaInsightFeedback?): CompanionIncomingAnalysis =
        if (saved.warning && (feedback == NovaInsightFeedback.FRIENDLY_BANTER ||
                feedback == NovaInsightFeedback.INCORRECT)) CompanionIncomingAnalysis.NONE
        else saved
}
