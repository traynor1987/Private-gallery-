package uk.co.traynor.privategallery.launcher;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public final class LauncherReminderWidgetPolicyTest {
    @Test public void everyGateIsRequired() {
        for (int mask = 0; mask < 256; mask++) {
            boolean actual = LauncherReminderWidgetPolicy.canUse(
                (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0,
                (mask & 16) != 0, (mask & 32) != 0, (mask & 64) != 0, (mask & 128) != 0);
            if (actual != (mask == 255)) throw new AssertionError("Gate combination " + mask);
        }
    }

    @Test public void revokedAndUnavailableRoutesDoNotLaunch() {
        AtomicBoolean allowed = new AtomicBoolean(true);
        AtomicInteger calls = new AtomicInteger();
        allowed.set(false);
        if (LauncherReminderWidgetPolicy.dispatch(allowed::get, calls::incrementAndGet))
            throw new AssertionError("Stale render authorization accepted");
        if (LauncherReminderWidgetPolicy.dispatch(() -> { throw new IllegalStateException(); }, calls::incrementAndGet))
            throw new AssertionError("Failed authority query accepted");
        if (LauncherReminderWidgetPolicy.dispatch(null, calls::incrementAndGet))
            throw new AssertionError("Missing gate accepted");
        if (calls.get() != 0) throw new AssertionError("Denied click launched");
    }

    @Test public void explicitAuthorizedClickDispatchesOnlyOnce() {
        AtomicInteger calls = new AtomicInteger();
        if (!LauncherReminderWidgetPolicy.dispatch(() -> true, calls::incrementAndGet) || calls.get() != 1)
            throw new AssertionError("Explicit authorized click failed");
        if (LauncherReminderWidgetPolicy.dispatch(() -> false, calls::incrementAndGet) || calls.get() != 1)
            throw new AssertionError("Denied click dispatched after revocation");
    }

    public static void main(String[] args) {
        LauncherReminderWidgetPolicyTest test = new LauncherReminderWidgetPolicyTest();
        test.everyGateIsRequired();
        test.revokedAndUnavailableRoutesDoNotLaunch();
        test.explicitAuthorizedClickDispatchesOnlyOnce();
        System.out.println("Reminder Home policy: all 256 combinations and dispatch cases passed");
    }
}
