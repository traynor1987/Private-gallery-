package uk.co.traynor.privategallery.novaos2

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.telephony.TelephonyManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener

internal data class ControlDeviceStatus(
    val battery: Int?,
    val charging: Boolean,
    val connection: String,
    val autoRotate: Boolean?,
    val torchOn: Boolean?,
    val wifiEnabled: Boolean? = null,
    val bluetoothEnabled: Boolean? = null,
    val mobileDataEnabled: Boolean? = null,
    val doNotDisturb: Boolean? = null,
    val volume: ControlMediaVolume? = null,
)

internal data class ControlPrivacyPermissions(val camera: Boolean, val microphone: Boolean, val location: String)
internal data class ControlMediaVolume(val current: Int, val range: IntRange)

/** Reports NovaOS permission grants. Android manages the device-wide activity indicators and dashboard. */
internal fun controlPrivacyPermissions(context: Context): ControlPrivacyPermissions {
    fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    return ControlPrivacyPermissions(
        camera = granted(Manifest.permission.CAMERA),
        microphone = granted(Manifest.permission.RECORD_AUDIO),
        location = when {
            granted(Manifest.permission.ACCESS_FINE_LOCATION) -> "Precise allowed"
            granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> "Approximate allowed"
            else -> "Denied"
        },
    )
}

internal class ControlCentreDevice(context: Context) {
    private val context = context.applicationContext
    private val network = this.context.getSystemService(ConnectivityManager::class.java)
    private val camera = this.context.getSystemService(CameraManager::class.java)
    private val audio = this.context.getSystemService(AudioManager::class.java)
    private val wifi = this.context.getSystemService(WifiManager::class.java)
    private val bluetooth = this.context.getSystemService(BluetoothManager::class.java)
    private val telephony = this.context.getSystemService(TelephonyManager::class.java)
    private val notifications = this.context.getSystemService(NotificationManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val torch = runCatching {
        val manager = camera ?: return@runCatching null
        manager.cameraIdList.firstOrNull { id ->
            val details = manager.getCameraCharacteristics(id)
            details.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                details.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    fun windowBrightness(): Float? = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            .takeIf { it in 0..255 }?.div(255f)
    }.getOrNull()

    fun setTorch(on: Boolean): Boolean {
        val id = torch ?: return false
        val manager = camera ?: return false
        return runCatching { manager.setTorchMode(id, on) }.isSuccess
    }

    fun mediaVolume(): ControlMediaVolume? = runCatching {
        val manager = audio ?: return@runCatching null
        if (manager.isVolumeFixed) return@runCatching null
        val stream = AudioManager.STREAM_MUSIC
        val range = manager.getStreamMinVolume(stream)..manager.getStreamMaxVolume(stream)
        val current = manager.getStreamVolume(stream)
        if (range.first >= range.last || current !in range) null else ControlMediaVolume(current, range)
    }.getOrNull()

    fun setMediaVolume(value: Int): ControlMediaVolume? = runCatching {
        val current = mediaVolume() ?: return@runCatching null
        if (value !in current.range) return@runCatching null
        audio?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
        mediaVolume()
    }.getOrNull()

    fun watch(packageName: String? = null) = callbackFlow {
        var battery: Intent? = null
        var torchOn: Boolean? = null
        var active = true
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        fun update() {
            if (!active) return
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val charging = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            trySend(ControlDeviceStatus(
                battery = controlBatteryPercent(level, scale),
                charging = charging,
                connection = networkStatus(),
                autoRotate = runCatching {
                    Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 1
                }.getOrNull(),
                torchOn = torchOn,
                wifiEnabled = runCatching { wifi?.isWifiEnabled }.getOrNull(),
                bluetoothEnabled = if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED) runCatching { bluetooth?.adapter?.isEnabled }.getOrNull() else null,
                mobileDataEnabled = runCatching { telephony?.takeIf {
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                }?.isDataEnabled }.getOrNull(),
                doNotDisturb = runCatching {
                    when (notifications?.currentInterruptionFilter) {
                        NotificationManager.INTERRUPTION_FILTER_ALL -> false
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                        NotificationManager.INTERRUPTION_FILTER_NONE,
                        NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
                        else -> null
                    }
                }.getOrNull(),
                volume = mediaVolume(),
            ))
        }
        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                battery = intent
                update()
            }
        }
        val batteryRegistered = runCatching {
            battery = context.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        val connectivityCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                main.post { update() }
            }

            override fun onLost(network: Network) {
                main.post { update() }
            }
        }
        val networkRegistered = runCatching {
            network?.registerDefaultNetworkCallback(connectivityCallback)
        }.isSuccess
        val torchCallback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (torch == cameraId) {
                    torchOn = enabled
                    update()
                }
            }

            override fun onTorchModeUnavailable(cameraId: String) {
                if (torch == cameraId) {
                    torchOn = null
                    update()
                }
            }
        }
        val torchRegistered = torch != null && runCatching {
            camera?.registerTorchCallback(context.mainExecutor, torchCallback)
        }.isSuccess
        // Refresh radio, display and physical volume-button changes while the panel is foregrounded.
        // These are read-only queries, with missing or denied capabilities represented as unknown.
        val poll = object : Runnable {
            override fun run() {
                if (!active) return
                update()
                main.postDelayed(this, 1000L)
            }
        }
        main.post(poll)
        awaitClose {
            active = false
            main.removeCallbacks(poll)
            if (batteryRegistered) runCatching { context.unregisterReceiver(batteryReceiver) }
            if (networkRegistered) runCatching { network?.unregisterNetworkCallback(connectivityCallback) }
            if (torchRegistered) runCatching { camera?.unregisterTorchCallback(torchCallback) }
        }
    }

    private fun networkStatus(): String = runCatching {
        val manager = network ?: return@runCatching "Network unavailable"
        val active = manager.activeNetwork ?: return@runCatching "Offline"
        val capabilities = manager.getNetworkCapabilities(active) ?: return@runCatching "Network unavailable"
        val name = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Network"
        }
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) name
        else "$name · Internet unverified"
    }.getOrDefault("Network unavailable")
}

internal fun controlBatteryPercent(level: Int, scale: Int): Int? =
    if (scale > 0 && level in 0..scale) ((100L * level + scale / 2) / scale).toInt() else null

internal enum class ControlTransport { PREVIOUS, PLAY_PAUSE, NEXT }

internal data class ControlPlayback(
    val session: MediaSession.Token,
    val playing: Boolean,
    val actions: Set<ControlTransport>,
    val title: String? = null,
    val artist: String? = null,
    val artwork: Bitmap? = null,
)

/** Reuses the existing approved listener only for explicitly enabled media transport. */
internal class ControlCentreMedia(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(this.context, GuardianNotificationListener::class.java)
    private val main = Handler(Looper.getMainLooper())

    fun permissionAvailable(): Boolean = runCatching {
        GuardianNotificationListener.hasAccess(context)
    }.getOrDefault(false)

    private fun sessions(): List<MediaController> =
        if (permissionAvailable()) runCatching { manager?.getActiveSessions(listener).orEmpty() }
            .getOrDefault(emptyList()) else emptyList()

    private fun choose(candidates: List<MediaController>): MediaController? =
        candidates.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: candidates.firstOrNull { it.playbackState != null }

    fun watch(packageName: String? = null, includeArtwork: Boolean = false) = callbackFlow {
        var selected: MediaController? = null
        fun publish() {
            if (!permissionAvailable()) {
                trySend(null)
                return
            }
            val current = selected
            val snapshot = current?.playbackState?.snapshot(current.sessionToken)
            val metadata = if (packageName != null || includeArtwork) runCatching { current?.metadata }.getOrNull() else null
            fun field(key: String) = metadata?.getString(key)?.take(100)
                ?.filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
                ?.trim()?.trimEnd(Char::isHighSurrogate)?.takeIf(String::isNotBlank)
            trySend(snapshot?.copy(
                title = field(MediaMetadata.METADATA_KEY_TITLE) ?: field(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = field(MediaMetadata.METADATA_KEY_ARTIST) ?: field(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                artwork = if (includeArtwork) metadata?.controlArtwork() else null,
            ))
        }
        val playback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                publish()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                if (packageName != null || includeArtwork) publish()
            }

            override fun onSessionDestroyed() {
                trySend(null)
            }
        }
        fun select(candidates: List<MediaController>) {
            selected?.unregisterCallback(playback)
            selected = choose(candidates.filter { packageName == null || it.packageName == packageName })
            selected?.registerCallback(playback, main)
            publish()
        }
        val observer = MediaSessionManager.OnActiveSessionsChangedListener { select(it.orEmpty()) }
        val registered = runCatching { manager?.addOnActiveSessionsChangedListener(observer, listener, main) }.isSuccess
        select(sessions())
        awaitClose {
            selected?.unregisterCallback(playback)
            if (registered) runCatching { manager?.removeOnActiveSessionsChangedListener(observer) }
        }
    }

    fun send(session: MediaSession.Token, action: ControlTransport): Boolean = runCatching {
        val controller = sessions().firstOrNull { it.sessionToken == session } ?: return false
        val state = controller.playbackState ?: return false
        val snapshot = state.snapshot(session)
        if (action !in snapshot.actions) return false
        when (action) {
            ControlTransport.PREVIOUS -> controller.transportControls.skipToPrevious()
            ControlTransport.NEXT -> controller.transportControls.skipToNext()
            ControlTransport.PLAY_PAUSE -> {
                val supported = if (snapshot.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
                if (state.actions and supported == 0L) {
                    val key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    val sent = controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                    controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                    return sent
                }
                if (snapshot.playing) controller.transportControls.pause() else controller.transportControls.play()
            }
        }
    }.isSuccess
}

private fun MediaMetadata.controlArtwork(): Bitmap? = runCatching {
    val original = getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        ?: return null
    val longest = maxOf(original.width, original.height)
    if (longest <= 256) original else Bitmap.createScaledBitmap(original,
        (original.width * 256L / longest).toInt().coerceAtLeast(1),
        (original.height * 256L / longest).toInt().coerceAtLeast(1), true)
}.getOrNull()

private fun PlaybackState.snapshot(session: MediaSession.Token): ControlPlayback {
    val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    val expected = if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
    val controls = buildSet {
        if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) add(ControlTransport.PREVIOUS)
        if (actions and (expected or PlaybackState.ACTION_PLAY_PAUSE) != 0L) add(ControlTransport.PLAY_PAUSE)
        if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) add(ControlTransport.NEXT)
    }
    return ControlPlayback(session, playing, controls)
}
