package uk.co.traynor.privategallery.core.companion

import java.util.Locale
import java.math.BigDecimal
import java.math.MathContext
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Narrow local intent vocabulary. Unsupported wording never grants broader record access. */
internal enum class CompanionLocalIntent {
    MESSAGES, NOTIFICATIONS, MISSED, TODAY, TOMORROW, REMINDERS, TASKS, CALENDAR, NOTES, HISTORY, HISTORY_TODAY, GUARDIAN, MESSAGES_TODAY, MISSED_TODAY, LATEST_MESSAGE, LATEST_UNREAD_MESSAGE
}

internal object CompanionLocalQuery {
    private fun normalised(raw: String) = raw.trim().lowercase(Locale.ROOT).replace('’', '\'').trimEnd('?', '.', '!').trim()
        .replace(Regex(" +"), " ").removePrefix("please ").removeSuffix(" please")
        .replaceFirst(Regex("^(?:can|could|would) you (?:please )?"), "")

    private val latest = "(?:my |the )?(?:latest|last|newest|most recent) (?:authori[sz]ed |permitted |safe )?(?:message|text)"

    private val interpretation = Regex(
        "^(?:what (?:does|did) $latest (?:say|mean)|tell me what $latest (?:says|said|means|meant)|(?:analyse|analyze|explain|summari[sz]e|interpret) $latest)$")
    private val localRead = Regex("^(?:(?:what (?:does|did) $latest say)|(?:what (?:is|was) $latest)|(?:read|show|tell me) $latest|tell me what $latest (?:says|said)|$latest)$")
    private val conversation = Regex("^(?:analyse|analyze|explain|summari[sz]e|interpret|review) (?:my |the )?(?:latest |last |most recent )?(?:full )?(?:conversation|message thread)$")
    private val localSuffix = Regex(" (?:locally|offline|without ai|without cloud|without the cloud)$")
    // Exact bounded everyday requests for the newest eligible unread capture, not an archive export.
    private val unreadContext = setOf("check my messages", "check messages", "any messages",
        "any new messages", "do i have any messages", "do i have any new messages",
        "have i got any messages", "have i got any new messages", "what messages do i have",
        "show my new messages", "read my new messages", "any unread messages", "check my new messages")

    fun explicitLocalOnly(raw: String): Boolean = localSuffix.containsMatchIn(normalised(raw))
    fun explicitDomainDayOffset(raw: String): Long? = localSuffix.replace(normalised(raw), "").let {
        when {
            it.endsWith(" today") -> 0L
            it.endsWith(" tomorrow") -> 1L
            else -> null
        }
    }
    fun latestMessageAiIntent(raw: String): Boolean = normalised(raw).let {
        !explicitLocalOnly(raw) && (interpretation.matches(it) || conversation.matches(it) || it in unreadContext)
    }
    fun includeConversation(raw: String): Boolean = normalised(raw).let {
        conversation.matches(it) || interpretation.matches(it) && !it.endsWith(" say") && !it.endsWith(" says") && !it.endsWith(" said")
    }
    /** Context is reused only for a narrow explicit follow-up to a live, eligible message AI answer. */
    fun capturedFollowUp(raw: String): Boolean = !explicitLocalOnly(raw) && normalised(raw) in setOf(
        "what should i reply", "what should i say back", "how should i respond", "how do i reply",
        "explain that message", "explain that conversation", "explain more", "is that message harmful",
        "why is that message concerning", "summarise that conversation", "summarize that conversation",
        "what did they ask me to buy", "what did he ask me to buy", "what did she ask me to buy",
        "what did they ask me to do", "what did he ask me to do", "what did she ask me to do",
        "what did they say earlier", "what did he say earlier", "what did she say earlier",
        "what did they mean", "what did he mean", "what did she mean",
        "what did they want", "what did he want", "what did she want")

    /** A distinct request for analysis in authenticated Primary, not a floating
     * count, ordinary cloud prompt, or permission to transmit records. */
    fun primaryDomainIntent(raw: String): CompanionLocalIntent? =
        CompanionDomainIntent.match(localSuffix.replace(normalised(raw), ""))?.let {
            CompanionLocalIntent.valueOf(it.name)
        }

    fun primaryDomainAiIntent(raw: String): CompanionLocalIntent? =
        if (explicitLocalOnly(raw)) null else primaryDomainIntent(raw)

    fun intent(raw: String, previous: CompanionLocalIntent?): CompanionLocalIntent? {
        val text = normalised(raw)
        val localBase = localSuffix.replace(text, "")
        if (localBase in unreadContext) return CompanionLocalIntent.LATEST_UNREAD_MESSAGE
        if (interpretation.matches(localBase) || localRead.matches(localBase) || conversation.matches(localBase))
            return CompanionLocalIntent.LATEST_MESSAGE
        // An explicit local-only modifier still allows a local Primary review.
        // It never becomes a cloud analysis request.
        primaryDomainIntent(raw)?.let { return it }
        val datedLookup = Regex("^(?:what (reminders|tasks) do i have|(?:my |what(?:'s| is) on my )(calendar))(?: (?:for )?(?:today|tomorrow))$")
            .matchEntire(localBase)
        if (datedLookup != null) {
            val domain = datedLookup.groupValues[1].ifEmpty { datedLookup.groupValues[2] }
            return CompanionLocalIntent.valueOf(domain.uppercase(Locale.ROOT))
        }
        return when (localBase) {
            "now", "and now", "refresh", "check again", "what about now" -> previous
            "unread messages", "new messages", "my messages", "how many unread messages", "unread message count",
            "any important messages", "important messages" -> CompanionLocalIntent.MESSAGES
            "latest message", "last message", "latest messages", "read my latest message",
            "read my last message", "what does my latest message say", "what does my last message say",
            "what did my latest message say", "what did my last message say", "what does my newest message say",
            "what was my last message", "what was my latest message", "show my latest message",
            "tell me my latest message", "tell me what my latest message says",
            "what does my latest authorised message say", "what does my latest authorized message say" -> CompanionLocalIntent.LATEST_MESSAGE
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

    /** Simple, exact local utilities. They never inspect private records, evaluate
     * arbitrary code, or imply that a local language model is running. */
    fun localUtility(raw: String, now: ZonedDateTime = ZonedDateTime.now()): String? {
        if (raw.length > 120 || raw.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
        val text = raw.trim().lowercase(Locale.ROOT).replace('’', '\'').trimEnd('?', '.', '!').trim()
        when (text) {
            "what is today's date", "what is the date today", "what date is it today", "what day is today" ->
                return now.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
            "what is tomorrow's date", "what date is tomorrow", "what day is tomorrow" ->
                return now.toLocalDate().plusDays(1).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        }
        val expression = Regex("""^(?:what is |what's |calculate )?(-?[0-9]{1,12}(?:\.[0-9]{1,8})?) *([+\-*/×÷]) *(-?[0-9]{1,12}(?:\.[0-9]{1,8})?)$""")
            .matchEntire(text) ?: return null
        val left = BigDecimal(expression.groupValues[1])
        val right = BigDecimal(expression.groupValues[3])
        val op = expression.groupValues[2]
        if (op in setOf("/", "÷") && right.signum() == 0) return "Division by zero is undefined. Calculated locally."
        val result = when (op) {
            "+" -> left.add(right)
            "-" -> left.subtract(right)
            "*", "×" -> left.multiply(right)
            else -> left.divide(right, MathContext.DECIMAL64)
        }
        return "= ${result.stripTrailingZeros().toPlainString()} · Calculated locally."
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
