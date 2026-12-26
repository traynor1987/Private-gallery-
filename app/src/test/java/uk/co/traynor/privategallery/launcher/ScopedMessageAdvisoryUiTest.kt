package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.CloudLesson
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory

class ScopedMessageAdvisoryUiTest {
    private fun advisory(
        assessment: String = "LOW_RISK",
        uncertainty: String = "LOW",
        patterns: List<String> = emptyList(),
        intents: Set<String> = emptySet(),
    ) = ScopedMessageAdvisory(CloudLesson(assessment, patterns, uncertainty, "Synthetic message summary", null), intents)

    @Test fun uncertaintyAloneIsNotAConcernCue() {
        assertEquals(ScopedAdvisoryConcern.LOWER, advisory().concern())
        assertEquals(ScopedAdvisoryConcern.LOWER, advisory(patterns = listOf("INSULT")).concern())
        assertTrue(advisory(patterns = listOf("INSULT")).patternTags().isEmpty())
        assertEquals(ScopedAdvisoryConcern.LOWER, advisory(uncertainty = "MEDIUM").concern())
        assertEquals(ScopedAdvisoryConcern.CAUTION, advisory(assessment = "UNCERTAIN", patterns = listOf("GASLIGHTING")).concern())
        assertEquals(ScopedAdvisoryConcern.UNKNOWN, advisory(assessment = "UNCERTAIN").concern())
        assertEquals(ScopedAdvisoryConcern.UNKNOWN, advisory(assessment = "UPSETTING", uncertainty = "HIGH").concern())
        assertEquals(ScopedAdvisoryConcern.HIGH, advisory(assessment = "UPSETTING", patterns = listOf("INSULT")).concern())
    }

    @Test fun practicalCuesAreIndependentFromConcernAndUnknownTagsDoNotRender() {
        val result = advisory(intents = setOf("SHOPPING", "REMINDER", "not a known intent"))
        assertEquals(listOf("#reminder", "#shopping"), result.intentTags())
        assertEquals(ScopedAdvisoryConcern.LOWER, result.concern())
        assertEquals(emptyList<String>(), result.patternTags())
    }

    @Test fun sensitivePatternsArePresentedAsPossibleCuesNotFacts() {
        val result = advisory(assessment = "UNCERTAIN", patterns = listOf("GASLIGHTING", "EMOTIONAL_PRESSURE", "unknown"))
        assertEquals(listOf("#possibleEmotionalPressure", "#possibleGaslighting"), result.patternTags())
        assertEquals(ScopedAdvisoryConcern.CAUTION, result.concern())
    }
}

