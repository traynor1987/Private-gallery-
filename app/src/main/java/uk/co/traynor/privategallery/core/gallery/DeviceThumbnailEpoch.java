package uk.co.traynor.privategallery.core.gallery;

import java.util.function.Supplier;

/** The eviction and admission of a decoded thumbnail share the same epoch lock. */
final class DeviceThumbnailEpoch {
    private long epoch;
    synchronized long snapshot() { return epoch; }
    synchronized boolean current(long expected) { return epoch == expected; }
    synchronized void retire(Runnable evict) {
        epoch++;
        evict.run();
    }
    synchronized <T> T ifCurrent(long expected, Supplier<T> action) {
        return epoch == expected ? action.get() : null;
    }
}
