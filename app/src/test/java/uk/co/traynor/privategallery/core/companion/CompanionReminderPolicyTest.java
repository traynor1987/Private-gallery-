package uk.co.traynor.privategallery.core.companion;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

public final class CompanionReminderPolicyTest {
    @org.junit.Test public void draftGateAndExplicitFutureTime() { verify(); }
    @org.junit.Test public void notificationReconcileDoesNotGrantPermission() {
        verifyNotifications();
    }

    private static void verifyNotifications() {
        for (boolean outstanding : new boolean[] {false, true}) {
            for (boolean permitted : new boolean[] {false, true}) {
                for (boolean allowPost : new boolean[] {false, true}) {
                    CompanionReminderPolicy.NotificationAction expected =
                        !outstanding || !permitted ? CompanionReminderPolicy.NotificationAction.CANCEL :
                            allowPost ? CompanionReminderPolicy.NotificationAction.POST :
                                CompanionReminderPolicy.NotificationAction.NONE;
                    require(CompanionReminderPolicy.notificationAction(outstanding, permitted, allowPost) == expected);
                }
            }
        }
    }

    public static void verify() {
        require(CompanionReminderPolicy.mayOpenDraft(true,true,true,true,false,false));
        for (int missing = 0; missing < 4; missing++)
            require(!CompanionReminderPolicy.mayOpenDraft(missing!=0,missing!=1,missing!=2,missing!=3,false,false));
        require(!CompanionReminderPolicy.mayOpenDraft(true,true,true,true,true,false));
        require(!CompanionReminderPolicy.mayOpenDraft(true,true,true,true,false,true));
        var london = ZoneId.of("Europe/London");
        var now = Instant.parse("2026-12-19T12:00:00Z");
        var date = LocalDate.of(2026,12,19);
        require(CompanionReminderPolicy.futureTime(date, LocalTime.of(12,1), london, now));
        require(!CompanionReminderPolicy.futureTime(date, LocalTime.of(12,0), london, now));
        require(!CompanionReminderPolicy.futureTime(date, LocalTime.of(11,59), london, now));
        require(!CompanionReminderPolicy.futureTime(null, LocalTime.NOON, london, now));
        require(!CompanionReminderPolicy.futureTime(date, null, london, now));
        require(!CompanionReminderPolicy.futureTime(date, LocalTime.NOON, null, now));
        require(!CompanionReminderPolicy.futureTime(date, LocalTime.NOON, london, null));
        // DST gap and overlap in London; demand an unambiguous local time.
        require(!CompanionReminderPolicy.futureTime(LocalDate.of(2027,3,28), LocalTime.of(1,30), london, now));
        require(!CompanionReminderPolicy.futureTime(LocalDate.of(2027,10,31), LocalTime.of(1,30), london, now));
    }
    private static void require(boolean condition) { if (!condition) throw new AssertionError("Reminder owner gate failed"); }
    public static void main(String[] args) { verify(); verifyNotifications(); }
}
