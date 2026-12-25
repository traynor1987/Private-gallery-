package uk.co.traynor.privategallery.launcher

internal enum class LauncherWallpaper { OCEAN, MIDNIGHT, PLUM, DEVICE }
internal enum class LauncherTheme { SYSTEM, LIGHT, DARK }
internal enum class LauncherChristmasPalette { OFF, MIDNIGHT_BLUE, WINTER_WHITE, GOLD, CRIMSON }
internal enum class LauncherSnowfall(val flakes: Int) { OFF(0), LIGHT(22), MEDIUM(44), HEAVY(72) }
internal enum class LauncherAccent { SKY, TEAL, LAVENDER, AMBER }
internal enum class LauncherIconShape { ROUNDED, CIRCLE, SQUIRCLE }
internal enum class LauncherIconSize(val previewScale: Float) { SMALL(.82f), MEDIUM(.93f), LARGE(1f) }
internal enum class LauncherIconStyle(val label: String) { FULL_ICONS("Full Icons"), NOVA_TILES("Nova Tiles") }
internal enum class LauncherDock { GLASS, SOLID, TRANSPARENT, HIDDEN }
internal enum class LauncherNewAppPlacement { LIBRARY_ONLY, HOME }
internal enum class LauncherDrawerOrientation { VERTICAL, HORIZONTAL }
internal enum class LauncherSearchPlacement { HOME, DRAWER, BOTH }
internal enum class LauncherSort { NAME, FAVOURITES, FREQUENT }
internal enum class LauncherGesture { NONE, SWIPE_DOWN, DOUBLE_TAP, NOTIFICATIONS }

internal fun LauncherGesture.workspaceShortcutGesture(): LauncherGesture = when (this) {
    LauncherGesture.SWIPE_DOWN, LauncherGesture.DOUBLE_TAP -> LauncherGesture.DOUBLE_TAP
    LauncherGesture.NONE, LauncherGesture.NOTIFICATIONS -> LauncherGesture.NONE
}
internal enum class LauncherTemplate { MINIMAL, CLASSIC, PRODUCTIVITY, GAMING }
internal enum class LauncherStartingLayout { COPY_CURRENT, START_FRESH, TEMPLATE }

internal enum class LauncherGrid(private val cover: Int, private val inner: Int, val rows: Int) {
    SPACIOUS(4, 4, 4),
    STANDARD(4, 4, 5),
    DENSE(5, 5, 5),
    COMPACT(5, 5, 6);

    fun columns(wide: Boolean): Int = if (wide) inner else cover
}

internal data class LauncherAppearance(
    val wallpaper: LauncherWallpaper = LauncherWallpaper.OCEAN,
    val theme: LauncherTheme = LauncherTheme.SYSTEM,
    val accent: LauncherAccent = LauncherAccent.SKY,
    val iconShape: LauncherIconShape = LauncherIconShape.ROUNDED,
    val iconSize: LauncherIconSize = LauncherIconSize.MEDIUM,
    val labels: Boolean = true,
    val grid: LauncherGrid = LauncherGrid.STANDARD,
    val dock: LauncherDock = LauncherDock.GLASS,
    val iconStyle: LauncherIconStyle = LauncherIconStyle.FULL_ICONS,
    val studio: LauncherStudioStyle = LauncherStudioStyle(),
    val christmasPalette: LauncherChristmasPalette = LauncherChristmasPalette.OFF,
    val snowfall: LauncherSnowfall = LauncherSnowfall.OFF,
    // Prior versions could retain an inactive snowfall choice after turning the palette off.
    // Do not activate that legacy choice over a regular wallpaper without new opt-in.
    val snowOnOwnerWallpaper: Boolean = false,
)

internal fun LauncherAppearance.effectiveSnowfall(): LauncherSnowfall =
    if (ChristmasSnowPolicy.snowSelected(christmasPalette != LauncherChristmasPalette.OFF,
            snowOnOwnerWallpaper, snowfall != LauncherSnowfall.OFF)) snowfall else LauncherSnowfall.OFF

internal fun LauncherAppearance.withSnowfall(selection: LauncherSnowfall): LauncherAppearance =
    copy(snowfall = selection, snowOnOwnerWallpaper = if (christmasPalette == LauncherChristmasPalette.OFF)
        selection != LauncherSnowfall.OFF else snowOnOwnerWallpaper && selection != LauncherSnowfall.OFF)

internal data class LauncherDrawerOptions(
    val orientation: LauncherDrawerOrientation = LauncherDrawerOrientation.VERTICAL,
    val search: LauncherSearchPlacement = LauncherSearchPlacement.DRAWER,
    val sort: LauncherSort = LauncherSort.NAME,
    val folders: Boolean = true,
    val frequent: Boolean = true,
    val shortcutSearch: Boolean = false,
)

internal data class LauncherDockOptions(
    val locked: Boolean = true,
    val showInLibrary: Boolean = false,
    val labels: Boolean = false,
)

internal data class LauncherHomeOptions(
    val layoutLocked: Boolean = false,
    val showHeading: Boolean = true,
    val showSanctuaryBanner: Boolean = true,
    val showHeader: Boolean = true,
)

internal sealed interface LauncherItem {
    data class App(val component: String) : LauncherItem
    data class Folder(val name: String, val apps: List<String>) : LauncherItem
    data class SmartFolder(
        val category: LauncherCategory,
        val customName: String? = null,
        val included: List<String> = emptyList(),
    ) : LauncherItem {
        val name: String get() = customName ?: category.label
    }
    data object Workspace : LauncherItem
}

internal data class LauncherLayout(
    val pages: List<List<LauncherItem>> = listOf(emptyList()),
    val dock: List<LauncherItem> = listOf(LauncherItem.Workspace),
    val favourites: Set<String> = emptySet(),
    val pageCells: Map<Int, List<LauncherCell?>> = emptyMap(),
    val startPage: Int = 0,
)

private val stockSmartFolders = listOf(
    LauncherCategory.SUGGESTIONS, LauncherCategory.RECENTLY_USED,
    LauncherCategory.RECENTLY_ADDED, LauncherCategory.NOVA_OS,
).map { LauncherItem.SmartFolder(it) }

internal fun LauncherLayout.withSmartFolderTemplate(
    onlyIfEmpty: Boolean,
    capacity: Int = MAX_LAUNCHER_PAGE_ITEMS,
): LauncherLayout {
    val page = 1
    val items = pages.getOrNull(page).orEmpty()
    if (stockSmartFolders in pages || onlyIfEmpty && items.isNotEmpty()) return this
    val room = capacity.coerceIn(0, MAX_LAUNCHER_PAGE_ITEMS) - items.size
    if (room <= 0) return this
    val existing = items.filterIsInstance<LauncherItem.SmartFolder>().map { it.category }.toSet()
    val additions = stockSmartFolders.filterNot { it.category in existing }.take(room)
    if (additions.isEmpty()) return this

    val nextPages = List(maxOf(pages.size, page + 1)) { index ->
        if (index == page) items + additions else pages.getOrNull(index).orEmpty()
    }
    return withProjectedPages(nextPages)
}

internal enum class FoldLayoutSetup(val label: String, val description: String) {
    COPY_COVER("Copy Cover", "Copy cover pages, folders and icon positions."),
    BLANK("Start blank", "Start with an empty inner Home page."),
    TABLET("Arrange for inner display", "Fit cover shortcuts to the inner grid in page order."),
}

internal data class LauncherWidget(
    val id: Int,
    val provider: String,
    val wide: Boolean,
    val page: Int = 0,
    val footprint: LauncherCellRect? = null,
)

internal data class LauncherShortcutPosition(val page: Int, val item: Int)

internal data class NovaLauncherState(
    val configured: Boolean = false,
    val separateDisplays: Boolean = true,
    val cover: LauncherLayout = LauncherLayout(),
    val inner: LauncherLayout = LauncherLayout(),
    val appearance: LauncherAppearance = LauncherAppearance(),
    val drawer: LauncherDrawerOptions = LauncherDrawerOptions(),
    val workspaceGesture: LauncherGesture = LauncherGesture.NONE,
    val hideBlocked: Boolean = false,
    val widgets: List<LauncherWidget> = emptyList(),
    val launchCounts: Map<String, Int> = emptyMap(),
    val coverCleanupUndo: List<List<LauncherItem>>? = null,
    val innerCleanupUndo: List<List<LauncherItem>>? = null,
    val dockOptions: LauncherDockOptions = LauncherDockOptions(),
    val newAppPlacement: LauncherNewAppPlacement = LauncherNewAppPlacement.LIBRARY_ONLY,
    val coverCleanupCells: Map<Int, List<LauncherCell?>> = emptyMap(),
    val innerCleanupCells: Map<Int, List<LauncherCell?>> = emptyMap(),
    val homeOptions: LauncherHomeOptions = LauncherHomeOptions(),
) {
    fun removeUninstalledFolderMembers(packageName: String, profileSerial: Long?): NovaLauncherState {
        val removed = sequenceOf(cover, inner).flatMap { layout ->
            (layout.pages.asSequence().flatten() + layout.dock.asSequence())
                .filterIsInstance<LauncherItem.Folder>().flatMap { it.apps.asSequence() }
        }.filter { component ->
            val identity = LauncherAppIdentity.parse(component)
            identity != null && identity.profileSerial == profileSerial &&
                identity.flattenedComponent.substringBefore('/') == packageName
        }.toSet()
        return if (removed.isEmpty()) this else reconcileUserFolders(removed)
    }

    /** Canonicalize saved user folders without changing pages or smart folders. */
    fun reconcileUserFolders(removed: Set<String> = emptySet()): NovaLauncherState {
        fun reconcile(items: List<LauncherItem>): List<LauncherItem> = items.mapNotNull { item ->
            if (item !is LauncherItem.Folder) return@mapNotNull item
            val apps = item.apps.filterNot { it in removed }
            when (apps.size) {
                0 -> null
                1 -> LauncherItem.App(apps.single())
                else -> if (apps == item.apps) item else item.copy(apps = apps)
            }
        }
        fun reconcile(layout: LauncherLayout): LauncherLayout = layout.copy(dock = reconcile(layout.dock)).let { updated ->
            layout.pages.foldIndexed(updated) { page, next, items ->
                val cells = next.pageCells[page]
                val retained = items.mapIndexedNotNull { index, item ->
                    reconcile(listOf(item)).singleOrNull()?.let { it to cells?.getOrNull(index) }
                }
                next.withPageItems(page, retained.map { it.first }, retained.map { it.second })
            }
        }
        val coverUndo = coverCleanupUndo?.let { reconcile(LauncherLayout(pages = it, pageCells = coverCleanupCells)) }
        val innerUndo = innerCleanupUndo?.let { reconcile(LauncherLayout(pages = it, pageCells = innerCleanupCells)) }
        return copy(
            cover = reconcile(cover), inner = reconcile(inner),
            coverCleanupUndo = coverUndo?.pages,
            innerCleanupUndo = innerUndo?.pages,
            coverCleanupCells = coverUndo?.pageCells.orEmpty(),
            innerCleanupCells = innerUndo?.pageCells.orEmpty(),
        )
    }

    fun layout(wide: Boolean): LauncherLayout = if (wide && separateDisplays) inner else cover

    fun withLayout(wide: Boolean, layout: LauncherLayout): NovaLauncherState =
        if (wide && separateDisplays) copy(
            inner = layout, innerCleanupUndo = innerCleanupUndo.takeIf { inner.sameHomePages(layout) },
            innerCleanupCells = innerCleanupCells.takeIf { inner.sameHomePages(layout) }.orEmpty(),
        ) else copy(
            cover = layout, coverCleanupUndo = coverCleanupUndo.takeIf { cover.sameHomePages(layout) },
            coverCleanupCells = coverCleanupCells.takeIf { cover.sameHomePages(layout) }.orEmpty(),
        )

    fun setupInnerDisplay(setup: FoldLayoutSetup): NovaLauncherState? {
        if (homeOptions.layoutLocked || widgets.any { it.wide }) return null
        val layout = when (setup) {
            FoldLayoutSetup.COPY_COVER -> cover
            FoldLayoutSetup.BLANK -> LauncherLayout()
            FoldLayoutSetup.TABLET -> {
                val grid = appearance.gridFor(true)
                val capacity = (grid.columns(true) * grid.rows).coerceAtMost(MAX_LAUNCHER_PAGE_ITEMS)
                val pages = cover.pages.flatMap { it.chunked(capacity).ifEmpty { listOf(emptyList()) } }
                if (pages.size > MAX_LAUNCHER_PAGES) return null
                val start = cover.pages.take(cover.startPage).sumOf { page ->
                    ((page.size + capacity - 1) / capacity).coerceAtLeast(1)
                }
                cover.copy(pages = pages, pageCells = emptyMap(), startPage = start)
            }
        }
        val fitted = if (dockOptions.locked) layout.copy(dock = inner.dock) else layout
        return copy(separateDisplays = true, inner = fitted, innerCleanupUndo = null, innerCleanupCells = emptyMap())
    }

    fun withoutPage(wide: Boolean, page: Int): NovaLauncherState {
        val current = layout(wide)
        if (current.pages.size <= 1 || page !in current.pages.indices) return this
        val usesInner = wide && separateDisplays
        val next = withLayout(wide, current.withPageOrder(current.pages.indices.filter { it != page }))
        return next.copy(widgets = widgets.map { widget ->
            if (widget.wide != usesInner || widget.page < page) widget
            else widget.copy(page = (widget.page - 1).coerceAtLeast(0))
        })
    }

    fun movePage(wide: Boolean, from: Int, to: Int): NovaLauncherState {
        val current = layout(wide)
        val order = current.pages.indices.toList().movingLauncherItem(from, to)
        if (order == current.pages.indices.toList()) return this
        val inner = wide && separateDisplays
        return withLayout(wide, current.withPageOrder(order)).copy(widgets = widgets.map { widget ->
            if (widget.wide == inner) widget.copy(page = order.indexOf(widget.page)) else widget
        })
    }

    fun shortcutCleanupUndo(wide: Boolean): List<List<LauncherItem>>? =
        if (wide && separateDisplays) innerCleanupUndo else coverCleanupUndo

    fun cleanUpShortcuts(wide: Boolean, selected: Set<LauncherShortcutPosition>): NovaLauncherState {
        val current = layout(wide)
        val cleaned = current.pages.indices.fold(current) { layout, page ->
            val items = current.pages[page]
            val kept = items.indices.filter { index ->
                items[index] !is LauncherItem.App || LauncherShortcutPosition(page, index) !in selected
            }
            layout.withPageItems(page, kept.map(items::get), kept.map { current.pageCells[page]?.getOrNull(it) })
        }
        if (cleaned == current) return this
        val usesInner = wide && separateDisplays
        val lastWidgetPage = widgets.filter { it.wide == usesInner }.maxOfOrNull(LauncherWidget::page) ?: 0
        var pageCount = cleaned.pages.size
        while (pageCount > maxOf(lastWidgetPage, current.startPage) + 1 &&
            cleaned.pages[pageCount - 1].isEmpty() && current.pages[pageCount - 1].isNotEmpty()
        ) pageCount--
        val next = withLayout(wide, cleaned.withPageOrder((0 until pageCount).toList()))
        val before = shortcutCleanupUndo(wide) ?: current.pages
        return if (usesInner) next.copy(innerCleanupUndo = before,
            innerCleanupCells = if (innerCleanupUndo == null) current.pageCells else innerCleanupCells)
        else next.copy(coverCleanupUndo = before,
            coverCleanupCells = if (coverCleanupUndo == null) current.pageCells else coverCleanupCells)
    }

    fun undoShortcutCleanup(wide: Boolean): NovaLauncherState {
        val before = shortcutCleanupUndo(wide) ?: return this
        val cells = if (wide && separateDisplays) innerCleanupCells else coverCleanupCells
        return withLayout(wide, layout(wide).copy(pages = before, pageCells = cells))
    }

    fun withSuccessfulLaunch(component: String): NovaLauncherState {
        if (!LauncherAppIdentity.isValidKey(component)) return this
        val count = launchCounts[component] ?: 0
        val recent = launchCounts.entries.filter { it.key != component }.takeLast(MAX_LAUNCH_COUNTS - 1)
        return copy(launchCounts = recent.associate { it.key to it.value } + (component to (count + 1).coerceAtMost(MAX_LAUNCH_COUNT)))
    }

    fun withoutRedundantSmartFolderPages(): NovaLauncherState {
        fun duplicates(layout: LauncherLayout, wide: Boolean, hasUndo: Boolean): Set<Int> {
            // Legacy layouts do not track template provenance. Only collapse exact copies
            // after the canonical stock page, preserving customized pages and undo snapshots.
            if (hasUndo || layout.pages.getOrNull(1) != stockSmartFolders) return emptySet()
            val widgetPages = widgets.filter { it.wide == wide }.mapTo(mutableSetOf(), LauncherWidget::page)
            return layout.pages.indices.filterTo(mutableSetOf()) { index ->
                index > 1 && index !in widgetPages && layout.pages[index] == stockSmartFolders
            }
        }

        val removedCover = duplicates(cover, wide = false, hasUndo = coverCleanupUndo != null)
        val removedInner = duplicates(inner, wide = true, hasUndo = innerCleanupUndo != null)
        if (removedCover.isEmpty() && removedInner.isEmpty()) return this
        return copy(
            cover = cover.withPageOrder(cover.pages.indices.filterNot(removedCover::contains)),
            inner = inner.withPageOrder(inner.pages.indices.filterNot(removedInner::contains)),
            widgets = widgets.map { widget ->
                val removed = if (widget.wide) removedInner else removedCover
                widget.copy(page = widget.page - removed.count { it < widget.page })
            },
        )
    }

    fun withNewlyInstalledApps(components: Collection<String>): NovaLauncherState {
        if (!configured || homeOptions.layoutLocked || newAppPlacement != LauncherNewAppPlacement.HOME ||
            components.isEmpty()) return this
        val valid = components.filter(LauncherAppIdentity::isValidKey).distinct()
        var next = this
        for (wide in if (separateDisplays) listOf(false, true) else listOf(false)) {
            val layout = next.layout(wide)
            val grid = appearance.gridFor(wide)
            val capacity = grid.columns(wide) * grid.rows
            val placed = layout.withNewlyInstalledApps(valid, capacity)
            if (placed != layout) next = next.withLayout(wide, placed)
        }
        return next
    }
}

private fun LauncherLayout.withNewlyInstalledApps(components: List<String>, capacity: Int): LauncherLayout {
    val existing = buildSet {
        for (item in pages.flatten() + dock) when (item) {
            is LauncherItem.App -> add(item.component)
            is LauncherItem.Folder -> addAll(item.apps)
            else -> Unit
        }
    }
    val updated = pages.toMutableList()
    for (component in components) {
        if (component in existing) continue
        val index = updated.indexOfFirst { page ->
            page.size < capacity && (page.isEmpty() || page.any { it !is LauncherItem.SmartFolder })
        }
        val item = LauncherItem.App(component)
        if (index >= 0) updated[index] = updated[index] + item
        else if (updated.size < MAX_LAUNCHER_PAGES) updated.add(listOf(item))
        else break
    }
    return if (updated == pages) this else withProjectedPages(updated)
}

internal fun <T> List<T>.movingLauncherItem(from: Int, to: Int): List<T> =
    if (from == to || from !in indices || to !in indices) this
    else toMutableList().apply { add(to, removeAt(from)) }

// Legacy layouts held up to 12 × 48 shortcuts and 24 widgets. Fixed pages need
// headroom to preserve those shortcuts and bindings when migrating to 4 × 4.
internal const val MAX_LAUNCHER_PAGES = 64
internal const val MAX_LAUNCHER_PAGE_ITEMS = 48
internal const val MAX_LAUNCHER_DOCK_ITEMS = 8
internal const val MAX_LAUNCHER_FOLDER_ITEMS = 48
internal const val MAX_LAUNCHER_FAVOURITES = 128
internal const val MAX_LAUNCHER_WIDGETS = 24
internal const val MAX_LAUNCH_COUNTS = 256
internal const val MAX_LAUNCH_COUNT = 10_000

/** Plain Android component names, including widget providers. */
internal fun isLauncherComponent(value: String): Boolean =
    LauncherAppIdentity.forComponent(value, profileSerial = null) != null

internal fun launcherInitialState(
    mode: LauncherStartingLayout,
    template: LauncherTemplate,
    components: List<String>,
    selectedCopyComponents: List<String> = emptyList(),
): NovaLauncherState {
    val state = NovaLauncherState()
    if (mode == LauncherStartingLayout.START_FRESH) return state
    val apps = components.asSequence()
        .filter(LauncherAppIdentity::isValidKey).distinct().toList()
    if (mode == LauncherStartingLayout.COPY_CURRENT) {
        val available = apps.toSet()
        val items = selectedCopyComponents.asSequence().filter { it in available }.distinct()
            .take(LauncherGrid.STANDARD.columns(false) * LauncherGrid.STANDARD.rows)
            .map(LauncherItem::App).toList()
        return state.copy(
            cover = populatedLayout(items, LauncherGrid.STANDARD, wide = false),
            inner = populatedLayout(items, LauncherGrid.STANDARD, wide = true),
        )
    }

    val appearance = when (template) {
        LauncherTemplate.MINIMAL -> LauncherAppearance(grid = LauncherGrid.SPACIOUS)
        LauncherTemplate.CLASSIC -> LauncherAppearance()
        LauncherTemplate.PRODUCTIVITY -> LauncherAppearance(accent = LauncherAccent.TEAL, grid = LauncherGrid.COMPACT)
        LauncherTemplate.GAMING -> LauncherAppearance(wallpaper = LauncherWallpaper.MIDNIGHT, accent = LauncherAccent.LAVENDER)
    }
    val matching = when (template) {
        LauncherTemplate.MINIMAL -> emptyList()
        LauncherTemplate.CLASSIC -> apps.filter { it.matchesCategory("dialer", "phone", "messaging", "camera") }
        LauncherTemplate.PRODUCTIVITY -> apps.filter { it.matchesCategory("mail", "notes", "office", "calendar", "drive", "docs") }
        LauncherTemplate.GAMING -> apps.filter { it.matchesCategory("game", "steam", "xbox", "playstation") }
    }
    val dockApps = matching.take(3)
    val grouped = matching.drop(dockApps.size).take(MAX_LAUNCHER_FOLDER_ITEMS)
    val folderName = when (template) {
        LauncherTemplate.PRODUCTIVITY -> "Productivity"
        LauncherTemplate.GAMING -> "Games"
        else -> null
    }
    val homeApps = if (folderName != null && grouped.size >= 2) {
        listOf(LauncherItem.Folder(folderName, grouped))
    } else {
        emptyList()
    }
    return state.copy(
        cover = populatedLayout(homeApps, appearance.grid, wide = false, dockApps),
        inner = populatedLayout(homeApps, appearance.grid, wide = true, dockApps),
        appearance = appearance,
        drawer = LauncherDrawerOptions(
            orientation = if (template == LauncherTemplate.GAMING) LauncherDrawerOrientation.HORIZONTAL else LauncherDrawerOrientation.VERTICAL,
            search = if (template == LauncherTemplate.PRODUCTIVITY) LauncherSearchPlacement.BOTH else LauncherSearchPlacement.DRAWER,
        ),
    )
}

private fun String.matchesCategory(vararg parts: String): Boolean {
    val packageName = substringBefore('/')
    return parts.any { packageName.contains(it, ignoreCase = true) }
}

private fun populatedLayout(
    items: List<LauncherItem>,
    grid: LauncherGrid,
    wide: Boolean,
    dockApps: List<String> = emptyList(),
): LauncherLayout {
    val pages = items.chunked(grid.columns(wide) * grid.rows).take(MAX_LAUNCHER_PAGES)
    return LauncherLayout(
        pages = pages.ifEmpty { listOf(emptyList()) },
        dock = dockApps.map(LauncherItem::App) + LauncherItem.Workspace,
        favourites = dockApps.toSet(),
    )
}

