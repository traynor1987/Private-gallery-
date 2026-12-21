package uk.co.traynor.privategallery.launcher

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal val ChristmasFrost = Color(0xFFBAD8F8).copy(alpha = .29f)

private data class Snowflake(val x: Float, val y: Float, val radius: Float, val cycles: Int)

@Composable
internal fun LauncherChristmasWallpaper(appearance: LauncherAppearance, modifier: Modifier, animate: Boolean) {
    val sky = remember(appearance.christmasPalette) {
        when (appearance.christmasPalette) {
            LauncherChristmasPalette.OFF -> null
            LauncherChristmasPalette.MIDNIGHT_BLUE -> listOf(Color(0xFF091630), Color(0xFF304D75))
            LauncherChristmasPalette.WINTER_WHITE -> listOf(Color(0xFF263D55), Color(0xFF4F6A81))
            LauncherChristmasPalette.GOLD -> listOf(Color(0xFF332616), Color(0xFF77623F))
            LauncherChristmasPalette.CRIMSON -> listOf(Color(0xFF300D20), Color(0xFF784153))
        }
    }
    val snowfall = appearance.effectiveSnowfall()
    if (sky == null && snowfall == LauncherSnowfall.OFF) return
    val context = LocalContext.current
    val power = remember(context) { runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull() }
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val motionAllowed = appearance.studio.motion != LauncherMotion.REDUCED
    val requested = animate && resumed && motionAllowed && snowfall != LauncherSnowfall.OFF
    var environmentAllowed by remember(context, power, requested) { mutableStateOf(false) }
    if (requested) {
        DisposableEffect(context, power) {
            var listening = true
            var receiverReady = false
            var observerReady = false
            fun refresh() {
                if (!listening) return
                environmentAllowed = runCatching {
                    // Read the actual current setting as well as Android's animator gate;
                    // notification order between global observers is not guaranteed.
                    val scale = Settings.Global.getFloat(context.contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                    ChristmasSnowPolicy.animate(true, true, true, true,
                        power?.isInteractive == true, power?.isPowerSaveMode != false,
                        scale.isFinite() && scale > 0f && ValueAnimator.areAnimatorsEnabled(),
                        receiverReady && observerReady)
                }.getOrDefault(false)
            }
            val listener = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!listening) return
                    if (intent.action == Intent.ACTION_SCREEN_OFF) environmentAllowed = false else refresh()
                }
            }
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { refresh() }
            }
            receiverReady = runCatching {
                val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply {
                    addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
                }
                ContextCompat.registerReceiver(context, listener, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            }.isSuccess
            observerReady = runCatching {
                context.contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
            }.isSuccess
            refresh()
            onDispose {
                listening = false
                if (receiverReady) runCatching { context.unregisterReceiver(listener) }
                if (observerReady) runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }
    val flakes = remember(snowfall) {
        val random = Random(106)
        List(snowfall.flakes) {
            Snowflake(random.nextFloat(), random.nextFloat(), 1f + random.nextFloat() * 1.7f, random.nextInt(4, 13))
        }
    }
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(requested, environmentAllowed) {
        if (!requested || !environmentAllowed) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            delay(ChristmasSnowPolicy.FRAME_DELAY_MS.toLong())
            withFrameMillis { now ->
                phase = ChristmasSnowPolicy.advance(phase, if (now >= last) now - last else 0L)
                last = now
            }
        }
    }
    Box(modifier.testTag(if (sky == null) "launcher-wallpaper-snow-overlay" else "launcher-christmas-village")) {
        if (sky != null) {
            // Independent display-list layer: its draw scope never reads phase.
            // Static village paths/gradient need not be rerecorded for particle frames.
            Canvas(Modifier.matchParentSize().graphicsLayer()
                .testTag("launcher-christmas-village-static-layer")) {
                drawSnowyVillage(sky)
            }
        }
        if (flakes.isNotEmpty()) {
            Canvas(Modifier.matchParentSize()
                .testTag("launcher-wallpaper-snow-particle-layer")) {
                // Only particles observe phase; no village paths or gradient in this draw scope.
                val t = phase.toFloat() / ChristmasSnowPolicy.PHASE_MS
                flakes.forEach { flake ->
                    val drift = sin((t * 2.0 * PI + flake.x * 2.0 * PI)).toFloat() * .025f
                    val x = (flake.x + drift + 1f) % 1f
                    val y = (flake.y + t * flake.cycles) % 1f
                    drawCircle(Color.White.copy(alpha = .66f), flake.radius.dp.toPx(), Offset(size.width * x, size.height * y))
                }
            }
        }
    }
}

/** Original, decorative vector village. No bundled photo, network, or interactive surface. */
private fun DrawScope.drawSnowyVillage(sky: List<Color>) {
    if (size.width <= 0f || size.height <= 0f) return
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(sky))
    val moon = Offset(w * .77f, h * .19f)
    drawCircle(Color(0xFFDEEAF5).copy(alpha = .12f), size.minDimension * .084f, moon)
    drawCircle(Color(0xFFECF2F8).copy(alpha = .65f), size.minDimension * .047f, moon)
    drawOval(Color(0xFFBFD4E5).copy(alpha = .23f),
        topLeft = Offset(-w * .29f, h * .73f), size = Size(w * 1.12f, h * .40f))
    drawOval(Color(0xFFD4E4EF).copy(alpha = .28f),
        topLeft = Offset(w * .34f, h * .78f), size = Size(w * .91f, h * .33f))
    fun polygon(color: Color, vararg xy: Float) {
        drawPath(Path().apply {
            moveTo(xy[0] * w, xy[1] * h)
            var i = 2
            while (i < xy.size) { lineTo(xy[i] * w, xy[i + 1] * h); i += 2 }
            close()
        }, color)
    }
    // A row of small fir silhouettes and snow-capped, warmly lit village houses.
    val ground = .9f
    listOf(.07f, .30f, .57f, .89f, .97f).forEachIndexed { i, x ->
        val height = if (i % 2 == 0) .11f else .075f
        val width = if (i % 2 == 0) .044f else .031f
        polygon(Color(0xFF233D4A), x, ground - height, x - width, ground, x + width, ground)
        polygon(Color(0xFFDBE8EE).copy(alpha = .72f),
            x, ground - height, x - width * .65f, ground - height * .32f, x + width * .65f, ground - height * .32f)
    }
    listOf(.16f, .40f, .69f, .82f).forEachIndexed { i, x ->
        val width = if (i == 1) .116f else .097f
        val height = if (i == 1) .082f else .062f
        val top = ground - height
        val left = x - width / 2f
        drawRect(Color(0xFF43505D), Offset(w * left, h * top), Size(w * width, h * height))
        polygon(Color(0xFF283744), left - .013f, top, x, top - .042f, left + width + .013f, top)
        polygon(Color(0xFFE0EBEF), left - .012f, top - .006f, x, top - .043f, left + width + .012f, top - .006f)
        drawRect(Color(0xFF263642), Offset(w * (left + width * .41f), h * (ground - height * .40f)),
            Size(w * width * .18f, h * height * .40f))
        listOf(.18f, .68f).forEach { portion ->
            drawRect(Color(0xFFE9BC77).copy(alpha = .87f), Offset(w * (left + width * portion), h * (top + height * .28f)),
                Size(w * width * .15f, h * height * .22f))
        }
    }
    drawOval(Color(0xFFCADCE9).copy(alpha = .40f),
        topLeft = Offset(-w * .15f, h * .91f), size = Size(w * 1.3f, h * .23f))
}
