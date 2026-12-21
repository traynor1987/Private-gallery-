package uk.co.traynor.privategallery.launcher;

/** Strict, bounded RGB input for the local folder appearance editor. */
final class LauncherFolderTileStylePolicy {
    private LauncherFolderTileStylePolicy() {}

    static Integer parseRgb(String value) {
        if (value == null) return null;
        int start = value.startsWith("#") ? 1 : 0;
        if (value.length() != start + 6) return null;
        int rgb = 0;
        for (int i = start; i < value.length(); i++) {
            char c = value.charAt(i);
            int digit;
            if (c >= '0' && c <= '9') digit = c - '0';
            else if (c >= 'A' && c <= 'F') digit = c - 'A' + 10;
            else if (c >= 'a' && c <= 'f') digit = c - 'a' + 10;
            else return null;
            rgb = (rgb << 4) | digit;
        }
        return rgb;
    }
}
