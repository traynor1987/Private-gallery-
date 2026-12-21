package uk.co.traynor.privategallery.home2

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

/** Uses only synthetic local drafts. Never reads or writes the actual Android clipboard. */
class NovaClipboardReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Fixture(hiddenSpace: Boolean = false) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "clipboard-review-${UUID.randomUUID()}")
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

    private fun openDraft(f: Fixture) {
        compose.setContent { MaterialTheme { NovaClipboardScreen(f.space, {}) } }
        compose.waitUntil(5000) {
            runCatching { compose.onNodeWithText("New snippet").assertIsEnabled(); true }.getOrDefault(false)
        }
        compose.onNodeWithText("New snippet").performClick()
        compose.onNodeWithTag("nova-clipboard-snippet").performTextInput("Synthetic clipboard review")
    }

    @Test fun copyRequiresExplicitReviewAndCancelOrLockWithdrawsIt() = Fixture().use { f ->
        openDraft(f)
        compose.onNodeWithText("Copy to Android clipboard").performScrollTo().performClick()
        compose.onNodeWithTag("nova-clipboard-copy-review").assertIsDisplayed()
        compose.onNodeWithText("Approve copy").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("nova-clipboard-copy-review").assertDoesNotExist()
        compose.onNodeWithText("Copy to Android clipboard").performScrollTo().performClick()
        compose.runOnIdle { f.access.close() }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("nova-clipboard-copy-review").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Copy to Android clipboard").assertDoesNotExist()
    }

    @Test fun hiddenSpaceCannotOfferAndroidClipboardTransfers() = Fixture(true).use { f ->
        openDraft(f)
        compose.onNodeWithText("Copy to Android clipboard").assertDoesNotExist()
        compose.onNodeWithText("Paste Android clipboard text").assertDoesNotExist()
    }
}
