package uk.co.traynor.privategallery.launcher

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.compose.runtime.compositionLocalOf

internal enum class LauncherStatusMode(val label: String) {
    ONE_UI("One UI"), NOVAOS("NovaOS"), HIDDEN("Hidden");
    companion object {
        fun fromStored(value: String?, legacyVisible: Boolean): LauncherStatusMode =
            entries.firstOrNull { it.name == value } ?: if (legacyVisible) ONE_UI else HIDDEN
    }
}

internal val LocalIntegratedHomeStatus = compositionLocalOf { false }

internal data class LauncherStatusSnapshot(
    val battery: Int? = null,
    val charging: Boolean? = null,
    val wifiConnected: Boolean? = null,
    val wifiLevel: Int? = null,
    val simLevels: List<Pair<Int, Int?>> = emptyList(),
    val defaultMobileLevel: Int? = null,
    val dnd: Boolean? = null,
)

internal fun readLauncherStatus(context: Context): LauncherStatusSnapshot {
    val intent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val battery = launcherBatteryPercent(
        intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1,
        intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1,
    )
    val charging = when (intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> true
        BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> false
        else -> null
    }
    val wifi = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching null
        // Include an actual Wi-Fi network when a VPN is the default route. Do not read SSID/BSSID.
        val capabilities = manager.allNetworks.mapNotNull(manager::getNetworkCapabilities)
        val wifiNetwork = capabilities.firstOrNull { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
        val rssi = (wifiNetwork?.transportInfo as? WifiInfo)?.rssi
        (wifiNetwork != null) to rssi?.takeIf { it in -126..-1 }?.let { WifiManager.calculateSignalLevel(it, 5) }
    }.getOrNull()
    val phoneAllowed = context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    val phone = if (phoneAllowed) context.getSystemService(TelephonyManager::class.java) else null
    val subscriptions = if (phoneAllowed) runCatching {
        context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList
    }.getOrNull() else null
    val simLevels = subscriptions.orEmpty().filter { it.simSlotIndex >= 0 }.distinctBy { it.simSlotIndex }
        .sortedBy { it.simSlotIndex }.map { subscription ->
            (subscription.simSlotIndex + 1) to runCatching {
                phone?.createForSubscriptionId(subscription.subscriptionId)?.signalStrength?.level?.takeIf { it in 0..4 }
            }.getOrNull()
        }
    val defaultLevel = if (simLevels.isEmpty()) runCatching {
        phone?.signalStrength?.level?.takeIf { it in 0..4 }
    }.getOrNull() else null
    val dnd = runCatching {
        when (context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> false
            NotificationManager.INTERRUPTION_FILTER_PRIORITY, NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE -> true
            else -> null
        }
    }.getOrNull()
    return LauncherStatusSnapshot(battery, charging, wifi?.first, wifi?.second, simLevels, defaultLevel, dnd)
}

internal fun launcherBatteryPercent(level: Int, scale: Int): Int? =
    if (scale <= 0 || level !in 0..scale) null else (level.toLong() * 100 / scale).toInt()


/** Prompt admission is separate from the platform grant. A paused protection session,
 * non-normal surface, lock/background transition or isolated edition cannot request it. */
internal fun launcherHomeSignalRequestAllowed(
    mode: LauncherStatusMode,
    foreground: Boolean,
    unprotected: Boolean,
    normalEnvironment: Boolean,
    deviceReady: Boolean,
    testEdition: Boolean,
): Boolean = mode == LauncherStatusMode.NOVAOS && foreground && unprotected &&
    normalEnvironment && deviceReady && !testEdition

internal fun launcherHomeStatusBarOverride(
    mode: LauncherStatusMode,
    homeVisible: Boolean,
    clockAvailable: Boolean,
    integratedAllowed: Boolean,
): Boolean = homeVisible && when (mode) {
    LauncherStatusMode.ONE_UI -> false
    LauncherStatusMode.HIDDEN -> true
    LauncherStatusMode.NOVAOS -> clockAvailable && integratedAllowed
}
