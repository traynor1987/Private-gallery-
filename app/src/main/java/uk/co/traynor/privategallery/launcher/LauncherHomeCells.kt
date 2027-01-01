package uk.co.traynor.privategallery.launcher

internal const val MAX_HOME_CELL_COLUMNS = 8
internal const val MAX_HOME_WIDGET_ROWS = 6
internal const val MAX_HOME_CELL_ROWS = 192

internal data class LauncherCell(val column: Int, val row: Int) {
    fun rect(span: LauncherCellSpan = SHORTCUT_SPAN) = LauncherCellRect(column, row, span)
}

internal val SHORTCUT_SPAN = LauncherCellSpan(1, 1)
internal val LauncherCellRect.cell get() = LauncherCell(column, row)

internal fun launcherHomeRowHeight(appearance: LauncherAppearance): Int =
    when {
        !appearance.labels -> 82
        appearance.iconSize == LauncherIconSize.LARGE -> 108
        else -> 96
    }

internal fun launcherFittedHomeRowHeight(
    appearance: LauncherAppearance,
    availableHeight: Float,
    rows: Int,
    fontScale: Float,
): Float {
    require(rows > 0)
    // Home is a bounded grid, not a scrollable list. Available space includes
    // the inset, clock, dock and gesture reservations made by its caller.
    return minOf(launcherHomeRowHeight(appearance).toFloat(), (availableHeight / rows).coerceAtLeast(1f))
}

internal data class LauncherHomePage(
    val grid: LauncherCellGrid,
    val shortcuts: List<LauncherCellRect>,
    val widgets: Map<Int, LauncherCellRect>,
    val legacyWidgetStack: Set<Int> = emptySet(),
) {
    fun occupied(exceptShortcut: Int? = null, exceptWidget: Int? = null): List<LauncherCellRect> =
        shortcuts.filterIndexed { index, _ -> index != exceptShortcut } +
            widgets.filterKeys { id -> id != exceptWidget }.values.distinct()
}

internal fun NovaLauncherState.homeGrid(wide: Boolean): LauncherCellGrid {
    val inner = wide && separateDisplays
    val preset = appearance.gridFor(inner)
    return LauncherCellGrid(preset.columns(inner), preset.rows)
}

/** Legacy projection is lossless; the store reflows overflow into fixed pages before displaying it. */
internal fun NovaLauncherState.homePage(wide: Boolean, page: Int): LauncherHomePage {
    val layout = layout(wide)
    val base = homeGrid(wide)
    val capacity = base.copy(rows = MAX_HOME_CELL_ROWS + MAX_LAUNCHER_PAGE_ITEMS + MAX_LAUNCHER_WIDGETS * MAX_HOME_WIDGET_ROWS)
    val occupied = mutableListOf<LauncherCellRect>()
    fun reserve(rect: LauncherCellRect): LauncherCellRect? = rect.takeIf { capacity.canPlace(it, occupied) }
        ?.also(occupied::add)
    fun next(span: LauncherCellSpan): LauncherCellRect = checkNotNull(capacity.firstVacancy(span, occupied))
        .also(occupied::add)
    val savedCells = layout.pageCells[page].orEmpty()
    val pageWidgets = widgets.filter { it.wide == (wide && separateDisplays) && it.page == page }
    val savedShortcuts = layout.pages.getOrNull(page).orEmpty().mapIndexed { index, _ ->
        savedCells.getOrNull(index)?.let { reserve(it.rect()) }
    }
    val savedWidgets = pageWidgets.associate { widget ->
        val preferred = widget.footprint
        widget.id to preferred?.let { reserve(it) }
    }
    val legacyStack = if (appearance.studio.look == LauncherLook.FLOATING) {
        pageWidgets.filter { it.footprint == null }.map(LauncherWidget::id).takeIf { it.size > 1 }.orEmpty().toSet()
    } else emptySet()
    var stack: LauncherCellRect? = null
    val widgetRects = pageWidgets.associate { widget ->
        val saved = widget.footprint?.span
        val span = LauncherCellSpan(saved?.columns?.coerceAtMost(base.columns) ?: base.columns, saved?.rows ?: 2)
        val rect = if (widget.id in legacyStack) stack ?: next(span).also { stack = it }
            else savedWidgets[widget.id] ?: next(span)
        widget.id to rect
    }
    val shortcuts = savedShortcuts.map { it ?: next(SHORTCUT_SPAN) }
    val rows = maxOf(base.rows, occupied.maxOfOrNull { it.row + it.span.rows } ?: 0)
    return LauncherHomePage(base.copy(rows = rows), shortcuts, widgetRects, legacyStack)
}

/**
 * Reflow only pages whose old placement exceeds the selected fixed grid. Preserve all
 * shortcut occurrences, existing page order, widget binding IDs and valid saved positions.
 * New overflow pages are inserted directly after the source page. Return null rather
 * than silently losing anything if the bounded persisted layout cannot represent it.
 */
internal fun NovaLauncherState.fixedHomePages(): NovaLauncherState? {
    var result = this
    // The hidden independent layout must also stay valid when shared display mode is used.
    val source = copy(separateDisplays = true)
    for (wide in listOf(false, true)) {
        val original = source.layout(wide)
        val base = source.homeGrid(wide)
        val ownedWidgets = source.widgets.filter { it.wide == wide }
        val pages = mutableListOf<List<LauncherItem>>()
        val cells = mutableMapOf<Int, List<LauncherCell?>>()
        val movedWidgets = mutableMapOf<Int, LauncherWidget>()
        var start = original.startPage
        original.pages.forEachIndexed { index, items ->
            val offset = pages.size
            if (index == original.startPage) start = offset
            val geometry = source.homePage(wide, index)
            val pageWidgets = ownedWidgets.filter { it.page == index }
            val invalidSavedWidget = pageWidgets.any { it.footprint != null && it.footprint !in base }
            val invalidSavedCell = original.pageCells[index].orEmpty().any { it != null && it.rect() !in base }
            if (geometry.grid.rows <= base.rows && !invalidSavedWidget && !invalidSavedCell) {
                pages.add(items)
                original.pageCells[index]?.let { cells[offset] = it }
                pageWidgets.forEach { movedWidgets[it.id] = it.copy(page = offset) }
                return@forEachIndexed
            }
            // Reserve widgets before shortcut overflow; a widget is never split between pages.
            data class Bucket(
                val occupied: MutableList<LauncherCellRect> = mutableListOf(),
                val shortcuts: MutableList<LauncherItem> = mutableListOf(),
                val placement: MutableList<LauncherCell?> = mutableListOf(),
            )
            val buckets = mutableListOf(Bucket())
            fun allocate(span: LauncherCellSpan, old: LauncherCellRect?): Pair<Int, LauncherCellRect> {
                val preferred = old?.takeIf { base.canPlace(it, buckets[0].occupied) }
                if (preferred != null) {
                    buckets[0].occupied.add(preferred)
                    return 0 to preferred
                }
                buckets.forEachIndexed { i, bucket ->
                    val rect = base.firstVacancy(span, bucket.occupied)
                    if (rect != null) {
                        bucket.occupied.add(rect)
                        return i to rect
                    }
                }
                val rect = checkNotNull(base.firstVacancy(span, emptyList()))
                buckets.add(Bucket(occupied = mutableListOf(rect)))
                return buckets.lastIndex to rect
            }
            pageWidgets.forEach { widget ->
                val prior = geometry.widgets.getValue(widget.id)
                val span = LauncherCellSpan(prior.span.columns.coerceAtMost(base.columns), prior.span.rows.coerceAtMost(base.rows))
                val (bucket, rect) = allocate(span, prior)
                movedWidgets[widget.id] = widget.copy(page = offset + bucket, footprint = rect)
            }
            items.forEachIndexed { i, item ->
                val (bucket, rect) = allocate(SHORTCUT_SPAN, geometry.shortcuts[i])
                buckets[bucket].shortcuts.add(item)
                buckets[bucket].placement.add(rect.cell)
            }
            buckets.forEach { bucket ->
                if (bucket.placement.isNotEmpty()) cells[pages.size] = bucket.placement.toList()
                pages.add(bucket.shortcuts.toList())
            }
        }
        if (pages.size > MAX_LAUNCHER_PAGES) return null
        val next = original.copy(pages = pages, pageCells = cells, startPage = start)
        val changed = next != original || ownedWidgets.any { movedWidgets[it.id] != it }
        if (changed) {
            val widgets = result.widgets.map { movedWidgets[it.id] ?: it }
            result = if (wide) result.copy(inner = next, widgets = widgets, innerCleanupUndo = null, innerCleanupCells = emptyMap())
                else result.copy(cover = next, widgets = widgets, coverCleanupUndo = null, coverCleanupCells = emptyMap())
        }
    }
    return result
}

internal fun LauncherLayout.withPageItems(page: Int, items: List<LauncherItem>, cells: List<LauncherCell?>): LauncherLayout {
    require(page in pages.indices && items.size == cells.size)
    val coordinates = if (cells.any { it != null }) pageCells + (page to cells) else pageCells - page
    return copy(pages = pages.mapIndexed { index, original -> if (index == page) items else original }, pageCells = coordinates)
}

/** Keep cells attached to shortcut occurrences when a list is edited or projected. */
internal fun LauncherLayout.retainCells(page: Int, items: List<LauncherItem>): List<LauncherCell?> {
    val previous = pages.getOrNull(page).orEmpty()
    val coords = pageCells[page] ?: return List(items.size) { null }
    val remaining = previous.indices.toMutableSet()
    val matches = items.mapIndexed { index, item ->
        val samePosition = index.takeIf { it in remaining && previous[it] == item }
        val origin = samePosition ?: remaining.firstOrNull { previous[it] == item }
        origin?.also(remaining::remove)
    }
    return matches.mapIndexed { index, origin -> coords.getOrNull(origin ?: index.takeIf(remaining::contains) ?: -1) }
}

internal fun LauncherLayout.withPageOrder(order: List<Int>): LauncherLayout = copy(
    pages = order.map(pages::get),
    pageCells = order.mapIndexedNotNull { new, old -> pageCells[old]?.let { new to it } }.toMap(),
    startPage = order.indexOf(startPage).takeIf { it >= 0 } ?: startPage.coerceIn(order.indices),
)

internal fun LauncherLayout.withProjectedPages(next: List<List<LauncherItem>>): LauncherLayout = copy(
    pages = next,
    pageCells = next.mapIndexedNotNull { page, items ->
        retainCells(page, items).takeIf { cells -> cells.any { it != null } }?.let { page to it }
    }.toMap(),
    startPage = startPage.coerceIn(next.indices),
)

internal fun LauncherLayout.sameHomePages(other: LauncherLayout): Boolean =
    pages == other.pages && pageCells == other.pageCells

internal fun NovaLauncherState.positionedLayout(wide: Boolean, pages: Set<Int>): LauncherLayout {
    val current = layout(wide)
    return pages.filter { it in current.pages.indices }.fold(current) { next, page ->
        val cells = homePage(wide, page).shortcuts.map { rect -> rect.cell.takeIf { it.row < MAX_HOME_CELL_ROWS } }
        next.withPageItems(page, next.pages[page], cells)
    }
}

internal fun NovaLauncherState.placeShortcut(
    wide: Boolean,
    item: LauncherItem,
    source: LauncherSlot?,
    drop: LauncherDrop,
    visible: (LauncherItem) -> Boolean = { true },
): NovaLauncherState {
    if (homeOptions.layoutLocked && (drop.slot.page != null || source?.page != null)) return this
    if (dockOptions.locked && (drop.slot.page == null || source?.let { it.page == null } == true)) return this
    val page = drop.slot.page
    val cell = drop.cell
    var current = positionedLayout(wide, setOfNotNull(source?.page, page))
    if (page != null && cell != null) {
        if (page !in layout(wide).pages.indices || cell.row >= MAX_HOME_CELL_ROWS) return this
        val geometry = homePage(wide, page)
        val sourceIndex = source?.takeIf { it.page == page }?.index
        if (cell.rect() !in homeGrid(wide) || geometry.widgets.values.any { it.overlaps(cell.rect()) }) return this
        val occupant = geometry.shortcuts.indexOf(cell.rect())
        if (occupant >= 0 && occupant != sourceIndex) {
            val items = current.pages[page]
            if (visible(items[occupant])) return this
            // A missing app or filtered shortcut looks empty. Preserve it at the vacated
            // position, or let the next projection find space for an incoming drag.
            val cells = current.pageCells.getValue(page).toMutableList()
            cells[occupant] = sourceIndex?.let { cells.getOrNull(it) }
            current = current.withPageItems(page, items, cells)
        }
    }
    val next = current.dropLauncherItem(item, source, drop)
    return if (current == next) this else withLayout(wide, next)
}

/** Resolves against current geometry after Android's permission/configuration flow returns. */
internal fun NovaLauncherState.placeWidget(
    widget: LauncherWidget,
    page: Int,
    span: LauncherCellSpan,
    anchor: LauncherCell? = null,
): NovaLauncherState? {
    if (homeOptions.layoutLocked) return null
    val layout = if (widget.wide) inner else cover
    if (page !in layout.pages.indices || span.columns > MAX_HOME_CELL_COLUMNS || span.rows > MAX_HOME_WIDGET_ROWS) return null
    val owner = if (widget.wide && !separateDisplays) copy(separateDisplays = true) else this
    val geometry = owner.homePage(widget.wide, page)
    val existing = widgets.firstOrNull { it.id == widget.id }
    if (existing != null && existing != widget || existing == null && widgets.size >= MAX_LAUNCHER_WIDGETS) return null
    val occupied = geometry.occupied(exceptWidget = widget.id)
    val grid = owner.homeGrid(widget.wide)
    val placement = if (anchor == null) grid.firstVacancy(span, occupied)
        else anchor.rect(span).takeIf { grid.canPlace(it, occupied) }
    if (placement == null || placement.row >= MAX_HOME_CELL_ROWS) return null
    val placed = widget.copy(page = page, footprint = placement)
    // Freeze projected anchors on both affected pages before changing occupancy.
    // Otherwise legacy shortcuts/widgets without saved coordinates may jump into
    // the space vacated by this widget even though the user only moved/resized it.
    val affected = setOfNotNull(existing?.page, page)
    val originalPages = affected.associateWith { owner.homePage(widget.wide, it) }
    val positioned = owner.withLayout(widget.wide, owner.positionedLayout(widget.wide, affected))
    val retained = widgets.map { other ->
        if (other.id == widget.id) placed
        else if (other.wide != widget.wide) other
        else {
            val previous = originalPages[other.page]
            val previousRect = previous?.widgets?.get(other.id)
            // Shared legacy stacks remain stacks until edited; do not persist
            // two overlapping footprints as if they were independent widgets.
            val remainingStack = previous?.legacyWidgetStack.orEmpty() - widget.id
            if (previousRect != null && previousRect in owner.homeGrid(widget.wide) &&
                !(other.id in remainingStack && remainingStack.size > 1))
                other.copy(footprint = previousRect)
            else other
        }
    }
    return positioned.copy(separateDisplays = separateDisplays,
        widgets = if (existing == null) retained + placed else retained)
}

