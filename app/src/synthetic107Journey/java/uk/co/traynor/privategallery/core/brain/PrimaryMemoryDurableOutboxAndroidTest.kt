package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy.*

class PrimaryMemoryDurableOutboxAndroidTest {
    private class Fixture : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "memory-outbox-witness-synthetic-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val key = ByteArray(32) { 23 }
        private val identity = Any()
        private val gate = Any()
        val access = EvidenceAccess.primary(context, identity, { identity }, { true }, { key.copyOf() }, gate)
        val space = SpaceContext(context, access)
        val owner = UUID.randomUUID()
        val consent = UUID.randomUUID()
        val stream = UUID.randomUUID()
        val id = UUID.randomUUID()
        val marker = "SYNTHETIC-memory-outbox-private-marker"
        private fun hash(text: String) = MessageDigest.getInstance("SHA-256")
            .digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        private val prefix = AndroidPrimaryMemoryOutboxWitness.PREFIX + hash(space.storageScope()) + "_"
        fun file() = root.walkTopDown().single { it.isFile &&
            it.name == "prefs-${hash(AndroidPrimaryMemoryOutboxWitness.NAMESPACE)}.enc" }
        private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        fun aliases() = store().aliases().toList().filter { it.startsWith(prefix) }
        fun authority() = Authority(owner, Space.PRIMARY, 1, UUID.randomUUID(), consent, true)
        fun session(a: Authority, ack: Long, local: Long): PrimaryMemorySyncPolicy.Session {
            val entry = Entry(owner, Space.PRIMARY, 1, id, 1, Kind.OWNER_TASK, Operation.UPSERT, marker)
            val state = PrimaryMemoryPolicy.apply(PrimaryMemoryPolicy.empty(owner), a, entry, Review(a, entry, true)).state()
            val cursor = PrimaryMemorySyncPolicy.Cursor(stream, 1, ack)
            return PrimaryMemorySyncPolicy.Session(a, cursor).also {
                assertTrue(it.stage(a, state, local, PrimaryMemorySyncPolicy.Review(a, state, local, cursor, true),
                    SecretKeySpec(ByteArray(32) { 19 }, "AES")))
            }
        }
        override fun close() {
            space.close(); access.close(); key.fill(0)
            val keystore = store()
            keystore.aliases().toList().filter { it.startsWith(prefix) }.forEach(keystore::deleteEntry)
            root.deleteRecursively()
        }
    }

    @Test fun actualAndroidKeyStoreWitnessRejectsOldEncryptedOutboxAfterReopen() = Fixture().use { f ->
        val a = f.authority()
        val reviewed = f.session(a, 0, 2)
        val pending = checkNotNull(reviewed.retry(a, 2))
        val outbox = AndroidPrimaryMemoryOutboxWitness(f.space).outbox()
        assertFalse(outbox.stage(a, reviewed, 2, false))
        assertTrue(outbox.stage(a, reviewed, 2, true))
        assertEquals(1, f.aliases().size)
        val firstAliases = f.aliases().toSet()
        val firstBytes = f.file().readBytes()
        val nextSession = f.authority()
        SpaceContext(f.context, f.access).use { fresh ->
            val reopened = AndroidPrimaryMemoryOutboxWitness(fresh).outbox()
            assertNull(reopened.pending(nextSession, 2, false))
            assertEquals(pending, reopened.pending(nextSession, 2, true))
            assertTrue(reopened.acknowledge(nextSession, 2,
                PrimaryMemorySyncPolicy.Receipt(pending.cursor(), pending.digest(), "active"), true))
            assertEquals(1, f.aliases().size)
            assertTrue(f.aliases().none(firstAliases::contains))
            val ackBytes = f.file().readBytes()
            try {
                f.file().writeBytes(firstBytes)
                assertNull(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().pending(nextSession, 2, true))
                f.file().writeBytes(ackBytes)
                val second = f.session(nextSession, 1, 3)
                assertTrue(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().stage(nextSession, second, 3, true))
                val secondBytes = f.file().readBytes()
                try {
                    assertTrue(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().revoke(nextSession, true))
                    val terminalBytes = f.file().readBytes()
                    try {
                        assertNull(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().pending(nextSession, 3, true))
                        assertEquals(f.stream, AndroidPrimaryMemoryOutboxWitness(fresh).outbox().revocationCandidate(nextSession, true))
                        f.file().writeBytes(secondBytes)
                        assertNull(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().pending(nextSession, 3, true))
                        f.file().writeBytes(terminalBytes)
                        assertEquals(f.stream, AndroidPrimaryMemoryOutboxWitness(fresh).outbox().revocationCandidate(nextSession, true))
                        assertFalse(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().stage(nextSession, second, 3, true))
                        assertTrue(f.file().delete())
                        assertFalse(AndroidPrimaryMemoryOutboxWitness(fresh).outbox().stage(a, reviewed, 2, true))
                    } finally { terminalBytes.fill(0) }
                } finally { secondBytes.fill(0) }
            } finally { ackBytes.fill(0) }
        }
        firstBytes.fill(0)
        assertFalse(f.root.walkTopDown().filter { it.isFile }.any {
            it.readBytes().toString(Charsets.ISO_8859_1).contains(f.marker)
        })
        assertFalse(uk.co.traynor.privategallery.core.backup.BackupPolicy.allowed(
            AndroidPrimaryMemoryOutboxWitness.NAMESPACE, "primary"))
        assertFalse(uk.co.traynor.privategallery.core.backup.BackupPolicy.allowed(
            AndroidPrimaryMemoryOutboxWitness.NAMESPACE, "hidden"))
        Unit
    }

    @Test fun retiredSpaceAndHiddenSpaceCannotUseWitness() = Fixture().use { f ->
        val a = f.authority()
        val session = f.session(a, 0, 2)
        val outbox = AndroidPrimaryMemoryOutboxWitness(f.space).outbox()
        assertTrue(outbox.stage(a, session, 2, true))
        f.space.close()
        assertNull(outbox.pending(a, 2, true))
        assertFalse(outbox.revoke(a, true))
        val hidden = HiddenSession { android.os.SystemClock.elapsedRealtime() }
        assertTrue(hidden.complete(hidden.beginAuthentication(), ByteArray(32) { 5 }))
        try {
            EvidenceAccess.hidden(f.context, hidden) { true }.use { access ->
                SpaceContext(f.context, access).use { space ->
                    assertThrows(IllegalArgumentException::class.java) { AndroidPrimaryMemoryOutboxWitness(space) }
                }
            }
        } finally { hidden.lock() }
        Unit
    }
}
