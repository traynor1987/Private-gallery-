package uk.co.traynor.privategallery.core.messaging

import android.os.Bundle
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
    @Test fun prepareAndroidRoleRequest() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertTrue(context.packageName.endsWith(".hiddenprototype"))
        val previous = Telephony.Sms.getDefaultSmsPackage(context)
        check(previous != context.packageName)
        val role = NativeMessagingRole(context)
        assertTrue(role.snapshot().canRequest)
        assertFalse(role.snapshot().holdsRole)
        assertNotNull(role.requestIntent())
        instrumentation.sendStatus(0, Bundle().apply {
            putString("nova105_previous_sms_app", previous ?: "__none__")
        })
    }

    @Test fun previewHoldsAndroidRoleAndSendPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = NativeMessagingRole(context).snapshot()
        assertEquals(context.packageName, Telephony.Sms.getDefaultSmsPackage(context))
        assertTrue(state.holdsRole)
        assertTrue(state.canCompose)
        assertFalse(state.canRequest)
    }

    @Test fun roleLossRestoresFallbackAndRetiresPreviewComponents() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val previous = InstrumentationRegistry.getArguments().getString("nova105PreviousSmsApp")
        checkNotNull(previous)
        val role = NativeMessagingRole(context)
        assertFalse(role.snapshot().holdsRole)
        assertFalse(role.snapshot().canCompose)
        assertEquals(previous.takeUnless { it == "__none__" }, Telephony.Sms.getDefaultSmsPackage(context))
        assertTrue(role.finishRequest().canRequest)
    }
}
