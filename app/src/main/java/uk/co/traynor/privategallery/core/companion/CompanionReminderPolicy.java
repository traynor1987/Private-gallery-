package uk.co.traynor.privategallery.core.companion;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.regex.Pattern;

/** Data-free handoff; no message text, storage access, or notification authority. */
public final class CompanionReminderPolicy {
    private CompanionReminderPolicy() {}

    public static boolean mayOpenDraft(boolean primarySpace, boolean currentAuthority, boolean snapshotReady,
            boolean explicitlyRequested, boolean alreadyOpened, boolean existingLink) {
        return primarySpace && currentAuthority && snapshotReady && explicitlyRequested && !alreadyOpened && !existingLink;
    }

    /** Reconcile one generic persistent notification; a non-notifying dispatch must never post. */
    public enum NotificationAction { NONE, CANCEL, POST }

    public static NotificationAction notificationAction(boolean outstanding, boolean permitted, boolean allowPost) {
        if (!outstanding || !permitted) return NotificationAction.CANCEL;
        return allowPost ? NotificationAction.POST : NotificationAction.NONE;
    }

    /** Display state only: a missing, changed or inconsistent index row never grants Snooze. */
    public enum DeliveryState { SCHEDULED, DUE, SNOOZED, UNAVAILABLE }
    public static DeliveryState deliveryState(boolean entryMatches, boolean outstanding, boolean snoozed) {
        if (!entryMatches || (outstanding && snoozed)) return DeliveryState.UNAVAILABLE;
        if (outstanding) return DeliveryState.DUE;
        if (snoozed) return DeliveryState.SNOOZED;
        return DeliveryState.SCHEDULED;
    }

    /** Typed only in authenticated Primary Tasks. Do not log or transfer this ephemeral draft. */
    public static final class QuickDraft {
        private final String title;
        private final LocalDate date;
        private final LocalTime time;
        private QuickDraft(String title, LocalDate date, LocalTime time) {
            this.title = title; this.date = date; this.time = time;
        }
        public String title() { return title; }
        public LocalDate date() { return date; }
        public LocalTime time() { return time; }
    }

    private static final String TITLE = "([\\p{L}\\p{M}\\p{N} ’'\\-]{1,120}?)";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern EXPLICIT_DATED = Pattern.compile(
        "^remind me to " + TITLE + " (today|tomorrow)(?: at ((?:[01][0-9]|2[0-3]):[0-5][0-9]))?[.!?]?$", FLAGS);
    private static final Pattern TITLE_ONLY = Pattern.compile("^remind me to " + TITLE + "[.!?]?$", FLAGS);
    private static final Pattern AMBIGUOUS = Pattern.compile(
        "\\b(?:and then|or else|then|unless|don't|do not|never|not|today|tomorrow|at [0-9]+)\\b", FLAGS);

    /** No implicit time, due date, storage write, provider request or authority is granted. */
    public static Optional<QuickDraft> quickDraft(String raw, ZoneId zone, Instant now) {
        if (raw == null || zone == null || now == null || raw.length() > 200 ||
                raw.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT))
            return Optional.empty();
        String text = raw.trim();
        var dated = EXPLICIT_DATED.matcher(text);
        String title;
        LocalDate date = null;
        LocalTime time = null;
        try {
            if (dated.matches()) {
                title = dated.group(1).strip();
                date = now.atZone(zone).toLocalDate();
                if (dated.group(2).equalsIgnoreCase("tomorrow")) date = date.plusDays(1);
                if (dated.group(3) != null) {
                    time = LocalTime.parse(dated.group(3));
                    if (!futureTime(date,time,zone,now)) return Optional.empty();
                }
            } else {
                var plain = TITLE_ONLY.matcher(text);
                if (!plain.matches()) return Optional.empty();
                title = plain.group(1).strip();
            }
            // Refuse contradictory temporal language, negation and empty titles.
            if (AMBIGUOUS.matcher(title).find() || title.codePoints().noneMatch(Character::isLetterOrDigit))
                return Optional.empty();
            return Optional.of(new QuickDraft(title,date,time));
        } catch (java.time.DateTimeException | ArithmeticException invalid) {
            return Optional.empty();
        }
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
