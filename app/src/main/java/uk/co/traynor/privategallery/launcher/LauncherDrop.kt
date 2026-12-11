package uk.co.traynor.privategallery.launcher

/** A null page refers to the dock. The index is in the saved list, including hidden items. */
internal data class LauncherSlot(val page: Int?, val index: Int)
internal data class LauncherDrop(val slot: LauncherSlot, val group: Boolean = false, val cell: LauncherCell? = null)

internal fun LauncherLayout.itemsAt(page: Int?): List<LauncherItem>? =
    if (page == null) dock else pages.getOrNull(page)

internal fun LauncherLayout.uniqueFolderSlot(folder: LauncherItem.Folder): LauncherSlot? = buildList {
    pages.forEachIndexed { page, items ->
        items.forEachIndexed { index, item -> if (item == folder) add(LauncherSlot(page, index)) }
    }
    dock.forEachIndexed { index, item -> if (item == folder) add(LauncherSlot(null, index)) }
}.singleOrNull()

internal fun LauncherLayout.replaceFolderAt(
    slot: LauncherSlot,
    expected: LauncherItem.Folder,
    replacement: LauncherItem.Folder,
): LauncherLayout? {
    val items = itemsAt(slot.page) ?: return null
    if (items.getOrNull(slot.index) != expected) return null
    val page = slot.page
    val updated = items.mapIndexed { index, item -> if (index == slot.index) replacement else item }
    return if (page == null) copy(dock = updated)
        else withPageItems(page, updated, pageCells[page] ?: List(updated.size) { null })
}

internal fun LauncherLayout.dropLauncherItem(
    item: LauncherItem,
    source: LauncherSlot?,
    drop: LauncherDrop,
): LauncherLayout {
    val (page, index) = drop.slot
    val destination = itemsAt(page) ?: return this
    if (index !in 0..destination.size || (source == drop.slot && drop.cell == null)) return this
    val sourceItems = source?.let { itemsAt(it.page) }
    if (source != null && sourceItems?.getOrNull(source.index) != item) return this
    val sameList = source != null && source.page == page
    if (page != null && sameList && drop.cell != null) {
        val cells = (pageCells[page] ?: List(destination.size) { null }).toMutableList()
        cells[source.index] = drop.cell
        return withPageItems(page, destination, cells)
    }
    val grouped = if (drop.group) {
        groupLauncherApp(item, destination.getOrNull(index)) ?: return this
    } else {
        val capacity = if (page == null) MAX_LAUNCHER_DOCK_ITEMS else MAX_LAUNCHER_PAGE_ITEMS
        if (!sameList && (destination.size >= capacity || item in destination)) return this
        null
    }

    val updated = if (source != null && sourceItems != null) {
        withoutItemAt(source)
    } else this
    val insertion = if (sameList && source.index < index) index - 1 else index
    val items = checkNotNull(updated.itemsAt(page)).toMutableList()
    val cells = page?.let(updated.pageCells::get)?.toMutableList() ?: MutableList<LauncherCell?>(items.size) { null }
    if (grouped == null) {
        items.add(insertion, item)
        cells.add(insertion, drop.cell)
    } else items[insertion] = grouped
    return if (page == null) updated.copy(dock = items) else updated.withPageItems(page, items, cells)
}

internal fun LauncherLayout.withItemsAt(page: Int?, items: List<LauncherItem>): LauncherLayout =
    if (page == null) copy(dock = items) else withPageItems(page, items, retainCells(page, items))

internal fun LauncherLayout.withoutItemAt(slot: LauncherSlot): LauncherLayout {
    val items = itemsAt(slot.page) ?: return this
    if (slot.index !in items.indices) return this
    val next = items.filterIndexed { index, _ -> index != slot.index }
    val page = slot.page ?: return copy(dock = next)
    val cells = (pageCells[page] ?: List(items.size) { null }).filterIndexed { index, _ -> index != slot.index }
    return withPageItems(page, next, cells)
}

internal fun groupLauncherApp(item: LauncherItem, target: LauncherItem?): LauncherItem.Folder? {
    if (item !is LauncherItem.App) return null
    return when (target) {
        is LauncherItem.App -> if (target == item) null
            else LauncherItem.Folder("Folder", listOf(target.component, item.component))
        is LauncherItem.Folder -> if (item.component in target.apps || target.apps.size >= MAX_LAUNCHER_FOLDER_ITEMS) null
            else target.copy(apps = target.apps + item.component)
        else -> null
    }
}

/** Move one stored folder member to the slot immediately after its source. */
internal fun LauncherLayout.moveFolderMemberOut(
    slot: LauncherSlot,
    expected: LauncherItem.Folder,
    component: String,
): LauncherLayout? {
    val items = itemsAt(slot.page) ?: return null
    if (items.getOrNull(slot.index) != expected || component !in expected.apps ||
        items.any { it == LauncherItem.App(component) }
    ) return null
    val remaining = expected.apps.filterNot { it == component }
    val capacity = if (slot.page == null) MAX_LAUNCHER_DOCK_ITEMS else MAX_LAUNCHER_PAGE_ITEMS
    if (remaining.isNotEmpty() && items.size >= capacity) return null
    val next = items.toMutableList()
    if (remaining.isEmpty()) next.removeAt(slot.index)
    else next[slot.index] = if (remaining.size == 1) LauncherItem.App(remaining.single())
        else expected.copy(apps = remaining)
    next.add(slot.index + if (remaining.isEmpty()) 0 else 1, LauncherItem.App(component))
    val page = slot.page ?: return copy(dock = next)
    val cells = (pageCells[page] ?: List(items.size) { null }).toMutableList()
    if (remaining.isNotEmpty()) cells.add(slot.index + 1, null)
    return withPageItems(page, next, cells)
}
