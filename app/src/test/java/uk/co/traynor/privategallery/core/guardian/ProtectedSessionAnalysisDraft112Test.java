package uk.co.traynor.privategallery.core.guardian;

import static org.junit.Assert.*;
import static uk.co.traynor.privategallery.core.guardian.ProtectedSessionAnalysisDraft112.*;
import uk.co.traynor.privategallery.core.guardian.ProtectedSessionAnalysisDraft112.Runtime;
import java.util.Set;
import org.junit.Test;

public class ProtectedSessionAnalysisDraft112Test {
    private static final long START = 10_000L, APPROVED = START + 1_000L, NOW = APPROVED + 1_000L;
    private static String key(int n) { return String.format("%064x", n); }
    private static final Binding B = new Binding(key(1), 3, START, START + 30*60_000L,
        key(2), key(3), key(4), key(5), key(6), key(7), key(8), key(9), key(10));
    private static Grant grant(boolean separate, boolean authentic, int limit) {
        return new Grant(B, separate, authentic, APPROVED, B.sessionExpires(), limit);
    }
    private static Runtime active(Binding binding, SessionType session, int denyGate) {
        return new Runtime(binding, session, denyGate != 1, denyGate != 2, denyGate != 3,
            denyGate != 4, denyGate != 5, denyGate != 6, denyGate != 7, denyGate != 8,
            denyGate != 9, denyGate == 10, denyGate == 11, denyGate != 12, denyGate != 13);
    }
    private static final Runtime ACTIVE = active(B, SessionType.ADAPTIVE, 0);
    private static final ExistingLedger EMPTY = new ExistingLedger(Set.of(), true);
    private static Candidate candidate(int n, int exclude, long time, String conversation, Set<String> keys) {
        return new Candidate(key(n), keys, B.ownerProfile(), B.account(), conversation, time,
            exclude != 1, exclude != 2, exclude != 3, exclude != 4, exclude != 5,
            exclude == 6, exclude == 7, exclude == 8, exclude == 9, exclude == 10,
            exclude == 11, exclude == 12, exclude == 13);
    }
    private static Candidate row(int n) { return candidate(n, 0, NOW, B.conversation(), Set.of(key(n))); }
    private static ProtectedSessionAnalysisDraft112 lane(int limit) {
        return newSyntheticGrant(grant(true, true, limit));
    }

    @Test public void missingOrOrdinaryConsentCannotClaim() {
        for (Grant g : new Grant[] { null, grant(false,true,1), grant(true,false,1), grant(true,true,0),
            grant(true,true,HARD_REQUEST_LIMIT+1) }) {
            assertEquals(Outcome.DENIED, newSyntheticGrant(g).syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
        }
    }

    @Test public void exactAdaptiveSessionOnlyAndIdentityChangesDeny() {
        var l = lane(2);
        for (SessionType type : new SessionType[] {SessionType.NONE, SessionType.MANUAL, SessionType.OTHER})
            assertEquals(Outcome.DENIED,l.syntheticClaim(active(B,type,0),row(20),EMPTY,NOW));
        Binding changedBoot = new Binding(B.session(), B.boot()+1, B.sessionStarted(), B.sessionExpires(),
            B.protectionProfile(),B.ownerProfile(),B.account(),B.conversation(),B.provider(),B.selectionRevision(),
            B.connectionRevision(),B.automaticConsentRevision(),B.separateConsentRevision());
        assertEquals(Outcome.DENIED,l.syntheticClaim(active(changedBoot,SessionType.ADAPTIVE,0),row(20),EMPTY,NOW));
        Binding changedConsent = new Binding(B.session(), B.boot(), B.sessionStarted(), B.sessionExpires(),
            B.protectionProfile(),B.ownerProfile(),B.account(),B.conversation(),B.provider(),B.selectionRevision(),
            B.connectionRevision(),B.automaticConsentRevision(),key(999));
        assertEquals(Outcome.DENIED,l.syntheticClaim(active(changedConsent,SessionType.ADAPTIVE,0),row(20),EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row(20),EMPTY,B.sessionExpires()));
    }

    @Test public void everyRuntimePrivacyAndBudgetGateDeniesNewClaim() {
        var l = lane(2);
        for (int gate=1; gate<=13; gate++)
            assertEquals("gate "+gate,Outcome.DENIED,l.syntheticClaim(active(B,SessionType.ADAPTIVE,gate),row(20),EMPTY,NOW));
        assertEquals(0,l.syntheticClaimsCount());
    }

    @Test public void everyCaptureExclusionIncludingFeedbackDeniesNewClaim() {
        var l = lane(2);
        for (int flag=1; flag<=13; flag++)
            assertEquals("capture flag "+flag,Outcome.DENIED,l.syntheticClaim(ACTIVE,
                candidate(20,flag,NOW,B.conversation(),Set.of(key(20))),EMPTY,NOW));
        assertEquals(0,l.syntheticClaimsCount());
    }

    @Test public void rejectsHistoryPreConsentFutureAndStaleCapture() {
        var l = lane(2);
        for (long time : new long[] { START-1, START, APPROVED-1, APPROVED, NOW+1 })
            assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,candidate(20,0,time,B.conversation(),Set.of(key(20))),EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row(20),EMPTY,NOW+5*60_000L+1));
    }

    @Test public void rejectsWrongConversationAndIncompleteAliasSet() {
        var l = lane(2);
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,candidate(20,0,NOW,key(99),Set.of(key(20))),EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,candidate(20,0,NOW,B.conversation(),Set.of(key(21))),EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,candidate(20,0,NOW,B.conversation(),Set.of()),EMPTY,NOW));
    }

    @Test public void rejectsCrossSourceAliasesAndExistingClaimsIncludingUnconfirmed() {
        var l = lane(3);
        var nativeRow = candidate(20,0,NOW,B.conversation(),Set.of(key(20),key(21)));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,nativeRow,new ExistingLedger(Set.of(key(21)),true),NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,nativeRow,new ExistingLedger(Set.of(),false),NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,nativeRow,null,NOW));
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,nativeRow,EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row(21),EMPTY,NOW));
    }

    @Test public void ambiguousAndUnsettledRemainClaimedAndNeverRetried() {
        var l = lane(3);
        for (int i=0; i<2; i++) {
            var row = row(20+i);
            assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,row,EMPTY,NOW));
            assertEquals(Outcome.UNCONFIRMED,l.syntheticSettlement(ACTIVE,row,NOW,i==0,i!=0));
            assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row,EMPTY,NOW));
            assertEquals(Outcome.DENIED,l.syntheticSettlement(ACTIVE,row,NOW,true,true));
        }
    }

    @Test public void lockOrChangedFeedbackBeforeSettlementRetainsClaim() {
        var l = lane(2);
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
        assertEquals(Outcome.UNCONFIRMED,l.syntheticSettlement(active(B,SessionType.ADAPTIVE,6),row(20),NOW,true,true));
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,row(21),EMPTY,NOW));
        var disagreed = candidate(21,13,NOW,B.conversation(),Set.of(key(21)));
        assertEquals(Outcome.UNCONFIRMED,l.syntheticSettlement(ACTIVE,disagreed,NOW,true,true));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row(21),EMPTY,NOW));
    }

    @Test public void finalBudgetReservationCanSettleButCannotBeReused() {
        var l = lane(2);
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
        assertEquals(Outcome.SYNTHETIC_RECEIPT_RECORDED,l.syntheticSettlement(active(B,SessionType.ADAPTIVE,13),row(20),NOW,true,true));
        assertEquals(Outcome.DENIED,l.syntheticClaim(active(B,SessionType.ADAPTIVE,13),row(21),EMPTY,NOW));
        assertEquals(Outcome.DENIED,l.syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
    }

    @Test public void provisionalBoundCountsUnconfirmedAndSurvivesSyntheticRestart() {
        var l = lane(2);
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,l.syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
        var restored = l.simulateRestart(grant(true,true,2));
        assertNotNull(restored);
        assertEquals(Outcome.DENIED,restored.syntheticClaim(ACTIVE,row(20),EMPTY,NOW));
        assertEquals(Outcome.SYNTHETIC_CLAIM_RECORDED,restored.syntheticClaim(ACTIVE,row(21),EMPTY,NOW));
        assertEquals(Outcome.DENIED,restored.syntheticClaim(ACTIVE,row(22),EMPTY,NOW));
        assertNull(l.simulateRestart(grant(true,true,3)));
    }

    @Test public void identifiersAreNotExposedByDiagnostics() {
        assertFalse(B.toString().contains(key(1)));
        assertFalse(grant(true,true,2).toString().contains(key(3)));
        assertFalse(row(20).toString().contains(key(20)));
    }
}
