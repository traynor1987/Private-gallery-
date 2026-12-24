package uk.co.traynor.privategallery.launcher;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class NativeHistoryTimelineKeyTest {
    @Test public void mixedSmsAndMmsSortNewestFirstAndKeepSeparateIds() {
        List<NativeHistoryTimelineKey> rows = new ArrayList<>(Arrays.asList(
                NativeHistoryTimelineKey.sms(7, 10001),
                NativeHistoryTimelineKey.sms(8, 7000),
                NativeHistoryTimelineKey.mms(7, 10),
                NativeHistoryTimelineKey.mms(9, 15)));
        Collections.sort(rows);
        assertEquals("mms-9", rows.get(0).getStableId());
        assertEquals("sms-7", rows.get(1).getStableId());
        assertEquals("mms-7", rows.get(2).getStableId());
        assertEquals("sms-8", rows.get(3).getStableId());
        assertEquals(10000L, rows.get(2).getEpochMillis());
    }

    @Test public void equalTimestampsAreDeterministicAndInvalidTimesFailClosed() {
        List<NativeHistoryTimelineKey> rows = new ArrayList<>(Arrays.asList(
                NativeHistoryTimelineKey.mms(99, 1),
                NativeHistoryTimelineKey.sms(1, 1000),
                NativeHistoryTimelineKey.sms(4, 1000)));
        Collections.sort(rows);
        assertEquals("sms-4", rows.get(0).getStableId());
        assertEquals("sms-1", rows.get(1).getStableId());
        assertEquals("mms-99", rows.get(2).getStableId());
        assertNull(NativeHistoryTimelineKey.mms(1, Long.MAX_VALUE));
        assertNull(NativeHistoryTimelineKey.sms(-1, 0));
        assertNull(NativeHistoryTimelineKey.sms(1, -1));
        assertNull(NativeHistoryTimelineKey.mms(1, -1));
    }
}
