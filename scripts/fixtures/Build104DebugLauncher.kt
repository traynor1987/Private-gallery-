package uk.co.traynor.privategallery.launcher

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.upgrade.Build100InstalledApkWitness

/** Compile once against Build 104. Only invoke its layout constructors on the seeding side. */
class LauncherProcess70Test {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = LauncherItem.App("com.android.settings/.Settings")
    private val browser = LauncherItem.App("com.android.chrome/com.google.android.apps.chrome.Main")
    private val folder = LauncherItem.Folder("Travel", listOf(settings.component, browser.component))
    private val cover = listOf(listOf(LauncherItem.Workspace), listOf(folder))
    private val inner = listOf(listOf(browser), listOf(LauncherItem.SmartFolder(LauncherCategory.RECENTLY_USED, "Recents")))
    private val dock = listOf(LauncherItem.Workspace, browser)
    private val coverCells = mapOf(0 to listOf(LauncherCell(1, 0)), 1 to listOf(LauncherCell(2, 3)))
    private val innerCells = mapOf(0 to listOf(LauncherCell(3, 0)), 1 to listOf(LauncherCell(2, 2)))
    private val widgetBounds = LauncherCellRect(0, 1, LauncherCellSpan(2, 2))
    private val look = LauncherLook.FLOATING.preset(LauncherAppearance(grid = LauncherGrid.COMPACT)).let {
        it.copy(studio = it.studio.copy(innerGrid = LauncherGrid.SPACIOUS, customAccent = 0x8659C9,
            folder = LauncherFolderAppearance(LauncherFolderMode.LIST)))
    }

    @Test fun seedConfiguredLauncher() {
        val store = NovaLauncherStore(context)
        val workspace = WorkspaceLayoutStore(context)
        val expected = NovaLauncherState(
            configured = true, separateDisplays = true,
            cover = LauncherLayout(pages = cover, dock = dock, pageCells = coverCells),
            inner = LauncherLayout(pages = inner, dock = listOf(settings), pageCells = innerCells),
            widgets = listOf(LauncherWidget(741, settings.component, false, 1, widgetBounds),
                LauncherWidget(742, settings.component, true, 0, widgetBounds)),
            appearance = look,
        )
        val previous = expected.copy(cover = expected.cover.copy(pages = cover.reversed()),
            inner = expected.inner.copy(pages = inner.reversed()),
            appearance = look.copy(wallpaper = LauncherWallpaper.MIDNIGHT))
        assertEquals(WorkspaceLayoutMode.SEPARATE, workspace.read().mode)
        assertTrue(store.save(previous))
        assertEquals(previous, store.read())
        assertTrue(workspace.useLauncher())
        assertTrue(store.save(expected))
        assertEquals(expected, store.read())
        Build100InstalledApkWitness.recordIfRequested("launcher-seed")
    }

    private fun verify(actual: NovaLauncherState, previous: Boolean) {
        assertTrue(actual.configured && actual.separateDisplays)
        assertEquals(if (previous) cover.reversed() else cover, actual.cover.pages)
        assertEquals(if (previous) inner.reversed() else inner, actual.inner.pages)
        assertEquals(coverCells, actual.cover.pageCells)
        assertEquals(innerCells, actual.inner.pageCells)
        assertEquals(dock, actual.cover.dock)
        assertEquals(listOf(settings), actual.inner.dock)
        assertEquals(if (previous) look.copy(wallpaper = LauncherWallpaper.MIDNIGHT) else look, actual.appearance)
        assertEquals(listOf(listOf(741, settings.component, false, 1, widgetBounds), listOf(742, settings.component, true, 0, widgetBounds)),
            actual.widgets.map { listOf(it.id, it.provider, it.wide, it.page, it.footprint) })
    }

    @Test fun verifyConfiguredLauncherAfterProcessDeath() {
        val store = NovaLauncherStore(context)
        val workspace = WorkspaceLayoutStore(context)
        verify(store.read(), false)
        assertEquals(WorkspaceLayoutMode.MIRROR, workspace.read().mode)
        assertTrue(workspace.restorePrevious())
        verify(store.read(), true)
        assertEquals(WorkspaceLayoutMode.SEPARATE, workspace.read().mode)
        Build100InstalledApkWitness.recordIfRequested("launcher-restart")
    }
}
