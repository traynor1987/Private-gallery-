package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy.*
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.SpaceContext

class PrimaryMemoryLocalStoreTest {
    private class Fixture : AutoCloseable {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "memory-synthetic-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val key = ByteArray(32) { 31 }
        private val gate = Any()
        var identity: Any = Any()
        val hidden = HiddenSession { android.os.SystemClock.elapsedRealtime() }
        val primary = access()
        val space = SpaceContext(context, primary)
        val owner = UUID.randomUUID()
        val consent = UUID.randomUUID()
        val id = UUID.randomUUID()
        fun authority(generation: Long = 1L) = Authority(owner, Space.PRIMARY, generation, UUID.randomUUID(), consent, true)
        fun access(): EvidenceAccess {
            val captured = identity
            return EvidenceAccess.primary(context, captured, { identity }, { true }, { key.copyOf() }, gate)
        }
        override fun close() {
            space.close(); primary.close(); hidden.lock(); key.fill(0); root.deleteRecursively()
        }
    }

    @Test fun primary_only_explicit_storage_reopens_and_rejects_stale_writes() = Fixture().use { f ->
        val store = PrimaryMemoryLocalStore(f.space)
        val a = f.authority()
        val marker = "SYNTHETIC-memory-marker-choice"
        val entry = Entry(f.owner, Space.PRIMARY, 1L, f.id, 1L, Kind.OWNER_PREFERENCE, Operation.UPSERT, marker)
        val review = Review(a, entry, true)
        assertNull(store.read(a))
        assertNull(store.initialize(a, false))
        assertNull(store.initialize(Authority.disabled(f.owner, 1L), true))
        assertEquals(1L, checkNotNull(store.initialize(a, true)).revision)
        assertNull(store.initialize(a, true))
        SpaceContext(f.context, f.primary).use { reopened ->
            val other = PrimaryMemoryLocalStore(reopened)
            assertEquals(1L, checkNotNull(other.read(a)).revision)
            val saved = checkNotNull(store.apply(a, 1L, entry, review))
            assertEquals(Status.APPLIED, saved.status)
            assertEquals(2L, saved.revision)
            assertNull(other.apply(a, 1L, entry, review))
            val read = checkNotNull(other.read(a))
            assertEquals(entry, PrimaryMemoryPolicy.visibleEntry(read.state, a, f.id))
            assertNull(other.read(Authority.disabled(f.owner, 1L)))
            assertNull(other.read(Authority(f.owner, Space.PRIMARY, 1L, a.sessionRevision(), UUID.randomUUID(), true)))
            assertNull(other.read(Authority(f.owner, Space.HIDDEN, 1L, a.sessionRevision(), f.consent, true)))
        }
        assertTrue(f.root.walkTopDown().any { it.isFile && it.extension == "enc" })
        assertFalse(f.root.walkTopDown().filter { it.isFile }.any {
            it.readBytes().toString(Charsets.ISO_8859_1).contains(marker)
        })
        assertFalse(uk.co.traynor.privategallery.core.backup.BackupPolicy.allowed(PrimaryMemoryLocalStore.NAMESPACE, "primary"))
        assertFalse(uk.co.traynor.privategallery.core.backup.BackupPolicy.allowed(PrimaryMemoryLocalStore.NAMESPACE, "hidden"))
        f.space.close()
        f.identity = Any()
        assertNull(store.read(a))
        assertNull(store.apply(a, 2L, entry, review))
        f.access().use { access ->
            SpaceContext(f.context, access).use { space ->
                val reopened = PrimaryMemoryLocalStore(space)
                val newSession = f.authority()
                val recovered = checkNotNull(reopened.read(newSession))
                assertEquals(2L, recovered.revision)
                assertEquals(entry, PrimaryMemoryPolicy.visibleEntry(recovered.state, newSession, f.id))
                assertEquals(Status.DENIED, checkNotNull(reopened.apply(newSession, 2L, entry, review)).status)
                assertEquals(Status.APPLIED, checkNotNull(reopened.reset(newSession, 2L, ResetReview(newSession, 1L, true))).status)
                assertNull(reopened.read(newSession))
                val next = f.authority(2L)
                val reset = checkNotNull(reopened.read(next))
                assertEquals(3L, reset.revision)
                assertEquals(0, PrimaryMemoryPolicy.retainedCount(reset.state, next))
                assertFalse(reopened.revoke(next, 3L, false))
                assertTrue(reopened.revoke(next, 3L, true))
                assertNull(reopened.read(next))
                assertNull(reopened.initialize(a, true))
            }
        }
        assertTrue(f.hidden.complete(f.hidden.beginAuthentication(), ByteArray(32) { 19 }))
        EvidenceAccess.hidden(f.context, f.hidden) { true }.use { access ->
            SpaceContext(f.context, access).use { hidden ->
                assertThrows(IllegalArgumentException::class.java) { PrimaryMemoryLocalStore(hidden) }
            }
        }
        Unit // JUnit4 requires a void test method.
    }

    @Test fun malformed_encrypted_snapshot_is_not_reinitialized_or_overwritten() = Fixture().use { f ->
        val store = PrimaryMemoryLocalStore(f.space)
        val a = f.authority()
        assertNotNull(store.initialize(a, true))
        val prefs = f.space.getSharedPreferences(PrimaryMemoryLocalStore.NAMESPACE, Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putString("snapshot", "invalid").commit())
        assertNull(store.read(a))
        assertNull(store.initialize(a, true))
        val entry = Entry(f.owner, Space.PRIMARY, 1L, f.id, 1L, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic task")
        assertNull(store.apply(a, 1L, entry, Review(a, entry, true)))
        assertEquals("invalid", prefs.getString("snapshot", null))
    }

    @Test fun encrypted_replay_and_deletion_fail_closed_across_reopened_contexts() = Fixture().use { f ->
        val store = PrimaryMemoryLocalStore(f.space)
        val a = f.authority()
        val entry = Entry(f.owner, Space.PRIMARY, 1L, f.id, 1L, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic task")
        assertNotNull(store.initialize(a, true))
        val disk = f.root.walkTopDown().single { it.isFile && it.name.startsWith("prefs-") && it.extension == "enc" }
        val initial = disk.readBytes()
        assertEquals(Status.APPLIED, checkNotNull(store.apply(a, 1L, entry, Review(a, entry, true))).status)
        val latest = disk.readBytes()
        try {
            SpaceContext(f.context, f.primary).use { reopened ->
                val other = PrimaryMemoryLocalStore(reopened)
                disk.writeBytes(initial)
                assertNull(other.read(a))
                assertNull(other.apply(a, 1L, entry, Review(a, entry, true)))
                assertTrue(disk.delete())
                assertNull(other.initialize(a, true))
                assertNull(other.read(a))
                disk.writeBytes(latest)
                assertEquals(entry, PrimaryMemoryPolicy.visibleEntry(checkNotNull(other.read(a)).state, a, f.id))
                // A valid encrypted preference edit at the same revision is not the same snapshot.
                val different = Entry(f.owner, Space.PRIMARY, 1L, f.id, 1L, Kind.OWNER_TASK, Operation.UPSERT, "Different synthetic task")
                val alternative = PrimaryMemoryPolicy.apply(PrimaryMemoryPolicy.empty(f.owner), a, different, Review(a, different, true))
                val bytes = PrimaryMemoryPolicy.encodeStorage(alternative.state())
                try {
                    val prefs = reopened.getSharedPreferences(PrimaryMemoryLocalStore.NAMESPACE, Context.MODE_PRIVATE)
                    assertTrue(prefs.edit().putString("snapshot", java.util.Base64.getEncoder().encodeToString(bytes)).commit())
                    assertNull(other.read(a))
                } finally { bytes.fill(0) }
                disk.writeBytes(latest)
                assertTrue(other.revoke(a, 2L, true))
                disk.writeBytes(latest)
                assertNull(other.read(a))
                assertTrue(disk.delete())
                assertNull(other.initialize(a, true))
            }
        } finally { initial.fill(0); latest.fill(0) }
    }

    // Seed an existing record directly to simulate the first observation in a fresh process.
    private fun seedRetired(f: Fixture): File {
        val prefs = f.space.getSharedPreferences(PrimaryMemoryLocalStore.NAMESPACE, Context.MODE_PRIVATE)
        val bytes = PrimaryMemoryPolicy.encodeStorage(PrimaryMemoryPolicy.empty(f.owner))
        try {
            assertTrue(prefs.edit().putLong("revision", 2L).putBoolean("enabled", false)
                .putString("consent", f.consent.toString())
                .putString("snapshot", java.util.Base64.getEncoder().encodeToString(bytes)).commit())
        } finally { bytes.fill(0) }
        return f.root.walkTopDown().single { it.isFile && it.name.startsWith("prefs-") && it.extension == "enc" }
    }

    @Test fun first_observed_revocation_with_disabled_claim_cannot_be_deleted_and_reinitialized() = Fixture().use { f ->
        val disk = seedRetired(f)
        val store = PrimaryMemoryLocalStore(f.space)
        assertNull(store.read(Authority.disabled(f.owner, 1L)))
        assertTrue(disk.delete())
        assertNull(store.initialize(f.authority(), true))
    }

    @Test fun attempted_initialize_observes_revocation_before_refusing() = Fixture().use { f ->
        val disk = seedRetired(f)
        val store = PrimaryMemoryLocalStore(f.space)
        assertNull(store.initialize(f.authority(), true))
        assertTrue(disk.delete())
        assertNull(store.initialize(f.authority(), true))
    }

    @Test fun malformed_first_observation_blocks_reinitialization_after_deletion() = Fixture().use { f ->
        val prefs = f.space.getSharedPreferences(PrimaryMemoryLocalStore.NAMESPACE, Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putString("snapshot", "malformed").commit())
        val disk = f.root.walkTopDown().single { it.isFile && it.name.startsWith("prefs-") && it.extension == "enc" }
        val store = PrimaryMemoryLocalStore(f.space)
        assertNull(store.read(f.authority()))
        assertTrue(disk.delete())
        assertNull(store.initialize(f.authority(), true))
    }
}
