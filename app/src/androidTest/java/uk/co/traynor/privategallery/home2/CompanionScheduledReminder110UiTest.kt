package uk.co.traynor.privategallery.home2

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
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
                    assertEquals(listOf(unrelated, task), library.read().tasks)
                    assertEquals(CompanionReminderPolicy.DeliveryState.SCHEDULED,
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id])
                    assertEquals(date.atTime(LocalTime.NOON).atZone(zone).toInstant(),
                        NovaReminders.nextScheduledAt(isolated, zone))
                    compose.onNodeWithTag("companion-reminder-undo").assertIsEnabled().performClick()
                    compose.waitUntil(10_000) { library.read().tasks == listOf(unrelated) &&
                        NovaReminders.nextScheduledAt(isolated, zone) == null }
                    compose.onNodeWithTag("companion-reminder-done").assertIsDisplayed()
                    assertTrue(NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] ==
                        CompanionReminderPolicy.DeliveryState.UNAVAILABLE ||
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] == null)
                }
            }
        } finally { fixture.close() }
    }
}
