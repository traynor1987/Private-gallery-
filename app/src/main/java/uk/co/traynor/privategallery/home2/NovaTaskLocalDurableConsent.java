package uk.co.traynor.privategallery.home2;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Separate Tasks Ask eligibility app-file replay witness, never an operation grant.
 * Enrollment requires a restrictive first record. No whole-device/keyring rollback guarantee. */
public final class NovaTaskLocalDurableConsent {
    public enum Status { NO_SAVED_GRANT, ASK_ELIGIBLE, DENY, UNAVAILABLE }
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
    public record Record(UUID marker, long revision, String scopeSha, boolean allow, byte[] proof) {
        public Record {
            Objects.requireNonNull(marker);
            if (revision < 1 || !validScope(scopeSha) || proof == null || proof.length != 32)
                throw new IllegalArgumentException("Invalid TaskLocal authority record");
            proof = proof.clone();
        }
        @Override public byte[] proof() { return proof.clone(); }
        @Override public String toString() { return "TaskLocalAuthorityRecord(redacted)"; }
        boolean exact(Record r) {
            return r != null && marker.equals(r.marker) && revision == r.revision &&
                scopeSha.equals(r.scopeSha) && allow == r.allow && MessageDigest.isEqual(proof, r.proof);
        }
    }
    private static final Object LOCK = new Object();
    private static final String EMPTY_SCOPE = "0".repeat(64);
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
    public Status status(String currentScope) {
        synchronized(LOCK) {
            try {
                if (!live()) return Status.UNAVAILABLE;
                if (disk.read() == null && keys.markers().isEmpty() && live() && disk.read() == null &&
                        keys.markers().isEmpty()) return Status.NO_SAVED_GRANT;
                Record record = verified();
                if (record == null) return Status.UNAVAILABLE;
                if (!validScope(currentScope) || !record.scopeSha.equals(currentScope)) return Status.UNAVAILABLE;
                return record.allow ? Status.ASK_ELIGIBLE : Status.DENY;
            } catch (Exception unavailable) { return Status.UNAVAILABLE; }
        }
    }
    /**
     * Always requires fresh exact current identity and explicit owner choice; restrictive writes
     * need no provider permission. A partial rotation is deliberately quarantined.
     * No existing marker may be silently discarded to repair ambiguity.
     */
    public boolean decide(String scope, boolean allow, boolean explicitOwnerChoice, BooleanSupplier currentReview) {
        if (!explicitOwnerChoice || currentReview == null || !validScope(scope)) return false;
        synchronized(LOCK) {
            try {
                if (!live() || !currentReview.getAsBoolean()) return false;
                Record previous = verified();
                final Set<UUID> before;
                final long revision;
                if (previous == null) {
                    // Enrollment is restrictive; no absent/replayed legacy state creates Ask.
                    if (allow || disk.read() != null || !keys.markers().isEmpty()) return false;
                    before = Set.of(); revision = 1;
                } else {
                    if (previous.revision == Long.MAX_VALUE || !previous.scopeSha.equals(scope) || (allow && previous.allow)) return false;
                    before = Set.of(previous.marker); revision = previous.revision + 1;
                }
                String binding = validScope(scope) ? scope : previous == null ? EMPTY_SCOPE : previous.scopeSha;
                if (!live() || !currentReview.getAsBoolean() || !keys.markers().equals(before)) return false;
                UUID marker = UUID.randomUUID();
                if (before.contains(marker)) return false;
                keys.create(marker);
                Set<UUID> staged = previous == null ? Set.of(marker) : Set.of(previous.marker, marker);
                if (!live() || !currentReview.getAsBoolean() || !keys.markers().equals(staged)) return false;
                byte[] proof = sign(marker, revision, binding, allow);
                Record next;
                try { next = new Record(marker, revision, binding, allow, proof); }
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
        byte[] actual = sign(record.marker, record.revision, record.scopeSha, record.allow);
        try { return MessageDigest.isEqual(actual, record.proof); }
        finally { Arrays.fill(actual, (byte) 0); }
    }
    private byte[] sign(UUID marker, long revision, String binding, boolean allow) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeUTF("NovaOS:C03:TaskExactLocalRead:v1");
            out.writeLong(marker.getMostSignificantBits()); out.writeLong(marker.getLeastSignificantBits());
            out.writeLong(revision); out.writeUTF(binding); out.writeBoolean(allow);
        }
        byte[] transcript = buffer.toByteArray();
        try {
            byte[] result = keys.sign(marker, transcript);
            if (result == null || result.length != 32) throw new IllegalStateException("Invalid TaskLocal witness proof");
            return result;
        } finally { Arrays.fill(transcript, (byte) 0); }
    }
}
