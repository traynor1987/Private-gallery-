package uk.co.traynor.privategallery.core.backup

import android.content.ComponentName
import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.launcher.LauncherLayoutCodec
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.launcher.NovaLauncherStore

internal object PortableLauncherWorkspace {
    const val MAX_BYTES = 1024 * 1024

    data class WidgetPlacement(val provider: String, val inner: Boolean, val page: Int, val dimensions: String?)
    class Decoded(val layout: ByteArray, val widgets: List<WidgetPlacement>) : AutoCloseable {
        override fun close() { layout.fill(0) }
    }

    fun encode(state: NovaLauncherState): ByteArray {
        val widgets = JSONArray()
        for (widget in state.widgets) {
            val spec = JSONObject().put("provider", widget.provider).put("inner", widget.wide).put("page", widget.page)
            widget.footprint?.let { rect ->
                spec.put("column", rect.column).put("row", rect.row)
                    .put("columns", rect.span.columns).put("rows", rect.span.rows)
            }
            widgets.put(spec)
        }
        return JSONObject().put("schema", 1).put("layout", JSONObject(LauncherLayoutCodec.encode(state, portable = true)))
            .put("widgets", widgets).toString().encodeToByteArray().also { check(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray): Decoded {
        require(bytes.size in 1..MAX_BYTES)
        val archive = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        PortablePreferenceSchema.keys(archive, setOf("schema", "layout", "widgets"))
        PortablePreferenceSchema.integer(archive, "schema", 1, 1)
        val portable = archive.getJSONObject("layout").toString().encodeToByteArray()
        try {
            val layout = NovaLauncherStore.decodePortableLayout(portable)
            val widgetList = archive.getJSONArray("widgets")
            require(widgetList.length() <= 128)
            val placements = List(widgetList.length()) { index ->
                val widget = widgetList.getJSONObject(index)
                val geometry = setOf("column", "row", "columns", "rows")
                PortablePreferenceSchema.keys(widget, setOf("provider", "inner", "page") + geometry)
                val provider = PortablePreferenceSchema.string(widget, "provider", 3, 400)
                require(ComponentName.unflattenFromString(provider) != null)
                val inner = widget.get("inner")
                require(inner is Boolean)
                val pages = if (inner) layout.inner.pages else layout.cover.pages
                val page = PortablePreferenceSchema.integer(widget, "page", 0, pages.lastIndex.toLong()).toInt()
                val dimensions = if (geometry.any(widget::has)) {
                    val col = PortablePreferenceSchema.integer(widget, "column", 0, 63) + 1
                    val row = PortablePreferenceSchema.integer(widget, "row", 0, 63) + 1
                    val cols = PortablePreferenceSchema.integer(widget, "columns", 1, 64)
                    val rows = PortablePreferenceSchema.integer(widget, "rows", 1, 64)
                    "${cols} × ${rows} cells, column $col, row $row"
                } else null
                WidgetPlacement(provider, inner, page, dimensions)
            }
            return Decoded(portable, placements)
        } catch (failed: Throwable) {
            portable.fill(0)
            throw failed
        }
    }
}
