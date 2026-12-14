package uk.co.traynor.privategallery.core.guardian

internal enum class GuardianNoticeKind(val title: String, val description: String) {
    LOW("Low concern", "No concerning pattern identified by the local assessment."),
    UPSETTING("Potentially upsetting", "Communication cues may warrant a later review."),
    HIGH("High concern", "Possible direct insult or threat detected."),
    UNCERTAIN("Uncertain", "There is insufficient evidence to classify this message."),
}

internal fun guardianNoticeKind(assessment: GuardianAssessment?, patterns: Set<NovaBrainPattern>): GuardianNoticeKind =
    when {
        NovaBrainPattern.THREAT in patterns || NovaBrainPattern.INSULT in patterns -> GuardianNoticeKind.HIGH
        patterns.isNotEmpty() || assessment == GuardianAssessment.UPSETTING -> GuardianNoticeKind.UPSETTING
        assessment == GuardianAssessment.LOW_RISK -> GuardianNoticeKind.LOW
        else -> GuardianNoticeKind.UNCERTAIN
    }

internal fun guardianPolicyHolds(assessment: GuardianAssessment?, holdUncertain: Boolean): Boolean =
    assessment == GuardianAssessment.UPSETTING || assessment == GuardianAssessment.UNCERTAIN && holdUncertain

internal enum class GuardianPresentationMode(val label: String) {
    SMART("Smart Filtering"),
    GUARDIAN("Nova Guardian Notifications");

    companion object {
        fun read(value: String?) = entries.firstOrNull { it.name == value } ?: SMART
    }
}

internal enum class GuardianPresentationAction { KEEP_ORIGINAL, DISMISS_SILENTLY, REPLACE }

internal enum class GuardianAlertRouting(val label: String) {
    SMART("Smart"), WHATS_UP("What’s Up preferred"), CLASSIC("Classic Guardian Inbox");

    companion object {
        fun read(value: String?) = entries.firstOrNull { it.name == value } ?: SMART
    }
}

/** Presentation of an already-authorised replacement. Never changes which original alerts are removed. */
internal enum class GuardianWhatsAppBrand(val label: String) {
    GUARDIAN("Nova Guardian"), WHATS_UP("What’s Up");

    companion object {
        fun read(value: String?) = entries.firstOrNull { it.name == value } ?: GUARDIAN
    }
}

internal enum class GuardianAlertTarget { WHATS_UP_CONVERSATION, WHATS_UP, GUARDIAN_INBOX }

internal fun guardianAlertTarget(
    routing: GuardianAlertRouting, whatsappCapture: Boolean, whatsUpSupported: Boolean,
    brand: GuardianWhatsAppBrand = GuardianWhatsAppBrand.GUARDIAN,
): GuardianAlertTarget = when {
    whatsappCapture && brand == GuardianWhatsAppBrand.WHATS_UP -> GuardianAlertTarget.WHATS_UP_CONVERSATION
    routing == GuardianAlertRouting.CLASSIC -> GuardianAlertTarget.GUARDIAN_INBOX
    whatsappCapture -> GuardianAlertTarget.WHATS_UP_CONVERSATION
    routing == GuardianAlertRouting.WHATS_UP && whatsUpSupported -> GuardianAlertTarget.WHATS_UP
    else -> GuardianAlertTarget.GUARDIAN_INBOX
}

internal fun guardianPresentationAction(
    mode: GuardianPresentationMode, automatic: Boolean, quietCollection: Boolean,
    held: Boolean, assessedReplacement: Boolean, replacementAvailable: Boolean,
): GuardianPresentationAction = when {
    quietCollection -> GuardianPresentationAction.DISMISS_SILENTLY
    !automatic -> GuardianPresentationAction.KEEP_ORIGINAL
    held -> GuardianPresentationAction.REPLACE
    mode == GuardianPresentationMode.GUARDIAN && assessedReplacement && replacementAvailable -> GuardianPresentationAction.REPLACE
    else -> GuardianPresentationAction.KEEP_ORIGINAL
}

internal fun guardianNoticeProfile(profile: Long, own: Long?, friends: Long?): ProbeAccount {
    if (own == null || own < 0) return ProbeAccount.UNRESOLVED
    return probeAccount(profile == own, profile, friends)
}

internal fun guardianNoticeQuietHour(hour: Int, start: Int, end: Int): Boolean =
    hour in 0..23 && start in 0..23 && end in 0..23 &&
        guardianNoticeQuietMinute(hour * 60, start * 60, end * 60)

internal enum class GuardianQuietRule(val label: String) {
    HIDE("Hide alert"), SILENT("Silent alert"), NORMAL("Normal alert"),
}

internal fun guardianNoticeQuietMinute(minute: Int, start: Int, end: Int): Boolean =
    when {
        minute !in 0..1439 || start !in 0..1439 || end !in 0..1439 || start == end -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

internal fun guardianNoticeTime(value: String): Int? {
    if (!Regex("[0-9]{2}:[0-9]{2}").matches(value)) return null
    val hour = value.take(2).toInt()
    val minute = value.takeLast(2).toInt()
    return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
}

internal enum class GuardianAlertRetention(val label: String, val timeoutMillis: Long?) {
    UNTIL_REVIEWED("Until reviewed or manually dismissed", null),
    HOUR("1 hour", 3_600_000L),
    FOUR_HOURS("4 hours", 14_400_000L),
    TWELVE_HOURS("12 hours", 43_200_000L),
    DAY("24 hours", 86_400_000L);

    companion object {
        fun read(value: String?) = entries.firstOrNull { it.name == value } ?: UNTIL_REVIEWED
    }
}

internal enum class GuardianAlertSender(val label: String) {
    HIDDEN("Hide sender identity"),
    NAME("Show sender name"),
    ALIAS("Show private nickname"),
}

internal enum class GuardianAlertLockScreen(val label: String, val showSender: Boolean, val showPreview: Boolean) {
    HIDDEN("Hide sender and message", false, false),
    SENDER("Show sender only", true, false),
    FOLLOW("Follow unlocked-device preferences", true, true),
}

/** The additional opt-in cannot override Guardian's stricter lock-screen policy. */
internal fun GuardianAlertLockScreen.forWhatsUp(allowLockPreview: Boolean): GuardianAlertLockScreen =
    if (this == GuardianAlertLockScreen.FOLLOW && !allowLockPreview) GuardianAlertLockScreen.SENDER else this

internal fun guardianAlertSender(mode: GuardianAlertSender, sender: String?, alias: String?): String? =
    guardianSenderDisplayName(when (mode) {
        GuardianAlertSender.HIDDEN -> null
        GuardianAlertSender.NAME -> sender
        GuardianAlertSender.ALIAS -> alias
    })

internal fun guardianAlertMayPreview(
    optedIn: Boolean,
    eligible: Boolean,
    kind: GuardianNoticeKind,
    validation: NovaBrainValidation?,
): Boolean = optedIn && eligible && kind == GuardianNoticeKind.LOW &&
    validation != null && validation.knowledgePercent() != null && validation.validatedAtMillis > 0 &&
    validation.recall >= .95 && validation.falseNegatives == 0
