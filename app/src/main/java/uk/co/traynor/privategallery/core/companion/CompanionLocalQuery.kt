package uk.co.traynor.privategallery.core.companion

import java.util.Locale

/** Narrow local intent vocabulary. Unsupported wording never grants broader record access. */
internal enum class CompanionLocalIntent {
    MESSAGES, NOTIFICATIONS, MISSED, TODAY, TOMORROW, REMINDERS, TASKS, CALENDAR, NOTES, HISTORY, HISTORY_TODAY, GUARDIAN, MESSAGES_TODAY, MISSED_TODAY, LATEST_MESSAGE
}

internal object CompanionLocalQuery {
    fun intent(raw: String, previous: CompanionLocalIntent?): CompanionLocalIntent? {
        val text = raw.trim().lowercase(Locale.ROOT).replace('’', '\'').trimEnd('?', '.', '!').trim()
        return when (text) {
            "now", "and now", "refresh", "check again", "what about now" -> previous
            "any messages", "any new messages", "unread messages", "new messages", "my messages", "check messages",
            "any important messages", "important messages", "do i have any messages", "what messages do i have" -> CompanionLocalIntent.MESSAGES
            "latest message", "last message", "latest messages", "read my latest message",
            "read my last message", "what does my latest message say", "what does my last message say",
            "what did my latest message say", "what did my last message say", "what does my newest message say",
            "what was my last message", "what was my latest message", "show my latest message",
            "tell me my latest message", "tell me what my latest message says",
            "what does my latest authorised message say", "what does my latest authorized message say",
            "what did my latest whatsapp message say" -> CompanionLocalIntent.LATEST_MESSAGE
            "notifications", "safe notifications", "any notifications", "what notifications do i have" -> CompanionLocalIntent.NOTIFICATIONS
            "what have i missed", "anything new" -> CompanionLocalIntent.MISSED
            "what have i missed today", "anything new today" -> CompanionLocalIntent.MISSED_TODAY
            "any unread messages today", "any new messages today", "unread messages today",
            "how many unread messages today", "what unread messages do i have today" -> CompanionLocalIntent.MESSAGES_TODAY
            "message history", "how many messages", "how many captured messages", "review message history",
            "how many messages have i received", "what is my message history" -> CompanionLocalIntent.HISTORY
            "messages today", "how many messages today", "how many messages did i get today",
            "how many messages have i received today" -> CompanionLocalIntent.HISTORY_TODAY
            "guardian", "guardian status", "any guardian warnings", "any concerning messages", "any harmful messages",
            "any upsetting messages", "what has guardian found", "what has nova detected" -> CompanionLocalIntent.GUARDIAN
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

    /** A deterministic, honest offline assistant. This is not a local language model. */
    fun offlineHelp(raw: String, disconnected: Boolean): String {
        val text = raw.trim().lowercase(Locale.ROOT).trimEnd('?', '.', '!').trim()
        val state = if (disconnected) "I'm offline right now." else "I'm in local-only mode."
        val greeting = text in setOf("hi", "hello", "hey", "hey nova", "hello nova", "hi nova",
            "good morning", "good afternoon", "good evening", "how are you")
        return if (greeting) "Hey! $state I can still check your permitted messages, tasks and reminders, or help you set a reminder. What do you need?"
        else "$state No cloud question was sent. Try “What does my latest message say?”, “What have I missed?”, “What's on today?”, or “Remind me to buy bread tomorrow at 10:00”. I can't answer arbitrary AI questions without a connected provider."
    }

    /** Null denotes unavailable, not zero. Only aggregate safe counts leave the source. */
    fun messages(count: Int?, todayOnly: Boolean = false): String {
        val scope = if (todayOnly) " today" else ""
        return if (count == null)
            "Eligible unread captures$scope unavailable. No message text is included or sent to a provider."
        else "What's Up has $count eligible unread ${if (count == 1) "capture" else "captures"}$scope. Protected, concealed and paused conversations are excluded."
    }

    fun history(count: Int?, todayOnly: Boolean): String {
        val scope = if (todayOnly) "today" else "within retained history"
        return if (count == null) "Eligible captured history unavailable. No message text was sent to a provider."
        else "$count eligible captured ${if (count == 1) "message" else "messages"} $scope, including already-read captures. Protected, concealed and paused sources are omitted. This is captured history, not the source app's entire archive."
    }

    /** Aggregate only; no source identities, stored summaries, text or diagnostic claims. */
    fun guardian(statuses: List<CompanionIncomingAnalysis?>?): String {
        if (statuses == null) return "Guardian assessment summary unavailable. No safety conclusion can be drawn."
        if (statuses.isEmpty()) return "No eligible recent sources were available for this Guardian summary. Protected or excluded sources are not counted. This does not mean all messages are safe."
        val caution = statuses.count { it == CompanionIncomingAnalysis.CAUTION }
        val warning = statuses.count { it == CompanionIncomingAnalysis.HARMFUL }
        val lower = statuses.count { it == CompanionIncomingAnalysis.LOWER }
        val unknown = statuses.size - caution - warning - lower
        return "Recent eligible unread Guardian review (up to 8 captures): $caution caution, $warning higher-concern, $lower lower-concern, $unknown pending, inconclusive or unavailable. These are saved AI assessments where verified, not diagnoses or a safety guarantee. Protected or excluded sources are not counted."
    }

    fun notifications(sources: Int?) = if (sources == null)
        "Safe active notification sources unavailable."
    else "$sources non-messaging app/profile ${if (sources == 1) "source has" else "sources have"} active eligible notifications. This is a source count, not a notification or unread-message total."
}
