package uk.co.traynor.privategallery.core.camera;

/** CameraX-reported visible-preview zoom only; no guesses for unsupported hardware. */
final class CameraZoomPolicy {
    private CameraZoomPolicy() {}
    static boolean valid(float min, float max, float ratio, float linear) {
        return Float.isFinite(min) && Float.isFinite(max) && min > 0f && max >= min
            && Float.isFinite(ratio) && ratio >= min && ratio <= max
            && Float.isFinite(linear) && linear >= 0f && linear <= 1f;
    }
    static boolean adjustable(float min, float max) {
        return Float.isFinite(min) && Float.isFinite(max) && min > 0f && max > min;
    }
    static boolean validLinearRequest(float linear) {
        return Float.isFinite(linear) && linear >= 0f && linear <= 1f;
    }
    static boolean validRatioRequest(float min, float max, float ratio) {
        return adjustable(min,max) && Float.isFinite(ratio) && ratio >= min && ratio <= max;
    }
    static boolean current(int generation, int activeGeneration, boolean sameCamera,
        boolean bound, boolean entered, boolean allowed, boolean revoked, boolean visible, boolean permission) {
        return generation == activeGeneration && sameCamera && bound && entered && allowed
            && !revoked && visible && permission;
    }
}
