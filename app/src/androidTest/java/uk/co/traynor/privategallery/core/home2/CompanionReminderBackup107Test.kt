package uk.co.traynor.privategallery.core.home2

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import uk.co.traynor.privategallery.core.backup.PortablePreferenceSchema

class CompanionReminderBackup107Test {
    private fun task() = JSONObject().put("id", "synthetic").put("title", "Synthetic task")
        .put("description", "").put("project", "").put("due", "2026-12-20")
        .put("priority", "NONE").put("completed", false).put("remindAt", "12:00")

    private fun archive(task: JSONObject): Map<String, Any> =
        mapOf("library" to JSONObject().put("revision", 1)
            .put("json", JSONObject().put("tasks", JSONArray().put(task)).toString()).toString())

    @Test fun existingAndNewPrimaryTasksValidateAndPortableSnapshotPreservesOptIn() {
        val namespace = NovaCoreApp.TASKS.namespace
        val old = archive(task())
        PortablePreferenceSchema.validate(namespace, old, "primary")
        PortablePreferenceSchema.validate(namespace, old, "hidden")
        val optedIn = archive(task().put("persistentReminder", true))
        PortablePreferenceSchema.validate(namespace, optedIn, "primary")
        assertEquals(optedIn, NovaCoreAppBackup.portableAt(namespace, optedIn, "primary", Instant.EPOCH))
    }

    @Test fun persistentReminderMustBePrimaryBooleanWithDueDateAndTime() {
        val namespace = NovaCoreApp.TASKS.namespace
        assertThrows(IllegalArgumentException::class.java) {
            PortablePreferenceSchema.validate(namespace, archive(task().put("persistentReminder", true)), "hidden")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PortablePreferenceSchema.validate(namespace, archive(task().put("persistentReminder", "true")), "primary")
        }
        assertThrows(IllegalArgumentException::class.java) {
            val malformed = task().put("persistentReminder", true)
            malformed.remove("remindAt")
            PortablePreferenceSchema.validate(namespace, archive(malformed), "primary")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PortablePreferenceSchema.validate(namespace, archive(task().put("persistentReminder", true).put("due", "")), "primary")
        }
    }
}
