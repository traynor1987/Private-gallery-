package uk.co.traynor.privategallery.novaos2.desktop

import android.content.ComponentName
import android.content.Intent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme
import uk.co.traynor.privategallery.novaos2.NovaSystemsPanel
import uk.co.traynor.privategallery.novaos2.novaSystemFeatures
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.novaos2.LauncherNovaSystemsActions
import uk.co.traynor.privategallery.novaos2.NovaDesktopHome
import uk.co.traynor.privategallery.novaos2.NovaDesktopMode
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.NovaSystemHost
import uk.co.traynor.privategallery.novaos2.NovaSystemId
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class DesktopModeUiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("cover")) 375 to 850 else 820 to 920
    }).around(compose)

    @Test fun innerSplitPersistsAcrossCoverTransitionAndUsesNativeAppRoute() {
        val persisted = NovaSystemConfig(compose.activity, "desktop-mode")
        persisted.clear()
        var wide by mutableStateOf(true)
        var opened: NovaCoreApp? = null
        try {
            compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
            compose.setContent {
                PrivateGalleryTheme(AppTheme.LIGHT) {
                    Surface(Modifier.width(if (wide) 820.dp else 375.dp)) {
                        NovaSystemsPanel(novaSystemFeatures, NovaSystemId.DESKTOP, desktopHost(wide) { opened = it })
                    }
                }
            }
            val split = compose.onNodeWithTag("desktop-split")
            compose.waitUntil(10_000) { split.isDisplayed() }
            compose.onNodeWithText("Widen left").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText("55 / 45").isDisplayed() }
            assertEquals(55, DesktopSettings.decode(persisted.read()).current.splitPercent)
            captureNovaSystem("desktop-inner-split")

            compose.runOnIdle { wide = false }
            compose.onNodeWithTag("desktop-compact").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Nova Notes").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(NovaCoreApp.NOTES, opened) }
            compose.runOnIdle { wide = true }
            compose.onNodeWithText("55 / 45").performScrollTo().assertIsDisplayed()
        } finally { persisted.clear() }
    }

    @Test fun coverKeyboardShortcutSelectsGamingInTheProductionShell() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        try {
            compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
            compose.setContent {
                PrivateGalleryTheme(AppTheme.DARK) {
                    NovaSystemsPanel(novaSystemFeatures, NovaSystemId.DESKTOP, desktopHost(false) {})
                }
            }
            val compact = compose.onNodeWithTag("desktop-compact")
            compose.waitUntil(10_000) { compact.isDisplayed() }
            compose.runOnIdle {
                val now = android.os.SystemClock.uptimeMillis()
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    compose.activity.dispatchKeyEvent(KeyEvent(now, now, action, KeyEvent.KEYCODE_3, 0, KeyEvent.META_ALT_ON))
                }
            }
            compose.waitUntil(10_000) { DesktopSettings.decode(config.read()).preset == DesktopPreset.GAMING }
            compose.onNodeWithText("Pin app").performScrollTo().assertIsDisplayed()
            captureNovaSystem("desktop-cover-compact")
        } finally { config.clear() }
    }

    @Test fun AndroidPlacementUsesLauncherIntentAndDeniesUnavailableOrPrivateTargets() {
        val component = ComponentName("example.desktop", "example.desktop.Main")
        val adjacent = desktopLauncherIntent(component, adjacent = true)
        assertEquals(component, adjacent.component)
        assertTrue(adjacent.hasCategory(Intent.CATEGORY_LAUNCHER))
        assertEquals(Intent.ACTION_MAIN, adjacent.action)
        assertTrue(adjacent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(adjacent.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        assertFalse(desktopLauncherIntent(component, adjacent = false).flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        val activity = compose.activity
        val synthetic = LauncherApp(component.flattenToString(), component.packageName, "Unavailable")
        assertFalse(activity.startDesktopApp(synthetic, DesktopPlacement.Adjacent))
        assertFalse(activity.startDesktopApp(synthetic.copy(packageName = activity.packageName), DesktopPlacement.External(9)))
    }

    @Test fun taskbarChecksForegroundAndReportsRejectedPlacement() {
        val app = LauncherApp("demo.desktop/.Viewer", "demo.desktop", "Pinned viewer")
        var active = true
        var requests = 0
        val host = desktopHost(wide = true, apps = listOf(app), foreground = { active }, placed = { target, placement ->
            assertEquals(app, target)
            assertEquals(DesktopPlacement.Adjacent, placement)
            requests++
            false
        }) { }
        compose.setContent { MaterialTheme { NovaDesktopMode(host) } }
        val beside = compose.onNodeWithText("Open beside Nova")
        compose.waitUntil(10_000) { beside.isDisplayed() }
        beside.performClick()
        compose.onNodeWithText("Pinned viewer").performClick()
        compose.onNodeWithText("Could not open Pinned viewer in that location.").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, requests)
            active = false
            assertFalse(host.launchPlaced(app, DesktopPlacement.Adjacent))
            assertEquals(1, requests)
        }
    }

    @Test fun savedPresetAndCoverPanelSurviveStateRestoration() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        try {
            val restore = StateRestorationTester(compose)
            restore.setContent {
                MaterialTheme { NovaDesktopMode(desktopHost(false) {}) }
            }
            val gaming = compose.onNodeWithText("Gaming")
            compose.waitUntil(10_000) { gaming.isDisplayed() }
            gaming.performClick()
            compose.waitUntil(10_000) { DesktopSettings.decode(config.read()).preset == DesktopPreset.GAMING }
            compose.onNodeWithText("Nova apps").performClick()
            val notes = compose.onNodeWithText("Nova Notes")
            notes.performScrollTo().assertIsDisplayed()
            restore.emulateSavedInstanceStateRestore()
            compose.waitUntil(10_000) { compose.onNodeWithText("Gaming").isDisplayed() }
            notes.performScrollTo().assertIsDisplayed()
        } finally { config.clear() }
    }

    @Test fun desktopStartPinsPersistByWorkspaceAndTaskbarDispatchesTheSelectedComponent() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        val viewer = LauncherApp("example.desktop/.Viewer", "example.desktop", "Viewer")
        var opened: LauncherApp? = null
        var exited = false
        val host = desktopHost(true, apps = listOf(viewer), launch = { opened = it; true }) {}
        try {
            compose.setContent { MaterialTheme { NovaDesktopHome(host) { exited = true } } }
            val taskbar = compose.onNodeWithTag("desktop-taskbar")
            compose.waitUntil(10_000) { taskbar.isDisplayed() }
            compose.onNodeWithContentDescription("Start menu").performClick()
            compose.onNodeWithContentDescription("Pin Viewer").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithContentDescription("Unpin Viewer").isDisplayed() }
            assertEquals(listOf(viewer.component), DesktopSettings.decode(config.read()).current.pins)
            compose.onNodeWithContentDescription("Start menu").performClick()
            val pinned = compose.onNodeWithContentDescription("Open Viewer from taskbar")
            pinned.performClick()
            compose.runOnIdle { assertEquals(viewer, opened) }
            compose.onNodeWithText("Productivity").performClick()
            compose.onNodeWithText("Gaming").performClick()
            compose.waitUntil(10_000) { DesktopSettings.decode(config.read()).preset == DesktopPreset.GAMING }
            compose.waitUntil(10_000) { !pinned.isDisplayed() }
            taskbar.assertIsDisplayed()
            compose.onNodeWithText("Gaming").performClick()
            compose.onNodeWithText("Productivity").performClick()
            compose.waitUntil(10_000) { pinned.isDisplayed() }
            compose.onNodeWithContentDescription("Exit desktop").performClick()
            compose.runOnIdle { assertTrue(exited) }
        } finally { config.clear() }
    }

    @Test fun activeDesktopShortcutMenuReordersOnlyTheCurrentWorkspace() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        val first = LauncherApp("example.desktop/.One", "example.desktop", "First")
        val second = LauncherApp("example.desktop/.Two", "example.desktop", "Second")
        val initial = DesktopSettings()
        config.write(initial.update(initial.current.pin(first.component).pin(second.component)).encode())
        val host = desktopHost(true, apps = listOf(first, second)) {}
        try {
            compose.setContent { MaterialTheme { NovaDesktopHome(host) {} } }
            val shortcut = compose.onNodeWithTag("desktop-shortcut-${second.component}")
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            shortcut.performTouchInput { longClick() }
            compose.onNodeWithText("Move earlier").performClick()
            compose.waitUntil(10_000) {
                DesktopSettings.decode(config.read()).current.pins == listOf(second.component, first.component)
            }
            val saved = DesktopSettings.decode(config.read())
            assertTrue(saved.copy(preset = DesktopPreset.GAMING).current.pins.isEmpty())
            uk.co.traynor.privategallery.ReleaseScreenshots62.capture(
                compose.onNodeWithTag("desktop-workspace").assertIsDisplayed(), "desktop-reordered-inner")

        } finally { config.clear() }
    }

    @Test fun innerDesktopPlacesShortcutInANonAdjacentCellWithoutChangingTaskbar() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        val first = LauncherApp("example.desktop/.First", "example.desktop", "First")
        val second = LauncherApp("example.desktop/.Second", "example.desktop", "Second")
        val initial = DesktopSettings()
        config.write(initial.update(initial.current.pin(first.component).pin(second.component)).encode())
        val host = desktopHost(true, apps = listOf(first, second)) {}
        try {
            compose.setContent { MaterialTheme { NovaDesktopHome(host) {} } }
            val shortcut = compose.onNodeWithTag("desktop-shortcut-${first.component}")
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            shortcut.performTouchInput { longClick() }
            compose.onNodeWithText("Move to position").performClick()
            compose.onNodeWithTag("desktop-cell-11").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) {
                DesktopSettings.decode(config.read()).current.expandedCells[first.component] == 11
            }
            val layout = DesktopSettings.decode(config.read()).current
            assertEquals(listOf(first.component, second.component), layout.pins)
            assertTrue(layout.coverCells.isEmpty())
            compose.onNodeWithTag("desktop-shortcut-${first.component}").assertIsDisplayed()
        } finally { config.clear() }
    }


    @Test fun innerDesktopDragFromSelectedShortcutSwapsWithVisibleDestinationAndKeepsCoverSeparate() {
        val config = NovaSystemConfig(compose.activity, "desktop-mode")
        config.clear()
        val first = LauncherApp("example.desktop/.First", "example.desktop", "First")
        val second = LauncherApp("example.desktop/.Second", "example.desktop", "Second")
        val initial = DesktopSettings()
        config.write(initial.update(initial.current.pin(first.component).pin(second.component)).encode())
        val host = desktopHost(true, apps = listOf(first, second)) {}
        try {
            compose.setContent { MaterialTheme { NovaDesktopHome(host) {} } }
            val shortcut = compose.onNodeWithTag("desktop-shortcut-${first.component}")
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            shortcut.performTouchInput { longClick() }
            compose.onNodeWithText("Move to position").performClick()
            val grid = compose.onNodeWithTag("desktop-move-grid")
            val gridOrigin = grid.fetchSemanticsNode().positionInRoot
            val from = compose.onNodeWithTag("desktop-cell-0").fetchSemanticsNode().boundsInRoot.center - gridOrigin
            val to = compose.onNodeWithTag("desktop-cell-1").fetchSemanticsNode().boundsInRoot.center - gridOrigin
            grid.performTouchInput { swipe(from, to, durationMillis = 600) }
            compose.waitUntil(10_000) {
                DesktopSettings.decode(config.read()).current.expandedCells[first.component] == 1
            }
            val moved = DesktopSettings.decode(config.read()).current
            assertEquals(0, moved.expandedCells[second.component])
            assertEquals(listOf(first.component, second.component), moved.pins)
            assertTrue(moved.coverCells.isEmpty())
            compose.onNodeWithTag("desktop-shortcut-${first.component}").assertIsDisplayed()
        } finally { config.clear() }
    }

    private fun desktopHost(
        wide: Boolean,
        apps: List<LauncherApp> = emptyList(),
        foreground: () -> Boolean = { true },
        launch: (LauncherApp) -> Boolean = { false },
        placed: (LauncherApp, DesktopPlacement) -> Boolean = { _, _ -> false },
        openApp: (NovaCoreApp) -> Unit,
    ) = NovaSystemHost(
        NovaLauncherState(), apps, emptyMap(),
        LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
            selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
            setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
            exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> }),
        wide = wide, available = setOf(NovaSystemId.DESKTOP), onBack = {}, open = { false },
        platform = LauncherNovaSystemsActions(foreground, launch, { app -> openApp(app); true }, { false }, { false }, placed),
    )
}
