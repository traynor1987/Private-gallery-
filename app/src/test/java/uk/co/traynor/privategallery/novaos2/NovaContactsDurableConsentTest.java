package uk.co.traynor.privategallery.novaos2;

import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import org.junit.Test;
import static uk.co.traynor.privategallery.novaos2.NovaContactsDurableConsent.Status.*;

public final class NovaContactsDurableConsentTest {
    private static final String A = "a".repeat(64), B = "b".repeat(64);
    private static void check(boolean success) { if (!success) throw new AssertionError("Contacts durable witness"); }
    private static final class Fixture implements NovaContactsDurableConsent.Keys, NovaContactsDurableConsent.Disk {
        final Map<UUID, byte[]> keys = new HashMap<>();
        NovaContactsDurableConsent.Record disk;
        boolean owner = true, refuseWrite, refuseDelete;
        NovaContactsDurableConsent open() { return new NovaContactsDurableConsent(this, this, () -> owner); }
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
        public NovaContactsDurableConsent.Record read() { return disk; }
        public boolean write(NovaContactsDurableConsent.Record record) {
            if (refuseWrite) return false;
            disk = record; return true;
        }
    }
    @Test public void savedGrantReopensOnlyForExactScopeAndRevokeRejectsOldAppFile() {
        var f = new Fixture(); var w = f.open();
        check(w.status(A) == NO_SAVED_GRANT);
        check(!w.decide(A, true, false, () -> true));
        check(!w.decide(A, true, true, () -> false));
        check(w.status(A) == NO_SAVED_GRANT);
        check(w.decide(A, true, true, () -> true));
        var old = f.disk;
        check(f.open().status(A) == ALLOW);
        check(f.open().status(B) == UNAVAILABLE);
        check(f.open().status(null) == UNAVAILABLE);
        check(f.open().decide(null, false, true, () -> true));
        var denied = f.disk;
        check(f.keys.size() == 1 && !f.keys.containsKey(old.marker()));
        check(f.open().status(A) == DENY);
        f.disk = old;
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, true, true, () -> true));
        f.disk = denied;
        check(f.open().status(A) == DENY);
        check(f.open().decide(B, true, true, () -> true));
        check(f.open().status(B) == ALLOW && f.open().status(A) == UNAVAILABLE);
        f.owner = false;
        check(f.open().status(B) == UNAVAILABLE);
        check(!f.open().decide(B, false, true, () -> true));
    }
    @Test public void corruptionMissingFileAndAmbiguousRotationFailClosed() {
        var f = new Fixture();
        check(f.open().decide(A, true, true, () -> true));
        var old = f.disk;
        f.disk = new NovaContactsDurableConsent.Record(old.marker(), old.revision(), B, true, old.proof());
        check(f.open().status(B) == UNAVAILABLE);
        f.disk = null;
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, true, true, () -> true));
        f.disk = old;
        f.refuseWrite = true;
        check(!f.open().decide(A, false, true, () -> true));
        check(f.keys.size() == 2);
        check(f.open().status(A) == UNAVAILABLE);
        f.refuseWrite = false;
        check(!f.open().decide(A, true, true, () -> true));
        var g = new Fixture();
        check(g.open().decide(A, true, true, () -> true));
        var replay = g.disk;
        g.refuseDelete = true;
        check(!g.open().decide(A, false, true, () -> true));
        check(g.keys.size() == 2 && g.open().status(A) == UNAVAILABLE);
        g.disk = replay;
        check(g.open().status(A) == UNAVAILABLE);
    }
    @Test public void firstWriteInterruptionAndRetiredReviewDoNotMintPermission() {
        var f = new Fixture();
        f.refuseWrite = true;
        check(!f.open().decide(A, true, true, () -> true));
        check(f.disk == null && f.keys.size() == 1);
        check(f.open().status(A) == UNAVAILABLE);
        check(!f.open().decide(A, true, true, () -> true));
        var g = new Fixture();
        var checks = new java.util.concurrent.atomic.AtomicInteger();
        check(!g.open().decide(A, true, true, () -> checks.incrementAndGet() < 3));
        check(g.open().status(A) != ALLOW);
        var h = new Fixture();
        check(h.open().decide(null, false, true, () -> true));
        check(h.open().status(A) == DENY);
    }
    public static void main(String[] args) {
        var t = new NovaContactsDurableConsentTest();
        t.savedGrantReopensOnlyForExactScopeAndRevokeRejectsOldAppFile();
        t.corruptionMissingFileAndAmbiguousRotationFailClosed();
        t.firstWriteInterruptionAndRetiredReviewDoNotMintPermission();
        System.out.println("3 Contacts durable witness host tests passed");
    }
}
