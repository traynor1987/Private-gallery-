package uk.co.traynor.privategallery.core.companion

import android.content.ComponentName
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** No microphone permission or provider call; verifies the foreground handoff boundary. */
@RunWith(AndroidJUnit4::class)
class CompanionOutsideVoicePrivate111Test {
    @Test fun activityIsPrivateAndIntentCarriesOnlyOpaqueGrant() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ticket = CompanionVoiceHandoff.Ticket("test-opaque", "private.origin", 10000L, 20)
        val intent = CompanionOutsideVoiceActivity.intent(context, ticket)
        assertEquals(ComponentName(context, CompanionOutsideVoiceActivity::class.java), intent.component)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull(intent.data)
        assertEquals(1, intent.extras?.keySet()?.size)
        assertFalse(intent.extras.toString().contains("private.origin"))
        @Suppress("DEPRECATION")
        val info = context.packageManager.getActivityInfo(intent.component!!, 0)
        assertFalse(info.exported)
        assertEquals(context.packageName + ".companionvoice", info.taskAffinity)
    }
}
