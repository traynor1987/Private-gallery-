package uk.co.traynor.privategallery.core.companion;

/** Device-local geometry only: normalised two-axis position survives resizing/folding.
 * Does not grant overlay permission, expand app scope, or inspect screen content. */
final class CompanionOverlayPosition {
    private CompanionOverlayPosition() {}

    static int travel(int available, int size, int margin) {
        return (int) Math.max(0L, (long) available - Math.max(0, size) - 2L * Math.max(0, margin));
    }

    static int origin(int available, int size, int margin) {
        return (int) Math.min(Math.max(0, margin), Math.max(0L, (long) available - Math.max(0, size)) / 2L);
    }

    static float fraction(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : .5f;
    }

    static int atFraction(float fraction, int available, int size, int margin) {
        return origin(available, size, margin) + Math.round(travel(available, size, margin) * fraction(fraction));
    }

    static int clamp(int coordinate, int available, int size, int margin) {
        int low = origin(available, size, margin);
        return Math.max(low, Math.min(low + travel(available, size, margin), coordinate));
    }

    static float fractionAt(int coordinate, int available, int size, int margin) {
        int distance = travel(available, size, margin);
        return distance == 0 ? .5f : fraction((clamp(coordinate, available, size, margin)
                - origin(available, size, margin)) / (float) distance);
    }

    /** Tie or invalid horizontal positions safely default to the right edge. */
    static float snapHorizontal(float horizontal) {
        return !Float.isFinite(horizontal) || horizontal >= .5f ? 1f : 0f;
    }

    /** Width/height in the inset-safe area; never force a panel over unavailable room. */
    static int panelWidth(int available, int margin, int maxWidth) {
        return Math.min(Math.max(0, maxWidth), travel(available, 0, margin));
    }

    static int panelHeight(int available, int margin, int maxHeight) {
        int room = travel(available, 0, margin);
        return Math.min(Math.max(0, maxHeight), (int)(room * .72f));
    }

    static boolean nearerRight(int x, int available, int size, int margin) {
        return fractionAt(x, available, size, margin) >= .5f;
    }
}

