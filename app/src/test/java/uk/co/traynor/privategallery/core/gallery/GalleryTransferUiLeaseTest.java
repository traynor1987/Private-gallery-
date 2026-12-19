package uk.co.traynor.privategallery.core.gallery;
import org.junit.Test;
import static org.junit.Assert.*;
public class GalleryTransferUiLeaseTest {
    @Test public void duplicateStartsAndCompletionsNeverMutateCurrentPresentation() {
        GalleryTransferUiLease lease=new GalleryTransferUiLease();
        long first=lease.begin();
        assertTrue(first>0);
        assertEquals(0L,lease.begin());
        assertTrue(lease.current(first));
        assertTrue(lease.complete(first));
        assertFalse(lease.complete(first));
        long second=lease.begin();
        assertTrue(second>first);
        assertFalse(lease.current(first));
        assertFalse(lease.complete(first));
        assertTrue(lease.current(second));
    }
    @Test public void retirementAndDisposalRejectOutstandingCallbacks() {
        GalleryTransferUiLease lease=new GalleryTransferUiLease();
        long first=lease.begin();
        lease.retire();
        assertFalse(lease.current(first));
        long second=lease.begin();
        assertTrue(second>first);
        assertFalse(lease.complete(first));
        lease.close();
        assertFalse(lease.current(second));
        assertFalse(lease.complete(second));
        assertEquals(0L,lease.begin());
        lease.retire();
        assertEquals(0L,lease.begin());
    }
}
