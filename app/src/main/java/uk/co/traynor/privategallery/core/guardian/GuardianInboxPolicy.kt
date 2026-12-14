package uk.co.traynor.privategallery.core.guardian

internal const val GUARDIAN_HOLD_MILLIS = 4 * 60 * 60 * 1_000L

internal enum class GuardianInboxSection(val label: String) {
    PENDING("Awaiting analysis"), READY("Ready to Read"), COOLING("Cooling Down"),
    PROTECTED("Protected"), HISTORY("History"),
}

internal data class GuardianInboxClock(val wall: Long, val elapsed: Long, val boot: Int)
internal data class GuardianInboxHold(val wallDeadline: Long, val elapsedDeadline: Long, val boot: Int) {
    fun remaining(now: GuardianInboxClock): Long =
        (if (boot >= 0 && boot == now.boot) elapsedDeadline - now.elapsed else wallDeadline - now.wall)
            .coerceIn(0L, GUARDIAN_HOLD_MILLIS)
}

internal fun guardianInboxSection(
    hold: GuardianInboxHold?, ready: Boolean, now: GuardianInboxClock, archived: Boolean = false,
): GuardianInboxSection = when {
    hold != null -> if (hold.remaining(now) > 0) GuardianInboxSection.COOLING else GuardianInboxSection.PROTECTED
    archived -> GuardianInboxSection.HISTORY
    ready -> GuardianInboxSection.READY
    else -> GuardianInboxSection.PENDING
}

internal fun GuardianInboxRow.mayShowWhatsUpBody(): Boolean =
    (section == GuardianInboxSection.READY || section == GuardianInboxSection.HISTORY) &&
        remainingMillis == 0L && !whatsUpHeld && originalAssessment != GuardianAssessment.UPSETTING &&
        (ownerLabel == null || ownerLabel == GuardianAssessment.LOW_RISK) &&
        patterns.orEmpty().none { it == NovaBrainPattern.THREAT || it == NovaBrainPattern.INSULT || it == NovaBrainPattern.HOSTILE_COMMAND } &&
        assessmentReason != GuardianAssessmentReason.CONCERNING_CUE && noticeKind() == GuardianNoticeKind.LOW

/** Only the authenticated thread can opt in to unflagged, low-context captures.
 * Previews and automatic notifications still require the ordinary low-risk decision. */
internal fun GuardianInboxRow.mayOpenInWhatsUpThread(): Boolean =
    mayShowWhatsUpBody() || (
        section in setOf(GuardianInboxSection.READY, GuardianInboxSection.HISTORY) &&
            remainingMillis == 0L && !whatsUpHeld && assessment == GuardianAssessment.UNCERTAIN &&
            assessmentReason == GuardianAssessmentReason.INSUFFICIENT_CONTEXT &&
            originalAssessment != GuardianAssessment.UPSETTING && patterns.orEmpty().isEmpty() &&
            (ownerLabel == null || ownerLabel == GuardianAssessment.LOW_RISK)
        )

internal data class GuardianInboxCounts(
    val pending: Int, val ready: Int, val cooling: Int, val protected: Int, val history: Int,
    val refreshAfterMillis: Long?,
) {
    val total: Int get() = pending + ready + cooling + protected + history
}

/** Only Android's explicit MessagingStyle Person name may enter this field. */
internal fun guardianSenderDisplayName(name: String?): String? = name
    ?.filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
    ?.trim()?.take(100)?.takeIf(String::isNotBlank)
