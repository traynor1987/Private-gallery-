package uk.co.traynor.privategallery.core.camera;

/** A failure in one platform release must not prevent the remaining release attempts or lock. */
public final class CameraRevocationCleanup {
    private CameraRevocationCleanup() {}

    public static int attemptAll(Runnable... steps) {
        int failures = 0;
        for (Runnable step : steps) {
            try {
                step.run();
            } catch (Exception failure) {
                failures++;
            }
        }
        return failures;
    }
}
