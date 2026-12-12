package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherCellGridTest {
    private val icon = LauncherCellSpan(1, 1)
    private val widget = LauncherCellSpan(2, 2)
    private val grid = LauncherCellGrid(columns = 4, rows = 3)

    @Test
    fun explicitPlacementLeavesGapsAndAcceptsTouchingEdges() {
        val widgetPlacement = LauncherCellRect(0, 0, widget)
        val occupied = listOf(widgetPlacement, LauncherCellRect(3, 0, icon))

        assertTrue(grid.canPlace(LauncherCellRect(2, 0, icon), occupied))
        assertTrue(grid.canPlace(LauncherCellRect(2, 1, widget), occupied))
        assertFalse(grid.canPlace(LauncherCellRect(1, 1, widget), occupied))
        assertFalse(grid.canPlace(LauncherCellRect(1, 1, icon), occupied))
        assertFalse(grid.canPlace(LauncherCellRect(3, 0, widget), occupied))
    }

    @Test
    fun movingOrResizingOnlyReleasesTheSourceFootprint() {
        val source = LauncherCellRect(0, 0, widget)
        val neighbour = LauncherCellRect(3, 2, icon)
        val moved = source.copy(column = 1, row = 1)

        assertFalse(grid.canPlace(moved, listOf(source, neighbour)))
        assertTrue(grid.canPlace(moved, listOf(neighbour)))
        assertFalse(grid.canPlace(moved.copy(span = LauncherCellSpan(3, 2)), listOf(neighbour)))
    }

    @Test
    fun automaticPlacementScansTopRowsForAWholeVacantFootprint() {
        val occupied = listOf(LauncherCellRect(0, 0, icon), LauncherCellRect(3, 1, icon))
        assertEquals(LauncherCellRect(1, 0, widget), grid.firstVacancy(widget, occupied))

        val reserveTop = LauncherCellRect(0, 0, LauncherCellSpan(4, 1))
        assertEquals(LauncherCellRect(0, 1, widget), grid.firstVacancy(widget, listOf(reserveTop)))

        val reserveMiddle = LauncherCellRect(0, 1, LauncherCellSpan(4, 1))
        assertNull(grid.firstVacancy(widget, listOf(reserveMiddle)))
    }

    @Test
    fun gridRejectsOffPageCoordinatesAndOversizedSpans() {
        assertTrue(LauncherCellRect(0, 0, LauncherCellSpan(4, 3)) in grid)
        assertFalse(LauncherCellRect(-1, 0, icon) in grid)
        assertFalse(LauncherCellRect(0, -1, icon) in grid)
        assertFalse(LauncherCellRect(2, 2, widget) in grid)
        assertFalse(LauncherCellRect(Int.MAX_VALUE, 0, widget) in grid)
        assertNull(grid.firstVacancy(LauncherCellSpan(5, 1), emptyList()))
        assertNull(grid.firstVacancy(LauncherCellSpan(1, 4), emptyList()))
        assertThrows(IllegalArgumentException::class.java) { LauncherCellSpan(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { LauncherCellGrid(1, -1) }
    }

    @Test
    fun overlapChecksHandleLargeCoordinatesWithoutWrapping() {
        val rect = LauncherCellRect(Int.MAX_VALUE, 0, widget)
        assertTrue(rect.overlaps(LauncherCellRect(Int.MAX_VALUE, 1, icon)))
        assertFalse(rect.overlaps(LauncherCellRect(Int.MIN_VALUE, 0, icon)))
    }
}
