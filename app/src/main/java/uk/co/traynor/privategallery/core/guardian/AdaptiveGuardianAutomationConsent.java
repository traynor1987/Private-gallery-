package uk.co.traynor.privategallery.core.guardian;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Non-persistent, one-shot authorization for a future exact-scope Guardian action.
 * An armed grant alone does not change settings or start a session.
 * The dispatcher must establish real, scope-specific enforcement before arming or committing.
 */
public final class AdaptiveGuardianAutomationConsent {
    private AdaptiveGuardianAutomationConsent() {}
    private static final long MAX_ARM_WINDOW = 4L * 60L * 60L * 1000L;
    public enum Scope { MAIN_WHATSAPP_ONLY, ADAPTIVE_SANCTUARY, WHATS_UP_MAIN_ROWS_ONLY, WHATS_UP_ROWS_AND_NOVA_MAIN_LAUNCH, WHATS_UP_ROWS_AND_QUIET_NOVA_NOTICES,
        WHATS_UP_ROWS_LAUNCH_AND_QUIET_NOVA_NOTICES }
    private enum State { ARMED, CLAIMED, RETIRED }

    public static final class Grant {
        private final Scope scope;
        private final long verifiedProfile;
        private final int maxMinutes;
        private final long armedAt;
        private final long expiresAt;
        private final AtomicReference<State> state = new AtomicReference<>(State.ARMED);
        private AdaptiveGuardianPolicy.Recommendation claimed;

        private Grant(Scope scope, long profile, int maxMinutes, long now, long expiry) {
            this.scope = scope;
            this.verifiedProfile = profile;
            this.maxMinutes = maxMinutes;
            this.armedAt = now;
            this.expiresAt = expiry;
        }

        @Override public String toString() { return "GuardianAutomationGrant(redacted)"; }
    }

    /**
     * Requires affirmative owner confirmation, a verified personal profile, local capture authorization
     * and exact enforcement support. An app-wide Android package rule is not exact profile support.
     */
    public static Grant arm(Scope scope, long verifiedProfile, int maxMinutes, long now, long windowMillis,
            boolean explicitlyConfirmed, boolean authorized, boolean exactScopeSupported) {
        int ceiling = scope == Scope.ADAPTIVE_SANCTUARY ? 120 : 60;
        if (scope == null || verifiedProfile < 0 || maxMinutes < 1 || maxMinutes > ceiling ||
                now < 0 || windowMillis < 1 || windowMillis > MAX_ARM_WINDOW ||
                now > Long.MAX_VALUE - windowMillis || !explicitlyConfirmed || !authorized || !exactScopeSupported)
            return null;
        return new Grant(scope, verifiedProfile, maxMinutes, now, now + windowMillis);
    }

    /**
     * Claim only from the currently eligible durable local recommendation. One claim for the lifetime
     * of this in-memory grant; no retries, escalation, automatic extension or unrelated profile.
     */
    public static boolean claim(Grant grant, AdaptiveGuardianPolicy.Input input, long elapsedNow,
            boolean authorized, boolean exactScopeSupported, boolean noActiveProtection) {
        if (grant == null) return false;
        synchronized (grant) {
            if (grant.state.get() != State.ARMED) return false;
            if (!authorized || !exactScopeSupported || !fresh(grant, elapsedNow)) {
                revoke(grant);
                return false;
            }
            if (!noActiveProtection) return false;
            var current = AdaptiveGuardianPolicy.recommend(input);
            if (!matches(grant, current)) return false;
            grant.claimed = current;
            return grant.state.compareAndSet(State.ARMED, State.CLAIMED);
        }
    }

    /** Check the same durable recommendation, permissions and enforcement proof immediately before commit. */
    public static boolean validAtCommit(Grant grant, AdaptiveGuardianPolicy.Input input, long elapsedNow,
            boolean authorized, boolean exactScopeSupported, boolean noActiveProtection) {
        if (grant == null) return false;
        synchronized (grant) {
            var current = AdaptiveGuardianPolicy.recommend(input);
            boolean valid = grant.state.get() == State.CLAIMED && authorized && exactScopeSupported &&
                    noActiveProtection && fresh(grant, elapsedNow) && matches(grant, current) &&
                    current.equals(grant.claimed);
            if (!valid) revoke(grant);
            return valid;
        }
    }

    /** Always retire on success, failure or owner permission withdrawal. */
    public static void revoke(Grant grant) {
        if (grant == null) return;
        synchronized (grant) {
            grant.state.set(State.RETIRED);
            grant.claimed = null;
        }
    }

    /** A pause on the verified personal Main account never projects onto Friends/Dual profiles. */
    public static boolean isVerifiedMainRow(long profile, String app, String account, long rowProfile) {
        return profile >= 0 && profile == rowProfile && "com.whatsapp".equals(app) &&
                "MAIN_WHATSAPP".equals(account);
    }

    /** Nova Launcher must first resolve a valid personal component or personal shortcut.
     * A profile-qualified (including cloned) activity can never match this scope. */
    public static boolean isVerifiedPersonalNovaTarget(long approvedProfile, long currentProfile,
            String packageName, boolean resolvedPersonalTarget) {
        return approvedProfile >= 0 && approvedProfile == currentProfile &&
                resolvedPersonalTarget && "com.whatsapp".equals(packageName);
    }

    private static boolean fresh(Grant grant, long now) {
        return now >= grant.armedAt && now < grant.expiresAt;
    }

    private static boolean matches(Grant grant, AdaptiveGuardianPolicy.Recommendation recommendation) {
        if (recommendation == null || recommendation.source().profile() != grant.verifiedProfile ||
                recommendation.minutes() > grant.maxMinutes) return false;
        return switch (grant.scope) {
            case MAIN_WHATSAPP_ONLY -> recommendation.scope() ==
                    AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP;
            case WHATS_UP_MAIN_ROWS_ONLY, WHATS_UP_ROWS_AND_NOVA_MAIN_LAUNCH,
                    WHATS_UP_ROWS_AND_QUIET_NOVA_NOTICES, WHATS_UP_ROWS_LAUNCH_AND_QUIET_NOVA_NOTICES -> recommendation.scope() == AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP ||
                    recommendation.scope() == AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW;
            case ADAPTIVE_SANCTUARY -> recommendation.scope() ==
                    AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW;
        };
    }
}
