package uk.co.traynor.privategallery.home2;

/** A local exact Tasks read ticket. Neither eligibility nor this ticket bypasses owner/storage checks. */
public final class NovaTaskExactReadGate {
    public static final long EXPIRY_MS = 60_000L;
    public static final class Token {
        private final String title;
        private Token(String title) { this.title = title; }
        @Override public String toString() { return "TaskExactReadToken(redacted)"; }
    }
    private Token token;
    private long issued, last;
    private boolean claimed, finished;

    public synchronized Token issue(String exact, long now, boolean owner, boolean ask, boolean explicit) {
        revoke();
        if (!owner || !ask || !explicit || now < 0 || exact == null || exact.isBlank() ||
                exact.length() > 200 || !exact.equals(exact.trim())) return null;
        token = new Token(exact);
        issued = last = now;
        return token;
    }
    public synchronized boolean current(Token candidate, long now, boolean owner, boolean ask) {
        if (candidate == null || candidate != token) return false;
        if (!owner || !ask || now < last || now - issued >= EXPIRY_MS) {
            revoke(); return false;
        }
        last = now;
        return true;
    }
    public synchronized boolean claim(Token candidate, String exact, long now, boolean owner, boolean ask) {
        if (!current(candidate, now, owner, ask) || claimed || !candidate.title.equals(exact)) return false;
        claimed = true;
        return true;
    }
    public synchronized boolean reading(Token candidate, long now, boolean owner, boolean ask) {
        return current(candidate, now, owner, ask) && claimed && !finished;
    }
    public synchronized boolean finish(Token candidate, long now, boolean owner, boolean ask) {
        if (!reading(candidate, now, owner, ask)) return false;
        finished = true; return true;
    }
    public synchronized boolean displayed(Token candidate, long now, boolean owner, boolean ask) {
        return current(candidate, now, owner, ask) && finished;
    }
    public synchronized void revoke() { token = null; claimed = finished = false; issued = last = 0; }
}
