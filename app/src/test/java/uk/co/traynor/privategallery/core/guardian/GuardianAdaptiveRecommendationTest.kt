package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianAdaptiveRecommendationTest {
    private val now = 1_000_000L
    private val personal = 42L
    private val row = GuardianInboxRow(
        id = "a".repeat(64), time = now - 10L, section = GuardianInboxSection.COOLING,
        remainingMillis = 12_000L, assessment = GuardianAssessment.UPSETTING,
        arrivedAt = now - 5L, conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, personal, "person-key:fixture"),
        patterns = setOf(NovaBrainPattern.THREAT), captureAccount = "MAIN_WHATSAPP",
        partialCapture = false, localModelVersion = 2,
    )
    private val approved = GuardianAdaptiveSettings(enabled = true, maximumMinutes = 30)

    @Test fun exactDurableRowMapsToSuggestionButNeverChangesExistingHold() {
        val proposed = requireNotNull(row.adaptiveRecommendation(approved, true, personal, now))
        assertEquals(row.id, proposed.source().messageId())
        assertEquals(AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW, proposed.scope())
        assertEquals(30, proposed.minutes())
        assertEquals(GuardianInboxSection.COOLING, row.section)
        assertEquals(12_000L, row.remainingMillis)
    }

    @Test fun staleMissingUncertainAndCrossAccountRowsNeverProduceSuggestions() {
        assertNull(row.adaptiveRecommendation(GuardianAdaptiveSettings(), true, personal, now))
        assertNull(row.adaptiveRecommendation(approved, false, personal, now))
        assertNull(row.adaptiveRecommendation(approved, true, personal + 1L, now))
        assertNull(row.adaptiveRecommendation(approved, true, personal, now + 300_001L))
        assertNull(row.copy(captureAccount = "DUAL_MESSENGER").adaptiveRecommendation(approved, true, personal, now))
        assertNull(row.copy(partialCapture = null).adaptiveRecommendation(approved, true, personal, now))
        assertNull(row.copy(localModelVersion = 1).adaptiveRecommendation(approved, true, personal, now))
        assertNull(row.copy(assessment = GuardianAssessment.UNCERTAIN).adaptiveRecommendation(approved, true, personal, now))
        // Opening the conversation clears unread badges even for protected messages.
        assertNotNull(row.copy(whatsUpRead = true).adaptiveRecommendation(approved, true, personal, now))
        assertNull(row.copy(reviewed = true).adaptiveRecommendation(approved, true, personal, now))
    }
}
