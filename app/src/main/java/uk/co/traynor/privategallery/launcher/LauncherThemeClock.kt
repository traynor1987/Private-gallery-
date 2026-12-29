package uk.co.traynor.privategallery.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LauncherThemeClock(
    appearance: LauncherAppearance,
    compact: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val timeFormat = DateFormat.getTimeFormat(context)
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("EEEE, d MMMM", locale) }
    val now by produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val next = System.currentTimeMillis()
                value = next
                delay(60_000 - next % 60_000)
            }
        }
    }
    val time = timeFormat.format(Date(now))
    val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(dateFormat)
    val look = appearance.studio.look
    val frame = modifier.fillMaxWidth().testTag("launcher-theme-clock-${look.name.lowercase(Locale.ROOT)}")
    val timeStyle = if (compact) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium
    val dateStyle = MaterialTheme.typography.bodyMedium

    if (LocalIntegratedHomeStatus.current) {
        NovaIntegratedClock(time, date, compact, singleLine, frame)
        return
    }

    if (singleLine) {
        val rounded = look == LauncherLook.ROUNDED
        Surface(frame, shape = RoundedCornerShape(16.dp),
            color = if (rounded) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFF101B2D),
            contentColor = if (rounded) MaterialTheme.colorScheme.onSurface else Color.White) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(time, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(date, style = dateStyle)
            }
        }
        return
    }

    when (look) {
        LauncherLook.NOVA -> Column(
            frame.clip(RoundedCornerShape(16.dp))
                .background(launcherAccent(appearance))
                .padding(start = 4.dp)
                .background(Color(0xFF101B2D))
                .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 12.dp),
        ) {
            Text(time, color = Color.White, style = timeStyle, fontWeight = FontWeight.SemiBold)
            Text(date, color = Color(0xFFD2DEEF), style = dateStyle)
        }
        LauncherLook.ROUNDED -> Surface(
            frame,
            shape = RoundedCornerShape(if (compact) 23.dp else 32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = if (compact) 8.dp else 14.dp)) {
                Text(time, style = timeStyle, fontWeight = FontWeight.Bold)
                Text(date, color = MaterialTheme.colorScheme.onSurfaceVariant, style = dateStyle)
            }
        }
        LauncherLook.FLOATING -> Column(
            frame.padding(vertical = if (compact) 4.dp else 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(date, color = Color.White, textAlign = TextAlign.Center, style = dateStyle)
            Text(time, color = Color.White, textAlign = TextAlign.Center, style = timeStyle, fontWeight = FontWeight.Light)
        }
    }
}

@Composable
private fun NovaIntegratedClock(time: String, date: String, compact: Boolean, singleLine: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val status by produceState(LauncherStatusSnapshot(), lifecycle, context) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    value = withContext(Dispatchers.IO) { readLauncherStatus(context) }
                    delay(10_000)
                }
            } finally {
                value = LauncherStatusSnapshot()
            }
        }
    }
    val shape = RoundedCornerShape(20.dp)
    val foreground = Color.White
    val secondary = Color(0xFFD2DEEF)
    BoxWithConstraints(modifier.clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xCC162F47), Color(0xE0101B2D), Color(0xB9143C50))))
        .border(1.dp, Color(0x885AA7CC), shape)
        .padding(horizontal = 12.dp, vertical = if (singleLine) 4.dp else 8.dp)
        .testTag("nova-clock-status")) {
        val timeBlock: @Composable () -> Unit = {
            Text(time, color = foreground,
                style = if (singleLine) MaterialTheme.typography.titleLarge else if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold)
            Text(date, color = secondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val mobile = if (status.simLevels.isNotEmpty()) {
            status.simLevels.joinToString(" · ") { (slot, level) -> "SIM $slot " + (level?.let { "$it/4" } ?: "—") }
        } else status.defaultMobileLevel?.let { "Mobile $it/4" } ?: "Mobile —"
        val wifi = when (status.wifiConnected) {
            true -> status.wifiLevel?.let { "Wi-Fi $it/4" } ?: "Wi-Fi"
            false -> "No Wi-Fi"
            null -> "Wi-Fi —"
        }
        val indicators: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (status.charging == true) {
                        Icon(Icons.Default.BatteryChargingFull, "Charging", tint = foreground, modifier = Modifier.width(18.dp).height(18.dp))
                    } else NovaBatteryGauge(status.battery, foreground)
                    Text(status.battery?.let { "$it%" } ?: "—", color = foreground, style = MaterialTheme.typography.labelMedium)
                    status.wifiLevel?.let { NovaSignalBars(it, secondary) }
                    Text(wifi, color = secondary, style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (status.simLevels.isEmpty()) status.defaultMobileLevel?.let { NovaSignalBars(it, secondary) }
                    Text(mobile, color = secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    if (status.dnd == true) {
                        Icon(Icons.Default.DoNotDisturbOn, "Do Not Disturb on", tint = foreground, modifier = Modifier.width(16.dp).height(16.dp))
                    } else if (status.dnd == null) {
                        Text("DND —", color = secondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (maxWidth >= 330.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { timeBlock() }
                Column(Modifier.weight(1f)) { indicators() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { timeBlock(); indicators() }
        }
    }
}

@Composable
private fun NovaSignalBars(level: Int, tint: Color) {
    Canvas(Modifier.width(15.dp).height(14.dp)) {
        val gap = size.width * 0.10f
        val barWidth = (size.width - gap * 3) / 4
        repeat(4) { index ->
            val height = size.height * (index + 1) / 4f
            drawRect(tint.copy(alpha = if (index < level) 1f else 0.22f),
                topLeft = Offset(index * (barWidth + gap), size.height - height),
                size = Size(barWidth, height))
        }
    }
}

@Composable
private fun NovaBatteryGauge(percent: Int?, tint: Color) {
    Canvas(Modifier.width(20.dp).height(12.dp)) {
        val line = size.height * 0.10f
        val bodyWidth = size.width * 0.85f
        drawRoundRect(tint, topLeft = Offset(line / 2, line / 2),
            size = Size(bodyWidth - line, size.height - line),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(line * 2),
            style = androidx.compose.ui.graphics.drawscope.Stroke(line))
        drawRect(tint, topLeft = Offset(bodyWidth + line, size.height * 0.34f),
            size = Size(size.width - bodyWidth - line, size.height * 0.32f))
        if (percent != null && percent > 0) drawRoundRect(tint,
            topLeft = Offset(line * 1.5f, line * 1.5f),
            size = Size((bodyWidth - line * 3) * percent / 100f, size.height - line * 3),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(line))
    }
}
