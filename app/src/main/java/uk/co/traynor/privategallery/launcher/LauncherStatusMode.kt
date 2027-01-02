package uk.co.traynor.privategallery.launcher

import android.app.NotificationManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Network
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.TelephonyCallback
import android.telephony.SignalStrength
import android.telephony.ServiceState
import android.telephony.SubscriptionInfo
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal enum class LauncherStatusMode(val label: String) {
    ONE_UI("One UI"), NOVAOS("NovaOS"), HIDDEN("Hidden");
    companion object {
        fun fromStored(value: String?, legacyVisible: Boolean): LauncherStatusMode =
            entries.firstOrNull { it.name == value } ?: if (legacyVisible) ONE_UI else HIDDEN
    }
}

internal val LocalIntegratedHomeStatus = compositionLocalOf { false }

internal enum class LauncherMobileStatus { UNAVAILABLE, PERMISSION_DENIED, NO_SIM, AIRPLANE, AVAILABLE }

internal data class LauncherStatusSnapshot(
    val battery: Int? = null,
    val charging: Boolean? = null,
    val wifiConnected: Boolean? = null,
    val wifiLevel: Int? = null,
    val simLevels: List<Pair<Int, Int?>> = emptyList(),
    val defaultMobileLevel: Int? = null,
    val dnd: Boolean? = null,
    val mobileStatus: LauncherMobileStatus = LauncherMobileStatus.UNAVAILABLE,
    val simNetworkTypes: Map<Int, String> = emptyMap(),
    val simInService: Map<Int, Boolean?> = emptyMap(),
    val wifiPermissionDenied: Boolean = false,
    val airplaneMode: Boolean? = null,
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
    val wifiPermission = context.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) == PackageManager.PERMISSION_GRANTED
    val wifi = if (wifiPermission) runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching null
        // Include real Wi-Fi when VPN is the default route. Do not read SSID/BSSID.
        val reported = manager.allNetworks.map(manager::getNetworkCapabilities)
        val networks = reported.filterNotNull().filter { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
        if (networks.isEmpty() && reported.any { it == null }) return@runCatching null
        val selected = networks.singleOrNull() ?: manager.activeNetwork?.let(manager::getNetworkCapabilities)
            ?.takeIf { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
        val rssi = (selected?.transportInfo as? WifiInfo)?.rssi
        (networks.isNotEmpty()) to rssi?.takeIf { it in -126..-1 }?.let { WifiManager.calculateSignalLevel(it, 5) }
    }.getOrNull() else null
    val phoneAllowed = launcherPhoneAllowed(context)
    val airplane = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1 }.getOrNull()
    val phone = if (phoneAllowed) context.getSystemService(TelephonyManager::class.java) else null
    val subscriptions = launcherSubscriptions(context)
    val mobileStatus = when {
        !phoneAllowed -> LauncherMobileStatus.PERMISSION_DENIED
        airplane == true -> LauncherMobileStatus.AIRPLANE
        subscriptions == null || phone == null -> LauncherMobileStatus.UNAVAILABLE
        subscriptions.isEmpty() -> LauncherMobileStatus.NO_SIM
        else -> LauncherMobileStatus.AVAILABLE
    }
    val levels = mutableListOf<Pair<Int, Int?>>()
    val types = mutableMapOf<Int, String>()
    val service = mutableMapOf<Int, Boolean?>()
    // Logical slot numbers are Android's; do not guess if a slot is ambiguous.
    if (phoneAllowed && phone != null) subscriptions.orEmpty().groupBy { it.simSlotIndex }
        .toSortedMap().forEach { (index, entries) ->
            if (index < 0 || entries.size != 1) return@forEach
            val slot = index + 1
            val perSim = runCatching { phone.createForSubscriptionId(entries.single().subscriptionId) }.getOrNull()
            val dataConnected = airplane != true && runCatching { perSim?.dataState == TelephonyManager.DATA_CONNECTED }.getOrDefault(false)
            val inService = if (airplane == true) false else if (dataConnected) true else runCatching {
                perSim?.serviceState?.state?.let {
                    when (it) {
                        ServiceState.STATE_IN_SERVICE -> true
                        ServiceState.STATE_OUT_OF_SERVICE, ServiceState.STATE_EMERGENCY_ONLY, ServiceState.STATE_POWER_OFF -> false
                        else -> null
                    }
                }
            }.getOrNull()
            service[slot] = inService
            val level = if (airplane != true && inService != false) runCatching {
                perSim?.signalStrength?.level?.takeIf { it in 0..4 }
            }.getOrNull() else null
            levels += slot to level
            // Data technology only when Android reports a connected bearer and in-service radio.
            // Never infer 5G from signal strength, capabilities, or a SIM's carrier.
            if (dataConnected && context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) try {
                perSim?.dataNetworkType?.let(::launcherMobileTechnology)?.let { types[slot] = it }
            } catch (_: SecurityException) {
                // A revoked grant must not produce a network label.
            } catch (_: RuntimeException) {
                // Telephony unavailable: leave the label unknown.
            }
        }
    val defaultLevel = if (phoneAllowed && airplane != true && subscriptions == null) runCatching {
        phone?.signalStrength?.level?.takeIf { it in 0..4 }
    }.getOrNull() else null
    val dnd = runCatching {
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return@runCatching null
        // Since Android Q the filter-change broadcast is restricted to policy access.
        // Existing connected notification access can supply the same event without a new grant.
        if (!notifications.isNotificationPolicyAccessGranted && !GuardianNotificationListener.hasConnectedAccess(context))
            return@runCatching null
        when (notifications.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> false
            NotificationManager.INTERRUPTION_FILTER_PRIORITY, NotificationManager.INTERRUPTION_FILTER_ALARMS,
            NotificationManager.INTERRUPTION_FILTER_NONE -> true
            else -> null
        }
    }.getOrNull()
    // Permission may have been revoked while the binder queries ran. Never return cached SIM data then.
    val stillAllowed = launcherPhoneAllowed(context)
    return LauncherStatusSnapshot(battery, charging, wifi?.first, wifi?.second,
        if (stillAllowed) levels else emptyList(), defaultLevel.takeIf { stillAllowed }, dnd,
        if (stillAllowed) mobileStatus else LauncherMobileStatus.PERMISSION_DENIED,
        if (stillAllowed) types else emptyMap(), if (stillAllowed) service else emptyMap(), !wifiPermission, airplane)
}

private fun launcherPhoneAllowed(context: Context): Boolean =
    context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

private fun launcherSubscriptions(context: Context): List<SubscriptionInfo>? =
    if (context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) null else try {
        context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList
    } catch (_: SecurityException) {
        null // Permission can be revoked between the check and binder call.
    } catch (_: RuntimeException) {
        null // Telephony may be unavailable on this device.
    }

internal fun launcherMobileTechnology(type: Int): String? = when (type) {
    TelephonyManager.NETWORK_TYPE_NR -> "5G"
    TelephonyManager.NETWORK_TYPE_LTE -> "4G"
    TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA,
    TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
    TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_EVDO_0,
    TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B,
    TelephonyManager.NETWORK_TYPE_EHRPD, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> "3G"
    TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
    TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT,
    TelephonyManager.NETWORK_TYPE_GSM, TelephonyManager.NETWORK_TYPE_IDEN -> "2G"
    else -> null // IWLAN, unknown or unsupported types are not cellular generations.
}

/** Foreground lifecycle owns precisely one event subscription. Coalesce bursts, never poll.
 * Callbacks invalidate the existing snapshot; the snapshot reads only the allowed device fields. */
internal fun observeLauncherStatus(context: Context) = callbackFlow<Unit> {
    val app = context.applicationContext
    val main = Handler(Looper.getMainLooper())
    val connectivity = app.getSystemService(ConnectivityManager::class.java)
    val subscriptions = app.getSystemService(SubscriptionManager::class.java)
    val phone = app.getSystemService(TelephonyManager::class.java)
    var active = true
    val publish = Runnable { if (active) trySend(Unit) }
    fun changed() {
        if (!active) return
        // A bounded leading refresh coalesces a burst without indefinite postponement.
        if (!main.hasCallbacks(publish)) main.postDelayed(publish, 120L)
    }
    class RadioCallback : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener,
        TelephonyCallback.ServiceStateListener, TelephonyCallback.DataConnectionStateListener {
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = changed()
        override fun onServiceStateChanged(serviceState: ServiceState) = changed()
        override fun onDataConnectionStateChanged(state: Int, networkType: Int) = changed()
    }
    val radios = mutableMapOf<Int, Pair<TelephonyManager, RadioCallback>>()
    fun reconcileRadios() {
        val ids = launcherSubscriptions(app).orEmpty().filter { it.simSlotIndex >= 0 }.map { it.subscriptionId }.toSet()
        (radios.keys - ids).forEach { id ->
            radios.remove(id)?.let { (manager, callback) -> runCatching { manager.unregisterTelephonyCallback(callback) } }
        }
        if (phone != null && launcherPhoneAllowed(app)) (ids - radios.keys).forEach { id ->
            runCatching {
                val manager = phone.createForSubscriptionId(id)
                val callback = RadioCallback()
                if (app.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                    try {
                        manager.registerTelephonyCallback(TelephonyManager.INCLUDE_LOCATION_DATA_NONE, app.mainExecutor, callback)
                        radios[id] = manager to callback
                    } catch (_: SecurityException) {
                        // Grant revoked during registration; keep no callback state.
                    }
                }
            }
        }
        changed()
    }
    var subscriptionRegistered = false
    val subscriptionListener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
        override fun onSubscriptionsChanged() { if (active) reconcileRadios() }
    }
    fun reconcileSubscriptionAccess() {
        if (launcherPhoneAllowed(app) && !subscriptionRegistered && subscriptions != null) {
            subscriptionRegistered = try {
                if (app.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) false
                else {
                    subscriptions.addOnSubscriptionsChangedListener(app.mainExecutor, subscriptionListener)
                    true
                }
            } catch (_: SecurityException) {
                false
            } catch (_: RuntimeException) {
                false
            }
        } else if (!launcherPhoneAllowed(app) && subscriptionRegistered) {
            runCatching { subscriptions?.removeOnSubscriptionsChangedListener(subscriptionListener) }
            subscriptionRegistered = false
        }
        reconcileRadios()
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_AIRPLANE_MODE_CHANGED) reconcileSubscriptionAccess()
            changed()
        }
    }
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
        addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED)
        addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        addAction(WifiManager.RSSI_CHANGED_ACTION)
    }
    val receiverRegistered = runCatching { app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) }.isSuccess
    val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { main.post { changed() } }
        override fun onLost(network: Network) { main.post { changed() } }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { main.post { changed() } }
    }
    val networkRegistered = runCatching {
        connectivity?.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), networkCallback)
    }.isSuccess
    // Reuse only the listener's connection/filter status, never its captured notifications.
    val dndEvents = launch {
        GuardianNotificationListener.state.map { it.connected to it.filter }.distinctUntilChanged().collect { changed() }
    }
    reconcileSubscriptionAccess()
    trySend(Unit)
    awaitClose {
        dndEvents.cancel()
        active = false
        main.removeCallbacks(publish)
        if (receiverRegistered) runCatching { app.unregisterReceiver(receiver) }
        if (networkRegistered) runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        if (subscriptionRegistered) runCatching { subscriptions?.removeOnSubscriptionsChangedListener(subscriptionListener) }
        radios.values.forEach { (manager, callback) -> runCatching { manager.unregisterTelephonyCallback(callback) } }
        radios.clear()
    }
}.conflate().map { withContext(Dispatchers.IO) { readLauncherStatus(context.applicationContext) } }.distinctUntilChanged()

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
