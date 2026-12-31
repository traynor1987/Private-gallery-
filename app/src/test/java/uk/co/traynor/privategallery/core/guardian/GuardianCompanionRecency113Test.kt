package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.assertEquals
import org.junit.Test

class GuardianCompanionRecency113Test {
    @Test fun bundledMessagesUseMessageTimeWhenArrivalTies() {
        val old = GuardianInboxRow("older", 10L, GuardianInboxSection.READY, 0L, arrivedAt = 30L)
        val newer = old.copy(id = "newer", time = 20L)
        val previousNotification = old.copy(id = "previous", time = 25L, arrivedAt = 29L)
        assertEquals(listOf("newer", "older", "previous"),
            listOf(old, previousNotification, newer).sortedWith(guardianCompanionRecencyOrder).map { it.id })
    }
}
