package uk.co.traynor.privategallery.core.companion

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** A proposed title/date/time only, never a saved task or an authority grant. */
internal data class CompanionReminderDraft(val title: String, val date: LocalDate?, val time: LocalTime?) {
    override fun toString() = "CompanionReminderDraft(redacted)"

    companion object {
        /** The command is entered by the owner. No notification/system data is read. */
        fun fromOwnerText(raw: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): CompanionReminderDraft? {
            val quick = CompanionReminderPolicy.quickDraft(raw, zone, now).orElse(null)
            if (quick != null) return CompanionReminderDraft(quick.title(), quick.date(), quick.time())
            if (raw.trim().startsWith("remind me to ", ignoreCase = true)) return null
            val suggestion = CompanionMessageReminderPolicy.suggestFloatingOwnerInput(true, true) { raw }.orElse(null)
                ?: return null
            return fromSelectedSuggestion(suggestion, now, zone)
        }

        /** Only a previously approved exact-source suggestion is accepted here.
         * Recognition of a relative date never authorizes storage or notification. */
        fun fromSelectedSuggestion(suggestion: CompanionMessageReminderPolicy.Suggestion,
            now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): CompanionReminderDraft {
            val excerpt = suggestion.excerpt()
            val parsed = CompanionReminderPolicy.quickDraft("remind me to $excerpt", zone, now).orElse(null)
            return if (parsed == null) CompanionReminderDraft(excerpt, null, null)
                else CompanionReminderDraft(parsed.title(), parsed.date(), parsed.time())
        }

        /** Narrow, explicit scheduling follow-up for an existing unsaved draft.
         * No guessed date or time and no implicit approval. The owner must still
         * review and confirm the complete exact draft in the visible form. */
        fun withOwnerSchedule(draft: CompanionReminderDraft, raw: String,
            now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): CompanionReminderDraft? {
            if (raw.length > 80 || raw.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
            val text = raw.trim().lowercase(Locale.ROOT).trimEnd('?', '.', '!').trim()
            val schedule = Regex("""^(?:on )?(today|tomorrow|[0-9]{4}-[0-9]{2}-[0-9]{2})(?: at (.+))?$""")
                .matchEntire(text)
            val timeOnly = Regex("""^(?:at )?([0-9]{1,2}(?::[0-9]{2})?(?: ?[ap]m)?)$""")
                .matchEntire(text)
            val today = now.atZone(zone).toLocalDate()
            val date = if (schedule == null) draft.date else when (val value = schedule.groupValues[1]) {
                "today" -> today
                "tomorrow" -> today.plusDays(1)
                else -> runCatching { LocalDate.parse(value) }.getOrNull() ?: return null
            }
            if (schedule == null && timeOnly == null || date != null && date.isBefore(today)) return null
            val timeText = if (schedule != null) schedule.groupValues[2].takeIf(String::isNotBlank)
                else timeOnly?.groupValues?.get(1)
            val at = if (timeText == null) draft.time else {
                val match = Regex("""^([0-9]{1,2})(?::([0-9]{2}))?(?: ?([ap]m))?$""").matchEntire(timeText)
                    ?: return null
                val hour = match.groupValues[1].toInt()
                val min = match.groupValues[2].ifBlank { "00" }.toInt()
                val period = match.groupValues[3]
                // A bare hour is ambiguous; require HH:mm or explicit am/pm.
                if (period.isBlank() && match.groupValues[2].isBlank()) return null
                val h = if (period.isBlank()) hour else {
                    if (hour !in 1..12) return null
                    hour % 12 + if (period == "pm") 12 else 0
                }
                runCatching { LocalTime.of(h, min) }.getOrNull() ?: return null
            }
            if (date != null && at != null && !CompanionReminderPolicy.futureTime(date, at, zone, now)) return null
            return draft.copy(date = date, time = at)
        }

        fun confirmed(title: String, date: String, time: String,
            now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): CompanionReminderDraft? {
            val clean = title.trim()
            if (clean.isBlank() || clean.length > 200 || clean.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
            if (!date.trim().matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) || !time.trim().matches(Regex("[0-9]{2}:[0-9]{2}"))) return null
            val due = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return null
            val at = runCatching { LocalTime.parse(time.trim()) }.getOrNull() ?: return null
            if (!CompanionReminderPolicy.futureTime(due, at, zone, now)) return null
            return CompanionReminderDraft(clean, due, at)
        }
    }
}
