package uk.co.traynor.privategallery.core.home2

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.home2.NovaNote
import uk.co.traynor.privategallery.home2.NovaNotesDraft
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import uk.co.traynor.privategallery.home2.NovaNoteLinkedTaskRequest
import uk.co.traynor.privategallery.home2.NovaNoteLocalSummaryRequest
import uk.co.traynor.privategallery.home2.NovaTaskLibrary

class NovaNotesPresentation107Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class SpaceFixture(base: Context) : AutoCloseable {
        private val root = File(base.cacheDir, "notes-107-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "no-backup").apply { mkdirs() }
            override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
        }
        private val key = ByteArray(32) { 27 }
        private val identity = Any()
        private val gate = Any()
        val access = EvidenceAccess.primary(context, identity, { identity }, { true }, { key.copyOf() }, gate)
        override fun close() { access.close(); key.fill(0); root.deleteRecursively() }
    }

    @Test fun notesPalettePersistsEncryptedDraftAndRejectsStaleColourRevision() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val library = NovaNotesLibrary(space)
                val original = NovaNote("legacy-note", "Legacy note", "Private synthetic body")
                val saved = checkNotNull(library.save(library.read(), listOf(original)))
                assertEquals(NovaNoteColor.DEFAULT, library.read().notes.single().color)
                val draft = checkNotNull(library.writeDraft(library.readDraft(), original,
                    original.copy(color = NovaNoteColor.GREEN)))
                assertNotNull(library.save(saved, listOf(original.copy(color = NovaNoteColor.BLUE))))
                assertNull(library.finishDraft(draft, false))
                assertEquals(NovaNoteColor.BLUE, library.read().notes.single().color)
                assertEquals(NovaNoteColor.GREEN, library.readDraft().note?.color)
            }
            SpaceContext(f.context, f.access).use { space ->
                val library = NovaNotesLibrary(space)
                val recovered = library.readDraft()
                assertEquals(NovaNoteColor.GREEN, recovered.note?.color)
                val result = checkNotNull(library.finishDraft(recovered, delete = false, copyId = "colour-copy"))
                assertEquals(setOf(NovaNoteColor.BLUE, NovaNoteColor.GREEN), result.notes.map { it.color }.toSet())
                assertNull(library.readDraft().note)
                assertEquals(result.notes, library.read().notes)
            }
        }
    }

    @Test fun noteColourBackupSchemaAcceptsOnlyKnownIdsAndLegacyOmission() {
        fun portable(color: String?): Map<String, Any> {
            val note = JSONObject().put("id", "synthetic-note").put("title", "Synthetic")
                .put("body", "Test").put("pinned", false)
            if (color != null) note.put("color", color)
            val payload = JSONObject().put("notes", JSONArray().put(note)).toString()
            return mapOf("library" to JSONObject().put("revision", 1).put("json", payload).toString())
        }
        for (color in NovaNoteColor.entries.map { it.storageId } + listOf(null)) {
            NovaCoreAppBackup.validate(NovaCoreApp.NOTES.namespace, portable(color), "primary")
            NovaCoreAppBackup.validate(NovaCoreApp.NOTES.namespace, portable(color), "hidden")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NovaCoreAppBackup.validate(NovaCoreApp.NOTES.namespace, portable("arbitrary-color"), "primary")
        }
    }

    @Test fun listGridAndPaletteNeverSurfaceProtectedNotebookContents() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val library = NovaNotesLibrary(space)
                val visible = NovaNote("visible-note", "Visible synthetic note", "Ordinary", pinned = true)
                val secret = NovaNote("protected-note", "Protected synthetic title", "Private", notebook = "Locked")
                val saved = checkNotNull(library.save(library.read(), listOf(visible, secret)))
                assertNotNull(library.setNotebookProtected(saved, "Locked", true))
                compose.setContent { MaterialTheme { Box(Modifier.fillMaxSize()) { NovaNotesDraft(space, onBack = {}) } } }
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Visible synthetic note").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("notes-grid-view").assertIsSelected()
                compose.onNodeWithTag("notes-library-grid").assertExists()
                compose.onNodeWithText("Protected synthetic title").assertDoesNotExist()
                compose.onNodeWithTag("notes-list-view").performClick().assertIsSelected()
                compose.onNodeWithTag("notes-library-list").assertExists()
                compose.onNodeWithText("Protected synthetic title").assertDoesNotExist()
                compose.onNodeWithText("Visible synthetic note").performClick()
                compose.onNodeWithTag("note-color-blue").performScrollTo().performClick().assertIsSelected()
                compose.waitUntil(5_000) { library.readDraft().note?.color == NovaNoteColor.BLUE }
                // Isolate action delivery from the nested horizontal/vertical scroll coordinates.
                // The real Save button still invokes the existing credential-bound encrypted writer.
                assertTrue("Fixture authority must be current before Save", space.current())
                assertEquals(NovaNoteColor.DEFAULT, library.read().notes.find { it.id == visible.id }?.color)
                val save = compose.onNodeWithText("Save note").performScrollTo().assertIsEnabled()
                save.performSemanticsAction(SemanticsActions.OnClick) { click ->
                    assertTrue("Enabled Note Save action must be handled", click())
                }
                val failures = listOf("Draft was not saved. Keep Notes open and retry.",
                    "The saved note changed. Save your draft as a new note to keep both versions.",
                    "Could not save the note. The recovery draft is still available.")
                fun visibleFailure() = failures.firstOrNull {
                    compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
                }
                try {
                    compose.waitUntil(10_000) {
                        !space.current() || visibleFailure() != null ||
                            (library.read().notes.find { it.id == visible.id }?.color == NovaNoteColor.BLUE &&
                                library.readDraft().note == null)
                    }
                } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                    throw AssertionError("Note Save handled but durable colour/draft transition absent; " +
                        "authority=" + space.current() + "; editor=" +
                        compose.onAllNodesWithTag("nova-note-title").fetchSemanticsNodes().isNotEmpty() +
                        "; savedStatus=" + compose.onAllNodesWithText("Note saved").fetchSemanticsNodes().isNotEmpty(), timeout)
                }
                assertTrue("Fixture authority must remain current after Save", space.current())
                assertNull("Note Save rejected", visibleFailure())
                assertEquals(NovaNoteColor.BLUE, library.read().notes.find { it.id == visible.id }?.color)
                assertNull(library.readDraft().note)
                // The editor's title input contains the same text as its library card.
                // Wait for the successful encrypted save to retire the editor and restore
                // the selected library presentation, not merely for that shared text.
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("notes-library-list").fetchSemanticsNodes().size == 1 &&
                        compose.onAllNodesWithTag("nova-note-title").fetchSemanticsNodes().isEmpty() &&
                        compose.onAllNodesWithText("Note saved").fetchSemanticsNodes().size == 1
                }
                compose.onNodeWithTag("notes-list-view").assertIsSelected()
                compose.onNodeWithText("Visible synthetic note").assertExists()
                compose.onNodeWithText("Protected synthetic title").assertDoesNotExist()
                assertNull(library.readDraft().note)
                assertEquals(NovaNoteColor.BLUE, library.read().notes.find { it.id == visible.id }?.color)
                compose.onNodeWithTag("notes-grid-view").performClick().assertIsSelected()
                compose.onNodeWithTag("notes-library-grid").assertExists()
                compose.onNodeWithText("Protected synthetic title").assertDoesNotExist()
                assertEquals(NovaNoteColor.BLUE, library.read().notes.find { it.id == visible.id }?.color)
            }
        }
    }

    @Test fun linkedTaskRequiresExactSavedOrdinarySourceAndSingleCurrentRequest() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val notes = NovaNotesLibrary(space)
                val ordinary = NovaNote("ordinary-note", "Synthetic note", "Private synthetic body")
                val protected = NovaNote("protected-note", "Protected title", "Protected body", notebook = "Locked")
                val saved = checkNotNull(notes.save(notes.read(), listOf(ordinary, protected)))
                checkNotNull(notes.setNotebookProtected(saved, "Locked", true))
                assertNull(NovaNoteLinkedTaskRequest(space, protected).create("No access"))
                val spoiled = NovaNoteLinkedTaskRequest(space, ordinary)
                spoiled.retire()
                assertNull(spoiled.create("No access"))
                assertNull(NovaNoteLinkedTaskRequest(space, ordinary).create("   "))
                assertNull(NovaNoteLinkedTaskRequest(space, ordinary).create("x".repeat(201)))
                val stale = NovaNoteLinkedTaskRequest(space, ordinary)
                val changed = ordinary.copy(body = "New synthetic body")
                checkNotNull(notes.save(notes.read(), listOf(changed, protected)))
                assertNull(stale.create("No access"))
                assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                val draft = checkNotNull(notes.writeDraft(notes.readDraft(), changed, changed.copy(title = "Unsaved")))
                assertNull(NovaNoteLinkedTaskRequest(space, changed).create("No access"))
                checkNotNull(notes.discardDraft(draft))
                val request = NovaNoteLinkedTaskRequest(space, changed)
                val link = checkNotNull(request.create(" Owner entered title "))
                assertEquals(NovaCoreApp.TASKS, link.app)
                assertNull(request.create("Duplicate"))
                val task = NovaTaskLibrary(space).read().tasks.single()
                assertEquals(link.id, task.id)
                assertEquals(changed.id, task.noteId)
                assertEquals("Owner entered title", task.title)
                assertEquals("", task.description)
                assertEquals("", task.tags)
                assertNull(task.due)
                assertNull(task.remindAt)
                assertFalse(task.persistentReminder)
                assertEquals(changed, notes.read().notes.first())
                assertNull(notes.readDraft().note)
            }
            SpaceContext(f.context, f.access).use { space ->
                assertEquals("Owner entered title", NovaTaskLibrary(space).read().tasks.single().title)
            }
        }
    }

    @Test fun linkedTaskDialogRequiresOwnerEntryAndPersistsOnlyAfterConfirmation() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val notes = NovaNotesLibrary(space)
                val note = NovaNote("ordinary-note", "Visible synthetic note", "Do not copy synthetic contents")
                checkNotNull(notes.save(notes.read(), listOf(note)))
                compose.setContent { MaterialTheme { Box(Modifier.fillMaxSize()) { NovaNotesDraft(space, onBack = {}) } } }
                compose.waitUntil(10_000) { compose.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(note.title).performClick()
                val action = compose.onNodeWithTag("note-create-task").performScrollTo().assertIsEnabled()
                action.performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
                compose.onNodeWithTag("note-linked-task-title").assertExists()
                compose.onNodeWithTag("note-linked-task-confirm").assertIsNotEnabled()
                compose.onNodeWithTag("note-linked-task-title").performTextInput("Owner local action")
                assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                compose.onNodeWithText("Cancel").performClick()
                assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                compose.onNodeWithTag("note-create-task").performScrollTo()
                    .performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
                compose.onNodeWithTag("note-linked-task-title").performTextInput("Owner local action")
                compose.onNodeWithTag("note-linked-task-confirm").assertIsEnabled().performClick()
                compose.waitUntil(10_000) { NovaTaskLibrary(space).read().tasks.size == 1 }
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Linked task created").fetchSemanticsNodes().isNotEmpty() }
                val task = NovaTaskLibrary(space).read().tasks.single()
                assertEquals("Owner local action", task.title)
                assertEquals(note.id, task.noteId)
                assertEquals("", task.description)
                assertEquals(note, notes.read().notes.single())
            }
        }
    }

    @Test fun localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val notes = NovaNotesLibrary(space)
                val ordinary = NovaNote("summary-note", "Synthetic", "Exact first passage. Second passage. Third passage. Omitted.")
                val protected = NovaNote("protected-summary", "Locked title", "Never display", notebook = "Locked")
                val saved = checkNotNull(notes.save(notes.read(), listOf(ordinary, protected)))
                checkNotNull(notes.setNotebookProtected(saved, "Locked", true))
                assertNull(NovaNoteLocalSummaryRequest(space, protected).extract())
                val retired = NovaNoteLocalSummaryRequest(space, ordinary)
                retired.retire()
                assertNull(retired.extract())
                val stale = NovaNoteLocalSummaryRequest(space, ordinary)
                val changed = ordinary.copy(body = "Changed exact text")
                checkNotNull(notes.save(notes.read(), listOf(changed, protected)))
                assertNull(stale.extract())
                val draft = checkNotNull(notes.writeDraft(notes.readDraft(), changed, changed.copy(body = "Unsaved")))
                assertNull(NovaNoteLocalSummaryRequest(space, changed).extract())
                checkNotNull(notes.discardDraft(draft))
                val request = NovaNoteLocalSummaryRequest(space, changed)
                assertEquals(listOf("Changed exact text"), request.extract())
                assertNull(request.extract())
                request.retire()
                assertFalse(request.active())
                assertEquals(changed, notes.read().notes.first())
                assertNull(notes.readDraft().note)
                assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
            }
        }
    }

    @Test fun localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged() {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val notes = NovaNotesLibrary(space)
                val note = NovaNote("summary-note", "Visible synthetic note", "Exact first passage. Second passage. Third passage. Omitted.")
                checkNotNull(notes.save(notes.read(), listOf(note)))
                compose.setContent { MaterialTheme { Box(Modifier.fillMaxSize()) { NovaNotesDraft(space, onBack = {}) } } }
                compose.waitUntil(10_000) { compose.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(note.title).performClick()
                compose.onNodeWithTag("note-summary-passage-0").assertDoesNotExist()
                compose.onNodeWithTag("note-local-summary").performScrollTo().assertIsEnabled()
                    .performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("note-summary-passage-0").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("note-summary-passage-0").assertTextEquals("Exact first passage.")
                compose.onNodeWithTag("note-summary-passage-2").assertTextEquals("Third passage.")
                compose.onNodeWithTag("note-summary-passage-3").assertDoesNotExist()
                compose.onNodeWithText("Close summary").performClick()
                compose.onNodeWithTag("note-summary-passage-0").assertDoesNotExist()
                assertEquals(note, notes.read().notes.single())
                assertNull(notes.readDraft().note)
                assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
            }
        }
    }

    @Test fun localSummaryDismissesWhenSavedSourceChangesWhileVisible() =
        assertLocalSummaryRetires { _, notes, note ->
            checkNotNull(notes.save(notes.read(), listOf(note.copy(body = "Replaced exact text"))))
        }

    @Test fun localSummaryDismissesWhenNotebookProtectionChangesWhileVisible() =
        assertLocalSummaryRetires { _, notes, note ->
            checkNotNull(notes.setNotebookProtected(notes.read(), note.notebook, true))
        }

    @Test fun localSummaryDismissesWhenDraftAppearsWhileVisible() =
        assertLocalSummaryRetires { _, notes, note ->
            checkNotNull(notes.writeDraft(notes.readDraft(), note, note.copy(body = "Unpublished edit")))
        }

    @Test fun localSummaryDismissesWhenSpaceRetiresWhileVisible() =
        assertLocalSummaryRetires { fixture, _, _ -> fixture.access.close() }

    private fun assertLocalSummaryRetires(change: (SpaceFixture, NovaNotesLibrary, NovaNote) -> Unit) {
        SpaceFixture(compose.activity).use { f ->
            SpaceContext(f.context, f.access).use { space ->
                val note = NovaNote("summary-retire", "Visible local note", "Exact private passage.", notebook = "Ordinary")
                val notes = NovaNotesLibrary(space)
                checkNotNull(notes.save(notes.read(), listOf(note)))
                compose.setContent { MaterialTheme { Box(Modifier.fillMaxSize()) { NovaNotesDraft(space, onBack = {}) } } }
                compose.waitUntil(10_000) { compose.onAllNodesWithText(note.title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(note.title).performClick()
                compose.onNodeWithTag("note-local-summary").performScrollTo().assertIsEnabled()
                    .performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
                compose.waitUntil(10_000) { compose.onAllNodesWithTag("note-summary-passage-0").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("note-summary-passage-0").assertTextEquals("Exact private passage.")
                compose.onNodeWithText("Local extractive summary").assertExists()
                // Separate writer/Space wrapper: the original composable's remembered snapshot
                // stays unchanged, so the visible summary must recheck the durable source.
                SpaceContext(f.context, f.access).use { writer ->
                    change(f, NovaNotesLibrary(writer), note)
                }
                // The summary text and Android Dialog window semantics may retire in
                // separate frames; require both to disappear within the original deadline.
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("note-summary-passage-0").fetchSemanticsNodes().isEmpty() &&
                        compose.onAllNodesWithText("Local extractive summary").fetchSemanticsNodes().isEmpty()
                }
                compose.onNodeWithTag("note-summary-passage-0").assertDoesNotExist()
                compose.onNodeWithText("Local extractive summary").assertDoesNotExist()
            }
        }
    }
}
