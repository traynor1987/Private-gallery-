package uk.co.traynor.privategallery.core.browser.v2;

/** Matches asynchronous top-level WebView scrolls to single-finger travel in the same direction. */
final class BrowserPageDrag {
    // Most releases finish on the next render. Bound attribution even if the renderer stalls.
    private static final long MAX_RELEASED_SCROLL_MS = 250;
    private final float downX;
    private final float downY;
    private final int touchSlop;
    private float lastY;
    private float remaining;
    private boolean vertical;
    private long expiresAt = Long.MAX_VALUE;

    BrowserPageDrag(float x, float y, int touchSlop) {
        downX = x;
        downY = y;
        lastY = y;
        this.touchSlop = touchSlop;
    }

    /** Returns true once the single finger has established a vertical drag. */
    boolean move(float x, float y) {
        if (expiresAt != Long.MAX_VALUE) return false;
        float travel = lastY - y;
        lastY = y;
        if (!vertical) {
            float dy = Math.abs(y - downY);
            if (dy <= touchSlop || dy <= Math.abs(x - downX)) return false;
            vertical = true;
        }
        if (travel * remaining < 0) remaining = 0;
        remaining += travel;
        return true;
    }

    boolean hasPendingTravel() {
        return Math.abs(remaining) >= 1;
    }

    long release(long uptimeMillis) {
        expiresAt = uptimeMillis + MAX_RELEASED_SCROLL_MS;
        return expiresAt;
    }

    int consumeScroll(int delta, long uptimeMillis) {
        if (uptimeMillis >= expiresAt) return 0;
        int available = (int) remaining;
        if (Integer.signum(delta) != Integer.signum(available)) return 0;
        int matched = delta > 0 ? Math.min(delta, available) : Math.max(delta, available);
        remaining -= matched;
        return matched;
    }
}
