package uk.co.traynor.privategallery.core.photointelligence
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoWholeGallery115AndroidTest {
    @Test fun wholeGalleryWorkspaceAndJobArePrivateAndUnauthorisedLaunchIsDenied(){
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        val activity=app.packageManager.getActivityInfo(ComponentName(app,PhotoWholeGalleryActivity::class.java),PackageManager.ComponentInfoFlags.of(0))
        val job=app.packageManager.getServiceInfo(ComponentName(app,PhotoWholeGalleryJob::class.java),PackageManager.ComponentInfoFlags.of(0))
        assertFalse(activity.exported)
        assertFalse(job.exported)
        assertEquals("android.permission.BIND_JOB_SERVICE",job.permission)
        assertEquals(app.applicationInfo.uid,job.applicationInfo.uid)
        assertFalse(PhotoWholeGalleryActivity.launch(app){false})
    }
    @Test fun absentFreshCredentialCannotEnrollBackgroundWork(){
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse(PhotoWholeGalleryTask.enroll(app,true,0))
        assertFalse(PhotoWholeGalleryTask.enroll(app,false,0))
        assertNull(PhotoWholeGalleryTask.lease())
    }
}
