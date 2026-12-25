package uk.co.traynor.privategallery.launcher
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
class NovaReviewReuse108Test {
    @Test fun exactReviewOnly() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection", "connection")
        val evidence = mapOf("synthetic" to "Buy bread")
        val consent = NovaConsent("What is requested?", "Synthetic approved excerpt", evidence, providerChoice = choice)
        val saved = NovaPrivateTurn(consent.question, "Shopping request", true, evidence,
            providerChoice = choice, approvedPayloadFingerprint = novaReviewFingerprint(consent.payload))
        assertEquals(saved, reusableNovaReview(listOf(saved), consent))
        assertNull(reusableNovaReview(listOf(saved.copy(approvedPayloadFingerprint = null)), consent))
        assertNull(reusableNovaReview(listOf(saved.copy(onDevice = true)), consent))
        assertNull(reusableNovaReview(listOf(saved.copy(providerChoice = choice.copy(connectionRevision = "changed"))), consent))
        assertNull(reusableNovaReview(listOf(saved.copy(evidence = emptyMap())), consent))
        assertNull(reusableNovaReview(listOf(saved), NovaConsent(consent.question, "Changed text", evidence, providerChoice = choice)))
        assertFalse(novaEvidenceStillAuthorized(evidence, evidence, false))
        assertFalse(novaEvidenceStillAuthorized(evidence, emptyMap(), true))
    }
}
