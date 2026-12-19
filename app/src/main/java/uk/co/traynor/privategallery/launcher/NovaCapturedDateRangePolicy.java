package uk.co.traynor.privategallery.launcher;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Local-date boundaries; never converts the owner's calendar date through UTC. */
public final class NovaCapturedDateRangePolicy {
    private static final DateTimeFormatter UK = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.UK);
    private NovaCapturedDateRangePolicy() {}

    public static boolean selectable(LocalDate date, LocalDate today) {
        return date != null && today != null && date.getYear() >= 1 && !date.isAfter(today);
    }

    public static boolean valid(LocalDate from, LocalDate to, LocalDate today) {
        return selectable(from, today) && selectable(to, today) && !from.isAfter(to);
    }

    public static String label(LocalDate date) {
        return date == null ? "Not chosen" : UK.format(date);
    }
}
