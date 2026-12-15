package uk.co.traynor.privategallery.core.messaging

import android.app.role.RoleManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Telephony
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.PrivacyPauseFixtureActivity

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

    @Test fun selectPreviewInAndroidRoleChooser() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val request = checkNotNull(NativeMessagingRole(context).requestIntent())
        val controller = checkNotNull(request.`package`)
        val exactLabel = context.applicationInfo.loadLabel(context.packageManager).toString()
        val activity = instrumentation.startActivitySync(Intent(context, PrivacyPauseFixtureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val automation = instrumentation.uiAutomation
        try {
            instrumentation.runOnMainSync {
                @Suppress("DEPRECATION")
                activity.startActivityForResult(request, 1)
            }
            val selected = eventually { clickChooserNode(automation.rootInActiveWindow, controller) { it.text?.toString() == exactLabel } }
            check(selected) { "Android's role chooser did not offer the NovaOS preview." }
            val confirmed = eventually {
                context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_SMS) ||
                    clickChooserNode(automation.rootInActiveWindow, controller) {
                        it.viewIdResourceName == "android:id/button1" ||
                            it.text?.toString()?.equals("Set as default", ignoreCase = true) == true
                    }
            }
            check(confirmed) { "Android's role chooser did not offer the confirmation control." }
            check(eventually { context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_SMS) })
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun previewHoldsAndroidRoleAndSendPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("Android RoleManager has no SMS grant for the preview.",
            context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_SMS))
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

    private fun eventually(predicate: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        do {
            if (predicate()) return true
            SystemClock.sleep(120L)
        } while (SystemClock.elapsedRealtime() < deadline)
        return false
    }

    private fun clickChooserNode(node: AccessibilityNodeInfo?, packageName: String,
                                 matches: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (node == null || node.packageName?.toString() != packageName) return false
        if (matches(node)) {
            var target: AccessibilityNodeInfo? = node
            while (target != null && target.packageName?.toString() == packageName) {
                if (target.isClickable && target.isEnabled && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                target = target.parent
            }
            return false
        }
        return (0 until node.childCount).any { clickChooserNode(node.getChild(it), packageName, matches) }
    }
}
