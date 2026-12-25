package uk.co.traynor.privategallery.core.companion;

import java.util.UUID;

/** Volatile, one-use transfer from a verified marker tap to an authenticated reader.
 * An opaque token is not a permission: the caller must recheck source and protection.
 * No source ID is put in an Intent, notification, or persisted preference.
 */
public final class CompanionReviewHandoff {
    public static final long TTL_MS = 60_000L;
    private String token;
    private String source;
    private long started;

    public synchronized String issue(String exactSource, long now) {
        revoke();
        if (now < 0 || exactSource == null || exactSource.isBlank()) return null;
        token = UUID.randomUUID().toString();
        source = exactSource;
        started = now;
        return token;
    }

    public synchronized String claim(String presented, long now, boolean authorized) {
        if (token == null) return null;
        if (now < started || now - started >= TTL_MS || !authorized) { revoke(); return null; }
        if (!token.equals(presented)) return null;
        String exactSource = source;
        revoke();
        return exactSource;
    }

    public synchronized void discard(String presented) {
        if (token != null && token.equals(presented)) revoke();
    }

    public synchronized void revoke() {
        token = null;
        source = null;
        started = 0L;
    }
}
