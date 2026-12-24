package uk.co.traynor.privategallery.core.home2;

/** Size limits for explicitly selected, already-encrypted local JPEG/PNG attachments. */
public final class NoteAttachmentPreviewPolicy {
    private NoteAttachmentPreviewPolicy() {}
    public static final int MAX_SOURCE_DIMENSION = 4096;
    public static final int MAX_PREVIEW_DIMENSION = 512;
    public static boolean supports(String mime) {
        return "image/jpeg".equalsIgnoreCase(mime) || "image/png".equalsIgnoreCase(mime);
    }
    public static int sampleSize(String declaredMime,String detectedMime,int width,int height) {
        if(!supports(declaredMime)||!declaredMime.equalsIgnoreCase(detectedMime)||
                width<1||height<1||width>MAX_SOURCE_DIMENSION||height>MAX_SOURCE_DIMENSION)return 0;
        int sample=1;
        while ((width+sample-1)/sample>MAX_PREVIEW_DIMENSION ||
               (height+sample-1)/sample>MAX_PREVIEW_DIMENSION)sample*=2;
        return sample;
    }
    public static boolean previewDimensions(int width,int height) {
        return width>0&&height>0&&width<=MAX_PREVIEW_DIMENSION&&height<=MAX_PREVIEW_DIMENSION;
    }
}
