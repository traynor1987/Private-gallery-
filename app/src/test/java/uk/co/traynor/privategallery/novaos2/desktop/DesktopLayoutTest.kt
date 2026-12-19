package uk.co.traynor.privategallery.novaos2.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DesktopLayoutTest {
    @Test fun resizingAndReplacingOnePanePreservesDistinctPanes() {
        val initial = DesktopSettings().current
        assertEquals(DESKTOP_MIN_RATIO, initial.resize(11).splitPercent)
        assertEquals(DESKTOP_MAX_RATIO, initial.resize(89).splitPercent)
        val swapped = initial.choosePanel(true, DesktopPanel.PINNED)
        assertEquals(DesktopPanel.PINNED, swapped.left)
        assertEquals(DesktopPanel.NOVA_APPS, swapped.right)
        assertEquals(DesktopPanel.CALCULATOR, swapped.choosePanel(false, DesktopPanel.CALCULATOR).right)
    }

    @Test fun presetsPersistIndependentlyAndKeepPinnedOrder() {
        val one = "com.example.notes/.Main"
        val two = "com.example.dev/.Main"
        val initial = DesktopSettings()
        val edited = initial.update(initial.current.pin(one).pin(two).reorder(two, -1).resize(60))
        val gaming = edited.copy(preset = DesktopPreset.GAMING)
        assertEquals(emptyList<String>(), gaming.current.pins)
        val restored = DesktopSettings.decode(gaming.encode()).copy(preset = DesktopPreset.PRODUCTIVITY)
        assertEquals(listOf(two, one), restored.current.pins)
        assertEquals(60, restored.current.splitPercent)
    }

    @Test fun pinLimitsAndComponentIdentityRejectMalformedRecords() {
        val default = DesktopSettings().current
        val full = (1..DESKTOP_MAX_PINS).fold(default) { layout, value -> layout.pin("com.example$value/.Main") }
        assertEquals(full, full.pin("com.example.other/.Main"))
        assertEquals(full, full.pin(full.pins.first()).reorder(full.pins.first(), -1))
        assertThrows(IllegalArgumentException::class.java) { default.pin("com.example/.Main#4") }
        assertThrows(IllegalArgumentException::class.java) {
            DesktopLayout(DesktopPanel.FILES, DesktopPanel.FILES)
        }
    }

    @Test fun positionsPreserveGapsSwapIconsAndKeepCoverAndExpandedIndependent() {
        val first = "com.example/.First"
        val second = "com.example/.Second"
        val apps = listOf(first, second)
        val settings = DesktopSettings()
        val spaced = settings.current.moveShortcut(first, 11, settings.current.occupiedCells(apps, true), expanded = true)
        assertEquals(mapOf(11 to first, 1 to second), spaced.occupiedCells(apps, expanded = true))
        val swapped = spaced.moveShortcut(second, 11, spaced.occupiedCells(apps, true), expanded = true)
        val restored = DesktopSettings.decode(settings.update(swapped).encode()).current
        assertEquals(mapOf(1 to first, 11 to second), restored.occupiedCells(apps, expanded = true))
        assertEquals(mapOf(0 to first, 1 to second), restored.occupiedCells(apps, expanded = false))
        assertEquals(emptyList<String>(), restored.pins)
    }

    @Test fun oldWorkspacesLoadWithTheirPinnedOrderAndNoExplicitPositions() {
        val restored = DesktopSettings.decode(
            """{"version":1,"preset":"PRODUCTIVITY","layouts":{"PRODUCTIVITY":{"left":"NOVA_APPS","right":"PINNED","split":60,"pins":["com.example/.First"]}}}"""
        ).current
        assertEquals(listOf("com.example/.First"), restored.pins)
        assertEquals(60, restored.splitPercent)
        assertEquals(emptyMap<String, Int>(), restored.expandedCells)
        assertEquals(emptyMap<String, Int>(), restored.coverCells)
    }
}
