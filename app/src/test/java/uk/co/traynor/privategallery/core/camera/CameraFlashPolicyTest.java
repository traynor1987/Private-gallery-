package uk.co.traynor.privategallery.core.camera;
import org.junit.Test;
import static org.junit.Assert.*;
public class CameraFlashPolicyTest {
    @Test public void flashRequiresActualVisibleIdleKnownCapability() {
        assertTrue(CameraFlashPolicy.mayRequest(true,true,true,false,false));
        assertFalse(CameraFlashPolicy.mayRequest(false,true,true,false,false));
        assertFalse(CameraFlashPolicy.mayRequest(true,false,true,false,false));
        assertFalse(CameraFlashPolicy.mayRequest(true,true,false,false,false));
        assertFalse(CameraFlashPolicy.mayRequest(true,true,true,true,false));
        assertFalse(CameraFlashPolicy.mayRequest(true,true,true,false,true));
    }
    @Test public void staleRequestOrRetiredBindingCannotComplete() {
        assertTrue(CameraFlashPolicy.mayComplete(4,4,true));
        assertFalse(CameraFlashPolicy.mayComplete(3,4,true));
        assertFalse(CameraFlashPolicy.mayComplete(5,4,true));
        assertFalse(CameraFlashPolicy.mayComplete(4,4,false));
    }
}
