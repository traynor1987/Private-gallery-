package uk.co.traynor.privategallery.novaos2;

/** One authenticated UI review, bound to exact text and the exact selected operation/destination.
 * No persistent allow, no dispatch authority, and no payload in logs. */
public final class NovaShareReviewGate {
    public static final long REVIEW_MILLIS = 60_000L;
    public enum Operation { ANDROID_CHOOSER, DOCUMENT_WRITE, ANDROID_CLIPBOARD }
    public static final class Token {
        private Token() {}
        @Override public String toString() { return "NovaShareReviewToken(redacted)"; }
    }
    private Token active;
    private Operation operation;
    private String text, destination;
    private long issuedAt;

    public synchronized Token issue(Operation kind, String exactText, String exactDestination,
            long elapsedNow, boolean foregroundPrimary) {
        revoke();
        if (!foregroundPrimary || elapsedNow < 0 || kind == null ||
                exactText == null || exactText.isBlank() || exactText.length() > (kind == Operation.ANDROID_CLIPBOARD ? 16000 : 8000) ||
                exactDestination == null || exactDestination.length() > 4096 ||
                (kind == Operation.ANDROID_CHOOSER && !exactDestination.isEmpty()) ||
                (kind == Operation.DOCUMENT_WRITE && !exactDestination.startsWith("content://")) ||
                (kind == Operation.ANDROID_CLIPBOARD && !exactDestination.equals("android-clipboard:protected") &&
                        !exactDestination.equals("android-clipboard:plain"))) return null;
        active = new Token();
        operation = kind;
        text = exactText;
        destination = exactDestination;
        issuedAt = elapsedNow;
        return active;
    }

    public synchronized boolean consume(Token token, Operation kind, String exactText, String exactDestination,
            long elapsedNow, boolean foregroundPrimary) {
        if (token == null || token != active) return false;
        boolean valid = foregroundPrimary && elapsedNow >= issuedAt && elapsedNow - issuedAt < REVIEW_MILLIS &&
                kind == operation && text.equals(exactText) && destination.equals(exactDestination);
        revoke(); // consumed even if the exact review has become stale
        return valid;
    }

    public synchronized void revoke() {
        active = null;
        operation = null;
        text = null;
        destination = null;
        issuedAt = 0;
    }
}
