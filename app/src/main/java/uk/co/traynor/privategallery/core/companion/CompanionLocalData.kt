package uk.co.traynor.privategallery.core.companion

import android.content.Context
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.launcher.capturedLauncherUnreadCount

internal class CompanionCapturedMessage(val receipt: String, val source: String, val body: String,
    val contextReceipts: List<String> = listOf(receipt), val conversationId: String? = null,
    val contextComplete: Boolean = true, val contextBodies: List<String> = listOf(body)) {
    fun binding() = CompanionContextBinding.capture(receipt, source, conversationId, contextReceipts, contextBodies)
    override fun toString() = "CompanionCapturedMessage(redacted)"
}

/** Independent, default-deny local scope. These grants convey no cloud consent or preview authority. */
internal class CompanionLocalData(private val context: Context, private val active: () -> Boolean) {
    enum class Access(val label: String) {
        MESSAGES("What's Up eligible unread counts"), NOTIFICATIONS("Safe active notification counts"),
        REMINDERS("Nova Space reminders"), TASKS("Nova Space tasks"), CALENDAR("Nova Space calendar"), NOTES("Nova Space notes"),
        HISTORY("What's Up eligible captured history counts"), GUARDIAN("Recent verified Guardian assessment summary"),
        LATEST_MESSAGE("Read permitted captured messages (AI sharing permission is separate)");

        fun domainCloudScope(): CompanionConsentScope? = when (this) {
            GUARDIAN -> CompanionConsentScope.GUARDIAN_SUMMARY
            REMINDERS -> CompanionConsentScope.PRIMARY_REMINDERS
            TASKS -> CompanionConsentScope.PRIMARY_TASKS
            NOTES -> CompanionConsentScope.PRIMARY_NOTES
            CALENDAR -> CompanionConsentScope.PRIMARY_CALENDAR
            else -> null
        }
    }
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("nova_companion_local_access", Context.MODE_PRIVATE)
    // Provider preferences contain selections and revision markers, not credentials.
    private val providerRevisions = app.getSharedPreferences("nova_assistant_provider", Context.MODE_PRIVATE)

    fun enabled(access: Access) = synchronized(permissionLock) {
        access !in failedWrites && runCatching { prefs.getBoolean(access.name, false) }.getOrDefault(false)
    }
    fun revision() = prefs.getLong("permission-revision", 0L)
    fun set(access: Access, enabled: Boolean): Boolean = synchronized(permissionLock) {
        if (enabled && !active()) return@synchronized false
        val unchanged = runCatching { prefs.getBoolean(access.name, false) == enabled }.getOrDefault(false)
        if (unchanged && access !in failedWrites) return@synchronized true
        val saved = runCatching {
            prefs.edit().putBoolean(access.name, enabled).putLong("permission-revision", revision() + 1).commit()
        }.getOrDefault(false)
        if (saved) failedWrites.remove(access) else failedWrites.add(access)
        saved
    }
    companion object {
        private val permissionLock = Any()
        // No in-process access after an uncertain preference commit. Retry is necessary.
        private val failedWrites = mutableSetOf<Access>()
    }
    private fun permitted(access: Access) = active() && enabled(access) &&
        uk.co.traynor.privategallery.launcher.capturedBadgeDisplayAllowed(app)
    /** Count replies are ephemeral and invalidated when the underlying protection/data revision changes. */
    data class Epoch(val permission: Long, val archive: Long, val notifications: Long,
                     val generation: Int, val paused: Any?, val retainedDays: Int, val localDay: LocalDate,
                     val guardianAllowed: Boolean, val latestMessageAllowed: Boolean, val providerRevisions: Map<String, *>?,
                     val contextVisibility: Long = 0L) {
        // A new archive/notification revision invalidates displayed text but is
        // not itself a change to permission. Every other field is authoritative.
        fun sameProtectionAs(other: Epoch) = copy(archive = other.archive, notifications = other.notifications) == other
    }
    fun epoch() = Epoch(revision(), GuardianCaptureStore.archiveChanges.value,
        GuardianNotificationListener.launcherNotificationChanges.value,
        GuardianCapture.messageAnalysisCaptureGeneration(), GuardianWhatsUpPause.state.value,
        GuardianCapture.retention(app), LocalDate.now(),
        enabled(Access.GUARDIAN) && CompanionIncomingSignal.allowed(app),
        enabled(Access.LATEST_MESSAGE) && GuardianCapture.isEnabled(app) && GuardianNotificationListener.hasConnectedAccess(app),
        if (enabled(Access.GUARDIAN) || enabled(Access.LATEST_MESSAGE)) providerRevisions.all.toMap() else null,
        GuardianCaptureStore.companionVisibilityChanges.value)

    private fun captureCount(access: Access, todayOnly: Boolean = false): Int? = runCatching {
        fun allowed() = permitted(access) && GuardianCapture.isEnabled(app)
        if (!allowed()) return@runCatching null
        val store = GuardianCaptureStore(app)
        val revision = GuardianCaptureStore.archiveChanges.value
        val generation = GuardianCapture.messageAnalysisCaptureGeneration()
        val pause = GuardianWhatsUpPause.current(app)
        val concealed = store.whatsUpConcealedConversations()
        val days = GuardianCapture.retention(app)
        val now = guardianInboxClock(app)
        val rows = store.whatsUpRows(days, now)
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(now.wall).atZone(zone).toLocalDate()
        // Keep the entire archive for identity/repost/paused-thread resolution; only
        // project read flags. Never change the archive, reveal bodies or count concealed rows.
        val projection = if (access == Access.HISTORY || todayOnly) {
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            rows.map { row -> row.copy(whatsUpRead =
                (access != Access.HISTORY && row.whatsUpRead) || (todayOnly && row.time !in start until end)) }
        } else rows
        val count = capturedLauncherUnreadCount(projection, concealed) { pause?.blocks(it) == true }
        count.takeIf { allowed() && revision == GuardianCaptureStore.archiveChanges.value &&
            generation == GuardianCapture.messageAnalysisCaptureGeneration() && days == GuardianCapture.retention(app) &&
            pause == GuardianWhatsUpPause.current(app) && concealed == store.whatsUpConcealedConversations() &&
            (!todayOnly || (zone == ZoneId.systemDefault() && day == LocalDate.now(zone))) }
    }.getOrNull()
    internal fun guardianRecent(): List<CompanionIncomingAnalysis?>? = runCatching {
        // This separate local opt-in does not create a Guardian preview grant. Use
        // the existing exact, unlocked attention admission and metadata-only projection.
        fun allowed() = permitted(Access.GUARDIAN) && CompanionIncomingSignal.allowed(app)
        if (!allowed()) return@runCatching null
        val store = GuardianCaptureStore(app)
        val snapshot = epoch()
        val days = GuardianCapture.retention(app)
        val now = guardianInboxClock(app)
        val ids = store.companionNotificationReviewRows(days, now, ::allowed)
            .asSequence().filter { !it.reviewed && !it.whatsUpRead }.map { it.id }.distinct().take(8).toList()
        val statuses = ids.map { id ->
            if (!allowed() || snapshot != epoch()) return@runCatching null
            store.companionIncomingAnalysis(id, days, now, incomingUnreadOnly = true, allowed = ::allowed)
        }
        statuses.takeIf { allowed() && snapshot == epoch() && days == GuardianCapture.retention(app) }
    }.getOrNull()

    /** This only admits a local review candidate, not a cloud request. */
    /** Recurring scope survives an ordinary restart, but not local consent or durable source-policy changes. */
    fun messageConsentAuthority(): String? = runCatching {
        if (!permitted(Access.LATEST_MESSAGE)) null
        else GuardianCapture.messageContextPolicy(app)?.let { "${revision()}:${it.authority}" }
    }.getOrNull()
    fun messageConsentSources(): List<String> = runCatching {
        if (!permitted(Access.LATEST_MESSAGE)) emptyList()
        else GuardianCapture.messageContextPolicy(app)?.sources.orEmpty()
    }.getOrDefault(emptyList())

    /** Retain an inert, in-memory receipt binding only. Never permits reading
     * a body or sending data: those operations still require a fresh exact epoch. */
    fun followUpAuthorityAllowed(snapshot: Epoch): Boolean = runCatching {
        permitted(Access.LATEST_MESSAGE) && GuardianCapture.isEnabled(app) &&
            GuardianNotificationListener.hasConnectedAccess(app) && snapshot.sameProtectionAs(epoch())
    }.getOrDefault(false)

    fun latestContextAllowed(snapshot: Epoch): Boolean = runCatching {
        permitted(Access.LATEST_MESSAGE) && GuardianCapture.isEnabled(app) &&
            GuardianNotificationListener.hasConnectedAccess(app) && epoch() == snapshot
    }.getOrDefault(false)

    fun latestContext(snapshot: Epoch, includeConversation: Boolean = false, reviewAllowed: () -> Boolean): CompanionCapturedMessage? =
        latestContext(snapshot, includeConversation, null, reviewAllowed)

    fun latestContext(snapshot: Epoch, includeConversation: Boolean, target: CompanionMessageTarget?,
        reviewAllowed: () -> Boolean): CompanionCapturedMessage? =
        latestContext(snapshot, includeConversation, target, null, reviewAllowed)

    /** Re-fetch the original exact anchor in the original selector/mode.
     * A receipt never grants access, and a missing receipt means no result. */
    fun latestContext(snapshot: Epoch, includeConversation: Boolean, target: CompanionMessageTarget?,
        exactReceipt: String?, reviewAllowed: () -> Boolean): CompanionCapturedMessage? = runCatching {
        fun stillAllowed() = reviewAllowed() && latestContextAllowed(snapshot)
        if (!stillAllowed()) return@runCatching null
        val store = GuardianCaptureStore(app)
        val days = GuardianCapture.retention(app)
        val now = guardianInboxClock(app)
        (if (includeConversation || target != null) store.companionLatestConversationContext(days, now,
            ::stillAllowed, target, includeConversation, exactReceipt)
        else store.companionLatestMessageContext(days, now, ::stillAllowed, exactReceipt))?.takeIf { stillAllowed() }
    }.getOrNull()

    private fun latestMessage(unreadOnly: Boolean = false): String = runCatching {
        fun allowed() = permitted(Access.LATEST_MESSAGE) && GuardianCapture.isEnabled(app) &&
            GuardianNotificationListener.hasConnectedAccess(app)
        if (!allowed()) return@runCatching "Latest message unavailable. Check capture and notification access."
        val snapshot = epoch()
        val days = GuardianCapture.retention(app)
        val now = guardianInboxClock(app)
        val store = GuardianCaptureStore(app)
        // Never include this result in durable chat history or a provider payload.
        val result = if (unreadOnly) store.companionLatestSafeUnreadMessage(days, now) { allowed() && snapshot == epoch() }
            else store.companionLatestSafeMessage(days, now) { allowed() && snapshot == epoch() }
        if (!allowed() || snapshot != epoch()) "Latest message access changed. Ask again."
        else result ?: if (unreadOnly) "No eligible unread message can be displayed yet. Protected, paused, concealed and unverified messages stay private."
            else "No eligible latest message can be displayed yet. Protected, paused, concealed and unverified messages stay private."
    }.getOrDefault("Latest message unavailable. No cloud request was sent.")

    private fun notifications(): Int? = runCatching {
        fun allowed() = permitted(Access.NOTIFICATIONS) && GuardianNotificationListener.hasConnectedAccess(app)
        if (!allowed()) return@runCatching null
        GuardianNotificationListener.launcherNotificationBadges(app, ::allowed)
            ?.values?.count { !it.guarded() }?.takeIf { allowed() }
    }.getOrNull()

    fun primaryScopes(intent: CompanionLocalIntent): List<Access> = when (intent) {
        CompanionLocalIntent.TODAY, CompanionLocalIntent.TOMORROW -> listOf(Access.CALENDAR, Access.TASKS, Access.REMINDERS)
        CompanionLocalIntent.REMINDERS -> listOf(Access.REMINDERS)
        CompanionLocalIntent.TASKS -> listOf(Access.TASKS)
        CompanionLocalIntent.CALENDAR -> listOf(Access.CALENDAR)
        CompanionLocalIntent.NOTES -> listOf(Access.NOTES)
        CompanionLocalIntent.GUARDIAN -> listOf(Access.GUARDIAN)
        else -> emptyList()
    }
    /** Only an explicit, separate latest-message grant can return a transient safe preview. Never cloud-ready context. */
    fun answer(intent: CompanionLocalIntent): String {
        check(active())
        return when (intent) {
            CompanionLocalIntent.MESSAGES, CompanionLocalIntent.MESSAGES_TODAY -> if (!enabled(Access.MESSAGES))
                "What's Up count access is off. You can grant it in Companion options." else {
                val todayOnly = intent == CompanionLocalIntent.MESSAGES_TODAY
                CompanionLocalQuery.messages(captureCount(Access.MESSAGES, todayOnly), todayOnly)
            }
            CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalIntent.LATEST_UNREAD_MESSAGE -> if (!enabled(Access.LATEST_MESSAGE))
                "Latest message access is off. Grant it in Companion options to read permitted messages locally."
                else latestMessage(intent == CompanionLocalIntent.LATEST_UNREAD_MESSAGE)
            CompanionLocalIntent.NOTIFICATIONS -> if (!enabled(Access.NOTIFICATIONS))
                "Notification count access is off. You can grant it in Companion options." else CompanionLocalQuery.notifications(notifications())
            CompanionLocalIntent.MISSED -> answer(CompanionLocalIntent.MESSAGES) + "\n" + answer(CompanionLocalIntent.NOTIFICATIONS)
            CompanionLocalIntent.MISSED_TODAY -> answer(CompanionLocalIntent.MESSAGES_TODAY) + "\n" +
                answer(CompanionLocalIntent.NOTIFICATIONS) + " Active notifications are current, not a day-specific history."
            CompanionLocalIntent.HISTORY, CompanionLocalIntent.HISTORY_TODAY -> if (!enabled(Access.HISTORY))
                "Captured history access is off. You can grant it in Companion options."
            else CompanionLocalQuery.history(captureCount(Access.HISTORY, intent == CompanionLocalIntent.HISTORY_TODAY),
                intent == CompanionLocalIntent.HISTORY_TODAY)
            CompanionLocalIntent.GUARDIAN -> if (!enabled(Access.GUARDIAN))
                "Guardian summary access is off. You can grant it in Companion options."
            else CompanionLocalQuery.guardian(guardianRecent())
            else -> if (primaryScopes(intent).any(::enabled))
                "Unlock Nova Space to review permitted local records. Nothing has been read or sent to a provider yet."
            else "The requested Nova Space data access is off. You can grant individual access in Companion options. No cloud request was sent."
        }.also { check(active()) }
    }
}
