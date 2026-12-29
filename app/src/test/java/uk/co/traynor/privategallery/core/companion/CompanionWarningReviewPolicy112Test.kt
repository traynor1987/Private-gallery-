package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback

class CompanionWarningReviewPolicy112Test {
    @Test fun friendlyOrIncorrectFeedbackSilencesOnlyExactInterruption() {
        for (warning in listOf(CompanionIncomingAnalysis.CAUTION, CompanionIncomingAnalysis.HARMFUL)) {
            assertEquals(CompanionIncomingAnalysis.NONE,
                CompanionWarningReviewPolicy.attention(warning, NovaInsightFeedback.FRIENDLY_BANTER))
            assertEquals(CompanionIncomingAnalysis.NONE,
                CompanionWarningReviewPolicy.attention(warning, NovaInsightFeedback.INCORRECT))
            assertEquals(warning, CompanionWarningReviewPolicy.attention(warning, NovaInsightFeedback.UPSET_ME))
            assertEquals(warning, CompanionWarningReviewPolicy.attention(warning, null))
        }
    }

    @Test fun feedbackCannotInventWarningOrSafeOutcomeForUnavailableResults() {
        for (status in CompanionIncomingAnalysis.entries.filterNot { it.warning }) {
            for (feedback in NovaInsightFeedback.entries) {
                assertEquals(status, CompanionWarningReviewPolicy.attention(status, feedback))
            }
        }
    }
}
