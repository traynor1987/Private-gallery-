package uk.co.traynor.privategallery.novaos2.working

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.TimeUnit

internal enum class WorkingLocationStatus(val description: String) {
    OFF("GPS is off outside Driving Mode."),
    PERMISSION("Allow precise foreground location to see GPS speed."),
    DISABLED("Location services are off."),
    WAITING("Waiting for a fresh location reading."),
    RECEIVING("Location active on this screen."),
    UNAVAILABLE("The phone could not start location updates."),
}

internal data class WorkingLocation(
    val status: WorkingLocationStatus,
    val speed: WorkingSpeed? = null,
    val displaySpeed: WorkingSpeed? = speed,
    val roadFix: WorkingRoadFix? = null,
)

internal fun hasWorkingLocation(context: Context) =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun workingLocation(active: Boolean, permissionRevision: Int, allowed: () -> Boolean,
                             shareRoadFix: Boolean = false): State<WorkingLocation> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestAllowed = rememberUpdatedState(allowed)
    val latestShareRoadFix = rememberUpdatedState(shareRoadFix)
    // Home can lose its top-resumed position on a Fold while Android still reports RESUMED.
    val foreground = allowed()
    return produceState(WorkingLocation(WorkingLocationStatus.OFF), active, foreground, permissionRevision, lifecycle) {
        value = WorkingLocation(WorkingLocationStatus.OFF)
        if (!active || !foreground) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!latestAllowed.value()) return@repeatOnLifecycle
            if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                value = WorkingLocation(WorkingLocationStatus.PERMISSION)
                return@repeatOnLifecycle
            }
            val manager = context.getSystemService(LocationManager::class.java)
            if (manager == null || !manager.hasProvider(LocationManager.GPS_PROVIDER)) {
                value = WorkingLocation(WorkingLocationStatus.UNAVAILABLE)
                return@repeatOnLifecycle
            }
            val providerEnabled = manager.isLocationEnabled && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
            var newestFix = 0L
            var lastDisplayable: WorkingSpeed? = null
            var subscribed = true
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (!subscribed || !latestAllowed.value()) return
                    if (!hasWorkingLocation(context)) {
                        lastDisplayable = null
                        value = WorkingLocation(WorkingLocationStatus.PERMISSION)
                        return
                    }
                    if (location.provider != LocationManager.GPS_PROVIDER || location.isMock) {
                        value = WorkingLocation(WorkingLocationStatus.WAITING, displaySpeed = lastDisplayable)
                        return
                    }
                    // Only the opt-in foreground map lookup can receive a fresh road position.
                    val measuredAt = TimeUnit.NANOSECONDS.toMillis(location.elapsedRealtimeNanos)
                    val now = SystemClock.elapsedRealtime()
                    if (measuredAt <= newestFix || measuredAt > now) return
                    newestFix = measuredAt
                    val speed = WorkingSpeed(
                        measuredAt, location.speed.takeIf { location.hasSpeed() },
                        location.accuracy.takeIf { location.hasAccuracy() },
                        location.speedAccuracyMetersPerSecond.takeIf { location.hasSpeedAccuracy() },
                    )
                    if (!speed.isCurrent(now)) return
                    val current = speed.takeIf { it.mph(now) != null }
                    if (current != null) lastDisplayable = current
                    // A speedless fix invalidates parked-only authority immediately. The previous
                    // real reading stays on the display until its own freshness limit expires.
                    val roadFix = if (latestShareRoadFix.value && location.hasBearing() && location.hasAccuracy() &&
                        location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0) {
                        WorkingRoadFix(WorkingRoadPoint(location.latitude, location.longitude),
                            location.accuracy, location.bearing, measuredAt).takeIf { it.current(now) }
                    } else null
                    value = WorkingLocation(WorkingLocationStatus.RECEIVING, current, lastDisplayable, roadFix)
                }

                override fun onProviderDisabled(provider: String) {
                    lastDisplayable = null
                    if (subscribed) value = WorkingLocation(WorkingLocationStatus.DISABLED)
                }

                override fun onProviderEnabled(provider: String) {
                    if (subscribed) value = WorkingLocation(WorkingLocationStatus.WAITING)
                }
            }
            val acquired = try {
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, context.mainExecutor, listener)
                true
            } catch (_: SecurityException) {
                value = WorkingLocation(WorkingLocationStatus.PERMISSION)
                return@repeatOnLifecycle
            } catch (_: RuntimeException) {
                false
            }
            if (acquired) {
                value = WorkingLocation(if (providerEnabled) WorkingLocationStatus.WAITING else WorkingLocationStatus.DISABLED)
                try { awaitCancellation() } finally {
                    subscribed = false
                    runCatching { manager.removeUpdates(listener) }
                    value = WorkingLocation(WorkingLocationStatus.OFF)
                }
            } else value = WorkingLocation(
                if (hasWorkingLocation(context)) WorkingLocationStatus.UNAVAILABLE else WorkingLocationStatus.PERMISSION,
            )
        }
    }
}
