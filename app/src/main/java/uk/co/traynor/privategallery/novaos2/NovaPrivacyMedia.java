package uk.co.traynor.privategallery.novaos2;

/** Runtime grants only, not observed access or durable file selection. */
public enum NovaPrivacyMedia {
    FULL("Images and videos permission granted"),
    IMAGES("Images permission granted"),
    VIDEOS("Videos permission granted"),
    IMAGES_SELECTED("Images and selected photos/videos permission granted"),
    VIDEOS_SELECTED("Videos and selected photos/videos permission granted"),
    SELECTED("Selected photos/videos permission granted"),
    LEGACY("Legacy storage permission granted"),
    OFF("Media permissions off"),
    UNAVAILABLE("Unavailable");

    public final String label;
    NovaPrivacyMedia(String label) { this.label = label; }

    public static NovaPrivacyMedia from(int api, Boolean images, Boolean videos, Boolean selected, Boolean legacy) {
        if (api < 33) return legacy == null ? UNAVAILABLE : (legacy ? LEGACY : OFF);
        if (images == null || videos == null || (api >= 34 && selected == null)) return UNAVAILABLE;
        boolean partial = api >= 34 && Boolean.TRUE.equals(selected);
        if (images && videos) return FULL;
        if (images && partial) return IMAGES_SELECTED;
        if (videos && partial) return VIDEOS_SELECTED;
        if (images) return IMAGES;
        if (videos) return VIDEOS;
        return partial ? SELECTED : OFF;
    }
}
