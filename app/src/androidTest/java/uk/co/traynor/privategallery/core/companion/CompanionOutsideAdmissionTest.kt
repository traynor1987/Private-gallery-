package uk.co.traynor.privategallery.core.companion

import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanionOutsideAdmissionTest {
    @Test fun serviceIsPrivateAndCannotStartWithOwnerOptOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getServiceInfo(ComponentName(context, CompanionOutsideService::class.java), 0)
        assertFalse(info.exported)
        val prefs = context.getSharedPreferences("nova-companion", 0)
        val previous = prefs.all["enabled"]
        check(previous == null || previous is Boolean)
        try {
            assertTrue(prefs.edit().putBoolean("enabled", false).commit())
            assertFalse(CompanionOutsideService.available(context))
            assertFalse(CompanionOutsideService.start(context, setOf("com.google.android.youtube")))
            assertFalse(CompanionOutsideService.active.value)
        } finally {
            val editor = prefs.edit()
            if (previous == null) editor.remove("enabled") else editor.putBoolean("enabled", previous as Boolean)
            assertTrue(editor.commit())
        }
    }
}
