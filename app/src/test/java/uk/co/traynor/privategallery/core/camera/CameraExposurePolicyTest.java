package uk.co.traynor.privategallery.core.camera;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraExposurePolicyTest {
    @Test public void onlyActualFiniteRangesAreAvailable() {
        assertTrue(CameraExposurePolicy.supported(true,-3,3,1f/3f));
        assertFalse(CameraExposurePolicy.supported(false,-3,3,1f/3f));
        assertFalse(CameraExposurePolicy.supported(true,0,0,1f));
        assertFalse(CameraExposurePolicy.supported(true,1,3,1f));
        assertFalse(CameraExposurePolicy.supported(true,-3,-1,1f));
        assertFalse(CameraExposurePolicy.supported(true,3,-3,1f));
        assertFalse(CameraExposurePolicy.supported(true,-3,3,Float.NaN));
        assertFalse(CameraExposurePolicy.supported(true,-3,3,Float.POSITIVE_INFINITY));
        assertFalse(CameraExposurePolicy.supported(true,-3,3,0f));
    }
    @Test public void everyCaptureAuthorityConditionIsRequired() {
        assertTrue(CameraExposurePolicy.current(1,1,2,2,true,true,true,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,2,2,2,true,true,true,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,3,true,true,true,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,false,true,true,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,false,true,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,false,true,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,true,false,true,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,true,true,false,false,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,true,true,true,true,true,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,true,true,true,false,false,true));
        assertFalse(CameraExposurePolicy.current(1,1,2,2,true,true,true,true,true,false,true,false));
    }
}
