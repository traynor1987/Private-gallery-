package uk.co.traynor.privategallery.core.brain;

import java.io.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Synthetic C02 encrypted outbox witness. A separate key namespace can reject
 * ordinary app-file replay across process restart while its keyring survives.
 * NOT hardware rollback resistance, whole-device snapshot resistance, remote
 * authorization or consent. Crash ambiguity deliberately quarantines a scope.
 */
final class PrimaryMemoryDurableWitness {
    static final int MAX_PAYLOAD = 300 * 1024;
    private static final Object LOCK = new Object();

    interface Keys {
        Set<UUID> markers() throws Exception;
        void create(UUID marker) throws Exception;
        byte[] sign(UUID marker, byte[] message) throws Exception;
        void delete(UUID marker) throws Exception;
    }
    interface Disk {
        Record read() throws Exception;
        boolean write(Record record) throws Exception;
    }

    record Record(UUID marker, long revision, boolean retired, byte[] payload, byte[] proof) {
        Record {
            if (marker == null || revision <= 0 || payload == null || payload.length > MAX_PAYLOAD
                    || proof == null || proof.length != 32) throw new IllegalArgumentException("Invalid outbox witness record");
            payload = payload.clone();
            proof = proof.clone();
        }
        @Override public byte[] payload() { return payload.clone(); }
        @Override public byte[] proof() { return proof.clone(); }
        @Override public String toString() { return "MemoryWitnessRecord[redacted]"; }
        boolean exact(Record other) {
            return other != null && marker.equals(other.marker) && revision == other.revision
                && retired == other.retired && MessageDigest.isEqual(payload, other.payload)
                && MessageDigest.isEqual(proof, other.proof);
        }
    }

    private final Keys keys;
    private final Disk disk;
    private final BooleanSupplier live;
    PrimaryMemoryDurableWitness(Keys keys, Disk disk, BooleanSupplier live) {
        this.keys = keys; this.disk = disk; this.live = live;
    }

    private boolean allowed() { return live.getAsBoolean(); }

    /** Does not create storage, key or grants. Missing/ambiguous/corrupt is indistinguishable from denial. */
    Record read() {
        synchronized (LOCK) {
            try { return checkedRead(); }
            catch (Exception unavailable) { return null; }
        }
    }
    private Record checkedRead() throws Exception {
        if (!allowed()) return null;
        Record value = disk.read();
        if (value == null || !keys.markers().equals(Set.of(value.marker())) || !matchesProof(value)
            || !allowed() || !keys.markers().equals(Set.of(value.marker()))) return null;
        // A concurrent externally supplied disk adapter is not an authority;
        // require the same exact commit before disclosing its opaque payload.
        return value.exact(disk.read()) && allowed() && keys.markers().equals(Set.of(value.marker())) ? value : null;
    }

    Record initialize(byte[] payload, boolean explicitApproval) {
        return advance(null, payload, false, explicitApproval);
    }
    Record replace(Record expected, byte[] payload, boolean explicitApproval) {
        if (expected == null) return null;
        return advance(expected, payload, false, explicitApproval);
    }
    Record retire(Record expected, byte[] metadataOnly, boolean explicitApproval) {
        if (expected == null) return null;
        return advance(expected, metadataOnly, true, explicitApproval);
    }
    private Record advance(Record expected, byte[] payload, boolean retired, boolean explicitApproval) {
        if (!explicitApproval || payload == null || payload.length > MAX_PAYLOAD) return null;
        byte[] owned = payload.clone();
        synchronized (LOCK) {
            try {
                if (!allowed()) return null;
                final long next;
                final Set<UUID> before;
                if (expected == null) {
                    if (retired || disk.read() != null || !keys.markers().isEmpty()) return null;
                    next = 1; before = Set.of();
                } else {
                    Record actual = checkedRead();
                    if (!expected.exact(actual) || actual.retired() || actual.revision() == Long.MAX_VALUE) return null;
                    next = actual.revision() + 1;
                    before = Set.of(actual.marker());
                }
                if (!allowed() || !keys.markers().equals(before)) return null;
                UUID marker = UUID.randomUUID();
                if (before.contains(marker)) return null;
                keys.create(marker);
                // There is intentionally no cleanup on failure beyond this point.
                // Two keys (or a key with no file) block any replay/reinit after restart.
                Set<UUID> staged = expected == null ? Set.of(marker) : Set.of(expected.marker(), marker);
                if (!keys.markers().equals(staged) || !allowed()) return null;
                byte[] proof = sign(marker, next, retired, owned);
                Record value;
                try { value = new Record(marker, next, retired, owned, proof); }
                finally { Arrays.fill(proof, (byte) 0); }
                if (!allowed() || !disk.write(value) || !value.exact(disk.read()) || !matchesProof(value)
                    || !keys.markers().equals(staged) || !allowed()) return null;
                // The new encrypted snapshot is durable before the old key is destroyed.
                // If both aliases remain, callers cannot use either candidate. If deletion
                // completed despite an error, only the new proven record may reopen.
                if (expected != null) keys.delete(expected.marker());
                if (!keys.markers().equals(Set.of(marker))) return null;
                Record checked = checkedRead();
                return value.exact(checked) ? checked : null;
            } catch (Exception unavailable) {
                return null;
            } finally { Arrays.fill(owned, (byte) 0); }
        }
    }

    private boolean matchesProof(Record value) throws Exception {
        byte[] proof = sign(value.marker(), value.revision(), value.retired(), value.payload);
        try { return MessageDigest.isEqual(value.proof, proof); }
        finally { Arrays.fill(proof, (byte) 0); }
    }
    private byte[] sign(UUID marker, long revision, boolean retired, byte[] payload) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeUTF("NovaOS:C02:outbox-witness:v1");
            out.writeLong(marker.getMostSignificantBits()); out.writeLong(marker.getLeastSignificantBits());
            out.writeLong(revision); out.writeBoolean(retired); out.writeInt(payload.length); out.write(payload);
        }
        byte[] transcript = buffer.toByteArray();
        try {
            byte[] result = keys.sign(marker, transcript);
            if (result == null || result.length != 32) throw new IOException("Invalid witness proof");
            return result;
        } finally { Arrays.fill(transcript, (byte) 0); }
    }
}
