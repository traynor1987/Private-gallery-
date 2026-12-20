package uk.co.traynor.privategallery.home2

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class NovaCalendarMonthMarkersTest {
    private val month = YearMonth.of(2026, 12)
    private val zone = ZoneId.of("Europe/London")
    private fun day(number: Int) = month.atDay(number)
    private fun event(id: String, date: LocalDate, time: LocalTime? = null,
        repeat: NovaEventRepeat = NovaEventRepeat.NONE,
        skipped: Set<LocalDate> = emptySet(),
        description: String = "") = NovaCalendarEvent(id, id, description, date, time, zone, 90, repeat, skipped)

    @Test fun monthMarkersCountActualRecurringOccurrencesAndUnfinishedDueTasks() {
        val agenda = novaCalendarVisibleAgenda(
            listOf(event("Weekly", day(2), repeat = NovaEventRepeat.WEEKLY, skipped = setOf(day(9))),
                event("Late", day(16), time = LocalTime.of(23, 30))),
            listOf(NovaTask("a", "Task A", due = day(16)),
                NovaTask("b", "Task B", due = day(16)),
                NovaTask("done", "Done", due = day(17), completed = true),
                NovaTask("undated", "Undated"),
                NovaTask("other", "Outside", due = month.plusMonths(1).atDay(1))), "")
        val markers = agenda.monthMarkers(month, zone)
        assertEquals(setOf(day(2), day(16), day(17), day(23), day(30)), markers.keys)
        assertNull(markers[day(9)])
        assertEquals(NovaCalendarDayMarker(2, 2), markers[day(16)])
        assertEquals(NovaCalendarDayMarker(1, 0), markers[day(17)])
        assertEquals("2 Nova events, 2 tasks due", markers.getValue(day(16)).accessibilityLabel())
        assertEquals("1 Nova event", markers.getValue(day(17)).accessibilityLabel())
        assertEquals(agenda.eventsOn(day(16), zone).size, markers.getValue(day(16)).eventCount)
    }

    @Test fun agendaSearchAndMarkersUseExactlyTheSamePrivateRows() {
        val agenda = novaCalendarVisibleAgenda(
            listOf(event("Dentist", day(2), description = "Checkup"), event("Coffee", day(2))),
            listOf(NovaTask("check", "Checkup follow-up", due = day(3)),
                NovaTask("done", "Checkup done", due = day(4), completed = true)),
            "  CHECKUP  ")
        assertEquals(listOf("Dentist"), agenda.eventsOn(day(2), zone).map { it.event.id })
        assertEquals(listOf("check"), agenda.tasksByDate.getValue(day(3)).map { it.id })
        assertEquals(mapOf(day(2) to NovaCalendarDayMarker(1, 0),
            day(3) to NovaCalendarDayMarker(0, 1)), agenda.monthMarkers(month, zone))
        assertEquals("1 task due", agenda.monthMarkers(month, zone).getValue(day(3)).accessibilityLabel())
    }

    @Test fun emptyAndLeapMonthRespectExactBoundaries() {
        val leap = YearMonth.of(2028, 2)
        val agenda = novaCalendarVisibleAgenda(
            listOf(event("Previous", leap.atDay(1).minusDays(1)),
                event("Leap day", leap.atEndOfMonth()),
                event("Next", leap.atEndOfMonth().plusDays(1))), emptyList(), "")
        assertEquals(setOf(leap.atEndOfMonth()), agenda.monthMarkers(leap, zone).keys)
        assertTrue(novaCalendarVisibleAgenda(emptyList(), emptyList(), "").monthMarkers(leap, zone).isEmpty())
    }
}
