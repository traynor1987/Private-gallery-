package uk.co.traynor.privategallery.launcher

import android.content.Context
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

/**
 * First-composition state of the actual icon rendering path, with genuine process-local
 * Android artwork cached before mounting. The asynchronous loader is suspended so UI
 * tests cannot accidentally pass by racing a fast IO cache hit.
 *
 * Uses only public launcher entries on a disposable emulator. This checks warm artwork
 * state, not physical Fold frame timing, catalogue refresh, or tap-to-launch latency.
 */
class LauncherWarmArtworkTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Warm(val context: Context, val app: LauncherApp, val dpi: Int, val bitmap: ImageBitmap)

    private fun warmPersonal(): Warm {
        val context = compose.activity.applicationContext
        val dpi = context.resources.configuration.densityDpi
        return LauncherAppDirectory(context).apps().asSequence()
            .filter { it.profile == null && it.iconRevision > 0L && '#' !in it.component }
            .mapNotNull { app -> LauncherIcons.get(context, app, dpi)?.let { Warm(context, app, dpi, it) } }
            .firstOrNull() ?: error("Fixture needs one resolvable public personal icon on the emulator")
    }

    @Test fun exactWarmPersonalArtworkStartsWithCachedBitmap() {
        val warm = warmPersonal()
        val observed = mutableListOf<ImageBitmap?>()
        compose.setContent {
            val image = rememberLauncherAppArtwork(warm.context, warm.app, warm.dpi) { awaitCancellation() }
            SideEffect { observed += image }
        }
        compose.runOnIdle {
            assertEquals("A first composition must have been observed", true, observed.isNotEmpty())
            // RED on Build 106 behavior: the first state is always null until the loader runs.
            assertSame(warm.bitmap, observed.first())
        }
    }

    @Test fun changedRevisionOrDensityStartsWithoutStaleArtwork() {
        val warm = warmPersonal()
        val observed = mutableMapOf<String, ImageBitmap?>()
        val variants = listOf(
            Triple("revision", warm.app.copy(iconRevision = warm.app.iconRevision + 1), warm.dpi),
            Triple("density", warm.app, warm.dpi + 20),
        )
        compose.setContent {
            for ((case, app, dpi) in variants) key(case) {
                val image = rememberLauncherAppArtwork(warm.context, app, dpi) { awaitCancellation() }
                SideEffect { observed[case] = image }
            }
        }
        compose.runOnIdle {
            assertEquals(setOf("revision", "density"), observed.keys)
            observed.values.forEach { assertNull(it) }
        }
    }

    @Test fun profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork() {
        val warm = warmPersonal()
        val serial = 424219L
        val clone = LauncherProfile(Process.myUserHandle(), serial, "Synthetic clone", isClone = true)
        val validSecondary = warm.app.copy(
            component = checkNotNull(LauncherAppIdentity.forComponent(warm.app.component, serial)).key,
            profile = clone,
        )
        val malformedSecondary = warm.app.copy(profile = clone)
        val malformedPersonal = warm.app.copy(packageName = "example.mismatched")
        val observed = mutableMapOf<String, ImageBitmap?>()
        val variants = listOf(
            "profile" to validSecondary,
            "profileCollision" to malformedSecondary,
            "packageCollision" to malformedPersonal,
        )
        compose.setContent {
            for ((case, app) in variants) key(case) {
                val image = rememberLauncherAppArtwork(warm.context, app, warm.dpi) { awaitCancellation() }
                SideEffect { observed[case] = image }
            }
        }
        compose.runOnIdle {
            assertEquals(setOf("profile", "profileCollision", "packageCollision"), observed.keys)
            observed.values.forEach { assertNull(it) }
        }
    }

    @Test fun zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork() {
        val warm = warmPersonal()
        val unknown = warm.app.copy(iconRevision = 0)
        checkNotNull(LauncherIcons.get(warm.context, unknown, warm.dpi))
        val observed = mutableListOf<ImageBitmap?>()
        compose.setContent {
            val image = rememberLauncherAppArtwork(warm.context, unknown, warm.dpi) { awaitCancellation() }
            SideEffect { observed += image }
        }
        compose.runOnIdle {
            assertEquals("A first composition must have been observed", true, observed.isNotEmpty())
            assertNull(observed.first())
        }
    }
}
