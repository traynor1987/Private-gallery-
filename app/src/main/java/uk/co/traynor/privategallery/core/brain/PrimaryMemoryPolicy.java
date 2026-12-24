package uk.co.traynor.privategallery.core.brain;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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
    static final int MAX_SNAPSHOT_BYTES = 32 + MAX_RECORDS * (28 + MAX_VALUE_BYTES);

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

    // This package-private codec is only for the authenticated local storage adapter.
    // The returned plaintext bytes must be wiped after encrypting/decoding.
    private static final class WipingBuffer extends ByteArrayOutputStream {
        void wipe() { Arrays.fill(buf, (byte) 0); reset(); }
    }
    private static void writeId(DataOutputStream output, UUID value) throws IOException {
        output.writeLong(value.getMostSignificantBits());
        output.writeLong(value.getLeastSignificantBits());
    }
    private static UUID readId(DataInputStream input) throws IOException {
        return new UUID(input.readLong(), input.readLong());
    }
    private static int kindCode(Kind kind) {
        return switch (kind) {
            case OWNER_PREFERENCE -> 1; case OWNER_TASK -> 2; case OWNER_CONVERSATION_SUMMARY -> 3;
            default -> throw new IllegalArgumentException("Unsupported memory record kind");
        };
    }
    private static Kind decodeKind(int code) {
        return switch (code) {
            case 1 -> Kind.OWNER_PREFERENCE; case 2 -> Kind.OWNER_TASK; case 3 -> Kind.OWNER_CONVERSATION_SUMMARY;
            default -> throw new IllegalArgumentException("Unsupported memory record kind");
        };
    }
    static byte[] encodeStorage(State state) {
        if (state == null || !validId(state.owner) || !validRevision(state.generation)
                || state.entries.size() > MAX_RECORDS) throw new IllegalArgumentException("Invalid memory state");
        WipingBuffer buffer = new WipingBuffer();
        try {
            DataOutputStream output = new DataOutputStream(buffer);
            output.writeInt(1); writeId(output, state.owner); output.writeLong(state.generation);
            output.writeInt(state.entries.size());
            var ordered = new ArrayList<>(state.entries.values());
            ordered.sort(Comparator.comparing(Entry::id));
            for (Entry entry : ordered) {
                if (!validEntry(state, entry) || entry.operation() == Operation.DELETE && entry.revision() == 1)
                    throw new IllegalArgumentException("Invalid memory state");
                writeId(output, entry.id()); output.writeLong(entry.revision());
                output.writeByte(kindCode(entry.kind()));
                output.writeByte(entry.operation() == Operation.UPSERT ? 1 : 2);
                byte[] value = entry.value() == null ? new byte[0] : entry.value().getBytes(StandardCharsets.UTF_8);
                try { output.writeShort(value.length); output.write(value); }
                finally { Arrays.fill(value, (byte) 0); }
            }
            return buffer.toByteArray();
        } catch (IOException failure) {
            throw new IllegalArgumentException("Invalid memory snapshot");
        } finally { buffer.wipe(); }
    }
    static State decodeStorage(byte[] bytes) {
        if (bytes == null || bytes.length < 32 || bytes.length > MAX_SNAPSHOT_BYTES)
            throw new IllegalArgumentException("Invalid memory snapshot size");
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (input.readInt() != 1) throw new IllegalArgumentException("Unknown memory snapshot version");
            UUID owner = readId(input);
            long generation = input.readLong();
            int count = input.readInt();
            if (!validId(owner) || !validRevision(generation) || count < 0 || count > MAX_RECORDS)
                throw new IllegalArgumentException("Invalid memory snapshot header");
            State header = new State(owner, generation, Map.of());
            Map<UUID, Entry> entries = new HashMap<>();
            UUID prior = null;
            for (int index = 0; index < count; index++) {
                UUID id = readId(input);
                long revision = input.readLong();
                Kind kind = decodeKind(input.readUnsignedByte());
                int operation = input.readUnsignedByte();
                int length = input.readUnsignedShort();
                if (!validId(id) || prior != null && prior.compareTo(id) >= 0
                        || length > MAX_VALUE_BYTES || length > input.available()
                        || operation < 1 || operation > 2 || operation == 2 && (length != 0 || revision == 1))
                    throw new IllegalArgumentException("Invalid memory snapshot row");
                byte[] value = new byte[length];
                String text = null;
                try {
                    input.readFully(value);
                    if (operation == 1) text = StandardCharsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(value)).toString();
                } finally { Arrays.fill(value, (byte) 0); }
                Entry entry = new Entry(owner, Space.PRIMARY, generation, id, revision, kind,
                        operation == 1 ? Operation.UPSERT : Operation.DELETE, text);
                if (!validEntry(header, entry)) throw new IllegalArgumentException("Invalid memory snapshot entry");
                entries.put(id, entry); prior = id;
            }
            if (input.available() != 0) throw new IllegalArgumentException("Trailing memory snapshot bytes");
            return new State(owner, generation, entries);
        } catch (IOException failure) {
            throw new IllegalArgumentException("Malformed memory snapshot");
        }
    }
}
