package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test

class LauncherHomeCellsTest {
    @org.junit.Test fun homeFitsRowsWhenThereIsSpaceForCompactTiles() {
        val appearance = LauncherAppearance()
        org.junit.Assert.assertEquals(80f, launcherFittedHomeRowHeight(appearance, 400f, 5, 1f), .01f)
        org.junit.Assert.assertEquals(50f, launcherFittedHomeRowHeight(appearance, 250f, 5, 1f), .01f)
        org.junit.Assert.assertEquals(80f, launcherFittedHomeRowHeight(appearance, 400f, 5, 1.6f), .01f)
    }

    private val mail = LauncherItem.App("com.example.mail/.Main")
    private val maps = LauncherItem.App("com.example.maps/.Main")
    private val clock = LauncherWidget(7, "com.example.clock/.Widget", false)

    @Test fun populatedLegacyPagesFitWithoutDroppingEntriesOrChangingSavedData() {
        val items = List(MAX_LAUNCHER_PAGE_ITEMS) { LauncherItem.App("com.example.app$it/.Main") }
        val widgets = List(MAX_LAUNCHER_WIDGETS) { clock.copy(id = it + 1) }
        val state = NovaLauncherState(
            cover = LauncherLayout(pages = List(MAX_LAUNCHER_PAGES) { items }),
            appearance = LauncherAppearance(grid = LauncherGrid.SPACIOUS), widgets = widgets,
        )
        val page = state.homePage(false, 0)
        assertEquals(items.size, page.shortcuts.size)
        assertEquals(widgets.map(LauncherWidget::id).toSet(), page.widgets.keys)
        assertTrue(page.grid.rows > LauncherGrid.SPACIOUS.rows)
        assertTrue(page.occupied().all { it in page.grid })
        page.occupied().forEachIndexed { index, rect ->
            assertFalse(page.occupied().drop(index + 1).any(rect::overlaps))
        }
        assertEquals(LauncherCell(2, MAX_LAUNCHER_WIDGETS * 2), page.shortcuts[2].cell)
        assertTrue(state.cover.pageCells.isEmpty())
        assertEquals(items, state.cover.pages.last())
        assertEquals(widgets, state.widgets)
    }

    @Test fun fixedPresetsAndOverflowPreserveLegacyShortcutsAndWidgetBindings() {
        val expected = listOf(4 to 4, 4 to 5, 5 to 5, 5 to 6)
        assertEquals(expected, LauncherGrid.entries.map { it.columns(false) to it.rows })
        assertEquals(expected, LauncherGrid.entries.map { it.columns(true) to it.rows })
        val oldPages = List(12) { page -> List(48) { cell ->
            LauncherItem.App("com.example.app"+page+"x"+cell+"/.Main")
        } }
        val bindings = List(MAX_LAUNCHER_WIDGETS) { clock.copy(id = it + 1) }
        val original = NovaLauncherState(
            cover = LauncherLayout(pages = oldPages, startPage = 5),
            appearance = LauncherAppearance(grid = LauncherGrid.SPACIOUS), widgets = bindings,
        )
        val fixed = checkNotNull(original.fixedHomePages())
        assertEquals(oldPages.flatten().toSet(), fixed.cover.pages.flatten().toSet())
        assertEquals(oldPages.flatten().size, fixed.cover.pages.flatten().size)
        assertEquals(bindings.map { it.id to it.provider }, fixed.widgets.map { it.id to it.provider })
        assertTrue(fixed.cover.pages.size > oldPages.size)
        assertTrue(fixed.cover.startPage > original.cover.startPage)
        fixed.cover.pages.indices.forEach { page ->
            val geometry = fixed.homePage(false, page)
            assertEquals(LauncherCellGrid(4, 4), geometry.grid)
            assertTrue(geometry.occupied().all { it in geometry.grid })
            geometry.occupied().forEachIndexed { i, rect ->
                assertFalse(geometry.occupied().drop(i + 1).any(rect::overlaps))
            }
        }
        assertEquals(fixed, fixed.fixedHomePages())
    }

    @Test fun droppedShortcutKeepsEmptyCellsAndCannotDisplaceAWidgetOrLockedDock() {
        val placedClock = clock.copy(footprint = LauncherCell(0, 2).rect(LauncherCellSpan(4, 2)))
        val state = NovaLauncherState(cover = LauncherLayout(pages = listOf(listOf(mail, maps))), widgets = listOf(placedClock))
        val source = LauncherSlot(0, 0)
        val target = LauncherCell(3, 0)
        val moved = state.placeShortcut(false, mail, source, LauncherDrop(LauncherSlot(0, 2), cell = target))
        assertEquals(listOf(mail, maps), moved.cover.pages.single())
        assertEquals(listOf(target, LauncherCell(1, 0)), moved.homePage(false, 0).shortcuts.map(LauncherCellRect::cell))
        val widget = moved.homePage(false, 0).widgets.getValue(clock.id).cell
        assertEquals(moved, moved.placeShortcut(false, mail, source, LauncherDrop(LauncherSlot(0, 2), cell = widget)))
        assertEquals(moved, moved.placeShortcut(false, mail, source, LauncherDrop(LauncherSlot(null, 0))))
    }

    @Test fun floatingLegacyStackRetainsBothBindingsAndUsesOneFootprintBeforeShortcuts() {
        val second = clock.copy(id = 8, provider = "com.example.timer/.Widget")
        val state = NovaLauncherState(cover = LauncherLayout(pages = listOf(listOf(mail))), widgets = listOf(clock, second),
            appearance = LauncherAppearance(studio = LauncherStudioStyle(look = LauncherLook.FLOATING)))
        val home = state.homePage(false, 0)
        assertEquals(setOf(clock.id, second.id), home.legacyWidgetStack)
        assertEquals(home.widgets.getValue(clock.id), home.widgets.getValue(second.id))
        assertEquals(LauncherCell(0, 2), home.shortcuts.single().cell)
        assertEquals(2, home.occupied().size)
        val edited = checkNotNull(state.placeWidget(clock, 0, LauncherCellSpan(1, 1), LauncherCell(1, 2)))
        assertTrue(edited.homePage(false, 0).legacyWidgetStack.isEmpty())
        assertEquals(state.widgets.map(LauncherWidget::id), edited.widgets.map(LauncherWidget::id))
    }

    @Test fun homeOptionsRoundTripAndLayoutLockPreventsHomePlacement() {
        val state = NovaLauncherState(
            configured = true, cover = LauncherLayout(pages = listOf(listOf(mail))),
            widgets = listOf(clock),
            homeOptions = LauncherHomeOptions(layoutLocked = true, showHeading = false, showSanctuaryBanner = false),
        )
        val restored = LauncherLayoutCodec.decode(LauncherLayoutCodec.encode(state, portable = false), portable = false)
        assertEquals(state, restored)
        val destination = LauncherDrop(LauncherSlot(0, 1), cell = LauncherCell(3, 0))
        assertEquals(state, state.placeShortcut(false, mail, LauncherSlot(0, 0), destination))
        assertNull(state.placeWidget(clock, 0, LauncherCellSpan(1, 1), LauncherCell(3, 0)))
    }

    @Test fun sharedLayoutUsesTheSameAnchorsAndIsolatesIndependentInnerState() {
        val state = NovaLauncherState(
            separateDisplays = false,
            cover = LauncherLayout(pages = listOf(listOf(mail)), pageCells = mapOf(0 to listOf(LauncherCell(2, 2)))),
            inner = LauncherLayout(pages = listOf(listOf(maps)), pageCells = mapOf(0 to listOf(LauncherCell(3, 4)))),
        )
        assertEquals(state.homePage(false, 0), state.homePage(true, 0))
        val moved = state.placeShortcut(true, mail, LauncherSlot(0, 0),
            LauncherDrop(LauncherSlot(0, 1), cell = LauncherCell(0, 1)))
        assertEquals(state.inner, moved.inner)
        assertEquals(LauncherCell(0, 1), moved.homePage(false, 0).shortcuts.single().cell)
        assertEquals(LauncherCell(3, 4), moved.copy(separateDisplays = true).homePage(true, 0).shortcuts.single().cell)
    }

    @Test fun pageReorderAndCleanupUndoKeepWidgetIdsAndSparseCoordinates() {
        val state = NovaLauncherState(
            cover = LauncherLayout(listOf(listOf(mail), listOf(maps)), pageCells = mapOf(
                0 to listOf(LauncherCell(2, 2)), 1 to listOf(LauncherCell(3, 3)),
            ), startPage = 1), widgets = listOf(clock.copy(page = 1)),
        )
        val moved = state.movePage(false, 1, 0)
        assertEquals(listOf(maps), moved.cover.pages[0])
        assertEquals(LauncherCell(3, 3), moved.cover.pageCells.getValue(0).single())
        assertEquals(0, moved.cover.startPage)
        assertEquals(listOf(clock), moved.widgets)
        val cleaned = moved.cleanUpShortcuts(false, setOf(LauncherShortcutPosition(0, 0)))
        assertEquals(moved, cleaned.undoShortcutCleanup(false))
        val invalid = moved.placeWidget(clock, 0, LauncherCellSpan(2, 2), LauncherCell(2, 2))
        assertNull(invalid)
        val placed = checkNotNull(moved.placeWidget(clock, 1, LauncherCellSpan(2, 1), LauncherCell(0, 0)))
        assertEquals(clock.id, placed.widgets.single().id)
        assertEquals(LauncherCell(0, 0), placed.homePage(false, 1).widgets.getValue(clock.id).cell)
    }
    @Test fun movingLegacyWidgetPreservesProjectedShortcutsAcrossPagesAndRejectsCollisions() {
        val state = NovaLauncherState(
            cover = LauncherLayout(pages = listOf(listOf(mail), listOf(maps))),
            widgets = listOf(clock),
        )
        val sourceBefore = state.homePage(false, 0)
        val targetBefore = state.homePage(false, 1)
        val span = LauncherCellSpan(2, 2)
        assertNull(state.placeWidget(clock, 1, span, targetBefore.shortcuts.single().cell))
        val moved = checkNotNull(state.placeWidget(clock, 1, span, LauncherCell(0, 1)))
        assertEquals(sourceBefore.shortcuts, moved.homePage(false, 0).shortcuts)
        assertEquals(targetBefore.shortcuts, moved.homePage(false, 1).shortcuts)
        val placed = moved.widgets.single()
        assertEquals(clock.id, placed.id)
        assertEquals(1, placed.page)
        assertEquals(LauncherCell(0, 1).rect(span), placed.footprint)
        assertNull(moved.placeWidget(placed, 1, LauncherCellSpan(2, 3), LauncherCell(0, 0)))
        assertEquals(state.inner, moved.inner)
    }

    @Test fun movingOneWidgetDoesNotRepositionOtherLegacyWidgets() {
        val other = clock.copy(id = 8, footprint = LauncherCell(0, 0).rect(LauncherCellSpan(1, 1)))
        val state = NovaLauncherState(cover = LauncherLayout(pages = listOf(listOf(mail), emptyList())),
            widgets = listOf(clock, other))
        val oldPage = state.homePage(false, 0)
        val moved = checkNotNull(state.placeWidget(other, 1, LauncherCellSpan(1, 1), LauncherCell(0, 0)))
        assertEquals(oldPage.widgets[clock.id], moved.homePage(false, 0).widgets[clock.id])
        assertEquals(oldPage.shortcuts, moved.homePage(false, 0).shortcuts)
    }

}

