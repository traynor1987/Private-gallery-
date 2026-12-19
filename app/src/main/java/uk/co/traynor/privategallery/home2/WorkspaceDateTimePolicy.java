package uk.co.traynor.privategallery.home2;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Objects;

/** Pure local-wall-clock picker arithmetic. Does not resolve a date/time to an instant. */
final class WorkspaceDateTimePolicy {
    static final LocalDate MIN_DATE = LocalDate.of(1, 1, 1);
    static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    enum DatePart { YEAR, MONTH, DAY }

    private WorkspaceDateTimePolicy() {}

    static LocalDate initialDate(String text, LocalDate today) {
        Objects.requireNonNull(today);
        try {
            LocalDate parsed = LocalDate.parse(text);
            if (inRange(parsed)) return parsed;
        } catch (DateTimeParseException ignored) {
            // An incomplete manual entry does not mutate the editor on opening a picker.
        }
        return clamp(today);
    }

    static LocalDate stepDate(LocalDate date, DatePart part, int delta) {
        if (!inRange(date)) throw new IllegalArgumentException("Date outside picker bounds");
        LocalDate stepped;
        switch (part) {
            case YEAR: stepped = date.plusYears(delta); break;
            case MONTH: stepped = date.plusMonths(delta); break;
            case DAY: stepped = date.plusDays(delta); break;
            default: throw new AssertionError(part);
        }
        return clamp(stepped);
    }

    static LocalTime initialTime(String text, LocalTime now) {
        Objects.requireNonNull(now);
        try {
            return LocalTime.parse(text);
        } catch (DateTimeParseException ignored) {
            return now.withSecond(0).withNano(0);
        }
    }

    static LocalTime stepTime(LocalTime time, int minuteDelta) {
        return time.plusMinutes(minuteDelta);
    }

    private static boolean inRange(LocalDate date) {
        return !date.isBefore(MIN_DATE) && !date.isAfter(MAX_DATE);
    }

    private static LocalDate clamp(LocalDate date) {
        if (date.isBefore(MIN_DATE)) return MIN_DATE;
        if (date.isAfter(MAX_DATE)) return MAX_DATE;
        return date;
    }
}
