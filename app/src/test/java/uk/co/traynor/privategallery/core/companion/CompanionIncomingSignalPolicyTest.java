package uk.co.traynor.privategallery.core.companion;

public final class CompanionIncomingSignalPolicyTest {
    @org.junit.Test public void defaultDeniedAndNoReplayOutsideExactVisibleLease() {
        var s = new CompanionIncomingSignalPolicy();
        require(s.capture(1,true)==null);
        require(s.open(false)==null);
        require(s.capture(2,true)==null);
        var first=s.open(true);
        require(s.capture(3,false)==null);
        var receipt=s.capture(4,true);
        require(receipt!=null);
        s.close(first);
        var next=s.open(true);
        require(!s.offer(receipt,"synthetic",5,true,true,true));
        require(s.candidate(next,6,true)==null);
    }
    @org.junit.Test public void onlyNewDurableEligibleSourceAndOneGenericMarker() {
        var s=new CompanionIncomingSignalPolicy();
        var lease=s.open(true);
        var capture=s.capture(100,true);
        require(!s.offer(capture,"synthetic",101,true,false,true));
        require(!s.offer(capture,"synthetic",101,true,true,false));
        require(!s.offer(capture,"synthetic",101,false,true,true));
        require(s.offer(capture,"synthetic",101,true,true,true));
        var marker=s.candidate(lease,102,true);
        require(marker!=null);
        require(!marker.toString().contains("synthetic"));
        require(!s.offer(s.capture(103,true),"second",104,true,true,true));
        require(s.candidate(lease,104,true)==marker);
        require(s.consume(lease,marker,105,true,true));
        require(!s.consume(lease,marker,106,true,true));
        require(s.candidate(lease,106,true)==null);
        require(!s.offer(capture,"synthetic",107,true,true,true));
    }
    @org.junit.Test public void expirySourceRevocationAndProtectionRetireMarker() {
        var s=new CompanionIncomingSignalPolicy();
        var lease=s.open(true);
        var capture=s.capture(1,true);
        require(!s.offer(capture,"old",1+CompanionIncomingSignalPolicy.TTL_MS,true,true,true));
        require(s.offer(s.capture(100,true),"first",101,true,true,true));
        var first=s.candidate(lease,102,true);
        require(!s.verify(lease,first,103,true,false));
        require(s.candidate(lease,104,true)==null);
        require(s.offer(s.capture(105,true),"second",106,true,true,true));
        var second=s.candidate(lease,107,true);
        require(!s.consume(lease,second,108,false,true));
        require(!s.current(lease));
        var next=s.open(true);
        require(s.candidate(next,109,true)==null);
        require(s.offer(s.capture(200,true),"third",201,true,true,true));
        var third=s.candidate(next,202,true);
        s.revoke();
        require(!s.verify(next,third,203,true,true));
    }
    @org.junit.Test public void statusMustBeConfirmedBeforeConcernOrPreview() {
        var a=CompanionIncomingAnalysis.class;
        for(var status:a.getEnumConstants()) {
            require(status.warning == ((status == CompanionIncomingAnalysis.CAUTION || status == CompanionIncomingAnalysis.HARMFUL)));
        }
        require(!CompanionIncomingAnalysis.PENDING.reviewable);
        require(!CompanionIncomingAnalysis.LOWER.warning);
        require(!CompanionIncomingAnalysis.INSUFFICIENT.warning);
        require(CompanionIncomingAnalysis.unsaved(true,true,true,false,false)==CompanionIncomingAnalysis.PENDING);
        require(CompanionIncomingAnalysis.unsaved(false,true,false,false,false)==CompanionIncomingAnalysis.EXCLUDED);
        require(CompanionIncomingAnalysis.unsaved(true,false,true,false,false)==CompanionIncomingAnalysis.UNAVAILABLE);
        require(CompanionIncomingAnalysis.unsaved(true,true,false,true,false)==CompanionIncomingAnalysis.UNAVAILABLE);
        require(CompanionIncomingAnalysis.unsaved(false,true,false,true,true)==CompanionIncomingAnalysis.UNAVAILABLE);
        require(CompanionIncomingAnalysis.unsaved(true,true,true,true,true)==CompanionIncomingAnalysis.UNAVAILABLE);
    }
    @org.junit.Test public void outageIsExactAndCannotReviveAnOldMarker() {
        var s=new CompanionIncomingSignalPolicy();
        var lease=s.open(true);
        require(s.offer(s.capture(10,true),"first",11,true,true,true));
        var marker=s.candidate(lease,12,true);
        s.markUnavailable("other",13);
        require(!s.unavailable(lease,marker,14,true));
        s.markUnavailable("first",15);
        require(s.unavailable(lease,marker,16,true));
        s.close(lease);
        var next=s.open(true);
        require(s.offer(s.capture(17,true),"second",18,true,true,true));
        var newer=s.candidate(next,19,true);
        s.markUnavailable("first",20);
        require(!s.unavailable(next,newer,21,true));
        s.markUnavailable("second",17+CompanionIncomingSignalPolicy.TTL_MS);
        require(!s.unavailable(next,newer,17+CompanionIncomingSignalPolicy.TTL_MS,true));
    }
    @org.junit.Test public void expiredCardCannotActOnUncheckedReplacementInSameLease() {
        var s=new CompanionIncomingSignalPolicy();
        var lease=s.open(true);
        require(s.offer(s.capture(1,true),"first",2,true,true,true));
        var first=s.candidate(lease,3,true);
        require(s.displayed(lease,3,true)==null);
        require(s.presented(lease,first,4,true));
        require(s.displayed(lease,5,true)==first);
        long next=10+CompanionIncomingSignalPolicy.TTL_MS;
        require(s.offer(s.capture(next,true),"second",next,true,true,true));
        require(s.displayed(lease,next,true)==null);
        require(!s.presented(lease,first,next,true));
        require(!s.consume(lease,first,next,true,true));
        var second=s.candidate(lease,next,true);
        require(s.presented(lease,second,next,true));
        require(s.displayed(lease,next,true)==second);
        require(s.displayed(lease,next,false)==null);
        require(!s.current(lease));
    }
    private static void require(boolean ok){if(!ok)throw new AssertionError("Incoming signal gate failed");}
    public static void main(String[] args){
        var t=new CompanionIncomingSignalPolicyTest();
        t.expiredCardCannotActOnUncheckedReplacementInSameLease();
        t.defaultDeniedAndNoReplayOutsideExactVisibleLease();
        t.onlyNewDurableEligibleSourceAndOneGenericMarker();
        t.expirySourceRevocationAndProtectionRetireMarker();
        t.statusMustBeConfirmedBeforeConcernOrPreview();
        t.outageIsExactAndCannotReviveAnOldMarker();
    }
}
