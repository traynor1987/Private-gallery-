package uk.co.traynor.privategallery.novaos2;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Explicit, short local aggregate windows and identity-bound publication; no stored source data. */
public final class HealthConnectReadPolicy {
    private HealthConnectReadPolicy() {}
    public static final int MAX_DAYS = 7;
    public record Window(Instant start, Instant end) {}
    public record Selection(String metric, LocalDate date, ZoneId zone) {}
    public static Window window(LocalDate date, Instant now, ZoneId zone) {
        if (date == null || now == null || zone == null) return null;
        try {
            LocalDate today = now.atZone(zone).toLocalDate();
            if (date.isAfter(today) || date.isBefore(today.minusDays(MAX_DAYS - 1))) return null;
            Instant start = date.atStartOfDay(zone).toInstant();
            Instant next = date.plusDays(1).atStartOfDay(zone).toInstant();
            Instant end = next.isBefore(now) ? next : now;
            return end.isBefore(start) ? null : new Window(start, end);
        } catch (RuntimeException invalid) { return null; }
    }
    public static boolean mayPublish(Selection expected, Selection current,
            boolean authorized, boolean permission, boolean active) {
        return authorized && permission && active && expected != null && current != null &&
            expected.metric() != null && !expected.metric().isBlank() && expected.date() != null &&
            expected.zone() != null && expected.equals(current);
    }
}
