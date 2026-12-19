package uk.co.traynor.privategallery.home2;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.TimeZone;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WorkspaceDateTimePolicyTest {
    @Test public void validSelectionAndInvalidEntryAreSeparate() {
        LocalDate today = LocalDate.of(2026, 12, 19);
        assertEquals(today, WorkspaceDateTimePolicy.initialDate("", today));
        assertEquals(today, WorkspaceDateTimePolicy.initialDate("2026-02-30", today));
        assertEquals(today, WorkspaceDateTimePolicy.initialDate("0000-01-01", today));
        assertEquals(today, WorkspaceDateTimePolicy.initialDate("+10000-01-01", today));
        assertEquals(LocalDate.of(2024, 2, 29), WorkspaceDateTimePolicy.initialDate("2024-02-29", today));
    }

    @Test public void monthYearAndDateLimitsAreSafe() {
        assertEquals(LocalDate.of(2024, 2, 29), WorkspaceDateTimePolicy.stepDate(
            LocalDate.of(2024, 1, 31), WorkspaceDateTimePolicy.DatePart.MONTH, 1));
        assertEquals(LocalDate.of(2025, 2, 28), WorkspaceDateTimePolicy.stepDate(
            LocalDate.of(2024, 2, 29), WorkspaceDateTimePolicy.DatePart.YEAR, 1));
        assertEquals(LocalDate.of(2027, 1, 1), WorkspaceDateTimePolicy.stepDate(
            LocalDate.of(2026, 12, 31), WorkspaceDateTimePolicy.DatePart.DAY, 1));
        for (WorkspaceDateTimePolicy.DatePart part : WorkspaceDateTimePolicy.DatePart.values()) {
            assertEquals(WorkspaceDateTimePolicy.MIN_DATE, WorkspaceDateTimePolicy.stepDate(
                WorkspaceDateTimePolicy.MIN_DATE, part, -1));
            assertEquals(WorkspaceDateTimePolicy.MAX_DATE, WorkspaceDateTimePolicy.stepDate(
                WorkspaceDateTimePolicy.MAX_DATE, part, 1));
        }
    }

    @Test public void timeWrapsWithoutChangingSecondsOrDate() {
        assertEquals(LocalTime.of(0, 0, 17), WorkspaceDateTimePolicy.stepTime(LocalTime.of(23, 59, 17), 1));
        assertEquals(LocalTime.of(23, 55), WorkspaceDateTimePolicy.stepTime(LocalTime.MIDNIGHT, -5));
        assertEquals(LocalTime.NOON, WorkspaceDateTimePolicy.stepTime(LocalTime.MIDNIGHT, 720));
        assertEquals(LocalTime.of(8, 12), WorkspaceDateTimePolicy.initialTime("", LocalTime.of(8, 12, 59)));
        assertEquals(LocalTime.of(8, 12, 34), WorkspaceDateTimePolicy.initialTime("08:12:34", LocalTime.NOON));
    }

    @Test public void dateAndClockValuesDoNotFollowDeviceZone() {
        TimeZone prior = TimeZone.getDefault();
        try {
            for (String zone : new String[] {"Pacific/Kiritimati", "America/Adak", "Europe/London"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                assertEquals(LocalDate.of(2026, 3, 29), WorkspaceDateTimePolicy.initialDate(
                    "2026-03-29", LocalDate.of(2026, 1, 1)));
                assertEquals(LocalTime.of(1, 30), WorkspaceDateTimePolicy.initialTime("01:30", LocalTime.NOON));
            }
        } finally { TimeZone.setDefault(prior); }
    }
}
