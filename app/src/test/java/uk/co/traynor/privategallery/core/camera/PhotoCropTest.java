package uk.co.traynor.privategallery.core.camera;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoCropTest {
    @Test public void choicesAreExplicitAndRotateWithTheDisplay() {
        assertEquals("Original",PhotoCrop.ORIGINAL.label(false));
        assertEquals("1:1",PhotoCrop.SQUARE.label(false));
        assertEquals("3:4",PhotoCrop.STANDARD.label(false));
        assertEquals("4:3",PhotoCrop.STANDARD.label(true));
        assertEquals("9:16",PhotoCrop.WIDE.label(false));
        assertEquals("16:9",PhotoCrop.WIDE.label(true));
        assertEquals(PhotoCrop.SQUARE,PhotoCrop.ORIGINAL.next());
        assertEquals(PhotoCrop.STANDARD,PhotoCrop.SQUARE.next());
        assertEquals(PhotoCrop.WIDE,PhotoCrop.STANDARD.next());
        assertEquals(PhotoCrop.ORIGINAL,PhotoCrop.WIDE.next());
    }
}
