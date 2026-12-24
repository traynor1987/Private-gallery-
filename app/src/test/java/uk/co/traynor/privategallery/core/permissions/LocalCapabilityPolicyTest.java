package uk.co.traynor.privategallery.core.permissions;

import static uk.co.traynor.privategallery.core.permissions.LocalCapabilityPolicy.*;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class LocalCapabilityPolicyTest {
    private static final Session PRIMARY = new Session(Space.PRIMARY, "profileA", "sessionA");
    private static final Session HIDDEN = new Session(Space.HIDDEN, "profileA", "sessionA");
    private static final Scope BASE = new Scope("appA", "acctA", "providerA", Capability.LOCAL_CONTACT_READ);
    private static Proof proof(Session session, Scope scope) {
        return new Proof(session, scope, true, true, true, true, true);
    }
    private static LocalCapabilityPolicy broker() { return new LocalCapabilityPolicy(PRIMARY, 0); }
    private static void require(boolean b) { if (!b) throw new AssertionError(); }
    private static boolean allow(LocalCapabilityPolicy p, Choice choice, long milliseconds) {
        return p.decide(BASE, choice, 1, milliseconds, true, proof(PRIMARY, BASE));
    }
    @org.junit.Test public void defaultAskExplicitOptInAndExactIdentity() {
        var p = broker();
        require(p.claim(BASE, 0, proof(PRIMARY, BASE)) == null);
        require(!p.decide(BASE, Choice.SCOPED_ALLOW, 1, 99, false, proof(PRIMARY, BASE)));
        require(allow(p, Choice.SCOPED_ALLOW, 99));
        require(p.claim(BASE, 2, proof(HIDDEN, BASE)) == null);
        require(p.claim(BASE, 2, proof(new Session(Space.PRIMARY,"profileB","sessionA"), BASE)) == null);
        require(p.claim(BASE, 2, proof(new Session(Space.PRIMARY,"profileA","sessionB"), BASE)) == null);
        for (Scope other : List.of(new Scope("appB","acctA","providerA",BASE.capability()),
                new Scope("appA","acctB","providerA",BASE.capability()),
                new Scope("appA","acctA","providerB",BASE.capability()),
                new Scope("appA","acctA","providerA",Capability.LOCAL_TASK_READ))) {
            require(p.claim(other, 2, proof(PRIMARY, other)) == null);
            require(p.claim(BASE, 2, proof(PRIMARY, other)) == null);
        }
        var ticket = p.claim(BASE, 2, proof(PRIMARY, BASE));
        require(ticket != null && p.consumeAtBoundary(ticket, 3, proof(PRIMARY, BASE)));
    }
    @org.junit.Test public void prohibitedCapabilitiesCannotBeGranted() {
        var p = broker();
        for (Capability c : Capability.values()) {
            if (c == Capability.LOCAL_TASK_READ || c == Capability.LOCAL_CONTACT_READ ||
                    c == Capability.LOCAL_CALENDAR_READ) continue;
            var s = new Scope("appA","acctA","providerA",c);
            for (Choice choice : Choice.values())
                require(!p.decide(s, choice, 1, 20, true, proof(PRIMARY,s)));
            require(p.claim(s, 1, proof(PRIMARY,s)) == null);
        }
    }
    @org.junit.Test public void existingGatesRemainRequiredAtClaimAndConsumption() {
        for (Proof blocked : List.of(new Proof(PRIMARY,BASE,false,true,true,true,true),
                new Proof(PRIMARY,BASE,true,false,true,true,true),
                new Proof(PRIMARY,BASE,true,true,false,true,true),
                new Proof(PRIMARY,BASE,true,true,true,false,true),
                new Proof(PRIMARY,BASE,true,true,true,true,false))) {
            var p = broker();
            require(!p.decide(BASE, Choice.SCOPED_ALLOW, 1, 100, true, blocked));
            require(allow(p, Choice.SCOPED_ALLOW, 100));
            require(p.claim(BASE, 2, blocked) == null);
            require(p.claim(BASE, 2, proof(PRIMARY,BASE)) == null);
            require(p.decide(BASE,Choice.SCOPED_ALLOW,2,100,true,proof(PRIMARY,BASE)));
            var ticket = p.claim(BASE, 2, proof(PRIMARY,BASE));
            require(ticket != null && !p.consumeAtBoundary(ticket,3,blocked));
            require(p.claim(BASE, 4, proof(PRIMARY,BASE)) == null);
        }
    }
    @org.junit.Test public void onceIsSingleUseAndCancellationRetires() {
        var p = broker();
        require(allow(p,Choice.ALLOW_THIS_TIME,100));
        var a = p.claim(BASE,2,proof(PRIMARY,BASE));
        require(a != null && p.claim(BASE,2,proof(PRIMARY,BASE)) == null);
        require(p.consumeAtBoundary(a,3,proof(PRIMARY,BASE)));
        require(!p.consumeAtBoundary(a,3,proof(PRIMARY,BASE)));
        require(p.claim(BASE,4,proof(PRIMARY,BASE)) == null);
        require(p.decide(BASE,Choice.ALLOW_THIS_TIME,4,100,true,proof(PRIMARY,BASE)));
        var b = p.claim(BASE,5,proof(PRIMARY,BASE)); require(b != null);
        p.cancel(b);
        require(p.claim(BASE,6,proof(PRIMARY,BASE)) == null);
        require(!p.consumeAtBoundary(b,6,proof(PRIMARY,BASE)));
    }
    @org.junit.Test public void scopedAllowsDistinctSequentialTicketsButCannotReuse() {
        var p = broker(); require(allow(p,Choice.SCOPED_ALLOW,100));
        var a = p.claim(BASE,2,proof(PRIMARY,BASE)); require(a != null);
        require(p.consumeAtBoundary(a,3,proof(PRIMARY,BASE)));
        var b = p.claim(BASE,4,proof(PRIMARY,BASE)); require(b != null);
        require(!p.consumeAtBoundary(a,4,proof(PRIMARY,BASE)));
        require(p.consumeAtBoundary(b,4,proof(PRIMARY,BASE)));
    }
    @org.junit.Test public void expiryOverflowRollbackAndRestartFailClosed() {
        var p = broker();
        require(!allow(p,Choice.ALLOW_THIS_TIME,900001L));
        require(!allow(p,Choice.SCOPED_ALLOW,86400001L));
        require(!allow(p,Choice.SCOPED_ALLOW,0));
        require(allow(p,Choice.ALLOW_THIS_TIME,5));
        var a = p.claim(BASE,5,proof(PRIMARY,BASE));
        require(a != null && !p.consumeAtBoundary(a,6,proof(PRIMARY,BASE)));
        require(broker().claim(BASE,7,proof(PRIMARY,BASE)) == null);
        require(p.decide(BASE,Choice.SCOPED_ALLOW,7,99,true,proof(PRIMARY,BASE)));
        require(p.claim(BASE,6,proof(PRIMARY,BASE)) == null);
        require(p.claim(BASE,8,proof(PRIMARY,BASE)) == null);
        var high = new LocalCapabilityPolicy(PRIMARY,Long.MAX_VALUE-1);
        require(!high.decide(BASE,Choice.ALLOW_THIS_TIME,Long.MAX_VALUE-1,2,true,proof(PRIMARY,BASE)));
        var once = broker(); require(allow(once,Choice.ALLOW_THIS_TIME,60000));
        var queued = once.claim(BASE,2,proof(PRIMARY,BASE));
        require(queued != null && !once.consumeAtBoundary(queued,30002,proof(PRIMARY,BASE)));
        require(once.claim(BASE,30003,proof(PRIMARY,BASE)) == null);
    }
    @org.junit.Test public void revokeResetDenyAndNewDecisionInvalidateQueuedTickets() {
        var p = broker(); require(allow(p,Choice.SCOPED_ALLOW,100));
        var a = p.claim(BASE,2,proof(PRIMARY,BASE)); require(a != null);
        require(!p.revoke(BASE,HIDDEN,true));
        require(p.revoke(BASE,PRIMARY,true));
        require(!p.consumeAtBoundary(a,3,proof(PRIMARY,BASE)));
        require(p.decide(BASE,Choice.DENY,4,0,true,new Proof(PRIMARY,BASE,true,false,false,false,false)));
        require(p.claim(BASE,5,proof(PRIMARY,BASE)) == null);
        require(p.decide(BASE,Choice.ASK,6,0,true,proof(PRIMARY,BASE)));
        require(p.claim(BASE,7,proof(PRIMARY,BASE)) == null);
        require(p.decide(BASE,Choice.SCOPED_ALLOW,8,100,true,proof(PRIMARY,BASE)));
        var b = p.claim(BASE,9,proof(PRIMARY,BASE)); require(b != null);
        require(p.decide(BASE,Choice.SCOPED_ALLOW,10,100,true,proof(PRIMARY,BASE)));
        require(!p.consumeAtBoundary(b,11,proof(PRIMARY,BASE)));
    }
    @org.junit.Test public void lockOrIdentitySwitchDestroysRulesAndSpaceHistory() {
        var p = broker(); require(allow(p,Choice.SCOPED_ALLOW,100));
        var a = p.claim(BASE,2,proof(PRIMARY,BASE)); require(a != null);
        require(!p.audit(PRIMARY,true).isEmpty());
        require(p.audit(HIDDEN,true).isEmpty() && p.audit(PRIMARY,false).isEmpty());
        p.invalidateSession();
        require(!p.consumeAtBoundary(a,3,proof(PRIMARY,BASE)));
        require(p.audit(PRIMARY,true).isEmpty());
        require(!p.decide(BASE,Choice.SCOPED_ALLOW,4,100,true,proof(PRIMARY,BASE)));
        var hidden = new LocalCapabilityPolicy(HIDDEN,4);
        require(hidden.claim(BASE,5,proof(HIDDEN,BASE)) == null);
    }
    @org.junit.Test public void auditIsBoundedAndRedacted() {
        var p = broker();
        for(int i=1;i<=100;i++) require(p.decide(BASE,Choice.ASK,i,0,true,proof(PRIMARY,BASE)));
        var audit = p.audit(PRIMARY,true); require(audit.size()==64);
        require(audit.stream().allMatch(e -> e.event()==Event.ASK && e.capability()==BASE.capability()));
        for(String identifier : List.of("acctA","providerA","sessionA","appA","profileA")) {
            require(!audit.toString().contains(identifier));
            require(!BASE.toString().contains(identifier) && !PRIMARY.toString().contains(identifier)
                    && !proof(PRIMARY,BASE).toString().contains(identifier));
        }
        try { audit.clear(); throw new AssertionError(); } catch (UnsupportedOperationException expected) {}
    }
    @org.junit.Test public void concurrentClaimsAndRevocationHaveOneLogicalWinner() throws Exception {
        var p = broker(); require(allow(p,Choice.ALLOW_THIS_TIME,100));
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger claimed = new AtomicInteger();
        Runnable claimant = () -> {
            try { start.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
            if (p.claim(BASE,2,proof(PRIMARY,BASE)) != null) claimed.incrementAndGet();
        };
        Thread a = new Thread(claimant), b = new Thread(claimant);
        a.start(); b.start(); start.countDown(); a.join(); b.join(); require(claimed.get()==1);
        require(p.revoke(BASE,PRIMARY,true));
        require(p.claim(BASE,3,proof(PRIMARY,BASE)) == null);
    }
    @org.junit.Test public void ambiguousIdentityAndRuleCapacityFailClosed() {
        for(String id : new String[]{"", "*", "name@example.com", null}) {
            try { new Scope("app",id,"provider",Capability.LOCAL_TASK_READ); throw new AssertionError(); }
            catch (IllegalArgumentException expected) {}
        }
        var p = broker();
        for(int i=0;i<128;i++){
            var s = new Scope("app","account"+i,"provider",Capability.LOCAL_TASK_READ);
            require(p.decide(s,Choice.DENY,1,0,true,proof(PRIMARY,s)));
        }
        require(!allow(p,Choice.SCOPED_ALLOW,100));
        require(p.claim(BASE,2,proof(PRIMARY,BASE))==null);
    }
    public static void main(String[] args) throws Exception {
        var suite = new LocalCapabilityPolicyTest();
        suite.defaultAskExplicitOptInAndExactIdentity();
        suite.prohibitedCapabilitiesCannotBeGranted();
        suite.existingGatesRemainRequiredAtClaimAndConsumption();
        suite.onceIsSingleUseAndCancellationRetires();
        suite.scopedAllowsDistinctSequentialTicketsButCannotReuse();
        suite.expiryOverflowRollbackAndRestartFailClosed();
        suite.revokeResetDenyAndNewDecisionInvalidateQueuedTickets();
        suite.lockOrIdentitySwitchDestroysRulesAndSpaceHistory();
        suite.auditIsBoundedAndRedacted();
        suite.concurrentClaimsAndRevocationHaveOneLogicalWinner();
        suite.ambiguousIdentityAndRuleCapacityFailClosed();
        System.out.println("11 LocalCapabilityPolicy tests passed");
    }
}
