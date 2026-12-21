package uk.co.traynor.privategallery.home2

import android.database.MatrixCursor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NovaAndroidCalendarRange107Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun visibleRangeProjectsTimedAndUtcAllDayAcrossDatesAndRetiresRead() {
        val zone = ZoneId.of("Europe/London")
        val start = LocalDate.of(2027, 3, 27)
        val dates = List(3) { start.plusDays(it.toLong()) }
        val timed = dates.associateWith { calendarDayWindow(it, zone) }
        val allDay = dates.associateWith { calendarDayWindow(it, ZoneOffset.UTC) }
        fun epoch(value: String) = Instant.parse(value).toEpochMilli()
        fun fixture() = MatrixCursor(arrayOf("begin", "end", "allDay", "title")).apply {
            addRow(arrayOf<Any>(epoch("2027-03-27T00:00:00Z"), epoch("2027-03-29T00:00:00Z"), 1, "Synthetic all day"))
            addRow(arrayOf<Any>(epoch("2027-03-27T23:30:00Z"), epoch("2027-03-28T00:30:00Z"), 0, "Synthetic overnight"))
            addRow(arrayOf<Any>(epoch("2027-03-29T00:00:00Z"), epoch("2027-03-29T00:00:00Z"), 0, "Synthetic point"))
        }
        val range = fixture().use { androidCalendarRangeRows(it, timed, allDay, zone) { true } }
        assertFalse(range.incomplete)
        assertEquals(listOf("Synthetic all day", "Synthetic overnight"), range.day(dates[0], "").events.map { it.title })
        assertEquals(listOf("Synthetic all day", "Synthetic overnight"), range.day(dates[1], "").events.map { it.title })
        assertEquals("Continues from earlier", range.day(dates[1], "overnight").events.single().time)
        assertEquals(listOf("Synthetic point"), range.day(dates[2], "").events.map { it.title })
        val markers = mergeAndroidCalendarMarkers(mapOf(dates[0] to NovaCalendarDayMarker(1, 1)), range, "overnight")
        assertEquals(NovaCalendarDayMarker(1, 1, 1), markers[dates[0]])
        assertEquals(NovaCalendarDayMarker(0, 0, 1), markers[dates[1]])
        assertFalse(markers.containsKey(dates[2]))
        var checks = 0
        fixture().use {
            assertThrows(IllegalStateException::class.java) {
                androidCalendarRangeRows(it, timed, allDay, zone) { ++checks < 2 }
            }
        }
        MatrixCursor(arrayOf("begin", "end", "allDay", "title")).use { cursor ->
            repeat(NovaAndroidCalendarRangePolicy.MAX_ROWS + 1) {
                cursor.addRow(arrayOf<Any>(epoch("2027-03-27T00:00:00Z"), epoch("2027-03-28T00:00:00Z"), 1, "Synthetic cap"))
            }
            val capped = androidCalendarRangeRows(cursor, timed, allDay, zone) { true }
            assertTrue(capped.incomplete)
            assertTrue(capped.day(dates[0], "").truncated)
            assertEquals(NovaAndroidCalendarRangePolicy.MAX_PER_DAY, capped.day(dates[0], "").events.size)
        }
    }

    @Test fun combinedAgendaDoesNotClaimEmptyWhenAndroidRowsOrPendingReadExist() {
        val ready = NovaAndroidCalendarRangePolicy.Availability.READY
        val pending = NovaAndroidCalendarRangePolicy.Availability.PENDING
        val visible = mutableStateOf(DeviceDay(listOf(DeviceOccurrence("Synthetic event", "All day")), false))
        val availability = mutableStateOf(ready)
        compose.setContent {
            Column {
                NovaAndroidCalendarAgendaRows(visible.value)
                NovaCalendarEmptyNotice(visible.value.events.isNotEmpty(), true, availability.value)
            }
        }
        val empty = "No matching NovaOS or Android events or task due dates in this view."
        val privateEmpty = "No private NovaOS events or task due dates in this view."
        compose.onNodeWithText("Synthetic event").assertIsDisplayed()
        compose.onNodeWithText("Android Calendar · All day · Read-only").assertIsDisplayed()
        compose.onNodeWithText(empty).assertDoesNotExist()
        compose.onNodeWithText(privateEmpty).assertDoesNotExist()
        compose.runOnIdle { visible.value = DeviceDay(emptyList(), false); availability.value = pending }
        compose.onNodeWithText("Synthetic event").assertDoesNotExist()
        compose.onNodeWithText(empty).assertDoesNotExist()
        compose.onNodeWithText(privateEmpty).assertDoesNotExist()
        compose.runOnIdle { availability.value = ready }
        compose.onNodeWithText(empty).assertIsDisplayed()
    }
}
