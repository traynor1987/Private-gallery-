package uk.co.traynor.privategallery.launcher;

/** Pure bounds for a centered square inside a rounded square/circle folder mask. */
final class LauncherFolderPreviewGeometry {
    private LauncherFolderPreviewGeometry() {}

    static float fit(float side, float cornerFraction, float requestedFraction) {
        if (!Float.isFinite(side) || side <= 0f || !Float.isFinite(cornerFraction)
                || cornerFraction < 0f || cornerFraction > .5f
                || !Float.isFinite(requestedFraction) || requestedFraction <= 0f || requestedFraction > 1f) return 0f;
        float inscribed = side * (1f - cornerFraction * (2f - (float)Math.sqrt(2d))) - 2f;
        return Math.max(0f, Math.min(side * requestedFraction, inscribed));
    }

    static float gap(float side, int columns) {
        if (!Float.isFinite(side) || side <= 0f || (columns != 2 && columns != 3)) return 0f;
        return side * (columns == 3 ? .05f : .08f);
    }

    static float cell(float side, int columns) {
        if (!Float.isFinite(side) || side <= 0f || (columns != 2 && columns != 3)) return 0f;
        return (side - gap(side, columns) * (columns - 1)) / columns;
    }

    static int columns(float side, int requested, float scale) {
        // Do not cram nine marks into a tiny compact tile; keep the familiar 2x2.
        return requested == 3 && Float.isFinite(scale) && scale > 0f && scale <= 1f
                && cell(side, 3) * scale >= 9f ? 3 : 2;
    }
}
