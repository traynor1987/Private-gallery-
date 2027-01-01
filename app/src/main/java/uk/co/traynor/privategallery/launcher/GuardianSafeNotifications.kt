package uk.co.traynor.privategallery.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.app.Notification
import android.app.KeyguardManager
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.guardian.*

internal enum class GuardianAlertDelivery(val label: String) {
    READY("Channel available"),
    ALERTS_OFF("Guardian alerts disabled"),
    ACCESS_OFF("Listener access disabled"),
    APP_BLOCKED("Android permission or app notifications disabled"),
    PROFILE_OFF("Alerts disabled for this profile"),
    QUIET_HOURS("Hidden by Guardian quiet hours"),
    CHANNEL_BLOCKED("Android notification channel unavailable or blocked"),
}

internal enum class GuardianAlertService(val label: String, val routingKey: String) {
    MAIN_WHATSAPP("Main WhatsApp", "alert_routing_main_whatsapp"),
    FRIENDS_WHATSAPP("Friends WhatsApp", "alert_routing_friends_whatsapp"),
    MESSENGER("Facebook Messenger", "alert_routing_messenger"),
    PHONE_MESSAGES("Phone Messages", "alert_routing_phone_messages"),
}

internal data class CentreWhatsUpPreview(
    val receipt: String,
    val text: String,
    val source: String = "What’s Up",
    val arrivedAt: Long = 0,
    val read: Boolean = false,
)

internal fun centreReadPreviewReceipts(
    dismissed: List<CentreWhatsUpPreview>, requested: Set<String>,
): Set<String> = dismissed.filter { it.read && it.receipt in requested }.mapTo(mutableSetOf()) { it.receipt }

internal object GuardianSafeNotifications {
    private const val CHANNEL = "guardian-safe-notifications"
    private const val SILENT_CHANNEL = "guardian-safe-silent"
    private const val WHATS_UP_CHANNEL = "whats-up-messages"
    private const val WHATS_UP_SILENT_CHANNEL = "whats-up-messages-silent"
    private const val TAG = "guardian-safe"
    private const val ROW_TAG = "$TAG:"
    private const val MESSENGER_DUPLICATE_TAG = "${ROW_TAG}messenger-duplicate:"
    private const val MESSENGER_DUPLICATE = "messenger_duplicate"
    private const val CENTRE_PREVIEW_RECEIPTS = "centre_preview_receipts"
    private const val MAX_CENTRE_RECEIPTS = 128
    private val validReceipt = Regex("[A-Za-z0-9_-]{43}")

    // Only an opaque digest of the row identity is retained as a delivery receipt.
    // Text, names and conversation identifiers remain in Guardian's encrypted archive.
    private fun receiptFor(rowId: String): String = android.util.Base64.encodeToString(
        java.security.MessageDigest.getInstance("SHA-256").digest(rowId.encodeToByteArray()),
        android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
    )
    private fun receipts(context: Context): List<String> = prefs(context)
        .getString(CENTRE_PREVIEW_RECEIPTS, "").orEmpty().lineSequence()
        .filter(validReceipt::matches).take(MAX_CENTRE_RECEIPTS).toList()

    @Synchronized
    private fun recordPreviewReceipt(context: Context, rowId: String, postedBody: Boolean) {
        val receipt = receiptFor(rowId)
        val before = receipts(context)
        val remaining = before.filterNot { it == receipt }
        val next = if (postedBody) listOf(receipt) + remaining else remaining
        if (before == next) return
        prefs(context).edit().putString(CENTRE_PREVIEW_RECEIPTS, next.take(MAX_CENTRE_RECEIPTS).joinToString("\n")).apply()
    }

    @Synchronized
    internal fun forgetCentrePreview(context: Context, receipt: String) {
        if (!validReceipt.matches(receipt)) return
        val next = receipts(context).filterNot { it == receipt }
        prefs(context).edit().putString(CENTRE_PREVIEW_RECEIPTS, next.joinToString("\n")).apply()
    }
    private const val ID = 1
    private const val DISMISS = "uk.co.traynor.privategallery.GUARDIAN_REVIEW_LATER"

    fun prefs(context: Context) = context.getSharedPreferences("guardian_safe_notices", Context.MODE_PRIVATE)

    fun presentationMode(context: Context) = GuardianPresentationMode.read(prefs(context).getString("presentation_mode", null))

    fun setPresentationMode(context: Context, mode: GuardianPresentationMode) {
        prefs(context).edit().putString("presentation_mode", mode.name).apply()
    }

    fun whatsAppBrand(context: Context) = GuardianWhatsAppBrand.read(prefs(context).getString("whatsapp_brand", null))

    fun setWhatsAppBrand(context: Context, brand: GuardianWhatsAppBrand) {
        if (brand == whatsAppBrand(context)) return
        prefs(context).edit().putString("whatsapp_brand", brand.name).apply()
        cancelWhatsUp(context)
    }

    fun whatsUpLockPreview(context: Context) = prefs(context).getBoolean("whats_up_lock_preview", false)

    fun setWhatsUpLockPreview(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("whats_up_lock_preview", enabled).apply()
        if (!enabled) cancelWhatsUp(context)
    }

    @Synchronized
    fun cancelWhatsUp(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.activeNotifications.filter {
            it.id == ID && it.tag?.startsWith(ROW_TAG) == true &&
                it.notification.smallIcon?.resId == R.drawable.ic_whats_up_notice
        }.forEach { manager.cancel(it.tag, ID) }
    }

    @Synchronized
    fun cancelForRows(context: Context, ids: Set<String>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ids.forEach {
            recordPreviewReceipt(context, it, false)
            manager.cancel(ROW_TAG + it, ID)
            manager.cancel(MESSENGER_DUPLICATE_TAG + it, ID)
        }
    }

    fun alertRouting(context: Context) = GuardianAlertRouting.read(prefs(context).getString("alert_routing", null))

    fun setAlertRouting(context: Context, routing: GuardianAlertRouting) {
        prefs(context).edit().putString("alert_routing", routing.name).apply()
    }

    fun serviceAlertRouting(context: Context, service: GuardianAlertService): GuardianAlertRouting? =
        prefs(context).getString(service.routingKey, null)?.let { value ->
            GuardianAlertRouting.entries.firstOrNull { it.name == value }
        }

    fun setServiceAlertRouting(context: Context, service: GuardianAlertService, routing: GuardianAlertRouting?) {
        prefs(context).edit().putString(service.routingKey, routing?.name).apply()
    }

    fun previewsEnabled(context: Context, mode: GuardianPresentationMode = presentationMode(context)): Boolean =
        prefs(context).getBoolean("alert_validated_preview", mode == GuardianPresentationMode.GUARDIAN)

    fun retention(context: Context) = GuardianAlertRetention.read(prefs(context).getString("alert_retention", null))

    fun senderMode(context: Context) = GuardianAlertSender.entries.firstOrNull {
        it.name == prefs(context).getString("alert_sender", null)
    } ?: GuardianAlertSender.NAME

    fun lockScreen(context: Context) = GuardianAlertLockScreen.entries.firstOrNull {
        it.name == prefs(context).getString("alert_lock_screen", null)
    } ?: GuardianAlertLockScreen.HIDDEN

    fun source(context: Context, conversation: GuardianConversationKey?): String =
        alertService(context, conversation)?.label
            ?: if (conversation == null) "Unknown source" else "WhatsApp · profile unknown"

    private fun alertService(context: Context, conversation: GuardianConversationKey?): GuardianAlertService? {
        if (conversation == null) return null
        if (conversation.app == GUARDIAN_MESSENGER) return GuardianAlertService.MESSENGER
        if (conversation.app != GUARDIAN_WHATSAPP) return GuardianAlertService.PHONE_MESSAGES
        val own = context.getSystemService(android.os.UserManager::class.java)
            ?.getSerialNumberForUser(android.os.Process.myUserHandle())
        return when (guardianNoticeProfile(conversation.profile, own,
            GuardianNotificationListener.configuredFriendsSerial(context))) {
            ProbeAccount.MAIN -> GuardianAlertService.MAIN_WHATSAPP
            ProbeAccount.FRIENDS -> GuardianAlertService.FRIENDS_WHATSAPP
            ProbeAccount.UNRESOLVED -> null
        }
    }

    fun mayPost(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    @Synchronized
    fun cancel(context: Context) {
        prefs(context).edit().remove("posted_token").apply()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(TAG, ID)
        manager.activeNotifications.filter { it.id == ID && it.tag?.startsWith(ROW_TAG) == true }
            .forEach { manager.cancel(it.tag, ID) }
    }

    private fun ensureChannels(manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nova Guardian", NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(SILENT_CHANNEL, "Nova Guardian silent alerts", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(WHATS_UP_CHANNEL, "What’s Up", NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(WHATS_UP_SILENT_CHANNEL, "What’s Up silent alerts", NotificationManager.IMPORTANCE_LOW))
    }

    fun channelSettings(context: Context, whatsUp: Boolean = false): android.content.Intent {
        context.getSystemService(NotificationManager::class.java)?.let(::ensureChannels)
        return android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, if (whatsUp) WHATS_UP_CHANNEL else CHANNEL)
    }

    @Synchronized
    fun reviewLater(context: Context, intent: Intent) {
        val tag = intent.identifier ?: return
        if (intent.action == DISMISS && tag.startsWith(ROW_TAG)) {
            context.getSystemService(NotificationManager::class.java)?.cancel(tag, ID)
        }
    }

    @Synchronized
    fun reviewed(context: Context, rowId: String) {
        cancelForRows(context, setOf(rowId))
    }

    fun messengerDuplicateEnabled(context: Context) = prefs(context).getBoolean(MESSENGER_DUPLICATE, false)

    @Synchronized
    fun setMessengerDuplicateEnabled(context: Context, enabled: Boolean) {
        if (enabled && !GuardianCapture.messengerCaptureEnabled(context)) return
        prefs(context).edit().putBoolean(MESSENGER_DUPLICATE, enabled).apply()
        if (!enabled) cancelMessengerDuplicates(context)
    }

    @Synchronized
    fun cancelMessengerDuplicates(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.activeNotifications.filter {
            it.id == ID && it.tag?.startsWith(MESSENGER_DUPLICATE_TAG) == true
        }.forEach { manager.cancel(it.tag, ID) }
    }

    fun replacementAvailability(context: Context, row: GuardianInboxRow): GuardianAlertDelivery {
        // Opting into a quiet channel must never make an originally ineligible replacement admissible.
        val baseline = deliveryChannel(context, row, quietMain = false).first
        return if (baseline == GuardianAlertDelivery.READY && GuardianWhatsUpPause.quietNovaNotice(context, row))
            deliveryChannel(context, row, quietMain = true).first else baseline
    }

    fun replacementActive(context: Context, row: GuardianInboxRow): Boolean =
        context.getSystemService(NotificationManager::class.java)?.activeNotifications?.any {
            it.id == ID && it.tag == ROW_TAG + row.id
        } == true

    private fun deliveryChannel(context: Context, row: GuardianInboxRow,
        quietMain: Boolean = GuardianWhatsUpPause.quietNovaNotice(context, row),
        messengerDuplicate: Boolean = false,
    ): Pair<GuardianAlertDelivery, String?> {
        val settings = prefs(context)
        if (!settings.getBoolean("enabled", false)) return GuardianAlertDelivery.ALERTS_OFF to null
        if (!GuardianNotificationListener.hasAccess(context)) return GuardianAlertDelivery.ACCESS_OFF to null
        if (!mayPost(context)) return GuardianAlertDelivery.APP_BLOCKED to null
        val key = when (source(context, row.conversation)) {
            "Main WhatsApp" -> "main"
            "Friends WhatsApp" -> "friends"
            "Phone Messages" -> "sms"
            "Facebook Messenger" -> if (messengerDuplicate) MESSENGER_DUPLICATE
                else return GuardianAlertDelivery.PROFILE_OFF to null
            else -> return GuardianAlertDelivery.PROFILE_OFF to null
        }
        if (!settings.getBoolean(key, false)) return GuardianAlertDelivery.PROFILE_OFF to null
        val now = java.time.LocalTime.now()
        val quiet = settings.getBoolean("quiet", false) && guardianNoticeQuietMinute(
            now.hour * 60 + now.minute,
            settings.getInt("quiet_start_minute", settings.getInt("quiet_start", 22) * 60),
            settings.getInt("quiet_end_minute", settings.getInt("quiet_end", 7) * 60),
        )
        val quietRule = GuardianQuietRule.entries.firstOrNull {
            it.name == settings.getString("quiet_rule_${row.noticeKind().name}", null)
        } ?: GuardianQuietRule.HIDE
        if (quiet && quietRule == GuardianQuietRule.HIDE) return GuardianAlertDelivery.QUIET_HOURS to null
        val silent = quietMain || !settings.getBoolean("heads_up", true) || quiet && quietRule == GuardianQuietRule.SILENT
        val unavailable = GuardianAlertDelivery.CHANNEL_BLOCKED to null
        val manager = context.getSystemService(NotificationManager::class.java) ?: return unavailable
        ensureChannels(manager)
        val whatsUp = whatsAppBrand(context) == GuardianWhatsAppBrand.WHATS_UP &&
            alertTarget(context, row) == GuardianAlertTarget.WHATS_UP_CONVERSATION
        fun eligibleChannel(id: String): NotificationChannel? =
            manager.getNotificationChannel(id)?.takeUnless { channel ->
                channel.importance == NotificationManager.IMPORTANCE_NONE ||
                    channel.group?.let { manager.getNotificationChannelGroup(it)?.isBlocked } == true
            }
        val legacy = eligibleChannel(if (silent) SILENT_CHANNEL else CHANNEL) ?: return unavailable
        val channel = if (whatsUp) {
            eligibleChannel(if (silent) WHATS_UP_SILENT_CHANNEL else WHATS_UP_CHANNEL) ?: return unavailable
        } else legacy
        return GuardianAlertDelivery.READY to channel.id
    }

    private fun whatsUpPreview(
        context: Context, store: GuardianCaptureStore, row: GuardianInboxRow, mode: GuardianPresentationMode,
        allowTrustedRoutine: Boolean = false,
    ): String? {
        if (GuardianWhatsUpPause.quietNovaNotice(context, row) || row.section != GuardianInboxSection.READY || !row.mayShowWhatsUpBody()) return null
        val days = GuardianCapture.retention(context)
        val clock = guardianInboxClock(context)
        // Use the same strongest-repost decision and account/profile alias checks as the reader.
        val entries = whatsUpConversationEntries(store.whatsUpRows(days, clock), showSenders = false)
        val entry = entries.singleOrNull { row.id in it.sourceIds } ?: return null
        if (entry.isConcealed(store.whatsUpConcealedConversations())) return null
        val current = entry.messages.singleOrNull { it.id == row.id } ?: return null
        if (current.conversation != row.conversation || current.captureAccount != row.captureAccount ||
            !current.mayShowWhatsUpBody()) return null
        val trustedRoutine = allowTrustedRoutine && current.whatsUpIdentity?.group == false &&
            row.id in entry.openedIds(store.whatsUpTrustedContacts(), emptySet())
        return store.automaticAlertPreview(current, days, clock, mode, trustedRoutine)
            ?.filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
            ?.take(320)?.trimEnd(Char::isHighSurrogate)?.takeIf(String::isNotBlank)
    }

    /** Recompute against current encrypted rules, never against cached notification text. */
    internal fun centreWhatsUpPreviews(context: Context): List<String> =
        centreWhatsUpPreviewFeed(context, dismissed = false).map(CentreWhatsUpPreview::text)

    internal fun centreWhatsUpPreviewFeed(context: Context, dismissed: Boolean): List<CentreWhatsUpPreview> {
        val mode = presentationMode(context)
        if (!previewsEnabled(context, mode) || whatsAppBrand(context) != GuardianWhatsAppBrand.WHATS_UP ||
            !GuardianCapture.isEnabled(context) ||
            !uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed(context)
        ) return emptyList()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return emptyList()
        val notices = manager.activeNotifications.filter { notice ->
            val icon = notice.notification.smallIcon
            notice.id == ID && icon?.type == android.graphics.drawable.Icon.TYPE_RESOURCE &&
                icon.resId == R.drawable.ic_whats_up_notice
        }
        // A sender-only notification is not proof that a body was delivered.
        val activeIds = notices.mapNotNull { notice ->
            notice.tag?.takeIf { it.startsWith(ROW_TAG) }?.removePrefix(ROW_TAG)
        }.toSet()
        val bodyIds = notices.filter { !it.notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).isNullOrBlank() }
            .mapNotNull { it.tag?.takeIf { tag -> tag.startsWith(ROW_TAG) }?.removePrefix(ROW_TAG) }.toSet()
        val delivered = if (dismissed) receipts(context).toSet() else emptySet()
        if (if (dismissed) delivered.isEmpty() else bodyIds.isEmpty()) return emptyList()
        val store = GuardianCaptureStore(context)
        val contacts = store.monitoredContacts().associateBy { it.key }
        return store.whatsUpRows(GuardianCapture.retention(context), guardianInboxClock(context))
            .asSequence().filter { row ->
                if (dismissed) row.id !in activeIds && receiptFor(row.id) in delivered else row.id in bodyIds
            }.sortedByDescending { it.arrivedAt }
            .mapNotNull { row ->
                if (alertTarget(context, row) != GuardianAlertTarget.WHATS_UP_CONVERSATION ||
                    deliveryChannel(context, row).first != GuardianAlertDelivery.READY
                ) return@mapNotNull null
                val contact = contacts[row.conversation]
                val sender = guardianAlertSender(contact?.alertSender ?: senderMode(context), row.senderName, contact?.alertAlias)
                if (sender == null) return@mapNotNull null
                whatsUpPreview(context, store, row, mode, allowTrustedRoutine = true)?.let {
                    CentreWhatsUpPreview(
                        receiptFor(row.id), it,
                        alertService(context, row.conversation)?.label ?: "What’s Up",
                        row.arrivedAt, row.whatsUpRead,
                    )
                }
            }.take(if (dismissed) 12 else 4).toList()
    }

    /** Clear only receipts for dismissed previews that are still permitted and actually read
     * in What's Up. Never cancel Android alerts, mark messages read or modify the archive. */
    @Synchronized
    internal fun clearCentreReadPreviews(context: Context, requested: Set<String>): Set<String> {
        if (requested.isEmpty() ||
            !GuardianNotificationListener.hasAccess(context) ||
            !uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed(context)
        ) return emptySet()
        val eligible = centreReadPreviewReceipts(centreWhatsUpPreviewFeed(context, dismissed = true), requested)
        if (!GuardianNotificationListener.hasAccess(context) ||
            !uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed(context)
        ) return emptySet()
        val before = receipts(context)
        val cleared = before.filterTo(mutableSetOf()) { it in eligible }
        if (cleared.isNotEmpty()) {
            prefs(context).edit().putString(CENTRE_PREVIEW_RECEIPTS,
                before.filterNot { it in cleared }.joinToString("\n")).apply()
        }
        return cleared
    }

    internal fun alertTarget(context: Context, row: GuardianInboxRow): GuardianAlertTarget {
        val service = alertService(context, row.conversation)
        val routing = service?.let { serviceAlertRouting(context, it) } ?: alertRouting(context)
        return guardianAlertTarget(routing,
            whatsappCapture = row.conversation?.app == GUARDIAN_WHATSAPP,
            whatsUpSupported = service == GuardianAlertService.PHONE_MESSAGES || service == GuardianAlertService.MESSENGER)
    }

    /** Use the existing per-profile authorization and silent channel, not Android device DND.
     * Final disclosure check and notify occur under the process-only pause lock; no archive reads here. */
    private fun postWithPauseCheck(context: Context, row: GuardianInboxRow, manager: NotificationManager,
        tag: String, normal: Notification, route: PendingIntent, postedBody: Boolean = false): Boolean =
        GuardianWhatsUpPause.withNovaNoticePolicy(context, row) { quiet ->
            if (quiet) {
                if (deliveryChannel(context, row, quietMain = false).first != GuardianAlertDelivery.READY)
                    return@withNovaNoticePolicy false
                val channel = deliveryChannel(context, row, quietMain = true).second ?: return@withNovaNoticePolicy false
                val notification = guardianQuietMainNotice(context, channel, route, retention(context), lockScreen(context))
                // Replace only this row's own Nova notice, never remove another active notification.
                manager.notify(tag, ID, notification)
                recordPreviewReceipt(context, row.id, false)
            } else {
                manager.cancel(TAG, ID)
                manager.notify(tag, ID, normal)
                recordPreviewReceipt(context, row.id, postedBody)
            }
            true
        }

    /** Separate generic-only route. Never reaches the ordinary replacement builder. */
    @Synchronized
    fun postMessengerDuplicate(context: Context, row: GuardianInboxRow): Boolean {
        val identity = row.conversation ?: return false
        val personal = context.getSystemService(android.os.UserManager::class.java)
            ?.getSerialNumberForUser(android.os.Process.myUserHandle()) ?: return false
        if (identity.app != GUARDIAN_MESSENGER || row.captureAccount != GUARDIAN_MESSENGER_ACCOUNT ||
            personal < 0 || identity.profile != personal || !GuardianCapture.messengerCaptureEnabled(context) ||
            row.reviewed || row.partialCapture == true || row.assessment == null ||
            row.section == GuardianInboxSection.HISTORY || SanctuaryStore.get(context).refresh() != null) return false
        val store = GuardianCaptureStore(context)
        val entry = whatsUpConversationEntries(
            store.whatsUpRows(GuardianCapture.retention(context), guardianInboxClock(context)), showSenders = false)
            .singleOrNull { row.id in it.sourceIds } ?: return false
        if (entry.isConcealed(store.whatsUpConcealedConversations())) return false
        val channel = deliveryChannel(context, row, quietMain = false, messengerDuplicate = true).second ?: return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val tag = MESSENGER_DUPLICATE_TAG + row.id
        if (manager.activeNotifications.any { it.id == ID && it.tag == tag }) return true
        val target = alertTarget(context, row)
        val destination = when (target) {
            GuardianAlertTarget.WHATS_UP_CONVERSATION, GuardianAlertTarget.WHATS_UP ->
                GuardianInboxActivity.whatsUpIntent(context, row.id)
            GuardianAlertTarget.GUARDIAN_INBOX -> GuardianInboxActivity.notificationInboxIntent(context, row.id)
        }.setIdentifier("guardian:messenger-duplicate:${target.name}:${row.id}")
        val route = PendingIntent.getActivity(context, 0, destination,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = guardianMessengerDuplicateNotice(context, channel, route, retention(context), lockScreen(context))
        // A separate Nova-owned tag; no original removal, replacement, or reply action.
        manager.notify(tag, ID, notice)
        return true
    }

    @Synchronized
    fun post(
        context: Context, row: GuardianInboxRow, allowPreview: Boolean = true,
        mode: GuardianPresentationMode = presentationMode(context),
    ): Boolean {
        // Retain original admission rules before checking the separately consented quiet channel.
        if (deliveryChannel(context, row, quietMain = false).first != GuardianAlertDelivery.READY) return false
        val channel = deliveryChannel(context, row).second ?: return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val settings = prefs(context)
        val kind = if (row.ownerLabel == GuardianAssessment.UPSETTING) GuardianNoticeKind.UPSETTING else row.noticeKind()
        val source = source(context, row.conversation)
        val store = GuardianCaptureStore(context)
        val contact = runCatching { store.monitoredContacts().singleOrNull { it.key == row.conversation } }
            .getOrElse { return false }
        val sender = guardianAlertSender(contact?.alertSender ?: senderMode(context), row.senderName, contact?.alertAlias)
        val lockScreen = lockScreen(context)
        val brand = whatsAppBrand(context)
        val target = alertTarget(context, row)
        val destination = when (target) {
            GuardianAlertTarget.WHATS_UP_CONVERSATION, GuardianAlertTarget.WHATS_UP ->
                GuardianInboxActivity.whatsUpIntent(context, row.id)
            GuardianAlertTarget.GUARDIAN_INBOX -> GuardianInboxActivity.notificationInboxIntent(context, row.id)
        }.setIdentifier("guardian:${target.name}:${row.id}")
        val openLabel = if (target == GuardianAlertTarget.GUARDIAN_INBOX) "Guardian Inbox" else "What’s Up"
        val route = PendingIntent.getActivity(context, 0, destination,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val tag = ROW_TAG + row.id
        if (brand == GuardianWhatsAppBrand.WHATS_UP && target == GuardianAlertTarget.WHATS_UP_CONVERSATION) {
            val visibility = lockScreen.forWhatsUp(whatsUpLockPreview(context))
            val sanctuary = SanctuaryStore.get(context)
            val unlocked = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
            val preview = if (sender != null && allowPreview && previewsEnabled(context, mode) &&
                (unlocked || visibility.showPreview) && sanctuary.refresh() == null) {
                runCatching { whatsUpPreview(context, store, row, mode, allowTrustedRoutine = true) }.getOrNull()
            } else null
            val name = sender?.takeIf { sanctuary.refresh() == null }
            // No source, assessment, fallback body, reply action or messaging history in either view.
            fun branded() = Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_whats_up_notice)
                .setLargeIcon(android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_whats_up_brand))
                .setContentTitle(brand.label)
                .apply { if (name != null) setContentText(name) }
                .setLocalOnly(true)
            // Android may expose PRIVATE content when the device allows all notifications.
            // A body requires both lock-screen opt-ins, even when posted while unlocked.
            val carriesBody = name != null && preview != null
            val policy = if (carriesBody && !visibility.showPreview) GuardianAlertLockScreen.HIDDEN else visibility
            val notification = branded()
                .apply {
                    if (carriesBody) {
                        setContentText("$name · $preview")
                        setStyle(Notification.BigTextStyle().bigText("$name\n$preview"))
                    }
                }
                .applyGuardianAlertPolicy(retention(context), policy, branded().build())
                .setOnlyAlertOnce(true)
                .setColor(0xFF157BD6.toInt())
                .setContentIntent(route)
                .build()
            return postWithPauseCheck(context, row, manager, tag, notification, route, postedBody = carriesBody)
        }
        val optedIn = allowPreview && previewsEnabled(context, mode)
        val eligible = source != "Phone Messages" && row.section == GuardianInboxSection.READY &&
            row.ownerLabel != GuardianAssessment.UPSETTING
        val preview = if (lockScreen.allowsGuardianAlertBody() && optedIn && eligible && kind == GuardianNoticeKind.LOW &&
            uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context).refresh() == null) {
            runCatching { whatsUpPreview(context, store, row, mode) }.getOrNull()
        } else null
        val text = listOfNotNull(sender, source).joinToString(" · ")
        val icon = if (kind == GuardianNoticeKind.LOW && settings.getBoolean("tick", true)) "✓ " else ""
        val reviewLater = PendingIntent.getBroadcast(context, 0,
            Intent(context, GuardianReviewLaterReceiver::class.java).setAction(DISMISS).setIdentifier(tag),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
        )
        val publicVersion = Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nova Guardian")
            .setContentText(listOfNotNull(sender, source.takeIf { sender != null }).joinToString(" · ")
                .ifBlank { "Protected notification" })
            .setLocalOnly(true)
            .build()
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nova Guardian")
            .setContentText(icon + text)
            .apply {
                if (lockScreen.allowsGuardianAlertBody()) {
                    setStyle(Notification.BigTextStyle().bigText("$icon$text\n${kind.title}\n" +
                        (preview ?: if (kind == GuardianNoticeKind.LOW ||
                            kind == GuardianNoticeKind.UNCERTAIN && row.section != GuardianInboxSection.COOLING)
                            "New message · open $openLabel to read."
                            else "Message protected until Guardian review.")))
                }
            }
            .applyGuardianAlertPolicy(retention(context), lockScreen, publicVersion)
            .setLocalOnly(true)
            .setOnlyAlertOnce(true)
            .setColor(when (kind) {
                GuardianNoticeKind.LOW -> 0xFF137D57.toInt()
                GuardianNoticeKind.UPSETTING, GuardianNoticeKind.HIGH -> 0xFF996000.toInt()
                GuardianNoticeKind.UNCERTAIN -> 0xFF596477.toInt()
            })
            .setContentIntent(route)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_lock_lock),
                "Open $openLabel", route).build())
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_menu_recent_history),
                "Review later", reviewLater).build())
            .build()
        return postWithPauseCheck(context, row, manager, tag, notification, route)
    }
}


/** Fixed copy for both private and public versions. Never accepts captured message data. */
internal fun guardianMessengerDuplicateNotice(context: Context, channel: String, route: PendingIntent,
    retention: GuardianAlertRetention, lockScreen: GuardianAlertLockScreen): Notification {
    fun generic() = Notification.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_lock_lock)
        .setContentTitle("Nova Guardian")
        .setContentText("New captured message")
        .setLocalOnly(true)
    return generic().applyGuardianAlertPolicy(retention, lockScreen, generic().build())
        .setOnlyAlertOnce(true).setContentIntent(route).build()
}

/** No sender or body enters this constructor, including the Android public version. */
internal fun guardianQuietMainNotice(context: Context, channel: String, route: PendingIntent,
    retention: GuardianAlertRetention, lockScreen: GuardianAlertLockScreen): Notification {
    fun generic() = Notification.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_lock_lock)
        .setContentTitle("Nova Guardian")
        .setContentText("Main WhatsApp message captured · review when ready.")
        .setLocalOnly(true)
    return generic().applyGuardianAlertPolicy(retention, lockScreen, generic().build())
        .setOnlyAlertOnce(true).setContentIntent(route).build()
}

// Android may display the main version of a PRIVATE notification when the owner allows all
// lock-screen notifications. Sender-only therefore omits the message body at construction.
internal fun GuardianAlertLockScreen.allowsGuardianAlertBody(): Boolean = this != GuardianAlertLockScreen.SENDER

internal fun Notification.Builder.applyGuardianAlertPolicy(
    retention: GuardianAlertRetention,
    lockScreen: GuardianAlertLockScreen,
    redacted: Notification,
): Notification.Builder = apply {
    setVisibility(when (lockScreen) {
        GuardianAlertLockScreen.HIDDEN -> Notification.VISIBILITY_SECRET
        GuardianAlertLockScreen.SENDER -> Notification.VISIBILITY_PRIVATE
        GuardianAlertLockScreen.FOLLOW -> Notification.VISIBILITY_PUBLIC
    })
    if (lockScreen == GuardianAlertLockScreen.SENDER) setPublicVersion(redacted)
    retention.timeoutMillis?.let { setTimeoutAfter(it) }
}

/** Dismisses only the selected Nova alert. The encrypted message stays in Guardian. */
class GuardianReviewLaterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardianSafeNotifications.reviewLater(context, intent)
    }
}
