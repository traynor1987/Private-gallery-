package uk.co.traynor.privategallery.launcher

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import kotlin.math.ceil

/** Android supplies pixel dimensions for provider content. Host dimensions include framework
 * padding, which updateAppWidgetSize removes when it advertises the content size. */
internal class LauncherWidgetBounds(context: Context, info: AppWidgetProviderInfo) {
    private val padding = AppWidgetHostView.getDefaultPaddingForWidget(context, info.provider, null)
    val horizontal = Axis(info.minWidth, info.minResizeWidth, info.maxResizeWidth, info.targetCellWidth,
        info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0, padding.left + padding.right)
    val vertical = Axis(info.minHeight, info.minResizeHeight, info.maxResizeHeight, info.targetCellHeight,
        info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0, padding.top + padding.bottom)

    class Axis(
        private val initial: Int,
        minResize: Int,
        maxResize: Int,
        private val target: Int,
        private val resizable: Boolean,
        private val padding: Int,
    ) {
        // A fixed axis is not permission to stretch the provider across an oversized legacy
        // footprint. Centre its requested content plus native padding in that footprint.
        private val minimum = (if (resizable && minResize > 0) minResize else initial).coerceAtLeast(1)
        private val maximum = when {
            !resizable -> initial.takeIf { it > 0 }
            maxResize >= minimum -> maxResize
            else -> null
        }

        fun hostSize(available: Int, placedCells: Int = 0): Int =
            LauncherWidgetViewportPolicy.hostDimension(available, initial, minimum, maximum, target, placedCells, padding)

        fun spans(cellPixels: Float, count: Int, saved: Int?): List<Int> {
            fun cells(content: Int) = ceil((content + padding) / cellPixels).toInt().coerceAtLeast(1)
            val first = cells(minimum)
            // The last cell can be partly occupied when the provider's maximum falls between cells.
            val last = maximum?.takeIf { resizable }?.let { minOf(count, cells(it)) } ?: count
            if (last < first) return emptyList()
            val preferred = maxOf(cells(initial), target).coerceIn(first, last)
            if (!resizable) {
                if (saved == null) return listOf(preferred)
                // Keep the old placement until the owner resizes it. A smaller grid
                // rectangle can still host the same fixed-size RemoteViews.
                return listOf(saved, first).filter { it in first..last }.distinct()
            }
            return (listOf(saved?.takeIf { it in first..last } ?: preferred) + (first..last)).distinct()
        }
    }
}
