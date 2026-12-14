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
import androidx.compose.ui.geometry.Offset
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
                liveEdit(scenario, moved, 398)
                shell("wm size 790x880")
                verifyHost(scenario, moved, "widget-unfolded", 790)
                liveEdit(scenario, moved, 790)
                shell("wm size 398x880")
                verifyHost(scenario, moved, null, 398)
            }
        } finally {
            shell("appwidget revokebind --package ${context.packageName}")
            host.appWidgetIds.forEach(host::deleteAppWidgetId)
            check(store.save(original) && store.setAskForDefaultHome(prompt) && privacy.setAllowed(capture))
        }
    }

    private fun liveEdit(scenario: ActivityScenario<NovaLauncherActivity>, original: LauncherWidget, width: Int) {
        val unfolded = width == 790
        val prefix = if (unfolded) "widget-inner" else "widget-cover"
        val layout = store.read()
        val dx = (width - if (unfolded) 52 else 28).toFloat() / layout.homeGrid(unfolded).columns
        val dy = launcherHomeRowHeight(layout.appearance).toFloat()
        val node = compose.onNodeWithTag("launcher-home-widget-${original.id}")
        val grid = compose.onNodeWithTag("launcher-home-cell-grid")
        fun hold() {
            // Real FrameLayout long-press timeout runs on the main looper, outside the Compose clock.
            node.performTouchInput { down(center) }
            try {
                compose.waitUntil(5_000) {
                    compose.onAllNodesWithContentDescription("Drag widget").fetchSemanticsNodes().size == 1
                }
            } finally { node.performTouchInput { up() } }
        }
        fun drag(handle: String, x: Int, y: Int, destination: LauncherCellRect) {
            val before = store.read().widgets.single()
            val control = compose.onNodeWithContentDescription(handle)
            control.performTouchInput { down(center); moveBy(Offset(x * dx, y * dy), 120L) }
            try {
                compose.waitForIdle()
                val rendered = node.fetchSemanticsNode().boundsInRoot
                val page = grid.fetchSemanticsNode().boundsInRoot
                check(kotlin.math.abs(rendered.left - page.left - dx * destination.column) <= 1f &&
                    kotlin.math.abs(rendered.top - page.top - dy * destination.row) <= 1f &&
                    kotlin.math.abs(rendered.width - dx * destination.span.columns) <= 1f &&
                    kotlin.math.abs(rendered.height - dy * destination.span.rows) <= 1f) {
                    "During $handle expected $destination, got $rendered in $page"
                }
                check(store.read().widgets.single() == before)
            } finally { grid.performTouchInput { up() } }
            compose.waitForIdle()
            check(store.read().widgets.single() == original.copy(footprint = destination))
        }
        fun finish() {
            grid.performTouchInput { click(Offset(dx / 2, dy * 3.5f)) }
            compose.onNodeWithContentDescription("Drag widget").assertDoesNotExist()
        }
        hold()
        compose.waitForIdle()
        scenario.onActivity { check(it.hasWindowFocus() && it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) }
        android.os.SystemClock.sleep(300)
        val image = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            check(image.width == width && image.height == 880)
            val dir = File(checkNotNull(args.getString("additionalTestOutputDir")))
            File(dir, "$prefix-handles.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { image.recycle() }
        val compact = if (unfolded) LauncherCellSpan(1, 2) else LauncherCellSpan(2, 1)
        val start = LauncherCell(1, 1)
        val home = LauncherCell(0, 0)
        drag("Resize from end", compact.columns - 3, 0, start.rect(LauncherCellSpan(compact.columns, 2)))
        if (!unfolded) {
            // A single cover column would crowd the controls. It must not become a new size.
            drag("Resize from end", -1, 0, start.rect(LauncherCellSpan(2, 2)))
            drag("Resize from bottom", 0, -1, start.rect(compact))
        }
        drag("Drag widget", -1, -1, home.rect(compact))
        finish()
        val moved = original.copy(footprint = home.rect(compact))
        verifyHost(scenario, moved, "$prefix-live", width)
        scenario.recreate()
        verifyHost(scenario, moved, null, width)
        hold()
        drag("Drag widget", 1, 1, start.rect(compact))
        drag("Resize from end", 3 - compact.columns, 0, start.rect(LauncherCellSpan(3, compact.rows)))
        if (!unfolded) drag("Resize from bottom", 0, 1, checkNotNull(original.footprint))
        finish()
        verifyHost(scenario, original, null, width)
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
            // View layout can precede the compositor by several frames, particularly on a display change.
            compose.waitForIdle()
            android.os.SystemClock.sleep(400)
            compose.waitUntil(12_000) {
                val bounds = android.graphics.Rect()
                scenario.onActivity { activity ->
                    check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
                    if (!activity.hasWindowFocus() || activity.window.decorView.width != width) return@onActivity
                    val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                    val view = root.descendants.filterIsInstance<AppWidgetHostView>()
                        .singleOrNull { it.appWidgetId == widget.id } ?: return@onActivity
                    val content = view.findViewById<TextView>(android.R.id.text1) ?: return@onActivity
                    val point = IntArray(2)
                    content.getLocationOnScreen(point)
                    if (content.text.toString() == "Playback · ${content.width} × ${content.height} dp" &&
                        kotlin.math.abs(view.width - expectedWidth) <= 1 && view.height == expectedHeight) {
                        bounds.set(point[0], point[1], point[0] + content.width, point[1] + content.height)
                    }
                }
                if (bounds.isEmpty || bounds.left < 0 || bounds.right > width ||
                    bounds.top < 0 || bounds.bottom > 880) return@waitUntil false
                val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return@waitUntil false
                try {
                    if (bitmap.width != width || bitmap.height != 880) return@waitUntil false
                    // Check all four quadrants against the real provider background, away from its text.
                    for (x in listOf(bounds.left + 20, bounds.right - 21)) {
                        for (y in listOf(bounds.top + 14, bounds.bottom - 15)) {
                            val pixel = bitmap.getPixel(x, y)
                            if (android.graphics.Color.red(pixel) !in 22..30 ||
                                android.graphics.Color.green(pixel) !in 50..58 ||
                                android.graphics.Color.blue(pixel) !in 89..97) return@waitUntil false
                        }
                    }
                    val directory = File(checkNotNull(args.getString("additionalTestOutputDir"))).apply { mkdirs() }
                    File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    true
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText() }
}
