package uk.co.traynor.privategallery.launcher;

/** Native provider geometry. No playback metadata is generated or queried here. */
final class LauncherWidgetViewportPolicy {
    private LauncherWidgetViewportPolicy() {}

    static int hostDimension(int available, int initial, int minimum, Integer maximum,
            int targetCells, int placedCells, int padding) {
        if (available < 0 || minimum < 1 || padding < 0 || maximum != null && maximum < minimum)
            throw new IllegalArgumentException("Invalid native widget geometry");
        int ceiling = maximum == null ? Integer.MAX_VALUE - padding : Math.min(maximum, Integer.MAX_VALUE - padding);
        if (ceiling < minimum) throw new IllegalArgumentException("Native widget dimension overflow");
        int requestedMinimum = minimum;
        // At the declared target footprint (e.g. 4 x 1), keep the provider's initial
        // content viewport if the Fold's physical cells are smaller. A deliberately
        // smaller placement still receives the ordinary min-resize viewport.
        if (targetCells > 0 && placedCells >= targetCells && initial > minimum)
            requestedMinimum = Math.min(initial, ceiling);
        int content = Math.max(requestedMinimum, Math.min(ceiling, Math.max(0, available - padding)));
        return content + padding;
    }

    /** Integer layout centres odd differences toward zero, which can clip a fitted
     * scaled view by half a pixel. Correct only when scaling; leave an unscaled
     * RemoteViews on the integer pixel grid. Android transforms hit targets too. */
    static float scaledCenterCorrection(int available, int child, float scale) {
        if (available <= 0 || child <= 0 || !(scale > 0f && scale < 1f)) return 0f;
        int difference = available - child;
        return difference / 2f - difference / 2;
    }

    // A supplemental label may use only the unused band above the centered native
    // widget. Account for the same centre correction used by the real host.
    static boolean topCaptionFits(int width, int height, int childWidth, int childHeight, int captionHeight) {
        if (captionHeight <= 0 || width <= 0 || height <= 0 || childWidth <= 0 || childHeight <= 0) return false;
        float scale = fitScale(width, height, childWidth, childHeight);
        double top = (height - childHeight) / 2 + scaledCenterCorrection(height, childHeight, scale)
                + (1d - scale) * childHeight / 2;
        return Math.floor(top) >= captionHeight;
    }

    static float fitScale(int width, int height, int childWidth, int childHeight) {
        if (width <= 0 || height <= 0 || childWidth <= 0 || childHeight <= 0) return 0f;
        return Math.min(1f, Math.min((float) width / childWidth, (float) height / childHeight));
    }
}

