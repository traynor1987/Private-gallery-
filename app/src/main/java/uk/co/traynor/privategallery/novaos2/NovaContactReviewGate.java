package uk.co.traynor.privategallery.novaos2;

/** One local foreground directory review, never an Android grant or an account permission.
 * Each new query and result must revalidate the exact captured review and current guards. */
public final class NovaContactReviewGate {
    public static final long SESSION_MILLIS = 15 * 60_000L;
    public static final class Token {
        private Token() {}
        @Override public String toString() { return "ContactReviewToken(redacted)"; }
    }

    private Token active;
    private long openedAt, lastObserved;

    /** Called only from the user's explicit local directory review action. */
    public synchronized Token open(long now, boolean foreground, boolean androidPermission, boolean hostAllowed) {
        revoke();
        if (now < 0 || !foreground || !androidPermission || !hostAllowed) return null;
        active = new Token();
        openedAt = lastObserved = now;
        return active;
    }

    public synchronized boolean current(Token token, long now, boolean foreground,
            boolean androidPermission, boolean hostAllowed) {
        if (token == null || token != active) return false;
        // A real revocation is permanent for this token; a later grant cannot revive it.
        if (now < lastObserved || now - openedAt >= SESSION_MILLIS ||
                !foreground || !androidPermission || !hostAllowed) {
            revoke();
            return false;
        }
        lastObserved = now;
        return true;
    }

    public synchronized void revoke() {
        active = null;
        openedAt = lastObserved = 0;
    }
}
