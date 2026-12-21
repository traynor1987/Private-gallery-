package uk.co.traynor.privategallery.launcher;

import org.junit.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class LauncherUnreadBadgePolicyTest {
    static int checks;
    private static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + " got " + actual);
    }
    @Test public void exactCombinedUnreadFailsClosedOnAbsentOrOverflow() {
        eq(0, LauncherUnreadBadgePolicy.combine(0, 0));
        eq(12, LauncherUnreadBadgePolicy.combine(5, 7));
        eq(null, LauncherUnreadBadgePolicy.combine(5, null));
        eq(null, LauncherUnreadBadgePolicy.combine(null, 7));
        eq(null, LauncherUnreadBadgePolicy.combine(-1, 7));
        eq(null, LauncherUnreadBadgePolicy.combine(Integer.MAX_VALUE, 1));
        eq(Integer.MAX_VALUE, LauncherUnreadBadgePolicy.combine(Integer.MAX_VALUE, 0));
        for (int i = 0; i < 1000; i++) eq(3*i, LauncherUnreadBadgePolicy.combine(i, 2*i));
    }
    @Test public void readersNeverRunAfterDenialOrRevocation() {
        AtomicInteger reads = new AtomicInteger();
        eq(null, LauncherUnreadBadgePolicy.readCombined(() -> false, reads::incrementAndGet, reads::incrementAndGet));
        eq(0, reads.get());
        eq(null, LauncherUnreadBadgePolicy.readCombined(() -> reads.get() == 0, reads::incrementAndGet, reads::incrementAndGet));
        eq(1, reads.get());
        reads.set(0);
        eq(null, LauncherUnreadBadgePolicy.readCombined(() -> reads.get() < 2, reads::incrementAndGet, reads::incrementAndGet));
        eq(2, reads.get());
        reads.set(0);
        eq(null, LauncherUnreadBadgePolicy.readCombined(() -> true, () -> null, reads::incrementAndGet));
        eq(0, reads.get());
        eq(null, LauncherUnreadBadgePolicy.readCombined(() -> true, () -> { throw new SecurityException(); }, reads::incrementAndGet));
        eq(0, reads.get());
        eq(25, LauncherUnreadBadgePolicy.readCombined(() -> true, () -> 12, () -> 13));
    }
    @Test public void knownMemberAggregateDoesNotDuplicateOrInferUnknown() {
        Map<String,Integer> counts = Map.of("one", 7, "two", 13, "bogus", -1);
        eq(20, LauncherUnreadBadgePolicy.forMembers(List.of("one","unknown","one","two","bogus"), counts));
        eq(0, LauncherUnreadBadgePolicy.forMembers(List.of("unknown"), counts));
        eq(0, LauncherUnreadBadgePolicy.forMembers(List.of("one","two"), Map.of("one", Integer.MAX_VALUE, "two", 1)));
    }
    public static void main(String[] args) {
        var t = new LauncherUnreadBadgePolicyTest();
        t.exactCombinedUnreadFailsClosedOnAbsentOrOverflow();
        t.readersNeverRunAfterDenialOrRevocation();
        t.knownMemberAggregateDoesNotDuplicateOrInferUnknown();
        System.out.println("PASS unread policy checks=" + checks);
    }
}
