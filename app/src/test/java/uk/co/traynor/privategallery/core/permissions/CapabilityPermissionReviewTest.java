package uk.co.traynor.privategallery.core.permissions;

import static uk.co.traynor.privategallery.core.permissions.CapabilityPermissionReview.*;
import static uk.co.traynor.privategallery.core.permissions.LocalCapabilityPolicy.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;

public final class CapabilityPermissionReviewTest {
    private static final Scope SCOPE = new Scope("appA", "acctA", "providerA", Capability.LOCAL_TASK_READ);
    private static Snapshot valid(Scope s) { return new Snapshot(s,"revisionA",AndroidStatus.GRANTED,true,true,true); }
    private static class Fixture {
        final AtomicBoolean owner = new AtomicBoolean(true);
        final AtomicReference<Snapshot> scope = new AtomicReference<>(valid(SCOPE));
        final CapabilityPermissionReview review =
            new CapabilityPermissionReview(Space.PRIMARY, owner::get, scope::get, 1);
        Review open() { return review.open(SCOPE,Choice.ALLOW_THIS_TIME,60_000, 2); }
    }
    private static void require(boolean condition) { if(!condition) throw new AssertionError(); }
    @org.junit.Test public void explicitChoiceAndSingleReviewNeverCreateGrant() {
        var f = new Fixture();
        var r = f.open();
        require(r != null && r.choice()==Choice.ALLOW_THIS_TIME && r.durationMillis()==60_000);
        require(r.impact().contains("never an Android grant"));
        require(f.review.confirm(r,false,3)==Result.REFUSED);
        require(f.review.confirm(r,true,3)==Result.REFUSED);
        r=f.review.open(SCOPE,Choice.SCOPED_ALLOW,1000,4);
        require(r!=null && r.impact().contains("not permanent"));
        require(f.review.confirm(r,true,5)==Result.REVIEW_RECORDED_NO_GRANT);
        require(f.review.confirm(r,true,5)==Result.REFUSED);
        var session=new Session(Space.PRIMARY,"profile","session");
        var policy=new LocalCapabilityPolicy(session,0);
        require(policy.claim(SCOPE,6,new Proof(session,SCOPE,true,true,true,true,true))==null);
    }
    @org.junit.Test public void identityRevisionAndAllRemoteOrUnsafeCapabilitiesRefused() {
        var f = new Fixture();
        var r=f.open(); require(r!=null);
        f.scope.set(new Snapshot(SCOPE,"revisionB",AndroidStatus.GRANTED,true,true,true));
        require(f.review.confirm(r,true,3)==Result.REFUSED);
        for(Scope replaced : List.of(new Scope("otherApp","acctA","providerA",SCOPE.capability()),
                new Scope("appA","otherAcct","providerA",SCOPE.capability()),
                new Scope("appA","acctA","otherProvider",SCOPE.capability()))) {
            f.scope.set(valid(replaced));
            require(f.review.open(SCOPE,Choice.ALLOW_THIS_TIME,10,4)==null);
        }
        for(Capability c:Capability.values()){
            if(c==Capability.LOCAL_TASK_READ||c==Capability.LOCAL_CONTACT_READ||c==Capability.LOCAL_CALENDAR_READ) continue;
            var prohibited=new Scope("appA","acctA","providerA",c);
            f.scope.set(valid(prohibited));
            require(f.review.open(prohibited,Choice.ALLOW_THIS_TIME,10,4)==null);
        }
    }
    @org.junit.Test public void androidAndSecurityStatusSeparateAndRestrictiveChoicesRemainAvailable() {
        for(Snapshot blocked:List.of(new Snapshot(SCOPE,"revisionA",AndroidStatus.DENIED,true,true,true),
                new Snapshot(SCOPE,"revisionA",AndroidStatus.UNKNOWN,true,true,true),
                new Snapshot(SCOPE,"revisionA",AndroidStatus.GRANTED,false,true,true),
                new Snapshot(SCOPE,"revisionA",AndroidStatus.GRANTED,true,false,true),
                new Snapshot(SCOPE,"revisionA",AndroidStatus.GRANTED,true,true,false))) {
            var f=new Fixture();
            var r=f.open(); require(r!=null);
            f.scope.set(blocked);
            require(f.review.confirm(r,true,3)==Result.REFUSED);
            require(f.review.open(SCOPE,Choice.SCOPED_ALLOW,10,4)==null);
            var deny=f.review.open(SCOPE,Choice.DENY,0,5);
            require(deny!=null && f.review.confirm(deny,true,6)==Result.REVIEW_RECORDED_NO_GRANT);
            var ask=f.review.open(SCOPE,Choice.ASK,0,7);
            require(ask!=null && f.review.confirm(ask,true,8)==Result.REVIEW_RECORDED_NO_GRANT);
        }
    }
    @org.junit.Test public void challengeReplacementCancellationAndExpiryAreFailClosed() {
        var f=new Fixture(); var first=f.open(); require(first!=null);
        var second=f.review.open(SCOPE,Choice.ASK,0,3); require(second!=null);
        require(f.review.confirm(first,true,4)==Result.REFUSED);
        f.review.cancel();
        require(f.review.confirm(second,true,4)==Result.REFUSED);
        var expired=f.review.open(SCOPE,Choice.ASK,0,5); require(expired!=null);
        require(f.review.confirm(expired,true,60_005)==Result.REFUSED);
        require(f.review.open(SCOPE,Choice.SCOPED_ALLOW,86_400_001,60_006)==null);
    }
    @org.junit.Test public void foreignOwnerSpaceAndRetiredSessionDoNotRevive() {
        var f=new Fixture(); var r=f.open(); require(r!=null);
        var foreign=new CapabilityPermissionReview(Space.HIDDEN,()->true,()->valid(SCOPE),1);
        require(foreign.space()==Space.HIDDEN && f.review.space()==Space.PRIMARY);
        require(foreign.confirm(r,true,3)==Result.REFUSED);
        f.owner.set(false); require(f.review.confirm(r,true,3)==Result.REFUSED);
        f.owner.set(true); require(f.review.open(SCOPE,Choice.ASK,0,4)==null);
    }
    @org.junit.Test public void missingScopeAndClockRollbackAndResolverFailureRefuse() {
        var f=new Fixture(); var r=f.open(); require(r!=null);
        f.scope.set(null); require(f.review.confirm(r,true,3)==Result.REFUSED);
        require(f.review.open(SCOPE,Choice.ASK,0,4)==null);
        f.scope.set(valid(SCOPE));
        require(f.review.open(SCOPE,Choice.ASK,0,3)==null);
        require(f.review.open(SCOPE,Choice.ASK,0,5)==null);
        var broken=new CapabilityPermissionReview(Space.PRIMARY,()->true,()->{throw new IllegalStateException();},1);
        require(broken.open(SCOPE,Choice.ASK,0,2)==null);
        var high=new CapabilityPermissionReview(Space.PRIMARY,()->true,()->valid(SCOPE),Long.MAX_VALUE-1);
        require(high.open(SCOPE,Choice.ASK,0,Long.MAX_VALUE-1)==null);
    }
    @org.junit.Test public void opaqueReviewAndSnapshotAreRedacted() {
        var f=new Fixture(); var r=f.open(); require(r!=null);
        for(String value:List.of("appA","acctA","providerA","revisionA")){
            require(!r.toString().contains(value)); require(!r.snapshot().toString().contains(value));
            require(!r.impact().contains(value));
        }
    }
    public static void main(String[] args) {
        var t=new CapabilityPermissionReviewTest();
        t.explicitChoiceAndSingleReviewNeverCreateGrant();
        t.identityRevisionAndAllRemoteOrUnsafeCapabilitiesRefused();
        t.androidAndSecurityStatusSeparateAndRestrictiveChoicesRemainAvailable();
        t.challengeReplacementCancellationAndExpiryAreFailClosed();
        t.foreignOwnerSpaceAndRetiredSessionDoNotRevive();
        t.missingScopeAndClockRollbackAndResolverFailureRefuse();
        t.opaqueReviewAndSnapshotAreRedacted();
        System.out.println("7 CapabilityPermissionReview tests passed");
    }
}
