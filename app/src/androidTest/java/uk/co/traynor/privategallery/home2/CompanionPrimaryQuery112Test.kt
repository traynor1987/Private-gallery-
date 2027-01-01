package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.companion.CompanionLocalData
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntent
import uk.co.traynor.privategallery.core.companion.CompanionLocalQuery
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** A real authenticated encrypted Primary record fixture. No alarms, provider,
 * actual owner records or Android calendar access. */
@RunWith(AndroidJUnit4::class)
class CompanionPrimaryQuery112Test {
    @Test fun scopedPrimaryRecordsRefreshAndProtectedNotesNeverLeaveTheirNotebook() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "synthetic-112-primary-$id")
        check(root.mkdir())
        val preferenceNames = mutableSetOf<String>()
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir(): File = File(root, "private").apply { mkdirs() }
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val unique = "synthetic-112-$id-$name"
                preferenceNames.add(unique)
                return base.getSharedPreferences(unique, mode)
            }
        }
        val owner = Any()
        var allowed = true
        val day = LocalDate.now()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { allowed }, { ByteArray(32) { 43 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val data = CompanionLocalData(isolated) { allowed && space.current() }
                    fun q(intent: CompanionLocalIntent) =
                        readCompanionPrimaryQuery(space, intent, data) { allowed && space.current() }.joinToString("\n")
                    val notes = NovaNotesLibrary(space)
                    val tasks = NovaTaskLibrary(space)
                    val calendar = NovaCalendarLibrary(space)
                    val publicNote = NovaNote(UUID.randomUUID().toString(), "Synthetic permitted note", "Synthetic note body")
                    val protectedNote = NovaNote(UUID.randomUUID().toString(), "Synthetic protected note", "Protected note body", notebook = "Private synthetic")
                    checkNotNull(notes.save(notes.read(), listOf(publicNote, protectedNote)))
                    checkNotNull(notes.setNotebookProtected(notes.read(), protectedNote.notebook, true))
                    val task = NovaTask(UUID.randomUUID().toString(), "Synthetic task due today", due = day)
                    val reminder = NovaTask(UUID.randomUUID().toString(), "Synthetic reminder today", due = day, remindAt = LocalTime.NOON)
                    val future = NovaTask(UUID.randomUUID().toString(), "Synthetic task tomorrow", due = day.plusDays(1))
                    checkNotNull(tasks.save(tasks.read(), listOf(task, reminder, future)))
                    val event = NovaCalendarEvent(UUID.randomUUID().toString(), "Synthetic event today", "", day, LocalTime.NOON,
                        ZoneId.systemDefault(), 30, NovaEventRepeat.NONE)
                    checkNotNull(calendar.save(calendar.read(), listOf(event)))
                    assertTrue(q(CompanionLocalIntent.TODAY).contains("access off"))
                    assertFalse(q(CompanionLocalIntent.TODAY).contains(task.title))
                    for (scope in listOf(CompanionLocalData.Access.TASKS, CompanionLocalData.Access.REMINDERS,
                        CompanionLocalData.Access.CALENDAR, CompanionLocalData.Access.NOTES)) data.set(scope, true)
                    val today = q(CompanionLocalIntent.TODAY)
                    assertTrue(today, today.contains(task.title) && today.contains(reminder.title) && today.contains(event.title))
                    assertFalse(today.contains(future.title))
                    val noteReply = q(CompanionLocalIntent.NOTES)
                    assertTrue(noteReply.contains(publicNote.title))
                    assertFalse(noteReply.contains(protectedNote.title) || noteReply.contains(publicNote.body))
                    // Exact cloud projection requires separate user review, but the
                    // encrypted record fixture proves protected notebooks are never selected.
                    fun domain(intent: CompanionLocalIntent, access: CompanionLocalData.Access) =
                        readCompanionDomainPayload(space, intent, data, access, "Summarise this domain") { allowed && space.current() }
                    val notesPayload = checkNotNull(domain(CompanionLocalIntent.NOTES, CompanionLocalData.Access.NOTES))
                    assertTrue(notesPayload.contains(publicNote.title) && notesPayload.contains(publicNote.body))
                    assertFalse(notesPayload.contains(protectedNote.title) || notesPayload.contains(protectedNote.body))
                    assertNull(domain(CompanionLocalIntent.NOTES, CompanionLocalData.Access.CALENDAR))
                    assertTrue(checkNotNull(domain(CompanionLocalIntent.CALENDAR, CompanionLocalData.Access.CALENDAR)).contains(event.title))
                    assertTrue(checkNotNull(domain(CompanionLocalIntent.REMINDERS, CompanionLocalData.Access.REMINDERS)).contains(reminder.title))
                    assertFalse(checkNotNull(domain(CompanionLocalIntent.REMINDERS, CompanionLocalData.Access.REMINDERS)).contains(task.title))
                    assertTrue(q(CompanionLocalIntent.TOMORROW).contains(future.title))
                    assertEquals(day.plusDays(1), companionDomainDay(CompanionLocalIntent.CALENDAR, "Analyse my calendar tomorrow", day))
                    assertEquals(day, companionDomainDay(CompanionLocalIntent.TOMORROW, "Analyse calendar today", day))
                    assertTrue(companionDomainDayQuery(CompanionLocalIntent.REMINDERS, "Analyse reminders tomorrow"))
                    val tomorrowCalendar = readCompanionPrimaryQuery(space, CompanionLocalIntent.CALENDAR, data,
                        "Analyse my calendar tomorrow") { allowed && space.current() }.joinToString("\n")
                    assertFalse(tomorrowCalendar.contains(event.title))
                    val tomorrowPayload = checkNotNull(readCompanionDomainPayload(space, CompanionLocalIntent.CALENDAR, data,
                        CompanionLocalData.Access.CALENDAR, "Analyse my calendar tomorrow") { allowed && space.current() })
                    assertFalse(tomorrowPayload.contains(event.title))
                    // Natural owner questions, not synthetic generic placeholders,
                    // select the exact enabled domain in the authenticated fixture.
                    val natural = "Can you summarise my reminders for tomorrow please?"
                    val intended = checkNotNull(CompanionLocalQuery.primaryDomainAiIntent(natural))
                    assertEquals(CompanionLocalIntent.REMINDERS, intended)
                    assertEquals(day.plusDays(1), companionDomainDay(intended, natural, day))
                    val naturalPayload = checkNotNull(readCompanionDomainPayload(space, intended, data,
                        CompanionLocalData.Access.REMINDERS, natural) { allowed && space.current() })
                    assertFalse(naturalPayload.contains(reminder.title) || naturalPayload.contains(task.title))
                    assertNull(readCompanionDomainPayload(space, intended, data,
                        CompanionLocalData.Access.NOTES, natural) { allowed && space.current() })
                    assertNull(readCompanionDomainPayload(space, CompanionLocalIntent.NOTES, data,
                        CompanionLocalData.Access.NOTES, "Summarise my notes offline") { allowed && space.current() })
                    assertNull(readCompanionDomainPayload(space, CompanionLocalIntent.NOTES, data,
                        CompanionLocalData.Access.NOTES, "Summarise my notes today") { allowed && space.current() })
                    val naturalNotes = "Give me an overview of my notes"
                    val notesIntent = checkNotNull(CompanionLocalQuery.primaryDomainAiIntent(naturalNotes))
                    val naturalNotesPayload = checkNotNull(readCompanionDomainPayload(space, notesIntent, data,
                        CompanionLocalData.Access.NOTES, naturalNotes) { allowed && space.current() })
                    assertTrue(naturalNotesPayload.contains(publicNote.body))
                    assertFalse(naturalNotesPayload.contains(protectedNote.body) || naturalNotesPayload.contains(protectedNote.title))
                    val changed = reminder.copy(title = "Synthetic changed reminder")
                    checkNotNull(tasks.save(tasks.read(), listOf(task, changed, future)))
                    val refresh = q(CompanionLocalIntent.REMINDERS)
                    assertTrue(refresh.contains(changed.title))
                    assertFalse(refresh.contains(reminder.title))
                    data.set(CompanionLocalData.Access.REMINDERS, false)
                    assertTrue(q(CompanionLocalIntent.REMINDERS).contains("access off"))
                    assertNull(domain(CompanionLocalIntent.REMINDERS, CompanionLocalData.Access.REMINDERS))
                    allowed = false
                    assertNull(domain(CompanionLocalIntent.NOTES, CompanionLocalData.Access.NOTES))
                    assertTrue(runCatching { q(CompanionLocalIntent.TODAY) }.isFailure)
                }
            }
        } finally {
            preferenceNames.forEach { base.deleteSharedPreferences(it) }
            check(root.deleteRecursively())
        }
    }
}
