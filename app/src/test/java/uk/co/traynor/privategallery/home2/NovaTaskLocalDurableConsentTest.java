package uk.co.traynor.privategallery.home2;

import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import org.junit.Test;
import static uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsent.Status.*;

public final class NovaTaskLocalDurableConsentTest {
    private static final String A = "a".repeat(64), B = "b".repeat(64);
    private static void check(boolean ok) { if (!ok) throw new AssertionError("Task consent witness"); }
    private static final class Fixture implements NovaTaskLocalDurableConsent.Keys, NovaTaskLocalDurableConsent.Disk {
        final Map<UUID, byte[]> keys = new HashMap<>();
        NovaTaskLocalDurableConsent.Record disk;
        boolean owner = true, refuseWrite, refuseDelete;
        NovaTaskLocalDurableConsent open() { return new NovaTaskLocalDurableConsent(this, this, () -> owner); }
        public Set<UUID> markers() { return Set.copyOf(keys.keySet()); }
        public void create(UUID marker) {
            byte[] key = new byte[32]; new SecureRandom().nextBytes(key);
            if (keys.putIfAbsent(marker, key) != null) throw new IllegalStateException();
        }
        public byte[] sign(UUID marker, byte[] message) throws Exception {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(Objects.requireNonNull(keys.get(marker)), "HmacSHA256"));
            return mac.doFinal(message);
        }
        public void delete(UUID marker) {
            if (refuseDelete) throw new IllegalStateException();
            Arrays.fill(keys.remove(marker), (byte) 0);
        }
        public NovaTaskLocalDurableConsent.Record read() { return disk; }
        public boolean write(NovaTaskLocalDurableConsent.Record record) {
            if (refuseWrite) return false; disk = record; return true;
        }
    }
    @Test public void onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke() {
        var f = new Fixture();
        check(f.open().status(A) == NO_SAVED_GRANT);
        check(!f.open().decide(A, true, true, () -> true)); // cannot skip restrictive migration
        check(!f.open().decide(A, false, false, () -> true));
        check(!f.open().decide(A, false, true, () -> false));
        check(f.open().decide(A, false, true, () -> true));
        check(f.open().status(A) == DENY);
        check(f.open().status(B) == UNAVAILABLE);
        check(!f.open().decide(B, true, true, () -> true));
        check(f.open().decide(A, true, true, () -> true));
        check(f.open().status(A) == ASK_ELIGIBLE);
        check(!f.open().decide(A, true, true, () -> true));
        var old = f.disk;
        check(f.open().decide(A, false, true, () -> true));
        var denied = f.disk;
        check(f.open().status(A) == DENY);
        f.disk = old;
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, true, true, () -> true));
        f.disk = denied;
        check(f.open().status(A) == DENY);
        f.owner = false;
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, true, true, () -> true));
    }
    @Test public void missingCorruptAndInterruptedStatesNeverReset() {
        var f = new Fixture();
        check(f.open().decide(A, false, true, () -> true));
        var old = f.disk;
        f.disk = new NovaTaskLocalDurableConsent.Record(old.marker(), old.revision(), B, false, old.proof());
        check(f.open().status(B) == UNAVAILABLE);
        check(!f.open().decide(B, true, true, () -> true));
        f.disk = null;
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, false, true, () -> true));
        f.disk = old;
        f.refuseWrite = true;
        check(!f.open().decide(A, true, true, () -> true));
        check(f.keys.size() == 2 && f.open().status(A) == UNAVAILABLE);
        var g = new Fixture();
        g.refuseWrite = true;
        check(!g.open().decide(A, false, true, () -> true));
        check(g.open().status(A) == UNAVAILABLE);
        check(!g.open().decide(A, true, true, () -> true));
        var h = new Fixture();
        check(h.open().decide(A, false, true, () -> true));
        h.refuseDelete = true;
        check(!h.open().decide(A, true, true, () -> true));
        check(h.open().status(A) == UNAVAILABLE);
    }
    @Test public void oneExactDispatchExpiresRevokesAndCannotSurviveRestart() {
        var gate = new NovaTaskExactReadGate();
        check(gate.issue("bread", 10, true, true, false) == null);
        check(gate.issue("bread", 10, true, false, true) == null);
        var t = gate.issue("bread", 10, true, true, true);
        check(t != null);
        check(!gate.claim(t, "other", 10, true, true));
        check(gate.claim(t, "bread", 11, true, true));
        check(!gate.claim(t, "bread", 12, true, true));
        check(gate.reading(t, 13, true, true));
        check(gate.finish(t, 14, true, true));
        check(!gate.reading(t, 15, true, true));
        check(gate.displayed(t, 16, true, true));
        check(!new NovaTaskExactReadGate().displayed(t, 16, true, true));
        check(!gate.displayed(t, 60_010, true, true));
        var u = gate.issue("bread", 60_020, true, true, true);
        check(gate.claim(u, "bread", 60_021, true, true));
        gate.revoke();
        check(!gate.finish(u, 60_022, true, true));
        var v = gate.issue("bread", 70_000, true, true, true);
        check(!gate.claim(v, "bread", 69_999, true, true));
        check(!gate.claim(v, "bread", 70_001, true, true));
    }
    public static void main(String[] args) {
        var t = new NovaTaskLocalDurableConsentTest();
        t.onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke();
        t.missingCorruptAndInterruptedStatesNeverReset();
        t.oneExactDispatchExpiresRevokesAndCannotSurviveRestart();
        System.out.println("3 Tasks migration/witness/exact read gate host tests passed");
    }
}
