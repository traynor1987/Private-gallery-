package uk.co.traynor.privategallery.core.guardian;

public final class AdaptiveGuardianActionPolicyTest {
    private static final long NOW = 100_000L;
    private static final AdaptiveGuardianPolicy.Source SOURCE = new AdaptiveGuardianPolicy.Source(
        "a".repeat(64), "com.whatsapp", "MAIN_WHATSAPP", 42, "person-key:fixture");
    private static AdaptiveGuardianPolicy.Recommendation rec(AdaptiveGuardianPolicy.Scope scope, int minutes) {
        return new AdaptiveGuardianPolicy.Recommendation(SOURCE, scope, minutes);
    }
    @org.junit.Test public void ownerApprovalIsExactOnceOnlyAndCannotBroadenScope() { verify(); }
    public static void verify() {
        var message = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15);
        var broad = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60);
        var hold = AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE;
        var review = AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS;
        require(AdaptiveGuardianActionPolicy.approve(message, hold, false, true, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(message, hold, true, false, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(message, review, true, true, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(broad, hold, true, true, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 16), hold, true, true, NOW) == null);
        var once = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(once != null && once.source().equals(SOURCE) && !once.toString().contains("fixture"));
        require(AdaptiveGuardianActionPolicy.consume(once, message, hold, true, NOW + 1));
        require(!AdaptiveGuardianActionPolicy.consume(once, message, hold, true, NOW + 1));
        require(AdaptiveGuardianActionPolicy.validAtCommit(once, message, hold, true, NOW + 2));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, message, hold, false, NOW + 2));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, message, hold, true, NOW + 30001));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 14), hold, true, NOW + 2));
        AdaptiveGuardianActionPolicy.retire(once);
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, message, hold, true, NOW + 2));
        var revoked = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(revoked, message, hold, false, NOW + 1));
        require(!AdaptiveGuardianActionPolicy.consume(revoked, message, hold, true, NOW + 1));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(revoked, message, hold, true, NOW + 1));
        var expired = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(expired, message, hold, true, NOW + 30001));
        var changed = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(changed, rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 14), hold, true, NOW + 1));
        var otherSource = new AdaptiveGuardianPolicy.Source("b".repeat(64), "com.whatsapp", "MAIN_WHATSAPP", 42, "person-key:fixture");
        var changedSource = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(changedSource,
            new AdaptiveGuardianPolicy.Recommendation(otherSource, message.scope(), message.minutes()), hold, true, NOW + 1));
        var manual = AdaptiveGuardianActionPolicy.approve(broad, review, true, true, NOW);
        require(manual != null && AdaptiveGuardianActionPolicy.consume(manual, broad, review, true, NOW + 1));
        var stale = AdaptiveGuardianActionPolicy.approve(message, hold, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(stale, message, hold, true, NOW - 1));
        require(AdaptiveGuardianActionPolicy.newHoldMinutes(message,false,0,false) == 15);
        require(AdaptiveGuardianActionPolicy.newHoldMinutes(message,true,10_000,false) == 0);
        require(AdaptiveGuardianActionPolicy.newHoldMinutes(message,true,0,false) == 0);
        require(AdaptiveGuardianActionPolicy.newHoldMinutes(message,false,0,true) == 0);
        require(AdaptiveGuardianActionPolicy.newHoldMinutes(broad,false,0,false) == 0);
    }
    @org.junit.Test public void presentationFeedbackCannotAuthorizeOrBroadenProtection() { verifyFeedback(); }
    public static void verifyFeedback() {
        var message = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15);
        var changed = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 14);
        var broad = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60);
        require("v1:MESSAGE_ONLY:15".equals(AdaptiveGuardianActionPolicy.presentationKey(message)));
        require(!AdaptiveGuardianActionPolicy.presentationKey(message).contains("fixture"));
        require(AdaptiveGuardianActionPolicy.presentationKey(rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 16)) == null);
        require(AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message, message, true));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message, message, false));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message, changed, true));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message, broad, true));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message, null, true));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(null, message, true));
        require(!AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(message,
            new AdaptiveGuardianPolicy.Recommendation(new AdaptiveGuardianPolicy.Source(
                "b".repeat(64), "com.whatsapp", "MAIN_WHATSAPP", 42, "person-key:fixture"), message.scope(), 15), true));
        // Feedback does not manufacture an action permit.
        require(AdaptiveGuardianActionPolicy.approve(message, AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE,
            false, true, NOW) == null);
    }
    @org.junit.Test public void immediateMainPauseRequiresSeparatePermitAndCaps() { verifyImmediatePause(); }
    public static void verifyImmediatePause() {
        var narrow = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15);
        var high = rec(AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60);
        var severe = rec(AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW, 120);
        var pause = AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS;
        var handoff = AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS;
        require(AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(narrow) == 0);
        require(AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(high) == 60);
        require(AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(severe) == 60);
        require(AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(rec(AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 61)) == 0);
        require(AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(rec(AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW, 121)) == 0);
        require(AdaptiveGuardianActionPolicy.approve(narrow, pause, true, true, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(high, pause, false, true, NOW) == null);
        require(AdaptiveGuardianActionPolicy.approve(high, pause, true, false, NOW) == null);
        var wrong = AdaptiveGuardianActionPolicy.approve(high, handoff, true, true, NOW);
        require(!AdaptiveGuardianActionPolicy.consume(wrong, high, pause, true, NOW + 1));
        var once = AdaptiveGuardianActionPolicy.approve(severe, pause, true, true, NOW);
        require(once != null && AdaptiveGuardianActionPolicy.consume(once, severe, pause, true, NOW + 1));
        require(!AdaptiveGuardianActionPolicy.consume(once, severe, pause, true, NOW + 2));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, severe, handoff, true, NOW + 3));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, severe, pause, false, NOW + 3));
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, severe, pause, true, NOW + 30_001L));
        require(AdaptiveGuardianActionPolicy.validAtCommit(once, severe, pause, true, NOW + 3));
        AdaptiveGuardianActionPolicy.retire(once);
        require(!AdaptiveGuardianActionPolicy.validAtCommit(once, severe, pause, true, NOW + 4));
    }
    private static void require(boolean value) { if (!value) throw new AssertionError("Adaptive Guardian action policy failed"); }
    public static void main(String[] args) { verify(); verifyFeedback(); verifyImmediatePause(); }
}
