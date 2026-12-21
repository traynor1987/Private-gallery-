package uk.co.traynor.privategallery.intelligence

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore
import uk.co.traynor.privategallery.home2.NovaCalendarEvent
import uk.co.traynor.privategallery.home2.NovaCalendarLibrary
import uk.co.traynor.privategallery.home2.NovaEventRepeat
import uk.co.traynor.privategallery.home2.NovaNote
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import uk.co.traynor.privategallery.home2.NovaTaskLibrary

class IntelligenceWorkspaceTest {
    @Test fun readsAndWritesOriginalLibrariesAndRestoresEncryptedMemoryAfterReopen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(intelligenceDeviceReady(app))
        val root = File(app.cacheDir, "intelligence-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val day = LocalDate.of(2026, 11, 20)
        val zone = ZoneId.of("Europe/London")
        val id = UUID.randomUUID().toString()
        val privateText = "Synthetic private intelligence memory marker"
        val exchange = IntelligenceExchange(privateText, "An encrypted response")
        val memory = IntelligenceMemory(true, listOf(exchange))
        val identity = Any()
        val gate = Any()
        fun reopen() = EvidenceAccess.primary(isolated, identity, { identity }, { true }, { ByteArray(32) { 41 } }, gate)
        try {
            reopen().use { access ->
                SpaceContext(isolated, access).use { space ->
                    val workspace = IntelligenceWorkspace(space)
                    val events = NovaCalendarLibrary(space)
                    val event = NovaCalendarEvent(UUID.randomUUID().toString(), "Fixture appointment", "", day.plusDays(1),
                        LocalTime.of(11, 0), zone, 60, NovaEventRepeat.NONE, reminderMinutes = 30)
                    assertNotNull(events.save(events.read(), listOf(event)))
                    workspace.createTask(id, "Fixture task", day.plusDays(1))
                    workspace.createTask(id, "Duplicate task", day)
                    workspace.createNote(UUID.randomUUID().toString(), "Fixture note", "Synthetic")
                    val notes = NovaNotesLibrary(space)
                    val current = notes.read()
                    val privateNote = NovaNote(UUID.randomUUID().toString(), "Fixture confidential", "No preview", notebook = "Private")
                    assertNotNull(notes.save(current, current.notes + privateNote))
                    assertNotNull(notes.setNotebookProtected(notes.read(), "Private", true))
                    assertEquals("Fixture task", NovaTaskLibrary(space).read().tasks.single().title)
                    assertEquals(listOf("Fixture note", "Fixture appointment"), workspace.find("Fixture").map { it.second })
                    val tomorrow = workspace.agenda(day.plusDays(1), day.plusDays(2), zone, false)
                    assertTrue(tomorrow.tasks.single().contains("Fixture task"))
                    assertTrue(tomorrow.events.single().contains("Fixture appointment"))
                    assertTrue(tomorrow.reminders.single().contains("Fixture appointment"))
                    val assistant = workspace.assistantAgenda(day.plusDays(1), day.plusDays(2), zone, false)
                    assertTrue(assistant.tasks.isEmpty())
                    assertEquals(tomorrow.events, assistant.events)
                    assertEquals(tomorrow.reminders, assistant.reminders)
                    // Break the Tasks document deliberately: denied assistant routes must not even open it,
                    // whether an old restrictive receipt is absent/unavailable or explicitly recorded.
                    val taskPrefs = space.getSharedPreferences(NovaCoreApp.TASKS.namespace, Context.MODE_PRIVATE)
                    assertTrue(taskPrefs.edit().putString("library", "invalid-task-document").commit())
                    assertTrue(runCatching { workspace.agenda(day.plusDays(1), day.plusDays(2), zone, false) }.isFailure)
                    assertTrue(workspace.assistantAgenda(day.plusDays(1), day.plusDays(2), zone, false).tasks.isEmpty())
                    assertEquals(listOf("Fixture note", "Fixture appointment"), workspace.find("Fixture").map { it.second })
                    space.taskAssistantDenialReview().use { denial ->
                        assertEquals(CapabilityDenialStore.Status.UNAVAILABLE_DENY, denial.status())
                        assertEquals(CapabilityDenialStore.Status.RECORDED_DENY, denial.recordExplicitDeny())
                    }
                    assertTrue(IntelligenceWorkspace(space).assistantAgenda(day.plusDays(1), day.plusDays(2), zone, false).tasks.isEmpty())
                    assertEquals(listOf("Fixture note", "Fixture appointment"), IntelligenceWorkspace(space).find("Fixture").map { it.second })
                    workspace.saveMemory(memory)
                    assertTrue(runCatching { IntelligenceWorkspace(space) { false }.createTask(id, "Blocked", day) }.isFailure)
                }
            }
            val files = root.walkTopDown().filter(File::isFile).toList()
            assertTrue(files.any { it.extension == "enc" })
            assertFalse(files.any { it.readBytes().decodeToString().contains(privateText) })
            reopen().use { access ->
                SpaceContext(isolated, access).use { space ->
                    val restarted = IntelligenceWorkspace(space)
                    assertEquals(memory, restarted.memory())
                    restarted.saveMemory(IntelligenceMemory(false, emptyList()))
                    assertFalse(restarted.memory().enabled)
                }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun savedChatsAreIsolatedAndRemainManageableAfterReopen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(app.cacheDir, "chat-history-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(app) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val identity = Any()
        val gate = Any()
        val first = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        val fixture = listOf(IntelligenceExchange("Synthetic private chat marker", "First answer"))
        val other = listOf(IntelligenceExchange("Another question", "Second answer", cloud = true))
        fun session(block: (IntelligenceWorkspace) -> Unit) {
            EvidenceAccess.primary(isolated, identity, { identity }, { true }, { ByteArray(32) { 63 } }, gate).use { access ->
                SpaceContext(isolated, access).use { space ->
                    block(IntelligenceWorkspace(space))
                    assertTrue(runCatching { IntelligenceWorkspace(space) { false }.changeConversation(second, null) }.isFailure)
                }
            }
        }
        try {
            session { store ->
                store.saveMemory(IntelligenceMemory(true, fixture))
                store.changeConversation(first, fixture)
                store.changeConversation(second, other)
            }
            assertFalse(root.walkTopDown().filter(File::isFile).any {
                it.readBytes().decodeToString().contains(fixture.first().question)
            })
            session { store ->
                val all = store.conversations()
                assertEquals(listOf(second, first, "legacy"), all.map { it.id })
                assertEquals(other, all.first().exchanges)
                store.changeConversation(first, null)
                store.changeConversation("legacy", null)
            }
            session { store ->
                assertEquals(listOf(SavedConversation(second, other)), store.conversations())
                assertTrue(store.changeConversation(second, null).isEmpty())
            }
        } finally { root.deleteRecursively() }
    }
}
