package uk.co.traynor.privategallery.launcher;

/** Pure wallpaper selection, animation admission and bounded monotonic phase. */
final class ChristmasSnowPolicy {
    static final int PHASE_MS = 120_000;
    static final int MAX_STEP_MS = 100;
    static final int FRAME_DELAY_MS = 40; // at most 25 animation updates per second
    private ChristmasSnowPolicy() {}

    static boolean snowSelected(boolean seasonalPalette, boolean ownerWallpaperOptIn, boolean chosenLevel) {
        return chosenLevel && (seasonalPalette || ownerWallpaperOptIn);
    }

    static boolean animate(boolean requested, boolean resumed, boolean motionAllowed, boolean snowSelected,
                           boolean interactive, boolean batterySaver, boolean animatorsEnabled, boolean observersReady) {
        return requested && resumed && motionAllowed && snowSelected && interactive &&
                !batterySaver && animatorsEnabled && observersReady;
    }

    static int advance(int phase, long deltaMillis) {
        if (phase < 0 || phase >= PHASE_MS) return 0;
        if (deltaMillis <= 0) return phase;
        return (phase + (int)Math.min(deltaMillis, MAX_STEP_MS)) % PHASE_MS;
    }
}
