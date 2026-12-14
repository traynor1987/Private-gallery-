package uk.co.traynor.privategallery.core.messaging

import android.app.role.RoleManager
import android.os.ParcelFileDescriptor
import android.provider.Telephony
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeMessagingRoleAndroidTest {
    @Test fun androidQualifiesThePreviewAndRevokesAccessOnRoleLoss() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val owner = context.packageName
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).bufferedReader().use { it.readText().trim() }
        assertTrue(owner.endsWith(".hiddenprototype"))
        assertEquals("1", shell("getprop ro.kernel.qemu"))
        val previous = Telephony.Sms.getDefaultSmsPackage(context)
        check(previous != owner)
        check(previous == null || previous.matches(Regex("[A-Za-z0-9_.]+")))
        val role = NativeMessagingRole(context)
        val roleName = RoleManager.ROLE_SMS
        assertTrue(role.snapshot().canRequest)
        assertFalse(role.snapshot().holdsRole)
        try {
            assertNotNull(role.requestIntent())
            val output = shell("cmd role add-role-holder --user 0 $roleName $owner 0")
            assertTrue(output, role.snapshot().holdsRole)
            assertTrue(role.snapshot().canCompose)
        } finally {
            if (previous == null) shell("cmd role remove-role-holder --user 0 $roleName $owner 0")
            else shell("cmd role add-role-holder --user 0 $roleName $previous 0")
            role.finishRequest()
        }
        assertFalse(role.snapshot().holdsRole)
        assertFalse(role.snapshot().canCompose)
        assertEquals(previous, Telephony.Sms.getDefaultSmsPackage(context))
    }
}
