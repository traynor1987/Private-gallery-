package uk.co.traynor.privategallery.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.traynor.privategallery.core.home2.NovaCoreAppBackup
import uk.co.traynor.privategallery.novaos2.HealthRecordCodec
import uk.co.traynor.privategallery.novaos2.HealthRecordStore
import uk.co.traynor.privategallery.novaos2.HealthRecords

class HealthArchivePolicyTest {
    @Test fun healthArchiveOptsIntoReaderThreeWhileEarlierReaderLabelsStayCompatible() {
        assertEquals(1, BackupPolicy.readerFor(setOf("preferences:nova_mind_v1")))
        assertEquals(2, BackupPolicy.readerFor(setOf("preferences:${NovaCoreAppBackup.namespaces.first()}")))
        assertEquals(3, BackupPolicy.readerFor(setOf("preferences:${HealthRecordStore.NAMESPACE}")))
        assertEquals(listOf("1.7.11.6", "1.7.38.7", "2.4.0"), (1..3).map(BackupPolicy::minimumVersion))
        assertEquals(listOf("1.7.*", "1.7.*", "2.*"), (1..3).map(BackupPolicy::maximumVersion))
    }

    @Test fun healthNamespaceValidatesOnlyPrimaryRecords() {
        val namespace = HealthRecordStore.NAMESPACE
        val key = HealthRecordStore.KEY
        val data = mapOf(key to HealthRecordCodec.encode(HealthRecords(goal = "Synthetic goal")))
        assertTrue(BackupPolicy.allowed(namespace, "primary"))
        assertFalse(BackupPolicy.allowed(namespace, "hidden"))
        assertFalse(namespace in BackupPolicy.exportPreferencesFor("primary", includeHealth = false))
        assertTrue(namespace in BackupPolicy.exportPreferencesFor("primary", includeHealth = true))
        assertThrows(IllegalArgumentException::class.java) { BackupPolicy.exportPreferencesFor("hidden", includeHealth = true) }
        PortablePreferenceSchema.validate(namespace, data, "primary")
        assertThrows(IllegalArgumentException::class.java) {
            PortablePreferenceSchema.validate(namespace, emptyMap(), "primary")
        }
        assertThrows(IllegalArgumentException::class.java) { PortablePreferenceSchema.validate(namespace, data, "hidden") }
        assertThrows(IllegalArgumentException::class.java) {
            PortablePreferenceSchema.validate(namespace, data + ("token" to "unexpected"), "primary")
        }
    }
}
