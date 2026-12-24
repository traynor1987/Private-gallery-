package uk.co.traynor.privategallery.home2

import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext

/**
 * One explicit local task creation from an exact already-saved ordinary note.
 * No note title, body, tags, attachment, or protected notebook content is copied.
 * No alarm / external provider / AI action is implicitly requested.
 */
internal class NovaNoteLinkedTaskRequest(
    private val space: SpaceContext,
    private val expectedNote: NovaNote,
) {
    private val id = UUID.randomUUID().toString()
    private val retired = AtomicBoolean(false)
    private val claimed = AtomicBoolean(false)

    fun retire() { retired.set(true) }

    private fun current() = !retired.get() && space.current()

    /** Background caller; a retired/consumed, changed, protected or unbound source fails closed. */
    fun create(confirmedTitle: String): NovaCoreLink.Record? {
        val title = confirmedTitle.trim()
        if (confirmedTitle.length > 200 || title.isBlank() || !current() ||
            !claimed.compareAndSet(false, true)) return null

        val notes = NovaNotesLibrary(space)
        fun exactOrdinarySavedSource(): Boolean {
            if (!current()) return false
            val snapshot = notes.read()
            return snapshot.notes.singleOrNull { it.id == expectedNote.id } == expectedNote &&
                snapshot.requiredProtection(expectedNote).isEmpty() &&
                notes.readDraft().note == null && current()
        }
        if (!exactOrdinarySavedSource()) return null

        val tasks = NovaTaskLibrary(space)
        val previous = tasks.read()
        if (previous.tasks.any { it.id == id } || !exactOrdinarySavedSource()) return null
        val task = NovaTask(id = id, title = title, noteId = expectedNote.id)
        // Existing encrypted revision-checked writer enforces Space authority and keeps all
        // other tasks. The note is never edited or exported by this operation.
        if (!current() || tasks.save(previous, previous.tasks + task) == null) return null
        return NovaCoreLink.Record(NovaCoreApp.TASKS, task.id).takeIf { current() }
    }
}
