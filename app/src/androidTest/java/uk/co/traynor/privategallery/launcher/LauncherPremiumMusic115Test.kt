package uk.co.traynor.privategallery.launcher

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import org.junit.Rule
import org.junit.Test

class LauncherPremiumMusic115Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 700 to 880 else 390 to 850
    }).around(compose)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun coverCompactRealSessionMetadataAndSupportedControls() = mediaCard(false)
    @Test fun innerExpandedRealSessionProgressAndArtworkChanges() = mediaCard(true)

    private fun mediaCard(expanded: Boolean) {
        val session = MediaSession(context, "Nova music fixture")
        val called = AtomicReference<String>()
        val art = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(40, 130, 150)) }
        val actions = PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SET_RATING
        fun metadata(title: String, id: String, bitmap: Bitmap? = art) = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Fictional artist")
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newThumbRating(true))
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 240_000)
            .apply { if (bitmap != null) putBitmap(MediaMetadata.METADATA_KEY_ART, bitmap) }.build()
        try {
            session.setRatingType(Rating.RATING_THUMB_UP_DOWN)
            session.setCallback(object : MediaSession.Callback() {
                override fun onPause() { called.set("pause") }
                override fun onSkipToPrevious() { called.set("previous") }
                override fun onSetRating(rating: Rating) { called.set(if (rating.isThumbUp) "up" else "down") }
                override fun onSeekTo(pos: Long) { called.set("seek:$pos") }
            }, Handler(Looper.getMainLooper()))
            session.setMetadata(metadata("Synthetic track", "one"))
            session.setPlaybackState(PlaybackState.Builder().setActions(actions).setState(PlaybackState.STATE_PLAYING, 84_000, 1f).build())
            session.isActive = true
            val controller = session.controller
            val initial = controller.musicState()
            assertEquals(true, initial.thumbUp == true)
            assertEquals(240_000L, initial.duration ?: -1L)
            assertTrue(initial.supports(LauncherMusicCommand.SEEK))
            val snapshot = mutableStateOf(initial)
            val allowed = mutableStateOf(true)
            compose.setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.size(if (expanded) 360.dp else 330.dp, if (expanded) 200.dp else 116.dp)) {
                        LauncherPremiumMusicCard(snapshot.value, LauncherMusicOptions(expanded, artwork = true),
                            Modifier.size(if (expanded) 360.dp else 330.dp, if (expanded) 200.dp else 116.dp),
                            send = { state, command, target -> controller.sendLauncherMusicCommand(state, command, target) { allowed.value } })
                    }
                }
            }
            compose.onNodeWithText("Synthetic track").assertIsDisplayed()
            compose.onNodeWithText("Fictional artist").assertIsDisplayed()
            compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
            compose.onNodeWithContentDescription("Next unavailable").assertIsNotEnabled()
            compose.onNodeWithContentDescription("Pause").performClick()
            compose.waitUntil(5000) { called.get() == "pause" }
            compose.onNodeWithContentDescription("Previous").performClick()
            compose.waitUntil(5000) { called.get() == "previous" }
            compose.onNodeWithContentDescription("Thumbs down").performClick()
            compose.waitUntil(5000) { called.get() == "down" }
            if (expanded) {
                compose.onNodeWithText("4:00").assertIsDisplayed()
                assertTrue(controller.sendLauncherMusicCommand(initial, LauncherMusicCommand.SEEK, 120_000) { true })
                compose.waitUntil(5000) { called.get() == "seek:120000" }
            } else compose.onNodeWithText("4:00").assertDoesNotExist()
            val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            if (!output.isNullOrBlank()) {
                check(android.os.Build.VERSION.SDK_INT == 37 && context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                val emulator = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("getprop ro.kernel.qemu")).bufferedReader().use { it.readText().trim() }
                check(emulator == "1")
                val dir = File(output, "nova115-updates-about").apply { mkdirs() }
                File(dir, if (expanded) "music-115-inner.png" else "music-115-cover.png").outputStream().use {
                    compose.onNodeWithTag("launcher-premium-music").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            session.setMetadata(metadata("Second synthetic track with an unusually long title", "two", null))
            session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY).setState(PlaybackState.STATE_PAUSED, 0, 0f).build())
            val next = controller.musicState()
            assertFalse(controller.sendLauncherMusicCommand(initial, LauncherMusicCommand.PAUSE, null) { true })
            assertFalse(controller.sendLauncherMusicCommand(next, LauncherMusicCommand.PLAY, null) { false })
            compose.runOnIdle { snapshot.value = next }
            compose.onNodeWithText("Second synthetic track with an unusually long title").assertIsDisplayed()
            compose.onNodeWithContentDescription("Artwork unavailable").assertIsDisplayed()
            compose.onNodeWithContentDescription("Play").assertIsEnabled()
            compose.onNodeWithContentDescription("Thumbs up unavailable").assertIsNotEnabled()
        } finally { session.release() }
    }

    @Test fun settingsPersistPerDisplayWithoutChangingWidgetLayoutAndElapsedIsBounded() {
        val cover = LauncherMusicPreferences.read(context, false)
        val inner = LauncherMusicPreferences.read(context, true)
        val originalLayout = NovaLauncherStore(context).read()
        try {
            val a = LauncherMusicOptions(false, false, false)
            val b = LauncherMusicOptions(true, true, true)
            assertTrue(LauncherMusicPreferences.save(context, false, a))
            assertTrue(LauncherMusicPreferences.save(context, true, b))
            assertEquals(a, LauncherMusicPreferences.read(context, false))
            assertEquals(b, LauncherMusicPreferences.read(context, true))
            assertEquals(originalLayout, NovaLauncherStore(context).read())
            assertEquals(2_000L, launcherMusicElapsed(1_000, 4_000, 10_000, 1f, true, 11_000))
            assertEquals(1_000L, launcherMusicElapsed(1_000, 4_000, 10_000, 1f, false, 11_000))
            assertEquals(4_000L, launcherMusicElapsed(1_000, 4_000, 10_000, 1f, true, 30_000))
            assertNull(launcherMusicElapsed(null, 4_000, 10_000, 1f, true, 11_000))
            assertNull(selectLauncherMusicSession(listOf("local", "cast")) { true })
            assertEquals("local", selectLauncherMusicSession(listOf("local", "cast")) { it == "local" })
            assertFalse(launcherMusicExpandedFits(true, 100f))
            assertTrue(launcherMusicExpandedFits(true, 180f))
        } finally {
            assertTrue(LauncherMusicPreferences.save(context, false, cover))
            assertTrue(LauncherMusicPreferences.save(context, true, inner))
        }
    }
}
