package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec

class NativeMmsTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun writesTheMmsSendRequestHeadersAndTheExactReviewedUtf8Text() {
        val pdu = encodeNativeMmsSendRequest("nova-1", listOf("+447700900001"), "Hi", emptyList(), 1024)
        val expected = hex("""
            8c 80 98 6e 6f 76 61 2d 31 00 8d 92 89 01 81
            97 2b 34 34 37 37 30 30 39 30 30 30 30 31 2f 54 59 50 45 3d 50 4c 4d 4e 00
            84 a3 01 1b 02 0d 74 65 78 74 2f 70 6c 61 69 6e 00 81 ea
            8e 6d 65 73 73 61 67 65 2e 74 78 74 00 48 69
        """)
        assertArrayEquals(expected, pdu)
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-1", listOf("+447700900001"), "Hi", emptyList(), pdu.size - 1)
        }
        assertArrayEquals("${'£'}".encodeToByteArray(), encodeNativeMmsSendRequest(
            "nova-2", listOf("+447700900001"), "${'£'}", emptyList(), 1024,
        ).takeLast(2).toByteArray())
    }

    @Test fun writesTheSelectedImageAndRejectsMislabeledOrUnaddressedDrafts() {
        val jpg = hex("ff d8 ff e0 00 10 ff d9")
        val recipients = listOf("+447700900001", "+447700900002")
        val pdu = encodeNativeMmsSendRequest("nova-image", recipients, "", listOf(NativeMmsImage(NativeMmsImageType.JPEG, jpg)), 1024)
        assertArrayEquals(jpg, pdu.takeLast(jpg.size).toByteArray())
        val headers = pdu.decodeToString()
        for (number in recipients) assertTrue(headers.contains("$number/TYPE=PLMN"))
        assertTrue(headers.contains("image/jpeg"))
        assertTrue(headers.contains("image-1.jpg"))
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-image", recipients, "", listOf(NativeMmsImage(NativeMmsImageType.PNG, jpg)), 1024)
        }
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-image", emptyList(), "Hi", emptyList(), 1024)
        }
    }

    @Test fun parsesOnlyACompleteCarrierNotificationWithAnEligibleLocation() {
        val fixture = notice("http://mmsc.example/number")
        val parsed = checkNotNull(NativeMmsNotice.parse(fixture))
        assertEquals("fixture-1", parsed.transactionId)
        assertEquals("mmsc.example", parsed.contentLocation.host)
        assertEquals(300L, parsed.messageBytes)
        assertEquals(600L, parsed.availableSeconds)
        assertTrue(parsed.isCurrent(5_000, 604_999))
        assertFalse(parsed.isCurrent(5_000, 605_000))
        assertFalse(parsed.isCurrent(5_000, 4_999))
        assertFalse(parsed.toString().contains("mmsc.example"))

        assertNull(NativeMmsNotice.parse(fixture.copyOf(fixture.size - 1)))
        assertNull(NativeMmsNotice.parse(fixture + hex("8e 01 01")))
        assertNull(NativeMmsNotice.parse(fixture + hex("84 80")))
        assertNull(NativeMmsNotice.parse(notice("file:///private/image.jpg")))
        assertNull(NativeMmsNotice.parse(notice("http://customer@mmsc.example/path")))
        assertNull(NativeMmsNotice.parse(notice("http://mmsc.example/path#unreviewed")))
        assertNull(NativeMmsNotice.parse(fixture.copyOf().apply { this[1] = 0x84.toByte() }))
    }

    @Test fun paginatesInProviderSecondsAndKeepsUnknownSimSeparate() {
        val (selection, args) = NativeMmsHistoryScope(7L, 123).selection(NativeMmsCursor(990, 11))
        assertTrue(selection.contains("thread_id = ? AND sub_id = ? AND m_type IN (128,130,132)"))
        assertTrue(selection.endsWith("(date < ? OR (date = ? AND _id < ?))"))
        assertArrayEquals(arrayOf("7", "123", "990", "990", "11"), args)
        val (unknown, unknownArgs) = NativeMmsHistoryScope(7L, null).selection()
        assertTrue(unknown.contains("(sub_id IS NULL OR sub_id < 0 OR sub_id = ?)"))
        assertArrayEquals(arrayOf("7", Int.MAX_VALUE.toString()), unknownArgs)

        val newer = NativeMmsRecord(NativeMmsCursor(990, 12), 1, NativeMmsKind.RETRIEVED, 100L)
        val older = newer.copy(key = NativeMmsCursor(990, 11))
        assertEquals(NativeMmsPage(listOf(newer), newer.key), nativeMmsPage(listOf(newer, older), 1))
        assertNull(nativeMmsPage(listOf(newer), 1).next)
    }

    @Test fun retrievesExactAttachmentRangesAndPreservesRecipientRoles() {
        val fixture = retrieved()
        val result = decodeNativeMmsRetrieve(fixture, fixture.size) as NativeMmsRetrieve.Message
        assertEquals("carrier-retrieved-1", result.messageId)
        assertEquals("+447700900000/TYPE=PLMN", result.recipients.from)
        assertEquals(listOf("+447700900001/TYPE=PLMN"), result.recipients.to)
        assertEquals(listOf("+447700900002/TYPE=PLMN"), result.recipients.cc)
        assertEquals(listOf("+447700900003/TYPE=PLMN"), result.recipients.bcc)
        assertEquals("Fixture subject", result.subject)
        assertEquals("<view>", result.rootPart)
        assertEquals(listOf("text/plain", "image/png"), result.parts.map { it.mediaType })
        assertEquals("image.png", result.parts.last().contentLocation)
        assertArrayEquals(PNG, body(fixture, result.parts.last()))
        assertArrayEquals("Private fictional text".encodeToByteArray(), body(fixture, result.parts.first()))
        assertNull(decodeNativeMmsRetrieve(fixture.copyOf(fixture.size - 1), fixture.size))
        assertNull(decodeNativeMmsRetrieve(fixture, fixture.size - 1))
        assertNull(decodeNativeMmsRetrieve(fixture + byteArrayOf(0), MAX_NATIVE_MMS_PDU_BYTES))
        assertNull(decodeNativeMmsRetrieve(retrieved(count = 33), MAX_NATIVE_MMS_PDU_BYTES))
        assertEquals(NativeMmsRetrieve.CarrierFailure(0xc0),
            decodeNativeMmsRetrieve(hex("8c 84 8d 92 85 01 01 99 c0"), 100))
    }

    @Test fun retainedMmsSurvivesReopenKeepsSimsSeparateAndDeduplicatesCarrierRetries() {
        val root = File(temporaryFolder.root, "journal")
        val keys = NativeMmsInboxKeyset(SecretKeySpec(ByteArray(32) { 12 }, "HmacSHA256"),
            SecretKeySpec(ByteArray(32) { 21 }, "AES"))
        val incoming = checkNotNull(NativeMmsNotice.parse(notice("https://mmsc.example/test-route")))
        val initial = retrieved()
        val first = NativeMmsInboxJournal(root) { keys }.retain(42, incoming, initial) { true } as NativeMmsIntake.Staged
        assertEquals(NativeMmsStageStatus.STORED, first.status)
        Files.move(File(root, "${first.key}.enc").toPath(), File(root, "${first.key}.pending").toPath())
        val reopened = NativeMmsInboxJournal(root) { keys }
        assertEquals(listOf(NativeMmsPendingRecord(first.key, NativeMmsStageStatus.STORED)), reopened.pending(42) { true })
        assertFalse(File(root, "${first.key}.pending").exists())
        assertEquals(emptyList<NativeMmsPendingRecord>(), reopened.pending(43) { true })
        assertArrayEquals(initial, reopened.read(first.key, 42) { true })
        checkNotNull(reopened.readForProjection(first.key, 42) { true }).use { projection ->
            assertEquals("fixture-1", projection.noticeTransactionId)
            assertArrayEquals(initial, projection.pdu)
        }
        assertNull(reopened.readForProjection(first.key, 43) { true })
        assertNull(reopened.read(first.key, 43) { true })
        assertThrows(IllegalStateException::class.java) { reopened.read(first.key, 42) { false } }
        val retry = reopened.retain(42, incoming, retrieved(transaction = "deferred-2")) { true }
        assertEquals(NativeMmsIntake.Staged(first.key, NativeMmsStageStatus.DUPLICATE, NativeMmsStageStatus.STORED), retry)
        val separateSim = reopened.retain(43, incoming, initial) { true } as NativeMmsIntake.Staged
        assertFalse(first.key == separateSim.key)
        val separateRecipients = reopened.retain(42, incoming, retrieved(to = "+447700900012/TYPE=PLMN")) { true }
            as NativeMmsIntake.Staged
        assertEquals(NativeMmsStageStatus.STORED, separateRecipients.status)
        assertFalse(first.key == separateRecipients.key)
        val differentBody = retrieved(text = "A different attachment caption")
        val conflict = reopened.retain(42, incoming, differentBody) { true } as NativeMmsIntake.Staged
        assertEquals(NativeMmsStageStatus.CONFLICT_HELD, conflict.status)
        assertNull(reopened.readForProjection(conflict.key, 42) { true })
        assertArrayEquals(initial, reopened.read(first.key, 42) { true })
        assertArrayEquals(differentBody, reopened.read(conflict.key, 42) { true })
        val bad = initial.copyOf(initial.size - 1)
        val quarantine = reopened.retain(42, incoming, bad) { true } as NativeMmsIntake.Staged
        assertEquals(NativeMmsStageStatus.UNSUPPORTED_HELD, quarantine.status)
        val repeated = reopened.retain(42, incoming, bad) { true }
        assertEquals(NativeMmsIntake.Staged(quarantine.key, NativeMmsStageStatus.DUPLICATE, NativeMmsStageStatus.UNSUPPORTED_HELD), repeated)
        assertTrue(reopened.pending(42) { true }.contains(NativeMmsPendingRecord(quarantine.key, quarantine.status)))
        assertFalse(File(root, "${first.key}.enc").readBytes().decodeToString().contains("Private fictional text"))
        assertFalse(File(root, "${first.key}.enc").readBytes().decodeToString().contains("mmsc.example"))
    }

    @Test fun holdsUnknownSimAndDeduplicatesNoticesWithoutSilentlyClaimingDownloads() {
        val root = File(temporaryFolder.root, "notices")
        val firstClock = NativeMmsNoticeClock(2_000, 100_000, 4)
        val later = firstClock.copy(elapsedMillis = 4_000, wallMillis = 102_000)
        val pdu = notice("https://mmsc.example/private-token")
        val journal = NativeMmsNoticeJournal(root) { fixtureKeys }
        assertEquals(7, mmsNoticeSubscription(7, 7L))
        assertEquals(7, mmsNoticeSubscription(null, 7L))
        assertEquals(UNKNOWN_MMS_SUBSCRIPTION, mmsNoticeSubscription(7, 8L))
        assertEquals(UNKNOWN_MMS_SUBSCRIPTION, mmsNoticeSubscription(null, null))
        assertEquals(UNKNOWN_MMS_SUBSCRIPTION, mmsNoticeSubscription(null, Int.MAX_VALUE.toLong() + 3))
        assertEquals(NativeMmsNoticeCapture.RETAINED, journal.capture(7, pdu, firstClock) { true })
        Files.move(File(root, "notices.enc").toPath(), File(root, "notices.pending").toPath())
        assertEquals(NativeMmsNoticeCapture.DUPLICATE, journal.capture(7, pdu, later) { true })
        assertFalse(File(root, "notices.pending").exists())
        assertEquals(NativeMmsNoticeCapture.UNSUPPORTED_HELD, journal.capture(UNKNOWN_MMS_SUBSCRIPTION, pdu, later) { true })
        val ready = journal.pending(7, later) { true }.single()
        assertEquals(NativeMmsNoticeState.READY, ready.state)
        assertEquals(0, ready.attempts)
        assertTrue(ready.activeWindow)
        val held = journal.pending(UNKNOWN_MMS_SUBSCRIPTION, later) { true }.single()
        assertEquals(NativeMmsNoticeState.HELD, held.state)
        assertFalse(held.activeWindow)
        assertEquals(emptyList<NativeMmsPendingNotice>(), journal.pending(8, later) { true })
        assertFalse(File(root, "notices.enc").readBytes().decodeToString().contains("private-token"))
        assertThrows(IllegalStateException::class.java) { journal.approveDownload(ready.key, 7, later) { false } }
        val expiry = firstClock.copy(elapsedMillis = 607_000, wallMillis = 701_000)
        assertNull(journal.approveDownload(ready.key, 7, expiry) { true })
    }

    @Test fun carrierClaimsSurviveReopenAndNeedFreshApprovalAfterAVerifiedRetryableResult() {
        val root = File(temporaryFolder.root, "claims")
        val at = NativeMmsNoticeClock(2_000, 100_000, 4)
        val journal = NativeMmsNoticeJournal(root) { fixtureKeys }
        journal.capture(9, notice("https://mmsc.example/notice"), at) { true }
        val ready = journal.pending(9, at) { true }.single()
        val first = checkNotNull(journal.approveDownload(ready.key, 9, at) { true })
        assertEquals(NativeMmsNoticeState.CLAIMED, journal.pending(9, at) { true }.single().state)

        val restarted = NativeMmsNoticeJournal(root) { fixtureKeys }
        val reboot = at.copy(bootCount = 5, elapsedMillis = 1_000, wallMillis = 101_000)
        val claim = checkNotNull(restarted.approveDownload(ready.key, 9, reboot) { true })
        assertEquals(first.attempt, claim.attempt)
        assertTrue(restarted.markDispatch(claim, reboot) { true })
        assertFalse(restarted.markDispatch(first, reboot) { true })
        assertFalse(restarted.abandonBeforeDispatch(first) { true })
        assertNull(restarted.approveDownload(ready.key, 9, reboot) { true })
        assertFalse(restarted.recordResult(first, NativeMmsIntake.PlatformRejected(1)) { true })
        assertEquals(NativeMmsNoticeState.IN_FLIGHT, restarted.pending(9, reboot) { true }.single().state)

        assertTrue(restarted.recordResult(first, NativeMmsIntake.CarrierRejected(0xc0)) { true })
        val second = checkNotNull(restarted.approveDownload(ready.key, 9, reboot) { true })
        assertFalse(first.attempt == second.attempt)
        assertTrue(restarted.markDispatch(second, reboot) { true })
        val heldDuplicate = NativeMmsIntake.Staged("a".repeat(64), NativeMmsStageStatus.DUPLICATE,
            NativeMmsStageStatus.UNSUPPORTED_HELD)
        assertTrue(restarted.recordResult(second, heldDuplicate) { true })
        val held = restarted.pending(9, reboot) { true }.single()
        assertEquals(NativeMmsNoticeState.HELD, held.state)
        assertEquals(2, held.attempts)
        assertEquals(heldDuplicate.key, held.retainedKey)
        assertNull(restarted.approveDownload(ready.key, 9, reboot) { true })
    }

    @Test fun reconcilesADurableCarrierResultAfterRestartWithoutANewDownloadClaim() {
        val root = File(temporaryFolder.root, "reconcile")
        val inbox = NativeMmsInboxJournal(File(temporaryFolder.root, "reconcile-inbox")) { fixtureKeys }
        val at = NativeMmsNoticeClock(2_000, 100_000, 4)
        val source = notice("https://mmsc.example/single-attachment")
        val journal = NativeMmsNoticeJournal(root) { fixtureKeys }
        journal.capture(9, source, at) { true }
        val noticeKey = journal.pending(9, at) { true }.single().key
        val claim = checkNotNull(journal.approveDownload(noticeKey, 9, at) { true })
        assertTrue(journal.markDispatch(claim, at) { true })
        val result = inbox.retain(9, claim.notice, retrieved()) { true } as NativeMmsIntake.Staged

        val restarted = NativeMmsNoticeJournal(root) { fixtureKeys }
        assertFalse(restarted.reconcileStoredResult(noticeKey, 10, inbox) { true })
        assertTrue(restarted.reconcileStoredResult(noticeKey, 9, inbox) { true })
        val completed = restarted.pending(9, at) { true }.single()
        assertEquals(result.key, completed.retainedKey)
        assertEquals(NativeMmsNoticeState.RETAINED, completed.state)
        assertEquals(1, completed.attempts)
        assertNull(restarted.approveDownload(noticeKey, 9, at) { true })
    }

    @Test fun verifiedCarrierResponseIsBoundToTheNoticeAndCannotBeResentAfterRestart() {
        for ((deferred, changedToken) in listOf(false to false, true to false, true to true)) {
            val root = File(temporaryFolder.root, "carrier-response-$deferred-$changedToken")
            val inbox = NativeMmsInboxJournal(File(temporaryFolder.root, "carrier-response-inbox-$deferred-$changedToken")) { fixtureKeys }
            val at = NativeMmsNoticeClock(2_000, 100_000, 4)
            val journal = NativeMmsNoticeJournal(root) { fixtureKeys }
            journal.capture(9, notice("https://mmsc.example/response"), at) { true }
            val noticeKey = journal.pending(9, at) { true }.single().key
            val claim = checkNotNull(journal.approveDownload(noticeKey, 9, at) { true })
            assertTrue(journal.markDispatch(claim, at) { true })
            val transaction = if (changedToken) "deferred-verified" else claim.notice.transactionId
            val retained = inbox.retain(9, claim.notice, retrieved(transaction = transaction)) { true }
                as NativeMmsIntake.Staged
            assertTrue(journal.recordResult(claim, retained) { true })
            val receipt = checkNotNull(inbox.readForProjection(retained.key, 9) { true }).use { source ->
                val plan = checkNotNull(planNativeMmsProjection(source, NativeMmsProjectionAccount(9, "+447700900001"),
                    reviewedRetrieval = deferred))
                (projectNativeMms(plan, FakeMmsProvider()) { true } as NativeMmsProjection.Published).receipt
            }
            val location = claim.notice.contentLocation.toASCIIString()
            assertNull(nativeMmsAcknowledgementDestination(claim.notice, replyToWapLocation = false))
            assertEquals(location, nativeMmsAcknowledgementDestination(claim.notice, replyToWapLocation = true))
            fun wrong(sim: Int = 9, key: String = retained.key, notice: String = claim.notice.transactionId,
                      uri: String = location) = NativeMmsProjectionReceipt(10, sim, key, notice, uri, transaction, deferred)
            assertNull(journal.responseNotice(noticeKey, retained.key, wrong(sim = 8), at) { true })
            assertNull(journal.responseNotice(noticeKey, retained.key, wrong(key = "a".repeat(64)), at) { true })
            assertNull(journal.responseNotice(noticeKey, retained.key, wrong(notice = "different"), at) { true })
            assertNull(journal.responseNotice(noticeKey, retained.key, wrong(uri = "https://mmsc.example/other"), at) { true })
            val acknowledgement = if (deferred) hex("8c 85 98") + field(transaction) + hex("8d 92 91 81")
                else encodeNativeMmsRetrievedResponse(transaction)
            assertArrayEquals(acknowledgement, receipt.prepareCarrierResponse())
            assertTrue(journal.markResponseDispatch(noticeKey, retained.key, receipt, at) { true })
            val restarted = NativeMmsNoticeJournal(root) { fixtureKeys }
            assertEquals(NativeMmsNoticeState.RESPONSE_IN_FLIGHT, restarted.pending(9, at) { true }.single().state)
            assertFalse(restarted.markResponseDispatch(noticeKey, retained.key, receipt, at) { true })
            assertTrue(restarted.recordResponse(noticeKey, retained.key, receipt, confirmed = true) { true })
            assertEquals(NativeMmsNoticeState.RESPONSE_CONFIRMED, journal.pending(9, at) { true }.single().state)
            assertFalse(journal.markResponseDispatch(noticeKey, retained.key, receipt, at) { true })
        }
    }

    @Test fun projectionKeepsTheExactSimGroupAndHoldsUnsafeOrUnverifiedParts() {
        val source = projectionSource()
        assertNull(planNativeMmsProjection(source, NativeMmsProjectionAccount(8, "+447700900001")))
        assertNull(planNativeMmsProjection(source, NativeMmsProjectionAccount(9, null)))
        assertNull(planNativeMmsProjection(source, NativeMmsProjectionAccount(9, "+447700900004")))
        val plan = checkNotNull(planNativeMmsProjection(source, NativeMmsProjectionAccount(9, "+447700900001")))
        assertEquals(setOf("+447700900000", "+447700900002"), plan.participants)
        assertEquals(NativeMmsProviderAddress(0x81, "+447700900003"), plan.addresses.last())
        assertEquals("Private fictional text", plan.parts.first().text)
        val image = plan.parts.last()
        assertArrayEquals(PNG, plan.pdu.copyOfRange(image.bodyOffset, image.bodyOffset + image.bodyLength))

        val unsafe = "<smil><body><par><img src=\"https://untrusted.example/x\"/></par></body></smil>"
        val unsafePdu = retrieved(extraPart = part(field("application/smil"), unsafe.encodeToByteArray()))
        assertNull(planNativeMmsProjection(projectionSource(unsafePdu), NativeMmsProjectionAccount(9, "+447700900001")))
        val local = "<smil><body><par><img src=\"image.png\"/></par></body></smil>"
        val localPdu = retrieved(extraPart = part(field("application/smil"), local.encodeToByteArray()))
        assertEquals(3, checkNotNull(planNativeMmsProjection(projectionSource(localPdu),
            NativeMmsProjectionAccount(9, "+447700900001"))).parts.size)
    }

    @Test fun retriesAfterPartialDraftAndAfterPublicationWithoutASecondInboxWrite() {
        val plan = checkNotNull(planNativeMmsProjection(projectionSource(), NativeMmsProjectionAccount(9, "+447700900001"), reviewedRetrieval = false))
        val provider = FakeMmsProvider().apply { failWrite = true }
        assertThrows(IllegalStateException::class.java) { projectNativeMms(plan, provider) { true } }
        assertEquals(0, provider.inboxWrites)
        assertEquals(listOf(10L), provider.findDraft(plan))

        provider.failWrite = false
        provider.failAfterPublish = true
        assertThrows(IllegalStateException::class.java) { projectNativeMms(plan, provider) { true } }
        assertEquals(1, provider.draftRemovals)
        assertEquals(1, provider.inboxWrites)
        val recovered = projectNativeMms(plan, provider) { true } as NativeMmsProjection.Published
        assertEquals(1, provider.inboxWrites)
        assertEquals(9, recovered.receipt.subscriptionId)
        assertArrayEquals(
            hex("8c 83 98") + field("orig-1") + hex("8d 92 95 81 91 81"),
            recovered.receipt.prepareCarrierResponse(),
        )
    }

    @Test fun aConflictingProviderRowOrRevokedApprovalNeverPublishesOrIssuesAReceipt() {
        val plan = checkNotNull(planNativeMmsProjection(projectionSource(), NativeMmsProjectionAccount(9, "+447700900001")))
        val conflict = FakeMmsProvider().apply { existingConflict = true }
        assertEquals(NativeMmsProjection.Held, projectNativeMms(plan, conflict) { true })
        assertEquals(0, conflict.inboxWrites)
        assertEquals(0, conflict.draftRemovals)
        val provider = FakeMmsProvider()
        assertThrows(IllegalStateException::class.java) {
            projectNativeMms(plan, provider) { !provider.populated }
        }
        assertEquals(0, provider.inboxWrites)
        val deferred = checkNotNull(planNativeMmsProjection(projectionSource(retrieved(transaction = "carrier-deferred")),
            NativeMmsProjectionAccount(9, "+447700900001")))
        val result = projectNativeMms(deferred, FakeMmsProvider()) { true } as NativeMmsProjection.Published
        assertArrayEquals(hex("8c 85 98") + field("carrier-deferred") + hex("8d 92 91 81"), result.receipt.prepareCarrierResponse())
        val withoutToken = checkNotNull(planNativeMmsProjection(projectionSource(retrieved(transaction = null)),
            NativeMmsProjectionAccount(9, "+447700900001")))
        val unacknowledged = projectNativeMms(withoutToken, FakeMmsProvider()) { true } as NativeMmsProjection.Published
        assertNull(unacknowledged.receipt.prepareCarrierResponse())
    }


    private fun retrieved(transaction: String? = "orig-1", to: String = "+447700900001/TYPE=PLMN",
                          text: String = "Private fictional text", count: Int = 2,
                          extraPart: ByteArray = byteArrayOf()): ByteArray {
        val from = field("+447700900000/TYPE=PLMN")
        val rootType = hex("b3 89 83 8a") + field("<view>")
        val parts = part(hex("83 c0 22") + field("<view>"), text.encodeToByteArray()) +
            part(hex("a0 8e") + field("image.png"), PNG)
        return hex("8c 84") + (transaction?.let { hex("98") + field(it) } ?: byteArrayOf()) + hex("8d 92 8b") + field("carrier-retrieved-1") +
            hex("85 04 67 57 2c 00 89") + byteArrayOf((from.size + 1).toByte(), 0x80.toByte()) + from +
            hex("97") + field(to) + hex("82") + field("+447700900002/TYPE=PLMN") +
            hex("81") + field("+447700900003/TYPE=PLMN") + hex("96") + field("Fixture subject") +
            hex("84") + byteArrayOf(rootType.size.toByte()) + rootType +
            byteArrayOf((count + if (extraPart.isEmpty()) 0 else 1).toByte()) + parts + extraPart
    }

    private fun projectionSource(pdu: ByteArray = retrieved()) =
        NativeMmsProjectionSource("d".repeat(64), 9, "orig-1", pdu, "https://mmsc.example/message")

    private fun field(value: String): ByteArray = value.encodeToByteArray() + byteArrayOf(0)

    private fun part(header: ByteArray, body: ByteArray): ByteArray =
        byteArrayOf(header.size.toByte(), body.size.toByte()) + header + body

    private fun body(pdu: ByteArray, part: NativeMmsRetrievedPart): ByteArray =
        pdu.copyOfRange(part.bodyOffset, part.bodyOffset + part.bodyLength)

    private val PNG = hex("89 50 4e 47 0d 0a 1a 0a 99 00 ff 84")
    private val fixtureKeys = NativeMmsInboxKeyset(SecretKeySpec(ByteArray(32) { 11 }, "HmacSHA256"),
        SecretKeySpec(ByteArray(32) { 29 }, "AES"))

    private class FakeMmsProvider : NativeMmsProjectionProvider {
        var failWrite = false
        var failAfterPublish = false
        var existingConflict = false
        var populated = false
            private set
        var draftRemovals = 0
            private set
        var inboxWrites = 0
            private set
        private var draft: Long? = null
        private var inbox: Long? = null
        private var next = 10L

        override fun findInbox(plan: NativeMmsProjectionPlan) = listOfNotNull(if (existingConflict) 99L else inbox)
        override fun findDraft(plan: NativeMmsProjectionPlan) = listOfNotNull(draft)
        override fun sameBody(rowId: Long, plan: NativeMmsProjectionPlan, box: NativeMmsProjectionBox): Boolean =
            if (box == NativeMmsProjectionBox.INBOX) rowId == inbox else populated && rowId == draft

        override fun createDraft(plan: NativeMmsProjectionPlan): Long = (next++).also { draft = it }
        override fun deleteOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
            if (rowId != draft) return false
            draft = null
            populated = false
            draftRemovals++
            return true
        }

        override fun populateDraft(rowId: Long, plan: NativeMmsProjectionPlan) {
            if (failWrite) error("Interrupted attachment write.")
            populated = true
        }

        override fun publishOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
            inbox = rowId
            draft = null
            inboxWrites++
            if (failAfterPublish) error("Interrupted provider response.")
            return true
        }
    }

    private fun notice(location: String): ByteArray =
        hex("8c 82 98") + "fixture-1".encodeToByteArray() +
            hex("00 8d 92 8a 80 8e 02 01 2c 88 04 81 02 02 58 83") +
            location.encodeToByteArray() + byteArrayOf(0)

    private fun hex(text: String): ByteArray =
        text.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()
}
