package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherWidgetBounds104Test {
    @Test fun compactPlaybackSizesIncludeOnlyDimensionsThatFitWithNativePadding() {
        val x = LauncherWidgetBounds.Axis(240, 120, 400, 3, true, 16)
        val y = LauncherWidgetBounds.Axis(48, 48, 150, 1, true, 16)
        fun spans(width: Float) = x.spans(width, 4, null).flatMap { columns ->
            y.spans(96f, 5, null).map { rows -> LauncherCellSpan(columns, rows) }
        }
        assertEquals(LauncherCellSpan(3, 1), spans(92.5f).first())
        assertTrue((2..4).all { LauncherCellSpan(it, 1) in spans(92.5f) })
        assertTrue(LauncherCellSpan(1, 2) in spans(184.5f))
        assertTrue(LauncherCellSpan(1, 2) !in spans(135f))
        assertEquals(136, x.hostSize(100))
        assertEquals(166, y.hostSize(192))
    }

    @Test fun fixedAxisAllowsShrinkingAnOversizedLegacyFootprintWithoutClippingTheProvider() {
        val fixed = LauncherWidgetBounds.Axis(48, 16, 300, 1, false, 16)
        assertEquals(listOf(1), fixed.spans(96f, 5, null))
        assertEquals(listOf(3, 1), fixed.spans(96f, 5, 3))
        assertEquals(listOf(1), fixed.spans(96f, 5, 1))
        assertTrue(fixed.spans(16f, 3, 1).isEmpty())
        assertEquals(64, fixed.hostSize(288))
        assertEquals(64, fixed.hostSize(30))
    }

    @Test fun legacyUndersizedAxisCannotSeedFreshUnsupportedCombinations() {
        val axis = LauncherWidgetBounds.Axis(240, 120, 250, 3, true, 16)
        assertEquals(listOf(3, 2), axis.spans(92.5f, 4, 1))
        assertTrue(axis.spans(30f, 4, 1).isEmpty())
        assertEquals(listOf(2, 3), axis.spans(92.5f, 4, 2))
    }

    @Test fun providerTargetFourByOneRetainsRealInitialViewportAfterFoldAndRevertsForSmallerSpan() {
        // Model a responsive 4 × 1 media provider with smaller min-resize dimensions.
        val x = LauncherWidgetBounds.Axis(320, 120, 680, 4, true, 16)
        val y = LauncherWidgetBounds.Axis(80, 48, 225, 1, true, 16)
        assertEquals(336, x.hostSize(260, 4))
        assertEquals(96, y.hostSize(72, 1))
        assertEquals(260, x.hostSize(260, 3))
        assertEquals(160, x.hostSize(160, 2))
        assertEquals(500, x.hostSize(500, 4))
        assertEquals(LauncherCellSpan(4, 1), LauncherCellSpan(x.spans(92.5f, 4, null).first(), y.spans(96f, 5, null).first()))
    }
}
