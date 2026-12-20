package uk.co.traynor.privategallery.home2

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class NovaTaskImportantViewTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test fun importantShowsAllPendingHighPriorityTasksRegardlessOfDueDate() {
        val dates = listOf(null, today.minusDays(1), today, today.plusDays(1))
        for (date in dates) {
            for (priority in NovaTaskPriority.entries) {
                for (completed in listOf(false, true)) {
                    val task = NovaTask("task", "Task", due = date, priority = priority, completed = completed)
                    assertEquals("Priority $priority completion $completed date $date",
                        !completed && priority == NovaTaskPriority.HIGH,
                        NovaTaskView.IMPORTANT.includes(task, today))
                }
            }
        }
    }

    @Test fun completionAndReopeningImmediatelyRetireAndRestoreImportantTask() {
        val original = listOf(NovaTask("task", "Reminder", priority = NovaTaskPriority.HIGH, due = today))
        assertTrue(NovaTaskView.IMPORTANT.includes(original.single(), today))
        val done = completeNovaTask(original, "task", completed = true)
        assertFalse(NovaTaskView.IMPORTANT.includes(done.single(), today))
        assertTrue(NovaTaskView.COMPLETED.includes(done.single(), today))
        val reopened = completeNovaTask(done, "task", completed = false)
        assertTrue(NovaTaskView.IMPORTANT.includes(reopened.single(), today))
    }

    @Test fun originalTabOrderAndFiltersArePreserved() {
        assertEquals(listOf("TODAY", "UPCOMING", "ALL", "COMPLETED", "PROJECTS"),
            NovaTaskView.entries.take(5).map { it.name })
        assertEquals("Important", NovaTaskView.entries.last().label)
        val overdue = NovaTask("overdue", "Overdue", project = "Work",
            due = today.minusDays(1), priority = NovaTaskPriority.HIGH)
        assertTrue(NovaTaskView.TODAY.includes(overdue, today))
        assertFalse(NovaTaskView.UPCOMING.includes(overdue, today))
        assertTrue(NovaTaskView.ALL.includes(overdue, today))
        assertTrue(NovaTaskView.PROJECTS.includes(overdue, today))
        assertFalse(NovaTaskView.COMPLETED.includes(overdue, today))
        assertTrue(NovaTaskView.IMPORTANT.includes(overdue, today))
    }
}
