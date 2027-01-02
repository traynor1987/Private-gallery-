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
        require(s.offer(s.capture(103,true),"second",104,true,true,true));
        require(s.candidate(lease,104,true)==marker); // Queuing never replaces the first marker.
        require(s.consume(lease,marker,105,true,true));
        require(!s.consume(lease,marker,106,true,true));
        var second = s.candidate(lease,106,true);
        require(second != null && second != marker);
        require(s.displayed(lease,106,true)==null); // A queued candidate is not yet actionable.
        require(s.presented(lease,second,106,true));
        require(s.consume(lease,second,106,true,true));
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
    @org.junit.Test public void popupRequiresAnActualMarkerAndNormalPreviewOptIn() {
        require(!CompanionIncomingAnalysis.NONE.popupVisible(true,true));
        require(!CompanionIncomingAnalysis.LOWER.popupVisible(false,false));
        require(CompanionIncomingAnalysis.LOWER.popupVisible(true,false));
        require(CompanionIncomingAnalysis.LOWER.popupVisible(false,true));
        for (var status : java.util.List.of(CompanionIncomingAnalysis.CAUTION, CompanionIncomingAnalysis.HARMFUL,
                CompanionIncomingAnalysis.PENDING, CompanionIncomingAnalysis.UNAVAILABLE)) {
            require(status.popupVisible(false,false));
            require(!status.practicalReady(true));
        }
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
    @org.junit.Test public void multipleDurableCapturesRemainBoundedAndNeverExtendFreshness() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var capture = s.capture(100,true);
        var ids = new java.util.ArrayList<String>();
        for (int i=0;i<40;i++) ids.add("fixture-"+i);
        ids.add(0,"fixture-0");
        require(s.offerAll(capture,ids,101,true,true,true));
        var queued = s.candidates(lease,102,true);
        require(queued.size()==CompanionIncomingSignalPolicy.MAX_CANDIDATES);
        require(!s.offer(capture,"reuse",103,true,true,true));
        require(!s.offer(s.capture(103,true),"fixture-0",104,true,true,true));
        require(!s.offer(s.capture(103,true),"overflow",104,true,true,true));
        // None of the queue survives its original receipt deadline, not even items verified later.
        require(s.candidates(lease,100+CompanionIncomingSignalPolicy.TTL_MS,true).isEmpty());
    }

    @org.junit.Test public void verifiedLaterConcernCanBypassPendingButNeverAnActionableCard() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        require(s.offerAll(s.capture(1,true),java.util.List.of("pending","warning","benign"),2,true,true,true));
        var list = s.candidates(lease,3,true);
        var pending = list.get(0); var warning = list.get(1); var benign = list.get(2);
        require(s.retireQuiet(lease,benign,4,true));
        require(s.selectUnpresented(lease,warning,5,true));
        require(s.displayed(lease,5,true)==null);
        require(s.presented(lease,warning,6,true));
        require(!s.selectUnpresented(lease,pending,7,true));
        require(s.displayed(lease,7,true)==warning);
        require(!s.consume(lease,pending,8,true,true)); // Stale/different actions fail.
        require(s.consume(lease,warning,9,true,true));
        require(s.candidate(lease,10,true)==pending);
        require(s.displayed(lease,10,true)==null);
        require(s.candidates(lease,11,false).isEmpty());
        require(!s.current(lease));
    }
    @org.junit.Test public void benignOrExcludedSourceLossDoesNotStrandSecondMarker() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        require(s.offerAll(s.capture(1,true),java.util.List.of("first","second"),2,true,true,true));
        var first = s.candidate(lease,3,true);
        require(s.retireQuiet(lease,first,4,true));
        var second = s.candidate(lease,5,true);
        require(second != null && second != first);
        require(s.displayed(lease,5,true)==null);
        require(!s.verifyQueued(lease,first,6,true,true));
        require(!s.verifyQueued(lease,second,7,true,false));
        require(s.candidate(lease,8,true)==null);
    }
    @org.junit.Test public void warningReviewTicketCannotBeUsedAsOrdinaryReviewAndIsOneUse() {
        var warning = new CompanionReviewHandoff();
        var ordinary = new CompanionReviewHandoff();
        var warningToken = warning.issue("warning", 100L);
        var ordinaryToken = ordinary.issue("ordinary", 100L);
        require(ordinary.claim(warningToken, 101L, true) == null);
        require(warning.claim(ordinaryToken, 101L, true) == null);
        require(warning.claim(warningToken, 102L, true).equals("warning"));
        require(warning.claim(warningToken, 103L, true) == null);
        var expired = warning.issue("warning", 104L);
        require(warning.claim(expired, 104L + CompanionReviewHandoff.TTL_MS, true) == null);
        var denied = warning.issue("warning", 109L);
        require(warning.claim(denied, 110L, false) == null);
        require(warning.claim(denied, 111L, true) == null);
    }

    @org.junit.Test public void practicalMarkerRequiresVerifiedLowerConcernAndDoesNotReplay() {
        for (var status : CompanionIncomingAnalysis.values()) {
            // A plain greeting (LOWER but no useful suggestion), pending, excluded,
            // unavailable and warnings all keep their original attention semantics.
            require(!status.practicalReady(false));
            require(status.practicalReady(true) == (status == CompanionIncomingAnalysis.LOWER));
        }
        require(!CompanionIncomingAnalysis.LOWER.warning);
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var capture = s.capture(10,true);
        require(s.offer(capture,"practical-fixture",11,true,true,true));
        require(!s.offer(s.capture(11,true),"practical-fixture",12,true,true,true));
        var exact = s.candidate(lease,12,true);
        require(s.displayed(lease,12,true)==null);
        require(s.presented(lease,exact,13,true));
        require(CompanionIncomingAnalysis.LOWER.practicalReady(s.displayed(lease,13,true)==exact));
        s.revoke();
        require(!CompanionIncomingAnalysis.LOWER.practicalReady(s.displayed(lease,14,true)==exact));
        var next=s.open(true);
        require(!s.offer(capture,"practical-fixture",15,true,true,true));
        require(s.displayed(next,15,true)==null);
    }

    @org.junit.Test public void providerCanFinishBeforeCaptureWorkerFinishesAdmissionWithoutLosingOutcome() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var capture = s.capture(100,true);
        require(s.offerAwaitingAdmission(capture, java.util.List.of("exact"), 101,true,true,true));
        require(s.candidates(lease,102,true).isEmpty()); // No premature excluded/unavailable status.
        s.markUnavailable("exact",103); // Fast gateway failure on separate worker.
        s.finishAdmission(capture,104,true);
        var exact = s.candidate(lease,105,true);
        require(exact != null && s.unavailable(lease,exact,105,true));
        require(!s.offer(capture,"again",106,true,true,true)); // No repeat capture.
    }

    @org.junit.Test public void admissionCannotRestoreExpiredOrRevokedMarker() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var first = s.capture(1,true);
        require(s.offerAwaitingAdmission(first,java.util.List.of("one"),2,true,true,true));
        s.finishAdmission(first,1+CompanionIncomingSignalPolicy.TTL_MS,true);
        require(s.candidate(lease,1+CompanionIncomingSignalPolicy.TTL_MS,true)==null);
        var next = s.capture(1+CompanionIncomingSignalPolicy.TTL_MS,true);
        require(s.offerAwaitingAdmission(next,java.util.List.of("two"),2+CompanionIncomingSignalPolicy.TTL_MS,true,true,true));
        s.close(lease);
        var later = s.open(true);
        s.finishAdmission(next,3+CompanionIncomingSignalPolicy.TTL_MS,true);
        require(s.candidate(later,3+CompanionIncomingSignalPolicy.TTL_MS,true)==null);
    }

    @org.junit.Test public void deniedAdmissionRetiresOnlyItsExactCaptureAndCannotBeReopened() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var first = s.capture(10,true);
        var second = s.capture(10,true);
        require(s.offerAwaitingAdmission(first,java.util.List.of("first"),10,true,true,true));
        require(s.offerAwaitingAdmission(second,java.util.List.of("second"),10,true,true,true));
        s.markUnavailable("first",11);
        s.finishAdmission(first,12,false);
        s.finishAdmission(first,13,true);
        s.finishAdmission(second,14,true);
        var next = s.candidate(lease,15,true);
        require(next != null && next.sourceId().equals("second") && !s.unavailable(lease,next,15,true));
        require(!s.offer(first,"renewed",16,true,true,true));
    }

    @org.junit.Test public void exactLiveAdmissionCannotMintReceiptForReplacementSurface() {
        var s = new CompanionIncomingSignalPolicy();
        var old = s.open(true);
        var prior = s.capture(old,100,true);
        require(prior != null);
        var replacement = s.open(true);
        require(s.capture(old,101,true)==null);
        require(s.capture(replacement,101,false)==null);
        require(!s.offer(prior,"old-exact",102,true,true,true));
        require(s.candidate(replacement,102,true)==null);
        require(s.capture(replacement,102,true)!=null);
    }

    @org.junit.Test public void approvedOutsideRebuildRetainsOnlyUnpresentedExactMarkersWithoutReplaying() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var displayedReceipt = s.capture(lease,10,true);
        require(s.offer(displayedReceipt,"already-shown",11,true,true,true));
        var shown = s.candidate(lease,12,true);
        require(s.presented(lease,shown,13,true));
        var pendingReceipt = s.capture(lease,14,true);
        require(s.offerAwaitingAdmission(pendingReceipt,java.util.List.of("pending-exact"),15,true,true,true));
        require(s.retainUnpresented(lease,16,true));
        require(s.current(lease));
        require(s.displayed(lease,16,true)==null);
        require(!s.offer(displayedReceipt,"already-shown",16,true,true,true));
        require(!s.consume(lease,shown,16,true,true));
        require(s.candidates(lease,16,true).isEmpty());
        s.finishAdmission(pendingReceipt,17,true);
        var retained = s.candidate(lease,18,true);
        require(retained != null && retained.sourceId().equals("pending-exact"));
        require(s.displayed(lease,18,true)==null); // Must be independently verified on attached surface.
        require(s.retainUnpresented(lease,19,true));
        require(s.candidate(lease,14+CompanionIncomingSignalPolicy.TTL_MS,true)==null);
    }

    @org.junit.Test public void deniedOutsideTransitionRetiresReceiptAndQueueWithoutReplay() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        var receipt = s.capture(lease,100,true);
        require(s.offerAwaitingAdmission(receipt,java.util.List.of("exact"),101,true,true,true));
        require(!s.retainUnpresented(lease,102,false));
        require(!s.current(lease));
        var replacement = s.open(true);
        s.finishAdmission(receipt,103,true);
        require(s.candidate(replacement,103,true)==null);
        require(!s.retainUnpresented(lease,104,true));
        require(!s.offer(receipt,"exact",104,true,true,true));
    }

    @org.junit.Test public void attentionOnlyShowsGenericOrdinaryCardWithoutTextOrDurableReceiptConsent() {
        var lower=CompanionIncomingAnalysis.LOWER;
        require(lower.privateAlertVisible(true));
        require(!lower.privateAlertVisible(false));
        require(!CompanionIncomingAnalysis.NONE.privateAlertVisible(true));
        require(lower.popupBody(false,false,"private fixture").equals("New message · review privately"));
        require(lower.popupAction(false).equals("View"));
        for(var status:CompanionIncomingAnalysis.values()) require(!status.privateAlertVisible(false));
        require(CompanionIncomingAnalysis.HARMFUL.privateAlertVisible(true));
        require(!CompanionIncomingAnalysis.PENDING.reviewable);
    }

    @org.junit.Test public void pendingAttentionIsNeutralNonActionableAndNeverShowsBody() {
        var pending = CompanionIncomingAnalysis.PENDING;
        require(pending.popupVisible(false,false));
        require(!pending.reviewable && !pending.warning && !pending.practicalReady(true));
        require(pending.popupBody(true,true,"private fixture").equals(pending.label));
    }

    @org.junit.Test public void oldRenderedActionCannotRetargetNewlyVerifiedMarker() {
        var s = new CompanionIncomingSignalPolicy();
        var lease = s.open(true);
        require(s.offer(s.capture(lease,1,true),"old-card",2,true,true,true));
        var old = s.candidate(lease,3,true);
        require(s.presented(lease,old,4,true));
        require(s.matchesDisplayed(lease,old,5,true));
        var now=1+CompanionIncomingSignalPolicy.TTL_MS;
        require(s.offer(s.capture(lease,now,true),"replacement",now,true,true,true));
        var next=s.candidate(lease,now,true);
        require(next!=null && next!=old);
        require(s.presented(lease,next,now,true));
        require(!s.matchesDisplayed(lease,old,now,true));
        require(!s.matchesDisplayed(lease,null,now,true));
        require(s.matchesDisplayed(lease,next,now,true));
        require(!s.matchesDisplayed(lease,next,now,false));
    }

    private static void require(boolean ok){if(!ok)throw new AssertionError("Incoming signal gate failed");}
    public static void main(String[] args){
        var t=new CompanionIncomingSignalPolicyTest();
        t.oldRenderedActionCannotRetargetNewlyVerifiedMarker();
        t.exactLiveAdmissionCannotMintReceiptForReplacementSurface();
        t.approvedOutsideRebuildRetainsOnlyUnpresentedExactMarkersWithoutReplaying();
        t.deniedOutsideTransitionRetiresReceiptAndQueueWithoutReplay();
        t.pendingAttentionIsNeutralNonActionableAndNeverShowsBody();
        t.attentionOnlyShowsGenericOrdinaryCardWithoutTextOrDurableReceiptConsent();
        t.providerCanFinishBeforeCaptureWorkerFinishesAdmissionWithoutLosingOutcome();
        t.admissionCannotRestoreExpiredOrRevokedMarker();
        t.deniedAdmissionRetiresOnlyItsExactCaptureAndCannotBeReopened();
        t.expiredCardCannotActOnUncheckedReplacementInSameLease();
        t.defaultDeniedAndNoReplayOutsideExactVisibleLease();
        t.onlyNewDurableEligibleSourceAndOneGenericMarker();
        t.expirySourceRevocationAndProtectionRetireMarker();
        t.statusMustBeConfirmedBeforeConcernOrPreview();
        t.outageIsExactAndCannotReviveAnOldMarker();
        t.multipleDurableCapturesRemainBoundedAndNeverExtendFreshness();
        t.verifiedLaterConcernCanBypassPendingButNeverAnActionableCard();
        t.benignOrExcludedSourceLossDoesNotStrandSecondMarker();
        t.warningReviewTicketCannotBeUsedAsOrdinaryReviewAndIsOneUse();
        t.practicalMarkerRequiresVerifiedLowerConcernAndDoesNotReplay();
    }
}

