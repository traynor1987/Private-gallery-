package uk.co.traynor.privategallery.core.permissions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Unwired, volatile C03 candidate. A decision/ticket is not Android permission,
 * data access or dispatch authority. Real authenticated proofs and atomic data
 * boundary integration are still required before any caller may use it.
 */
public final class LocalCapabilityPolicy {
    public enum Space { PRIMARY, HIDDEN }
    public enum Capability {
        LOCAL_TASK_READ, LOCAL_CONTACT_READ, LOCAL_CALENDAR_READ,
        CLOUD_DISCLOSURE, MESSAGE_SEND, DELETE, SPEND, HEALTH_READ, FILE_READ,
        APP_UNLOCK, CAMERA_CAPTURE, CHANGE_PROTECTION
    }
    public enum Choice { ASK, DENY, ALLOW_THIS_TIME, SCOPED_ALLOW }
    public enum Event { ASK, DENIED, OPTED_IN, CLAIMED, CONSUMED, REVOKED, CANCELLED, EXPIRED }
    // Intentionally exclude writes, protected exports, health/files and all external operations.
    private static final EnumSet<Capability> ELIGIBLE = EnumSet.of(
            Capability.LOCAL_TASK_READ, Capability.LOCAL_CONTACT_READ, Capability.LOCAL_CALENDAR_READ);
    private static final int MAX_RULES = 128, MAX_AUDIT = 64;
    private static final long ONCE_MAX = 15 * 60_000L, SCOPED_MAX = 24 * 60 * 60_000L, CLAIM_MAX = 30_000L;

    private static void requireId(String value) {
        // Only authenticated opaque identifiers from future trusted resolvers, never display labels.
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,128}"))
            throw new IllegalArgumentException("Invalid opaque identity");
    }
    public record Session(Space space, String profileId, String sessionId) {
        public Session {
            Objects.requireNonNull(space);
            requireId(profileId);
            requireId(sessionId);
        }
        @Override public String toString() { return "CapabilitySession(redacted)"; }
    }
    public record Scope(String applicationId, String accountId, String providerId, Capability capability) {
        public Scope {
            requireId(applicationId);
            requireId(accountId);
            requireId(providerId);
            Objects.requireNonNull(capability);
        }
        @Override public String toString() { return "CapabilityScope(redacted)"; }
    }
    // Must be freshly resolved at each check. No caller/dispatcher is connected in this patch.
    public record Proof(Session session, Scope scope, boolean authenticated, boolean androidAllowed,
                        boolean protectionsPermit, boolean requiredReviewSatisfied,
                        boolean localNonDisclosure) {
        @Override public String toString() { return "CapabilityProof(redacted)"; }
    }
    public record Audit(Event event, Capability capability) {}

    public static final class Ticket {
        private final Scope scope;
        private final Rule rule;
        private final long expires;
        private Ticket(Scope scope, Rule rule, long expires) {
            this.scope = scope; this.rule = rule; this.expires = expires;
        }
        @Override public String toString() { return "CapabilityTicket(redacted)"; }
    }
    private static final class Rule {
        final Choice choice;
        final long expires;
        Ticket outstanding;
        Rule(Choice choice, long expires) { this.choice = choice; this.expires = expires; }
    }

    private final Session session;
    private final Map<Scope, Rule> rules = new HashMap<>();
    private final ArrayDeque<Audit> audit = new ArrayDeque<>();
    private boolean closed;
    private long lastElapsed;
    public LocalCapabilityPolicy(Session session, long elapsedNow) {
        this.session = Objects.requireNonNull(session);
        if (elapsedNow < 0) throw new IllegalArgumentException("Invalid elapsed time");
        lastElapsed = elapsedNow;
    }

    private void log(Event event, Scope scope) {
        if (audit.size() == MAX_AUDIT) audit.removeFirst();
        audit.addLast(new Audit(event, scope.capability()));
    }
    private boolean clock(long now) {
        if (closed) return false;
        if (now < lastElapsed) { invalidateSession(); return false; }
        lastElapsed = now;
        return true;
    }
    private boolean owner(Session current, boolean authenticated) {
        return !closed && authenticated && session.equals(current);
    }
    private boolean allowed(Scope scope, Proof proof) {
        return scope != null && proof != null && ELIGIBLE.contains(scope.capability()) &&
                owner(proof.session(), proof.authenticated()) && scope.equals(proof.scope()) &&
                proof.androidAllowed() && proof.protectionsPermit() && proof.requiredReviewSatisfied() &&
                proof.localNonDisclosure();
    }
    private Rule liveRule(Scope scope, long now) {
        Rule rule = rules.get(scope);
        if (rule != null && rule.choice != Choice.DENY && now >= rule.expires) {
            rules.remove(scope);
            log(Event.EXPIRED, scope);
            return null;
        }
        if (rule != null && rule.outstanding != null && now >= rule.outstanding.expires) {
            rule.outstanding = null;
            log(Event.EXPIRED, scope);
            if (rule.choice == Choice.ALLOW_THIS_TIME) { rules.remove(scope); return null; }
        }
        return rule;
    }

    /** Explicit owner choice. SCOPED_ALLOW is session-bound, NOT persistent Always allow. */
    public synchronized boolean decide(Scope scope, Choice choice, long now, long durationMillis,
                                       boolean explicitlyConfirmed, Proof proof) {
        if (!clock(now) || scope == null || choice == null || !explicitlyConfirmed || proof == null ||
                !owner(proof.session(), proof.authenticated()) || !scope.equals(proof.scope()) ||
                !ELIGIBLE.contains(scope.capability())) return false;
        if (choice == Choice.ASK || choice == Choice.DENY) {
            // A restrictive decision is allowed even when Android or existing protection denies access.
            if (choice == Choice.DENY && !rules.containsKey(scope) && rules.size() == MAX_RULES) return false;
            rules.remove(scope);
            if (choice == Choice.DENY) rules.put(scope, new Rule(Choice.DENY, Long.MAX_VALUE));
            log(choice == Choice.ASK ? Event.ASK : Event.DENIED, scope);
            return true;
        }
        long max = choice == Choice.ALLOW_THIS_TIME ? ONCE_MAX : SCOPED_MAX;
        if (!allowed(scope, proof) || durationMillis < 1 || durationMillis > max ||
                now > Long.MAX_VALUE - durationMillis) return false;
        // Retire all expired entries before considering capacity; no implicit eviction of Deny.
        for (Scope key : new ArrayList<>(rules.keySet())) liveRule(key, now);
        if (!rules.containsKey(scope) && rules.size() == MAX_RULES) return false;
        rules.put(scope, new Rule(choice, now + durationMillis)); // replacing invalidates old tickets
        log(Event.OPTED_IN, scope);
        return true;
    }

    /** Claim exactly one pending operation for this rule; no data read or operation is performed. */
    public synchronized Ticket claim(Scope scope, long now, Proof proof) {
        if (!clock(now) || scope == null) return null;
        if (!allowed(scope, proof)) {
            // Withdraw an existing grant on observed gate loss for this exact bound identity.
            // A foreign scope/session cannot mutate the current owner's decisions.
            if (proof != null && session.equals(proof.session()) && scope.equals(proof.scope())) {
                Rule existing = rules.get(scope);
                if (existing != null && existing.choice != Choice.DENY) {
                    rules.remove(scope);
                    log(Event.REVOKED, scope);
                }
            }
            return null;
        }
        Rule rule = liveRule(scope, now);
        if (rule == null || rule.choice == Choice.DENY || rule.outstanding != null) return null;
        long limit = now > Long.MAX_VALUE - CLAIM_MAX ? Long.MAX_VALUE : now + CLAIM_MAX;
        Ticket ticket = new Ticket(scope, rule, Math.min(rule.expires, limit));
        rule.outstanding = ticket;
        log(Event.CLAIMED, scope);
        return ticket;
    }

    /**
     * Single-consumption logical check. Revoke and consume races are serialized here.
     * A future trusted dispatcher MUST synchronize actual read and output with revocation;
     * returning true from this helper alone is not a real data/dispatch boundary.
     */
    public synchronized boolean consumeAtBoundary(Ticket ticket, long now, Proof proof) {
        if (!clock(now) || ticket == null) return false;
        Rule rule = liveRule(ticket.scope, now);
        if (rule == null || rule != ticket.rule || rule.outstanding != ticket) return false;
        boolean valid = allowed(ticket.scope, proof);
        rule.outstanding = null;
        if (rule.choice == Choice.ALLOW_THIS_TIME || !valid) rules.remove(ticket.scope);
        log(valid ? Event.CONSUMED : Event.CANCELLED, ticket.scope);
        return valid;
    }
    public synchronized void cancel(Ticket ticket) {
        if (closed || ticket == null) return;
        Rule rule = rules.get(ticket.scope);
        if (rule != ticket.rule || rule.outstanding != ticket) return;
        rule.outstanding = null;
        if (rule.choice == Choice.ALLOW_THIS_TIME) rules.remove(ticket.scope);
        log(Event.CANCELLED, ticket.scope);
    }
    public synchronized boolean revoke(Scope scope, Session current, boolean authenticated) {
        if (!owner(current, authenticated) || scope == null) return false;
        rules.remove(scope);
        log(Event.REVOKED, scope);
        return true;
    }
    /** Mandatory on lock, logout, profile/space/account/provider/resolver change. No reopening. */
    public synchronized void invalidateSession() {
        closed = true;
        rules.clear();
        audit.clear();
    }
    public synchronized List<Audit> audit(Session current, boolean authenticated) {
        return owner(current, authenticated) ? List.copyOf(audit) : List.of();
    }
}
