package uk.co.traynor.privategallery.novaos2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT

class StorageAssistantTest {
    @Test fun localAnswersKeepUnscannedFoldersAndEnumeratedFindingsDistinct() {
        assertEquals(StorageAdviceTopic.CAPACITY, storageAdviceTopic("How much free space is there?"))
        assertEquals(StorageAdviceTopic.CLEANUP, storageAdviceTopic("How much space can I free up?"))
        val topic = storageAdviceTopic("How many duplicate files are in here?")
        assertEquals(StorageAdviceTopic.DUPLICATES, topic)
        val before = storageLocalAdvice(checkNotNull(topic), StorageAdviceSnapshot(), Long::toString)
        assertTrue(before.startsWith("Review your Nova Files folder first."))
        val snapshot = StorageAdviceSnapshot(reviewed = 9, findings = mapOf(StorageFinding.DUPLICATE to 2))
        val after = storageLocalAdvice(topic, snapshot, Long::toString)
        assertTrue(after.startsWith("2 confirmed duplicates in the scanned folder."))
    }

    @Test fun cloudReviewContainsOnlyFixedTopicAndBoundedAggregateStorageValues() {
        val ownerQuestion = "Can I delete my PrivateJournal.zip? 77-SENSITIVE"
        val topic = checkNotNull(storageAdviceTopic(ownerQuestion))
        val snapshot = StorageAdviceSnapshot(
            total = Long.MAX_VALUE,
            used = Long.MAX_VALUE,
            available = Long.MAX_VALUE,
            reviewed = 2_000,
            findings = StorageFinding.entries.associateWith { 2_000 },
            selected = 2_000,
            selectedBytes = Long.MAX_VALUE,
            scanLimited = true,
        )
        val prompt = storageCloudPrompt(topic, snapshot)
        assertTrue(prompt.contains("Topic: archives"))
        assertTrue(prompt.contains("scan reached a listing or comparison limit"))
        assertFalse(prompt.contains("PrivateJournal"))
        assertFalse(prompt.contains("77-SENSITIVE"))
        assertTrue(prompt.length <= ASSISTANT_QUESTION_LIMIT)
    }
}
