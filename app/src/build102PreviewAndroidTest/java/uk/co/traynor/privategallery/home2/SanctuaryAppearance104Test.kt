package uk.co.traynor.privategallery.home2

import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.sanctuary.*
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class SanctuaryAppearance104Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val preview = InstrumentationRegistry.getArguments().getString("novaosBuild102Preview") == "true"
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule {
        if (preview) 398 to 880 else null
    }).around(compose)

    @Test fun savedGamingDurationAndActiveSession() {
        val memory = object : SanctuaryPersistence {
            private var snapshot: SanctuarySnapshot? = null
            override fun read() = snapshot
            override fun write(value: SanctuarySnapshot): Boolean {
                snapshot = value
                return true
            }
        }
        var elapsed = 0L
        fun reopen() = SanctuaryStore(memory) { SanctuaryTime(1_000_000_000L + elapsed, 120_000L + elapsed, 1) }
        val original = reopen()
        val gaming = SanctuaryMode.GAMING
        check(original.savePreset(gaming, original.preset(gaming).copy(minutes = 2, blockedNovaApps = setOf("notes"))))
        val store = reopen()
        val presets = SanctuaryMode.entries.associateWith(store::preset)
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK) {
                Surface {
                    SanctuaryHome(store, mapOf("com.google.android.youtube" to "YouTube"),
                        mapOf("calculator" to "Calculator", "notes" to "Notes"), "Android protection is inactive",
                        store::start, {}, {}, {}, {}, onPhone = {})
                }
            }
        }
        val labels = mapOf("gaming" to "2 minutes", "learning" to "1 hour", "self_care" to "1 hour 30 minutes",
            "work" to "4 hours", "panic" to "12 hours")
        for ((mode, duration) in labels) {
            compose.onNodeWithTag("sanctuary-mode-$mode").assertTextContains(duration)
        }
        compose.onNodeWithTag("sanctuary-mode-gaming").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("sanctuary-duration-summary").performScrollTo().assertTextEquals("2 minutes")
        capture("sanctuary-selector")
        compose.onNodeWithTag("sanctuary-start").performScrollTo().performClick()
        compose.onNodeWithTag("sanctuary-countdown").assertIsDisplayed().assertTextEquals("00:02:00")
        compose.onNodeWithTag("sanctuary-protection-status").assertTextEquals("Android protection is inactive")
        compose.onNodeWithTag("sanctuary-launch-internal-notes").assertDoesNotExist()
        compose.onNodeWithTag("sanctuary-launch-internal-calculator").assertExists()
        capture("sanctuary-active")
        compose.runOnIdle { elapsed = 61_000L }
        compose.mainClock.advanceTimeBy(600L)
        compose.onNodeWithTag("sanctuary-countdown").assertTextEquals("00:00:59")
        compose.onNodeWithTag("sanctuary-open-phone").performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            val restored = reopen()
            check(restored.current.value?.mode == gaming)
            check(SanctuaryMode.entries.associateWith(restored::preset) == presets)
        }
    }

    private fun capture(name: String) {
        if (!preview) return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(Build.VERSION.SDK_INT == 37 && context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        check(installed.longVersionCode == 104L && installed.versionName == "2.3.0-TEST-ONLY")
        val emulator = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("getprop ro.kernel.qemu"),
        ).bufferedReader().use { it.readText().trim() }
        check(emulator == "1")
        compose.runOnIdle {
            check(compose.activity.hasWindowFocus() &&
                compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
        }
        val root = File(checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")))
        root.mkdirs()
        val target = File(root, "$name.png")
        check(!target.exists())
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
