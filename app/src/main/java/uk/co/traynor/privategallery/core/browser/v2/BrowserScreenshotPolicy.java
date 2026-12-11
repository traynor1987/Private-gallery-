package uk.co.traynor.privategallery.core.browser.v2;

/** Conservative viewport policy. Unknown/protected embedded surfaces fail closed. */
public final class BrowserScreenshotPolicy {
    private BrowserScreenshotPolicy() {}
    public static final long MAX_PIXELS = 4_194_304L;
    public static final int MAX_PNG_BYTES = 16 * 1024 * 1024;
    public static final String REFUSAL = "Screenshot unavailable. Allow screenshots in NovaOS Privacy & Security settings and keep an eligible page visible. Video, embedded content and other protected pages can restrict capture.";
    public static boolean allowed(boolean confirmed, boolean authorized, boolean secure, boolean focused,
                                  boolean attached, boolean safeDocument, int width, int height) {
        return confirmed && authorized && !secure && focused && attached && safeDocument &&
                width > 0 && height > 0 && (long) width * height <= MAX_PIXELS;
    }
    /** A completely transparent, black or white frame has no usable visible content. */
    public static boolean hasVisibleContent(int[] pixels) {
        if (pixels == null || pixels.length == 0) return false;
        boolean allBlack=true, allWhite=true, allTransparent=true;
        for (int pixel : pixels) {
            int rgb=pixel & 0x00ffffff;
            allTransparent &= (pixel >>> 24)==0;
            allBlack &= rgb==0; allWhite &= rgb==0x00ffffff;
        }
        return !allTransparent && !allBlack && !allWhite;
    }
    public static boolean pngHeader(byte[] header, long bytes) {
        if (header.length < 24 || bytes < 45 || bytes > MAX_PNG_BYTES) return false;
        byte[] signature = {(byte)137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82};
        for (int i=0;i<signature.length;i++) if (header[i]!=signature[i]) return false;
        long width=0,height=0;
        for (int i=16;i<20;i++) width=(width<<8)|(header[i]&255);
        for (int i=20;i<24;i++) height=(height<<8)|(header[i]&255);
        return width>0 && height>0 && width<=MAX_PIXELS && height<=MAX_PIXELS && width*height<=MAX_PIXELS;
    }
    public static boolean pngTrailer(byte[] trailer) {
        return java.util.Arrays.equals(trailer,new byte[]{0,0,0,0,73,69,78,68,(byte)174,66,96,(byte)130});
    }
}
