package uk.co.traynor.privategallery.launcher

import android.os.Build
import android.os.ParcelFileDescriptor
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherLiveClock115Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 700 to 880 else 390 to 850
    }).around(compose)
    private val dual = LauncherStatusSnapshot(battery = 33, charging = false, wifiConnected = false,
        simLevels = listOf(1 to 1, 2 to 4), dnd = true, mobileStatus = LauncherMobileStatus.AVAILABLE,
        simNetworkTypes = mapOf(1 to "4G", 2 to "5G"), simInService = mapOf(1 to true, 2 to true))

    @Test fun coverDualSimAndDisconnectedWifi() = viewport(false)
    @Test fun innerDualSimOneSpaciousStatusRow() = viewport(true)

    private fun viewport(inner: Boolean) {
        val state = mutableStateOf(dual)
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                NovaIntegratedClock("7:31 pm", "Friday, 1 January", !inner, false, Modifier.fillMaxWidth(), state.value, inner)
            }
        }
        compose.onNodeWithText("7:31 pm").assertIsDisplayed()
        compose.onNodeWithText("Friday, 1 January").assertIsDisplayed()
        compose.onNodeWithContentDescription("Battery 33 percent, Not charging").assertIsDisplayed()
        compose.onNodeWithContentDescription("Wi-Fi disconnected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Do Not Disturb on").assertIsDisplayed()
        compose.onNodeWithContentDescription("SIM 1, signal 1 of 4, 4G").assertIsDisplayed()
        compose.onNodeWithContentDescription("SIM 2, signal 4 of 4, 5G").assertIsDisplayed()
        compose.onAllNodesWithTag("nova-status-sim-1").assertCountEquals(1)
        compose.onAllNodesWithTag("nova-status-sim-2").assertCountEquals(1)
        if (inner) {
            compose.onNodeWithTag("nova-status-inner").assertIsDisplayed()
            val a = compose.onNodeWithTag("nova-status-sim-1").fetchSemanticsNode().boundsInRoot
            val b = compose.onNodeWithTag("nova-status-sim-2").fetchSemanticsNode().boundsInRoot
            assertTrue("SIM indicators must share the inner row", kotlin.math.abs(a.top - b.top) < 3f)
            assertTrue(b.left >= a.right)
        } else compose.onNodeWithTag("nova-status-cover").assertIsDisplayed()
        capture(if (inner) "clock-115-inner" else "clock-115-cover")
        compose.runOnIdle { state.value = dual.copy(battery = 8, charging = true, wifiConnected = true,
            wifiLevel = 3, simLevels = listOf(2 to null), simNetworkTypes = emptyMap(),
            simInService = mapOf(2 to false), dnd = false) }
        compose.onNodeWithContentDescription("Battery 8 percent, Charging").assertIsDisplayed()
        compose.onNodeWithContentDescription("Wi-Fi connected, signal 3 of 4").assertIsDisplayed()
        compose.onNodeWithTag("nova-status-sim-1").assertDoesNotExist()
        compose.onNodeWithContentDescription("SIM 2, no service").assertIsDisplayed()
        compose.onNodeWithContentDescription("Do Not Disturb off").assertIsDisplayed()
    }

    @Test fun coverLargeFontDenialUnknownAndAirplaneNeverInventSignal() {
        val state = mutableStateOf(LauncherStatusSnapshot(mobileStatus = LauncherMobileStatus.PERMISSION_DENIED,
            wifiPermissionDenied = true, airplaneMode = true))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    NovaIntegratedClock("7:31 pm", "Friday, 1 January", true, false, Modifier.fillMaxWidth(), state.value, false)
                }
            }
        }
        compose.onNodeWithContentDescription("Mobile signal access denied, airplane mode").assertIsDisplayed()
        compose.onNodeWithContentDescription("Wi-Fi access denied").assertIsDisplayed()
        compose.onNodeWithContentDescription("Battery unavailable, Charge state unavailable").assertIsDisplayed()
        compose.onNodeWithContentDescription("Do Not Disturb unavailable").assertIsDisplayed()
        compose.onNodeWithTag("nova-status-sim-1").assertDoesNotExist()
        compose.runOnIdle { state.value = dual.copy(mobileStatus = LauncherMobileStatus.AIRPLANE, airplaneMode = true) }
        // Stale fixture values must not be displayed as a signal in airplane mode.
        compose.onNodeWithContentDescription("SIM 1, airplane mode").assertIsDisplayed()
        compose.onNodeWithContentDescription("SIM 2, airplane mode").assertIsDisplayed()
        compose.runOnIdle { state.value = LauncherStatusSnapshot(mobileStatus = LauncherMobileStatus.NO_SIM) }
        compose.onNodeWithContentDescription("No active SIM").assertIsDisplayed()
        assertEquals("5G", launcherMobileTechnology(TelephonyManager.NETWORK_TYPE_NR))
        assertEquals("4G", launcherMobileTechnology(TelephonyManager.NETWORK_TYPE_LTE))
        assertNull(launcherMobileTechnology(TelephonyManager.NETWORK_TYPE_UNKNOWN))
        assertNull(launcherMobileTechnology(TelephonyManager.NETWORK_TYPE_IWLAN))
        assertTrue(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, true, true, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, false, true, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, true, false, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.ONE_UI, true, true, true))
        assertTrue(launcherHomeStatusBarOverride(LauncherStatusMode.HIDDEN, true, true, true))
    }

    @Test fun coverLiveBatteryBroadcastWhileActiveAndStatusHandoff() {
        verifyEmulator()
        val active = mutableStateOf(true)
        val integrated = mutableStateOf(true)
        try {
            shell("dumpsys battery set level 47")
            shell("dumpsys battery set status 2")
            compose.setContent {
                CompositionLocalProvider(LocalIntegratedHomeStatus provides integrated.value) {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        LauncherThemeClock(LauncherAppearance(), true, statusActive = active.value)
                    }
                }
            }
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Battery 47 percent, Charging").fetchSemanticsNodes().isNotEmpty() }
            shell("dumpsys battery set level 12")
            shell("dumpsys battery set status 3")
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Battery 12 percent, Not charging").fetchSemanticsNodes().isNotEmpty() }
            compose.runOnIdle { active.value = false; integrated.value = false }
            compose.onNodeWithTag("nova-clock-status").assertDoesNotExist()
            compose.runOnIdle { active.value = true; integrated.value = true }
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Battery 12 percent, Not charging").fetchSemanticsNodes().isNotEmpty() }
        } finally { shell("dumpsys battery reset") }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    private fun verifyEmulator() {
        val i = InstrumentationRegistry.getInstrumentation()
        check(Build.VERSION.SDK_INT == 37 && i.targetContext.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        check(shell("getprop ro.kernel.qemu") == "1")
    }

    private fun capture(name: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        verifyEmulator()
        val dir = File(output, "nova115-updates-about").apply { check(isDirectory || mkdirs()) }
        File(dir, "$name.png").outputStream().use {
            check(compose.onNodeWithTag("nova-clock-status").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
