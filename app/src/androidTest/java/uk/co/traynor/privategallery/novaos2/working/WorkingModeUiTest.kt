package uk.co.traynor.privategallery.novaos2.working

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import java.io.File
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.LauncherNovaSystemsActions
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.NovaDrivingHome
import uk.co.traynor.privategallery.novaos2.NovaSystemHost
import uk.co.traynor.privategallery.novaos2.NovaSystemId
import uk.co.traynor.privategallery.novaos2.NovaSystemsPanel
import uk.co.traynor.privategallery.novaos2.novaSystemFeatures
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class WorkingModeUiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule {
        when {
            it.startsWith("accessible") -> 375 to 470
            it.startsWith("landscape") -> 760 to 440
            it.startsWith("inner") -> 820 to 920
            it.startsWith("compact") -> 375 to 610
            else -> 375 to 850
        }
    }).around(compose)

    @Test fun coverDrivingHidesEditingAndFinishingPersistsTheShift() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        persisted.clear()
        try {
            show(routeDrivingEnvironment = true)
            val start = compose.onNodeWithTag("start-working-shift")
            compose.waitUntil(10_000) { start.isDisplayed() }
            start.performClick()
            val enter = compose.onNodeWithTag("enter-driving-mode")
            compose.waitUntil(10_000) { enter.isDisplayed() }
            enter.performClick()

            val speed = compose.onNodeWithTag("driving-speed")
            compose.waitUntil(10_000) { speed.isDisplayed() }
            speed.assertIsDisplayed()
            val dashboard = compose.onNodeWithTag("driving-home")
            compose.waitUntil(10_000) { dashboard.isDisplayed() }
            dashboard.assertIsDisplayed()
            compose.onNodeWithText("Record shift totals").assertDoesNotExist()
            compose.onNodeWithText("Work apps").assertDoesNotExist()
            compose.onNodeWithText("Shift Tracker summary").assertDoesNotExist()
            captureNovaSystem("working-cover-driving")
            compose.onNodeWithContentDescription("Emergency phone").assertIsDisplayed().assertIsEnabled()
            compose.onNodeWithText("What’s Up").assertIsDisplayed()
            compose.onNodeWithText("Samsung Internet").assertIsDisplayed()
            compose.onNodeWithText("ChatGPT").assertIsDisplayed()

            compose.onNodeWithText("Leave Driving Mode").performClick()
            compose.onNodeWithText("I’m parked").performClick()
            compose.waitUntil(10_000) { enter.isDisplayed() }
            compose.onNodeWithTag("driving-home").assertDoesNotExist()
            compose.onNodeWithText("End shift").performScrollTo().performClick()
            compose.waitUntil(10_000) { start.isDisplayed() }
            val state = WorkingState.decode(persisted.read()?.let(::JSONObject))
            assertNotNull(state.previous)
            assertFalse(state.active?.driving ?: false)
        } finally { persisted.clear() }
    }

    @Test fun coverMissingTrackerExplainsUnavailableSourceAndOffersNoUnboundWidget() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        persisted.clear()
        try {
            show()
            compose.waitUntil(10_000) { compose.onNodeWithTag("start-working-shift").isDisplayed() }
            compose.onNodeWithText("The stable Shift Tracker app is unavailable in this profile.")
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Show shift summary").assertDoesNotExist()
            compose.onNodeWithText("Choose a Home widget").assertDoesNotExist()
        } finally { persisted.clear() }
    }

    @Test fun coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        val maps = LauncherApp("com.google.android.apps.maps/.Main", "com.google.android.apps.maps", "Test Maps")
        val music = LauncherApp("com.spotify.music/.Main", "com.spotify.music", "Test Music")
        val gig = LauncherApp("com.ubercab.driver/.Main", "com.ubercab.driver", "Test Gig App")
        val launches = mutableListOf<LauncherApp>()
        persisted.clear()
        try {
            persisted.write(WorkingState(
                active = WorkingSession(System.currentTimeMillis(), SystemClock.elapsedRealtime(), driving = true),
                shortcuts = mapOf(
                    WorkingShortcut.NAVIGATION to maps.component,
                    WorkingShortcut.AUDIO to music.component,
                    WorkingShortcut.ROAD_INFORMATION to gig.component,
                ),
            ).encode().toString())
            show(apps = listOf(maps, music, gig), standaloneDriving = true, launch = { launches += it; true })

            val navigation = compose.onNodeWithTag("driving-shortcut-navigation")
            compose.waitUntil(10_000) { navigation.isDisplayed() }
            compose.onNodeWithText(maps.label).assertIsDisplayed()
            navigation.assertIsEnabled().assertHeightIsAtLeast(80.dp).performClick()
            compose.onNodeWithTag("driving-shortcut-audio")
                .assertIsEnabled().assertHeightIsAtLeast(80.dp).performClick()
            compose.onNodeWithText(music.label).assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(maps, music), launches) }
            compose.onNodeWithTag("driving-shortcut-road_information").assertDoesNotExist()
            compose.onNodeWithTag("driving-shortcut-uber").assertIsDisplayed().assertIsEnabled().performClick()
            compose.onNodeWithText("Parked?").assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(maps, music), launches) }
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Work apps").assertDoesNotExist()
        } finally { persisted.clear() }
    }

    @Test fun coverDrivingCategoriesAndExplicitParkedHandoffWithoutGps() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        val courier = LauncherApp("com.ubercab.driver/.Main", "com.ubercab.driver", "Test Gig App")
        val launches = mutableListOf<LauncherApp>()
        persisted.clear()
        try {
            persisted.write(WorkingState(
                active = WorkingSession(System.currentTimeMillis(), SystemClock.elapsedRealtime(), driving = true),
            ).encode().toString())
            show(apps = listOf(courier), standaloneDriving = true, launch = { launches += it; true })
            compose.waitUntil(10_000) { compose.onNodeWithTag("driving-home").isDisplayed() }
            for (section in listOf("general", "dominos", "gig")) {
                compose.onNodeWithTag("driving-category-$section").assertIsDisplayed()
            }
            // Missing GPS offers only a parked exit — no in-mode courier launch.
            compose.onNodeWithTag("driving-shortcut-uber").assertIsEnabled().performClick()
            compose.onNodeWithText("Parked?").assertIsDisplayed()
            compose.runOnIdle { assertTrue(launches.isEmpty()) }
            compose.onNodeWithText("Cancel").performClick()
            assertTrue(checkNotNull(WorkingState.decode(persisted.read()?.let(::JSONObject)).active).driving)
            compose.onNodeWithText("Leave Driving Mode").performClick()
            compose.onNodeWithText("Leave and open Test Gig App").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { launches == listOf(courier) }
            val after = WorkingState.decode(persisted.read()?.let(::JSONObject))
            assertNotNull(after.active)
            assertFalse(checkNotNull(after.active).driving)
        } finally { persisted.clear() }
    }

    @Test fun coverDrivingParkedTileAndDockHandoffRequiresConfirmation() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        val courier = LauncherApp("com.ubercab.driver/.Main", "com.ubercab.driver", "Test Gig App")
        val browser = LauncherApp("com.sec.android.app.sbrowser/.Main", "com.sec.android.app.sbrowser", "Test Browser")
        val launches = mutableListOf<LauncherApp>()
        persisted.clear()
        try {
            val active = WorkingSession(System.currentTimeMillis(), SystemClock.elapsedRealtime(), driving = true)
            persisted.write(WorkingState(active = active).encode().toString())
            show(apps = listOf(courier, browser), standaloneDriving = true, routeDrivingEnvironment = true,
                launch = { launched ->
                    assertEquals(active.copy(driving = false), WorkingState.decode(persisted.read()?.let(::JSONObject)).active)
                    launches += launched
                    true
                })
            compose.waitUntil(10_000) { compose.onNodeWithTag("driving-home").isDisplayed() }
            compose.onNodeWithContentDescription("Emergency phone").assertIsEnabled()
            compose.onNodeWithText("Samsung Internet").assertIsEnabled().performClick()
            compose.onNodeWithText("Parked?").assertIsDisplayed()
            compose.onNodeWithText("Leave Driving Mode and open Test Browser. Your shift stays active.").assertIsDisplayed()
            compose.runOnIdle { assertTrue(launches.isEmpty()) }
            compose.onNodeWithText("Cancel").performClick()
            assertEquals(active, WorkingState.decode(persisted.read()?.let(::JSONObject)).active)
            compose.onNodeWithTag("driving-shortcut-uber").assertIsEnabled().performClick()
            compose.onNodeWithText("Leave Driving Mode and open Test Gig App. Your shift stays active.").assertIsDisplayed()
            compose.runOnIdle { assertTrue(launches.isEmpty()) }
            compose.onNodeWithText("I’m parked").performClick()
            compose.waitUntil(10_000) { launches == listOf(courier) }
            compose.onNodeWithTag("driving-home").assertDoesNotExist()
            assertEquals(active.copy(driving = false), WorkingState.decode(persisted.read()?.let(::JSONObject)).active)
        } finally { persisted.clear() }
    }

    @Test fun compactCoverDrivingFitsEveryShortcut() = assertSingleScreenDriving(wide = false, "working-compact-cover-driving")

    @Test fun innerDrivingFitsEveryShortcut() = assertSingleScreenDriving(wide = true, "working-inner-driving")

    @Test fun landscapeDrivingFitsEveryShortcut() = assertSingleScreenDriving(wide = true, "working-landscape-driving")

    @Test fun accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        var phoneOpened = false
        persisted.clear()
        try {
            persisted.write(WorkingState(
                active = WorkingSession(System.currentTimeMillis(), SystemClock.elapsedRealtime(), driving = true),
            ).encode().toString())
            show(standaloneDriving = true, fontScale = 2f, emergencyPhone = { phoneOpened = true })
            compose.waitUntil(10_000) { compose.onNodeWithTag("driving-home").isDisplayed() }
            compose.onNodeWithContentDescription("Emergency phone").assertIsDisplayed().performClick()
            compose.onNodeWithText("What’s Up").assertIsDisplayed().assertIsNotEnabled()
            compose.runOnIdle { assertTrue(phoneOpened) }
        } finally { persisted.clear() }
    }

    private fun assertSingleScreenDriving(wide: Boolean, screenshot: String) {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        val apps = WorkingShortcut.entries.map { slot ->
            val packageName = slot.knownPackages.first()
            LauncherApp("$packageName/.Main", packageName, slot.label)
        } + listOf(
            LauncherApp("com.sec.android.app.sbrowser/.Main", "com.sec.android.app.sbrowser", "Samsung Internet"),
            LauncherApp("com.openai.chatgpt/.Main", "com.openai.chatgpt", "ChatGPT"),
        )
        persisted.clear()
        try {
            persisted.write(WorkingState(
                active = WorkingSession(System.currentTimeMillis(), SystemClock.elapsedRealtime(), driving = true),
            ).encode().toString())
            show(wide = wide, apps = apps, standaloneDriving = true)
            val dashboard = compose.onNodeWithTag("driving-home")
            compose.waitUntil(10_000) { dashboard.isDisplayed() }
            val viewport = dashboard.getUnclippedBoundsInRoot()
            val communicationTop = compose.onNodeWithText("Communication").getUnclippedBoundsInRoot().top
            fun assertFullyVisible(control: SemanticsNodeInteraction, label: String, aboveCommunication: Boolean = true) {
                val bounds = control.assertIsDisplayed().getUnclippedBoundsInRoot()
                val bottom = if (aboveCommunication) communicationTop else viewport.bottom
                assertTrue("$label is clipped in $screenshot: $bounds", bounds.left >= viewport.left &&
                    bounds.right <= viewport.right && bounds.top >= viewport.top && bounds.bottom <= bottom)
            }
            compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
            assertFullyVisible(compose.onNodeWithTag("driving-speed"), "Speed and speed limit")
            for (slot in WorkingShortcut.entries) {
                assertFullyVisible(compose.onNodeWithTag("driving-shortcut-${slot.name.lowercase()}"), slot.label)
            }
            assertFullyVisible(compose.onNodeWithTag("driving-youtube-music"), "YouTube Music")
            compose.onNodeWithText("Limit unknown").assertIsDisplayed()
            assertFullyVisible(compose.onNodeWithContentDescription("Emergency phone"), "Emergency phone", aboveCommunication = false)
            // No What’s Up target in this fixture; available communication targets only offer a parked handoff.
            assertFullyVisible(compose.onNodeWithText("What’s Up").assertIsNotEnabled(), "What’s Up", aboveCommunication = false)
            for (label in listOf("Samsung Internet", "ChatGPT")) {
                val button = compose.onNodeWithText(label).assertIsEnabled()
                assertFullyVisible(button, label, aboveCommunication = false)
            }
            captureNovaSystem(screenshot, compositorCheck = ::hasRenderedSpeedLimitSign)
        } finally { persisted.clear() }
    }

    /** The app's navy window background can be captured before its Compose surface reaches the display. */
    private fun hasRenderedSpeedLimitSign(image: Bitmap): Boolean {
        val row = IntArray(image.width)
        var matches = 0
        for (y in 0 until image.height) {
            image.getPixels(row, 0, image.width, 0, y, image.width, 1)
            for (pixel in row) {
                if (kotlin.math.abs(Color.red(pixel) - 0xc3) <= 8 &&
                    kotlin.math.abs(Color.green(pixel) - 0x18) <= 8 &&
                    kotlin.math.abs(Color.blue(pixel) - 0x22) <= 8 && ++matches >= 96
                ) return true
            }
        }
        return false
    }

    @Test fun innerScheduledWorkingShiftStartsOnceWithoutDriving() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        persisted.clear()
        val start = ZonedDateTime.now().minusMinutes(10)
        val end = start.plusMinutes(20)
        try {
            persisted.write(WorkingState(schedule = WorkingSchedule(start.hour * 60 + start.minute,
                end.hour * 60 + end.minute, setOf(start.dayOfWeek))).encode().toString())
            show(wide = true)
            val enter = compose.onNodeWithTag("enter-driving-mode")
            compose.waitUntil(10_000) { enter.isDisplayed() }
            compose.onNodeWithTag("driving-speed").assertDoesNotExist()
            captureNovaSystem("working-inner-scheduled")
            compose.onNodeWithText("End shift").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithTag("start-working-shift").isDisplayed() }
            val state = WorkingState.decode(persisted.read()?.let(::JSONObject))
            assertNotNull(state.lastScheduledDay)
            assertFalse(state.active != null)
        } finally { persisted.clear() }
    }

    @Test fun coverVehicleSettingsMaskIdentifierAndUseAProtectedChooser() {
        val persisted = NovaSystemConfig(compose.activity, "working-mode")
        val syntheticIdentifier = "02:01:02:03:04:05"
        persisted.clear()
        try {
            persisted.write(WorkingState().setVehicle(syntheticIdentifier, automatic = false).encode().toString())
            show()
            compose.waitUntil(10_000) { compose.onNodeWithTag("start-working-shift").isDisplayed() }
            val change = compose.onNodeWithText("Change vehicle activation")
            change.performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(syntheticIdentifier, substring = true).assertDoesNotExist()
            val stored = File(compose.activity.noBackupFilesDir, "ai-provider-novaos2-working-mode.enc")
            assertTrue(stored.isFile)
            assertFalse(stored.readBytes().decodeToString().contains(syntheticIdentifier))
            captureNovaSystem("working-cover-vehicle-redacted")

            change.performClick()
            compose.onNodeWithText("Choose a paired vehicle").assertIsDisplayed()
            var flags: Int? = null
            compose.waitUntil(8_000) {
                flags = compose.runOnUiThread {
                    WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow && it.windowVisibility == View.VISIBLE }
                        .mapNotNull { it.dialogWindow() }.singleOrNull()?.attributes?.flags
                }
                flags != null
            }
            assertTrue(checkNotNull(flags) and WindowManager.LayoutParams.FLAG_SECURE != 0)
        } finally { persisted.clear() }
    }

    private fun View.dialogWindow(): Window? {
        if (this is DialogWindowProvider) return window
        if (this !is ViewGroup) return null
        return (0 until childCount).firstNotNullOfOrNull { getChildAt(it).dialogWindow() }
    }

    private fun show(
        wide: Boolean = false,
        apps: List<LauncherApp> = emptyList(),
        launch: (LauncherApp) -> Boolean = { false },
        standaloneDriving: Boolean = false,
        fontScale: Float? = null,
        emergencyPhone: () -> Unit = {},
        routeDrivingEnvironment: Boolean = false,
    ) {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                PrivateGalleryTheme(if (wide) AppTheme.LIGHT else AppTheme.DARK) {
                    // Mirror the production launcher route without writing global environment preferences.
                    var environment by remember {
                        mutableStateOf(if (standaloneDriving && routeDrivingEnvironment) LauncherEnvironment.DRIVING
                        else LauncherEnvironment.NORMAL)
                    }
                    val route: ((LauncherEnvironment) -> Unit)? = if (routeDrivingEnvironment) {
                        { selected -> environment = selected }
                    } else null
                    val host = drivingHost(wide, apps, launch, emergencyPhone, route)
                    if ((standaloneDriving && !routeDrivingEnvironment) || environment == LauncherEnvironment.DRIVING) {
                        NovaDrivingHome(host, onExit = { if (routeDrivingEnvironment) environment = LauncherEnvironment.NORMAL })
                    } else NovaSystemsPanel(novaSystemFeatures, NovaSystemId.WORKING, host)
                }
            }
        }
    }

    private fun drivingHost(
        wide: Boolean, apps: List<LauncherApp>, launch: (LauncherApp) -> Boolean, emergencyPhone: () -> Unit,
        enterEnvironment: ((LauncherEnvironment) -> Unit)?,
    ) =
        NovaSystemHost(NovaLauncherState(), apps, emptyMap(),
        LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
            selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = emergencyPhone, reviewSanctuary = {},
            setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
            exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> }),
        wide = wide, available = setOf(NovaSystemId.WORKING), onBack = {}, open = { false },
        platform = LauncherNovaSystemsActions({ true }, launch, { false }, { false }, { false }),
        enterEnvironment = enterEnvironment,
    )
}
