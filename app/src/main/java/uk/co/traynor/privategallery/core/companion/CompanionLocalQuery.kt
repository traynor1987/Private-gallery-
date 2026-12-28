package uk.co.traynor.privategallery.core.companion

import java.util.Locale

/** Narrow local intent vocabulary. Unsupported wording never grants broader record access. */
internal enum class CompanionLocalIntent {
    MESSAGES, NOTIFICATIONS, MISSED, TODAY, TOMORROW, REMINDERS, TASKS, CALENDAR, NOTES
}

internal object CompanionLocalQuery {
    fun intent(raw: String, previous: CompanionLocalIntent?): CompanionLocalIntent? {
        val text = raw.trim().lowercase(Locale.ROOT).replace('’', '\'').trimEnd('?', '.', '!').trim()
        return when (text) {
            "now", "and now", "refresh", "check again", "what about now" -> previous
            "any messages", "any new messages", "unread messages", "new messages", "my messages", "check messages",
            "any important messages", "important messages", "do i have any messages", "what messages do i have" -> CompanionLocalIntent.MESSAGES
            "notifications", "safe notifications", "any notifications", "what notifications do i have" -> CompanionLocalIntent.NOTIFICATIONS
            "what have i missed", "what have i missed today", "anything new" -> CompanionLocalIntent.MISSED
            "today", "my day", "daily briefing", "what's my day like", "what's happening today", "what is happening today",
            "whats happening today", "what's on today", "whats on today", "what am i doing today", "summarise my day",
            "summarize my day", "briefing" -> CompanionLocalIntent.TODAY
            "tomorrow", "what's on tomorrow", "whats on tomorrow", "what is on tomorrow", "what am i doing tomorrow" -> CompanionLocalIntent.TOMORROW
            "my reminders", "what reminders do i have", "any reminders", "what reminders have i got" -> CompanionLocalIntent.REMINDERS
            "my tasks", "what tasks do i have", "any tasks" -> CompanionLocalIntent.TASKS
            "my calendar", "what's on my calendar", "what is on my calendar" -> CompanionLocalIntent.CALENDAR
            "my notes", "what notes do i have", "any notes" -> CompanionLocalIntent.NOTES
            else -> null
        }
    }

    /** Null denotes unavailable, not zero. Only aggregate safe counts leave the source. */
    fun messages(count: Int?) = if (count == null)
        "Eligible unread captures unavailable. No message text is included or sent to a provider."
    else "What's Up has $count eligible unread ${if (count == 1) "capture" else "captures"}. Protected, concealed and paused conversations are excluded."

    fun notifications(sources: Int?) = if (sources == null)
        "Safe active notification sources unavailable."
    else "$sources non-messaging app/profile ${if (sources == 1) "source has" else "sources have"} active eligible notifications. This is a source count, not a notification or unread-message total."
}
