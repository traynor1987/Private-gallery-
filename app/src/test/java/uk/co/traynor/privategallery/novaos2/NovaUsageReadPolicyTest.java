package uk.co.traynor.privategallery.novaos2;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
public final class NovaUsageReadPolicyTest {
    private static void check(boolean okay) { if (!okay) throw new AssertionError("Usage review scope"); }
    @Test public void exactWeekAppScopeAndAuthority() {
        var original = new HashSet<>(Set.of("fixture.a"));
        var r = new NovaUsageReadPolicy.Request(7, original, true);
        original.add("fixture.b");
        check(NovaUsageReadPolicy.matches(r, 7, Set.of("fixture.a"), true, true));
        check(!NovaUsageReadPolicy.matches(r, 1, Set.of("fixture.a"), true, true));
        check(!NovaUsageReadPolicy.matches(r, 7, original, true, true));
        check(!NovaUsageReadPolicy.matches(r, 7, Set.of(), true, true));
        check(!NovaUsageReadPolicy.matches(r, 7, Set.of("fixture.a"), false, true));
        check(!NovaUsageReadPolicy.matches(r, 7, Set.of("fixture.a"), true, false));
        check(!NovaUsageReadPolicy.matches(null, 7, Set.of("fixture.a"), true, true));
        check(!NovaUsageReadPolicy.matches(r, 7, null, true, true));
    }
    @Test public void deniedReadDoesNotBecomeGrantedAndReplacementHasNewIdentity() {
        var a = new NovaUsageReadPolicy.Request(1, Set.of(), false);
        var b = new NovaUsageReadPolicy.Request(1, Set.of(), false);
        check(a != b && !a.equals(b));
        check(NovaUsageReadPolicy.matches(a, 1, Set.of(), false, true));
        check(!NovaUsageReadPolicy.matches(a, 1, Set.of(), true, true));
        check(!a.permission() && a.days() == 1);
        try { new NovaUsageReadPolicy.Request(30, Set.of(), true); throw new AssertionError("Invalid range accepted"); }
        catch (IllegalArgumentException expected) { }
    }
    public static void main(String[] args) {
        var t = new NovaUsageReadPolicyTest();
        t.exactWeekAppScopeAndAuthority();
        t.deniedReadDoesNotBecomeGrantedAndReplacementHasNewIdentity();
        System.out.println("2 usage review policy test groups passed");
    }
}
