"""Populate the original-key fixture with saved Build 102 cells and widget sizes."""

# Apply these once, after the Build 102 fixture's constructor isolation. The
# geometry types have the same ABI on both sides of this particular upgrade.
PLACEMENT_ADAPTATIONS = (
    (b"import uk.co.traynor.privategallery.launcher.LauncherLayout",
     b"""import uk.co.traynor.privategallery.launcher.LauncherLayout
import uk.co.traynor.privategallery.launcher.LauncherCell
import uk.co.traynor.privategallery.launcher.LauncherCellRect
import uk.co.traynor.privategallery.launcher.LauncherCellSpan""", 1),
    (b"        val innerFavourites = setOf(browser.component)",
     b"""        val innerFavourites = setOf(browser.component)
        val coverCells = mapOf(0 to listOf(LauncherCell(1, 0)), 1 to listOf(LauncherCell(2, 3)))
        val innerCells = mapOf(0 to listOf(LauncherCell(3, 0), null), 2 to listOf(LauncherCell(0, 0)))
        val coverBounds = LauncherCellRect(0, 1, LauncherCellSpan(2, 2))
        val innerBounds = LauncherCellRect(1, 1, LauncherCellSpan(3, 1))""", 1),
    (b"favourites = coverFavourites)", b"favourites = coverFavourites, pageCells = coverCells)", 1),
    (b"favourites = innerFavourites)", b"favourites = innerFavourites, pageCells = innerCells)", 1),
    (b'LauncherWidget(741, "com.android.settings/.Settings", false, 1)',
     b'LauncherWidget(741, "com.android.settings/.Settings", false, 1, footprint = coverBounds)', 1),
    (b'LauncherWidget(742, "com.android.settings/.Settings", true, 2)',
     b'LauncherWidget(742, "com.android.settings/.Settings", true, 2, footprint = innerBounds)', 1),
    (b'        assertEquals("Preserve widget placements on both layouts", listOf(',
     b"""        assertEquals("Preserve sparse cover cells", coverCells, actual.cover.pageCells)
        assertEquals("Preserve sparse unfolded cells", innerCells, actual.inner.pageCells)
        assertEquals("Preserve widget size and position", listOf(coverBounds, innerBounds),
            actual.widgets.map { it.footprint })
        assertEquals("Preserve widget placements on both layouts", listOf(""", 1),
)
