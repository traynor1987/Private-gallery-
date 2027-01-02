package uk.co.traynor.privategallery.core.companion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;

/** Bounded volatile candidates for the exact admitted surface/foreground-service lease at capture receipt.
 * No text, persistent state or displayed count. Source IDs stay in the verifier.
 * Only one checked candidate can be presented; never replace an actionable card mid-lease.
 */
public final class CompanionIncomingSignalPolicy {
    public static final long TTL_MS = 30_000L;
    public static final int MAX_CANDIDATES = 8;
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
        private Capture admission;
        private Candidate(String sourceId, long started, Capture admission) {
            this.sourceId = sourceId; this.started = started; this.admission = admission;
        }
        String sourceId() { return sourceId; }
    }
    private Lease active;
    private final Deque<Candidate> pending = new ArrayDeque<>();
    private final java.util.LinkedHashSet<String> restorationSuppressed = new java.util.LinkedHashSet<>();
    public synchronized Lease open(boolean allowed) {
        active = allowed ? new Lease() : null;
        pending.clear(); restorationSuppressed.clear();
        return active;
    }
    public synchronized void close(Lease lease) {
        if (lease == active) { active = null; pending.clear(); restorationSuppressed.clear(); }
    }
    public synchronized void revoke() { active = null; pending.clear(); restorationSuppressed.clear(); }
    public synchronized boolean current(Lease lease) { return lease != null && active == lease; }
    public synchronized Capture capture(long now, boolean allowed) {
        return capture(active, now, allowed);
    }
    /** A worker may validate only the lease whose live admission it actually checked. */
    public synchronized Capture capture(Lease expected,long now,boolean allowed) {
        if (!allowed || !current(expected) || now < 0) return null;
        return new Capture(expected, now);
    }
    /** Approved outside-app transition: do not replay a previously actionable card.
     * Only unpresented exact candidates keep their original receipt deadlines.
     * A changed/denied lease cannot inherit an event from an old surface. */
    public synchronized boolean retainUnpresented(Lease lease,long now,boolean allowed) {
        if (!current(lease)) return false;
        if (!allowed) { close(lease); return false; }
        expire(now);
        for (Candidate candidate : pending) if (candidate.assessedForDisplay) suppressRestoration(candidate.sourceId());
        pending.removeIf(candidate -> candidate.assessedForDisplay);
        return true;
    }
    public synchronized boolean accepts(Capture capture,long now,boolean allowed) {
        return allowed && capture != null && !capture.offered && active == capture.lease && fresh(capture.started,now);
    }
    private static boolean fresh(long started,long now) { return now >= started && now - started < TTL_MS; }
    private void expire(long now) { pending.removeIf(candidate -> !fresh(candidate.started, now)); }

    public synchronized boolean offer(Capture capture,String exactSourceId,long now,boolean allowed,
            boolean newlyDurable, boolean eligible) {
        return exactSourceId != null && offerAll(capture, List.of(exactSourceId), now, allowed, newlyDurable, eligible);
    }

    /** Every ID must independently pass the existing store admission before this call.
     * One capture receipt may offer several messages from a single MessagingStyle notification,
     * but can never be reused, extend the lifetime, or evict a currently actionable card.
     */
    public synchronized boolean offerAll(Capture capture, Collection<String> exactSourceIds,long now,boolean allowed,
            boolean newlyDurable, boolean eligible) {
        return offerAll(capture, exactSourceIds, now, allowed, newlyDurable, eligible, false);
    }
    /** Register admitted exact source IDs before the independent analysis scheduler can report
     * a result. Hold the card from verification until scheduler admission has finished. */
    public synchronized boolean offerAwaitingAdmission(Capture capture, Collection<String> exactSourceIds,
            long now, boolean allowed, boolean newlyDurable, boolean eligible) {
        return offerAll(capture, exactSourceIds, now, allowed, newlyDurable, eligible, true);
    }
    private boolean offerAll(Capture capture, Collection<String> exactSourceIds,long now,boolean allowed,
            boolean newlyDurable, boolean eligible, boolean awaitingAdmission) {
        if (!accepts(capture,now,allowed) || !newlyDurable || !eligible || exactSourceIds == null) return false;
        expire(now);
        boolean added = false;
        for (String id : exactSourceIds) {
            if (pending.size() >= MAX_CANDIDATES) break;
            if (id == null || id.isBlank() || pending.stream().anyMatch(c -> c.sourceId.equals(id))) continue;
            pending.addLast(new Candidate(id,capture.started,awaitingAdmission ? capture : null));
            added = true;
        }
        if (added) capture.offered = true;
        return added;
    }

    /** A current owner-authorized projection may supply exact unread receipt IDs.
     * Existing candidates retain their deadlines and evaluated action identity. */
    public synchronized boolean restorePending(Lease lease, Collection<String> exactIds, long now, boolean allowed) {
        if (!allowed || !current(lease)) return false;
        if (exactIds == null) return false;
        List<String> remaining = new ArrayList<>();
        for (String id : exactIds) if (!restorationSuppressed.contains(id)) remaining.add(id);
        // Already admitted by the durable receipt transaction, not awaiting a scheduler.
        return offerAll(capture(lease, now, true), remaining, now, true, true, true, false);
    }

    /** Does not add or refresh a marker. An early exact worker outage is retained only
     * while the original admitted capture remains in its original visible lease. */
    public synchronized void finishAdmission(Capture capture,long now,boolean allowed) {
        expire(now);
        if (capture == null || active != capture.lease) return;
        if (!allowed) {
            pending.removeIf(candidate -> candidate.admission == capture);
            return;
        }
        for (Candidate candidate : pending) {
            if (candidate.admission == capture) candidate.admission = null;
        }
    }

    public synchronized Candidate candidate(Lease lease,long now,boolean allowed) {
        if (!current(lease)) return null;
        if (!allowed) { close(lease); return null; }
        expire(now);
        Candidate head = pending.peekFirst();
        return head != null && head.admission == null ? head : null;
    }
    /** A snapshot for private verification only, not a displayed count or source list. */
    public synchronized List<Candidate> candidates(Lease lease,long now,boolean allowed) {
        candidate(lease,now,allowed);
        if (!current(lease) || !allowed) return List.of();
        List<Candidate> ready = new ArrayList<>();
        for (Candidate candidate : pending) if (candidate.admission == null) ready.add(candidate);
        return ready;
    }
    /** A pre-claim outage can amend only a fresh retained exact marker. */
    public synchronized void markUnavailable(String exactSourceId,long now) {
        expire(now);
        for (Candidate item : pending) if (item.sourceId.equals(exactSourceId)) item.unavailable = true;
    }
    public synchronized boolean unavailable(Lease lease,Candidate expected,long now,boolean allowed) {
        return expected != null && verifyQueued(lease,expected,now,allowed,true) && expected.unavailable;
    }

    /** Verify membership of an unpresented candidate before inspecting its generic status.
     * Loss of exact source eligibility removes only that candidate.
     */
    public synchronized boolean verifyQueued(Lease lease,Candidate expected,long now,boolean allowed,boolean eligible) {
        candidate(lease,now,allowed);
        if (expected == null || expected.admission != null || !current(lease) || !allowed || !pending.contains(expected)) return false;
        if (!eligible) { pending.remove(expected); return false; }
        return true;
    }

    /** Only a non-actionable head may be bypassed by a later verified result.
     * The renderer still receives one generic marker; it never sees the queued IDs.
     */
    public synchronized boolean selectUnpresented(Lease lease,Candidate expected,long now,boolean allowed) {
        if (!verifyQueued(lease,expected,now,allowed,true)) return false;
        Candidate first = pending.peekFirst();
        if (first == expected) return true;
        if (first.assessedForDisplay) return false;
        pending.remove(expected);
        pending.addFirst(expected);
        return true;
    }

    public synchronized boolean verify(Lease lease,Candidate expected,long now,boolean allowed,boolean eligible) {
        if (expected == null || candidate(lease,now,allowed) != expected) return false;
        return verifyQueued(lease,expected,now,allowed,eligible);
    }
    /** Only a marker previously checked by the current visible host can be acted on.
     * A new arrival in the same lease must pass its own check first.
     */
    public synchronized boolean presented(Lease lease,Candidate expected,long now,boolean allowed) {
        if (!verify(lease,expected,now,allowed,true)) return false;
        expected.assessedForDisplay = true;
        return true;
    }
    public synchronized Candidate displayed(Lease lease,long now,boolean allowed) {
        Candidate live = candidate(lease,now,allowed);
        return live != null && live.assessedForDisplay ? live : null;
    }
    /** A renderer must act on the exact candidate whose UI it actually published,
     * even if a later refresh has already verified a different marker. */
    public synchronized boolean matchesDisplayed(Lease lease,Candidate rendered,long now,boolean allowed) {
        return rendered != null && displayed(lease,now,allowed) == rendered;
    }
    public synchronized boolean consume(Lease lease,Candidate expected,long now,boolean allowed,boolean eligible) {
        if (!verify(lease,expected,now,allowed,eligible)) return false;
        pending.removeFirst();
        suppressRestoration(expected.sourceId());
        return true;
    }
    private void suppressRestoration(String id) {
        restorationSuppressed.add(id);
        if (restorationSuppressed.size() > CompanionPendingReceiptPolicy.MAX_PENDING)
            restorationSuppressed.remove(restorationSuppressed.iterator().next());
    }
    /** A verified lower-concern non-reminder is not an attention event. Do not let it block
     * another incoming marker, but do not manufacture presentation authority for its successor. */
    public synchronized boolean retireQuiet(Lease lease,Candidate expected,long now,boolean allowed) {
        if (!verifyQueued(lease,expected,now,allowed,true)) return false;
        pending.remove(expected);
        return true;
    }
}

