package uk.co.traynor.privategallery.core.photointelligence

import org.junit.Assert.*
import org.junit.Test

/** The current candidate must not acquire even a captured owner authority
 * until its independent exact model and durable-device gates are admitted. */
class PhotoIndexEnrollmentGateTest {
    @Test fun hardQualificationGateDeniesWithoutCallingOwnerFactory(){
        var calls=0
        val factory={calls++;null}
        assertFalse(PhotoIndexQualification.ready())
        for(mode in listOf(PhotoIndexMode.REUSE_EXISTING,PhotoIndexMode.CREATE_NEW))
            assertTrue(runCatching{PhotoIndexEnrollment.open(factory,mode){true}}.isFailure)
        assertTrue(runCatching{PhotoIndexEnrollment.clear(factory){true}}.isFailure)
        assertEquals(0,calls)
    }
}
