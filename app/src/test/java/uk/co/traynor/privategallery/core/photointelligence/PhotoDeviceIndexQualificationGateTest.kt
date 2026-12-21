package uk.co.traynor.privategallery.core.photointelligence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoDeviceIndexQualificationGateTest {
    @Test fun deviceQualificationRemainsIndependentAndDisabled() {
        assertFalse(PhotoDeviceIndexQualification.ready())
        assertTrue(PhotoIndexQualification.ready())
    }
}
