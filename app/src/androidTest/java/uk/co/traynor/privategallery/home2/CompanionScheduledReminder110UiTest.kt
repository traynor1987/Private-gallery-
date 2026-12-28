package uk.co.traynor.privategallery.home2

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy

/** Actual encrypted task store and scheduler under the existing isolated Primary
 * certification fixture. No due alarms, real owner data or provider calls. */
class CompanionScheduledReminder110UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun confirmedReminderCreatesOneDurableTaskAndUndoCancelsOnlyThatReminder() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "companion-scheduled-${UUID.randomUUID()}")
        val fixture = ReminderCertificationFixture(base, root)
        val isolated = fixture.context()
        val owner = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 41 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val zone = ZoneId.systemDefault()
                    val date = LocalDate.now().plusDays(2)
                    val unrelated = NovaTask(UUID.randomUUID().toString(), "Synthetic unrelated task")
                    val task = NovaTask(UUID.randomUUID().toString(), "Synthetic confirmed reminder",
                        due = date, remindAt = LocalTime.NOON, persistentReminder = true)
                    val library = NovaTaskLibrary(space)
                    checkNotNull(library.save(library.read(), listOf(unrelated)))
                    val consumed = AtomicBoolean(false)
                    val confirmedAt = SystemClock.elapsedRealtime()
                    compose.setContent {
                        MaterialTheme {
                            CompanionScheduledReminderReceipt(space, task, zone, confirmedAt, consumed,
                                authorized = { space.current() }, close = {})
                        }
                    }
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag("companion-reminder-undo").fetchSemanticsNodes().isNotEmpty()
                    }
                    assertTrue(consumed.get())
                    compose.onNodeWithTag("companion-reminder-receipt").assertIsDisplayed()
                    compose.onNodeWithText("Reminder saved and scheduled.", substring = true).assertIsDisplayed()
                    assertEquals(listOf(unrelated, task), library.read().tasks)
                    assertTrue(NovaReminders.hasTaskDeliveryEntry(space, task.id))
                    captureNovaSystem("nova-111-companion-real-reminder-receipt")
                    assertEquals(CompanionReminderPolicy.DeliveryState.SCHEDULED,
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id])
                    assertEquals(date.atTime(LocalTime.NOON).atZone(zone).toInstant(),
                        NovaReminders.nextScheduledAt(isolated, zone))
                    compose.onNodeWithTag("companion-reminder-undo").assertIsEnabled().performClick()
                    compose.waitUntil(10_000) { library.read().tasks == listOf(unrelated) &&
                        NovaReminders.nextScheduledAt(isolated, zone) == null }
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithText("Reminder undone.").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithTag("companion-reminder-done").assertIsDisplayed()
                    compose.onNodeWithTag("companion-reminder-undo").assertDoesNotExist()
                    assertFalse(NovaReminders.hasTaskDeliveryEntry(space, task.id))
                    assertTrue(NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] ==
                        CompanionReminderPolicy.DeliveryState.UNAVAILABLE ||
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] == null)
                }
            }
        } finally { fixture.close() }
    }

    @Test fun undoCannotDeleteEditedReminderAndRevocationRetiresReceipt() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "companion-edited-${UUID.randomUUID()}")
        val fixture = ReminderCertificationFixture(base, root)
        val isolated = fixture.context()
        val owner = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 41 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val date = LocalDate.now().plusDays(2)
                    val task = NovaTask(UUID.randomUUID().toString(), "Synthetic exact reminder",
                        due = date, remindAt = LocalTime.NOON, persistentReminder = true)
                    val library = NovaTaskLibrary(space)
                    val allowed = mutableStateOf(true)
                    val closed = AtomicBoolean(false)
                    val consumed = AtomicBoolean(false)
                    val confirmationTime = SystemClock.elapsedRealtime()
                    compose.setContent {
                        MaterialTheme {
                            CompanionScheduledReminderReceipt(space, task, ZoneId.systemDefault(),
                                confirmationTime, consumed,
                                authorized = { allowed.value && space.current() }, close = { closed.set(true) })
                        }
                    }
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag("companion-reminder-undo").fetchSemanticsNodes().isNotEmpty()
                    }
                    val edited = task.copy(title = "Synthetic edited title")
                    checkNotNull(library.save(library.read(), listOf(edited)))
                    compose.onNodeWithTag("companion-reminder-undo").performClick()
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithText("Undo unavailable:", substring = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    assertEquals(listOf(edited), library.read().tasks)
                    assertTrue(NovaReminders.hasTaskDeliveryEntry(space, task.id))
                    compose.runOnIdle { allowed.value = false }
                    compose.waitUntil(5_000) { closed.get() }
                    compose.onNodeWithTag("companion-reminder-receipt").assertDoesNotExist()
                    assertEquals(listOf(edited), library.read().tasks)
                    // Delete only our isolated disposable synthetic task through the authenticated fixture.
                    checkNotNull(library.save(library.read(), emptyList()))
                    NovaReminders.syncTasks(space, emptyList())
                    assertFalse(NovaReminders.hasTaskDeliveryEntry(space, task.id))
                }
            }
        } finally { fixture.close() }
    }

    @Test fun unreadableDeliveryIndexIsNotAbsence() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "companion-corrupt-index-${UUID.randomUUID()}")
        val fixture = ReminderCertificationFixture(base, root)
        val isolated = fixture.context()
        val owner = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 41 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val id = UUID.randomUUID().toString()
                    assertFalse(NovaReminders.hasTaskDeliveryEntry(space, id))
                    val index = File(isolated.noBackupFilesDir, "nova-core-reminders")
                    index.writeBytes(byteArrayOf(0, 1, 2))
                    assertTrue(runCatching { NovaReminders.hasTaskDeliveryEntry(space, id) }.isFailure)
                }
            }
        } finally { fixture.close() }
    }
}
