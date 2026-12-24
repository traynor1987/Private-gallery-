package uk.co.traynor.privategallery.home2;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Separate Tasks scoped consent app-file replay witness; every operation also needs a fresh foreground ticket.
 * Enrollment requires a restrictive first record. No whole-device/keyring rollback guarantee. */
public final class NovaTaskLocalDurableConsent {
    public enum Status { NO_SAVED_GRANT, ASK_ELIGIBLE, DENY, HOUR_ALLOWED, ALWAYS_ALLOWED, HOUR_EXPIRED, UNAVAILABLE }
    public enum Mode { DENY, ASK, HOUR, ALWAYS }
    public static final long HOUR_MS = 3_600_000L;
    /** Android boot count and elapsed realtime, never wall clock. Null means unavailable. */
    public record Clock(int bootCount, long elapsed) {
        public Clock { if (bootCount < 0 || elapsed < 0) throw new IllegalArgumentException("Invalid monotonic clock"); }
    }
    public interface Keys {
        Set<UUID> markers() throws Exception;
        void create(UUID marker) throws Exception;
        byte[] sign(UUID marker, byte[] transcript) throws Exception;
        void delete(UUID marker) throws Exception;
    }
    public interface Disk {
        Record read() throws Exception;
        boolean write(Record record) throws Exception;
    }
    public record Record(UUID marker, long revision, String scopeSha, boolean allow, byte[] proof,
                         Mode mode, int bootCount, long issuedElapsed) {
        /** Old restrictive/Ask records retain exactly their old transcript format. */
        public Record(UUID marker, long revision, String scopeSha, boolean allow, byte[] proof) {
            this(marker, revision, scopeSha, allow, proof, allow ? Mode.ASK : Mode.DENY, -1, -1);
        }
        public Record {
            Objects.requireNonNull(marker);
            Objects.requireNonNull(mode);
            if (revision < 1 || !validScope(scopeSha) || proof == null || proof.length != 32 ||
                    allow != (mode != Mode.DENY) || (mode == Mode.HOUR ?
                    bootCount < 0 || issuedElapsed < 0 : bootCount != -1 || issuedElapsed != -1))
                throw new IllegalArgumentException("Invalid TaskLocal authority record");
            proof = proof.clone();
        }
        @Override public byte[] proof() { return proof.clone(); }
        @Override public String toString() { return "TaskLocalAuthorityRecord(redacted)"; }
        boolean exact(Record r) {
            return r != null && marker.equals(r.marker) && revision == r.revision &&
                scopeSha.equals(r.scopeSha) && allow == r.allow && mode == r.mode &&
                bootCount == r.bootCount && issuedElapsed == r.issuedElapsed && MessageDigest.isEqual(proof, r.proof);
        }
    }
    private static final Object LOCK = new Object();
    private final Keys keys;
    private final Disk disk;
    private final BooleanSupplier ownerCurrent;
    public NovaTaskLocalDurableConsent(Keys keys, Disk disk, BooleanSupplier ownerCurrent) {
        this.keys = Objects.requireNonNull(keys);
        this.disk = Objects.requireNonNull(disk);
        this.ownerCurrent = Objects.requireNonNull(ownerCurrent);
    }
    private static boolean validScope(String scope) { return scope != null && scope.matches("[0-9a-f]{64}"); }
    private boolean live() { return ownerCurrent.getAsBoolean(); }
    private Record verified() throws Exception {
        if (!live()) return null;
        Record candidate = disk.read();
        if (candidate == null || !keys.markers().equals(Set.of(candidate.marker)) || !proofMatches(candidate) ||
                !live() || !candidate.exact(disk.read()) || !keys.markers().equals(Set.of(candidate.marker))) return null;
        return candidate;
    }
    public Status status(String currentScope) { return status(currentScope, null); }
    public Status status(String currentScope, Clock clock) {
        synchronized(LOCK) {
            try {
                if (!live()) return Status.UNAVAILABLE;
                if (disk.read() == null && keys.markers().isEmpty() && live() && disk.read() == null &&
                        keys.markers().isEmpty()) return Status.NO_SAVED_GRANT;
                Record record = verified();
                if (record == null) return Status.UNAVAILABLE;
                if (!validScope(currentScope) || !record.scopeSha.equals(currentScope)) return Status.UNAVAILABLE;
                return switch (record.mode) {
                    case DENY -> Status.DENY;
                    case ASK -> Status.ASK_ELIGIBLE;
                    case ALWAYS -> Status.ALWAYS_ALLOWED;
                    case HOUR -> clock != null && clock.bootCount == record.bootCount &&
                        clock.elapsed >= record.issuedElapsed && clock.elapsed - record.issuedElapsed < HOUR_MS
                        ? Status.HOUR_ALLOWED : Status.HOUR_EXPIRED;
                };
            } catch (Exception unavailable) { return Status.UNAVAILABLE; }
        }
    }
    /**
     * Always requires fresh exact current identity and explicit owner choice; restrictive writes
     * need no provider permission. A partial rotation is deliberately quarantined.
     * No existing marker may be silently discarded to repair ambiguity.
     */
    public boolean decide(String scope, boolean allow, boolean explicitOwnerChoice, BooleanSupplier currentReview) {
        return rotate(scope, allow ? Mode.ASK : Mode.DENY, null, false, explicitOwnerChoice, currentReview);
    }
    /** A verified Ask must exist before any longer-duration grant. */
    public boolean grant(String scope, Mode mode, Clock clock, boolean explicitOwnerChoice, BooleanSupplier currentReview) {
        if (mode != Mode.HOUR && mode != Mode.ALWAYS || mode == Mode.HOUR && clock == null) return false;
        return rotate(scope, mode, clock, false, explicitOwnerChoice, currentReview);
    }
    /** A duration never silently promotes or resets to Ask; owner must select it. */
    public boolean clearDurationToAsk(String scope, boolean explicitOwnerChoice, BooleanSupplier currentReview) {
        return rotate(scope, Mode.ASK, null, true, explicitOwnerChoice, currentReview);
    }
    private boolean rotate(String scope, Mode mode, Clock clock, boolean durationReset,
                           boolean explicitOwnerChoice, BooleanSupplier currentReview) {
        if (!explicitOwnerChoice || currentReview == null || !validScope(scope)) return false;
        synchronized(LOCK) {
            try {
                if (!live() || !currentReview.getAsBoolean()) return false;
                Record previous = verified();
                final Set<UUID> before;
                final long revision;
                if (previous == null) {
                    // Enrollment is restrictive; no absent/replayed legacy state creates Ask.
                    if (mode != Mode.DENY || disk.read() != null || !keys.markers().isEmpty()) return false;
                    before = Set.of(); revision = 1;
                } else {
                    if (previous.revision == Long.MAX_VALUE || !previous.scopeSha.equals(scope)) return false;
                    if (mode == Mode.ASK && (durationReset ?
                            previous.mode != Mode.HOUR && previous.mode != Mode.ALWAYS : previous.mode != Mode.DENY))
                        return false;
                    if ((mode == Mode.HOUR || mode == Mode.ALWAYS) && previous.mode != Mode.ASK) return false;
                    before = Set.of(previous.marker); revision = previous.revision + 1;
                }
                String binding = scope;
                if (!live() || !currentReview.getAsBoolean() || !keys.markers().equals(before)) return false;
                UUID marker = UUID.randomUUID();
                if (before.contains(marker)) return false;
                keys.create(marker);
                Set<UUID> staged = previous == null ? Set.of(marker) : Set.of(previous.marker, marker);
                if (!live() || !currentReview.getAsBoolean() || !keys.markers().equals(staged)) return false;
                int bootCount = mode == Mode.HOUR ? clock.bootCount : -1;
                long issuedElapsed = mode == Mode.HOUR ? clock.elapsed : -1;
                byte[] proof = sign(marker, revision, binding, mode, bootCount, issuedElapsed);
                Record next;
                try { next = new Record(marker, revision, binding, mode != Mode.DENY, proof, mode, bootCount, issuedElapsed); }
                finally { Arrays.fill(proof, (byte) 0); }
                if (!live() || !currentReview.getAsBoolean() || !disk.write(next) ||
                        !next.exact(disk.read()) || !proofMatches(next) || !keys.markers().equals(staged) ||
                        !live() || !currentReview.getAsBoolean()) return false;
                if (previous != null) keys.delete(previous.marker);
                if (!keys.markers().equals(Set.of(marker))) return false;
                return next.exact(verified());
            } catch (Exception unavailable) { return false; }
        }
    }
    private boolean proofMatches(Record record) throws Exception {
        byte[] actual = sign(record.marker, record.revision, record.scopeSha, record.mode, record.bootCount, record.issuedElapsed);
        try { return MessageDigest.isEqual(actual, record.proof); }
        finally { Arrays.fill(actual, (byte) 0); }
    }
    private byte[] sign(UUID marker, long revision, String binding, Mode mode, int bootCount, long issuedElapsed) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            boolean legacy = mode == Mode.DENY || mode == Mode.ASK;
            out.writeUTF(legacy ? "NovaOS:C03:TaskExactLocalRead:v1" : "NovaOS:C03:TaskExactLocalRead:duration:v2");
            out.writeLong(marker.getMostSignificantBits()); out.writeLong(marker.getLeastSignificantBits());
            out.writeLong(revision); out.writeUTF(binding);
            if (legacy) out.writeBoolean(mode == Mode.ASK);
            else { out.writeUTF(mode.name()); out.writeInt(bootCount); out.writeLong(issuedElapsed); }
        }
        byte[] transcript = buffer.toByteArray();
        try {
            byte[] result = keys.sign(marker, transcript);
            if (result == null || result.length != 32) throw new IllegalStateException("Invalid TaskLocal witness proof");
            return result;
        } finally { Arrays.fill(transcript, (byte) 0); }
    }
}
