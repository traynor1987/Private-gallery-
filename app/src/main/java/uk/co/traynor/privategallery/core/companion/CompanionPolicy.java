package uk.co.traynor.privategallery.core.companion;

/** The launcher companion is only a navigation shortcut, not an authority to read or act. */
public final class CompanionPolicy {
    private CompanionPolicy() {}

    public record State(boolean optedIn, boolean resumed, boolean unlocked, boolean normalMode,
            boolean homeSurface, boolean unprotected, boolean unobstructed, boolean foregroundAuthorized) {}

    public enum Destination { ASK_NOVA, NEW_REMINDER, BRIEFING, GUARDIAN, HELD, MESSAGES, NOTES, TASKS, CALENDAR, NOTIFICATIONS }

    public static boolean canShow(State state) {
        return state != null && state.optedIn() && state.resumed() && state.unlocked() &&
                state.normalMode() && state.homeSurface() && state.unprotected() &&
                state.unobstructed() && state.foregroundAuthorized();
    }

    /** The companion owns only its visible, finite rectangle, never Home outside it. */
    public static boolean ownsPointer(State state, float left, float top, float right, float bottom, float x, float y) {
        return canShow(state) && Float.isFinite(left) && Float.isFinite(top) && Float.isFinite(right) &&
                Float.isFinite(bottom) && Float.isFinite(x) && Float.isFinite(y) && right > left && bottom > top &&
                x >= left && x < right && y >= top && y < bottom;
    }

    /** Re-evaluate an entirely new state at click time; no prior display grants authority. */
    public static boolean canNavigate(State state, Destination destination) {
        return destination != null && canShow(state);
    }
}
