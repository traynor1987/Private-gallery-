package uk.co.traynor.privategallery.core.guardian;

import java.util.concurrent.atomic.AtomicInteger;

/** In-memory, single-use approval. No persisted permission and no general app/action execution. */
public final class AdaptiveGuardianActionPolicy {
    private AdaptiveGuardianActionPolicy() {}
    private static final long MAX_APPROVAL_AGE = 30_000L;
    private static final int PENDING = 0, CONSUMING = 1, VERIFIED = 2, RETIRED = 3;
    public enum Action { HOLD_EXACT_MESSAGE, REVIEW_SANCTUARY_CONTROLS, PAUSE_VERIFIED_MAIN_ROWS }

    public static final class Permit {
        private final AdaptiveGuardianPolicy.Recommendation recommendation;
        private final Action action;
        private final long at;
        private final AtomicInteger state = new AtomicInteger(PENDING);
        private Permit(AdaptiveGuardianPolicy.Recommendation recommendation, Action action, long at) {
            this.recommendation = recommendation;
            this.action = action;
            this.at = at;
        }
        public AdaptiveGuardianPolicy.Source source() { return recommendation.source(); }
        @Override public String toString() { return "GuardianActionPermit(redacted)"; }
    }

    public static Permit approve(AdaptiveGuardianPolicy.Recommendation recommendation, Action action,
            boolean ownerConfirmed, boolean authorized, long elapsed) {
        if (!ownerConfirmed || !authorized || elapsed < 0 || !compatible(recommendation, action)) return null;
        return new Permit(recommendation, action, elapsed);
    }

    /** An attempted dispatch consumes approval even when revoked, expired or mismatched. */
    public static boolean consume(Permit permit, AdaptiveGuardianPolicy.Recommendation current,
            Action action, boolean authorized, long elapsed) {
        if (permit == null || !permit.state.compareAndSet(PENDING, CONSUMING)) return false;
        boolean approved = exactAndFresh(permit, current, action, authorized, elapsed);
        // Concurrent retirement must never resurrect an approved grant.
        return approved ? permit.state.compareAndSet(CONSUMING, VERIFIED)
                : retireDenied(permit);
    }

    /** Guard for the in-progress, successfully consumed action only. Never grants a second dispatch. */
    public static boolean validAtCommit(Permit permit, AdaptiveGuardianPolicy.Recommendation current,
            Action action, boolean authorized, long elapsed) {
        return permit != null && permit.state.get() == VERIFIED &&
                exactAndFresh(permit, current, action, authorized, elapsed) && permit.state.get() == VERIFIED;
    }

    public static void retire(Permit permit) {
        if (permit == null) return;
        permit.state.set(RETIRED);
    }

    private static boolean retireDenied(Permit permit) {
        retire(permit);
        return false;
    }

    private static boolean exactAndFresh(Permit permit, AdaptiveGuardianPolicy.Recommendation current,
            Action action, boolean authorized, long elapsed) {
        return authorized && elapsed >= permit.at && elapsed - permit.at <= MAX_APPROVAL_AGE &&
                permit.action == action && compatible(current, action) && permit.recommendation.equals(current);
    }

    /** Immediate owner-reviewed display pause never changes app launch, DND, or archive protections. */
    public static int immediateMainPauseMinutes(AdaptiveGuardianPolicy.Recommendation recommendation) {
        return compatible(recommendation, Action.PAUSE_VERIFIED_MAIN_ROWS)
            ? Math.min(recommendation.minutes(), 60) : 0;
    }

    /** Redacted, per-row presentation preference, never a grant or assessment. */
    public static String presentationKey(AdaptiveGuardianPolicy.Recommendation recommendation) {
        if (!compatible(recommendation, Action.HOLD_EXACT_MESSAGE)
                && !compatible(recommendation, Action.REVIEW_SANCTUARY_CONTROLS)) return null;
        return "v1:" + recommendation.scope().name() + ":" + recommendation.minutes();
    }

    /** Require exact current evidence before saving or restoring a presentation preference. */
    public static boolean presentationFeedbackAllowed(AdaptiveGuardianPolicy.Recommendation expected,
            AdaptiveGuardianPolicy.Recommendation current, boolean authorized) {
        return authorized && presentationKey(expected) != null && expected.equals(current);
    }

    /** Never refresh, shorten or extend previous protection or re-hold an explicitly reviewed message. */
    public static int newHoldMinutes(AdaptiveGuardianPolicy.Recommendation recommendation,
            boolean priorHold, long remaining, boolean priorReview) {
        return compatible(recommendation, Action.HOLD_EXACT_MESSAGE) && !priorHold &&
                remaining == 0L && !priorReview ? recommendation.minutes() : 0;
    }

    private static boolean compatible(AdaptiveGuardianPolicy.Recommendation recommendation, Action action) {
        if (recommendation == null || recommendation.source() == null || recommendation.scope() == null ||
                recommendation.minutes() <= 0 || action == null) return false;
        return switch (recommendation.scope()) {
            case MESSAGE_ONLY -> action == Action.HOLD_EXACT_MESSAGE && recommendation.minutes() <= 15;
            case MESSAGE_AND_MAIN_WHATSAPP -> (action == Action.REVIEW_SANCTUARY_CONTROLS ||
                action == Action.PAUSE_VERIFIED_MAIN_ROWS) && recommendation.minutes() <= 60;
            case ADAPTIVE_SANCTUARY_REVIEW -> (action == Action.REVIEW_SANCTUARY_CONTROLS ||
                action == Action.PAUSE_VERIFIED_MAIN_ROWS) && recommendation.minutes() <= 120;
        };
    }
}
