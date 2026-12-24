package uk.co.traynor.privategallery.core.gallery;

/** One presentation-only operation at a time. It grants no storage or deletion authority. */
public final class GalleryTransferUiLease {
    private long generation;
    private long active;
    private boolean closed;
    public synchronized long begin() {
        if (closed || active != 0L) return 0L;
        active = ++generation;
        return active;
    }
    public synchronized boolean current(long token) {
        return !closed && token != 0L && active == token;
    }
    public synchronized boolean complete(long token) {
        if (!current(token)) return false;
        active = 0L;
        return true;
    }
    public synchronized void retire() { active=0L; }
    public synchronized void close() { closed=true;active=0L; }
}
