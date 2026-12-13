package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianImpactAdviceTest {
    private val consent = PersonalImpactSettings(collect = true, learn = true)
    private val answer = PersonalImpact(MessageImpact.UPSETTING, WarningHelp.YES, WaitingOutcome.BETTER,
        WarningCorrection.FALSE_NEGATIVE)
    private val reports = List(3) { ConversationImpactReport("main", it.toLong(), it + 1L, answer) }

    @Test fun requiresConsentAndPriorIncludedAnswersFromOnlyThisConversation() {
        fun advice(input: List<ConversationImpactReport>, settings: PersonalImpactSettings = consent) =
            personalImpactAdvice(settings, input, "main", 10L)
        assertTrue(advice(reports, consent.copy(collect = false)).isEmpty())
        assertTrue(advice(reports, consent.copy(learn = false)).isEmpty())
        val prior = reports.take(2)
        val final = reports.last()
        for (ineligible in listOf(final.copy(conversation = "dual"), final.copy(reportedAt = 10),
            final.copy(capturedAt = 10), final.copy(feedback = answer.copy(excluded = true)))) {
            assertTrue(advice(prior + ineligible).isEmpty())
        }
        val advice = advice(reports)
        for (cue in listOf("upsetting", "better after waiting", "3 of 3", "missed warnings"))
            assertTrue(advice.any { cue in it })
    }

    @Test fun harshWordingDoesNotDecidePersonalExperienceOrReleaseAHold() {
        val row = GuardianInboxRow("a", 1L, GuardianInboxSection.COOLING, 100L,
            GuardianAssessment.UPSETTING, patterns = setOf(NovaBrainPattern.HOSTILE_COMMAND))
        assertTrue("harsh" in row.wordingExplanation())
        assertTrue("threat" in row.copy(patterns = setOf(NovaBrainPattern.THREAT)).wordingExplanation())
        assertFalse(row.mayOpenInWhatsUpThread())
        assertTrue("too little" in row.copy(patterns = emptySet(), assessment = GuardianAssessment.UNCERTAIN)
            .wordingExplanation())
    }
}
