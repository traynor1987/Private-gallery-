package uk.co.traynor.privategallery.launcher

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.random.Random

internal val ChristmasFrost = Color(0xFFBAD8F8).copy(alpha = .29f)

private data class Snowflake(val x: Float, val y: Float, val radius: Float, val speed: Float)

@Composable
internal fun LauncherChristmasWallpaper(appearance: LauncherAppearance, modifier: Modifier, animate: Boolean) {
    val sky = when (appearance.christmasPalette) {
        LauncherChristmasPalette.OFF -> return
        LauncherChristmasPalette.MIDNIGHT_BLUE -> listOf(Color(0xFF091630), Color(0xFF304D75))
        LauncherChristmasPalette.WINTER_WHITE -> listOf(Color(0xFF263D55), Color(0xFF8397AC))
        LauncherChristmasPalette.GOLD -> listOf(Color(0xFF332616), Color(0xFF77623F))
        LauncherChristmasPalette.CRIMSON -> listOf(Color(0xFF300D20), Color(0xFF784153))
    }
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var powerSave by remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val canAnimate = animate && appearance.snowfall != LauncherSnowfall.OFF &&
        appearance.studio.motion != LauncherMotion.REDUCED
    if (canAnimate) {
        DisposableEffect(context, power) {
            val listener = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    powerSave = power?.isPowerSaveMode == true
                }
            }
            ContextCompat.registerReceiver(context, listener, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            powerSave = power?.isPowerSaveMode == true
            onDispose { context.unregisterReceiver(listener) }
        }
    }
    val flakes = remember(appearance.snowfall) {
        val random = Random(106)
        List(appearance.snowfall.flakes) {
            Snowflake(random.nextFloat(), random.nextFloat(), 1f + random.nextFloat() * 1.7f, .035f + random.nextFloat() * .07f)
        }
    }
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(canAnimate, resumed, powerSave) {
        if (!canAnimate || !resumed || powerSave || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        val previous = elapsed
        val start = withFrameMillis { it }
        while (true) withFrameMillis { elapsed = previous + (it - start) / 1_000f }
    }
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(sky))
        drawOval(Color(0xFFE1EFFC).copy(alpha = .21f),
            topLeft = Offset(-size.width * .24f, size.height * .83f), size = Size(size.width * 1.08f, size.height * .42f))
        drawOval(Color(0xFFE9F4FF).copy(alpha = .17f),
            topLeft = Offset(size.width * .34f, size.height * .87f), size = Size(size.width * .88f, size.height * .28f))
        val seconds = elapsed
        flakes.forEach { flake ->
            val x = (flake.x + seconds * flake.speed * .17f) % 1f
            val y = (flake.y + seconds * flake.speed) % 1f
            drawCircle(Color.White.copy(alpha = .66f), flake.radius.dp.toPx(), Offset(size.width * x, size.height * y))
        }
    }
}
