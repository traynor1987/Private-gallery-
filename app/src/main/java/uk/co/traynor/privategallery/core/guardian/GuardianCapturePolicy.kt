package uk.co.traynor.privategallery.core.guardian

internal const val GUARDIAN_WHATSAPP = "com.whatsapp"
internal const val GUARDIAN_MESSENGER = "com.facebook.orca"
internal const val GUARDIAN_MESSENGER_ACCOUNT = "FACEBOOK_MESSENGER"
internal const val GUARDIAN_PHONE_MESSAGES_ACCOUNT = "DEVICE_MESSAGES"

internal enum class GuardianNotificationSource(val label: String) {
    MESSENGER("Facebook Messenger"), PHONE_MESSAGES("Phone Messages"),
}

internal fun guardianServiceCaptureOptedIn(
    account: String?, app: String, messenger: Boolean, approvedPhonePackage: String?, currentPhonePackage: String?,
): Boolean = when (account) {
    GUARDIAN_MESSENGER_ACCOUNT -> messenger && app == GUARDIAN_MESSENGER
    GUARDIAN_PHONE_MESSAGES_ACCOUNT -> app == approvedPhonePackage && app == currentPhonePackage
    else -> false
}

internal fun guardianCaptureSourceLabel(account: String): String? = when (account) {
    "MAIN_WHATSAPP" -> "Main WhatsApp"
    "DUAL_MESSENGER" -> "Dual Messenger WhatsApp"
    GUARDIAN_MESSENGER_ACCOUNT -> "Facebook Messenger · personal profile"
    GUARDIAN_PHONE_MESSAGES_ACCOUNT -> "Phone Messages · personal profile"
    else -> null
}

internal fun canCaptureGuardianNotification(
    enabled: Boolean,
    packageName: String,
    account: ProbeAccount,
    summary: Boolean,
    call: Boolean = false,
): Boolean = enabled && packageName == GUARDIAN_WHATSAPP && account == ProbeAccount.MAIN && !summary && !call

internal enum class GuardianCallSource(val label: String) {
    PHONE("Default phone app"),
    MAIN("Main WhatsApp"),
    FRIENDS("Friends WhatsApp"),
    UNRESOLVED("Unresolved WhatsApp"),
}

internal fun guardianCallSource(
    packageName: String, defaultDialer: String?, personal: Boolean, account: ProbeAccount,
): GuardianCallSource? = when {
    packageName == GUARDIAN_WHATSAPP -> when (account) {
        ProbeAccount.MAIN -> GuardianCallSource.MAIN
        ProbeAccount.FRIENDS -> GuardianCallSource.FRIENDS
        ProbeAccount.UNRESOLVED -> GuardianCallSource.UNRESOLVED
    }
    personal && packageName == defaultDialer -> GuardianCallSource.PHONE
    else -> null
}

internal fun guardianMayDismissMessage(
    enabled: Boolean, packageName: String, account: ProbeAccount, summary: Boolean,
    call: Boolean, personalUidMatches: Boolean, clearable: Boolean, category: String?,
): Boolean = canCaptureGuardianNotification(enabled, packageName, account, summary, call) &&
    personalUidMatches && clearable && category == "msg"

internal data class GuardianConversationKey(val app: String, val profile: Long, val conversation: String)
internal data class GuardianWhatsUpIdentity(
    val group: Boolean, val directAliases: Set<String> = emptySet(), val groupName: String? = null,
)

internal data class GuardianTrustedContactKey(val thread: GuardianConversationKey, val account: String) {
    init {
        require(thread.profile >= 0)
        require(when (account) {
            "MAIN_WHATSAPP", "DUAL_MESSENGER" -> thread.app == GUARDIAN_WHATSAPP &&
                thread.conversation.guardianStablePersonId()
            GUARDIAN_MESSENGER_ACCOUNT -> thread.app == GUARDIAN_MESSENGER &&
                messengerDirectContactId.matches(thread.conversation)
            else -> false
        })
    }
}

private val messengerDirectContactId = Regex("messenger-direct:[a-f0-9]{64}")

internal fun guardianWhatsUpDirectAliases(key: String?, uri: String?): Set<String> = listOfNotNull(
    guardianConversationId(null, key, null, group = false),
    guardianConversationId(null, null, uri, group = false),
).toSet()

internal fun String.guardianStablePersonId(): Boolean =
    (startsWith("person-key:") || startsWith("person-uri:")) && substringAfter(':').let { it.length in 1..480 && it.isNotBlank() }

internal data class GuardianContact(
    val key: GuardianConversationKey, val name: String,
    val enabled: Boolean = true, val retain: Boolean = true, val sensitivity: GuardianSensitivity = GuardianSensitivity.STANDARD,
    val holdUncertain: Boolean = false,
    val quietCollection: Boolean = false,
    val alertSender: GuardianAlertSender? = null,
    val alertAlias: String? = null,
)
internal enum class GuardianSensitivity(val label: String, val threshold: Double) {
    CAUTIOUS("Fewer flags", .75), STANDARD("Standard", .62), SENSITIVE("More flags", .58),
}

internal fun guardianConversationId(shortcut: String?, senderKey: String?, senderUri: String?, group: Boolean): String? {
    val shortcutId = shortcut?.takeIf { it.isNotBlank() && it.length <= 480 }
    if (shortcutId != null) return "shortcut:$shortcutId"
    if (group) return null
    val key = senderKey?.takeIf { it.isNotBlank() && it.length <= 480 }
    val uri = senderUri?.takeIf { it.isNotBlank() && it.length <= 480 }
    return when {
        key != null -> "person-key:$key"
        uri != null -> "person-uri:$uri"
        else -> null
    }
}

/** Exact Android publication identity is suitable only for isolated local retention.
 * It is not evidence of a person, group, or lasting conversation identity. */
internal fun guardianTransientConversation(notificationKey: String?): String? =
    notificationKey?.takeIf { it.isNotBlank() && it.length <= 499 }?.let { "notification:$it" }

internal fun guardianIsTransientConversation(conversation: String): Boolean =
    conversation.startsWith("notification:")

internal fun guardianSecondaryTransientCapture(account: String?, conversation: String): Boolean =
    guardianIsTransientConversation(conversation) &&
        account in setOf("DUAL_MESSENGER", GUARDIAN_PHONE_MESSAGES_ACCOUNT)

/** Missing stable identities cannot inherit contact consent or be admitted when
 * a same-app/profile exclusion might describe the unidentified sender. */
internal fun guardianTransientCaptureAllowed(account: String?, conversation: String,
    includeAccount: Boolean, serviceOptedIn: Boolean, hasExclusions: Boolean): Boolean = when {
    !guardianIsTransientConversation(conversation) -> true
    hasExclusions -> false
    account == "DUAL_MESSENGER" -> includeAccount
    account == GUARDIAN_PHONE_MESSAGES_ACCOUNT -> serviceOptedIn
    else -> true // Existing Main capture rules still apply independently.
}

private val possibleSmsCode = Regex("""(?i)\b(?:otp|passcode|verification|security code|authentication|sign.in code)\b|(?<!\d)\d{4,8}(?!\d)""")
internal fun guardianMayKeepSms(text: String) = text.isNotBlank() && !possibleSmsCode.containsMatchIn(text)

internal fun guardianCaptureAllowed(includeMain: Boolean, key: GuardianConversationKey, rule: GuardianContact?,
    serviceOptedIn: Boolean = false,
): Boolean =
    if (rule != null) rule.key == key && rule.enabled && rule.retain
    else serviceOptedIn || includeMain && key.app == GUARDIAN_WHATSAPP

internal enum class GuardianCaptureStage(val label: String) {
    OFF("Main notification observed · capture off"),
    SOURCE("Main notification skipped · sender app or notification type could not be verified"),
    PRIVATE("Main notification skipped · marked secret by Android or the source app"),
    NO_MESSAGE("Main notification skipped · Android did not supply supported incoming message text"),
    CONSENT("Main notification skipped · capture scope or contact rule excluded it"),
    DUPLICATE("Main notification already retained or explicitly removed"),
    PARTIAL("Not all entries captured · unsupported data or encrypted storage capacity reached; original notification kept"),
    STORED("Main notification retained in the encrypted Inbox"),
    STORAGE("Encrypted archive write or read could not be verified"),
    QUEUE("Capture queue full"),
}

/** A one-time token may retry only the notification that first used it. */
internal class GuardianMainDismissalTest(val message: String, private val until: Long) {
    private var key: String? = null

    fun mayTarget(notificationKey: String, now: Long): Boolean =
        now < until && (key == null || key == notificationKey)

    fun bind(notificationKey: String, now: Long): Boolean {
        if (!mayTarget(notificationKey, now)) return false
        key = notificationKey
        return true
    }
}

internal enum class GuardianRemovalObservation {
    WAITING, CONFIRMED, ABSENT_UNCONFIRMED, REPOSTED, UNVERIFIED,
}

internal fun guardianRemovalObservation(
    active: Boolean?,
    listenerRemoval: Boolean,
    repostObserved: Boolean,
    expired: Boolean,
): GuardianRemovalObservation = when {
    active == false && listenerRemoval -> GuardianRemovalObservation.CONFIRMED
    active == true && listenerRemoval && repostObserved -> GuardianRemovalObservation.REPOSTED
    !expired -> GuardianRemovalObservation.WAITING
    active == false -> GuardianRemovalObservation.ABSENT_UNCONFIRMED
    else -> GuardianRemovalObservation.UNVERIFIED
}
