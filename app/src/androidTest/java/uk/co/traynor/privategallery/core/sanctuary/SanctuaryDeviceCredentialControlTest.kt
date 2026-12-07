package uk.co.traynor.privategallery.core.sanctuary

import android.app.KeyguardManager
import android.app.UiAutomation
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.BuildConfig

@RunWith(AndroidJUnit4::class)
class SanctuaryDeviceCredentialControlTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun normalPlatformPromptReturnsDeviceCredential() {
        check(Build.VERSION.SDK_INT == 37 && BuildConfig.DEBUG && context.packageName.endsWith(".hiddenprototype") &&
            shell("getprop ro.kernel.qemu").trim() == "1")
        val keyguard = requireNotNull(context.getSystemService(KeyguardManager::class.java))
        check(!keyguard.isDeviceSecure) { "A disposable emulator without an existing screen lock is required" }
        val pin = "436890"
        val cancellation = CancellationSignal()
        val terminal = AtomicReference<Pair<String, String>?>(null)
        val started = SystemClock.elapsedRealtime()

        fun record(category: String, type: String = "unavailable") {
            if (!cancellation.isCanceled) {
                val elapsed = SystemClock.elapsedRealtime() - started
                Log.i("SanctuaryControlTrace", "elapsed_ms=$elapsed category=$category type=$type")
            }
        }

        fun finish(category: String, type: String = "unavailable") {
            if (!cancellation.isCanceled) {
                record(category, type)
                terminal.compareAndSet(null, category to type)
            }
        }

        try {
            check(shell("locksettings set-pin $pin").contains("Pin set", ignoreCase = true)) {
                "Synthetic screen lock setup failed"
            }
            await("synthetic screen lock configured") { keyguard.isDeviceSecure }
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                try {
                    scenario.onActivity { host ->
                        record("prompt_requested")
                        BiometricPrompt.Builder(host)
                            .setTitle("Pause Android app protection for five minutes")
                            .setSubtitle("Confirm your Android screen lock")
                            .setAllowedAuthenticators(DEVICE_CREDENTIAL)
                            .build()
                            .authenticate(cancellation, host.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    val type = when (result.authenticationType) {
                                        BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> "device_credential"
                                        BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> "biometric"
                                        else -> "unknown"
                                    }
                                    finish("succeeded", type)
                                }

                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                    finish("error")
                                }

                                override fun onAuthenticationFailed() {
                                    record("failed")
                                }
                            })
                    }
                    var focusedSince: Long? = null
                    await("Android BiometricPrompt owns stable window focus") {
                        val focused = shell("dumpsys window").lineSequence().any {
                            "mCurrentFocus=" in it && it.trimEnd().endsWith(" BiometricPrompt}")
                        }
                        val now = SystemClock.elapsedRealtime()
                        focusedSince = if (focused) focusedSince ?: now else null
                        focusedSince?.let { now - it >= 1_000L } == true
                    }
                    record("input_requested")
                    shell("input keyevent ${pin.map { "KEYCODE_$it" }.joinToString(" ")} KEYCODE_ENTER")
                    record("input_returned")
                    await("public Android credential callback observed") { terminal.get() != null }
                    assertEquals("succeeded" to "device_credential", terminal.get())
                } finally {
                    cancellation.cancel()
                }
            }
        } finally {
            val cleared = shell("locksettings clear --old $pin")
            check(!keyguard.isDeviceSecure || cleared.contains("Lock credential cleared", ignoreCase = true)) {
                "Synthetic screen lock cleanup failed"
            }
            shell("wm dismiss-keyguard")
        }
    }

    private fun shell(command: String): String {
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {
            it.readBytes().decodeToString()
        }
    }

    private fun await(label: String, condition: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 15_000L
        while (SystemClock.elapsedRealtime() < until) {
            if (condition()) return
            SystemClock.sleep(150)
        }
        error(label)
    }
}
