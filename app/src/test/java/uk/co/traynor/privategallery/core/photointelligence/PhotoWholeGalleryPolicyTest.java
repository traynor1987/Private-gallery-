package uk.co.traynor.privategallery.core.photointelligence;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
public final class PhotoWholeGalleryPolicyTest {
    @Test public void freshCredentialAndFullGrantRequired() {
        assertTrue(PhotoWholeGalleryPolicy.newAuthority(20_000,10_000,true,true));
        assertFalse(PhotoWholeGalleryPolicy.newAuthority(20_000,0,true,true));
        assertFalse(PhotoWholeGalleryPolicy.newAuthority(20_000,10_000,false,true));
        assertFalse(PhotoWholeGalleryPolicy.newAuthority(20_000,10_000,true,false));
        assertFalse(PhotoWholeGalleryPolicy.newAuthority(70_001,10_000,true,true));
    }
    @Test public void deathLockExpiryOrRevocationRetireAuthority() {
        assertTrue(PhotoWholeGalleryPolicy.live(true,20_000,30_000,true,true));
        assertFalse(PhotoWholeGalleryPolicy.live(false,20_000,30_000,true,true));
        assertFalse(PhotoWholeGalleryPolicy.live(true,20_000,30_000,true,false));
        assertFalse(PhotoWholeGalleryPolicy.live(true,20_000,30_000,false,true));
        assertFalse(PhotoWholeGalleryPolicy.live(true,30_000,30_000,true,true));
    }
    @Test public void noStaleSnapshotOrUnmountedVolume() {
        var a=List.of("primary:v1:10","sd:v2:30");
        assertTrue(PhotoWholeGalleryPolicy.sameSnapshot(a,a));
        assertFalse(PhotoWholeGalleryPolicy.sameSnapshot(a,List.of("primary:v1:11","sd:v2:30")));
        assertFalse(PhotoWholeGalleryPolicy.sameSnapshot(a,List.of("primary:v1:10")));
        assertFalse(PhotoWholeGalleryPolicy.sameSnapshot(a,List.of("primary:v2:10","sd:v2:30")));
    }
    @Test public void crashOrphanAndNonMonotonicCursorDenied() {
        assertTrue(PhotoWholeGalleryPolicy.canAdvance(0,2,50,51));
        assertFalse(PhotoWholeGalleryPolicy.canAdvance(0,2,50,50));
        assertFalse(PhotoWholeGalleryPolicy.canAdvance(2,2,0,51));
        assertTrue(PhotoWholeGalleryPolicy.committedRow(4,5));
        assertFalse(PhotoWholeGalleryPolicy.committedRow(5,5));
        assertFalse(PhotoWholeGalleryPolicy.committedRow(-1,5));
    }
    @Test public void successfulBatchesUseFreshBoundedSchedulingNotFailureBackoff() {
        assertEquals(1_000L, PhotoWholeGalleryPolicy.nextDelay(PhotoWholeGalleryPolicy.SliceOutcome.MORE,true));
        assertEquals(60_000L, PhotoWholeGalleryPolicy.nextDelay(PhotoWholeGalleryPolicy.SliceOutcome.WAIT_FOR_POWER,true));
        assertEquals(-1L, PhotoWholeGalleryPolicy.nextDelay(PhotoWholeGalleryPolicy.SliceOutcome.COMPLETE,true));
        for (var outcome : PhotoWholeGalleryPolicy.SliceOutcome.values())
            assertEquals(-1L, PhotoWholeGalleryPolicy.nextDelay(outcome,false));
    }
}
