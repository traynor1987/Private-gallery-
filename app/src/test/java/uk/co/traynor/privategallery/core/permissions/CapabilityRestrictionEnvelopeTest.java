package uk.co.traynor.privategallery.core.permissions;

import static uk.co.traynor.privategallery.core.permissions.CapabilityRestrictionEnvelope.*;
import static uk.co.traynor.privategallery.core.permissions.LocalCapabilityPolicy.*;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;

public final class CapabilityRestrictionEnvelopeTest {
    private static final Scope SCOPE = new Scope("appA","acctA","providerA", Capability.LOCAL_CONTACT_READ);
    private static final Binding B = new Binding(Space.PRIMARY,"profileA",SCOPE,1,1);
    private static final SecretKeySpec KEY = new SecretKeySpec(new byte[32],"AES");
    private static final SecretKeySpec OTHER = new SecretKeySpec(new byte[]{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16},"AES");
    private static void require(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void refused(Runnable action) {
        try { action.run(); throw new AssertionError(); } catch (SecurityException expected) {}
    }
    private static byte[] sealed(Restriction r) { return seal(B,KEY,r,true,()->true); }
    @org.junit.Test public void onlyRestrictiveDecisionsAndFreshOwnerReviewAreRepresentable() {
        for (Restriction r : List.of(Restriction.ASK, Restriction.DENY))
            require(open(B,KEY,sealed(r),()->true)==r);
        refused(()->seal(B,KEY,Restriction.UNAVAILABLE_DENY,true,()->true));
        refused(()->seal(B,KEY,null,true,()->true));
        refused(()->seal(B,KEY,Restriction.ASK,false,()->true));
        refused(()->seal(B,KEY,Restriction.ASK,true,()->false));
        require(Restriction.values().length==3);
    }
    @org.junit.Test public void wrongSpaceProfileApplicationAccountProviderCapabilityNeverReopens() {
        byte[] record=sealed(Restriction.ASK);
        for(Binding different:List.of(
                new Binding(Space.HIDDEN,"profileA",SCOPE,1,1),
                new Binding(Space.PRIMARY,"profileB",SCOPE,1,1),
                new Binding(Space.PRIMARY,"profileA",new Scope("appB","acctA","providerA",SCOPE.capability()),1,1),
                new Binding(Space.PRIMARY,"profileA",new Scope("appA","acctB","providerA",SCOPE.capability()),1,1),
                new Binding(Space.PRIMARY,"profileA",new Scope("appA","acctA","providerB",SCOPE.capability()),1,1),
                new Binding(Space.PRIMARY,"profileA",new Scope("appA","acctA","providerA",Capability.LOCAL_TASK_READ),1,1)))
            require(open(different,KEY,record,()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(B,OTHER,record,()->true)==Restriction.UNAVAILABLE_DENY);
    }
    @org.junit.Test public void exactGenerationAndRevisionRejectOldAskAfterDenyOrReset() {
        byte[] older=sealed(Restriction.ASK);
        var newer=new Binding(Space.PRIMARY,"profileA",SCOPE,1,2);
        byte[] denied=seal(newer,KEY,Restriction.DENY,true,()->true);
        require(open(newer,KEY,denied,()->true)==Restriction.DENY);
        require(open(newer,KEY,older,()->true)==Restriction.UNAVAILABLE_DENY);
        var reset=new Binding(Space.PRIMARY,"profileA",SCOPE,2,1);
        require(open(reset,KEY,older,()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(reset,KEY,denied,()->true)==Restriction.UNAVAILABLE_DENY);
    }
    @org.junit.Test public void missingMalformedTamperedAndUnknownRecordsFailClosed() {
        byte[] record=sealed(Restriction.ASK);
        require(open(B,KEY,null,()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(B,null,record,()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(null,KEY,record,()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(B,KEY,Arrays.copyOf(record,record.length-1),()->true)==Restriction.UNAVAILABLE_DENY);
        require(open(B,KEY,Arrays.copyOf(record,record.length+1),()->true)==Restriction.UNAVAILABLE_DENY);
        for(int i=0;i<record.length;i++) {
            byte[] changed=record.clone();changed[i]^=1;
            require(open(B,KEY,changed,()->true)==Restriction.UNAVAILABLE_DENY);
        }
    }
    @org.junit.Test public void authorityCheckedBeforeAndAfterCipherAndRead() {
        byte[] r=sealed(Restriction.ASK);
        var count = new AtomicInteger();
        refused(()->seal(B,KEY,Restriction.ASK,true,()->count.incrementAndGet()==1));
        count.set(0);
        require(open(B,KEY,r,()->count.incrementAndGet()==1)==Restriction.UNAVAILABLE_DENY);
        require(open(B,KEY,r,()->false)==Restriction.UNAVAILABLE_DENY);
        require(open(B,KEY,r,()->{throw new IllegalStateException();})==Restriction.UNAVAILABLE_DENY);
        refused(()->seal(B,KEY,Restriction.DENY,true,()->{throw new IllegalStateException();}));
    }
    @org.junit.Test public void randomizedEnvelopesAndOpaqueBindingsCarryNoDisplayIdentifiers() {
        byte[] a=sealed(Restriction.ASK), b=sealed(Restriction.ASK);
        require(a.length==30 && b.length==30 && !Arrays.equals(a,b));
        require(open(B,KEY,a,()->true)==Restriction.ASK && open(B,KEY,b,()->true)==Restriction.ASK);
        require(!B.toString().contains("profileA") && !B.toString().contains("acctA"));
        for(String id:List.of("","*", "email@example.com")){
            try { new Binding(Space.PRIMARY,id,SCOPE,1,1); throw new AssertionError(); }
            catch (IllegalArgumentException expected) {}
        }
    }
    @org.junit.Test public void nonLocalAndSensitiveScopesCannotEnterPersistentCodec() {
        for(Capability c:Capability.values()){
            if(c==Capability.LOCAL_CONTACT_READ || c==Capability.LOCAL_TASK_READ || c==Capability.LOCAL_CALENDAR_READ) continue;
            try { new Binding(Space.PRIMARY,"profile",new Scope("app","acct","provider",c),1,1);throw new AssertionError(); }
            catch(IllegalArgumentException expected){}
        }
        try{new Binding(Space.PRIMARY,"profile",SCOPE,0,1);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        try{new Binding(Space.PRIMARY,"profile",SCOPE,1,0);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        var test=new CapabilityRestrictionEnvelopeTest();
        test.onlyRestrictiveDecisionsAndFreshOwnerReviewAreRepresentable();
        test.wrongSpaceProfileApplicationAccountProviderCapabilityNeverReopens();
        test.exactGenerationAndRevisionRejectOldAskAfterDenyOrReset();
        test.missingMalformedTamperedAndUnknownRecordsFailClosed();
        test.authorityCheckedBeforeAndAfterCipherAndRead();
        test.randomizedEnvelopesAndOpaqueBindingsCarryNoDisplayIdentifiers();
        test.nonLocalAndSensitiveScopesCannotEnterPersistentCodec();
        System.out.println("7 CapabilityRestrictionEnvelope tests passed");
    }
}
