package uk.co.traynor.privategallery.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class NovaLauncherWidget103Test {
    private val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val preview = args.getString("novaosBuild102Preview") == "true"
    private val store = NovaLauncherStore(context)
    private val manager = AppWidgetManager.getInstance(context)
    private val component = ComponentName(instrumentation.context.packageName, LauncherWidgetFixture70::class.java.name)

    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule {
        if (preview) 398 to 880 else null
    }).around(compose)

    @Test fun resizesBoundWidgetAndRetainsPlacementAcrossFold() {
        assumeTrue(preview)
        check(Build.VERSION.SDK_INT == 37 && shell("getprop ro.kernel.qemu").trim() == "1")
        check(context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        val privacy = ScreenPrivacyPreference(context)
        val original = store.read()
        val prompt = store.askForDefaultHome()
        val capture = privacy.isAllowed
        check(!original.configured && original.widgets.isEmpty())
        val host = AppWidgetHost(context, NovaLauncherActivity.WIDGET_HOST_ID)
        check(host.appWidgetIds.isEmpty())
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(context, NovaLauncherActivity::class.java)
        try {
            check(store.save(original.copy(configured = true, separateDisplays = false,
                cover = LauncherLayout(pages = listOf(emptyList()), dock = listOf(LauncherItem.Workspace)),
                homeOptions = LauncherHomeOptions(showHeading = false, showSanctuaryBanner = false))))
            check(store.setAskForDefaultHome(false) && privacy.setAllowed(true))
            shell("appwidget grantbind --package ${context.packageName}")
            ActivityScenario.launch<NovaLauncherActivity>(intent).use { scenario ->
                val provider = manager.installedProviders.single { it.provider == component }
                scenario.onActivity { it.bindWidget(provider, false) }
                compose.waitUntil(12_000) { store.read().widgets.size == 1 }
                val widget = store.read().widgets.single()
                check(widget.footprint == LauncherCell(0, 0).rect(LauncherCellSpan(2, 1)))
                verifyHost(scenario, widget, "widget-before", 398)
                compose.onNodeWithContentDescription("Launcher menu").performClick()
                compose.onNodeWithText("Edit Home").performClick()
                val tile = "launcher-edit-widget-${widget.id}"
                compose.onNodeWithTag("launcher-layout-editor").performScrollToNode(hasTestTag(tile))
                compose.onNodeWithTag(tile).performClick()
                compose.onNodeWithText("3 × 2").performScrollTo().performClick()
                compose.onNodeWithContentDescription("Column 2, row 2").assertIsEnabled().performTouchInput { click(center) }
                compose.onNodeWithText("Apply").performClick()
                val moved = widget.copy(footprint = LauncherCell(1, 1).rect(LauncherCellSpan(3, 2)))
                compose.waitForIdle()
                val actual = store.read().widgets.single()
                check(actual == moved) { "Expected ${moved.footprint}, saved ${actual.footprint}, same binding: ${actual.id == widget.id}" }
                compose.onNodeWithTag("launcher-layout-editor").performScrollToIndex(0)
                compose.onNodeWithText("Done").performClick()
                verifyHost(scenario, moved, "widget-resized", 398)
                scenario.recreate()
                verifyHost(scenario, moved, null, 398)
                shell("wm size 790x880")
                verifyHost(scenario, moved, "widget-unfolded", 790)
                shell("wm size 398x880")
                verifyHost(scenario, moved, null, 398)
            }
        } finally {
            shell("appwidget revokebind --package ${context.packageName}")
            host.appWidgetIds.forEach(host::deleteAppWidgetId)
            check(store.save(original) && store.setAskForDefaultHome(prompt) && privacy.setAllowed(capture))
        }
    }

    private fun verifyHost(scenario: ActivityScenario<NovaLauncherActivity>, widget: LauncherWidget, name: String?, width: Int) {
        val rect = checkNotNull(widget.footprint)
        val layout = store.read()
        check(layout.widgets == listOf(widget))
        val grid = layout.homeGrid(width >= LauncherExpandedWidth)
        val expectedWidth = (width - if (width >= LauncherExpandedWidth) 52 else 28) * rect.span.columns / grid.columns
        val expectedHeight = launcherHomeRowHeight(layout.appearance) * rect.span.rows
        var last = "waiting for focused activity"
        try {
            compose.waitUntil(20_000) {
                var ready = false
                runCatching {
                    scenario.onActivity { activity ->
                        if (!activity.hasWindowFocus() || activity.window.decorView.width != width ||
                            activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) return@onActivity
                        val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                        val view = root.descendants.filterIsInstance<AppWidgetHostView>()
                            .singleOrNull { it.appWidgetId == widget.id } ?: return@onActivity
                        last = "host ${view.width}×${view.height}, waiting for provider content"
                        val content = view.findViewById<TextView>(android.R.id.text1) ?: return@onActivity
                        val availableWidth = view.width - view.paddingLeft - view.paddingRight
                        val availableHeight = view.height - view.paddingTop - view.paddingBottom
                        last = "host ${view.width}×${view.height}, available $availableWidth×$availableHeight, content ${content.width}×${content.height}: ${content.text}"
                        ready = kotlin.math.abs(view.width - expectedWidth) <= 1 && view.height == expectedHeight &&
                            view.isShown && content.width == availableWidth && content.height == availableHeight &&
                            content.text.toString() == "Playback · $availableWidth × $availableHeight dp"
                    }
                }.onFailure { last = it.toString() }
                ready
            }
        } catch (failure: Throwable) {
            throw AssertionError("Expected $expectedWidth×$expectedHeight for $width, observed $last", failure)
        }
        check(manager.getAppWidgetInfo(widget.id)?.provider == component && store.read().widgets == listOf(widget))
        if (name != null) {
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                check(bitmap.width == width && bitmap.height == 880)
                val directory = File(checkNotNull(args.getString("additionalTestOutputDir"))).apply { mkdirs() }
                File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText() }
}
