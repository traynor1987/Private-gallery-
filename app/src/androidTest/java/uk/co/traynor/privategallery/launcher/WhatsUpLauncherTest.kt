package uk.co.traynor.privategallery.launcher

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.*

class WhatsUpLauncherTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun launcherOpensSecureLocalConversationsAndWithholdsHeldText() {
        check(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val keyguard = checkNotNull(context.getSystemService(KeyguardManager::class.java))
        check(!keyguard.isDeviceSecure) { "Expected a credential-free disposable emulator." }
        val launcher = NovaLauncherStore(context)
        val previousLayout = launcher.read()
        val askDefault = launcher.askForDefaultHome()
        val store = GuardianCaptureStore(context)
        val now = System.currentTimeMillis()
        val clock = GuardianInboxClock(now, SystemClock.elapsedRealtime(), -1)
        check(store.inboxRows(7, clock).isEmpty()) { "Use a disposable, empty Android test installation." }
        val pin = "436891"
        val readableBody = "Hello from the disposable emulator."
        val heldBody = "After everything I have done for you. Synthetic held fixture."
        val ordinary = GuardianCaptureEvent(0, "synthetic-read", now,
            listOf(GuardianCaptureEntry(now - 1, "synthetic-read", readableBody, "Readable fixture")))
        val held = ordinary.copy(conversation = "synthetic-held",
            entries = listOf(GuardianCaptureEntry(now - 1, "synthetic-held", heldBody, "Held fixture")))
        var home: ActivityScenario<NovaLauncherActivity>? = null
        var inbox: GuardianInboxActivity? = null
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }
        fun waitFor(text: String) {
            compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }
        withSyntheticCredentialCleanup(
            keyguard, pin, ::shell,
            { instrumentation.runOnMainSync { inbox?.finish() } },
            { home?.close() },
            { store.clear() },
            { assertTrue(launcher.save(previousLayout)) },
            { assertTrue(launcher.setAskForDefaultHome(askDefault)) },
        ) {
            assertTrue(shell("locksettings set-pin $pin").contains("Pin set", ignoreCase = true))
            compose.waitUntil(5_000) { keyguard.isDeviceSecure }
            assertTrue(launcher.setAskForDefaultHome(false))
            assertTrue(launcher.save(previousLayout.copy(configured = true)))
            listOf(ordinary, held).forEach { capture ->
                assertTrue(store.append(capture, 7, now, assess = false, clock = clock).allDurable)
                store.assessCaptured(capture, 7, clock, classifyWithoutExamples = true)
            }
            assertEquals(GuardianInboxSection.COOLING, store.notificationRows(held, 7, clock).single().section)
            val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(context, NovaLauncherActivity::class.java)
            home = ActivityScenario.launch<NovaLauncherActivity>(entry)
            home.onActivity {
                assertEquals(0, it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            }
            compose.onNodeWithTag("launcher-open-drawer").performClick()
            compose.onNodeWithTag("launcher-drawer-search").performTextInput("What")
            val component = LauncherBuiltIn.WHATS_UP.app(context.packageName).component
            compose.onNodeWithTag("launcher-app-$component").performClick()
            waitFor("Unlock Guardian Inbox")
            compose.onNodeWithText("What’s Up").assertIsDisplayed()
            compose.onNodeWithText("Readable fixture").assertDoesNotExist()
            compose.onNodeWithText(readableBody).assertDoesNotExist()
            instrumentation.runOnMainSync {
                inbox = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<GuardianInboxActivity>().single()
                assertTrue(checkNotNull(inbox).window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
            val launchedInbox = checkNotNull(inbox)
            compose.onNodeWithText("Unlock Guardian Inbox").performClick()
            fun credentialWindowFocused() = shell("dumpsys window").lineSequence().any {
                "mCurrentFocus=" in it && ("ConfirmLock" in it || "BiometricPrompt" in it)
            }
            compose.waitUntil(15_000) { credentialWindowFocused() }
            SystemClock.sleep(1_000) // Let Android expose the synthetic credential field.
            assertTrue("Expected the Android credential window before entering the synthetic PIN", credentialWindowFocused())
            fun submitCredential(attempt: Int) {
                android.util.Log.i("NovaUnlockTrace", "launcher: synthetic text injection requested; attempt=$attempt")
                shell("input -d 0 text $pin")
                SystemClock.sleep(250)
                // Some credential screens submit automatically. Do not send Enter to the returned inbox.
                val submitWhilePromptFocused = credentialWindowFocused()
                android.util.Log.i("NovaUnlockTrace", "launcher: Enter requested=$submitWhilePromptFocused; attempt=$attempt")
                if (submitWhilePromptFocused) shell("input -d 0 keyevent KEYCODE_ENTER")
            }
            fun originalInboxReturned(): Boolean {
                var returnedToInbox = false
                instrumentation.runOnMainSync {
                    returnedToInbox = launchedInbox.hasWindowFocus() &&
                        launchedInbox in ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                }
                return returnedToInbox
            }
            submitCredential(1)
            // Compose cannot query the inbox while Android's credential window owns focus.
            try {
                try {
                    compose.waitUntil(7_000) { originalInboxReturned() }
                } catch (_: androidx.compose.ui.test.ComposeTimeoutException) {
                    // Match the passing Guardian control: clear and retry once, only on the system prompt.
                    if (credentialWindowFocused()) {
                        shell("input -d 0 keyevent KEYCODE_MOVE_END ${"KEYCODE_DEL ".repeat(pin.length)}")
                        if (credentialWindowFocused()) submitCredential(2)
                    }
                    compose.waitUntil(15_000) { originalInboxReturned() }
                }
            } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                // Evidence collection must not replace the primary timeout or change the outcome.
                runCatching {
                    val currentFocus = shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus=" in it }.orEmpty()
                    val focusOwner = when {
                        "ConfirmDeviceCredential" in currentFocus -> "credential-wrapper"
                        "ConfirmLock" in currentFocus || "BiometricPrompt" in currentFocus -> "credential-input"
                        "GuardianInboxActivity" in currentFocus -> "guardian"
                        "NovaLauncherActivity" in currentFocus -> "launcher"
                        else -> "other"
                    }
                    instrumentation.runOnMainSync {
                        val resumed = ActivityLifecycleMonitorRegistry.getInstance()
                            .getActivitiesInStage(Stage.RESUMED)
                        val resumedInbox = resumed.filterIsInstance<GuardianInboxActivity>()
                        android.util.Log.i(
                            "NovaUnlockTrace",
                            "launcher: timeout focus=$focusOwner keyguardLocked=${keyguard.isKeyguardLocked} " +
                                "deviceLocked=${keyguard.isDeviceLocked} originalResumed=${launchedInbox in resumed} " +
                                "originalFocused=${launchedInbox.hasWindowFocus()} anotherInboxResumed=" +
                                "${resumedInbox.any { it !== launchedInbox }} anotherInboxFocused=" +
                                "${resumedInbox.any { it !== launchedInbox && it.hasWindowFocus() }} " +
                                "launcherResumed=${resumed.any { it is NovaLauncherActivity }}",
                        )
                    }
                }.onFailure { timeout.addSuppressed(it) }
                throw timeout
            }
            android.util.Log.i("NovaUnlockTrace", "launcher: original inbox resumed and focused")
            waitFor("Readable fixture")
            compose.onNodeWithText("Readable fixture").performClick()
            compose.onNodeWithText(readableBody).assertDoesNotExist()
            compose.onNodeWithText("Review message").performScrollTo().performClick()
            waitFor(readableBody)
            compose.onNodeWithText(readableBody).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Copy Message").assertDoesNotExist()
            compose.onNodeWithText("Save Screenshot").assertDoesNotExist()
            instrumentation.runOnMainSync {
                inbox = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<GuardianInboxActivity>().single()
                assertTrue(checkNotNull(inbox).window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                checkNotNull(inbox).onBackPressedDispatcher.onBackPressed()
            }
            waitFor("Held fixture")
            compose.onNodeWithText("Held fixture").performClick()
            compose.onNodeWithText(heldBody).assertDoesNotExist()
            compose.onNodeWithText("Review message").assertDoesNotExist()
        }
    }
}
