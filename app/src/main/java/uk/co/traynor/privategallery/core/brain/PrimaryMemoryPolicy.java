package uk.co.traynor.privategallery.core.brain;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pure offline C02 policy foundation; no storage, networking, credentials or AI.
 * Authority/review are caller-supplied claims for synthetic validation only, not
 * authentication tokens. A future authenticated dispatcher must mint and recheck
 * them at the storage/transport boundary. Do not pass real records to this prototype.
 */
public final class PrimaryMemoryPolicy {
    private PrimaryMemoryPolicy() {}
    public static final int MAX_RECORDS = 256;
    public static final int MAX_VALUE_BYTES = 768;
    public static final long MAX_REVISION = 1_000_000_000L;

    public enum Space { PRIMARY, HIDDEN }
    public enum Kind {
        OWNER_PREFERENCE, OWNER_TASK, OWNER_CONVERSATION_SUMMARY,
        RAW_MESSAGE, PRIVATE_MEDIA, HEALTH, JOURNAL, CREDENTIAL
    }
    public enum Operation { UPSERT, DELETE }
    public enum Status { APPLIED, IDEMPOTENT, DENIED, STALE, CONFLICT, GAP, CAPACITY }

    public record Authority(UUID owner, Space space, long generation, UUID sessionRevision,
                            UUID consentRevision, boolean optedIn) {
        public static Authority disabled(UUID owner, long generation) {
            return new Authority(owner, Space.PRIMARY, generation, null, null, false);
        }
    }

    public record Entry(UUID owner, Space space, long generation, UUID id, long revision,
                        Kind kind, Operation operation, String value) {
        @Override public String toString() { return "PrimaryMemoryEntry[redacted]"; }
    }
    public record Review(Authority authority, Entry exactEntry, boolean ownerConfirmed) {}
    public record ResetReview(Authority authority, long exactGeneration, boolean ownerConfirmed) {}
    public record Result(Status status, State state) {}

    public static final class State {
        private final UUID owner;
        private final long generation;
        private final Map<UUID, Entry> entries;

        private State(UUID owner, long generation, Map<UUID, Entry> entries) {
            this.owner = owner;
            this.generation = generation;
            this.entries = Map.copyOf(entries);
        }
        public long generation() { return generation; }
    }

    public static State empty(UUID owner) {
        if (!validId(owner)) throw new IllegalArgumentException("Invalid owner identity");
        return new State(owner, 1, Map.of());
    }

    private static boolean validId(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0L || id.getLeastSignificantBits() != 0L);
    }

    private static boolean validRevision(long revision) {
        return revision >= 1 && revision <= MAX_REVISION;
    }

    private static boolean admitted(State state, Authority current) {
        return state != null && current != null && current.optedIn()
                && current.space() == Space.PRIMARY && state.owner.equals(current.owner())
                && state.generation == current.generation() && validRevision(current.generation())
                && validId(current.sessionRevision()) && validId(current.consentRevision());
    }

    /** Only current opted-in Primary authority can obtain an active record. */
    public static Entry visibleEntry(State state, Authority current, UUID id) {
        if (!admitted(state, current) || !validId(id)) return null;
        Entry entry = state.entries.get(id);
        return entry != null && entry.operation() == Operation.UPSERT ? entry : null;
    }

    /** Includes tombstones. A denied caller receives no inventory count. */
    public static int retainedCount(State state, Authority current) {
        return admitted(state, current) ? state.entries.size() : -1;
    }

    private static boolean eligible(Kind kind) {
        return kind == Kind.OWNER_PREFERENCE || kind == Kind.OWNER_TASK
                || kind == Kind.OWNER_CONVERSATION_SUMMARY;
    }

    private static boolean safeValue(String value) {
        // This validates format and size, not the semantics of personal data.
        // Explicit owner selection and sensitive-data review remain mandatory.
        if (value == null || value.isBlank() || value.length() > MAX_VALUE_BYTES) return false;
        if (value.codePoints().anyMatch(cp -> Character.isISOControl(cp)
                || Character.getType(cp) == Character.FORMAT
                || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)) return false;
        return value.getBytes(StandardCharsets.UTF_8).length <= MAX_VALUE_BYTES;
    }

    private static boolean validEntry(State state, Entry entry) {
        return entry != null && state.owner.equals(entry.owner()) && entry.space() == Space.PRIMARY
                && state.generation == entry.generation() && validRevision(entry.generation())
                && validId(entry.id()) && validRevision(entry.revision()) && eligible(entry.kind())
                && (entry.operation() == Operation.UPSERT && safeValue(entry.value())
                    || entry.operation() == Operation.DELETE && entry.value() == null);
    }

    /**
     * Apply one exact, reviewed event. No merge is inferred from mere record access.
     * Same revision + same contents is idempotent; same revision + different
     * contents is a conflict. Gaps and stale writes are rejected, never picked by
     * wall-clock or silently reconciled. Tombstoned IDs cannot be resurrected.
     */
    public static Result apply(State state, Authority current, Entry requested, Review review) {
        if (!admitted(state, current) || review == null || !review.ownerConfirmed()
                || !current.equals(review.authority()) || !validEntry(state, requested)
                || !requested.equals(review.exactEntry())) {
            return new Result(Status.DENIED, state);
        }
        Entry previous = state.entries.get(requested.id());
        if (previous == null) {
            if (requested.revision() != 1) return new Result(Status.GAP, state);
            if (requested.operation() == Operation.DELETE) return new Result(Status.DENIED, state);
            if (state.entries.size() >= MAX_RECORDS) return new Result(Status.CAPACITY, state);
        } else {
            if (requested.revision() < previous.revision()) return new Result(Status.STALE, state);
            if (requested.revision() == previous.revision()) {
                return new Result(requested.equals(previous) ? Status.IDEMPOTENT : Status.CONFLICT, state);
            }
            if (previous.operation() == Operation.DELETE || requested.kind() != previous.kind()) {
                return new Result(Status.CONFLICT, state);
            }
            if (requested.revision() != previous.revision() + 1) return new Result(Status.GAP, state);
        }
        Map<UUID, Entry> next = new HashMap<>(state.entries);
        next.put(requested.id(), requested);
        return new Result(Status.APPLIED, new State(state.owner, state.generation, next));
    }

    /**
     * Local synthetic reset rotates the monotonic generation. Old reviews and
     * events cannot be applied to the new generation. It does not delete anything
     * remotely or claim that the previous generation was wiped from durable storage.
     */
    public static Result reset(State state, Authority current, ResetReview review) {
        if (!admitted(state, current) || review == null || !review.ownerConfirmed()
                || !current.equals(review.authority()) || review.exactGeneration() != state.generation
                || state.generation >= MAX_REVISION) {
            return new Result(Status.DENIED, state);
        }
        return new Result(Status.APPLIED, new State(state.owner, state.generation + 1, Map.of()));
    }
}
