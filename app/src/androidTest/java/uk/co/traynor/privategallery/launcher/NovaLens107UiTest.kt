package uk.co.traynor.privategallery.launcher

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.ui.BrowserViewportRule

/**
 * Opt-in, Home-only Lens shortcut and repeat mode.
 * No actual owner content/screenshots, extra permissions or system overlay is used.
 * Existing one-shot Lens coverage stays in LauncherHomeLibraryPager73UiTest.
 */
class NovaLens107UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule { method ->
        if (method.startsWith("fold")) 820 to 920 else 375 to 850
    }).around(compose)

    private val app = LauncherApp("example.lens/.Main", "example.lens", "Synthetic tool")
    private val page = LauncherLayout(pages = listOf(listOf(LauncherItem.App(app.component))))
    private val state = mutableStateOf(NovaLauncherState(configured = true, cover = page, inner = page, separateDisplays = true))
    private val sanctuaryActive = mutableStateOf(false)
    private var launches = 0
    private val actions = LauncherUiActions(
        save = { state.value = it; true }, launchApp = { launches++ }, launchShortcut = {}, openWorkspace = {},
        selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
        setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
        exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> },
    )

    private val homeHold get() = compose.onNodeWithTag("nova-lens-home-hold")
    private val exitHold get() = compose.onNodeWithTag("nova-lens-exit-hold")
    private val touch get() = compose.onNodeWithTag("nova-lens-touch")
    private val active get() = compose.onNodeWithTag("nova-lens-active")

    @Test fun coverFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures() = verifyHold()
    @Test fun foldFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures() = verifyHold()

    @Test fun coverLensRetiresOnPrivacyRevocationAndSanctuaryWithoutAutomaticRearm() = fixture { privacy ->
        enableHomeShortcut()
        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        check(privacy.setAllowed(false))
        touch.assertDoesNotExist()
        exitHold.assertDoesNotExist()
        homeHold.assertDoesNotExist()
        check(privacy.setAllowed(true))
        homeHold.assertIsDisplayed()
        touch.assertDoesNotExist()
        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        compose.runOnIdle { sanctuaryActive.value = true }
        touch.assertDoesNotExist()
        exitHold.assertDoesNotExist()
        homeHold.assertDoesNotExist()
        compose.runOnIdle { sanctuaryActive.value = false }
        homeHold.assertIsDisplayed()
        touch.assertDoesNotExist()
    }

    @Test fun foldLensRetiresOnPauseWithoutAutomaticRearm() = fixture {
        enableHomeShortcut()
        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        homeHold.assertIsDisplayed()
        touch.assertDoesNotExist()
        exitHold.assertDoesNotExist()
    }

    private fun verifyHold() = fixture {
        homeHold.assertDoesNotExist()
        enableHomeShortcut()
        hold(homeHold, 250L)
        touch.assertDoesNotExist()
        val tool = compose.onNodeWithTag("launcher-app-${app.component}")
        tool.performClick()
        compose.runOnIdle { assertEquals(1, launches) }
        val target = tool.fetchSemanticsNode().boundsInRoot

        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        exitHold.assertIsDisplayed()
        tool.assertDoesNotExist()
        magnifyOnce(target)
        magnifyOnce(target)
        tool.assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, launches) }

        hold(exitHold, 250L)
        touch.assertIsDisplayed()
        hold(exitHold, 5_001L)
        touch.assertDoesNotExist()
        exitHold.assertDoesNotExist()
        homeHold.assertIsDisplayed()
        tool.performClick()
        compose.runOnIdle { assertEquals(2, launches) }
    }

    @Test fun coverHoldRejectsMovementAndSecondPointerAndBackAlwaysExits() = fixture {
        enableHomeShortcut()
        homeHold.performTouchInput {
            down(center)
            moveBy(Offset(50f, 0f))
            advanceEventTime(5_001L)
            moveBy(Offset(1f, 0f))
            up()
        }
        touch.assertDoesNotExist()
        homeHold.performTouchInput {
            down(0, center)
            down(1, center + Offset(4f, 4f))
            advanceEventTime(5_001L)
            moveBy(0, Offset(1f, 0f))
            up(1)
            up(0)
        }
        touch.assertDoesNotExist()
        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        touch.assertDoesNotExist()
        exitHold.assertDoesNotExist()
        homeHold.assertIsDisplayed()
    }

    @Test fun foldSecureWindowRefusesRepeatLensActivation() = fixture {
        enableHomeShortcut()
        val oldFlags = compose.activity.window.attributes.flags
        compose.runOnIdle { compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        try {
            hold(homeHold, 5_001L)
            touch.assertDoesNotExist()
            active.assertDoesNotExist()
            exitHold.assertDoesNotExist()
        } finally {
            compose.runOnIdle {
                if (oldFlags and WindowManager.LayoutParams.FLAG_SECURE == 0)
                    compose.activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        touch.assertDoesNotExist()
        hold(homeHold, 5_001L)
        touch.assertIsDisplayed()
        compose.runOnIdle {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            compose.activity.window.decorView.invalidate()
        }
        try {
            compose.waitUntil(5_000L) { !touch.isDisplayed() }
            touch.assertDoesNotExist()
            exitHold.assertDoesNotExist()
        } finally {
            compose.runOnIdle {
                if (oldFlags and WindowManager.LayoutParams.FLAG_SECURE == 0)
                    compose.activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        touch.assertDoesNotExist()
    }

    private fun magnifyOnce(target: Rect) {
        // A repeat-mode magnification still uses the native platform window and the
        // former ordinary touch/hold threshold. The native view is dismissed on release.
        val area = touch.fetchSemanticsNode().boundsInRoot
        val local = Offset(target.center.x, target.top + target.height * .38f) - area.topLeft
        touch.performTouchInput {
            down(local)
            advanceEventTime(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 50L)
            moveBy(Offset(1f, 0f))
        }
        try {
            compose.waitUntil(5_000) { active.isDisplayed() }
        } finally {
            compose.onRoot().performTouchInput { up() }
        }
        active.assertDoesNotExist()
        touch.assertIsDisplayed()
        exitHold.assertIsDisplayed()

    }

    private fun hold(node: SemanticsNodeInteraction, millis: Long) {
        node.performTouchInput {
            down(center)
            advanceEventTime(millis)
            moveBy(Offset(1f, 0f))
            up()
        }
    }

    private fun enableHomeShortcut() {
        compose.onNodeWithContentDescription("Launcher settings").performClick()
        compose.onNodeWithText("Gestures & Navigation").performClick()
        // On unchanged Build 106 this positive assertion is the expected RED.
        compose.onNodeWithTag("nova-lens-home-available").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        homeHold.assertIsDisplayed()
    }

    private fun fixture(block: (ScreenPrivacyPreference) -> Unit) {
        val privacy = ScreenPrivacyPreference(compose.activity)
        val oldPrivacy = privacy.isAllowed
        val prefs = compose.activity.getSharedPreferences("nova-lens", android.content.Context.MODE_PRIVATE)
        val key = "home-shortcut"
        val previous = prefs.all[key]
        check(prefs.edit().remove(key).commit())
        check(privacy.setAllowed(true))
        try {
            compose.setContent {
                NovaLauncherScreen(state.value, listOf(app), emptyList(), emptyMap(), true, false, actions,
                    launcherProtected = sanctuaryActive.value)
            }
            block(privacy)
        } finally {
            val editor = prefs.edit().remove(key)
            if (previous is Boolean) editor.putBoolean(key, previous)
            check(editor.commit())
            check(privacy.setAllowed(oldPrivacy))
        }
    }
}
