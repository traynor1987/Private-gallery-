package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class PhotoPrimaryDestinationGrantTest {
    private static int assertions;
    private static void check(boolean value) { if (!value) throw new AssertionError("Destination grant check " + (assertions + 1)); assertions++; }
    private static byte[] key() { var key = new byte[32]; Arrays.fill(key, (byte)17); return key; }
    private static boolean wiped(byte[] key) { return Arrays.equals(key, new byte[key.length]); }
    private static void refuses(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException | IllegalStateException expected) { assertions++; return; }
        throw new AssertionError("Unexpected authority");
    }
    @org.junit.Test public void singleClaimRevocationAndExpiry() { verify(); }
    static void verify() {
        var active = new AtomicBoolean(true); var clock = new AtomicLong(100);
        byte[] source = key();
        var grant = new PhotoPrimaryDestinationGrant(source, clock::get, active::get);
        check(wiped(source)); check(grant.unclaimed());
        byte[] copy = grant.claim(); check(Arrays.equals(copy, key())); check(grant.current());
        check(!grant.unclaimed()); refuses(grant::claim);
        active.set(false);check(!grant.current());active.set(true);check(!grant.current());refuses(grant::claim);
        Arrays.fill(copy, (byte)0); check(wiped(copy));
        grant.close();check(!grant.current());

        var timed = new PhotoPrimaryDestinationGrant(key(), clock::get, active::get);
        clock.set(300099);check(timed.current());clock.set(300100);check(!timed.current());refuses(timed::claim);
        var backwards = new PhotoPrimaryDestinationGrant(key(), clock::get, active::get);
        clock.incrementAndGet();check(backwards.current());clock.decrementAndGet();check(!backwards.current());refuses(backwards::claim);
        var closed = new PhotoPrimaryDestinationGrant(key(), clock::get, active::get);
        closed.close();check(!closed.current());refuses(closed::claim);
        active.set(false);byte[] invalid = key();refuses(()->new PhotoPrimaryDestinationGrant(invalid, clock::get, active::get));check(wiped(invalid));
        active.set(true);byte[] wrong = new byte[]{1};refuses(()->new PhotoPrimaryDestinationGrant(wrong, clock::get, active::get));check(wiped(wrong));
    }
    @org.junit.Test public void ordinaryDeviceSelectionAndGrantAreBothMandatory() { verifySelection(); }
    static void verifySelection() {
        var active = new AtomicBoolean(true);var clock = new AtomicLong(1);
        var grant = new PhotoPrimaryDestinationGrant(key(), clock::get, active::get);
        var ordinary = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"ordinary","revision");
        var sensitive = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"sensitive","revision");
        var stale = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.DEVICE,"ordinary","old");
        var primary = new PhotoReviewPolicy.Item(PhotoReviewPolicy.Source.PRIMARY,"already-primary","revision");
        var policy = new PhotoReviewPolicy(active::get,grant::current);
        check(policy.record(ordinary,0.64,0.2));check(policy.record(sensitive,0.65,0.2));check(policy.record(primary,0.1,0.2));
        check(!PhotoReviewPolicy.primaryDestinationAllowed(policy.results(),java.util.Set.of()));
        check(!PhotoReviewPolicy.primaryDestinationAllowed(policy.results(),java.util.Set.of(stale)));
        check(!PhotoReviewPolicy.primaryDestinationAllowed(policy.results(),java.util.Set.of(primary)));
        check(!PhotoReviewPolicy.primaryDestinationAllowed(policy.results(),java.util.Set.of(sensitive)));
        check(PhotoReviewPolicy.primaryDestinationAllowed(policy.results(),java.util.Set.of(ordinary)));
        policy.select(ordinary,true);policy.select(sensitive,true);
        refuses(()->policy.consume(PhotoReviewPolicy.Destination.PRIMARY));check(policy.selectedCount()==2);
        policy.select(sensitive,false);
        check(policy.consume(PhotoReviewPolicy.Destination.PRIMARY).items().equals(java.util.List.of(ordinary)));
        refuses(()->policy.consume(PhotoReviewPolicy.Destination.PRIMARY));
        policy.close();grant.close();

        // Hidden destination remains independent of this new Primary grant.
        var noGrant=new PhotoReviewPolicy(active::get,()->false);
        noGrant.record(ordinary,0.1,0.2);noGrant.select(ordinary,true);
        refuses(()->noGrant.consume(PhotoReviewPolicy.Destination.PRIMARY));
        check(noGrant.consume(PhotoReviewPolicy.Destination.HIDDEN).items().equals(java.util.List.of(ordinary)));
        noGrant.close();
    }
    public static void main(String[] args) { verify();verifySelection(); System.out.println(assertions+" primary destination grant and selection assertions passed"); }
}
