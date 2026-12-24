package uk.co.traynor.privategallery.home2;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/** Volatile, exact authenticated Calendar view policy. Never grants Android, assistant or durable access. */
public final class NovaCalendarLocalConsent {
    public enum Choice { ASK, DENY, ONCE, HOUR, VIEW, PERSISTENT }
    public static final long ONCE_MILLIS = 15 * 60_000L;
    public static final long HOUR_MILLIS = 60 * 60_000L;
    public record Range(List<LocalDate> dates, ZoneId zone) {
        public Range {
            Objects.requireNonNull(zone);
            if (!NovaAndroidCalendarRangePolicy.validDates(dates)) throw new IllegalArgumentException("Invalid Calendar range");
            dates = List.copyOf(dates);
        }
        @Override public String toString() { return "CalendarRange(redacted)"; }
    }
    public static final class Token {
        private final Choice choice;
        private final Range initialRange;
        private final long start;
        private Token(Choice choice, Range initialRange, long start) {
            this.choice = choice; this.initialRange = initialRange; this.start = start;
        }
        public Choice choice() { return choice; }
        @Override public String toString() { return "CalendarConsent(redacted)"; }
    }
    public static final class Read {
        private final Token token;
        private final Range exactRange;
        private Read(Token token, Range exactRange) { this.token = token; this.exactRange = exactRange; }
        @Override public String toString() { return "CalendarRead(redacted)"; }
    }
    private Token active;
    private Read read;
    private boolean onceClaimed;
    private long last;
    public synchronized Token decide(Choice choice, Range range, long now,
            boolean explicitOwnerChoice, boolean foregroundAndProtected, boolean androidGranted) {
        revoke();
        if (!explicitOwnerChoice || choice == null || choice == Choice.ASK || choice == Choice.DENY ||
                range == null || now < 0 || !foregroundAndProtected || !androidGranted) return null;
        active = new Token(choice, range, now);
        last = now;
        return active;
    }
    public synchronized boolean current(Token token, Range range, long now,
            boolean foregroundAndProtected, boolean androidGranted) {
        if (token == null || token != active) return false;
        long ceiling = token.choice == Choice.ONCE ? ONCE_MILLIS :
            token.choice == Choice.HOUR ? HOUR_MILLIS : Long.MAX_VALUE;
        if (range == null || !range.zone.equals(token.initialRange.zone) ||
                (token.choice == Choice.ONCE && !token.initialRange.equals(range)) ||
                now < last || now - token.start >= ceiling || !foregroundAndProtected || !androidGranted) {
            revoke();
            return false;
        }
        last = now;
        return true;
    }
    /** One exact provider claim; a one-shot is consumed before querying, even if the provider fails. */
    public synchronized Read begin(Token token, Range range, long now,
            boolean foregroundAndProtected, boolean androidGranted) {
        if (!current(token, range, now, foregroundAndProtected, androidGranted)) return null;
        if (token.choice == Choice.ONCE && onceClaimed) return null;
        if (token.choice == Choice.ONCE) onceClaimed = true;
        read = new Read(token, range);
        return read;
    }
    public synchronized boolean reading(Read candidate, Range displayedRange, long now,
            boolean foregroundAndProtected, boolean androidGranted) {
        if (candidate == null || candidate != read) return false;
        if (!candidate.exactRange.equals(displayedRange)) {
            read = null;
            if (candidate.token.choice == Choice.ONCE) revoke();
            return false;
        }
        return current(candidate.token, displayedRange, now, foregroundAndProtected, androidGranted);
    }
    /** One exact result publication after fresh real guards; old read handles cannot be reused. */
    public synchronized boolean finish(Read candidate, Range displayedRange, long now,
            boolean foregroundAndProtected, boolean androidGranted) {
        if (!reading(candidate, displayedRange, now, foregroundAndProtected, androidGranted)) return false;
        read = null;
        return true;
    }
    public synchronized void revoke() {
        active = null;
        read = null;
        onceClaimed = false;
        last = 0;
    }
}
