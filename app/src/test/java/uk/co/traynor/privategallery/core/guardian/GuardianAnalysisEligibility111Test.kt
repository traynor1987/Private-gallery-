package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianAnalysisEligibility111Test {
    private val lowContext = GuardianInboxRow(
        "synthetic", 1, GuardianInboxSection.READY, 0, GuardianAssessment.UNCERTAIN,
        assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT,
        captureAccount = "MAIN_WHATSAPP", partialCapture = false,
    )

    @Test fun automaticCloudCanAssessUnflaggedLowContextBeforePrivatePreviewOnlyAfterFreshConsent() {
        assertFalse(lowContext.mayShowWhatsUpBody())
        assertTrue(lowContext.mayOpenInWhatsUpThread())
        assertFalse(eligibleAutomaticMessageSource(lowContext, false))
        assertTrue(eligibleAutomaticMessageSource(lowContext, true))
        assertTrue(eligibleMessageAdvisoryDisplay(lowContext))
        // The eligibility check does not alter Guardian's presentation gate.
        assertFalse(lowContext.mayShowWhatsUpBody())
        val readable = lowContext.copy(assessment = GuardianAssessment.LOW_RISK,
            originalAssessment = GuardianAssessment.LOW_RISK, assessmentReason = GuardianAssessmentReason.ROUTINE)
        assertTrue(eligibleAutomaticMessageSource(readable, false))
        assertTrue(eligibleAutomaticMessageSource(readable, true))
    }

    @Test fun hiddenHistoryStillNeedsItsOwnConsentAndCannotBorrowAutomaticScope() {
        assertFalse(eligibleScopedMessageSource(lowContext, automaticFutureOnly = false,
            includeUnflaggedLowContext = true, ownerHistoryProtected = false))
        assertTrue(eligibleScopedMessageSource(lowContext, automaticFutureOnly = false,
            includeUnflaggedLowContext = false, ownerHistoryProtected = true))
        val protected = lowContext.copy(section = GuardianInboxSection.PROTECTED)
        assertFalse(eligibleAutomaticMessageSource(protected, true))
        assertFalse(eligibleMessageAdvisoryDisplay(protected))
        assertTrue(eligibleScopedMessageSource(protected, automaticFutureOnly = false,
            includeUnflaggedLowContext = false, ownerHistoryProtected = true))
        // A historical opt-in can never widen the future automatic lane.
        assertFalse(eligibleScopedMessageSource(protected, automaticFutureOnly = true,
            includeUnflaggedLowContext = true, ownerHistoryProtected = true))
    }

    @Test fun uncertainSourceNeverOverridesHoldsWarningsOrIncompleteMetadata() {
        for (blocked in listOf(
            lowContext.copy(section = GuardianInboxSection.COOLING),
            lowContext.copy(remainingMillis = 10),
            lowContext.copy(whatsUpHeld = true),
            lowContext.copy(captureAccount = null),
            lowContext.copy(partialCapture = true),
            lowContext.copy(partialCapture = null),
        )) {
            assertFalse(eligibleAutomaticMessageSource(blocked, true))
            assertFalse(eligibleMessageAdvisoryDisplay(blocked))
            assertFalse(eligibleScopedMessageSource(blocked, automaticFutureOnly = false,
                includeUnflaggedLowContext = true, ownerHistoryProtected = true))
        }
        for (flagged in listOf(
            lowContext.copy(section = GuardianInboxSection.PROTECTED),
            lowContext.copy(assessmentReason = GuardianAssessmentReason.CONCERNING_CUE),
            lowContext.copy(ownerLabel = GuardianAssessment.UPSETTING),
            lowContext.copy(originalAssessment = GuardianAssessment.UPSETTING),
            lowContext.copy(patterns = setOf(NovaBrainPattern.HOSTILE_COMMAND)),
        )) {
            assertFalse(eligibleAutomaticMessageSource(flagged, true))
            assertFalse(eligibleMessageAdvisoryDisplay(flagged))
        }
    }
}
