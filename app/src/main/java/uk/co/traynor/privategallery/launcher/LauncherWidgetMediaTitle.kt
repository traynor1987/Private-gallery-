package uk.co.traynor.privategallery.launcher

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener

// The supplementary title is limited to the provider the owner reported. It does
// not proxy other media apps, capture screen data or persist playback history.
internal const val LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE = "com.google.android.apps.youtube.music"

internal data class LauncherWidgetTrack(val title: String, val artist: String?) {
    val label: String get() = listOfNotNull(title, artist).joinToString(" · ")
}
internal data class LauncherWidgetSession(val providerPackage: String, val playing: Boolean, val title: String?, val artist: String?)

internal fun selectLauncherWidgetTrack(provider: String, sessions: List<LauncherWidgetSession>): LauncherWidgetTrack? {
    if (provider != LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE) return null
    val sameProvider = sessions.filter { it.providerPackage == provider }
    val active = sameProvider.filter { it.playing }
    val selected = (active.ifEmpty { sameProvider }).singleOrNull() ?: return null
    fun clean(value: String?) = value?.filterNot { Character.isISOControl(it) }?.trim()?.take(200)?.takeIf { it.isNotBlank() }
    return LauncherWidgetTrack(clean(selected.title) ?: return null, clean(selected.artist))
}

@Composable
internal fun rememberLauncherWidgetTrack(provider: String): LauncherWidgetTrack? {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val active = LocalLauncherPagerPageActive.current && provider == LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val currentActive by rememberUpdatedState(active)
    fun allowed() = currentActive && capturedBadgeDisplayAllowed(context) &&
        GuardianNotificationListener.hasConnectedAccess(context) && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    var track by remember(provider, active) { mutableStateOf<LauncherWidgetTrack?>(null) }
    LaunchedEffect(provider, active) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            val current = withContext(Dispatchers.IO) {
                runCatching {
                    if (!allowed()) return@runCatching null
                    val manager = context.getSystemService(MediaSessionManager::class.java) ?: return@runCatching null
                    val sessions = manager.getActiveSessions(ComponentName(context, GuardianNotificationListener::class.java))
                        .filter { it.packageName == provider }.map { controller ->
                            val metadata = controller.metadata
                            LauncherWidgetSession(controller.packageName,
                                controller.playbackState?.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING),
                                metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                                metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                                    ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
                        }
                    selectLauncherWidgetTrack(provider, sessions).takeIf { allowed() }
                }.getOrNull()
            }
            track = current.takeIf { allowed() }
            delay(1_500L)
        }
    }
    return track.takeIf { active && allowed() }
}
