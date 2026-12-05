package uk.co.traynor.privategallery.novaos2

import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import org.junit.Assert.assertEquals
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
            compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
            val actions = LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
                selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
                setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
                exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> })
            val launcher = NovaLauncherState(configured = true)
            val protected = mutableStateOf(false)
            val platform = LauncherNovaSystemsActions({ !protected.value }, { false }, { false }, { false }, { false })
            compose.setContent {
                PrivateGalleryTheme(AppTheme.DARK) {
                    NovaLauncherScreen(
                        state = launcher,
                        apps = emptyList(),
                        shortcuts = emptyList(),
                        decisions = emptyMap(),
                        isDefaultHome = true,
                        outsideProtection = false,
                        actions = actions,
                        launcherProtected = protected.value,
                        novaSystems = platform,
                    )
                }
            }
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
                driving.performClick()
                compose.waitUntil(10_000) { compose.onNodeWithTag("driving-speed").isDisplayed() }
                compose.onNodeWithText("Leave Driving Mode").performScrollTo().performClick()
                compose.waitUntil(10_000) { driving.isDisplayed() }
            }
            val shiftRecord = requireNotNull(working.read())
            compose.onNodeWithContentDescription("Back").performClick()

            compose.onNodeWithText("Nova Desktop").performClick()
            val split = compose.onNodeWithTag("desktop-split")
            compose.waitUntil(10_000) { split.isDisplayed() }
            if (phase == null) captureNovaSystem("wave-b-desktop-landscape", compose)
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
                desktop.clear()
                working.clear()
            }
        }
    }
}
