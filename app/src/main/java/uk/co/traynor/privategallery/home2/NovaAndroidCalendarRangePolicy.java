package uk.co.traynor.privategallery.home2;

import java.time.LocalDate;
import java.util.List;

/** Bounded visible dates only; never expands the provider scope or stores source rows. */
public final class NovaAndroidCalendarRangePolicy {
    private NovaAndroidCalendarRangePolicy() {}
    public static final int MAX_DAYS = 31;
    public static final int MAX_ROWS = 2048;
    public static final int MAX_PER_DAY = 32;
    public static boolean validDates(List<LocalDate> days) {
        if (days == null || days.isEmpty() || days.size() > MAX_DAYS || days.get(0) == null) return false;
        try {
            for (int i = 0; i < days.size(); i++)
                if (!days.get(0).plusDays(i).equals(days.get(i))) return false;
            return true;
        } catch (RuntimeException invalid) { return false; }
    }
    public static boolean overlaps(long begin, long end, long start, long finish) {
        return begin < end && start < end && finish >= start &&
            (finish > begin || (finish == start && start >= begin));
    }
    public enum Availability { HIDDEN, PENDING, READY, INCOMPLETE }
    public enum EmptyState { NONE, PRIVATE_ONLY, COMBINED }
    public static EmptyState emptyState(boolean anyVisible, boolean localReadReady, Availability provider) {
        if (anyVisible || !localReadReady || provider == null) return EmptyState.NONE;
        if (provider == Availability.HIDDEN) return EmptyState.PRIVATE_ONLY;
        if (provider == Availability.READY) return EmptyState.COMBINED;
        return EmptyState.NONE;
    }
}
