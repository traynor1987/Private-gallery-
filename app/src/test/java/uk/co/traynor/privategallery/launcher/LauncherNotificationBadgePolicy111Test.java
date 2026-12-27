package uk.co.traynor.privategallery.launcher;

import static org.junit.Assert.*;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import uk.co.traynor.privategallery.launcher.LauncherNotificationBadgePolicy.Badge;
import uk.co.traynor.privategallery.launcher.LauncherNotificationBadgePolicy.Post;
import uk.co.traynor.privategallery.launcher.LauncherNotificationBadgePolicy.Source;

public class LauncherNotificationBadgePolicy111Test {
    private final Source nomi = new Source("ai.nomi.app", null);
    private final Source messenger = new Source("com.facebook.orca", null);
    private final Source main = new Source("com.whatsapp", null);
    private final Source friends = new Source("com.whatsapp", 150L);

    private Post post(Source source, String key, String group, boolean summary, int number,
                      boolean allowed, boolean guarded) {
        return new Post(source, key, group, summary, number, allowed, guarded);
    }

    @Test public void nomiWithoutReportedNumberShowsDotInsteadOfInventedUnread() {
        var badges = LauncherNotificationBadgePolicy.aggregate(List.of(post(nomi, "n1", null, false, 0, true, false)));
        assertTrue(badges.containsKey(nomi));
        assertNull(badges.get(nomi).number());
        assertFalse(badges.get(nomi).guarded());
    }

    @Test public void messengerStyleChildrenAreCountedWithoutGroupSummary() {
        var badges = LauncherNotificationBadgePolicy.aggregate(List.of(
                post(messenger, "m1", "group", false, 2, true, false),
                post(messenger, "m2", "group", false, 3, true, false),
                post(messenger, "summary", "group", true, 5, true, false)));
        assertEquals(Integer.valueOf(5), badges.get(messenger).number());
    }

    @Test public void disabledAndProtectedChildrenCannotReappearThroughSummary() {
        var badges = LauncherNotificationBadgePolicy.aggregate(List.of(
                post(messenger, "m1", "group", false, 11, false, true),
                post(messenger, "summary", "group", true, 11, true, true)));
        assertFalse(badges.containsKey(messenger));
    }

    @Test public void mainAndFriendsRemainSeparateEvenWithSameGroupAndKey() {
        var badges = LauncherNotificationBadgePolicy.aggregate(List.of(
                post(main, "m1", "group", false, 7, true, true),
                post(friends, "m1", "group", false, 2, true, true)));
        assertEquals(Integer.valueOf(7), badges.get(main).number());
        assertEquals(Integer.valueOf(2), badges.get(friends).number());
        assertTrue(badges.get(friends).guarded());
    }

    @Test public void dismissalAndReplacementUseTheCurrentSnapshotOnly() {
        Post before = post(nomi, "n1", null, false, 4, true, false);
        Post after = post(nomi, "n1", null, false, 2, true, false);
        assertEquals(Integer.valueOf(4), LauncherNotificationBadgePolicy.aggregate(List.of(before)).get(nomi).number());
        assertEquals(Integer.valueOf(2), LauncherNotificationBadgePolicy.aggregate(List.of(before, after)).get(nomi).number());
        assertFalse(LauncherNotificationBadgePolicy.aggregate(List.of()).containsKey(nomi));
        assertFalse(LauncherNotificationBadgePolicy.aggregate(List.of(post(nomi, "n1", null, false, 2, false, false))).containsKey(nomi));
    }

    @Test public void uncertainCountOrOverflowIsADot() {
        var a = LauncherNotificationBadgePolicy.aggregate(List.of(
                post(nomi, "n1", null, false, 2, true, false),
                post(nomi, "n2", null, false, 0, true, false)));
        assertNull(a.get(nomi).number());
        var b = LauncherNotificationBadgePolicy.aggregate(List.of(
                post(nomi, "n1", null, false, Integer.MAX_VALUE, true, false),
                post(nomi, "n2", null, false, 4, true, false)));
        assertNull(b.get(nomi).number());
    }

    @Test public void onlyActualSummaryCanProvideAnAppReportedCount() {
        var a = LauncherNotificationBadgePolicy.aggregate(List.of(post(messenger, "summary", "g", true, 4, true, false)));
        assertEquals(Integer.valueOf(4), a.get(messenger).number());
        var b = LauncherNotificationBadgePolicy.aggregate(List.of(post(messenger, "summary", "g", true, 0, true, false)));
        assertNull(b.get(messenger).number());
    }
}
