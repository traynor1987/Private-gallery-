package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Test Edition only: real encrypted task/index I/O, no alarm/notification or device reboot. */
@RunWith(AndroidJUnit4::class)
class NovaTaskReminderRestart107Test {
    @Test fun encryptedTaskSnoozeAndRecurrenceSurviveFreshAuthorityReopen() {
        assumeTrue(BuildConfig.NOVAOS_TEST_EDITION)
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(base.cacheDir,"task-reminder-reopen-${UUID.randomUUID()}")
        fun context()=object:ContextWrapper(base){
            override fun getApplicationContext():Context=this
            override fun getFilesDir()=File(root,"files").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"private").apply{mkdirs()}
        }
        val zone=ZoneId.systemDefault()
        val taskId=UUID.randomUUID().toString()
        val date=LocalDate.now(zone).minusDays(1)
        val time=LocalTime.NOON
        val original=NovaTask(id=taskId,title="Synthetic recurring reminder",due=date,
            repeat=NovaTaskRepeat.WEEKLY,remindAt=time,persistentReminder=true)
        try {
            val first=context()
            val owner=Any()
            var snoozedAt:Instant?=null
            EvidenceAccess.primary(first,owner,{owner},{true},{ByteArray(32){41}},Any()).use { access ->
                SpaceContext(first,access).use { space ->
                    val library=NovaTaskLibrary(space)
                    val saved=checkNotNull(library.save(library.read(),listOf(original)))
                    val current=saved.tasks.single()
                    NovaReminders.syncTasks(space,saved.tasks)
                    // Overdue persistent task is pending rather than re-armed for a past instant.
                    assertNull(NovaReminders.nextScheduledAt(first,zone))
                    assertEquals(CompanionReminderPolicy.DeliveryState.DUE, NovaReminders.taskDeliveryStates(space, listOf(current))[taskId])
                    val before=Instant.now()
                    assertTrue(NovaReminders.snoozeTask(space,current,15))
                    val after=Instant.now()
                    val next=checkNotNull(NovaReminders.nextScheduledAt(first,zone))
                    assertFalse(next.isBefore(before.plusSeconds(15*60)))
                    assertFalse(next.isAfter(after.plusSeconds(15*60)))
                    snoozedAt=next
                    assertFalse(NovaReminders.snoozeTask(space,current,15))
                    assertEquals(CompanionReminderPolicy.DeliveryState.SNOOZED, NovaReminders.taskDeliveryStates(space, listOf(current))[taskId])
                    assertEquals(current,library.read().tasks.single())
                }
            }
            val persistedSnooze=checkNotNull(snoozedAt)
            val index=File(root,"private/nova-core-reminders")
            assertTrue(index.isFile && index.length()>28)
            val persistedIndex=index.readBytes()
            // Re-open a new context and new Primary owner lease. The singleton scheduler
            // reads the device-local authenticated index from disk on every operation.
            val second=context()
            val otherOwner=Any()
            EvidenceAccess.primary(second,otherOwner,{otherOwner},{true},{ByteArray(32){41}},Any()).use { access ->
                SpaceContext(second,access).use { space ->
                    val library=NovaTaskLibrary(space)
                    val reopened=library.read()
                    val current=reopened.tasks.single()
                    assertEquals(taskId,current.id)
                    assertEquals(date,current.due)
                    assertEquals(time,current.remindAt)
                    assertFalse(current.completed)
                    assertTrue(current.persistentReminder)
                    assertEquals(persistedSnooze,NovaReminders.nextScheduledAt(second,zone))
                    NovaReminders.syncTasks(space,reopened.tasks)
                    assertEquals(persistedSnooze,NovaReminders.nextScheduledAt(second,zone))
                    assertArrayEquals(persistedIndex,index.readBytes())
                    assertEquals(CompanionReminderPolicy.DeliveryState.SNOOZED, NovaReminders.taskDeliveryStates(space, listOf(current))[taskId])
                    assertEquals(CompanionReminderPolicy.DeliveryState.UNAVAILABLE, NovaReminders.taskDeliveryStates(space, listOf(current.copy(remindAt=LocalTime.MIDNIGHT)))[taskId])
                    // Reopen/sync cannot reset the snooze or grant a duplicate one.
                    assertFalse(NovaReminders.snoozeTask(space,current,15))
                    val completed=checkNotNull(library.save(reopened,completeNovaTask(reopened.tasks,taskId,true)))
                    NovaReminders.syncTasks(space,completed.tasks)
                    assertEquals(2,completed.tasks.size)
                    val old=completed.tasks.single{it.id==taskId}
                    val next=completed.tasks.single{it.id!=taskId}
                    assertTrue(old.completed)
                    assertTrue(old.nextCreated)
                    assertFalse(next.completed)
                    assertTrue(next.persistentReminder)
                    assertEquals(mapOf(next.id to CompanionReminderPolicy.DeliveryState.SCHEDULED), NovaReminders.taskDeliveryStates(space, completed.tasks))
                    assertEquals(date.plusWeeks(1),next.due)
                    assertEquals(time,next.remindAt)
                    val expected=date.plusWeeks(1).atTime(time).atZone(zone).toInstant()
                    assertEquals(expected,NovaReminders.nextScheduledAt(second,zone))
                    assertFalse(NovaReminders.snoozeTask(space,current,15))
                    assertEquals(completed.tasks,completeNovaTask(library.read().tasks,taskId,true))
                    NovaReminders.syncTasks(space,library.read().tasks)
                    assertEquals(expected,NovaReminders.nextScheduledAt(second,zone))
                    assertEquals(2,library.read().tasks.size)
                }
            }
            persistedIndex.fill(0)
        } finally { root.deleteRecursively() }
    }
}
