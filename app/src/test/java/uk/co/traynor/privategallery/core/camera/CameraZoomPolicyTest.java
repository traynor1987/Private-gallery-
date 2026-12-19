package uk.co.traynor.privategallery.core.camera;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraZoomPolicyTest {
    @Test public void invalidOrFixedRangesNeverOfferAdjustments() {
        assertTrue(CameraZoomPolicy.valid(.6f, 3f, 1f, .25f));
        assertTrue(CameraZoomPolicy.valid(1f, 1f, 1f, 0f));
        assertFalse(CameraZoomPolicy.valid(0f, 3f, 1f, .25f));
        assertFalse(CameraZoomPolicy.valid(2f, 1f, 1f, 0f));
        assertFalse(CameraZoomPolicy.valid(.6f, 3f, 4f, .25f));
        assertFalse(CameraZoomPolicy.valid(.6f, 3f, 1f, 1.1f));
        assertFalse(CameraZoomPolicy.valid(.6f, 3f, Float.NaN, 0f));
        assertFalse(CameraZoomPolicy.valid(.6f, Float.POSITIVE_INFINITY, 1f, 0f));
        assertTrue(CameraZoomPolicy.adjustable(.6f, 3f));
        assertFalse(CameraZoomPolicy.adjustable(1f, 1f));
        assertFalse(CameraZoomPolicy.adjustable(Float.NaN, 3f));
    }
    @Test public void continuousRequestsRequireFiniteActualBounds() {
        assertTrue(CameraZoomPolicy.validLinearRequest(0f));
        assertTrue(CameraZoomPolicy.validLinearRequest(.37f));
        assertTrue(CameraZoomPolicy.validLinearRequest(1f));
        assertFalse(CameraZoomPolicy.validLinearRequest(-.1f));
        assertFalse(CameraZoomPolicy.validLinearRequest(1.01f));
        assertFalse(CameraZoomPolicy.validLinearRequest(Float.NaN));
        assertFalse(CameraZoomPolicy.validLinearRequest(Float.POSITIVE_INFINITY));
        assertTrue(CameraZoomPolicy.validRatioRequest(.6f,2.5f,.6f));
        assertTrue(CameraZoomPolicy.validRatioRequest(.6f,2.5f,1.75f));
        assertTrue(CameraZoomPolicy.validRatioRequest(.6f,2.5f,2.5f));
        assertFalse(CameraZoomPolicy.validRatioRequest(.6f,2.5f,.5f));
        assertFalse(CameraZoomPolicy.validRatioRequest(.6f,2.5f,2.6f));
        assertFalse(CameraZoomPolicy.validRatioRequest(1f,1f,1f));
        assertFalse(CameraZoomPolicy.validRatioRequest(.6f,Float.POSITIVE_INFINITY,1f));
        assertFalse(CameraZoomPolicy.validRatioRequest(.6f,2.5f,Float.NaN));
    }
    @Test public void staleOrUnauthorizedObserverCannotUpdateZoom() {
        assertTrue(CameraZoomPolicy.current(3,3,true,true,true,true,false,true,true));
        assertFalse(CameraZoomPolicy.current(2,3,true,true,true,true,false,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,false,true,true,true,false,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,false,true,true,false,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,true,false,true,false,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,true,true,false,false,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,true,true,true,true,true,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,true,true,true,false,false,true));
        assertFalse(CameraZoomPolicy.current(3,3,true,true,true,true,false,true,false));
    }
}
