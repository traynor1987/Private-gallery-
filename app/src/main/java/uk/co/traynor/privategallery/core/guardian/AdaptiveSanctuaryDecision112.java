package uk.co.traynor.privategallery.core.guardian;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure, fail-closed decision model for explicitly approved adaptive protection.
 * Does not grant permissions, execute Android actions, expose message content or
 * replace the existing manual Guardian permit. A controller must independently
 * validate the owner-approved profile and commit the decision and its evidence
 * atomically before invoking a bounded, idempotent protection operation.
 */
public final class AdaptiveSanctuaryDecision112 {
    private AdaptiveSanctuaryDecision112() {}

    public static final long MINUTE = 60_000L;
    public static final long FRESHNESS = 5 * MINUTE;
    public static final int MAX_EVIDENCE_IDS = 128;
    public enum Severity { LOWER, UNCERTAIN, CAUTION, HIGH, THREAT_LIKE }
    public enum Decision { NONE, RECOMMEND, START, EXTEND, END }

    /** Hash of an exact immutable owner-approved protection profile and consent revision. */
    public record Grant(boolean enabled, String profileDigest, int initialMinutes,
                        int maximumMinutes, int extensionMinutes, int maxExtensions,
                        int repeatCount) {
        boolean valid() {
            return enabled && digest(profileDigest) && initialMinutes >= 1 &&
                maximumMinutes >= initialMinutes && maximumMinutes <= 120 &&
                extensionMinutes >= 1 && extensionMinutes <= maximumMinutes &&
                maxExtensions >= 0 && maxExtensions <= 8 && repeatCount >= 2 && repeatCount <= 8;
        }
        @Override public String toString() { return "AdaptiveGrant(redacted)"; }
    }

    /**
     * Derived only from a persisted, decisive, eligible assessment receipt.
     * Source adapter must reject hidden/held/ineligible captures and apply
     * recorded friendly/incorrect feedback. No raw text is accepted here.
     */
    public record Evidence(String captureId, String conversationDigest, Severity severity,
                           long eventElapsed, boolean receiptVerified, boolean eligible,
                           boolean ownerDisagreed) {
        boolean valid(long now) {
            return digest(captureId) && digest(conversationDigest) && receiptVerified && eligible &&
                !ownerDisagreed && eventElapsed >= 0 && eventElapsed <= now &&
                now - eventElapsed <= FRESHNESS &&
                (severity == Severity.CAUTION || severity == Severity.HIGH ||
                    severity == Severity.THREAT_LIKE);
        }
        @Override public String toString() { return "AdaptiveEvidence(redacted)"; }
    }

    /** Only automatic sessions belonging to this exact approved grant are extensible. */
    public record Session(String profileDigest, String conversationDigest, long started,
                          long expires, int extensions, Set<String> usedIds) {
        public Session {
            usedIds = usedIds == null ? Set.of() : Set.copyOf(usedIds);
        }
        @Override public String toString() { return "AdaptiveSession(redacted)"; }
    }

    public record Outcome(Decision kind, Session next) {
        @Override public String toString() { return "AdaptiveOutcome(" + kind + ")"; }
    }

    /**
     * now uses elapsedRealtime from the same boot as evidence and session.
     * The caller must fail closed on boot identity mismatch; never reconstruct a
     * longer session from wall-clock changes. protectionAllowed reflects fresh
     * OS permissions, owner grant, emergency exceptions and current mode.
     * previouslyHandled is the durable IDs of prior automatic decisions, including
     * ended sessions; activationArmed is false during the enforced rearm cooldown
     * or after a manual override until a fresh owner-authorised rearm.
     */
    public static Outcome decide(Grant grant, String currentApprovedProfileDigest,
                                 boolean protectionAllowed, boolean manualProtectionActive,
                                 long now, Session session, Evidence event,
                                 List<Evidence> recent, Set<String> previouslyHandled,
                                 boolean activationArmed) {
        if (now < 0) return new Outcome(session == null ? Decision.NONE : Decision.END, null);
        boolean authorized = grant != null && grant.valid() && protectionAllowed && previouslyHandled != null &&
                grant.profileDigest().equals(currentApprovedProfileDigest);
        if (session != null) {
            if (!authorized || manualProtectionActive || !sessionValid(session, grant, now) ||
                    now >= session.expires()) return new Outcome(Decision.END, null);
            if (event == null || !event.valid(now) ||
                    !session.conversationDigest().equals(event.conversationDigest()) ||
                    event.eventElapsed() < session.started() ||
                    event.severity() == Severity.CAUTION || previouslyHandled.contains(event.captureId()) ||
                    session.usedIds().contains(event.captureId()) ||
                    session.extensions() >= grant.maxExtensions() ||
                    session.usedIds().size() >= MAX_EVIDENCE_IDS)
                return new Outcome(Decision.NONE, session);
            long maximumEnd = session.started() + grant.maximumMinutes() * MINUTE;
            long nextEnd = Math.min(maximumEnd, session.expires() + grant.extensionMinutes() * MINUTE);
            if (nextEnd <= session.expires()) return new Outcome(Decision.NONE, session);
            var ids = new LinkedHashSet<>(session.usedIds());
            ids.add(event.captureId());
            return new Outcome(Decision.EXTEND, new Session(session.profileDigest(),
                    session.conversationDigest(), session.started(), nextEnd, session.extensions() + 1, ids));
        }
        if (!authorized || manualProtectionActive || !activationArmed || event == null || !event.valid(now) ||
                previouslyHandled.contains(event.captureId()) ||
                now > Long.MAX_VALUE - grant.maximumMinutes() * MINUTE)
            return new Outcome(Decision.NONE, null);
        var ids = new LinkedHashSet<String>();
        ids.add(event.captureId());
        if (recent != null) for (Evidence item : recent) {
            if (item != null && item.valid(now) &&
                event.conversationDigest().equals(item.conversationDigest()) &&
                !previouslyHandled.contains(item.captureId()) && item.eventElapsed() <= event.eventElapsed()) {
                ids.add(item.captureId());
                if (ids.size() >= MAX_EVIDENCE_IDS) break;
            }
        }
        // A one-off isolated caution/high result merely recommends. Reliable
        // threat-like evidence or repeated fresh distinct concerns can activate.
        if (event.severity() != Severity.THREAT_LIKE && ids.size() < grant.repeatCount())
            return new Outcome(Decision.RECOMMEND, null);
        return new Outcome(Decision.START, new Session(grant.profileDigest(),
                event.conversationDigest(), now, now + grant.initialMinutes() * MINUTE, 0, ids));
    }

    private static boolean sessionValid(Session s, Grant g, long now) {
        return g.profileDigest().equals(s.profileDigest()) && digest(s.conversationDigest()) &&
            s.started() >= 0 && s.started() <= now &&
            s.started() <= Long.MAX_VALUE - g.maximumMinutes() * MINUTE &&
            s.expires() > s.started() && s.expires() <= s.started() + g.maximumMinutes() * MINUTE &&
            s.extensions() >= 0 && s.extensions() <= g.maxExtensions() &&
            !s.usedIds().isEmpty() && s.usedIds().size() <= MAX_EVIDENCE_IDS &&
            s.usedIds().stream().allMatch(AdaptiveSanctuaryDecision112::digest);
    }
    private static boolean digest(String s) { return s != null && s.matches("[a-f0-9]{64}"); }
}
