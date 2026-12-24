package uk.co.traynor.privategallery.core.guardian;

/** The current archive retains message text only. Unsupported original material must remain available. */
public final class GuardianNotificationRetentionPolicy {
    private GuardianNotificationRetentionPolicy() {}

    public static boolean textOnlyEnvelope(boolean inlinePicture, boolean pictureIcon,
            boolean bigPictureStyle, boolean historicMessages) {
        return !inlinePicture && !pictureIcon && !bigPictureStyle && !historicMessages;
    }

    public static boolean textOnlyEntry(boolean senderPresent, CharSequence text,
            boolean dataUriPresent, String dataMimeType) {
        if (!senderPresent || text == null || dataUriPresent || dataMimeType != null) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch)) return true;
        }
        return false;
    }
}
