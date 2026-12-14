package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeSmsTest {
    @Test fun inboundSimMetadataNeverGuessesWhenSourcesDisagree() {
        assertEquals(2, nativeSmsDeliveredSubscription(2, 2L))
        assertEquals(2, nativeSmsDeliveredSubscription(null, 2L))
        assertNull(nativeSmsDeliveredSubscription(2, 3L))
        assertNull(nativeSmsDeliveredSubscription(2, "2"))
        assertNull(nativeSmsDeliveredSubscription(Int.MAX_VALUE, null))
        assertNull(nativeSmsDeliveredSubscription(null, null))
    }

    @Test fun threadDiscoveryKeepsSimBucketsSeparateAndAdvancesByRows() {
        fun head(id: Long, sim: Int?) = NativeSmsThreadHead(NativeSmsThreadKey(5, sim), NativeSmsHistoryCursor(100, id))
        val rows = listOf(head(8, 1), head(7, 1), head(6, 2), head(5, null))

        assertEquals(NativeSmsThreadPage(listOf(rows[0], rows[2]), rows[2].latest), smsThreadDiscoveryPage(rows, 3))
        assertEquals(NativeSmsThreadPage(listOf(rows[0], rows[2], rows[3]), null), smsThreadDiscoveryPage(rows, 4))
        assertEquals(NativeSmsThreadPage(emptyList(), null), smsThreadDiscoveryPage(emptyList(), 3))
    }

    @Test fun historyCursorUsesTheLastVisibleRowWhenMessagesShareATimestamp() {
        val latest = NativeSmsRecord(12, 1, null, null, 200, 2, 1, 0)
        val rows = listOf(latest, latest.copy(id = 11), latest.copy(id = 10))

        assertEquals(NativeSmsHistoryPage(rows.take(2), NativeSmsHistoryCursor(200, 11)), smsHistoryPage(rows, 2))
        assertEquals(NativeSmsHistoryPage(rows, null), smsHistoryPage(rows, 3))
        assertEquals(NativeSmsHistoryPage(emptyList(), null), smsHistoryPage(emptyList(), 2))
    }

    @Test fun assemblesOnlyThePartsOfTheSameAddressInPlatformOrder() {
        val first = NativeSmsPart("+447700900001", "First ", 100L)
        val second = NativeSmsPart(first.sender, "and second.", 101L)

        assertEquals(IncomingNativeSms("+447700900001", "First and second.", 100L, 2),
            assembleIncomingSms(listOf(first, second), 2))
        assertNull(assembleIncomingSms(listOf(first, second.copy(sender = "+447700900002")), 2))
        assertNull(assembleIncomingSms(listOf(first, second.copy(body = null)), 2))
        assertNull(assembleIncomingSms(listOf(first.copy(sender = null)), 2))
        assertNull(assembleIncomingSms(emptyList(), null))
    }

    @Test fun deliveryWaitsForSubmissionAndEveryPart() {
        val start = SmsReceiptProgress("00", "00")
        val early = start.record(1, delivery = true, SmsReceiptState.ACCEPTED)
        assertEquals(SmsReceiptState.WAITING, early.delivery)
        val submitted = early.record(0, delivery = false, SmsReceiptState.ACCEPTED)
            .record(1, delivery = false, SmsReceiptState.ACCEPTED)
        assertEquals(SmsReceiptState.ACCEPTED, submitted.submission)
        assertEquals(SmsReceiptState.WAITING, submitted.delivery)
        val delivered = submitted.record(0, delivery = true, SmsReceiptState.ACCEPTED)
        assertEquals(SmsReceiptState.ACCEPTED, delivered.delivery)
        assertEquals(delivered, delivered.record(0, delivery = true, SmsReceiptState.FAILED))
        assertEquals(delivered, delivered.record(2, delivery = true, SmsReceiptState.FAILED))
    }

    @Test fun terminalFailuresAreKeptAndTemporaryCarrierReportsRemainUnconfirmed() {
        val failed = SmsReceiptProgress("00", "00").record(0, delivery = false, SmsReceiptState.FAILED)
        assertEquals(SmsReceiptState.FAILED, failed.submission)
        assertEquals(SmsReceiptState.FAILED, failed.delivery)
        assertEquals(failed, failed.record(0, delivery = false, SmsReceiptState.ACCEPTED))
        assertEquals(SmsReceiptState.ACCEPTED, smsCarrierState("3gpp", 0))
        assertEquals(SmsReceiptState.FAILED, smsCarrierState("3gpp", 64))
        assertNull(smsCarrierState("3gpp", 1))
        assertNull(smsCarrierState("3gpp", 32))
        assertNull(smsCarrierState("3gpp2", 2 shl 24))
        assertEquals(SmsReceiptState.FAILED, smsCarrierState("3gpp2", 3 shl 24))
        assertNull(smsCarrierState("unsupported", 0))
    }
}
