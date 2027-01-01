package uk.co.traynor.privategallery.core.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/** A Wi-Fi-only selection binds APK sockets to Wi-Fi; never silently use the default cellular route. */
internal object UpdateDownloadPolicy {
    private const val KEY = "update-wifi-only"
    fun wifiOnly(context: Context): Boolean =
        context.getSharedPreferences("private-gallery-settings", 0).getBoolean(KEY, false)
    fun setWifiOnly(context: Context, value: Boolean): Boolean =
        context.getSharedPreferences("private-gallery-settings", 0).edit().putBoolean(KEY, value).commit()
    fun wifiNetwork(context: Context): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        val caps = manager.getNetworkCapabilities(network) ?: return null
        return network.takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
    }
}
