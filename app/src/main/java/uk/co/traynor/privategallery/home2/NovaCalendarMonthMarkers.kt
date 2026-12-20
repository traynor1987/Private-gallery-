package uk.co.traynor.privategallery.home2

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Private, already-authorised Nova records only; never queries Android's calendar provider. */
internal data class NovaCalendarVisibleAgenda(
    private val events: List<NovaCalendarEvent>,
    val tasksByDate: Map<LocalDate, List<NovaTask>>,
) {
    fun eventsOn(day: LocalDate, displayZone: ZoneId): List<NovaOccurrence> =
        events.flatMap { it.occurrencesOn(day, displayZone) }.sortedBy { it.start }

    fun monthMarkers(month: YearMonth, displayZone: ZoneId): Map<LocalDate, NovaCalendarDayMarker> =
        (1..month.lengthOfMonth()).mapNotNull { dayOfMonth ->
            val day = month.atDay(dayOfMonth)
            val marker = NovaCalendarDayMarker(
                events.sumOf { it.occurrencesOn(day, displayZone).size },
                tasksByDate[day].orEmpty().size,
            )
            (day to marker).takeIf { marker.eventCount > 0 || marker.taskCount > 0 }
        }.toMap()
}

internal data class NovaCalendarDayMarker(val eventCount: Int, val taskCount: Int) {
    fun accessibilityLabel(): String = buildList {
        if (eventCount > 0) add("$eventCount Nova " + if (eventCount == 1) "event" else "events")
        if (taskCount > 0) add("$taskCount " + if (taskCount == 1) "task due" else "tasks due")
    }.joinToString(", ")
}

/** Use the same event search and unfinished task filter for agenda and month markers. */
internal fun novaCalendarVisibleAgenda(
    events: List<NovaCalendarEvent>,
    tasks: List<NovaTask>,
    query: String,
): NovaCalendarVisibleAgenda {
    val search = query.trim()
    return NovaCalendarVisibleAgenda(
        events.filter { it.title.contains(search, true) || it.description.contains(search, true) },
        tasks.filter { !it.completed && it.title.contains(search, true) }
            .mapNotNull { task -> task.due?.let { day -> day to task } }
            .groupBy({ it.first }, { it.second }),
    )
}
