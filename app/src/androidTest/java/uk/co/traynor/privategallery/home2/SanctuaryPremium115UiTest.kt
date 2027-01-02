package uk.co.traynor.privategallery.home2

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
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

/** Disposable in-memory policy only. No credentials, contacts, actual app launches or services. */
class SanctuaryPremium115UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("cover")) 320 to 760 else 700 to 880
    }).around(compose)

    @Test fun coverPremiumSessionAndModePicker() = exercise(false)
    @Test fun innerPremiumSessionAndModePicker() = exercise(true)

    private fun exercise(inner: Boolean) {
        val preferences = compose.activity.getSharedPreferences("nova_system_appearance", Context.MODE_PRIVATE)
        val previous = preferences.getString("appearance", null)
        check(preferences.edit().putString("appearance", "premium").commit())
        val memory = object : SanctuaryPersistence {
            private var snapshot: SanctuarySnapshot? = null
            override fun read() = snapshot
            override fun write(value: SanctuarySnapshot): Boolean {
                snapshot = value
                return true
            }
        }
        var elapsed = 0L
        var phoneRequests = 0
        var launches = 0
        val review = mutableStateOf(false)
        val store = SanctuaryStore(memory) { SanctuaryTime(1_000_000_000L + elapsed, 120_000L + elapsed, 1) }
        val mode = SanctuaryMode.GAMING
        check(store.savePreset(mode, store.preset(mode).copy(minutes = 3,
            androidApps = setOf("com.google.android.youtube"), blockedNovaApps = setOf("notes"))))
        val display = if (inner) "inner" else "cover"
        try {
            compose.setContent {
                PrivateGalleryTheme(AppTheme.DARK, useSystemAppearanceMode = false) {
                    Surface {
                        if (review.value) {
                            SanctuarySettings(store, onEnded = { error("Fixture must not end session") },
                                onBack = { review.value = false }, exitOnly = true, onPhone = { phoneRequests++ })
                        } else {
                            SanctuaryHome(
                                store, mapOf("com.google.android.youtube" to "YouTube", "com.whatsapp" to "WhatsApp"),
                                mapOf("calculator" to "Calculator", "arcade" to "Arcade", "notes" to "Notes"),
                                "Android protection is inactive", store::start, {},
                                { launches++ }, { launches++ }, {},
                                onPhone = { phoneRequests++ }, onReviewEnd = { review.value = true },
                            )
                        }
                    }
                }
            }
            val modes = mapOf("gaming" to "3 minutes", "learning" to "1 hour", "work" to "4 hours",
                "self_care" to "1 hour 30 minutes", "panic" to "12 hours")
            for ((name, duration) in modes) {
                compose.onNodeWithTag("sanctuary-mode-$name").assertTextContains(duration)
            }
            compose.onNodeWithTag("sanctuary-mode-gaming").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithTag("sanctuary-duration-summary").performScrollTo().assertTextEquals("3 minutes")
            compose.onNodeWithTag("sanctuary-pinned-session-layout").assertDoesNotExist()
            compose.onNodeWithTag("sanctuary-emergency-access").assertDoesNotExist()
            compose.onNodeWithTag("sanctuary-end-session-review").assertDoesNotExist()
            capture("sanctuary-$display-modes")
            compose.onNodeWithTag("sanctuary-start").performScrollTo().performClick()
            compose.onNodeWithTag("sanctuary-protected-time-ring").assertIsDisplayed()
            compose.onNodeWithTag("sanctuary-countdown").assertTextEquals("00:03:00")
            compose.onNodeWithTag("sanctuary-protection-status").assertTextEquals("Android protection is inactive")
            try {
                compose.onNodeWithTag("sanctuary-pinned-session-layout").assertExists()
                compose.onNodeWithTag("sanctuary-emergency-access").assertIsDisplayed()
                compose.onNodeWithTag("sanctuary-end-session-review").assertIsDisplayed()
            } catch (failure: AssertionError) {
                // Sanitised in-memory emulator fixture only. Keep the original
                // failing assertion, but retain actual rendered geometry for diagnosis.
                runCatching { capture("sanctuary-$display-active-diagnostic") }
                fun diagnosticBounds(tag: String, unmerged: Boolean): String = runCatching {
                    compose.onNodeWithTag(tag, useUnmergedTree = unmerged)
                        .fetchSemanticsNode().boundsInRoot.toString()
                }.getOrElse { it.message ?: it.javaClass.simpleName }
                val tags = listOf("sanctuary-pinned-session-layout", "sanctuary-emergency-access",
                    "sanctuary-end-session-review", "sanctuary-open-phone")
                val bounds = tags.joinToString("\n") { tag ->
                    "$tag: merged=${diagnosticBounds(tag, false)}; unmerged=${diagnosticBounds(tag, true)}"
                }
                val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString() }
                    .getOrElse { it.message ?: it.javaClass.simpleName }
                throw AssertionError("Critical controls not displayed:\n$bounds\n$tree", failure)
            }
            compose.onNodeWithTag("sanctuary-launch-internal-notes").assertDoesNotExist()
            compose.onNodeWithTag("sanctuary-launch-android-com.whatsapp").assertDoesNotExist()
            compose.onNodeWithTag("sanctuary-launch-internal-calculator").assertExists()
            compose.onNodeWithTag("sanctuary-launch-android-com.google.android.youtube").assertExists()
            capture("sanctuary-$display-active")
            compose.runOnIdle { elapsed = 61_000L }
            compose.mainClock.advanceTimeBy(600L)
            compose.onNodeWithTag("sanctuary-countdown").assertTextEquals("00:01:59")
            val sessionId = compose.runOnIdle { checkNotNull(store.current.value).id }
            compose.onNodeWithTag("sanctuary-emergency-access").performClick()
            compose.onNodeWithTag("sanctuary-launch-internal-calculator").performScrollTo().performClick()
            compose.runOnIdle {
                check(phoneRequests == 1 && launches == 1)
                check(store.current.value?.id == sessionId)
            }
            compose.onNodeWithTag("sanctuary-open-phone").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("sanctuary-restriction-summary").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("sanctuary-emergency-access").assertIsDisplayed()
            compose.onNodeWithTag("sanctuary-end-session-review").assertIsDisplayed().performClick()
            compose.onNodeWithTag("sanctuary-settings").assertIsDisplayed()
            compose.onNodeWithTag("sanctuary-end-review").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithTag("sanctuary-end-phrase").performScrollTo().performTextInput(SanctuaryStore.END_PHRASE)
            compose.onNodeWithTag("sanctuary-end-review").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithTag("sanctuary-confirm-end").assertDoesNotExist()
            compose.runOnIdle { check(store.current.value?.id == sessionId) }
        } finally {
            preferences.edit().apply {
                if (previous == null) remove("appearance") else putString("appearance", previous)
            }.commit()
        }
    }

    private fun capture(name: String) {
        val arguments = InstrumentationRegistry.getArguments()
        val output = arguments.getString("additionalTestOutputDir") ?: return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(Build.VERSION.SDK_INT == 37 && context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        val emulator = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("getprop ro.kernel.qemu"),
        ).bufferedReader().use { it.readText().trim() }
        check(emulator == "1")
        compose.runOnIdle {
            check(compose.activity.hasWindowFocus() &&
                compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
        }
        val directory = File(output, "nova115-updates-about").apply { check(isDirectory || mkdirs()) }
        val target = File(directory, "$name.png")
        check(!target.exists())
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
