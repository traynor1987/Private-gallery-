package uk.co.traynor.privategallery.launcher

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.ui.BrowserViewportRule

/** Captures real launcher routes on a fresh, opt-in Android emulator installation. */
class NovaOsBuild102PreviewTest {
    private val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule { method ->
        if (InstrumentationRegistry.getArguments().getString("novaosBuild102Preview") != "true") null
        else (if (method == "capturesInnerHomeAndDesktop") INNER_WIDTH else COVER_WIDTH) to HEIGHT
    }).around(compose)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val launcher = NovaLauncherStore(context)
    private val privacy = ScreenPrivacyPreference(context)

    @Test fun capturesCoverHomeEditorAndWidgetStudio() = withLauncher { scenario ->
        compose.onNodeWithTag("launcher-home-pages").assertIsDisplayed()
        capture(scenario, "cover-home", COVER_WIDTH)
        compose.onNodeWithContentDescription("Launcher menu").performClick()
        compose.onNodeWithText("Edit Home").performClick()
        compose.onNodeWithTag("launcher-layout-editor").assertIsDisplayed()
        compose.onNodeWithTag("launcher-home-preview-0").assertIsDisplayed()
        capture(scenario, "edit-home", COVER_WIDTH)
        if (compose.onAllNodesWithText("Add Android widget").fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithTag("launcher-layout-editor").performScrollToNode(hasText("Add Android widget"))
        }
        compose.onNodeWithText("Add Android widget").performClick()
        waitForTag("launcher-widget-studio")
        capture(scenario, "widget-studio", COVER_WIDTH)
    }

    @Test fun capturesControlCentreAndSystems() = withLauncher { scenario ->
        compose.onNodeWithContentDescription("Open Control Centre").performClick()
        compose.onNodeWithTag("control-centre-cover").assertIsDisplayed()
        capture(scenario, "control-centre", COVER_WIDTH)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("NovaOS Systems", ignoreCase = true).assertIsDisplayed()
        capture(scenario, "novaos-systems", COVER_WIDTH)
    }

    @Test fun capturesDrivingMode() = withLauncher { scenario ->
        val layout = launcher.read()
        val config = NovaSystemConfig(context, "working-mode")
        val priorShift = config.read()
        enterHomeMode(scenario, "driving", "driving-home")
        waitForTag("driving-speed")
        capture(scenario, "driving-mode", COVER_WIDTH)
        if (context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode >= 104) {
            compose.onNodeWithText("Communication").performScrollTo()
            compose.onNodeWithText("Phone").performScrollTo().assertIsEnabled()
            compose.onNodeWithText("What’s Up").assertIsNotEnabled()
            compose.onNodeWithText("Samsung Internet").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("ChatGPT").assertIsNotEnabled()
            capture(scenario, "driving-communication", COVER_WIDTH)
        }
        compose.onNodeWithText("Leave Driving Mode").performScrollTo().performClick()
        compose.onNodeWithText("I’m parked").performClick()
        waitForTag("launcher-home-pages")
        check(config.read() == priorShift) { "Driving Home modified a separate work shift" }
        check(launcher.read().cover == layout.cover && launcher.read().inner == layout.inner)
    }

    @Test fun capturesInnerHomeAndDesktop() = withLauncher { scenario ->
        compose.onNodeWithTag("nova-launcher-inner").assertIsDisplayed()
        val layout = launcher.read()
        capture(scenario, "inner-home", INNER_WIDTH)
        enterHomeMode(scenario, "desktop", "desktop-workspace")
        waitForTag("desktop-taskbar")
        capture(scenario, "desktop-mode", INNER_WIDTH)
        compose.onNodeWithContentDescription("Exit desktop").performClick()
        waitForTag("launcher-home-pages")
        check(launcher.read().cover == layout.cover && launcher.read().inner == layout.inner)
    }

    private fun enterHomeMode(scenario: ActivityScenario<NovaLauncherActivity>, tile: String, home: String) {
        compose.onNodeWithContentDescription("Open Control Centre").performClick()
        waitForTag("control-tile-$tile")
        compose.onNodeWithTag("control-tile-$tile").performClick()
        waitForTag(home)
        compose.onNodeWithTag("novaos2-panel").assertDoesNotExist()
        compose.onNodeWithTag("launcher-home-pages").assertDoesNotExist()
        scenario.onActivity { activity ->
            activity.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(activity, NovaLauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        instrumentation.waitForIdleSync()
        waitForTag(home)
        scenario.recreate()
        waitForTag(home)
        compose.onNodeWithTag("launcher-home-pages").assertDoesNotExist()
    }

    @Test fun capturesAskNova() = withLauncher { scenario ->
        compose.onNodeWithTag("launcher-home-pages").performScrollToIndex(0)
        compose.onNodeWithTag("intelligence-cover").assertIsDisplayed()
        val version = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        if (version == 104L) {
            compose.onNodeWithText("Briefing").assertIsDisplayed()
            compose.onNodeWithContentDescription("Intelligence settings").performClick()
            compose.onNodeWithText("Briefing name").performScrollTo().performTextInput("Jordan")
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText(", Jordan", substring = true).assertIsDisplayed()
            capture(scenario, "intelligence-briefing", COVER_WIDTH)
        }
        compose.onNodeWithText("Ask Nova").performClick()
        compose.onNodeWithContentDescription("Message Nova").assertIsDisplayed()
        capture(scenario, "ask-nova", COVER_WIDTH)
        if (version == 104L) {
            check(uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(context).read() == null)
            compose.onNodeWithTag("intelligence-input").performTextInput("Hello Nova")
            compose.onNodeWithContentDescription("Send message").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Try “My day”", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            capture(scenario, "ask-nova-local-reply", COVER_WIDTH)
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag(tag).assertIsDisplayed() }.isSuccess
        }
    }

    private fun withLauncher(
        beforeLaunch: () -> Unit = {},
        afterClose: () -> Unit = {},
        action: (ActivityScenario<NovaLauncherActivity>) -> Unit,
    ) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("novaosBuild102Preview") == "true")
        check(Build.VERSION.SDK_INT == 37 && shell("getprop ro.kernel.qemu").trim() == "1")
        check(context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        check(installed.longVersionCode to installed.versionName in setOf(
            103L to "2.2.1-TEST-ONLY", 104L to "2.3.0-TEST-ONLY",
        ))
        val baseline = launcher.read()
        check(LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL)
        val priorPrompt = launcher.askForDefaultHome()
        val priorCapture = privacy.isAllowed
        check(!baseline.configured) { "Preview fixtures require a disposable, unused launcher." }
        fun icon(app: LauncherBuiltIn) = LauncherItem.App(app.app(context.packageName).component)
        val tools = listOf(icon(LauncherBuiltIn.NOTES), icon(LauncherBuiltIn.TASKS), icon(LauncherBuiltIn.CALENDAR))
        val dock = listOf(LauncherItem.Workspace, icon(LauncherBuiltIn.WHATS_UP))
        var fixtureReady = false
        try {
            check(launcher.setAskForDefaultHome(false))
            check(launcher.save(baseline.copy(
                configured = true, separateDisplays = true,
                cover = LauncherLayout(pages = listOf(tools.take(2), listOf(tools.last())), dock = dock),
                inner = LauncherLayout(pages = listOf(tools, listOf(tools.first())), dock = dock),
                appearance = baseline.appearance.copy(theme = LauncherTheme.DARK),
            )))
            check(privacy.setAllowed(true))
            beforeLaunch()
            fixtureReady = true
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClass(context, NovaLauncherActivity::class.java)
            ActivityScenario.launch<NovaLauncherActivity>(intent).use(action)
        } finally {
            try {
                if (fixtureReady) afterClose()
            } finally {
                LauncherEnvironment.NORMAL.activate(context)
                val restoredLayout = launcher.save(baseline)
                val restoredPrompt = launcher.setAskForDefaultHome(priorPrompt)
                val restoredCapture = privacy.setAllowed(priorCapture)
                check(restoredLayout && restoredPrompt && restoredCapture) { "Could not restore the emulator fixture." }
            }
        }
    }

    private fun capture(scenario: ActivityScenario<NovaLauncherActivity>, name: String, width: Int) {
        val args = InstrumentationRegistry.getArguments()
        val directory = File(checkNotNull(args.getString("additionalTestOutputDir"))).apply { mkdirs() }
        val target = File(directory, "$name.png")
        check(!target.exists())
        fun eligible(): Boolean {
            var allowed = false
            scenario.onActivity {
                allowed = it.hasWindowFocus() && it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 &&
                    !WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars
            }
            return allowed
        }
        fun window() = shell("dumpsys window displays").lineSequence().map(String::trim)
            .single { it.startsWith("mCurrentFocus=") }
        compose.waitUntil(5_000) { eligible() }
        compose.waitForIdle()
        val focused = window()
        check(focused.contains("${context.packageName}/") && focused.contains("NovaLauncherActivity"))
        SystemClock.sleep(350)
        val deadline = SystemClock.elapsedRealtime() + 8_000
        do {
            check(window() == focused && eligible()) { "The fixture lost its preview window." }
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            if (screenshot != null) {
                try {
                    if (screenshot.width == width && screenshot.height == HEIGHT && hasVisibleContent(screenshot)) {
                        val bytes = ByteArrayOutputStream()
                        check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                        if (bytes.size() >= 8192) {
                            check(window() == focused && eligible())
                            target.outputStream().use(bytes::writeTo)
                            return
                        }
                    }
                } finally {
                    screenshot.recycle()
                }
            }
            SystemClock.sleep(120)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Android did not produce a complete ${width}x$HEIGHT fictional capture of $name.")
    }

    private fun hasVisibleContent(bitmap: Bitmap): Boolean {
        val colours = hashSetOf<Int>()
        for (y in 60 until bitmap.height - 60 step 13) {
            for (x in 10 until bitmap.width - 10 step 11) {
                colours.add(bitmap.getPixel(x, y))
                if (colours.size > 20) return true
            }
        }
        return false
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText() }

    private companion object {
        const val COVER_WIDTH = 398
        const val INNER_WIDTH = 790
        const val HEIGHT = 880
    }
}
