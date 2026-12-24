package uk.co.traynor.privategallery.novaos2

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Fake bounded directory only: no real Android grant, contact query, or dial intent. */
class NovaContactReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Fixture(hiddenSpace: Boolean = false) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "contacts-review-${UUID.randomUUID()}")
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

    private class Source(initialPermission: Boolean) : NovaContactsSource {
        val permitted = AtomicBoolean(initialPermission)
        val reads = AtomicInteger()
        val lastTerm = java.util.concurrent.atomic.AtomicReference<String?>(null)
        override fun permitted(context: Context) = permitted.get()
        override fun query(context: Context, term: String, signal: CancellationSignal, current: () -> Boolean): NovaContactsResult? {
            check(current() && !signal.isCanceled)
            lastTerm.set(term)
            reads.incrementAndGet()
            return NovaContactsResult(listOf(NovaPhoneEntry(1, "Synthetic contact", "0123456789")), false)
        }
    }

    @Test fun androidGrantDoesNotReadUntilExplicitReviewAndHideRevokes() {
        Fixture().use { f ->
            val source = Source(true)
            val host = AtomicBoolean(true)
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, host::get, source) } }
            compose.onNodeWithText("Android Contacts permission granted.").assertExists()
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
            compose.runOnIdle { assertEquals(0, source.reads.get()) }
            compose.onNodeWithText("Review contacts in this foreground session").performClick()
            compose.waitUntil(5000) { source.reads.get() == 1 }
            compose.onNodeWithText("Synthetic contact").assertExists()
            compose.onNodeWithText("Hide contacts and end review").performClick()
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
            compose.runOnIdle { assertEquals(1, source.reads.get()) }
            compose.onNodeWithText("Review contacts in this foreground session").performClick()
            compose.waitUntil(5000) { source.reads.get() == 2 }
            compose.runOnIdle { host.set(false) }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Synthetic contact").fetchSemanticsNodes().isEmpty() }
            compose.runOnIdle { host.set(true) }
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
        }
    }

    @Test fun revokedRuntimeAndSpaceRetireExistingDirectory() {
        Fixture().use { f ->
            val source = Source(true)
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, { true }, source) } }
            compose.onNodeWithText("Review contacts in this foreground session").performClick()
            compose.waitUntil(5000) { source.reads.get() == 1 }
            compose.onNodeWithText("Synthetic contact").assertExists()
            compose.runOnIdle { source.permitted.set(false) }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Synthetic contact").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("Request Android contacts permission").assertExists()
            compose.runOnIdle { f.access.close() }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Contacts require the authenticated Primary Workspace.").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Request Android contacts permission").assertDoesNotExist()
        }
    }

    @Test fun hiddenSpaceCannotOfferOrReadDeviceContacts() {
        Fixture(true).use { f ->
            val source = Source(true)
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, { true }, source) } }
            compose.onNodeWithText("Contacts require the authenticated Primary Workspace.").assertExists()
            compose.runOnIdle { assertEquals(0, source.reads.get()) }
        }
    }

    @Test fun oneExactSearchIsExplicitAndCannotBeRetargeted() {
        Fixture().use { f ->
            val source = Source(true)
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, { true }, source) } }
            compose.onNodeWithText("Allow once — exact search").assertIsNotEnabled()
            compose.onNodeWithText("Exact search for one-time access").performTextInput("Synthetic")
            compose.runOnIdle { assertEquals(0, source.reads.get()) }
            compose.onNodeWithText("Allow once — exact search").performClick()
            compose.waitUntil(5000) { source.reads.get() == 1 }
            compose.onNodeWithText("Synthetic contact").assertExists()
            compose.onNodeWithText("Search names or numbers").assertDoesNotExist()
            compose.onNodeWithText("One-time exact search: Synthetic").assertExists()
            compose.runOnIdle { assertEquals("Synthetic", source.lastTerm.get()) }
            compose.onNodeWithText("Hide contacts and end review").performClick()
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
            compose.runOnIdle { assertEquals(1, source.reads.get()) }
            compose.onNodeWithText("Allow once — exact search").assertIsNotEnabled()
        }
    }

    private class SavedAuthority : NovaContactSavedAuthority {
        private val binding = "a".repeat(64)
        private val state = java.util.concurrent.atomic.AtomicReference(NovaContactsDurableConsent.Status.NO_SAVED_GRANT)
        override fun binding(space: SpaceContext) = binding.takeIf { space.spaceId == "primary" && space.current() }
        override fun status(space: SpaceContext, binding: String?) =
            if (space.current() && binding == this.binding) state.get() else NovaContactsDurableConsent.Status.UNAVAILABLE
        override fun decide(space: SpaceContext, binding: String?, allow: Boolean, current: () -> Boolean): Boolean {
            if (binding != this.binding || !space.current() || !current()) return false
            state.set(if (allow) NovaContactsDurableConsent.Status.ALLOW else NovaContactsDurableConsent.Status.DENY)
            return true
        }
    }

    @Test fun savedAlwaysRequiresNewExplicitExactSearchAndCanBeRevoked() {
        Fixture().use { f ->
            val source = Source(true)
            val authority = SavedAuthority()
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, { true }, source, authority) } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Always allow local exact searches").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Exact search for one-time access").performTextInput("Synthetic")
            compose.runOnIdle { assertEquals(0, source.reads.get()) }
            compose.onNodeWithText("Always allow local exact searches").performScrollTo().performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Synthetic contact").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Saved Always — local exact search").assertExists()
            compose.runOnIdle { assertEquals("Synthetic", source.lastTerm.get()); assertEquals(1, source.reads.get()) }
            compose.onNodeWithText("Hide contacts and end review").performScrollTo().performClick()
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
            compose.onNodeWithText("Exact search for one-time access").performTextInput("Different")
            compose.runOnIdle { assertEquals(1, source.reads.get()) }
            compose.onNodeWithText("Use saved Always access — exact search").performScrollTo().performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Synthetic contact").fetchSemanticsNodes().isNotEmpty() }
            compose.runOnIdle { assertEquals("Different", source.lastTerm.get()); assertEquals(2, source.reads.get()) }
            compose.onNodeWithText("Revoke saved Contacts access").performScrollTo().performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Saved Contacts access is revoked.").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Synthetic contact").assertDoesNotExist()
            compose.onNodeWithText("Use saved Always access — exact search").assertDoesNotExist()
            compose.runOnIdle { assertEquals(2, source.reads.get()) }
        }
    }

    @Test fun noAndroidGrantCannotRead() {
        Fixture().use { f ->
            val source = Source(false)
            compose.setContent { MaterialTheme { NovaContactDirectory(f.space, {}, { true }, source) } }
            compose.onNodeWithText("Request Android contacts permission").assertExists()
            compose.onNodeWithText("Review contacts in this foreground session").assertDoesNotExist()
            compose.runOnIdle { assertEquals(0, source.reads.get()) }
        }
    }
}
