package uk.co.traynor.privategallery.core.photointelligence

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Checks the actual installed manifest; does not grant access or open a photo. */
@RunWith(AndroidJUnit4::class)
class PhotoDeviceBackground115AndroidTest {
    @Test fun selectedDeviceWorkspaceIsPrivateAndCannotBeExternallyInvoked() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val name = ComponentName(app, PhotoDeviceBackgroundActivity::class.java)
        val info = app.packageManager.getActivityInfo(name, PackageManager.ComponentInfoFlags.of(0))
        assertFalse(info.exported)
        assertEquals(app.packageName, info.packageName)
        assertEquals(app.applicationInfo.uid, info.applicationInfo.uid)
        assertNull(info.targetActivity)
    }
}
