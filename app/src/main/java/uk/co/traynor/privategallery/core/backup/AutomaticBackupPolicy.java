package uk.co.traynor.privategallery.core.backup;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** No authority retention: a due check may execute only within a current foreground Primary session. */
public final class AutomaticBackupPolicy {
    private AutomaticBackupPolicy() {}
    public static boolean validPreferredMinute(int minute) { return minute >= 0 && minute < 1440; }
    /** Strict 24-hour HH:mm draft parser; never treats invalid input as Any time. */
    public static Integer parsePreferredMinute(String value) {
        if(value==null || !value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))return null;
        return Integer.parseInt(value.substring(0,2))*60+Integer.parseInt(value.substring(3));
    }

    /**
     * A preferred local clock is a start-after condition, never an alarm.
     * First occurrence at/after due; once reached, a missed window waits for
     * the next otherwise-eligible foreground session. Spring gaps move forward
     * by the zone transition; autumn overlaps use the earliest occurrence not
     * before the due instant (including the second occurrence if necessary).
     */
    public static boolean preferredReached(long due, long now, Integer minute, ZoneId zone) {
        if (due <= 0 || now < due) return false;
        if (minute == null) return true; // legacy any-time
        if (!validPreferredMinute(minute) || zone == null) return false;
        try {
            Instant dueInstant = Instant.ofEpochMilli(due);
            LocalDate date = dueInstant.atZone(zone).toLocalDate();
            LocalTime time = LocalTime.of(minute / 60, minute % 60);
            Instant next = null;
            for(int day=0;day<2;day++) {
                LocalDateTime local = date.plusDays(day).atTime(time);
                var offsets = zone.getRules().getValidOffsets(local);
                if(offsets.isEmpty()) {
                    Instant candidate=local.atZone(zone).toInstant();
                    if(!candidate.isBefore(dueInstant))next=candidate;
                } else {
                    for(ZoneOffset offset:offsets) {
                        Instant candidate=local.toInstant(offset);
                        if(!candidate.isBefore(dueInstant) && (next==null || candidate.isBefore(next)))next=candidate;
                    }
                }
                if(next!=null)return !Instant.ofEpochMilli(now).isBefore(next);
            }
            return false;
        } catch(RuntimeException invalid) { return false; }
    }

    public static boolean eligible(boolean primary,boolean foreground,boolean current,long due,long now,long lastAttempt,
                                   boolean chargingRequired,boolean charging,boolean wifiRequired,boolean wifi) {
        return primary&&foreground&&current&&due>0&&due<=now&&lastAttempt>=0&&
                (lastAttempt==0||(now>=lastAttempt&&now-lastAttempt>=900_000L))&&
                (!chargingRequired||charging)&&(!wifiRequired||wifi);
    }
}
