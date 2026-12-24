package uk.co.traynor.privategallery.launcher;

import org.junit.Test;
import java.time.LocalDate;
import static org.junit.Assert.*;

public class NovaCapturedDateRangePolicyTest {
    @Test public void noFutureReversedOrMissingRangeCanBeApplied() {
        LocalDate today = LocalDate.of(2026, 12, 19);
        assertTrue(NovaCapturedDateRangePolicy.valid(today, today, today));
        assertTrue(NovaCapturedDateRangePolicy.valid(today.minusDays(6), today, today));
        assertFalse(NovaCapturedDateRangePolicy.valid(today, today.minusDays(1), today));
        assertFalse(NovaCapturedDateRangePolicy.valid(today, today.plusDays(1), today));
        assertFalse(NovaCapturedDateRangePolicy.valid(null, today, today));
        assertFalse(NovaCapturedDateRangePolicy.valid(today, null, today));
        assertFalse(NovaCapturedDateRangePolicy.valid(LocalDate.of(0, 12, 31), today, today));
    }

    @Test public void dateLabelsStayUkAndLeapDatesRemainExact() {
        LocalDate leap = LocalDate.of(2024, 2, 29);
        assertEquals("29/02/2024", NovaCapturedDateRangePolicy.label(leap));
        assertTrue(NovaCapturedDateRangePolicy.valid(leap, leap, LocalDate.of(2024, 3, 1)));
        assertEquals("Not chosen", NovaCapturedDateRangePolicy.label(null));
        assertEquals("01/02/2026", NovaCapturedDateRangePolicy.label(LocalDate.of(2026, 2, 1)));
    }
}
