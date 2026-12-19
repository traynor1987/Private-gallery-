package uk.co.traynor.privategallery.core.camera;

/** Visible camera flash/torch request admission, never a capture authority. */
final class CameraFlashPolicy {
    private CameraFlashPolicy() {}
    static boolean mayRequest(boolean bindingCurrent,boolean hasFlash,boolean known,
        boolean busy,boolean pending) {
        return bindingCurrent && hasFlash && known && !busy && !pending;
    }
    static boolean mayComplete(long request,long activeRequest,boolean bindingCurrent) {
        return request == activeRequest && bindingCurrent;
    }
}
