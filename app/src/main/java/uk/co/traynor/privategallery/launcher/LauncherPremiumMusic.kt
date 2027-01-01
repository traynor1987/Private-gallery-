package uk.co.traynor.privategallery.launcher

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import kotlin.math.roundToLong

// Presentation only; native widget ID, layout, bound provider and footprint are untouched.
internal data class LauncherMusicOptions(val expanded: Boolean = false, val artwork: Boolean = false, val progress: Boolean = true, val original: Boolean = false)
internal val LocalLauncherMusicInnerDisplay = compositionLocalOf { false }

internal object LauncherMusicPreferences {
    private const val FILE = "nova_launcher_music_presentation_115"
    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun prefix(inner: Boolean) = if (inner) "inner_" else "cover_"
    fun read(context: Context, inner: Boolean): LauncherMusicOptions = runCatching {
        with(prefs(context)) {
            val p = prefix(inner)
            LauncherMusicOptions(getBoolean(p + "expanded", false), getBoolean(p + "artwork", false), getBoolean(p + "progress", true), getBoolean(p + "original", false))
        }
    }.getOrDefault(LauncherMusicOptions())
    fun save(context: Context, inner: Boolean, next: LauncherMusicOptions): Boolean = runCatching {
        val p = prefix(inner)
        prefs(context).edit().putBoolean(p + "expanded", next.expanded)
            .putBoolean(p + "artwork", next.artwork).putBoolean(p + "progress", next.progress).putBoolean(p + "original", next.original).commit()
    }.getOrDefault(false)
    @Composable fun observe(inner: Boolean): LauncherMusicOptions {
        val context = LocalContext.current.applicationContext
        var options by remember(context, inner) { mutableStateOf(read(context, inner)) }
        DisposableEffect(context, inner) {
            val preferences = prefs(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> options = read(context, inner) }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            options = read(context, inner)
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return options
    }
}

internal enum class LauncherMusicCommand { PREVIOUS, PLAY, PAUSE, NEXT, THUMB_DOWN, THUMB_UP, SEEK }

internal data class LauncherMusicState(
    val token: MediaSession.Token,
    val mediaId: String?,
    val title: String?,
    val artist: String?,
    val artwork: Bitmap?,
    val duration: Long?,
    val position: Long?,
    val positionTime: Long,
    val speed: Float,
    val playing: Boolean,
    val actions: Long,
    val thumbRating: Boolean,
    val thumbUp: Boolean?,
) {
    fun supports(command: LauncherMusicCommand): Boolean = when (command) {
        LauncherMusicCommand.PREVIOUS -> actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L
        LauncherMusicCommand.NEXT -> actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
        LauncherMusicCommand.PLAY -> !playing && actions and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE) != 0L
        LauncherMusicCommand.PAUSE -> playing && actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE) != 0L
        LauncherMusicCommand.SEEK -> (mediaId != null || title != null) && duration != null && position != null && actions and PlaybackState.ACTION_SEEK_TO != 0L
        LauncherMusicCommand.THUMB_UP, LauncherMusicCommand.THUMB_DOWN ->
            (mediaId != null || title != null) && thumbRating && actions and PlaybackState.ACTION_SET_RATING != 0L
    }
    fun elapsed(now: Long): Long? = launcherMusicElapsed(position, duration, positionTime, speed, playing, now)
}

internal fun launcherMusicElapsed(position: Long?, duration: Long?, updated: Long, speed: Float, playing: Boolean, now: Long): Long? {
    if (position == null || position < 0 || duration == null || duration <= 0) return null
    val delta = if (playing && updated > 0 && now >= updated && speed.isFinite()) (now - updated) * speed.toDouble() else 0.0
    return (position.toDouble() + delta).coerceIn(0.0, duration.toDouble()).roundToLong()
}

internal fun <T> selectLauncherMusicSession(sessions: List<T>, active: (T) -> Boolean): T? =
    sessions.filter(active).ifEmpty { sessions }.singleOrNull()

internal fun MediaController.musicState(): LauncherMusicState {
    val metadata = metadata
    val playback = playbackState
    val rating = metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
    val thumb = ratingType == Rating.RATING_THUMB_UP_DOWN
    val bitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
    val safeArt = bitmap?.takeUnless { it.isRecycled }?.let {
        val scale = minOf(1f, 192f / maxOf(it.width, it.height))
        if (scale < 1f) Bitmap.createScaledBitmap(it, (it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1), true) else it
    }
    return LauncherMusicState(sessionToken, metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { it.isNotBlank() },
        firstWidgetMetadata(metadata?.getString(MediaMetadata.METADATA_KEY_TITLE), metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)),
        firstWidgetMetadata(metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST), metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE), metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)),
        safeArt, metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
        playback?.position?.takeIf { it >= 0 }, playback?.lastPositionUpdateTime ?: 0,
        playback?.playbackSpeed ?: 0f, playback?.state == PlaybackState.STATE_PLAYING,
        playback?.actions ?: 0, thumb, rating?.takeIf { thumb && it.ratingStyle == Rating.RATING_THUMB_UP_DOWN && it.isRated }?.isThumbUp)
}

private class LauncherMusicAccess(private val context: Context, private val provider: String) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, GuardianNotificationListener::class.java)
    fun allowed(): Boolean = provider == LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE &&
        capturedBadgeDisplayAllowed(context) && GuardianNotificationListener.hasConnectedAccess(context)
    fun candidates(): List<MediaController> = if (!allowed()) emptyList() else
        runCatching { manager?.getActiveSessions(listener).orEmpty().filter { it.packageName == provider } }.getOrDefault(emptyList())
    fun selected(): MediaController? = selectLauncherMusicSession(candidates()) {
        it.playbackState?.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)
    }
    fun addObserver(observer: MediaSessionManager.OnActiveSessionsChangedListener) =
        runCatching { if (allowed()) manager?.addOnActiveSessionsChangedListener(observer, listener, Handler(Looper.getMainLooper())) }.isSuccess
    fun removeObserver(observer: MediaSessionManager.OnActiveSessionsChangedListener) {
        runCatching { manager?.removeOnActiveSessionsChangedListener(observer) }
    }
    fun send(old: LauncherMusicState, command: LauncherMusicCommand, target: Long?): Boolean =
        runCatching {
            val controller = selected() ?: return false
            controller.sendLauncherMusicCommand(old, command, target, ::allowed)
        }.getOrDefault(false)
}

internal fun MediaController.sendLauncherMusicCommand(old: LauncherMusicState, command: LauncherMusicCommand, target: Long?, allowed: () -> Boolean): Boolean = runCatching {
        val controller = this
        if (!allowed() || controller.sessionToken != old.token) return false
        val fresh = controller.musicState()
        if (!allowed() || fresh.mediaId != old.mediaId || fresh.title != old.title || fresh.artist != old.artist ||
            !fresh.supports(command)) return false
        val controls = controller.transportControls
        when (command) {
            LauncherMusicCommand.PREVIOUS -> controls.skipToPrevious()
            LauncherMusicCommand.NEXT -> controls.skipToNext()
            LauncherMusicCommand.PLAY -> controls.play()
            LauncherMusicCommand.PAUSE -> controls.pause()
            LauncherMusicCommand.THUMB_UP -> controls.setRating(Rating.newThumbRating(true))
            LauncherMusicCommand.THUMB_DOWN -> controls.setRating(Rating.newThumbRating(false))
            LauncherMusicCommand.SEEK -> controls.seekTo(target?.coerceIn(0L, fresh.duration ?: return false) ?: return false)
        }
        true
    }.getOrDefault(false)

internal data class LauncherMusicBinding(val state: LauncherMusicState?, val send: (LauncherMusicState, LauncherMusicCommand, Long?) -> Boolean)

@Composable
internal fun rememberLauncherMusic(provider: String, visible: Boolean): LauncherMusicBinding {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val stage by lifecycle.currentStateFlow.collectAsState()
    val active = visible && stage.isAtLeast(Lifecycle.State.RESUMED)
    val currentActive by rememberUpdatedState(active)
    val attached = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(Unit) { attached.set(true); onDispose { attached.set(false) } }
    val access = remember(context, provider) { LauncherMusicAccess(context, provider) }
    var state by remember(access, active) { mutableStateOf<LauncherMusicState?>(null) }
    // Session callbacks update metadata/playback, one slow active-page check retires revoked
    // authority and detects ambiguous/changed sessions. No network or history storage.
    LaunchedEffect(access, active) {
        if (!active) return@LaunchedEffect
        var controller: MediaController? = null
        fun allowed() = attached.get() && currentActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && access.allowed()
        fun refresh() {
            state = if (allowed()) runCatching { controller?.musicState() }.getOrNull() else null
        }
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(playbackState: PlaybackState?) { refresh() }
            override fun onMetadataChanged(metadata: MediaMetadata?) { refresh() }
            override fun onSessionDestroyed() { state = null }
        }
        fun select() {
            val next = if (allowed()) runCatching { access.selected() }.getOrNull() else null
            if (next?.sessionToken != controller?.sessionToken) {
                controller?.let { runCatching { it.unregisterCallback(callback) } }
                controller = next
                controller?.let { runCatching { it.registerCallback(callback, Handler(Looper.getMainLooper())) } }
                refresh()
            } else if (!allowed()) state = null
            else if (controller != null && state == null) refresh()
        }
        val observer = MediaSessionManager.OnActiveSessionsChangedListener { select() }
        var observed = false
        try {
            while (isActive) {
                if (!observed && allowed()) observed = access.addObserver(observer)
                if (observed && !allowed()) { access.removeObserver(observer); observed = false }
                select()
                delay(2_000L)
            }
        } finally {
            access.removeObserver(observer)
            controller?.let { runCatching { it.unregisterCallback(callback) } }
        }
    }
    return LauncherMusicBinding(state.takeIf { active && access.allowed() }) { snapshot, command, target ->
        attached.get() && currentActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && access.send(snapshot, command, target)
    }
}

internal fun launcherMusicExpandedFits(requested: Boolean, heightDp: Float): Boolean = requested && heightDp >= 176f

private fun timeLabel(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
internal fun LauncherPremiumMusicCard(
    state: LauncherMusicState?, options: LauncherMusicOptions, modifier: Modifier = Modifier,
    interactive: Boolean = true, send: (LauncherMusicState, LauncherMusicCommand, Long?) -> Boolean = { _, _, _ -> false },
) {
    val navy = Color(0xFF172535)
    val teal = Color(0xFF75E6DB)
    val background = remember(state?.artwork, options.artwork) {
        val bitmap = state?.artwork
        // Blend bounded artwork sample into a dark opaque navy, keeping white text and teal controls legible.
        if (!options.artwork || bitmap == null) navy else runCatching {
            val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            Color(0xFF000000.toInt() or (((android.graphics.Color.red(pixel) * 0.18 + 19).toInt()) shl 16) or
                (((android.graphics.Color.green(pixel) * 0.18 + 27).toInt()) shl 8) or
                (android.graphics.Color.blue(pixel) * 0.18 + 40).toInt())
        }.getOrDefault(navy)
    }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(22.dp)).background(background).clipToBounds().padding(10.dp).testTag("launcher-premium-music")) {
        val expanded = options.expanded
        val horizontalCompact = !expanded && maxWidth >= 280.dp
        val artSize = if (expanded) 64.dp else 54.dp
        @Composable fun Art() {
            val art = state?.artwork
            if (art != null) Image(art.asImageBitmap(), "Album artwork", Modifier.size(artSize).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
            else Box(Modifier.size(artSize).clip(RoundedCornerShape(10.dp)).background(Color(0xFF294557)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, "Artwork unavailable", tint = teal)
            }
        }
        @Composable fun Metadata() {
            Text(state?.title ?: if (state == null) "No active track" else "Track information unavailable", color = Color.White,
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state?.artist ?: if (state == null) "YouTube Music" else "Artist unavailable", color = Color(0xFFD1E0EB),
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        @Composable fun Controls() {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                @Composable fun Control(command: LauncherMusicCommand, icon: ImageVector, label: String, selected: Boolean = false, primary: Boolean = false) {
                    val supported = state?.supports(command) == true
                    val color = if (!supported) Color(0xFF778896) else if (primary) navy else if (selected) teal else Color.White
                    IconButton(onClick = { state?.let { send(it, command, null) } }, enabled = interactive && supported,
                        modifier = Modifier.size(40.dp).then(if (primary && supported) Modifier.clip(RoundedCornerShape(50)).background(teal) else Modifier)) {
                        Icon(icon, if (supported) label else "$label unavailable", tint = color, modifier = Modifier.size(21.dp))
                    }
                }
                Control(LauncherMusicCommand.THUMB_DOWN, Icons.Default.ThumbDown, "Thumbs down", state?.thumbUp == false)
                Control(LauncherMusicCommand.PREVIOUS, Icons.Default.SkipPrevious, "Previous")
                if (state?.playing == true) Control(LauncherMusicCommand.PAUSE, Icons.Default.Pause, "Pause", primary = true)
                else Control(LauncherMusicCommand.PLAY, Icons.Default.PlayArrow, "Play", primary = true)
                Control(LauncherMusicCommand.NEXT, Icons.Default.SkipNext, "Next")
                Control(LauncherMusicCommand.THUMB_UP, Icons.Default.ThumbUp, "Thumbs up", state?.thumbUp == true)
            }
        }
        if (horizontalCompact) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Art()
                Column(Modifier.weight(1f)) { Metadata(); Controls() }
            }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Art()
                Column(Modifier.weight(1f)) { Metadata() }
            }
            if (expanded && options.progress && state?.duration != null && state.position != null) {
                var now by remember(state.token, state.mediaId, state.positionTime) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                LaunchedEffect(state.playing, state.token, state.mediaId, state.positionTime) {
                    if (state.playing) while (isActive) { now = SystemClock.elapsedRealtime(); delay(1000) }
                }
                val elapsed = state.elapsed(now) ?: 0L
                var seeking by remember(state.token, state.mediaId, state.title, state.duration) { mutableStateOf<Float?>(null) }
                val fraction = seeking ?: (elapsed.toDouble() / state.duration).toFloat().coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(timeLabel((fraction * state.duration).toLong()), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    if (interactive && state.supports(LauncherMusicCommand.SEEK)) {
                        Slider(fraction, { seeking = it }, Modifier.weight(1f).height(28.dp),
                            onValueChangeFinished = { seeking?.let { send(state, LauncherMusicCommand.SEEK, (it * state.duration).toLong()) }; seeking = null },
                            colors = SliderDefaults.colors(thumbColor = teal, activeTrackColor = teal))
                    } else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.weight(1f), color = teal, trackColor = Color(0xFF405568))
                    Text(timeLabel(state.duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            Controls()
        }
    }
}

@Composable
internal fun LauncherMusicSettings(currentInner: Boolean, protected: Boolean) {
    var inner by remember(currentInner) { mutableStateOf(currentInner) }
    val context = LocalContext.current
    val options = LauncherMusicPreferences.observe(inner)
    val binding = rememberLauncherMusic(LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE, !protected)
    var failed by remember { mutableStateOf(false) }
    val canEdit by rememberUpdatedState(!protected)
    fun save(next: LauncherMusicOptions) { if (canEdit) failed = !LauncherMusicPreferences.save(context, inner, next) }
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(!inner, { inner = false }, { Text("Cover display") }, modifier = Modifier.weight(1f))
            FilterChip(inner, { inner = true }, { Text("Inner display") }, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(!options.expanded, { save(options.copy(expanded = false)) }, { Text("Compact") }, Modifier.weight(1f), enabled = !protected)
            FilterChip(options.expanded, { save(options.copy(expanded = true)) }, { Text("Expanded") }, Modifier.weight(1f), enabled = !protected)
        }
        LauncherSettingsSwitch("Artwork colour theme", options.artwork, enabled = !protected) { save(options.copy(artwork = it)) }
        LauncherSettingsSwitch("Use original player controls", options.original, enabled = !protected) { save(options.copy(original = it)) }
        LauncherSettingsSwitch("Show track progress", options.progress, enabled = !protected && options.expanded) { save(options.copy(progress = it)) }
        Text(if (options.original) "Premium layout preview (original controls selected)" else "Live preview", style = MaterialTheme.typography.titleSmall)
        LauncherPremiumMusicCard(binding.state, options, Modifier.fillMaxWidth(), interactive = false)
        Text("Uses the existing widget footprint. If Expanded does not fit, Compact is used; the original player remains available for provider-specific controls or very small widgets.", style = MaterialTheme.typography.bodySmall)
        if (failed) Text("Widget settings could not be saved.", color = MaterialTheme.colorScheme.error)
    }
}
