package uk.co.traynor.privategallery.novaos2

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Uses synthetic text only. Never launches a real chooser or document write. */
class NovaShareReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Fixture(hiddenSpace: Boolean = false) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "share-review-${UUID.randomUUID()}")
        private val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val identity = Any()
        private val hidden = HiddenSession { android.os.SystemClock.elapsedRealtime() }
        private val key = ByteArray(32) { 25 }
        val access = if (hiddenSpace) {
            check(hidden.complete(hidden.beginAuthentication(), key.copyOf()))
            EvidenceAccess.hidden(context, hidden) { true }
        } else EvidenceAccess.primary(context, identity, { identity }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)

        override fun close() { space.close(); access.close(); hidden.lock(); key.fill(0); root.deleteRecursively() }
    }

    @Test fun exactTextNeedsReviewAndCancelOrLockRetiresIt() = Fixture().use { fixture ->
        compose.setContent {
            MaterialTheme { NovaShareHub(fixture.space, "Synthetic outbound review", {}, { true }) }
        }
        compose.onNodeWithText("Choose an app to share with").performScrollTo().performClick()
        compose.onNodeWithTag("nova-share-outbound-confirmation").assertIsDisplayed()
        compose.onNodeWithText("Approve and choose recipient").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("nova-share-outbound-confirmation").assertDoesNotExist()
        compose.onNodeWithText("Share approval cancelled.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Choose an app to share with").performScrollTo().performClick()
        compose.runOnIdle { fixture.access.close() }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("nova-share-outbound-confirmation").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Choose an app to share with").assertDoesNotExist()
    }

    @Test fun hiddenSpaceCannotOfferExternalReview() = Fixture(true).use { fixture ->
        compose.setContent { MaterialTheme { NovaShareHub(fixture.space, "Synthetic hidden", {}, { true }) } }
        compose.onNodeWithText("Choose an app to share with").assertDoesNotExist()
        compose.onNodeWithText("Save as a text file").assertDoesNotExist()
        compose.onNodeWithTag("nova-share-outbound-confirmation").assertDoesNotExist()
    }
}
