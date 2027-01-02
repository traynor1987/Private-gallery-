package uk.co.traynor.privategallery.core.companion;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class CompanionPendingReceiptPolicyTest {
    private static String id(int n) { return String.format("%064x", n); }

    @Test public void exactAdmittedIdsOnlyAndNoCrossEpochReplay() {
        assertEquals(List.of(id(1), id(2)), CompanionPendingReceiptPolicy.add("epoch-a", "epoch-a",
            List.of(id(1)), List.of(id(1), id(2), "invalid")));
        assertEquals(List.of(id(3)), CompanionPendingReceiptPolicy.add("epoch-b", "epoch-a",
            List.of(id(1), id(2)), List.of(id(3))));
        assertEquals(List.of(), CompanionPendingReceiptPolicy.project("epoch-a", "epoch-b",
            List.of(id(1)), List.of(id(1))));
    }

    @Test public void eligibilityIntersectionAndAcknowledgement() {
        List<String> projected = CompanionPendingReceiptPolicy.project("epoch-a", "epoch-a",
            List.of(id(1), id(2), id(3)), List.of(id(2), id(3), id(4)));
        assertEquals(List.of(id(2), id(3)), projected);
        assertEquals(List.of(id(3)), CompanionPendingReceiptPolicy.acknowledge(projected, id(2)));
        assertEquals(List.of(id(3)), CompanionPendingReceiptPolicy.acknowledge(List.of(id(3)), id(2)));
    }

    @Test public void fullQueueKeepsUnacknowledgedReceiptsRatherThanEvicting() {
        List<String> prior = java.util.stream.IntStream.range(0, CompanionPendingReceiptPolicy.MAX_PENDING)
            .mapToObj(CompanionPendingReceiptPolicyTest::id).toList();
        assertEquals(prior, CompanionPendingReceiptPolicy.add("same", "same", prior, List.of(id(500))));
    }

    @Test public void restoreCannotReplaceActionableCandidateOrRefreshSameLease() {
        CompanionIncomingSignalPolicy slot = new CompanionIncomingSignalPolicy();
        CompanionIncomingSignalPolicy.Lease lease = slot.open(true);
        CompanionIncomingSignalPolicy.Capture receipt = slot.capture(lease, 100L, true);
        assertTrue(slot.offer(receipt,id(1),100L,true,true,true));
        CompanionIncomingSignalPolicy.Candidate first = slot.candidate(lease, 101L,true);
        assertTrue(slot.presented(lease,first,101L,true));
        slot.restorePending(lease,List.of(id(1),id(2)), 102L,true);
        assertSame(first,slot.displayed(lease,103L,true));
        assertEquals(2,slot.candidates(lease,103L,true).size());
        assertFalse(slot.restorePending(lease,List.of(id(1)),104L,true));
        assertTrue(slot.candidates(lease, 30_104L, true).isEmpty());
        assertTrue(slot.restorePending(lease,List.of(id(3)),30_105L,true));
        var restored = slot.candidate(lease,30_106L,true);
        assertTrue(restored != null);
        assertTrue(slot.presented(lease,restored,30_106L,true));
        assertTrue(slot.consume(lease,restored,30_107L,true,true));
        assertFalse(slot.restorePending(lease,List.of(id(3)),30_108L,true));
        var renewed = slot.open(true);
        assertTrue(slot.restorePending(renewed,List.of(id(3)),30_109L,true));
        assertTrue(slot.candidate(renewed,30_110L,true) != null);
    }
    @Test public void transitionCannotReplayPresentedReceiptInSameLease() {
        CompanionIncomingSignalPolicy slot = new CompanionIncomingSignalPolicy();
        var lease = slot.open(true);
        assertTrue(slot.restorePending(lease,List.of(id(1),id(2)),100L,true));
        var shown = slot.candidate(lease,101L,true);
        assertTrue(slot.presented(lease,shown,101L,true));
        assertTrue(slot.retainUnpresented(lease,102L,true));
        assertFalse(slot.restorePending(lease,List.of(id(1),id(2)),103L,true));
        assertEquals(id(2),slot.candidate(lease,104L,true).sourceId());
        var renewed = slot.open(true);
        assertTrue(slot.restorePending(renewed,List.of(id(1)),105L,true));
        assertEquals(id(1),slot.candidate(renewed,106L,true).sourceId());
    }

    @Test public void lockedReceiptOnlyRestoresInNewAuthorisedLease() {
        CompanionIncomingSignalPolicy slot = new CompanionIncomingSignalPolicy();
        var earlier = slot.open(true);
        slot.revoke(); // Device screen-off independently invalidates every display lease.
        assertTrue(CompanionPendingReceiptPolicy.captureAllowed(true,true,true));
        assertTrue(slot.open(false) == null);
        var pending = CompanionPendingReceiptPolicy.add("grant", "grant", List.of(), List.of(id(1),id(1)));
        assertEquals(List.of(id(1)), pending);
        assertTrue(slot.candidates(earlier,100L,false).isEmpty());
        var reopened = slot.open(true);
        assertTrue(slot.restorePending(reopened,
            CompanionPendingReceiptPolicy.project("grant","grant",pending,List.of(id(1),id(2))),101L,true));
        assertEquals(1,slot.candidates(reopened,102L,true).size());
        assertEquals(id(1),slot.candidate(reopened,102L,true).sourceId());
        assertFalse(slot.restorePending(reopened,pending,103L,true));
        assertEquals(List.of(),CompanionPendingReceiptPolicy.project("revoked","grant",pending,List.of(id(1))));
    }

    @Test public void retentionDeniedBeforeCredentialUnlockOrWithUnavailableOrRestrictedState() {
        assertFalse(CompanionPendingReceiptPolicy.captureAllowed(false,true,true));
        assertFalse(CompanionPendingReceiptPolicy.captureAllowed(true,false,true));
        assertFalse(CompanionPendingReceiptPolicy.captureAllowed(true,true,false));
        assertFalse(CompanionPendingReceiptPolicy.captureAllowed(false,false,false));
    }
}
