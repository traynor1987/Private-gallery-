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

    @org.junit.Test public void staleAndContradictoryDeliveryNeverEnableSnooze() { verifyDelivery(); }
    public static void verifyDelivery() {
        for (boolean matches : new boolean[] {false, true})
            for (boolean outstanding : new boolean[] {false, true})
                for (boolean snoozed : new boolean[] {false, true}) {
                    CompanionReminderPolicy.DeliveryState expected = !matches || (outstanding && snoozed)
                        ? CompanionReminderPolicy.DeliveryState.UNAVAILABLE : outstanding
                        ? CompanionReminderPolicy.DeliveryState.DUE : snoozed
                        ? CompanionReminderPolicy.DeliveryState.SNOOZED : CompanionReminderPolicy.DeliveryState.SCHEDULED;
                    require(CompanionReminderPolicy.deliveryState(matches, outstanding, snoozed) == expected);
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
    @org.junit.Test public void quickReminderUsesOnlyExplicitLocalDetails() { verifyQuickDraft(); }
    public static void verifyQuickDraft() {
        var zone = ZoneId.of("Europe/London");
        var now = Instant.parse("2026-12-19T12:00:00Z");
        var bread = CompanionReminderPolicy.quickDraft("Remind me to buy bread tomorrow at 12:00",zone,now).orElseThrow();
        require(bread.title().equals("buy bread"));
        require(bread.date().equals(LocalDate.of(2026,12,20)));
        require(bread.time().equals(LocalTime.NOON));
        require(!bread.toString().contains("bread"));
        var noTime = CompanionReminderPolicy.quickDraft("Remind me to buy bread tomorrow",zone,now).orElseThrow();
        require(noTime.date().equals(LocalDate.of(2026,12,20)) && noTime.time()==null);
        var noDate = CompanionReminderPolicy.quickDraft("Remind me to buy bread",zone,now).orElseThrow();
        require(noDate.title().equals("buy bread") && noDate.date()==null && noDate.time()==null);
        require(CompanionReminderPolicy.quickDraft("REMIND ME TO call Mum TODAY at 13:15.",zone,now).orElseThrow().title().equals("call Mum"));
        for (String bad : new String[] {null, "", "buy bread", "Remind me to buy bread today at 12:00",
                "Remind me to buy bread tomorrow at 24:00", "Remind me to not buy bread tomorrow",
                "Remind me to buy bread tomorrow then call Mum", "Remind me to buy bread today tomorrow",
                "Remind me to buy bread tomorrow at 12:00\n", "Remind me to --- tomorrow",
                "Remind me to buy bread\u200B tomorrow"}) {
            require(CompanionReminderPolicy.quickDraft(bad,zone,now).isEmpty());
        }
        require(CompanionReminderPolicy.quickDraft("Remind me to buy bread tomorrow at 01:30",zone,
            Instant.parse("2027-03-27T12:00:00Z")).isEmpty());
        require(CompanionReminderPolicy.quickDraft("Remind me to buy bread tomorrow at 01:30",zone,
            Instant.parse("2027-10-30T12:00:00Z")).isEmpty());
        require(CompanionReminderPolicy.quickDraft("Remind me to buy bread",null,now).isEmpty());
        require(CompanionReminderPolicy.quickDraft("Remind me to buy bread",zone,null).isEmpty());
    }
    private static void require(boolean condition) { if (!condition) throw new AssertionError("Reminder owner gate failed"); }
    public static void main(String[] args) { verify(); verifyNotifications(); verifyQuickDraft(); verifyDelivery(); System.out.println("Reminder gate, notification, delivery and quick-draft assertions passed"); }
}
