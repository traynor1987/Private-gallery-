package uk.co.traynor.privategallery.core.photointelligence;

import java.util.function.BooleanSupplier;

/** Exact source review check must run off UI thread; never grants authority. */
public final class PhotoTransferRevisionGate {
    private PhotoTransferRevisionGate() {}

    public static boolean current(BooleanSupplier liveAuthority, BooleanSupplier exactRevision) {
        try {
            return liveAuthority.getAsBoolean() && exactRevision.getAsBoolean() && liveAuthority.getAsBoolean();
        } catch (RuntimeException unavailable) {
            // Provider/permission/expired session errors are copy-only, not move admission.
            return false;
        }
    }
}
