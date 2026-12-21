package uk.co.traynor.privategallery.novaos2

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.backup.BackupPolicy
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.NovaContactsDurableConsent.Status.*

/** Real AndroidKeyStore and encrypted app file, synthetic scope only. No Contacts provider or owner data. */
class NovaContactsDurableConsentAndroidTest {
    private class Fixture : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "contacts-durable-witness-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val key = ByteArray(32) { 31 }
        private val owner = Any()
        val access = EvidenceAccess.primary(context, owner, { owner }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)
        private val prefix = AndroidContactsDurableConsent.PREFIX +
            AndroidContactsDurableConsent.sha(space.storageScope().encodeToByteArray()) + "_"
        private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        fun aliases() = keyStore().aliases().toList().filter { it.startsWith(prefix) }
        fun file() = root.walkTopDown().single { it.isFile && it.name ==
            "prefs-${AndroidContactsDurableConsent.sha(AndroidContactsDurableConsent.NAMESPACE.encodeToByteArray())}.enc" }
        override fun close() {
            space.close(); access.close(); key.fill(0)
            val store = keyStore()
            store.aliases().toList().filter { it.startsWith(prefix) }.forEach(store::deleteEntry)
            root.deleteRecursively()
        }
    }

    @Test fun savedContactsGrantAndRevokeRejectReplayedEncryptedAppFile() = Fixture().use { f ->
        val binding = "a".repeat(64)
        val first = AndroidContactsDurableConsent(f.space)
        assertEquals(NO_SAVED_GRANT, first.status(binding))
        assertFalse(first.decide(binding, true, false) { true })
        assertTrue(first.decide(binding, true, true) { true })
        val firstAliases = f.aliases().toSet()
        assertEquals(1, firstAliases.size)
        val old = f.file().readBytes()
        try {
            SpaceContext(f.context, f.access).use { fresh ->
                val reopened = AndroidContactsDurableConsent(fresh)
                assertEquals(ALLOW, reopened.status(binding))
                assertEquals(UNAVAILABLE, reopened.status("b".repeat(64)))
                assertTrue(reopened.decide(null, false, true) { true })
                assertEquals(DENY, reopened.status(binding))
                assertEquals(1, f.aliases().size)
                assertTrue(f.aliases().none(firstAliases::contains))
                val denied = f.file().readBytes()
                try {
                    f.file().writeBytes(old)
                    assertEquals(UNAVAILABLE, AndroidContactsDurableConsent(fresh).status(binding))
                    assertFalse(AndroidContactsDurableConsent(fresh).decide(binding, true, true) { true })
                    f.file().writeBytes(denied)
                    assertEquals(DENY, AndroidContactsDurableConsent(fresh).status(binding))
                    assertTrue(f.file().delete())
                    assertEquals(UNAVAILABLE, AndroidContactsDurableConsent(fresh).status(binding))
                } finally { denied.fill(0) }
            }
        } finally { old.fill(0) }
        assertFalse(BackupPolicy.allowed(AndroidContactsDurableConsent.NAMESPACE, "primary"))
        assertFalse(BackupPolicy.allowed(AndroidContactsDurableConsent.NAMESPACE, "hidden"))
        Unit
    }

    @Test fun hiddenAndRetiredPrimaryCannotReopenSavedContactsGrant() = Fixture().use { f ->
        val saved = AndroidContactsDurableConsent(f.space)
        val binding = "a".repeat(64)
        assertTrue(saved.decide(binding, true, true) { true })
        f.space.close()
        assertEquals(UNAVAILABLE, saved.status(binding))
        assertFalse(saved.decide(binding, true, true) { true })
        val hidden = HiddenSession { android.os.SystemClock.elapsedRealtime() }
        assertTrue(hidden.complete(hidden.beginAuthentication(), ByteArray(32) { 14 }))
        try {
            EvidenceAccess.hidden(f.context, hidden) { true }.use { access ->
                SpaceContext(f.context, access).use { hiddenSpace ->
                    assertThrows(IllegalArgumentException::class.java) { AndroidContactsDurableConsent(hiddenSpace) }
                }
            }
        } finally { hidden.lock() }
        Unit
    }
}
