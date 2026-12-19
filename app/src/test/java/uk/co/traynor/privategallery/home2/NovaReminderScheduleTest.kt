package uk.co.traynor.privategallery.home2

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaReminderScheduleTest {
    private val london = ZoneId.of("Europe/London")
    private val utc = ZoneId.of("UTC")

    @Test fun calendarKeepsLocalHourAcrossDstAndSkipsExceptions() {
        val schedule = NovaReminderSchedule(LocalDate.parse("2026-03-28"), LocalTime.of(9, 0),
            london, NovaEventRepeat.DAILY, setOf(LocalDate.parse("2026-03-29")), 15)
        assertEquals(Instant.parse("2026-03-30T07:45:00Z"),
            schedule.nextAfter(Instant.parse("2026-03-28T08:45:00Z"), utc))
    }

    @Test fun taskFollowsCurrentZoneAndDoesNotRepeatWithoutANewTask() {
        val schedule = NovaReminderSchedule(LocalDate.parse("2026-04-02"), LocalTime.of(9, 0))
        assertEquals(Instant.parse("2026-04-02T08:00:00Z"),
            schedule.nextAfter(Instant.parse("2026-04-01T12:00:00Z"), london))
        assertNull(schedule.nextAfter(Instant.parse("2026-04-02T08:00:00Z"), london))
    }

    @Test fun monthlyRecurrenceRetainsOriginalDayAndLeadMayCrossMidnight() {
        val schedule = NovaReminderSchedule(LocalDate.parse("2026-01-31"), LocalTime.MIDNIGHT,
            utc, NovaEventRepeat.MONTHLY, emptySet(), 30)
        assertEquals(Instant.parse("2026-02-27T23:30:00Z"),
            schedule.nextAfter(Instant.parse("2026-02-02T00:00:00Z"), utc))
        assertEquals(Instant.parse("2026-03-30T23:30:00Z"),
            schedule.nextAfter(Instant.parse("2026-02-27T23:30:00Z"), utc))
    }

    @Test fun persistentTaskWaitsUntilDueAndSurvivesDuplicateDispatch() {
        val task = NovaTask("synthetic", "Synthetic", due = LocalDate.parse("2026-12-20"),
            remindAt = LocalTime.NOON, persistentReminder = true)
        val schedule = requireNotNull(taskReminderSchedule(task))
        val initial = NovaReminderEntry(schedule, Instant.parse("2026-12-19T09:00:00Z"))
        assertFalse(NovaReminderEntry.initial(schedule, Instant.parse("2026-12-19T09:00:00Z"), utc).outstanding)
        assertTrue(NovaReminderEntry.initial(schedule, Instant.parse("2026-12-21T09:00:00Z"), utc).outstanding)
        assertFalse(initial.afterDispatch(Instant.parse("2026-12-20T11:59:59Z"), utc).outstanding)
        val delivered = initial.afterDispatch(Instant.parse("2026-12-20T12:00:00Z"), utc)
        assertTrue(delivered.outstanding)
        assertNull(delivered.next(ZoneId.of("America/Los_Angeles")))
        assertEquals(delivered, delivered.afterDispatch(Instant.parse("2026-12-21T10:00:00Z"), utc))
        assertNull(taskReminderSchedule(task.copy(completed = true)))
        assertNull(taskReminderSchedule(task.copy(remindAt = null)))
    }

    @Test fun snoozeKeepsOriginalDueDateAndReturnsOnlyWhenDelayExpires() {
        val due = Instant.parse("2026-12-20T12:00:00Z")
        val schedule = NovaReminderSchedule(LocalDate.parse("2026-12-20"), LocalTime.NOON,
            utc, persistentUntilDone = true)
        val initial = NovaReminderEntry.initial(schedule, due.minusSeconds(60), utc)
        assertNull(initial.snooze(due, 15))
        val delivered = initial.afterDispatch(due, utc)
        assertNull(delivered.snooze(due, 120))
        val snoozed = requireNotNull(delivered.snooze(due, 15))
        assertEquals(schedule, snoozed.schedule)
        assertFalse(snoozed.outstanding)
        assertEquals(due.plusSeconds(900), snoozed.next(london))
        assertEquals(snoozed, snoozed.afterDispatch(due.plusSeconds(899), utc))
        assertNull(snoozed.snooze(due.plusSeconds(10), 15))
        val redelivered = snoozed.afterDispatch(due.plusSeconds(900), utc)
        assertTrue(redelivered.outstanding)
        assertNull(redelivered.snoozedUntil)
        assertEquals(schedule, redelivered.schedule)
    }

    @Test fun existingOneShotAndCalendarDoNotBecomePersistent() {
        val date = LocalDate.parse("2026-12-20")
        val task = NovaTask("synthetic", "Synthetic", due = date, remindAt = LocalTime.NOON)
        val initial = NovaReminderEntry(requireNotNull(taskReminderSchedule(task)), Instant.parse("2026-12-19T09:00:00Z"))
        val delivered = initial.afterDispatch(Instant.parse("2026-12-20T12:00:00Z"), utc)
        assertFalse(delivered.outstanding)
        assertEquals(Instant.parse("2026-12-20T12:00:00Z"), delivered.cursor)
        val recurring = NovaReminderEntry(NovaReminderSchedule(date, LocalTime.NOON, repeat = NovaEventRepeat.DAILY),
            Instant.parse("2026-12-19T09:00:00Z"))
        assertFalse(recurring.afterDispatch(Instant.parse("2026-12-20T12:00:00Z"), utc).outstanding)
    }
}
