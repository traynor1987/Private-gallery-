package uk.co.traynor.privategallery.core.update

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Does not schedule a real download, modify preferences, or contact a release endpoint. */
@RunWith(AndroidJUnit4::class)
class NovaUpdateTransferJobTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun wifiJobIsScopedAndUserInitiated() {
        val ticket="test-only-ticket"
        val job=NovaUpdateTransfer.jobInfo(context,ticket,1024,true)
        assertEquals(NovaUpdateTransfer.JOB_ID,job.id)
        assertEquals(ComponentName(context,NovaUpdateTransferJob::class.java),job.service)
        assertTrue(job.isUserInitiated)
        assertFalse(job.isPersisted)
        assertEquals(setOf(NovaUpdateTransfer.TICKET),job.extras.keySet())
        assertEquals(ticket,job.extras.getString(NovaUpdateTransfer.TICKET))
        val network=checkNotNull(job.requiredNetwork)
        assertTrue(network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertTrue(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertTrue(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
    }

    @Test fun componentIsNotExportedAndUsesJobBindingPermission() {
        val service=context.packageManager.getServiceInfo(ComponentName(context,NovaUpdateTransferJob::class.java),
            PackageManager.ComponentInfoFlags.of(0))
        assertFalse(service.exported)
        assertEquals("android.permission.BIND_JOB_SERVICE",service.permission)
        assertEquals(PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission("android.permission.RUN_USER_INITIATED_JOBS"))
    }

    @Test fun notificationProgressIsRealAndCompletionCannotAutoInstall() {
        val active=NovaUpdateTransfer.notification(context,
            NovaUpdateState(UpdatePhase.DOWNLOADING,bytes=25,total=100),false)
        assertEquals(25,active.extras.getInt(Notification.EXTRA_PROGRESS))
        assertFalse(active.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertTrue(active.flags and Notification.FLAG_ONGOING_EVENT!=0)
        assertEquals(Notification.VISIBILITY_PRIVATE,active.visibility)
        val terminal=NovaUpdateTransfer.notification(context,
            NovaUpdateState(UpdatePhase.READY,bytes=100,total=100),true)
        assertEquals(0,terminal.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(terminal.actions.isNullOrEmpty())
        assertEquals("Download verified. Open NovaOS to continue.",
            terminal.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }
}
