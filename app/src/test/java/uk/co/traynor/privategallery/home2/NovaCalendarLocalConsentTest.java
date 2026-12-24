package uk.co.traynor.privategallery.home2;

import org.junit.Test;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import static uk.co.traynor.privategallery.home2.NovaCalendarLocalConsent.Choice.*;

public final class NovaCalendarLocalConsentTest {
    private static void check(boolean valid) { if (!valid) throw new AssertionError("Calendar consent"); }
    private static final ZoneId ZONE = ZoneId.of("Europe/London");
    private static NovaCalendarLocalConsent.Range range(int offset) {
        LocalDate start = LocalDate.of(2027, 1, 1).plusDays(offset);
        return new NovaCalendarLocalConsent.Range(List.of(start, start.plusDays(1)), ZONE);
    }

    @Test public void restrictiveAndUnavailableDecisionsNeverRead() {
        var gate = new NovaCalendarLocalConsent();
        var r = range(0);
        check(gate.decide(ASK, r, 0, true, true, true) == null);
        check(gate.decide(DENY, r, 0, true, true, true) == null);
        check(gate.decide(ONCE, r, 0, false, true, true) == null);
        check(gate.decide(HOUR, r, 0, true, false, true) == null);
        check(gate.decide(VIEW, r, 0, true, true, false) == null);
        var t = gate.decide(VIEW, r, 0, true, true, true);
        check(t != null);
        check(gate.decide(DENY, r, 1, true, true, true) == null);
        check(!gate.current(t, r, 2, true, true));
    }

    @Test public void exactOnceCannotReissueAfterClaimAndRetiresOnDateOrZoneChange() {
        var gate = new NovaCalendarLocalConsent();
        var r = range(0);
        var t = gate.decide(ONCE, r, 0, true, true, true);
        var read = gate.begin(t, r, 1, true, true);
        check(read != null && gate.reading(read, r, 2, true, true));
        check(gate.begin(t, r, 3, true, true) == null);
        check(gate.finish(read, r, 4, true, true));
        check(!gate.finish(read, r, 5, true, true));
        check(gate.begin(t, r, 6, true, true) == null);
        check(!gate.current(t, range(1), 7, true, true));
        check(!gate.current(t, r, 8, true, true));
        t = gate.decide(ONCE, r, 9, true, true, true);
        read = gate.begin(t, r, 10, true, true);
        check(!gate.reading(read, range(2), 11, true, true));
        check(!gate.finish(read, r, 12, true, true));
        check(!gate.current(t, r, 13, true, true));
        var next = gate.decide(ONCE, r, 20, true, true, true);
        check(gate.current(next, r, 20 + NovaCalendarLocalConsent.ONCE_MILLIS - 1, true, true));
        check(!gate.current(next, r, 20 + NovaCalendarLocalConsent.ONCE_MILLIS, true, true));
    }

    @Test public void hourAndViewAllowOnlyLiveBoundedRangeAndDoNotSurviveRevocationOrRestart() {
        var gate = new NovaCalendarLocalConsent();
        var a = range(0); var b = range(2);
        var t = gate.decide(HOUR, a, 50, true, true, true);
        var old = gate.begin(t, a, 51, true, true);
        check(!gate.reading(old, b, 52, true, true));
        var read = gate.begin(t, b, 53, true, true);
        check(read != null && !gate.finish(old, a, 54, true, true));
        check(gate.finish(read, b, 55, true, true));
        check(gate.current(t, a, 50 + NovaCalendarLocalConsent.HOUR_MILLIS - 1, true, true));
        check(!gate.current(t, a, 50 + NovaCalendarLocalConsent.HOUR_MILLIS, true, true));
        t = gate.decide(VIEW, a, 0, true, true, true);
        check(!new NovaCalendarLocalConsent().current(t, a, 1, true, true));
        check(gate.current(t, b, 2, true, true));
        check(!gate.current(t, new NovaCalendarLocalConsent.Range(a.dates(), ZoneId.of("UTC")), 3, true, true));
        check(!gate.current(t, a, 4, true, true));
        t = gate.decide(VIEW, a, 5, true, true, true);
        check(!gate.current(t, a, 6, false, true));
        check(!gate.current(t, a, 7, true, true));
        t = gate.decide(VIEW, a, 8, true, true, true);
        check(!gate.current(t, a, 9, true, false));
        check(!gate.current(t, a, 10, true, true));
        t = gate.decide(VIEW, a, 20, true, true, true);
        check(!gate.current(t, a, 19, true, true));
        t = gate.decide(VIEW, a, 30, true, true, true);
        gate.revoke();
        check(!gate.current(t, a, 31, true, true));
    }

    @Test public void concurrentOnceClaimsOnlyOneProviderDispatch() throws InterruptedException {
        var gate = new NovaCalendarLocalConsent();
        var r = range(0);
        var t = gate.decide(ONCE, r, 0, true, true, true);
        var count = new AtomicInteger();
        var start = new CountDownLatch(1);
        Runnable claim = () -> {
            try { start.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
            if (gate.begin(t, r, 1, true, true) != null) count.incrementAndGet();
        };
        Thread a = new Thread(claim), b = new Thread(claim);
        a.start(); b.start(); start.countDown(); a.join(3000); b.join(3000);
        check(!a.isAlive() && !b.isAlive() && count.get() == 1);
    }

    public static void main(String[] args) throws Exception {
        var t = new NovaCalendarLocalConsentTest();
        t.restrictiveAndUnavailableDecisionsNeverRead();
        t.exactOnceCannotReissueAfterClaimAndRetiresOnDateOrZoneChange();
        t.hourAndViewAllowOnlyLiveBoundedRangeAndDoNotSurviveRevocationOrRestart();
        t.concurrentOnceClaimsOnlyOneProviderDispatch();
        System.out.println("4 Calendar local consent host tests passed");
    }
}
