package uk.co.traynor.privategallery.home2;

import java.time.*;
import java.util.*;

public final class NovaAndroidCalendarRangePolicyTest {
    private static int checks;
    private static void check(boolean ok) { if (!ok) throw new AssertionError("Calendar range assertion " + (checks+1)); checks++; }
    @org.junit.Test public void boundedRangeAndHonestEmpty() { verify(); }

    public static void verify() {
        var first=LocalDate.of(2026,12,1);
        var days=new ArrayList<LocalDate>();
        for(int i=0;i<31;i++) days.add(first.plusDays(i));
        check(NovaAndroidCalendarRangePolicy.validDates(days));
        days.add(first.plusDays(31)); check(!NovaAndroidCalendarRangePolicy.validDates(days));
        check(NovaAndroidCalendarRangePolicy.validDates(List.of(first)));
        check(!NovaAndroidCalendarRangePolicy.validDates(List.of(first,first.plusDays(2))));
        check(!NovaAndroidCalendarRangePolicy.validDates(List.of(first,first)));
        check(!NovaAndroidCalendarRangePolicy.validDates(List.of(first.plusDays(1),first)));
        check(!NovaAndroidCalendarRangePolicy.validDates(Arrays.asList(first,null)));
        check(!NovaAndroidCalendarRangePolicy.validDates(List.of()));
        check(!NovaAndroidCalendarRangePolicy.validDates(null));
        long begin=Instant.parse("2027-03-28T00:00:00Z").toEpochMilli();
        long end=Instant.parse("2027-03-28T23:00:00Z").toEpochMilli();
        check(NovaAndroidCalendarRangePolicy.overlaps(begin,end,begin,begin));
        check(!NovaAndroidCalendarRangePolicy.overlaps(begin,end,end,end));
        check(!NovaAndroidCalendarRangePolicy.overlaps(begin,end,begin-10,begin));
        check(NovaAndroidCalendarRangePolicy.overlaps(begin,end,begin-10,begin+10));
        check(NovaAndroidCalendarRangePolicy.overlaps(begin,end,end-1,end+1));
        check(!NovaAndroidCalendarRangePolicy.overlaps(begin,end,begin+10,begin));
        check(!NovaAndroidCalendarRangePolicy.overlaps(end,begin,begin,end));
        for(var availability:NovaAndroidCalendarRangePolicy.Availability.values()) {
            for(boolean visible:new boolean[]{false,true}) for(boolean localReady:new boolean[]{false,true}) {
                var expected = visible || !localReady ? NovaAndroidCalendarRangePolicy.EmptyState.NONE :
                    availability==NovaAndroidCalendarRangePolicy.Availability.HIDDEN ? NovaAndroidCalendarRangePolicy.EmptyState.PRIVATE_ONLY :
                    availability==NovaAndroidCalendarRangePolicy.Availability.READY ? NovaAndroidCalendarRangePolicy.EmptyState.COMBINED :
                    NovaAndroidCalendarRangePolicy.EmptyState.NONE;
                check(NovaAndroidCalendarRangePolicy.emptyState(visible,localReady,availability)==expected);
            }
        }
        check(NovaAndroidCalendarRangePolicy.emptyState(false,true,null)==NovaAndroidCalendarRangePolicy.EmptyState.NONE);
    }
    public static void main(String[] args) { verify(); System.out.println(checks+" Calendar range assertions passed"); }
}
