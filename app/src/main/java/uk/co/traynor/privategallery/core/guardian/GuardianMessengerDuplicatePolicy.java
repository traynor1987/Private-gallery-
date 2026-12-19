package uk.co.traynor.privategallery.core.guardian;

/** Separate, fail-closed admission policy for an additional generic notice, never source removal. */
public final class GuardianMessengerDuplicatePolicy {
    private GuardianMessengerDuplicatePolicy() {}

    public static boolean permits(boolean captureEnabled, boolean duplicateOptIn,
                                  boolean listenerAccess, boolean originalVerified,
                                  boolean quietCollection, boolean newlyDurable,
                                  long personalSerial, long capturedSerial, long rowSerial,
                                  String capturedConversation, String rowConversation,
                                  String rowApp, String rowAccount) {
        return captureEnabled && duplicateOptIn && listenerAccess && originalVerified &&
                !quietCollection && newlyDurable && personalSerial >= 0 &&
                capturedSerial == personalSerial && rowSerial == personalSerial &&
                capturedConversation != null && capturedConversation.startsWith("shortcut:") &&
                capturedConversation.length() > "shortcut:".length() &&
                capturedConversation.equals(rowConversation) &&
                "com.facebook.orca".equals(rowApp) && "FACEBOOK_MESSENGER".equals(rowAccount);
    }
}
