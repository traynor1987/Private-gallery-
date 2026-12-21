package uk.co.traynor.privategallery.home2;

public final class NovaFilesPreviewPolicyTest {
    private static int count;
    private static void check(boolean result) {
        if (!result) throw new AssertionError("Preview policy check " + (count+1));
        count++;
    }
    @org.junit.Test public void exactBoundsAndRetirement() { verify(); }
    public static void verify() {
        long limit=NovaFilesPreviewPolicy.MAX_ENCODED_BYTES;
        check(NovaFilesPreviewPolicy.supportsImage("image/png", 1L, false));
        check(NovaFilesPreviewPolicy.supportsImage("image/jpeg", limit, false));
        check(NovaFilesPreviewPolicy.supportsImage("IMAGE/PNG", null, false));
        check(!NovaFilesPreviewPolicy.supportsImage("image/png", limit+1, false));
        check(!NovaFilesPreviewPolicy.supportsImage("image/png", 0L, false));
        check(!NovaFilesPreviewPolicy.supportsImage("image/png", -1L, false));
        check(!NovaFilesPreviewPolicy.supportsImage("image/png", null, true));
        check(!NovaFilesPreviewPolicy.supportsImage("image/webp", 10L, false));
        check(!NovaFilesPreviewPolicy.supportsImage("application/pdf", 10L, false));
        check(!NovaFilesPreviewPolicy.supportsImage(null, 1L, false));
        check(NovaFilesPreviewPolicy.validByteCount(null, (int)limit));
        check(NovaFilesPreviewPolicy.validByteCount(4L, 4));
        check(!NovaFilesPreviewPolicy.validByteCount(4L, 3));
        check(!NovaFilesPreviewPolicy.validByteCount(4L, 5));
        check(!NovaFilesPreviewPolicy.validByteCount(null, 0));
        check(!NovaFilesPreviewPolicy.validByteCount(null, (int)limit+1));
        var first=new NovaFilesPreviewPolicy.Lease(); var second=new NovaFilesPreviewPolicy.Lease();
        check(first.active()); check(second.active()); first.retire(); check(!first.active()); check(second.active());
        first.retire(); check(!first.active()); second.retire(); check(!second.active());
    }
    public static void main(String[] args) { verify(); System.out.println(count+" file preview assertions passed"); }
}
