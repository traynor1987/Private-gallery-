package uk.co.traynor.privategallery.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal const val LAUNCHER_LAYOUT_PREFS = "nova_android_home_v1"
internal const val LAUNCHER_STATE_KEY = "state"
internal const val MAX_LAUNCHER_BACKUP_BYTES = 768 * 1024

/** Owner-controlled Android Home settings, independent of NovaOS workspace stores and keys. */
internal class NovaLauncherStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(LAUNCHER_LAYOUT_PREFS, Context.MODE_PRIVATE)

    fun statusMode(): LauncherStatusMode = LauncherStatusMode.fromStored(
        prefs.getString("home_status_mode", null), prefs.getBoolean("show_notification_bar", true),
    )
    fun setStatusMode(mode: LauncherStatusMode): Boolean =
        prefs.edit().putString("home_status_mode", mode.name)
            .putBoolean("show_notification_bar", mode == LauncherStatusMode.ONE_UI).commit()

    fun showNotificationBar(): Boolean = statusMode() == LauncherStatusMode.ONE_UI

    fun setShowNotificationBar(show: Boolean): Boolean =
        setStatusMode(if (show) LauncherStatusMode.ONE_UI else LauncherStatusMode.HIDDEN)

    fun askForDefaultHome(): Boolean = prefs.getBoolean("ask_default_home", true)

    fun setAskForDefaultHome(ask: Boolean): Boolean = prefs.edit().putBoolean("ask_default_home", ask).commit()

    fun read(): NovaLauncherState = synchronized(lock) {
        val raw = prefs.getString(LAUNCHER_STATE_KEY, null) ?: return@synchronized NovaLauncherState()
        val decoded = runCatching { LauncherLayoutCodec.decode(raw, portable = false) }.getOrDefault(NovaLauncherState())
        val reconciled = decoded.reconcileUserFolders().let { it.fixedHomePages() ?: it }
        if (decoded != reconciled && save(reconciled)) reconciled else decoded
    }

    fun savedWidgetIds(): Set<Int>? = synchronized(lock) {
        val raw = prefs.getString(LAUNCHER_STATE_KEY, null) ?: return@synchronized emptySet()
        runCatching { LauncherLayoutCodec.decode(raw, portable = false).widgets.mapTo(mutableSetOf(), LauncherWidget::id) }
            .getOrNull()
    }

    fun save(state: NovaLauncherState): Boolean = synchronized(lock) {
        val fixed = state.reconcileUserFolders().fixedHomePages() ?: return@synchronized false
        val encoded = runCatching { LauncherLayoutCodec.encode(fixed, portable = false) }.getOrNull()
            ?: return@synchronized false
        val update = prefs.edit().putString(LAUNCHER_STATE_KEY, encoded)
        if (state.newAppPlacement == LauncherNewAppPlacement.HOME) {
            if (!prefs.contains(NEW_APPS_OBSERVED_AT)) {
                update.putLong(NEW_APPS_OBSERVED_AT, System.currentTimeMillis())
            }
        } else {
            update.remove(NEW_APPS_OBSERVED_AT)
        }
        update.commit()
    }

    /** Use install timestamps from the current profile or exact LauncherApps package-added events. */
    fun observeInstalledApps(
        installed: List<LauncherApp>,
        observedAt: Long,
        addedComponents: Set<String> = emptySet(),
    ): NovaLauncherState? = synchronized(lock) {
        val current = read()
        if (!current.configured || current.newAppPlacement != LauncherNewAppPlacement.HOME) {
            return@synchronized null
        }
        val previous = prefs.getLong(NEW_APPS_OBSERVED_AT, 0L)
        val newApps = installed.filter { app ->
            val time = app.firstInstallTime
            app.component in addedComponents ||
                (previous > 0 && time != null && time > previous && time <= observedAt)
        }.distinctBy { it.packageName to it.profileSerial }.map(LauncherApp::component)
        val updated = current.withNewlyInstalledApps(newApps).fixedHomePages() ?: return@synchronized null
        val update = prefs.edit().putLong(NEW_APPS_OBSERVED_AT, maxOf(previous, observedAt))
        if (current != updated) {
            val encoded = runCatching { LauncherLayoutCodec.encode(updated, portable = false) }.getOrNull()
                ?: return@synchronized null
            update.putString(LAUNCHER_STATE_KEY, encoded)
        }
        if (update.commit() && current != updated) updated else null
    }

    fun exportLayout(): ByteArray = LauncherLayoutCodec.encode(read(), portable = true).encodeToByteArray()

    fun restoreLayout(bytes: ByteArray, useRestoredWorkspace: Boolean = false): Boolean = synchronized(lock) {
        val decoded = runCatching { decodePortableLayout(bytes) }.getOrNull() ?: return@synchronized false

        val current = read()
        val widgets = current.widgets.map { widget ->
            val layout = if (widget.wide) decoded.inner else decoded.cover
            widget.copy(page = widget.page.coerceIn(layout.pages.indices))
        }
        save(decoded.copy(configured = current.configured || useRestoredWorkspace, widgets = widgets, launchCounts = current.launchCounts))
    }

    internal companion object {
        fun decodePortableLayout(bytes: ByteArray): NovaLauncherState {
            require(bytes.size in 1..MAX_LAUNCHER_BACKUP_BYTES)
            val text = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
            return LauncherLayoutCodec.decode(text.toString(), portable = true)
        }

        val lock = Any()
        private const val NEW_APPS_OBSERVED_AT = "new_apps_observed_at"
    }
}

internal object LauncherLayoutCodec {
    private const val SCHEMA = 1
    private const val TYPE = "nova-launcher-layout"
    private val layoutKeys = setOf("type", "schema", "separateDisplays", "cover", "inner", "appearance", "drawer", "gesture", "hideBlocked")
    private val optionalLayoutKeys = setOf("dockOptions", "newAppPlacement", "homeOptions")
    private val localKeys = setOf("configured", "widgets", "launchCounts")
    private val cleanupKeys = setOf("coverCleanupUndo", "innerCleanupUndo", "coverCleanupCells", "innerCleanupCells")

    fun encode(state: NovaLauncherState, portable: Boolean): String {
        val appearance = state.appearance
        val drawer = state.drawer
        val root = JSONObject()
            .put("type", TYPE)
            .put("schema", SCHEMA)
            .put("separateDisplays", state.separateDisplays)
            .put("cover", layout(state.cover))
            .put("inner", layout(state.inner))
            .put("appearance", appearanceJson(appearance, includeLocalAppearanceOptions = !portable))
            .put("drawer", JSONObject()
                .put("orientation", drawer.orientation.name)
                .put("search", drawer.search.name)
                .put("sort", drawer.sort.name)
                .put("folders", drawer.folders)
                .put("frequent", drawer.frequent)
                .put("shortcutSearch", drawer.shortcutSearch))
            .put("gesture", state.workspaceGesture.name)
            .put("hideBlocked", state.hideBlocked)
            .put("dockOptions", JSONObject()
                .put("locked", state.dockOptions.locked)
                .put("showInLibrary", state.dockOptions.showInLibrary)
                .put("labels", state.dockOptions.labels))
            .put("newAppPlacement", state.newAppPlacement.name)
        if (state.homeOptions != LauncherHomeOptions()) root.put("homeOptions", JSONObject()
            .put("layoutLocked", state.homeOptions.layoutLocked)
            .put("showHeading", state.homeOptions.showHeading)
            .apply { if (!state.homeOptions.showHeader) put("showHeader", false) }
            .put("showSanctuaryBanner", state.homeOptions.showSanctuaryBanner))

        if (!portable) {
            require(state.widgets.size <= MAX_LAUNCHER_WIDGETS && state.widgets.distinctBy(LauncherWidget::id).size == state.widgets.size)
            val widgets = JSONArray()
            for (widget in state.widgets) {
                val pageRange = if (widget.wide) state.inner.pages.indices else state.cover.pages.indices
                require(widget.id > 0 && isLauncherComponent(widget.provider) && widget.page in pageRange)
                widgets.put(JSONObject().put("id", widget.id).put("provider", widget.provider)
                    .put("wide", widget.wide).put("page", widget.page).apply {
                        widget.footprint?.let { rect ->
                            require(rect.span.columns <= MAX_HOME_CELL_COLUMNS && rect.span.rows <= MAX_HOME_WIDGET_ROWS)
                            put("footprint", encodeCell(rect.cell).put(rect.span.columns).put(rect.span.rows))
                        }
                    })
            }
            require(state.launchCounts.size <= MAX_LAUNCH_COUNTS)
            val counts = JSONObject()
            for ((component, count) in state.launchCounts) {
                require(LauncherAppIdentity.isValidKey(component) && count in 1..MAX_LAUNCH_COUNT)
                counts.put(component, count)
            }
            root.put("configured", state.configured).put("widgets", widgets).put("launchCounts", counts)
            state.coverCleanupUndo?.let { root.put("coverCleanupUndo", pages(it)) }
            state.innerCleanupUndo?.let { root.put("innerCleanupUndo", pages(it)) }
            if (state.coverCleanupCells.isNotEmpty()) {
                root.put("coverCleanupCells", encodePageCells(requireNotNull(state.coverCleanupUndo), state.coverCleanupCells))
            }
            if (state.innerCleanupCells.isNotEmpty()) {
                root.put("innerCleanupCells", encodePageCells(requireNotNull(state.innerCleanupUndo), state.innerCleanupCells))
            }
        }

        return root.toString().also { require(it.encodeToByteArray().size <= MAX_LAUNCHER_BACKUP_BYTES) }
    }

    fun decode(raw: String, portable: Boolean): NovaLauncherState {
        require(raw.length in 1..MAX_LAUNCHER_BACKUP_BYTES)
        val hasNegativeLocalFolderTileColor = checkDepth(raw, recoverLocalFolderTileColor = !portable)
        val reader = JSONTokener(raw)
        val root = reader.nextValue() as? JSONObject ?: error("Invalid launcher file")
        require(reader.nextClean() == '\u0000')
        val optionalLocalKeys = cleanupKeys.filter(root::has)
        val knownLayoutKeys = layoutKeys + optionalLayoutKeys.filter(root::has)
        root.requireKeys(if (portable) knownLayoutKeys else knownLayoutKeys + localKeys + optionalLocalKeys)
        require(root.string("type") == TYPE && root.number("schema") == SCHEMA)

        val appearance = root.getJSONObject("appearance")
        if (hasNegativeLocalFolderTileColor) {
            // Anchor the one permitted negative integer to the actual local appearance field.
            // No other object can borrow the optional RGB recovery exception.
            val negativeRgb = appearance.getJSONObject("studio").getJSONObject("folder").get("tileColor")
            require(negativeRgb is Int && negativeRgb < 0)
        }
        val drawer = root.getJSONObject("drawer")
        drawer.requireKeys(setOf("orientation", "search", "sort", "folders", "frequent", "shortcutSearch"))

        val cover = parseLayout(root.getJSONObject("cover"), portable)
        val inner = parseLayout(root.getJSONObject("inner"), portable)
        val widgets = if (portable) emptyList() else root.getJSONArray("widgets").read(0..MAX_LAUNCHER_WIDGETS) { entry ->
            val widget = entry as JSONObject
            val legacyKeys = setOf("id", "provider", "wide")
            widget.requireKeys(legacyKeys + setOf("page", "footprint").filter(widget::has))
            val wide = widget.boolean("wide")
            val pageRange = if (wide) inner.pages.indices else cover.pages.indices
            LauncherWidget(
                widget.number("id").also { require(it > 0) },
                widget.string("provider").also { require(isLauncherComponent(it)) },
                wide,
                (if (widget.has("page")) widget.number("page") else 0).also { require(it in pageRange) },
                if (widget.has("footprint")) runCatching { parseFootprint(widget.getJSONArray("footprint")) }.getOrNull()
                else null,
            )
        }.also { require(it.distinctBy(LauncherWidget::id).size == it.size) }

        val counts = if (portable) emptyMap() else root.getJSONObject("launchCounts").let { values ->
            require(values.length() <= MAX_LAUNCH_COUNTS)
            values.keys().asSequence().associateWith { key ->
                require(LauncherAppIdentity.isValidKey(key))
                values.number(key).also { require(it in 1..MAX_LAUNCH_COUNT) }
            }
        }

        val coverUndo = if (root.has("coverCleanupUndo")) parsePages(root.getJSONArray("coverCleanupUndo")) else null
        val innerUndo = if (root.has("innerCleanupUndo")) parsePages(root.getJSONArray("innerCleanupUndo")) else null
        val state = NovaLauncherState(
            configured = !portable && root.boolean("configured"),
            separateDisplays = root.boolean("separateDisplays"),
            cover = cover,
            inner = inner,
            appearance = readAppearance(appearance, recoverOptional = !portable),
            drawer = LauncherDrawerOptions(
                orientation = LauncherDrawerOrientation.valueOf(drawer.string("orientation")),
                search = LauncherSearchPlacement.valueOf(drawer.string("search")),
                sort = LauncherSort.valueOf(drawer.string("sort")),
                folders = drawer.boolean("folders"),
                frequent = drawer.boolean("frequent"),
                shortcutSearch = drawer.boolean("shortcutSearch"),
            ),
            workspaceGesture = LauncherGesture.valueOf(root.string("gesture")),
            hideBlocked = root.boolean("hideBlocked"),
            widgets = widgets,
            launchCounts = counts,
            coverCleanupUndo = coverUndo,
            innerCleanupUndo = innerUndo,
            coverCleanupCells = parseOptionalPageCells(root, "coverCleanupCells", coverUndo.orEmpty(), portable = false),
            innerCleanupCells = parseOptionalPageCells(root, "innerCleanupCells", innerUndo.orEmpty(), portable = false),
            dockOptions = if (root.has("dockOptions")) root.getJSONObject("dockOptions").let { dock ->
                dock.requireKeys(setOf("locked", "showInLibrary", "labels"))
                LauncherDockOptions(dock.boolean("locked"), dock.boolean("showInLibrary"), dock.boolean("labels"))
            } else LauncherDockOptions(),
            newAppPlacement = if (root.has("newAppPlacement")) {
                LauncherNewAppPlacement.valueOf(root.string("newAppPlacement"))
            } else LauncherNewAppPlacement.LIBRARY_ONLY,
            homeOptions = if (root.has("homeOptions")) root.getJSONObject("homeOptions").let { home ->
                home.requireKeys(setOf("layoutLocked", "showHeading", "showSanctuaryBanner") +
                    setOf("showHeader").filter(home::has))
                LauncherHomeOptions(home.boolean("layoutLocked"), home.boolean("showHeading"),
                    home.boolean("showSanctuaryBanner"), !home.has("showHeader") || home.boolean("showHeader"))
            } else LauncherHomeOptions(),
        )
        // Local Code 73 state predates the dock options. Preserve intentional duplicates in
        // portable imports and in layouts saved after this upgrade.
        return if (!portable && !root.has("dockOptions")) state.withoutRedundantSmartFolderPages() else state
    }

    // Portable layout/archive schema 1 still advertises the Build 106 reader. The
    // new local appearance options must not introduce unknown fields in that payload.
    internal fun appearanceJson(appearance: LauncherAppearance, includeLocalAppearanceOptions: Boolean = true): JSONObject = JSONObject()
        .put("wallpaper", appearance.wallpaper.name)
        .put("theme", appearance.theme.name)
        .put("accent", appearance.accent.name)
        .put("iconShape", appearance.iconShape.name)
        .put("iconSize", appearance.iconSize.name)
        .put("iconStyle", appearance.iconStyle.name)
        .put("labels", appearance.labels)
        .put("grid", appearance.grid.name)
        .put("dock", appearance.dock.name)
        .apply {
            if (appearance.christmasPalette != LauncherChristmasPalette.OFF) put("christmasPalette", appearance.christmasPalette.name)
            if (appearance.snowfall != LauncherSnowfall.OFF) put("snowfall", appearance.snowfall.name)
            if (includeLocalAppearanceOptions && appearance.snowOnOwnerWallpaper) put("snowOnOwnerWallpaper", true)
            val style = appearance.studio
            if (style != LauncherStudioStyle()) put("studio", JSONObject()
                .put("look", style.look.name)
                .put("typeface", style.typeface.name)
                .put("widgetFrame", style.widgetFrame.name)
                .put("motion", style.motion.name)
                .apply {
                    style.innerGrid?.let { put("innerGrid", it.name) }
                    style.customAccent?.let { put("customAccent", it) }
                    style.schedule?.let { put("schedule", JSONObject().put("light", it.lightHour).put("dark", it.darkHour)) }
                    style.folder?.let { folder -> put("folder", JSONObject()
                        .put("mode", folder.mode.name).put("labels", folder.labels).put("opaque", folder.opaque)
                        .apply {
                            folder.iconSize?.let { put("iconSize", it.name) }
                            if (includeLocalAppearanceOptions && folder.previewDensity != LauncherFolderPreviewDensity.TWO_BY_TWO)
                                put("previewDensity", folder.previewDensity.name)
                            if (includeLocalAppearanceOptions) {
                                if (folder.tileShape != LauncherFolderTileShape.MATCH_HOME) put("tileShape", folder.tileShape.name)
                                if (folder.tileFinish != LauncherFolderTileFinish.MATCH_THEME) put("tileFinish", folder.tileFinish.name)
                                folder.tileColor?.let { put("tileColor", it) }
                            }
                        }) }
                })
        }

    internal fun readAppearance(appearance: JSONObject, recoverOptional: Boolean = false): LauncherAppearance {
        val required = setOf("wallpaper", "theme", "accent", "iconShape", "iconSize", "labels", "grid", "dock")
        appearance.requireKeys(required + setOf("iconStyle", "studio", "christmasPalette", "snowfall", "snowOnOwnerWallpaper").filter(appearance::has))
        return LauncherAppearance(
            wallpaper = LauncherWallpaper.valueOf(appearance.string("wallpaper")),
            theme = LauncherTheme.valueOf(appearance.string("theme")),
            accent = LauncherAccent.valueOf(appearance.string("accent")),
            iconShape = LauncherIconShape.valueOf(appearance.string("iconShape")),
            iconSize = LauncherIconSize.valueOf(appearance.string("iconSize")),
            labels = appearance.boolean("labels"),
            grid = LauncherGrid.valueOf(appearance.string("grid")),
            dock = LauncherDock.valueOf(appearance.string("dock")),
            iconStyle = if (appearance.has("iconStyle")) LauncherIconStyle.valueOf(appearance.string("iconStyle"))
                else LauncherIconStyle.FULL_ICONS,
            studio = when {
                !appearance.has("studio") -> LauncherStudioStyle()
                recoverOptional -> runCatching { readStudioStyle(appearance.getJSONObject("studio"), recoverOptional = true) }
                    .getOrDefault(LauncherStudioStyle())
                else -> readStudioStyle(appearance.getJSONObject("studio"))
            },
            christmasPalette = readSeasonalValue(appearance, "christmasPalette", LauncherChristmasPalette.OFF, recoverOptional),
            snowfall = readSeasonalValue(appearance, "snowfall", LauncherSnowfall.OFF, recoverOptional),
            snowOnOwnerWallpaper = when {
                !appearance.has("snowOnOwnerWallpaper") -> false
                recoverOptional -> runCatching { appearance.boolean("snowOnOwnerWallpaper") }.getOrDefault(false)
                else -> appearance.boolean("snowOnOwnerWallpaper")
            },
        )
    }

    private inline fun <reified T : Enum<T>> readSeasonalValue(
        appearance: JSONObject, key: String, default: T, recoverOptional: Boolean,
    ): T {
        if (!appearance.has(key)) return default
        return if (recoverOptional) runCatching { enumValueOf<T>(appearance.string(key)) }.getOrDefault(default)
        else enumValueOf<T>(appearance.string(key))
    }

    private fun readStudioStyle(style: JSONObject, recoverOptional: Boolean = false): LauncherStudioStyle {
        val required = setOf("look", "typeface", "widgetFrame", "motion")
        style.requireKeys(required + setOf("innerGrid", "customAccent", "schedule", "folder").filter(style::has))
        return LauncherStudioStyle(
            look = LauncherLook.valueOf(style.string("look")),
            typeface = LauncherTypeface.valueOf(style.string("typeface")),
            widgetFrame = LauncherWidgetFrame.valueOf(style.string("widgetFrame")),
            motion = LauncherMotion.valueOf(style.string("motion")),
            innerGrid = if (style.has("innerGrid")) LauncherGrid.valueOf(style.string("innerGrid")) else null,
            customAccent = if (style.has("customAccent")) style.number("customAccent") else null,
            schedule = if (style.has("schedule")) style.getJSONObject("schedule").let {
                it.requireKeys(setOf("light", "dark"))
                LauncherColourSchedule(it.number("light"), it.number("dark"))
            } else null,
            folder = if (style.has("folder")) style.getJSONObject("folder").let {
                val keys = setOf("mode", "labels", "opaque")
                it.requireKeys(keys + setOf("iconSize", "previewDensity", "tileShape", "tileFinish", "tileColor").filter(it::has))
                LauncherFolderAppearance(
                    mode = LauncherFolderMode.valueOf(it.string("mode")),
                    iconSize = if (it.has("iconSize")) LauncherIconSize.valueOf(it.string("iconSize")) else null,
                    labels = it.boolean("labels"), opaque = it.boolean("opaque"),
                    previewDensity = readSeasonalValue(it, "previewDensity", LauncherFolderPreviewDensity.TWO_BY_TWO, recoverOptional),
                    tileShape = readSeasonalValue(it, "tileShape", LauncherFolderTileShape.MATCH_HOME, recoverOptional),
                    tileFinish = readSeasonalValue(it, "tileFinish", LauncherFolderTileFinish.MATCH_THEME, recoverOptional),
                    tileColor = when {
                        !it.has("tileColor") -> null
                        recoverOptional -> runCatching { it.number("tileColor").also { n -> require(n in 0..0xffffff) } }.getOrNull()
                        else -> it.number("tileColor").also { n -> require(n in 0..0xffffff) }
                    },
                )
            } else null,
        )
    }

    private fun layout(value: LauncherLayout): JSONObject {
        require(value.pages.size in 1..MAX_LAUNCHER_PAGES && value.dock.size <= MAX_LAUNCHER_DOCK_ITEMS)
        require(value.favourites.size <= MAX_LAUNCHER_FAVOURITES && value.favourites.all(LauncherAppIdentity::isValidKey))
        return JSONObject()
            .put("pages", pages(value.pages))
            .put("dock", JSONArray(value.dock.map(::item)))
            .put("favourites", JSONArray(value.favourites)).apply {
                if (value.pageCells.isNotEmpty()) put("cells", encodePageCells(value.pages, value.pageCells))
                require(value.startPage in value.pages.indices)
                if (value.startPage != 0) put("startPage", value.startPage)
            }
    }

    private fun pages(value: List<List<LauncherItem>>): JSONArray {
        require(value.size in 1..MAX_LAUNCHER_PAGES)
        val pages = JSONArray()
        for (page in value) {
            require(page.size <= MAX_LAUNCHER_PAGE_ITEMS)
            pages.put(JSONArray(page.map(::item)))
        }
        return pages
    }

    private fun item(value: LauncherItem): JSONObject = when (value) {
        is LauncherItem.App -> {
            require(LauncherAppIdentity.isValidKey(value.component))
            JSONObject().put("type", "app").put("component", value.component)
        }
        is LauncherItem.Folder -> {
            require(validFolderName(value.name) && validFolderApps(value.apps, minimum = 0))
            JSONObject().put("type", "folder").put("name", value.name).put("apps", JSONArray(value.apps))
        }
        is LauncherItem.SmartFolder -> {
            require(value.customName == null || validFolderName(value.customName))
            require(validFolderApps(value.included, minimum = 0))
            JSONObject().put("type", "smart-folder")
                .put("category", value.category.name)
                .put("included", JSONArray(value.included))
                .apply { value.customName?.let { put("name", it) } }
        }
        LauncherItem.Workspace -> JSONObject().put("type", "workspace")
    }

    private fun parseLayout(value: JSONObject, portable: Boolean): LauncherLayout {
        value.requireKeys(setOf("pages", "dock", "favourites") + setOf("cells", "startPage").filter(value::has))
        val pages = parsePages(value.getJSONArray("pages"))
        return LauncherLayout(
            pages = pages,
            dock = value.getJSONArray("dock").read(0..MAX_LAUNCHER_DOCK_ITEMS) { parseItem(it as JSONObject) },
            favourites = value.getJSONArray("favourites").read(0..MAX_LAUNCHER_FAVOURITES) {
                (it as String).also { component -> require(LauncherAppIdentity.isValidKey(component)) }
            }.toSet(),
            pageCells = parseOptionalPageCells(value, "cells", pages, portable),
            startPage = if (value.has("startPage")) optionalGeometry(portable, 0) {
                value.number("startPage").also { require(it in pages.indices) }
            } else 0,
        )
    }

    private fun encodeCell(cell: LauncherCell): JSONArray {
        require(cell.column in 0 until MAX_HOME_CELL_COLUMNS && cell.row in 0 until MAX_HOME_CELL_ROWS)
        return JSONArray().put(cell.column).put(cell.row)
    }

    private fun parseCell(value: JSONArray): LauncherCell = LauncherCell(value.get(0) as Int, value.get(1) as Int).also {
        require(it.column in 0 until MAX_HOME_CELL_COLUMNS && it.row in 0 until MAX_HOME_CELL_ROWS)
    }

    private fun parseFootprint(value: JSONArray): LauncherCellRect {
        require(value.length() == 4)
        val span = LauncherCellSpan(value.get(2) as Int, value.get(3) as Int)
        require(span.columns <= MAX_HOME_CELL_COLUMNS && span.rows <= MAX_HOME_WIDGET_ROWS)
        return parseCell(value).rect(span)
    }

    private fun encodePageCells(pages: List<List<LauncherItem>>, cells: Map<Int, List<LauncherCell?>>): JSONObject =
        JSONObject().apply {
            cells.forEach { (page, entries) ->
                require(page in pages.indices && entries.size == pages[page].size && entries.filterNotNull().distinct().size == entries.count { it != null })
                put(page.toString(), JSONArray().also { row ->
                    entries.forEach { row.put(if (it == null) JSONObject.NULL else encodeCell(it)) }
                })
            }
        }

    private fun parseOptionalPageCells(
        value: JSONObject, key: String, pages: List<List<LauncherItem>>, portable: Boolean,
    ): Map<Int, List<LauncherCell?>> {
        if (!value.has(key)) return emptyMap()
        return optionalGeometry(portable, emptyMap()) {
            val coordinates = value.getJSONObject(key)
            coordinates.keys().asSequence().associate { index ->
                val page = index.toInt()
                require(page in pages.indices && index == page.toString())
                val entries = coordinates.getJSONArray(index).read(pages[page].size..pages[page].size) { entry ->
                    if (entry == JSONObject.NULL) null else parseCell((entry as JSONArray).also { require(it.length() == 2) })
                }
                require(entries.filterNotNull().distinct().size == entries.count { it != null })
                page to entries
            }
        }
    }

    private inline fun <T> optionalGeometry(portable: Boolean, fallback: T, read: () -> T): T =
        if (portable) read() else runCatching(read).getOrDefault(fallback)

    private fun parsePages(pages: JSONArray): List<List<LauncherItem>> = pages.read(1..MAX_LAUNCHER_PAGES) { page ->
        (page as JSONArray).read(0..MAX_LAUNCHER_PAGE_ITEMS) { parseItem(it as JSONObject) }
    }

    private fun parseItem(value: JSONObject): LauncherItem = when (value.string("type")) {
        "app" -> {
            value.requireKeys(setOf("type", "component"))
            LauncherItem.App(value.string("component").also { require(LauncherAppIdentity.isValidKey(it)) })
        }
        "folder" -> {
            value.requireKeys(setOf("type", "name", "apps"))
            val name = value.string("name")
            val apps = value.getJSONArray("apps").read(0..MAX_LAUNCHER_FOLDER_ITEMS) { it as String }
            require(validFolderName(name) && validFolderApps(apps, minimum = 0))
            LauncherItem.Folder(name, apps)
        }
        "smart-folder" -> {
            val keys = setOf("type", "category", "included")
            val hasName = value.has("name")
            value.requireKeys(if (hasName) keys + "name" else keys)
            val name = if (hasName) value.string("name").also { require(validFolderName(it)) } else null
            val included = value.getJSONArray("included").read(0..MAX_LAUNCHER_FOLDER_ITEMS) { it as String }
            require(validFolderApps(included, minimum = 0))
            LauncherItem.SmartFolder(LauncherCategory.valueOf(value.string("category")), name, included)
        }
        "workspace" -> {
            value.requireKeys(setOf("type"))
            LauncherItem.Workspace
        }
        else -> error("Invalid launcher item")
    }

    private fun validFolderName(name: String): Boolean =
        name.length <= 64 && name.isNotBlank() && name.none(Char::isISOControl)

    private fun validFolderApps(apps: List<String>, minimum: Int): Boolean =
        apps.size in minimum..MAX_LAUNCHER_FOLDER_ITEMS &&
            apps.distinct().size == apps.size && apps.all(LauncherAppIdentity::isValidKey)

    private inline fun <T> JSONArray.read(lengths: IntRange, convert: (Any) -> T): List<T> {
        require(length() in lengths)
        return List(length()) { convert(get(it)) }
    }

    private fun JSONObject.requireKeys(expected: Set<String>) {
        require(keys().asSequence().toSet() == expected)
    }

    private fun JSONObject.string(key: String): String = get(key) as String
    private fun JSONObject.boolean(key: String): Boolean = get(key) as Boolean
    private fun JSONObject.number(key: String): Int = get(key) as Int

    /** Bound nesting before asking the platform JSON reader to descend into an imported document. */
    internal fun checkDepth(raw: String, recoverLocalFolderTileColor: Boolean = false): Boolean {
        var inString = false
        var escaped = false
        var depth = 0
        var negativeLocalFolderTileColor = false
        for ((index, character) in raw.withIndex()) {
            if (inString) {
                require(character >= ' ')
                if (escaped) escaped = false
                else if (character == '\\') escaped = true
                else if (character == '"') inString = false
            } else when (character) {
                '"' -> inString = true
                '{', '[' -> require(++depth <= 8)
                '}', ']' -> require(--depth >= 0)
                '-' -> {
                    require(recoverLocalFolderTileColor && !negativeLocalFolderTileColor && depth == 4 &&
                        isNegativeLocalFolderTileColor(raw, index))
                    negativeLocalFolderTileColor = true
                }
                else -> require(character in " \t\r\n:,0123456789truefalsn")
            }
        }
        require(!inString && depth == 0)
        return negativeLocalFolderTileColor
    }

    /** Local recovery may drop a malformed, negative optional folder RGB without losing other settings.
     * Permit only an actual negative decimal integer for the literal tileColor field at folder depth.
     * Structural values and portable layout/theme parsing retain the original lexical guard. */
    private fun isNegativeLocalFolderTileColor(raw: String, sign: Int): Boolean {
        val whitespace = " \t\r\n"
        var colon = sign - 1
        while (colon >= 0 && raw[colon] in whitespace) colon--
        if (colon < 0 || raw[colon] != ':') return false
        var keyEnd = colon - 1
        while (keyEnd >= 0 && raw[keyEnd] in whitespace) keyEnd--
        val key = "\"tileColor\""
        val keyStart = keyEnd - key.length + 1
        if (keyStart < 0 || raw.substring(keyStart, keyEnd + 1) != key) return false
        var beforeKey = keyStart - 1
        while (beforeKey >= 0 && raw[beforeKey] in whitespace) beforeKey--
        if (beforeKey < 0 || raw[beforeKey] !in "{,") return false
        var end = sign + 1
        if (end >= raw.length || raw[end] !in '1'..'9') return false
        while (end < raw.length && raw[end] in '0'..'9') end++
        while (end < raw.length && raw[end] in whitespace) end++
        return end < raw.length && raw[end] in ",}"
    }
}
