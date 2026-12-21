package uk.co.traynor.privategallery.core.photointelligence

import org.junit.Assert.*
import org.junit.Test

/** An admitted protected gate does not grant consent or owner authority. */
class PhotoIndexEnrollmentGateTest {
    @Test fun sessionOnlyAndDeviceDenyWithoutCallingOwnerFactory(){
        var calls=0
        val factory={calls++;null}
        assertTrue(PhotoIndexQualification.ready())
        assertFalse(PhotoDeviceIndexQualification.ready())
        assertTrue(runCatching{PhotoIndexEnrollment.open(factory,PhotoIndexMode.SESSION_ONLY){true}}.isFailure)
        assertTrue(runCatching{PhotoIndexEnrollment.scopedFactory(PhotoReviewPolicy.Source.DEVICE,factory)}.exceptionOrNull() is SecurityException)
        assertEquals(0,calls)
    }
}
