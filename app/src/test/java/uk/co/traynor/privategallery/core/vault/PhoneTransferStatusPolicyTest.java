package uk.co.traynor.privategallery.core.vault;
import org.junit.Test;
import static org.junit.Assert.*;
public class PhoneTransferStatusPolicyTest {
    @Test public void countsStayInTheirOriginalAuthenticatedGalleryLease() {
        assertTrue(PhoneTransferStatusPolicy.current(1,1,false,false,true,true,false,false));
        assertTrue(PhoneTransferStatusPolicy.current(1,1,true,true,true,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,true,false,true,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,false,true,true,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,2,true,true,true,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(-1,-1,true,true,true,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,true,true,false,true,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,true,true,true,false,false,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,true,true,true,true,true,false));
        assertFalse(PhoneTransferStatusPolicy.current(1,1,true,true,true,true,false,true));
    }
}
