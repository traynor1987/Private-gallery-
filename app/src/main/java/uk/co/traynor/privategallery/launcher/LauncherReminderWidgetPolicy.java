package uk.co.traynor.privategallery.launcher;

import java.util.function.BooleanSupplier;

/** Only the payload-free private Tasks entrypoint may be dispatched by this Home widget. */
final class LauncherReminderWidgetPolicy {
    private LauncherReminderWidgetPolicy() {}

    static boolean canUse(boolean optedIn, boolean supportedEdition, boolean foregroundUnlocked,
                          boolean normalMode, boolean unprotected, boolean settledStartHome,
                          boolean clearSurface, boolean tasksAvailable) {
        return optedIn && supportedEdition && foregroundUnlocked && normalMode && unprotected
                && settledStartHome && clearSurface && tasksAvailable;
    }

    /** Re-evaluate the current gate at the click, never reuse a rendering-time boolean. */
    static boolean dispatch(BooleanSupplier allowedNow, Runnable openPrivateTasks) {
        if (allowedNow == null || openPrivateTasks == null) return false;
        try {
            if (!allowedNow.getAsBoolean()) return false;
            openPrivateTasks.run();
            return true;
        } catch (RuntimeException denied) {
            return false;
        }
    }
}
