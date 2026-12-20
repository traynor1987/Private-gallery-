package uk.co.traynor.privategallery

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.backup.BackupPolicy
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.hidden.HiddenSession
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.*
import uk.co.traynor.privategallery.ui.HiddenMediaScope

class HiddenSpaceAppsTest {
    private val base get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun sameRecordIdsStayIndependentAndHiddenHandlesRetireOnExpiry() {
        val root = File(base.cacheDir, "hidden-space-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "primary")
            override fun getNoBackupFilesDir() = File(root, "hidden")
        }
        var clock = 0L
        val session = HiddenSession { clock }
        val hiddenKey = ByteArray(32) { 38 }
        val primaryKey = ByteArray(32) { 72 }
        val identity = Any()
        assertTrue(session.complete(session.beginAuthentication(), hiddenKey.copyOf()))
        try {
            EvidenceAccess.primary(context, identity, { identity }, { true }, { primaryKey.copyOf() }, Any()).use { primary ->
                EvidenceAccess.hidden(context, session) { true }.use { hidden ->
                    SpaceContext(context, primary).use { p ->
                        SpaceContext(context, hidden).use { h ->
                            writeFixture(p, "primary marker")
                            writeFixture(h, "hidden marker")
                            assertFixture(p, "primary marker")
                            assertFixture(h, "hidden marker")
                            val primaryIds = PreviewData(p, null).allApps().map { it.id }
                            val hiddenIds = PreviewData(h, null).allApps().map { it.id }
                            val sharedIds = NovaCoreApp.entries.map { it.route } + listOf("photos", "camera", "downloads")
                            sharedIds.forEach { id ->
                                assertEquals("Primary drawer entry for $id", 1, primaryIds.count { it == id })
                                assertEquals("Hidden drawer entry for $id", 1, hiddenIds.count { it == id })
                            }
                            assertFalse("Tor cannot appear in Primary", "hidden-tor" in primaryIds)
                            assertTrue("Tor is available in Hidden", "hidden-tor" in hiddenIds)
                            assertTrue(root.walkTopDown().filter { it.isFile }.none {
                                it.readBytes().toString(Charsets.ISO_8859_1).contains("hidden marker")
                            })
                            // Build 106 deliberately supports owner-bound portable backups of these
                            // four apps. Keep the allowlist explicit and prove cross-space denial.
                            val portable = setOf(NovaCoreApp.NOTES, NovaCoreApp.TASKS, NovaCoreApp.CALENDAR, NovaCoreApp.CLIPBOARD)
                            assertEquals(portable, NovaCoreApp.entries.filter {
                                BackupPolicy.allowed(it.namespace, "hidden")
                            }.toSet())
                            assertOwnerBoundArchives(root)
                            session.onBackgroundAt(30_000L, clock)
                            clock = 30_001L
                            session.onForeground()
                            assertFalse(h.current())
                            assertTrue(runCatching { NovaNotesLibrary(h).read() }.isFailure)
                            assertFixture(p, "primary marker")
                        }
                    }
                }
            }
            assertTrue(session.complete(session.beginAuthentication(), hiddenKey.copyOf()))
            EvidenceAccess.hidden(context, session) { true }.use { hidden ->
                SpaceContext(context, hidden).use { assertFixture(it, "hidden marker") }
            }
        } finally {
            session.lock()
            hiddenKey.fill(0)
            primaryKey.fill(0)
            root.deleteRecursively()
        }
    }

    @Test fun downloadRemainsEncryptedAndDoesNotRetagAnExistingFile() {
        val root = File(base.cacheDir, "hidden-download-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) { override fun getNoBackupFilesDir() = root }
        val session = HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(session.complete(session.beginAuthentication(), ByteArray(32) { 11 }))
        try {
            val repository = HiddenRepository(context, session)
            val bytes = "private download fixture".encodeToByteArray()
            val file = repository.importMedia("document.txt", "text/plain", ByteArrayInputStream(bytes))
            val download = repository.importBrowserDownload("Hidden download.txt", "text/plain", ByteArrayInputStream(bytes))
            assertNotEquals(file.id, download.id)
            assertEquals(listOf(download.id), repository.items().filter(HiddenMediaScope.DOWNLOADS::includes).map { it.id })
            assertArrayEquals(bytes, repository.read(download.id))
            assertTrue(root.walkTopDown().filter { it.isFile }.none {
                it.readBytes().toString(Charsets.ISO_8859_1).contains("private download fixture")
            })
            session.lock()
            assertTrue(runCatching { repository.read(download.id) }.isFailure)
        } finally {
            session.lock()
            root.deleteRecursively()
        }
    }

    private fun assertOwnerBoundArchives(root: File) {
        val secret = "synthetic owner-bound archive recovery".toCharArray()
        try {
            uk.co.traynor.privategallery.core.backup.BackupFixture62(File(root, "portable-primary"), false, ByteArray(32) { 19 }).use { primary ->
                uk.co.traynor.privategallery.core.backup.BackupFixture62(File(root, "portable-hidden"), true, ByteArray(32) { 87 }).use { hidden ->
                    writeFixture(primary.coordinator.space, "primary archive marker")
                    writeFixture(hidden.coordinator.space, "hidden archive marker")
                    val primaryFile = File(root, "primary.archive")
                    val hiddenFile = File(root, "hidden.archive")
                    val primaryArchive = uk.co.traynor.privategallery.core.backup.BackupFile62(primaryFile)
                    val hiddenArchive = uk.co.traynor.privategallery.core.backup.BackupFile62(hiddenFile)
                    primary.coordinator.export(primaryArchive, secret.copyOf())
                    hidden.coordinator.export(hiddenArchive, secret.copyOf())
                    primary.coordinator.preview(primaryArchive, secret.copyOf()).close()
                    hidden.coordinator.preview(hiddenArchive, secret.copyOf()).close()
                    for ((destination, archive) in listOf(primary to hiddenArchive, hidden to primaryArchive)) {
                        val failure = runCatching {
                            destination.coordinator.preview(archive, secret.copyOf()).close()
                        }.exceptionOrNull()
                        assertEquals("This archive is not eligible for the current Space", failure?.message)
                    }
                    for (archive in listOf(primaryFile, hiddenFile)) {
                        val ciphertext = archive.readBytes().toString(Charsets.ISO_8859_1)
                        assertFalse(ciphertext.contains("primary archive marker"))
                        assertFalse(ciphertext.contains("hidden archive marker"))
                    }
                    assertFixture(primary.coordinator.space, "primary archive marker")
                    assertFixture(hidden.coordinator.space, "hidden archive marker")
                }
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    private fun writeFixture(space: SpaceContext, label: String) {
        val notes = NovaNotesLibrary(space)
        assertNotNull(notes.save(notes.read(), listOf(NovaNote("shared", label, label))))
        val tasks = NovaTaskLibrary(space)
        assertNotNull(tasks.save(tasks.read(), listOf(NovaTask("shared", label))))
        val calendar = NovaCalendarLibrary(space)
        assertNotNull(calendar.save(calendar.read(), listOf(
            NovaCalendarEvent("shared", label, label, LocalDate.of(2027, 1, 1),
                null, ZoneId.of("UTC"), 60, NovaEventRepeat.NONE),
        )))
        val clipboard = NovaClipboardLibrary(space)
        val now = Instant.now()
        assertNotNull(clipboard.save(clipboard.read(now), SnippetRetention.MANUAL,
            listOf(NovaSnippet("shared", label, label, "", false, false, now)), now))
    }

    private fun assertFixture(space: SpaceContext, label: String) {
        assertEquals(label, NovaNotesLibrary(space).read().notes.single().body)
        assertEquals(label, NovaTaskLibrary(space).read().tasks.single().title)
        assertEquals(label, NovaCalendarLibrary(space).read().events.single().title)
        assertEquals(label, NovaClipboardLibrary(space).read(Instant.now()).snippets.single().text)
    }
}
