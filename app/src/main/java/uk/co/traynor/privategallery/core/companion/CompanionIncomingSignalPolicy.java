package uk.co.traynor.privategallery.core.companion;

/** Volatile single marker, scoped to the exact visible-surface lease at capture receipt.
 * No text, count, durable queue or replay. Source ID is private to the current-source verifier.
 */
public final class CompanionIncomingSignalPolicy {
    public static final long TTL_MS = 30_000L;
    public static final class Lease { private Lease() {} }
    public static final class Capture {
        private final Lease lease;
        private final long started;
        private boolean offered;
        private Capture(Lease lease, long started) { this.lease = lease; this.started = started; }
    }
    public static final class Candidate {
        private final String sourceId;
        private final long started;
        private boolean unavailable;
        private boolean assessedForDisplay;
        private Candidate(String sourceId, long started) { this.sourceId = sourceId; this.started = started; }
        String sourceId() { return sourceId; }
    }
    private Lease active;
    private Candidate pending;
    public synchronized Lease open(boolean allowed) {
        active = allowed ? new Lease() : null;
        pending = null;
        return active;
    }
    public synchronized void close(Lease lease) {
        if (lease == active) { active = null; pending = null; }
    }
    public synchronized void revoke() { active = null; pending = null; }
    public synchronized boolean current(Lease lease) { return lease != null && active == lease; }
    public synchronized Capture capture(long now, boolean allowed) {
        if (!allowed || active == null || now < 0) return null;
        return new Capture(active, now);
    }
    public synchronized boolean accepts(Capture capture,long now,boolean allowed) {
        return allowed && capture != null && !capture.offered && active == capture.lease && fresh(capture.started,now);
    }
    public synchronized boolean offer(Capture capture,String exactSourceId,long now,boolean allowed,
            boolean newlyDurable, boolean eligible) {
        if (!accepts(capture,now,allowed) || !newlyDurable || !eligible ||
                exactSourceId == null || exactSourceId.isBlank()) return false;
        // One generic marker; never accumulate a count or refresh the same pending event.
        if (pending != null && fresh(pending.started,now)) return false;
        capture.offered = true;
        pending = new Candidate(exactSourceId,capture.started);
        return true;
    }
    private static boolean fresh(long started,long now) { return now >= started && now - started < TTL_MS; }
    public synchronized Candidate candidate(Lease lease,long now,boolean allowed) {
        if (!current(lease)) return null;
        if (!allowed) { close(lease); return null; }
        if (pending != null && !fresh(pending.started,now)) pending = null;
        return pending;
    }
    /** A pre-claim outage can amend only the currently retained exact marker. No
     * queue, history, replay or new candidate is created by transport outcomes. */
    public synchronized void markUnavailable(String exactSourceId, long now) {
        if (pending != null && fresh(pending.started,now) && pending.sourceId.equals(exactSourceId))
            pending.unavailable = true;
    }
    public synchronized boolean unavailable(Lease lease, Candidate expected, long now, boolean allowed) {
        return expected != null && candidate(lease,now,allowed) == expected && expected.unavailable;
    }
    public synchronized boolean verify(Lease lease,Candidate expected,long now,boolean allowed,boolean eligible) {
        if (expected == null || candidate(lease,now,allowed) != expected) return false;
        if (!eligible) { pending = null; return false; }
        return true;
    }
    /** Only a marker previously checked by the current visible host can be acted on.
     * A new arrival in the same lease must pass its own check first. */
    public synchronized boolean presented(Lease lease,Candidate expected,long now,boolean allowed) {
        if (!verify(lease,expected,now,allowed,true)) return false;
        expected.assessedForDisplay = true;
        return true;
    }
    public synchronized Candidate displayed(Lease lease,long now,boolean allowed) {
        Candidate live = candidate(lease,now,allowed);
        return live != null && live.assessedForDisplay ? live : null;
    }
    public synchronized boolean consume(Lease lease,Candidate expected,long now,boolean allowed,boolean eligible) {
        if (!verify(lease,expected,now,allowed,eligible)) return false;
        pending = null;
        return true;
    }
}
