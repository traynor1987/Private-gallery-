package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.PrimaryMemoryConsentReview

class PrimaryMemoryConsentReviewUiTest {
    @get:Rule val compose = createComposeRule()

    private class Fixture(hiddenSpace: Boolean) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "memory-consent-review-${UUID.randomUUID()}")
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

        fun memoryFileExists(): Boolean {
            val expected = java.security.MessageDigest.getInstance("SHA-256")
                .digest(PrimaryMemoryLocalStore.NAMESPACE.encodeToByteArray()).joinToString("") { "%02x".format(it) }
            return root.walkTopDown().any { it.isFile && it.name == "prefs-$expected.enc" }
        }

        override fun close() { space.close(); access.close(); hidden.lock(); key.fill(0); root.deleteRecursively() }
    }

    @Test fun primaryReviewDisclosesUnavailableConsentWithoutCreatingMemoryStorage() = Fixture(false).use { f ->
        compose.setContent { MaterialTheme { PrimaryMemoryConsentReview(f.space) } }
        compose.onNodeWithTag("primary-memory-review").assertIsDisplayed().performClick()
        compose.onNodeWithTag("primary-memory-review-dialog").assertIsDisplayed()
        compose.onNodeWithText("Memory sync is off and unavailable. This review does not grant or store consent.").assertExists()
        compose.onNodeWithText("Enable memory").assertDoesNotExist()
        compose.onNodeWithTag("primary-memory-review-close").performScrollTo().performClick()
        compose.onNodeWithTag("primary-memory-review-dialog").assertDoesNotExist()
        compose.runOnIdle { assertFalse(f.memoryFileExists()) }
        compose.onNodeWithTag("primary-memory-review").performClick()
        compose.runOnIdle { f.access.close() }
        compose.waitUntil(5000) {
            compose.onAllNodesWithTag("primary-memory-review-dialog").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("primary-memory-review").assertDoesNotExist()
    }

    @Test fun hiddenSpaceDoesNotShowReviewOrActivation() = Fixture(true).use { f ->
        compose.setContent { MaterialTheme { PrimaryMemoryConsentReview(f.space) } }
        compose.onNodeWithTag("primary-memory-review").assertDoesNotExist()
        compose.onNodeWithTag("primary-memory-review-dialog").assertDoesNotExist()
        compose.runOnIdle { assertFalse(f.memoryFileExists()) }
    }
}
