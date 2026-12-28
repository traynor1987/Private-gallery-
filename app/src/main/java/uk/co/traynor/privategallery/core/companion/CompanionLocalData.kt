package uk.co.traynor.privategallery.core.companion

import android.content.Context
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.launcher.capturedLauncherUnreadCount

/** Independent, default-deny local scope. These grants convey no cloud consent or preview authority. */
internal class CompanionLocalData(private val context: Context, private val active: () -> Boolean) {
    enum class Access(val label: String) {
        MESSAGES("What's Up eligible unread counts"), NOTIFICATIONS("Safe active notification counts"),
        REMINDERS("Primary reminders"), TASKS("Primary tasks"), CALENDAR("Primary calendar"), NOTES("Primary notes"),
    }
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("nova_companion_local_access", Context.MODE_PRIVATE)

    fun enabled(access: Access) = runCatching { prefs.getBoolean(access.name, false) }.getOrDefault(false)
    fun revision() = prefs.getLong("permission-revision", 0L)
    fun set(access: Access, enabled: Boolean) {
        synchronized(permissionLock) {
            if ((!enabled || active()) && enabled(access) != enabled)
                prefs.edit().putBoolean(access.name, enabled).putLong("permission-revision", revision() + 1).commit()
        }
    }
    companion object { private val permissionLock = Any() }
    private fun permitted(access: Access) = active() && enabled(access) &&
        uk.co.traynor.privategallery.launcher.capturedBadgeDisplayAllowed(app)
    /** Count replies are ephemeral and invalidated when the underlying protection/data revision changes. */
    data class Epoch(val permission: Long, val archive: Long, val notifications: Long,
                     val generation: Int, val paused: Any?)
    fun epoch() = Epoch(revision(), GuardianCaptureStore.archiveChanges.value,
        GuardianNotificationListener.launcherNotificationChanges.value,
        GuardianCapture.messageAnalysisCaptureGeneration(), GuardianWhatsUpPause.state.value)

    private fun unread(): Int? = runCatching {
        fun allowed() = permitted(Access.MESSAGES) && GuardianCapture.isEnabled(app)
        if (!allowed()) return@runCatching null
        val store = GuardianCaptureStore(app)
        val revision = GuardianCaptureStore.archiveChanges.value
        val generation = GuardianCapture.messageAnalysisCaptureGeneration()
        val pause = GuardianWhatsUpPause.current(app)
        val concealed = store.whatsUpConcealedConversations()
        val rows = store.whatsUpRows(GuardianCapture.retention(app), guardianInboxClock(app))
        val count = capturedLauncherUnreadCount(rows, concealed) { pause?.blocks(it) == true }
        count.takeIf { allowed() && revision == GuardianCaptureStore.archiveChanges.value &&
            generation == GuardianCapture.messageAnalysisCaptureGeneration() &&
            pause == GuardianWhatsUpPause.current(app) && concealed == store.whatsUpConcealedConversations() }
    }.getOrNull()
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
        else -> emptyList()
    }
    /** Never returns message content, notification metadata or cloud-ready context. */
    fun answer(intent: CompanionLocalIntent): String {
        check(active())
        return when (intent) {
            CompanionLocalIntent.MESSAGES -> if (!enabled(Access.MESSAGES))
                "What's Up count access is off. You can grant it in Companion options." else CompanionLocalQuery.messages(unread())
            CompanionLocalIntent.NOTIFICATIONS -> if (!enabled(Access.NOTIFICATIONS))
                "Notification count access is off. You can grant it in Companion options." else CompanionLocalQuery.notifications(notifications())
            CompanionLocalIntent.MISSED -> answer(CompanionLocalIntent.MESSAGES) + "\n" + answer(CompanionLocalIntent.NOTIFICATIONS)
            else -> if (primaryScopes(intent).any(::enabled))
                "Unlock Primary to review permitted local records. Nothing has been read or sent to a provider yet."
            else "The requested Primary data access is off. You can grant individual access in Companion options. No cloud request was sent."
        }.also { check(active()) }
    }
}
