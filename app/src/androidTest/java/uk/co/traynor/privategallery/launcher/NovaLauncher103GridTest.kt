package uk.co.traynor.privategallery.launcher

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class NovaLauncher103GridTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val viewport = BrowserViewportRule { method ->
        if (method.startsWith("fold")) 790 to 880 else 398 to 880
    }
    @get:Rule val rules: TestRule = RuleChain.outerRule(viewport).around(compose)

    @Test fun coverTopRowAndPageDrag() = dragAcrossGrid(false)
    @Test fun foldTopRowAndPageDrag() = dragAcrossGrid(true)

    private fun dragAcrossGrid(inner: Boolean) {
        val store = NovaLauncherStore(compose.activity)
        val previous = store.read()
        val app = LauncherBuiltIn.NOTES.app(compose.activity.packageName)
        val other = LauncherBuiltIn.CALENDAR.app(compose.activity.packageName)
        val shortcut = LauncherItem.App(app.component)
        val missing = LauncherItem.App("example.unavailable/.Main")
        val layout = LauncherLayout(
            pages = listOf(listOf(shortcut, missing, LauncherItem.App(other.component)), emptyList()),
            pageCells = mapOf(0 to listOf(LauncherCell(0, 2), LauncherCell(1, 0), LauncherCell(0, 0))),
        )
        val options = LauncherHomeOptions(showHeader = !inner, showHeading = !inner, showSanctuaryBanner = !inner)
        var state by mutableStateOf(NovaLauncherState(
            configured = true, cover = layout, inner = layout, homeOptions = options,
        ))
        val actions = LauncherUiActions(
            save = { next -> store.save(next).also { if (it) state = NovaLauncherStore(compose.activity).read() } },
            launchApp = {}, launchShortcut = {}, openWorkspace = {}, selectHome = {}, continueWithCurrentHome = {},
            emergencyPhone = {}, reviewSanctuary = {}, setOutsideProtection = {}, chooseWallpaper = {},
            addWidget = {}, removeWidget = {}, exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> },
        )
        val name = if (inner) "inner" else "cover"
        fun tile() = compose.onNodeWithTag("launcher-app-${app.component}")
        fun destination(cell: LauncherCell): Offset {
            val node = compose.onNodeWithTag("launcher-home-cell-grid").fetchSemanticsNode()
            val grid = node.boundsInRoot
            // The accepted cover layout fits rows to the viewport. Use the measured
            // grid rather than assuming the regular (unfitted) dp row height.
            val rows = state.homeGrid(inner).rows
            return Offset(grid.left + (cell.column + .5f) * node.size.width / state.homeGrid(inner).columns,
                grid.top + (cell.row + .5f) * node.size.height / rows)
        }
        fun assertPosition(page: Int, cell: LauncherCell) {
            val actual = tile().assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center
            assertTrue("Rendered $actual, expected ${destination(cell)}", (actual - destination(cell)).getDistance() < 3f)
            val saved = NovaLauncherStore(compose.activity).read()
            assertEquals(options, saved.homeOptions)
            val persisted = saved.layout(inner)
            assertEquals(cell, persisted.pageCells.getValue(page)[persisted.pages[page].indexOf(shortcut)])
            assertEquals(layout, saved.layout(!inner))
        }
        fun drag(cell: LauncherCell) {
            val source = tile().fetchSemanticsNode().boundsInRoot.center
            val target = destination(cell)
            tile().performTouchInput {
                down(center)
                advanceEventTime(800)
                moveBy(target - source)
            }
            compose.onNodeWithTag("launcher-drop-target").assertIsDisplayed()
            compose.onNodeWithTag("launcher-home-pages").performTouchInput { up() }
            assertPosition(0, cell)
        }
        try {
            assertTrue(store.save(state))
            compose.setContent {
                NovaLauncherScreen(state, listOf(app, other), emptyList(), emptyMap(), true, false, actions)
            }
            compose.onNodeWithTag("nova-launcher-$name").assertIsDisplayed()
            val header = compose.onNodeWithContentDescription("Launcher menu")
            val clock = compose.onNodeWithTag("launcher-theme-clock-nova")
            val banner = compose.onNodeWithTag("launcher-sanctuary-status")
            for (node in listOf(header, clock, banner)) {
                if (inner) node.assertDoesNotExist() else node.assertIsDisplayed()
            }
            assertPosition(0, LauncherCell(0, 2))
            capture("grid-$name-before")
            drag(LauncherCell(1, 0))
            assertEquals(LauncherCell(0, 2), state.layout(inner).pageCells.getValue(0)[1])
            capture("grid-$name-top-row")
            drag(LauncherCell(2, 0))
            drag(LauncherCell(2, 1))
            val pager = compose.onNodeWithTag("launcher-home-pages")
            val bounds = pager.fetchSemanticsNode().boundsInRoot
            val source = tile().fetchSemanticsNode().boundsInRoot.center
            tile().performTouchInput {
                down(center)
                advanceEventTime(800)
                moveBy(Offset(bounds.right - 2.dp.toPx(), bounds.center.y) - source)
            }
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Home page 2") and isSelected()).fetchSemanticsNodes().isNotEmpty()
            }
            val top = LauncherCell(1, 0)
            val target = destination(top)
            pager.performTouchInput {
                moveTo(target - bounds.topLeft)
                up()
            }
            assertPosition(1, top)
            assertTrue(shortcut !in state.layout(inner).pages.first())
        } finally {
            assertTrue(store.save(previous))
        }
    }

    private fun capture(name: String) {
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("novaosBuild102Preview") != "true") return
        check(Build.VERSION.SDK_INT == 37 && compose.activity.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        val file = File(checkNotNull(args.getString("additionalTestOutputDir")), "$name.png")
        file.parentFile?.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
