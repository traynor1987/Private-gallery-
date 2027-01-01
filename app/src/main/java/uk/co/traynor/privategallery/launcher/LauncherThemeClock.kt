package uk.co.traynor.privategallery.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.HelpOutline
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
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
import kotlinx.coroutines.flow.collect


@Composable
internal fun LauncherThemeClock(
    appearance: LauncherAppearance,
    compact: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    statusActive: Boolean = true,
    innerStatus: Boolean = false,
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
        val status by produceState(LauncherStatusSnapshot(), lifecycle, context, statusActive) {
            if (statusActive) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    observeLauncherStatus(context).collect { value = it }
                } finally { value = LauncherStatusSnapshot() }
            }
        }
        NovaIntegratedClock(time, date, compact, singleLine, frame, status, innerStatus)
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

private val statusWhite = Color.White
private val statusMuted = Color(0xFFD2DEEF)
private val statusTeal = Color(0xFF75E6DB)

/** A single renderer for the existing integrated clock. The injected snapshot also allows
 * deterministic viewport tests without presenting synthetic readings as device state. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovaIntegratedClock(
    time: String, date: String, compact: Boolean, singleLine: Boolean, modifier: Modifier,
    status: LauncherStatusSnapshot, inner: Boolean,
) {
    val shape = RoundedCornerShape(20.dp)
    BoxWithConstraints(modifier.clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF162F47), Color(0xFF101B2D), Color(0xFF143C50))))
        .border(1.dp, Color(0x885AA7CC), shape)
        .padding(horizontal = 12.dp, vertical = if (singleLine) 4.dp else 8.dp)
        .testTag("nova-clock-status")) {
        val fontScale = LocalDensity.current.fontScale
        val sideBySide = if (inner) maxWidth >= 580.dp && fontScale <= 1.15f
            else maxWidth >= 336.dp && fontScale <= 1.1f && !singleLine
        val timeBlock: @Composable () -> Unit = {
            Text(time, color = statusWhite,
                style = if (singleLine) MaterialTheme.typography.titleLarge else if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold)
            Text(date, color = statusMuted, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val indicators: @Composable () -> Unit = {
            if (inner) {
                // Single row on spacious inner display; wraps only for constrained landscape/font scaling.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth().testTag("nova-status-inner")) {
                    NovaBatteryIndicator(status)
                    NovaWifiIndicator(status)
                    NovaMobileIndicators(status)
                    NovaDndIndicator(status.dnd)
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.testTag("nova-status-cover")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NovaBatteryIndicator(status)
                    NovaWifiIndicator(status)
                    NovaDndIndicator(status.dnd)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    NovaMobileIndicators(status)
                }
            }
        }
        if (sideBySide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(if (inner) 1f else 1.05f)) { timeBlock() }
            Column(Modifier.weight(if (inner) 2f else 1f)) { indicators() }
        } else Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            timeBlock()
            indicators()
        }
    }
}

@Composable
private fun NovaBatteryIndicator(status: LauncherStatusSnapshot) {
    val percent = status.battery?.takeIf { it in 0..100 }
    val charge = when (status.charging) { true -> "Charging"; false -> "Not charging"; null -> "Charge state unavailable" }
    val description = (percent?.let { "Battery $it percent" } ?: "Battery unavailable") + ", " + charge
    val tint = if (percent != null && percent <= 15 && status.charging != true) Color(0xFFFFB69D) else statusTeal
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.testTag("nova-status-battery").clearAndSetSemantics { contentDescription = description }) {
        if (status.charging == true) Icon(Icons.Default.BatteryChargingFull, null, tint = tint, modifier = Modifier.size(20.dp))
        else NovaBatteryGauge(percent, tint)
        Text(percent?.let { "$it%" } ?: "—", color = statusWhite, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun NovaWifiIndicator(status: LauncherStatusSnapshot) {
    val level = status.wifiLevel?.takeIf { it in 0..4 && status.wifiConnected == true }
    val description = when {
        status.wifiPermissionDenied -> "Wi-Fi access denied"
        status.wifiConnected == false -> "Wi-Fi disconnected"
        status.wifiConnected == true && level != null -> "Wi-Fi connected, signal $level of 4"
        status.wifiConnected == true -> "Wi-Fi connected, signal unavailable"
        else -> "Wi-Fi status unavailable"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.testTag("nova-status-wifi").clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.size(22.dp, 18.dp)) {
            val tint = if (status.wifiConnected == true) statusTeal else statusMuted
            val w = size.width
            val h = size.height
            // Ascending radio arcs: draw only filled reported signal components.
            repeat(3) { index ->
                val span = w * (0.36f + index * 0.29f)
                val lit = level != null && level >= index + 2
                drawArc(tint.copy(alpha = if (lit) 1f else .32f), 222f, 96f, false,
                    topLeft = Offset((w - span) / 2f, h * .86f - span * .69f),
                    size = Size(span, span), style = Stroke(h * .10f, cap = StrokeCap.Round))
            }
            drawCircle(tint.copy(alpha = if (level != null && level >= 1) 1f else .32f), h * .08f, Offset(w / 2f, h * .86f))
            if (status.wifiConnected == false) drawLine(statusMuted, Offset(w * .13f, h * .93f), Offset(w * .88f, h * .08f),
                strokeWidth = h * .12f, cap = StrokeCap.Round)
        }
        if (status.wifiPermissionDenied) Icon(Icons.Default.Lock, null, tint = statusMuted, modifier = Modifier.size(13.dp))
        else if (status.wifiConnected == null || (status.wifiConnected == true && level == null))
            Text("?", color = statusMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun NovaMobileIndicators(status: LauncherStatusSnapshot) {
    val availability = status.mobileStatus
    if (availability == LauncherMobileStatus.PERMISSION_DENIED) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.testTag("nova-status-mobile-denied").clearAndSetSemantics { contentDescription = if (status.airplaneMode == true) "Mobile signal access denied, airplane mode" else "Mobile signal access denied" }) {
            Icon(Icons.Default.Lock, null, tint = statusMuted, modifier = Modifier.size(15.dp))
            if (status.airplaneMode == true) Icon(Icons.Default.AirplanemodeActive, null, tint = statusMuted, modifier = Modifier.size(16.dp))
            Text("Mobile", color = statusMuted, style = MaterialTheme.typography.labelSmall)
        }
        return
    }
    if (status.simLevels.isNotEmpty()) {
        status.simLevels.forEach { (slot, raw) ->
            val level = raw?.takeIf { it in 0..4 && availability != LauncherMobileStatus.AIRPLANE }
            val type = status.simNetworkTypes[slot].takeIf { availability != LauncherMobileStatus.AIRPLANE }
            val description = "SIM $slot, " + when {
                availability == LauncherMobileStatus.AIRPLANE -> "airplane mode"
                status.simInService[slot] == false -> "no service"
                level == null -> "signal unavailable"
                else -> "signal $level of 4"
            } + (type?.let { ", $it" } ?: "")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.testTag("nova-status-sim-$slot").clearAndSetSemantics { contentDescription = description }) {
                Column {
                    Text("SIM $slot", color = statusMuted, style = MaterialTheme.typography.labelSmall)
                    if (type != null) Text(type, color = statusWhite, style = MaterialTheme.typography.labelSmall)
                }
                when {
                    availability == LauncherMobileStatus.AIRPLANE -> Icon(Icons.Default.AirplanemodeActive, null, tint = statusMuted, modifier = Modifier.size(17.dp))
                    status.simInService[slot] == false -> NovaSignalBars(null, disconnected = true)
                    else -> NovaSignalBars(level)
                }
            }
        }
    } else {
        val level = status.defaultMobileLevel?.takeIf { it in 0..4 && availability != LauncherMobileStatus.AIRPLANE }
        val description = when {
            availability == LauncherMobileStatus.NO_SIM -> "No active SIM"
            availability == LauncherMobileStatus.AIRPLANE -> "Airplane mode"
            level != null -> "Mobile signal $level of 4, subscription unavailable"
            else -> "Mobile signal unavailable"
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.testTag("nova-status-mobile-unknown").clearAndSetSemantics { contentDescription = description }) {
            if (availability == LauncherMobileStatus.AIRPLANE) Icon(Icons.Default.AirplanemodeActive, null, tint = statusMuted, modifier = Modifier.size(17.dp))
            else NovaSignalBars(level)
            Text(if (availability == LauncherMobileStatus.NO_SIM) "No SIM" else "Mobile", color = statusMuted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun NovaDndIndicator(dnd: Boolean?) {
    val description = when (dnd) { true -> "Do Not Disturb on"; false -> "Do Not Disturb off"; null -> "Do Not Disturb unavailable" }
    Icon(when (dnd) { true -> Icons.Default.DoNotDisturbOn; false -> Icons.Default.Notifications; null -> Icons.Default.HelpOutline },
        description, tint = if (dnd == true) statusTeal else statusMuted, modifier = Modifier.size(18.dp).testTag("nova-status-dnd"))
}

@Composable
private fun NovaSignalBars(level: Int?, disconnected: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.width(21.dp).height(17.dp)) {
            val gap = size.width * 0.10f
            val barWidth = (size.width - gap * 3) / 4
            repeat(4) { index ->
                val height = size.height * (index + 1) / 4f
                drawRoundRect(if (level != null && index < level) statusTeal else statusMuted.copy(alpha = .30f),
                    topLeft = Offset(index * (barWidth + gap), size.height - height),
                    size = Size(barWidth, height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth * .25f))
            }
            if (disconnected) drawLine(statusMuted, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.5.dp.toPx())
        }
        if (level == null && !disconnected) Text("?", color = statusMuted, style = MaterialTheme.typography.labelSmall)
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
