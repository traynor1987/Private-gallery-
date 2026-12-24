package uk.co.traynor.privategallery.novaos2;

/** One local foreground directory review, never an Android grant, an assistant grant, or an account
 * permission. Every actual provider read and result must revalidate the captured review and guards.
 * The once-only option is narrower than the original foreground review: one exact search, 60 seconds. */
public final class NovaContactReviewGate {
    public static final long SESSION_MILLIS = 15 * 60_000L;
    public static final long ONCE_MILLIS = 60_000L;
    public static final class Token {
        private final String exactTerm;
        private Token(String exactTerm) { this.exactTerm = exactTerm; }
        public boolean once() { return exactTerm != null; }
        @Override public String toString() { return "ContactReviewToken(redacted)"; }
    }

    public static final class QueryPermit {
        private final Token token;
        private QueryPermit(Token token) { this.token = token; }
        @Override public String toString() { return "ContactQueryPermit(redacted)"; }
    }

    private Token active;
    private QueryPermit activeQuery;
    private boolean onceClaimed;
    private long openedAt, lastObserved;

    /** Called only from the user's explicit local directory review action. */
    public synchronized Token open(long now, boolean foreground, boolean androidPermission, boolean hostAllowed) {
        return openReview(null, now, foreground, androidPermission, hostAllowed);
    }

    /**
     * A nonempty exact search only. The caller must present the text before the explicit approval,
     * and pass that same normalized text to beginQuery. Not reusable after failure or cancellation.
     */
    public synchronized Token openOnce(String exactTerm, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        if (exactTerm == null || exactTerm.isBlank() || exactTerm.length() > 100 || !exactTerm.equals(exactTerm.trim())) {
            revoke();
            return null;
        }
        return openReview(exactTerm, now, foreground, androidPermission, hostAllowed);
    }

    private Token openReview(String exactTerm, long now, boolean foreground, boolean androidPermission, boolean hostAllowed) {
        revoke();
        if (now < 0 || !foreground || !androidPermission || !hostAllowed) return null;
        active = new Token(exactTerm);
        openedAt = lastObserved = now;
        return active;
    }

    public synchronized boolean current(Token token, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        if (token == null || token != active) return false;
        long duration = token.once() ? ONCE_MILLIS : SESSION_MILLIS;
        // Gate loss is irreversible for the token even if Android later grants access again.
        if (now < lastObserved || now - openedAt >= duration ||
                !foreground || !androidPermission || !hostAllowed) {
            revoke();
            return false;
        }
        lastObserved = now;
        return true;
    }

    /** Exactly one provider dispatch claim for an approved search, even if the query fails. */
    public synchronized QueryPermit beginQuery(Token token, String term, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        if (!current(token, now, foreground, androidPermission, hostAllowed) ||
                term == null || term.length() > 100) return null;
        if (token.once() && (onceClaimed || !token.exactTerm.equals(term))) return null;
        if (token.once()) onceClaimed = true;
        activeQuery = new QueryPermit(token);
        return activeQuery;
    }

    /** No stale, foreign, replaced or already published query may read or publish. */
    public synchronized boolean reading(QueryPermit permit, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        return permit != null && permit == activeQuery &&
            current(permit.token, now, foreground, androidPermission, hostAllowed);
    }

    /** Recheck and retire the exact query at the UI result boundary. */
    public synchronized boolean finish(QueryPermit permit, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        if (!reading(permit, now, foreground, androidPermission, hostAllowed)) return false;
        activeQuery = null;
        return true;
    }

    public synchronized void revoke() {
        active = null;
        activeQuery = null;
        onceClaimed = false;
        openedAt = lastObserved = 0;
    }
}
