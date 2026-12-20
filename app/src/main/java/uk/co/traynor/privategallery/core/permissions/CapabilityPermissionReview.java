package uk.co.traynor.privategallery.core.permissions;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Unwired, review-only C03 UI contract. Never reads data, grants permissions,
 * calls LocalCapabilityPolicy.decide or establishes a dispatch authority.
 * The trusted host supplies the current authenticated owner and fresh local
 * identity/status snapshot. No app/account/provider status may come from UI inputs.
 */
public final class CapabilityPermissionReview implements AutoCloseable {
    public enum AndroidStatus { GRANTED, NOT_REQUIRED, DENIED, UNKNOWN }
    public enum Result { REVIEW_RECORDED_NO_GRANT, REFUSED }
    private static final long REVIEW_TTL = 60_000L;
    public record Snapshot(LocalCapabilityPolicy.Scope scope, String identityRevision,
                           AndroidStatus androidStatus, boolean protectedAccessAllowed,
                           boolean requiredReviewSatisfied, boolean localOnly) {
        public Snapshot {
            Objects.requireNonNull(scope);
            Objects.requireNonNull(androidStatus);
            if (identityRevision == null || !identityRevision.matches("[A-Za-z0-9_-]{1,128}"))
                throw new IllegalArgumentException("Missing verified identity revision");
        }
        @Override public String toString() { return "CapabilityReviewSnapshot(redacted)"; }
    }
    public static final class Review {
        private final CapabilityPermissionReview owner;
        private final Snapshot snapshot;
        private final LocalCapabilityPolicy.Choice choice;
        private final long duration;
        private final long expires;
        private Review(CapabilityPermissionReview owner, Snapshot snapshot,
                       LocalCapabilityPolicy.Choice choice, long duration, long expires) {
            this.owner = owner; this.snapshot = snapshot; this.choice = choice;
            this.duration = duration; this.expires = expires;
        }
        public Snapshot snapshot() { return snapshot; }
        public LocalCapabilityPolicy.Choice choice() { return choice; }
        public long durationMillis() { return duration; }
        public String impact() {
            return switch (choice) {
                case ASK -> "Review request each time; no automatic access.";
                case DENY -> "Refuse this capability; Android settings remain separate.";
                case ALLOW_THIS_TIME -> "Proposed local read only, one operation; never an Android grant.";
                case SCOPED_ALLOW -> "Proposed session-limited local reads; not permanent Always allow.";
            };
        }
        @Override public String toString() { return "CapabilityPermissionReview(redacted)"; }
    }
    private final LocalCapabilityPolicy.Space space;
    private final BooleanSupplier liveOwner;
    private final Supplier<Snapshot> liveScope;
    private long lastTime;
    private boolean closed;
    private Review pending;
    public CapabilityPermissionReview(LocalCapabilityPolicy.Space space, BooleanSupplier liveOwner,
                                      Supplier<Snapshot> liveScope, long now) {
        this.space = Objects.requireNonNull(space);
        this.liveOwner = Objects.requireNonNull(liveOwner);
        this.liveScope = Objects.requireNonNull(liveScope);
        if (now < 0) throw new IllegalArgumentException("Invalid elapsed time");
        lastTime = now;
    }
    public LocalCapabilityPolicy.Space space() { return space; }
    private boolean available(long now) {
        if (closed) return false;
        if (now < lastTime) { close(); return false; }
        lastTime = now;
        try { if (liveOwner.getAsBoolean()) return true; }
        catch (RuntimeException ignored) {}
        close(); // retired owner never becomes live again
        return false;
    }
    private Snapshot snapshot() {
        try { return liveScope.get(); }
        catch (RuntimeException ignored) { return null; }
    }
    private static boolean eligible(Snapshot s, LocalCapabilityPolicy.Choice choice, long duration) {
        if (s == null || choice == null) return false;
        switch (s.scope().capability()) {
            case LOCAL_TASK_READ, LOCAL_CONTACT_READ, LOCAL_CALENDAR_READ: break;
            default: return false;
        }
        if (choice == LocalCapabilityPolicy.Choice.ASK || choice == LocalCapabilityPolicy.Choice.DENY)
            return duration == 0;
        if (!s.localOnly() || !s.protectedAccessAllowed() || !s.requiredReviewSatisfied() ||
                (s.androidStatus() != AndroidStatus.GRANTED && s.androidStatus() != AndroidStatus.NOT_REQUIRED))
            return false;
        long ceiling = choice == LocalCapabilityPolicy.Choice.ALLOW_THIS_TIME ? 900_000L : 86_400_000L;
        return duration > 0 && duration <= ceiling;
    }
    /** Opens a review, never a grant. One pending challenge per authenticated owner. */
    public synchronized Review open(LocalCapabilityPolicy.Scope requestedScope, LocalCapabilityPolicy.Choice choice,
                                    long duration, long now) {
        pending = null; // never silently reuse a previously visible challenge
        if (!available(now) || now > Long.MAX_VALUE - REVIEW_TTL) return null;
        Snapshot s = snapshot();
        if (!eligible(s, choice, duration) || !s.scope().equals(requestedScope) || !available(now)) return null;
        pending = new Review(this, s, choice, duration, now + REVIEW_TTL);
        return pending;
    }
    /**
     * Explicit review action, single use. This result cannot be converted automatically
     * into a LocalCapabilityPolicy decision; it records only review validation.
     */
    public synchronized Result confirm(Review review, boolean ownerClickedConfirm, long now) {
        if (review == null || review.owner != this || review != pending) return Result.REFUSED;
        pending = null;
        if (!ownerClickedConfirm || !available(now) || now >= review.expires) return Result.REFUSED;
        Snapshot current = snapshot();
        if (!review.snapshot.equals(current) || !eligible(current, review.choice, review.duration) || !available(now))
            return Result.REFUSED;
        return Result.REVIEW_RECORDED_NO_GRANT;
    }
    public synchronized void cancel() { pending = null; }
    @Override public synchronized void close() { closed = true; pending = null; }
}
