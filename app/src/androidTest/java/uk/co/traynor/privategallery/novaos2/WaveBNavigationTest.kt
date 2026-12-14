package uk.co.traynor.privategallery.novaos2

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.NovaLauncherScreen
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.novaos2.desktop.DesktopPreset
import uk.co.traynor.privategallery.novaos2.desktop.DesktopSettings
import uk.co.traynor.privategallery.novaos2.working.WorkingState

class WaveBNavigationTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule { 920 to 600 }).around(compose)

    @Test fun desktopWorkspaceAndActiveShiftKeepIndependentStateDuringNavigation() {
        check(compose.activity.packageName.endsWith(".hiddenprototype"))
        val desktop = NovaSystemConfig(compose.activity, "desktop-mode")
        val working = NovaSystemConfig(compose.activity, "working-mode")
        val phase = InstrumentationRegistry.getArguments().getString("waveBProcess")
        require(phase == null || phase == "seed" || phase == "verify")
        if (phase != "verify") {
            assertNull(desktop.read())
            assertNull(working.read())
        }
        var keepSeed = false
        try {
            val protected = mutableStateOf(false)
            showLauncher(protected = { protected.value })
            compose.onNodeWithContentDescription("Launcher settings").performClick()
            compose.onNodeWithText("NovaOS systems").performClick()
            compose.onNodeWithText("Working Mode").performClick()
            val start = compose.onNodeWithTag("start-working-shift")
            if (phase != "verify") {
                compose.waitUntil(10_000) { start.isDisplayed() }
                start.performClick()
            }
            val driving = compose.onNodeWithTag("enter-driving-mode")
            compose.waitUntil(10_000) { driving.isDisplayed() }
            if (phase == null) {
                val startedShift = requireNotNull(WorkingState.decode(working.read()?.let(::JSONObject)).active)
                driving.performClick()
                compose.waitUntil(10_000) { compose.onNodeWithTag("driving-speed").isDisplayed() }
                compose.onNodeWithText("Leave Driving Mode").assertIsDisplayed().performClick()
                compose.onNodeWithText("I’m parked").assertIsDisplayed().performClick()
                try {
                    compose.waitUntil(10_000) { LauncherEnvironment.current(compose.activity) == LauncherEnvironment.NORMAL }
                } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                    val activeDriving = working.read()?.let { WorkingState.decode(JSONObject(it)).active?.driving }
                    throw AssertionError("Parked confirmation did not restore the launcher. Active shift driving: $activeDriving", timeout)
                }
                val active = requireNotNull(WorkingState.decode(working.read()?.let(::JSONObject)).active)
                assertFalse("Parked confirmation must preserve the shift and clear driving state", active.driving)
                assertEquals(startedShift.startedElapsedMillis, active.startedElapsedMillis)
                val dashboard = compose.onNodeWithTag("driving-home")
                compose.waitUntil(10_000) { !dashboard.isDisplayed() }
                val workingActions = compose.onAllNodesWithTag("enter-driving-mode")
                val settings = compose.onNodeWithContentDescription("Launcher settings")
                val systems = compose.onNodeWithText("NovaOS systems")
                val hub = compose.onNodeWithTag("novaos-systems-hub")
                compose.waitUntil(10_000) {
                    workingActions.fetchSemanticsNodes().isNotEmpty() ||
                        hub.isDisplayed() || settings.isDisplayed() || systems.isDisplayed()
                }
                if (workingActions.fetchSemanticsNodes().isEmpty()) {
                    if (!hub.isDisplayed()) {
                        if (settings.isDisplayed()) settings.performClick()
                        systems.assertIsDisplayed().performClick()
                    }
                    compose.onNodeWithText("Working Mode").assertIsDisplayed().performClick()
                }
                compose.waitUntil(10_000) { workingActions.fetchSemanticsNodes().isNotEmpty() }
                driving.performScrollTo().assertIsDisplayed()
            }
            val shiftRecord = requireNotNull(working.read())
            compose.onNodeWithContentDescription("Back").performClick()

            compose.onNodeWithText("Desktop Mode").performClick()
            val split = compose.onNodeWithTag("desktop-split")
            compose.waitUntil(10_000) { split.isDisplayed() }
            if (phase == null) captureNovaSystem("wave-b-desktop-landscape")
            val gaming = compose.onNodeWithText("Gaming")
            compose.waitUntil(10_000) { gaming.isDisplayed() }
            if (phase != "verify") gaming.performClick()
            compose.waitUntil(10_000) { DesktopSettings.decode(desktop.read()).preset == DesktopPreset.GAMING }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Working Mode").performClick()
            compose.waitUntil(10_000) { driving.isDisplayed() }
            driving.assertIsDisplayed()
            assertEquals(shiftRecord, working.read())
            val desktopRecord = requireNotNull(desktop.read())
            if (phase == null) {
                compose.runOnIdle { protected.value = true }
                compose.waitUntil(10_000) { !compose.onNodeWithTag("novaos2-panel").isDisplayed() }
                compose.onNodeWithTag("novaos2-panel").assertDoesNotExist()
                assertEquals(shiftRecord, working.read())
                assertEquals(desktopRecord, desktop.read())
            } else {
                val records = shiftRecord + "\u0000" + desktopRecord
                val digest = MessageDigest.getInstance("SHA-256").digest(records.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                    putString("waveBMarker", "${Process.myPid()}:$digest")
                })
                keepSeed = phase == "seed"
            }
        } finally {
            if (!keepSeed) {
                LauncherEnvironment.NORMAL.activate(compose.activity)
                desktop.clear()
                working.clear()
            }
        }
    }

    @Test fun stationaryWorkingModeHandlesNearbyDevicesPermissionChanges() {
        check(compose.activity.packageName.endsWith(".hiddenprototype"))
        val working = NovaSystemConfig(compose.activity, "working-mode")
        assertNull(working.read())
        val saved = WorkingState().setVehicle("02:01:02:03:04:05", automatic = true, driveOnConnect = true)
            .encode().toString()
        val nearbyGranted = mutableStateOf(false)
        val revokeOnLookup = AtomicBoolean(false)
        val bluetoothLookups = AtomicInteger()
        val context = object : ContextWrapper(compose.activity) {
            override fun getApplicationContext(): Context = this

            override fun checkSelfPermission(permission: String): Int {
                if (permission != Manifest.permission.BLUETOOTH_CONNECT) return super.checkSelfPermission(permission)
                return if (nearbyGranted.value) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            }

            override fun getSystemService(name: String): Any? {
                if (name != Context.BLUETOOTH_SERVICE) return super.getSystemService(name)
                bluetoothLookups.incrementAndGet()
                if (revokeOnLookup.getAndSet(false)) {
                    Snapshot.withMutableSnapshot { nearbyGranted.value = false }
                    throw SecurityException("Synthetic Nearby devices permission revocation")
                }
                return null
            }
        }
        try {
            working.write(saved)
            showLauncher(context = context)
            compose.onNodeWithContentDescription("Launcher settings").performClick()
            compose.onNodeWithText("NovaOS systems").performClick()

            fun openChooser(granted: Boolean = false, revokeDuringLookup: Boolean = false): Int {
                val beforeEntering = bluetoothLookups.get()
                compose.onNodeWithText("Working Mode").performClick()
                val start = compose.onNodeWithTag("start-working-shift")
                compose.waitUntil(10_000) { start.isDisplayed() }
                compose.onNodeWithTag("enter-driving-mode").assertDoesNotExist()
                if (granted) compose.waitUntil(10_000) { bluetoothLookups.get() > beforeEntering }
                val beforeChooser = bluetoothLookups.get()
                revokeOnLookup.set(revokeDuringLookup)
                compose.onNodeWithText("Change vehicle activation").performScrollTo().performClick()
                compose.onNodeWithText("Use paired vehicle").assertIsNotEnabled()
                return beforeChooser
            }

            fun leaveWorkingMode() {
                compose.onNodeWithText("Cancel").performClick()
                compose.onNodeWithContentDescription("Back").performClick()
            }

            openChooser()
            compose.onNodeWithText("Allow Nearby devices").assertIsDisplayed()
            assertEquals(0, bluetoothLookups.get())
            leaveWorkingMode()

            nearbyGranted.value = true
            val beforeGrantLookup = openChooser(granted = true)
            val unavailable = compose.onNodeWithText("Paired devices unavailable. Check that Bluetooth is on.")
            compose.waitUntil(10_000) { unavailable.isDisplayed() && bluetoothLookups.get() > beforeGrantLookup }
            compose.onNodeWithText("Allow Nearby devices").assertDoesNotExist()
            leaveWorkingMode()

            val beforeRevokedLookup = openChooser(granted = true, revokeDuringLookup = true)
            val allowNearby = compose.onNodeWithText("Allow Nearby devices")
            compose.waitUntil(10_000) { !nearbyGranted.value && allowNearby.isDisplayed() }
            assertEquals(beforeRevokedLookup + 1, bluetoothLookups.get())
            leaveWorkingMode()

            val afterRevokedLookup = bluetoothLookups.get()
            openChooser()
            allowNearby.assertIsDisplayed()
            assertEquals(afterRevokedLookup, bluetoothLookups.get())
            assertEquals(saved, working.read())
        } finally {
            working.clear()
        }
    }

    private fun showLauncher(context: Context = compose.activity, protected: () -> Boolean = { false }) {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        val actions = LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
            selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
            setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
            exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> })
        val launcher = NovaLauncherState(configured = true)
        val platform = LauncherNovaSystemsActions({ !protected() }, { false }, { false }, { false }, { false })
        compose.setContent {
            CompositionLocalProvider(LocalContext provides context) {
                PrivateGalleryTheme(AppTheme.DARK) {
                    NovaLauncherScreen(
                        state = launcher,
                        apps = emptyList(),
                        shortcuts = emptyList(),
                        decisions = emptyMap(),
                        isDefaultHome = true,
                        outsideProtection = false,
                        actions = actions,
                        launcherProtected = protected(),
                        novaSystems = platform,
                    )
                }
            }
        }
    }
}
