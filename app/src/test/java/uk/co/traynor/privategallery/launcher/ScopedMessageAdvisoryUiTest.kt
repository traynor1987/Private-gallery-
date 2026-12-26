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
        assertEquals(ConversationEvidenceKind.NEUTRAL, advisory().concern())
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE, advisory(patterns = listOf("INSULT")).concern())
        assertEquals(listOf("#possibleInsult"), advisory(patterns = listOf("INSULT")).patternTags())
        assertEquals(ConversationEvidenceKind.NEUTRAL, advisory(uncertainty = "MEDIUM").concern())
        assertEquals(ConversationEvidenceKind.CAUTION, advisory(assessment = "UNCERTAIN", patterns = listOf("GASLIGHTING")).concern())
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE, advisory(assessment = "UNCERTAIN").concern())
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE, advisory(assessment = "UPSETTING", uncertainty = "HIGH").concern())
        assertEquals(ConversationEvidenceKind.HARMFUL, advisory(assessment = "UPSETTING", patterns = listOf("INSULT")).concern())
    }

    @Test fun practicalCuesAreIndependentFromConcernAndUnknownTagsDoNotRender() {
        val result = advisory(intents = setOf("SHOPPING", "REMINDER", "not a known intent"))
        assertEquals(listOf("#reminder", "#shopping"), result.intentTags())
        assertEquals(ConversationEvidenceKind.NEUTRAL, result.concern())
        assertEquals(emptyList<String>(), result.patternTags())
    }

    @Test fun sensitivePatternsArePresentedAsPossibleCuesNotFacts() {
        val result = advisory(assessment = "UNCERTAIN", patterns = listOf("GASLIGHTING", "EMOTIONAL_PRESSURE", "unknown"))
        assertEquals(listOf("#possibleEmotionalPressure", "#possibleGaslighting"), result.patternTags())
        assertEquals(ConversationEvidenceKind.CAUTION, result.concern())
    }
    @Test fun onlyExplicitUncontradictedEmpathyIsGreen() {
        assertEquals(ConversationEvidenceKind.EMPATHETIC, advisory(intents = setOf("EMPATHETIC")).concern())
        assertEquals(ConversationEvidenceKind.NEUTRAL, advisory(intents = setOf("GREETING")).concern())
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE,
            advisory(uncertainty = "HIGH", intents = setOf("EMPATHETIC")).concern())
        assertEquals(ConversationEvidenceKind.HARMFUL,
            advisory(assessment = "UPSETTING", patterns = listOf("THREAT"), intents = setOf("EMPATHETIC")).concern())
        assertEquals(0, advisory(intents = setOf("EMPATHETIC")).conversationEvidence().points)
        assertEquals(ConversationEvidenceKind.INCONCLUSIVE,
            advisory(patterns = listOf("THREAT"), intents = setOf("EMPATHETIC")).concern())
    }
}

