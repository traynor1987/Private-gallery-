package uk.co.traynor.privategallery.core.companion;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/** Data-free handoff; no message text, storage access, or notification authority. */
public final class CompanionReminderPolicy {
    private CompanionReminderPolicy() {}

    public static boolean mayOpenDraft(boolean primarySpace, boolean currentAuthority, boolean snapshotReady,
            boolean explicitlyRequested, boolean alreadyOpened, boolean existingLink) {
        return primarySpace && currentAuthority && snapshotReady && explicitlyRequested && !alreadyOpened && !existingLink;
    }

    public static boolean futureTime(LocalDate date, LocalTime time, ZoneId zone, Instant now) {
        if (date == null || time == null || zone == null || now == null) return false;
        try {
            var local = LocalDateTime.of(date, time);
            var offsets = zone.getRules().getValidOffsets(local);
            return offsets.size() == 1 && local.toInstant(offsets.get(0)).isAfter(now);
        } catch (java.time.DateTimeException | ArithmeticException invalid) {
            return false;
        }
    }
}
