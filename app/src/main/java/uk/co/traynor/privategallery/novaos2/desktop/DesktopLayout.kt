package uk.co.traynor.privategallery.novaos2.desktop

import org.json.JSONArray
import org.json.JSONObject

internal const val DESKTOP_MIN_RATIO = 30
internal const val DESKTOP_MAX_RATIO = 70
internal const val DESKTOP_MAX_PINS = 8
internal const val DESKTOP_MAX_COMPONENT_LENGTH = 256
internal const val DESKTOP_MAX_CELLS = 60

internal fun canPlaceDesktopShortcut(component: String): Boolean =
    component.length in 3..DESKTOP_MAX_COMPONENT_LENGTH && '/' in component && '#' !in component

internal enum class DesktopPanel(val label: String) {
    NOVA_APPS("Nova apps"), PINNED("Pinned apps"), FILES("Files"), CALCULATOR("Calculator"),
}

internal enum class DesktopPreset(val label: String, val left: DesktopPanel, val right: DesktopPanel) {
    PRODUCTIVITY("Productivity", DesktopPanel.NOVA_APPS, DesktopPanel.PINNED),
    DEVELOPMENT("Development", DesktopPanel.FILES, DesktopPanel.CALCULATOR),
    GAMING("Gaming", DesktopPanel.PINNED, DesktopPanel.NOVA_APPS),
}

internal data class DesktopLayout(
    val left: DesktopPanel,
    val right: DesktopPanel,
    val splitPercent: Int = 50,
    val pins: List<String> = emptyList(),
    val coverCells: Map<String, Int> = emptyMap(),
    val expandedCells: Map<String, Int> = emptyMap(),
) {
    init {
        require(left != right && splitPercent in DESKTOP_MIN_RATIO..DESKTOP_MAX_RATIO)
        require(pins.size <= DESKTOP_MAX_PINS && pins.distinct().size == pins.size)
        require(pins.all(::canPlaceDesktopShortcut))
        for (cells in listOf(coverCells, expandedCells)) {
            require(cells.size <= DESKTOP_MAX_CELLS && cells.keys.all(::canPlaceDesktopShortcut))
            require(cells.values.toSet().size == cells.size && cells.values.all { it in 0 until DESKTOP_MAX_CELLS })
        }
    }

    fun choosePanel(leftPane: Boolean, panel: DesktopPanel): DesktopLayout = when {
        leftPane && panel == right || !leftPane && panel == left -> copy(left = right, right = left)
        leftPane -> copy(left = panel)
        else -> copy(right = panel)
    }

    fun resize(percent: Int) = copy(splitPercent = percent.coerceIn(DESKTOP_MIN_RATIO, DESKTOP_MAX_RATIO))

    fun pin(component: String): DesktopLayout =
        if (component in pins || pins.size == DESKTOP_MAX_PINS) this else copy(pins = pins + component)

    fun reorder(component: String, offset: Int): DesktopLayout {
        val index = pins.indexOf(component)
        if (index < 0 || index + offset !in pins.indices) return this
        val ordered = pins.toMutableList().apply { add(index + offset, removeAt(index)) }
        return copy(pins = ordered)
    }

    fun occupiedCells(components: List<String>, expanded: Boolean): Map<Int, String> {
        val saved = cells(expanded)
        val occupied = mutableMapOf<Int, String>()
        components.forEach { component -> saved[component]?.let { occupied[it] = component } }
        var next = 0
        components.filterNot(saved::containsKey).forEach { component ->
            while (next in occupied) next++
            require(next < DESKTOP_MAX_CELLS)
            occupied[next++] = component
        }
        return occupied
    }

    fun moveShortcut(component: String, to: Int, occupied: Map<Int, String>, expanded: Boolean): DesktopLayout {
        val from = occupied.entries.firstOrNull { it.value == component }?.key ?: return this
        val displaced = occupied[to]
        if (from == to || to !in 0 until DESKTOP_MAX_CELLS ||
            !canPlaceDesktopShortcut(component) || (displaced != null && !canPlaceDesktopShortcut(displaced))) return this
        val visibleCells = occupied.filterValues(::canPlaceDesktopShortcut).entries.associate { (cell, app) -> app to cell }
        val positions = cells(expanded).filterNot { (app, cell) ->
            app in visibleCells || cell in occupied || cell == to
        }.toMutableMap().apply { putAll(visibleCells) }
        positions[component] = to
        if (displaced != null) positions[displaced] = from
        return if (expanded) copy(expandedCells = positions) else copy(coverCells = positions)
    }

    private fun cells(expanded: Boolean) = if (expanded) expandedCells else coverCells
}

internal data class DesktopSettings(
    val preset: DesktopPreset = DesktopPreset.PRODUCTIVITY,
    val layouts: Map<DesktopPreset, DesktopLayout> = emptyMap(),
) {
    val current: DesktopLayout get() = layouts[preset] ?: DesktopLayout(preset.left, preset.right)

    fun update(layout: DesktopLayout): DesktopSettings = copy(layouts = layouts + (preset to layout))

    fun encode(): String = JSONObject().put("version", 2).put("preset", preset.name)
        .put("layouts", JSONObject().apply {
            layouts.forEach { (key, layout) ->
                put(key.name, JSONObject().put("left", layout.left.name).put("right", layout.right.name)
                    .put("split", layout.splitPercent).put("pins", JSONArray(layout.pins))
                    .put("coverCells", JSONObject(layout.coverCells)).put("expandedCells", JSONObject(layout.expandedCells)))
            }
        }).toString()

    companion object {
        fun decode(text: String?): DesktopSettings {
            if (text == null) return DesktopSettings()
            val json = JSONObject(text)
            require(json.getInt("version") in 1..2)
            val all = json.getJSONObject("layouts")
            return DesktopSettings(DesktopPreset.valueOf(json.getString("preset")),
                DesktopPreset.entries.mapNotNull { preset ->
                    val saved = all.optJSONObject(preset.name) ?: return@mapNotNull null
                    val pins = saved.getJSONArray("pins")
                    require(pins.length() <= DESKTOP_MAX_PINS)
                    preset to DesktopLayout(
                        DesktopPanel.valueOf(saved.getString("left")), DesktopPanel.valueOf(saved.getString("right")),
                        saved.getInt("split"), List(pins.length()) { pins.getString(it) },
                        readCells(saved.optJSONObject("coverCells")), readCells(saved.optJSONObject("expandedCells")),
                    )
                }.toMap())
        }

        private fun readCells(json: JSONObject?): Map<String, Int> {
            if (json == null) return emptyMap()
            require(json.length() <= DESKTOP_MAX_CELLS)
            return json.keys().asSequence().associateWith(json::getInt)
        }
    }
}
