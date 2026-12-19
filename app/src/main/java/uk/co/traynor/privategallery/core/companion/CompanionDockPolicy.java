package uk.co.traynor.privategallery.core.companion;

/** A deliberate inward horizontal drag changes logical dock side; no route or authority is granted. */
public final class CompanionDockPolicy {
    static final float MIN_DRAG_DP = 24f;

    private CompanionDockPolicy() {}

    public static boolean shouldSwap(boolean startSide, boolean rtl, float dragDp) {
        if (!Float.isFinite(dragDp)) return false;
        boolean left = startSide != rtl;
        return left ? dragDp >= MIN_DRAG_DP : dragDp <= -MIN_DRAG_DP;
    }
}
