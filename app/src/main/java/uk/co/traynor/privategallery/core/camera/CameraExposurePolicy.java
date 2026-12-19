package uk.co.traynor.privategallery.core.camera;

/** CameraX metadata and the current foreground capture lease are both required. */
public final class CameraExposurePolicy {
    private CameraExposurePolicy() {}
    public static boolean supported(boolean advertised, int min, int max, float step) {
        return advertised && min <= 0 && max >= 0 && min < max
                && Float.isFinite(step) && step > 0f;
    }
    /** Discard late results from another bind, revoked lease, or superseded control request. */
    public static boolean current(long request, long latest, int bind, int activeBind,
                                  boolean sameCamera, boolean bound, boolean entered, boolean idle,
                                  boolean authorized, boolean revoked, boolean visiblePreview,
                                  boolean permission) {
        return request == latest && bind == activeBind && sameCamera && bound && entered && idle
                && authorized && !revoked && visiblePreview && permission;
    }
}
