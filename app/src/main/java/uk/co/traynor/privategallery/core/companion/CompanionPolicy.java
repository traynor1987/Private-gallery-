package uk.co.traynor.privategallery.core.companion;

/** The launcher companion is only a navigation shortcut, not an authority to read or act. */
public final class CompanionPolicy {
    private CompanionPolicy() {}

    public record State(boolean optedIn, boolean resumed, boolean unlocked, boolean normalMode,
            boolean homeSurface, boolean unprotected, boolean unobstructed, boolean foregroundAuthorized) {}

    public enum Destination { ASK_NOVA, GUARDIAN, NOTES, TASKS }

    public static boolean canShow(State state) {
        return state != null && state.optedIn() && state.resumed() && state.unlocked() &&
                state.normalMode() && state.homeSurface() && state.unprotected() &&
                state.unobstructed() && state.foregroundAuthorized();
    }

    /** Re-evaluate an entirely new state at click time; no prior display grants authority. */
    public static boolean canNavigate(State state, Destination destination) {
        return destination != null && canShow(state);
    }
}
