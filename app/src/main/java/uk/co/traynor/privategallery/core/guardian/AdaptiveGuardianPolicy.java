package uk.co.traynor.privategallery.core.guardian;

/** Pure suggestion policy. No capability grant, timer, app restriction or dispatch lives here. */
public final class AdaptiveGuardianPolicy {
    private AdaptiveGuardianPolicy() {}
    private static final long FRESHNESS_MILLIS = 5 * 60 * 1000L;
    private static final int MAX_MINUTES = 120;

    public enum Assessment { UNASSESSED, LOW_CONCERN, UNCERTAIN, CAUTION, HIGH, THREAT_LIKE }
    public enum Scope { MESSAGE_ONLY, MESSAGE_AND_MAIN_WHATSAPP, ADAPTIVE_SANCTUARY_REVIEW }

    public record Source(String messageId, String app, String account, long profile, String conversation) {
        @Override public String toString() { return "GuardianSource(redacted)"; }
    }
    public record Input(Source source, Assessment assessment, boolean novaEnabled, boolean ownerOptIn,
            boolean partial, boolean reviewed, long messageAt, long capturedAt, long now,
            long verifiedMainProfile, int maxMinutes) {
        @Override public String toString() { return "GuardianInput(redacted)"; }
    }

    /** This is a reviewable recommendation only; a fresh capability/owner decision is mandatory to act. */
    public record Recommendation(Source source, Scope scope, int minutes) {
        @Override public String toString() { return "GuardianRecommendation(redacted)"; }
    }

    public static Recommendation recommend(Input input) {
        if (input == null || !input.novaEnabled() || !input.ownerOptIn() || input.partial() ||
                input.reviewed() || input.maxMinutes() <= 0 || input.assessment() == null ||
                !eligibleSource(input.source(), input.verifiedMainProfile())) return null;
        var source = input.source();
        if (input.messageAt() < 0 || input.capturedAt() < input.messageAt() ||
                input.capturedAt() > input.now() ||
                input.now() - input.messageAt() > FRESHNESS_MILLIS ||
                input.now() - input.capturedAt() > FRESHNESS_MILLIS) return null;
        int capped = Math.min(input.maxMinutes(), MAX_MINUTES);
        return switch (input.assessment()) {
            case CAUTION -> new Recommendation(source, Scope.MESSAGE_ONLY, Math.min(capped, 15));
            case HIGH -> new Recommendation(source, Scope.MESSAGE_AND_MAIN_WHATSAPP, Math.min(capped, 60));
            case THREAT_LIKE -> new Recommendation(source, Scope.ADAPTIVE_SANCTUARY_REVIEW, capped);
            default -> null;
        };
    }

    private static boolean eligibleSource(Source source, long verifiedMainProfile) {
        if (source == null || verifiedMainProfile < 0 || source.profile() != verifiedMainProfile ||
                !"com.whatsapp".equals(source.app()) || !"MAIN_WHATSAPP".equals(source.account()) ||
                source.messageId() == null || !source.messageId().matches("[a-f0-9]{64}") ||
                source.conversation() == null) return false;
        String conversation = source.conversation();
        if (!conversation.startsWith("person-key:") && !conversation.startsWith("person-uri:") &&
                !conversation.startsWith("shortcut:")) return false;
        String identity = conversation.substring(conversation.indexOf(':') + 1);
        return identity.length() <= 480 && !identity.isBlank() &&
                identity.codePoints().noneMatch(Character::isISOControl);
    }
}
