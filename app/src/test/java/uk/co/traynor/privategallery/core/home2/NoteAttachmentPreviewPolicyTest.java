package uk.co.traynor.privategallery.core.home2;
import static uk.co.traynor.privategallery.core.home2.NoteAttachmentPreviewPolicy.*;
public final class NoteAttachmentPreviewPolicyTest {
    @org.junit.Test public void acceptsOnlyBoundedMatchingRasterFormats(){verify();}
    public static void verify(){
        check(sampleSize("image/jpeg","image/jpeg",512,512)==1);
        check(sampleSize("image/png","image/png",513,512)==2);
        check(sampleSize("IMAGE/PNG","image/png",4096,4096)==8);
        check(sampleSize("image/png","image/png",4095,1)==8);
        check(sampleSize("image/png","image/png",0,512)==0);
        check(sampleSize("image/png","image/png",4097,1)==0);
        check(sampleSize("image/png","image/jpeg",16,16)==0);
        check(sampleSize("image/gif","image/gif",16,16)==0);
        check(sampleSize("image/svg+xml","image/svg+xml",16,16)==0);
        check(sampleSize(null,"image/png",16,16)==0);
        check(sampleSize("image/png",null,16,16)==0);
        check(previewDimensions(512,512));
        check(!previewDimensions(513,512));
        check(!previewDimensions(0,1));
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError("Note preview bound");}
    public static void main(String[] args){verify();System.out.println("14 note image preview policy checks passed");}
}
