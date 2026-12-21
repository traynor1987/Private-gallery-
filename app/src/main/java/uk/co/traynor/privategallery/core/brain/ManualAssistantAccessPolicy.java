package uk.co.traynor.privategallery.core.brain;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** A provider-wide restriction on manual assistant review. Not authority to disclose data.
 * A grant of Always/automatic is deliberately not representable: exact per-request review,
 * authenticated workspace, connection revision and provider budget still apply.
 */
public final class ManualAssistantAccessPolicy {
    private ManualAssistantAccessPolicy() {}

    public enum Decision { ASK_EVERY_TIME, DENY }
    /** Owner-facing status only. Unavailable is more restrictive than a verified explicit Deny. */
    public enum Presentation { ASK_EVERY_TIME, DENIED, UNAVAILABLE_BLOCKED }

    public static Presentation presentation(State state) {
        if (state != null && state.allowsReview()) return Presentation.ASK_EVERY_TIME;
        if (state != null && state.decision() == Decision.DENY && canonicalRevision(state.revision()))
            return Presentation.DENIED;
        return Presentation.UNAVAILABLE_BLOCKED;
    }

    /** The owner can explicitly reassert Deny to repair unreadable records, not loosen them. */
    public static boolean canChoose(State state, Decision requested) {
        if (requested == null) return false;
        return switch (presentation(state)) {
            case ASK_EVERY_TIME -> requested == Decision.DENY;
            case DENIED -> requested == Decision.ASK_EVERY_TIME;
            case UNAVAILABLE_BLOCKED -> requested == Decision.DENY;
        };
    }


    public record State(Decision decision, String revision) {
        public boolean allowsReview() {
            return decision == Decision.ASK_EVERY_TIME && (revision == null || canonicalRevision(revision));
        }
    }

    public static State defaultState() {
        // Existing installations require explicit review for each manual request.
        return new State(Decision.ASK_EVERY_TIME, null);
    }

    public static State unavailable() {
        return new State(Decision.DENY, "unavailable");
    }

    public static State fresh(Decision decision) {
        if (decision == null) throw new IllegalArgumentException("Decision required");
        return new State(decision, UUID.randomUUID().toString());
    }

    public static byte[] encode(State state) {
        if (state == null || state.decision() == null || !canonicalRevision(state.revision())) {
            throw new IllegalArgumentException("Invalid manual assistant restriction");
        }
        return ("1:" + state.decision().name() + ":" + state.revision()).getBytes(StandardCharsets.US_ASCII);
    }

    public static State decode(byte[] bytes) {
        if (bytes == null) return defaultState();
        if (bytes.length < 40 || bytes.length > 64) return unavailable();
        for (byte value : bytes) {
            if (value < 32 || value > 126) return unavailable();
        }
        String[] parts = new String(bytes, StandardCharsets.US_ASCII).split(":", -1);
        if (parts.length != 3 || !parts[0].equals("1") || !canonicalRevision(parts[2])) return unavailable();
        try {
            return new State(Decision.valueOf(parts[1]), parts[2]);
        } catch (IllegalArgumentException failure) {
            return unavailable();
        }
    }

    /** Reject missing, mismatched or partially committed protected records. */
    public static State decodeBound(byte[] bytes, String expectedRevision) {
        State state = decode(bytes);
        if (bytes == null && expectedRevision == null) return state;
        return canonicalRevision(expectedRevision) && expectedRevision.equals(state.revision()) ? state : unavailable();
    }

    private static boolean canonicalRevision(String revision) {
        if (revision == null) return false;
        try {
            return UUID.fromString(revision).toString().equals(revision);
        } catch (IllegalArgumentException failure) {
            return false;
        }
    }
}
