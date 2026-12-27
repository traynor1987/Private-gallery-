package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One device-local bubble position, measured in inset-safe travel fractions.
 * This state conveys no permission, identity, session grant or chat content. */
internal object CompanionPlacementStore {
    internal data class Position(val x: Float, val y: Float)
    private val preferences = CompanionPlacementPreferences()
    val changes = preferences.changes
    fun load(context: Context) = preferences.load(context)
    fun save(context: Context, x: Float, y: Float) = preferences.save(context,x,y)
}

/** Separate instance permits synthetic tests without mutating process-wide UI state. */
internal class CompanionPlacementPreferences {
    private val FILE = "nova-companion-position-v2"
    private val X = "x"
    private val Y = "y"
    private val default = CompanionPlacementStore.Position(1f, .85f)
    private val changed = MutableStateFlow<CompanionPlacementStore.Position?>(null)
    val changes = changed.asStateFlow()

    private fun normalise(x: Float, y: Float) = CompanionPlacementStore.Position(
        CompanionOverlayPosition.snapHorizontal(x),
        if (y.isFinite()) CompanionOverlayPosition.fraction(y) else default.y
    )

    private fun read(prefs: SharedPreferences, xKey: String, yKey: String): CompanionPlacementStore.Position? {
        if (!prefs.contains(xKey) || !prefs.contains(yKey)) return null
        return runCatching { normalise(prefs.getFloat(xKey, default.x), prefs.getFloat(yKey, default.y)) }.getOrNull()
    }

    @Synchronized fun load(context: Context): CompanionPlacementStore.Position {
        val shared = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        read(shared, X, Y)?.let { return it }
        // Existing Home is the primary placement authority on first migration.
        // Prefer an explicit Home placement; otherwise keep the former overlay's location.
        val home = context.getSharedPreferences("nova-companion-home-placement", Context.MODE_PRIVATE)
        val outside = context.getSharedPreferences("nova-companion-placement", Context.MODE_PRIVATE)
        return (read(home, X, Y) ?: read(outside, "horizontal", "vertical") ?: runCatching {
            if (outside.contains("right") || outside.contains("vertical")) normalise(
                if (outside.getBoolean("right", true)) 1f else 0f, outside.getFloat("vertical",.5f)
            ) else default
        }.getOrDefault(default)).also {
            // Geometry only; old preferences are preserved, never grant a new session.
            shared.edit().putFloat(X, it.x).putFloat(Y, it.y).apply()
        }
    }

    @Synchronized fun save(context: Context, x: Float, y: Float): CompanionPlacementStore.Position = normalise(x, y).also {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat(X, it.x).putFloat(Y, it.y).apply()
        changed.value = it
    }
}
