package uk.co.traynor.privategallery.core.companion

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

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
