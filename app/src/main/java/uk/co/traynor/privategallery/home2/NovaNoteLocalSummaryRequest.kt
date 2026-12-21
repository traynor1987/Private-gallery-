package uk.co.traynor.privategallery.home2

import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** One explicit local, non-persisted extraction of an exact ordinary saved note.
 * Never reads from a different space, sends provider data or creates an action.
 */
internal class NovaNoteLocalSummaryRequest(
    private val space: SpaceContext,
    private val expectedNote: NovaNote,
) {
    private val retired = AtomicBoolean(false)
    private val claimed = AtomicBoolean(false)

    fun retire() { retired.set(true) }

    fun active() = !retired.get() && space.current()
    fun matches(note: NovaNote?) = expectedNote == note

    /** Off-main: recheck saved source, notebook authority and absence of a draft. */
    fun sourceStillCurrent(): Boolean {
        if (!active()) return false
        return runCatching {
            val notes = NovaNotesLibrary(space)
            val snapshot = notes.read()
            snapshot.revision != null && // Exclude the unsaved legacy-draft fallback.
                snapshot.notes.singleOrNull { it.id == expectedNote.id } == expectedNote &&
                snapshot.requiredProtection(expectedNote).isEmpty() &&
                notes.readDraft().note == null && active()
        }.getOrDefault(false)
    }

    /** Off-main: authorization and exact source are checked before and after extraction. */
    fun extract(): List<String>? {
        if (!active() || !claimed.compareAndSet(false, true) || !sourceStillCurrent()) return null
        return runCatching { NovaNoteLocalExtract.passages(expectedNote.body) }.getOrNull()
            ?.takeIf { sourceStillCurrent() }
    }
}
