package uk.co.traynor.privategallery.core.brain;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Process-lifetime fail-closed watermark for the local memory namespace.
 * Not a durable/hardware or multiprocess rollback anchor. A process restart
 * forgets every observation. No owner records or raw digests are retained.
 */
final class PrimaryMemoryRuntimeAnchor {
    private final int capacity;
    private final Map<String, Mark> marks = new HashMap<>();
    private final SecretKeySpec key;
    private record Mark(long revision, UUID consent, boolean enabled, byte[] tag) {}

    PrimaryMemoryRuntimeAnchor(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("Invalid scope capacity");
        this.capacity = capacity;
        byte[] seed = new byte[32];
        new SecureRandom().nextBytes(seed);
        try { key = new SecretKeySpec(seed, "HmacSHA256"); }
        finally { Arrays.fill(seed, (byte) 0); }
    }
    private static boolean valid(String scope, long revision, UUID consent, byte[] snapshot) {
        return scope != null && !scope.isBlank() && revision > 0 && consent != null
                && (consent.getMostSignificantBits() != 0L || consent.getLeastSignificantBits() != 0L)
                && snapshot != null && snapshot.length > 0;
    }
    /** Quarantine a known occupied but unreadable namespace without replacing valid observations. */
    synchronized void markPresent(String scope) {
        if (canInitialize(scope)) marks.put(scope, new Mark(0, null, false, null));
    }
    synchronized boolean canInitialize(String scope) {
        return scope != null && !scope.isBlank() && !marks.containsKey(scope) && marks.size() < capacity;
    }
    synchronized boolean observe(String scope, long revision, UUID consent, boolean enabled, byte[] snapshot) {
        if (!valid(scope, revision, consent, snapshot)) return false;
        Mark previous = marks.get(scope);
        if (previous == null) {
            if (!canInitialize(scope)) return false;
            marks.put(scope, new Mark(revision, consent, enabled, tag(revision, consent, enabled, snapshot)));
            return true;
        }
        if (previous.revision != revision || !previous.consent.equals(consent) || previous.enabled != enabled) return false;
        byte[] candidate = tag(revision, consent, enabled, snapshot);
        try { return MessageDigest.isEqual(previous.tag, candidate); }
        finally { Arrays.fill(candidate, (byte) 0); }
    }

    /** Reserve before disk I/O. An uncertain/failed write cannot reopen the old snapshot. */
    synchronized boolean reserve(String scope, long expected, long next, UUID consent, boolean enabled, byte[] snapshot) {
        if (!valid(scope, next, consent, snapshot) || expected < 0 || expected == Long.MAX_VALUE || next != expected + 1)
            return false;
        Mark previous = marks.get(scope);
        if (expected == 0) {
            if (!enabled || !canInitialize(scope)) return false;
        } else if (previous == null || previous.revision != expected || !previous.enabled || !previous.consent.equals(consent)) {
            return false;
        }
        Mark mark = new Mark(next, consent, enabled, tag(next, consent, enabled, snapshot));
        marks.put(scope, mark);
        if (previous != null) Arrays.fill(previous.tag, (byte) 0);
        return true;
    }
    private byte[] tag(long revision, UUID consent, boolean enabled, byte[] snapshot) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update(ByteBuffer.allocate(25).putLong(revision).putLong(consent.getMostSignificantBits())
                    .putLong(consent.getLeastSignificantBits()).put((byte) (enabled ? 1 : 0)).array());
            return mac.doFinal(snapshot);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Memory watermark unavailable", failure);
        }
    }
}
