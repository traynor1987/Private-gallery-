package uk.co.traynor.privategallery.core.photointelligence

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession

@RunWith(AndroidJUnit4::class)
class PhotoIndexEnrollmentOwnerAndroidTest {
    @Test fun wrongOwnerAndDeviceFactoryAreDeniedBeforeIndexAccess(){
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(base.noBackupFilesDir,"photo-index-owner-fixture-${UUID.randomUUID()}")
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
        }
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
        val epoch=hidden.authority()
        val identity=Any()
        val authority={hidden.isAuthorityCurrent(epoch)}
        fun assertMismatch(source:PhotoReviewPolicy.Source,access:EvidenceAccess){
            var calls=0
            val factory=PhotoIndexEnrollment.scopedFactory(source){calls++;access}
            assertEquals(0,calls)
            assertTrue(access.current())
            assertTrue(runCatching{factory()}.exceptionOrNull() is SecurityException)
            assertEquals(1,calls);assertFalse(access.current())
        }
        try{
            EvidenceAccess.hidden(context,hidden,authority).use{
                assertMismatch(PhotoReviewPolicy.Source.PRIMARY,it)
            }
            EvidenceAccess.primary(context,identity,{identity},{true},{ByteArray(32){9}},Any()).use{
                assertMismatch(PhotoReviewPolicy.Source.HIDDEN,it)
            }
            var calls=0
            assertTrue(runCatching{
                PhotoIndexEnrollment.scopedFactory(PhotoReviewPolicy.Source.DEVICE){calls++;null}
            }.exceptionOrNull() is SecurityException)
            assertEquals(0,calls)
            assertTrue(root.walkTopDown().none{it.name.startsWith("photo-index-durable-v1-")})
            assertTrue(authority())
            assertTrue(PhotoIndexQualification.ready())
            assertFalse(PhotoDeviceIndexQualification.ready())
            val deniedFactory={calls++;null}
            for(mode in listOf(PhotoIndexMode.CREATE_NEW,PhotoIndexMode.REUSE_EXISTING)){
                assertTrue(runCatching{PhotoIndexEnrollment.open(deniedFactory,mode){false}}.isFailure)
            }
            assertTrue(runCatching{PhotoIndexEnrollment.clear(deniedFactory){false}}.isFailure)
            assertEquals(0,calls)
            assertTrue(runCatching{PhotoIndexEnrollment.open(deniedFactory,PhotoIndexMode.REUSE_EXISTING){true}}.isFailure)
            assertEquals(1,calls)
            assertTrue(root.walkTopDown().none{it.name.startsWith("photo-index-durable-v1-")})
        }finally{hidden.lock();root.deleteRecursively()}
    }
}
