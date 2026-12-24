package uk.co.traynor.privategallery.home2

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class NovaReminderSchedule(
    val date: LocalDate,
    val time: LocalTime,
    val zone: ZoneId? = null,
    val repeat: NovaEventRepeat = NovaEventRepeat.NONE,
    val skippedDates: Set<LocalDate> = emptySet(),
    val minutesBefore: Int = 0,
    val persistentUntilDone: Boolean = false,
) {
    init {
        require(minutesBefore in 0..1440)
        require(!persistentUntilDone || (repeat == NovaEventRepeat.NONE && skippedDates.isEmpty() && minutesBefore == 0))
    }

    fun nextAfter(after: Instant, deviceZone: ZoneId): Instant? {
        val localZone = zone ?: deviceZone
        val firstPossible = after.plusSeconds(minutesBefore * 60L).atZone(localZone).toLocalDate()
        val dates = when (repeat) {
            NovaEventRepeat.NONE -> sequenceOf(date)
            NovaEventRepeat.DAILY -> generateSequence(maxOf(date, firstPossible)) { it.plusDays(1) }
            NovaEventRepeat.WEEKLY -> {
                val offset = maxOf(0L, ChronoUnit.DAYS.between(date, firstPossible)) / 7
                generateSequence(date.plusWeeks(offset)) { it.plusWeeks(1) }
            }
            NovaEventRepeat.MONTHLY -> {
                val offset = maxOf(0L, ChronoUnit.MONTHS.between(YearMonth.from(date), YearMonth.from(firstPossible)))
                generateSequence(offset) { it + 1 }.map(date::plusMonths)
            }
            NovaEventRepeat.YEARLY -> {
                val offset = maxOf(0L, firstPossible.year.toLong() - date.year)
                generateSequence(offset) { it + 1 }.map(date::plusYears)
            }
        }
        return dates.takeWhile { it.year <= 9999 }.filterNot { it in skippedDates }
            .map { it.atTime(time).atZone(localZone).toInstant().minusSeconds(minutesBefore * 60L) }
            .firstOrNull { it > after }
    }
}


/** Delivery metadata only. No task text, action authority or authentication bypass. */
internal data class NovaReminderEntry(
    val schedule: NovaReminderSchedule, val cursor: Instant, val pending: Boolean = false,
    val snoozedUntil: Instant? = null,
) {
    init { require(snoozedUntil == null || (schedule.persistentUntilDone && !pending)) }
    fun next(zone: ZoneId): Instant? = if (outstanding) null else snoozedUntil ?: schedule.nextAfter(cursor, zone)
    fun isDue(now: Instant, zone: ZoneId): Boolean = next(zone)?.let { it <= now } == true
    fun afterDispatch(now: Instant, zone: ZoneId): NovaReminderEntry =
        if (isDue(now, zone)) copy(cursor = now, pending = schedule.persistentUntilDone, snoozedUntil = null) else this
    val outstanding: Boolean get() = schedule.persistentUntilDone && pending

    /** Delivery delay only: does not change the original task, due date or recurrence. */
    fun snooze(now: Instant, minutes: Int): NovaReminderEntry? =
        if (outstanding && minutes == 15)
            copy(pending = false, snoozedUntil = now.plusSeconds(minutes * 60L))
        else null

    companion object {
        // Recover delivered/overdue persistent tasks after a portable restore or reopen.
        // Ordinary one-shot reminders retain their previous future-only behavior.
        fun initial(schedule: NovaReminderSchedule, now: Instant, zone: ZoneId): NovaReminderEntry {
            val due = schedule.persistentUntilDone &&
                schedule.date.atTime(schedule.time).atZone(schedule.zone ?: zone).toInstant() <= now
            return NovaReminderEntry(schedule, now, due)
        }
    }
}

internal fun taskReminderSchedule(task: NovaTask): NovaReminderSchedule? {
    val date = task.due ?: return null
    val time = task.remindAt ?: return null
    return if (task.completed) null else NovaReminderSchedule(date, time, persistentUntilDone = task.persistentReminder)
}

internal fun calendarReminderSchedule(event: NovaCalendarEvent): NovaReminderSchedule? {
    val lead = event.reminderMinutes ?: return null
    return NovaReminderSchedule(event.firstDate, event.time ?: LocalTime.of(9, 0),
        event.zone.takeIf { event.time != null }, event.repeat, event.skippedDates, lead)
}
