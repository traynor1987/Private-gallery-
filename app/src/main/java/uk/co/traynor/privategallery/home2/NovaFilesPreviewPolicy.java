package uk.co.traynor.privategallery.home2;

import java.util.concurrent.atomic.AtomicBoolean;
import uk.co.traynor.privategallery.core.home2.NoteAttachmentPreviewPolicy;

/** Bounded, read-only explicit preview admission; no provider or storage authority. */
public final class NovaFilesPreviewPolicy {
    private NovaFilesPreviewPolicy() {}
    public static final int MAX_ENCODED_BYTES = 2 * 1024 * 1024;
    public static boolean supportsImage(String mime, Long declaredBytes, boolean virtual) {
        return !virtual && NoteAttachmentPreviewPolicy.supports(mime) &&
            (declaredBytes == null || (declaredBytes > 0 && declaredBytes <= MAX_ENCODED_BYTES));
    }
    public static boolean validByteCount(Long declaredBytes, int actual) {
        return actual > 0 && actual <= MAX_ENCODED_BYTES &&
            (declaredBytes == null || declaredBytes == actual);
    }
    /** One presentation, permanently retired on close, pause, revoke or selection change. */
    public static final class Lease {
        private final AtomicBoolean active = new AtomicBoolean(true);
        public boolean active() { return active.get(); }
        public void retire() { active.set(false); }
    }
}
