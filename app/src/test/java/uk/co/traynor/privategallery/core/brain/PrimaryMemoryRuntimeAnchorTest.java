package uk.co.traynor.privategallery.core.brain;
import org.junit.Test;
import java.util.UUID;

public final class PrimaryMemoryRuntimeAnchorTest {
    private static int checks;
    private static final UUID CONSENT = new UUID(1, 2), OTHER = new UUID(1, 3);
    private static final byte[] ONE = {1, 2}, TWO = {1, 3};
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    @Test public void observedSnapshotRejectsReplayDeletionAndSubstitution() {
        var anchor = new PrimaryMemoryRuntimeAnchor(2);
        check(anchor.canInitialize("a"), "fresh scope");
        check(anchor.observe("a", 1, CONSENT, true, ONE), "observe first");
        check(!anchor.canInitialize("a"), "deletion cannot reinitialize");
        check(anchor.observe("a", 1, CONSENT, true, ONE.clone()), "exact repeated observation");
        check(!anchor.observe("a", 1, CONSENT, true, TWO), "same-revision replacement");
        check(!anchor.observe("a", 1, OTHER, true, ONE), "same-revision consent change");
        check(!anchor.observe("a", 1, CONSENT, false, ONE), "same-revision enabled change");
        check(!anchor.observe("a", 2, CONSENT, true, TWO), "unexpected externally advanced revision");
        check(anchor.reserve("a", 1, 2, CONSENT, true, TWO), "reserve next write");
        check(!anchor.observe("a", 1, CONSENT, true, ONE), "old ciphertext replay");
        check(anchor.observe("a", 2, CONSENT, true, TWO), "committed next snapshot");
        check(!anchor.reserve("a", 1, 2, CONSENT, true, ONE), "stale reservation");
        check(!anchor.reserve("a", 2, 4, CONSENT, true, ONE), "revision gap");
        check(!anchor.reserve("a", 2, 3, OTHER, true, ONE), "consent must remain identical");
    }
    @Test public void uncertainCommitAndRevocationRemainFailClosed() {
        var anchor = new PrimaryMemoryRuntimeAnchor(2);
        check(anchor.reserve("a", 0, 1, CONSENT, true, ONE), "init write reserved");
        check(!anchor.canInitialize("a"), "cannot retry uncertain init");
        check(anchor.observe("a", 1, CONSENT, true, ONE), "initial commit observed");
        check(anchor.reserve("a", 1, 2, CONSENT, false, ONE), "revocation reserved");
        check(!anchor.observe("a", 1, CONSENT, true, ONE), "old opt-in refused");
        check(!anchor.observe("a", 2, CONSENT, true, ONE), "revocation cannot re-enable");
        check(anchor.observe("a", 2, CONSENT, false, ONE), "retired snapshot matches");
        check(!anchor.reserve("a", 2, 3, CONSENT, true, ONE), "revoked scope cannot advance");
    }
    @Test public void boundedScopesNeverEvictObservedWatermarks() {
        var anchor = new PrimaryMemoryRuntimeAnchor(2);
        check(!anchor.observe("", 1, CONSENT, true, ONE), "empty scope");
        check(!anchor.observe("a", 0, CONSENT, true, ONE), "zero revision");
        check(anchor.observe("a", 1, CONSENT, true, ONE), "scope a");
        check(anchor.observe("b", 3, OTHER, true, TWO), "scope b independent");
        check(!anchor.canInitialize("c"), "scope capacity");
        check(!anchor.observe("c", 1, CONSENT, true, ONE), "no eviction by observation");
        check(!anchor.reserve("c", 0, 1, CONSENT, true, ONE), "no eviction by reservation");
        check(anchor.observe("a", 1, CONSENT, true, ONE), "scope a preserved");
        check(anchor.observe("b", 3, OTHER, true, TWO), "scope b preserved");
    }
    @Test public void malformedObservedStorageCannotBeDeletedAndReinitialized() {
        var anchor = new PrimaryMemoryRuntimeAnchor(2);
        anchor.markPresent("a");
        check(!anchor.canInitialize("a"), "observed malformed namespace cannot reinitialize");
        check(!anchor.reserve("a", 0, 1, CONSENT, true, ONE), "malformed namespace cannot reserve");
        check(!anchor.observe("a", 1, CONSENT, true, ONE), "malformed first observation quarantines scope");
        check(anchor.observe("b", 4, CONSENT, false, TWO), "first observed record can be revoked");
        anchor.markPresent("b");
        check(!anchor.canInitialize("b"), "observed revocation cannot reinitialize");
        check(!anchor.observe("b", 4, CONSENT, true, TWO), "same-revision re-enable denied");
        check(anchor.observe("b", 4, CONSENT, false, TWO), "presence does not overwrite valid watermark");
    }
    public static void main(String[] args) {
        var test = new PrimaryMemoryRuntimeAnchorTest();
        test.observedSnapshotRejectsReplayDeletionAndSubstitution();
        test.uncertainCommitAndRevocationRemainFailClosed();
        test.boundedScopesNeverEvictObservedWatermarks();
        test.malformedObservedStorageCannotBeDeletedAndReinitialized();
        System.out.println("Primary memory runtime anchor: " + checks + " checks passed in 4 methods");
    }
}
