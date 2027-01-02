package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CompanionFollowUpEpochTest {
    private val original = CompanionLocalData.Epoch(12, 30, 40, 2, null, 7,
        LocalDate.of(2027, 1, 2), true, true, mapOf("provider" to "same"), 9)
    @Test fun unrelatedArchiveAndNotificationChangesAreNotAuthorityChanges() {
        assertTrue(original.sameProtectionAs(original.copy(archive = 31, notifications = 41)))
    }
    @Test fun anyProtectionRevisionChangeRetiresThePriorReceipt() {
        assertFalse(original.sameProtectionAs(original.copy(permission = 13)))
        assertFalse(original.sameProtectionAs(original.copy(contextVisibility = 10)))
        assertFalse(original.sameProtectionAs(original.copy(latestMessageAllowed = false)))
        assertFalse(original.sameProtectionAs(original.copy(generation = 3)))
        assertFalse(original.sameProtectionAs(original.copy(paused = "active")))
        assertFalse(original.sameProtectionAs(original.copy(retainedDays = 1)))
        assertFalse(original.sameProtectionAs(original.copy(localDay = original.localDay.plusDays(1))))
        assertFalse(original.sameProtectionAs(original.copy(guardianAllowed = false)))
        assertFalse(original.sameProtectionAs(original.copy(providerRevisions = mapOf("provider" to "changed"))))
    }
}
