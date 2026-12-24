package uk.co.traynor.privategallery.core.photointelligence;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * One foreground Device-to-Primary transfer only. Not a Primary session or a
 * persisted grant. Creation requires the existing Primary PIN envelope to be
 * independently unlocked by the caller. Never retains the supplied key array.
 */
public final class PhotoPrimaryDestinationGrant implements AutoCloseable {
    private static final long MAX_MILLIS = 5 * 60 * 1000;
    private final LongSupplier clock;
    private final BooleanSupplier reviewCurrent;
    private final long issuedAt;
    private byte[] key;
    private boolean consumed, retired;
    private long lastObserved;

    public PhotoPrimaryDestinationGrant(byte[] verifiedKey, LongSupplier clock, BooleanSupplier reviewCurrent) {
        Objects.requireNonNull(verifiedKey);
        try {
            this.clock = Objects.requireNonNull(clock);
            this.reviewCurrent = Objects.requireNonNull(reviewCurrent);
            issuedAt = clock.getAsLong();
            lastObserved = issuedAt;
            if (verifiedKey.length != 32 || issuedAt < 0 || !reviewCurrent.getAsBoolean())
                throw new IllegalArgumentException("Destination unavailable");
            key = verifiedKey.clone();
        } finally { Arrays.fill(verifiedKey, (byte)0); }
    }
    public synchronized boolean current() {
        if (retired) return false;
        try {
            long now = clock.getAsLong();
            if (now < lastObserved || now - issuedAt >= MAX_MILLIS || !reviewCurrent.getAsBoolean()) {
                close(); return false;
            }
            lastObserved = now;
            return true;
        } catch (RuntimeException failure) { close(); return false; }
    }
    /** Exactly one worker-owned key copy. The worker must wipe it in finally. */
    public synchronized byte[] claim() {
        if (!current() || consumed || key == null) throw new IllegalStateException("Destination unavailable");
        consumed = true;
        byte[] copy = key;
        key = null;
        return copy;
    }
    public synchronized boolean unclaimed() { return current() && !consumed; }
    @Override public synchronized void close() {
        retired = true;
        if (key != null) { Arrays.fill(key, (byte)0); key = null; }
    }
}
