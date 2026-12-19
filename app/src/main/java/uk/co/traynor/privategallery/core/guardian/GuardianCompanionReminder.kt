package uk.co.traynor.privategallery.core.guardian

/** A strict subset of ordinary safe display. Unknown, partial and previously protected rows
 * never become task candidates, even if the owner individually reveals them. */
internal fun GuardianInboxRow.companionReminderEligible(): Boolean =
    section == GuardianInboxSection.READY && assessment == GuardianAssessment.LOW_RISK &&
        originalAssessment == GuardianAssessment.LOW_RISK &&
        (ownerLabel == null || ownerLabel == GuardianAssessment.LOW_RISK) &&
        partialCapture != true && patterns.orEmpty().isEmpty() && mayShowWhatsUpBody()
