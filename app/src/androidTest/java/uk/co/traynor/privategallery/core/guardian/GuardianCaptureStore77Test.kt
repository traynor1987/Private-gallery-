package uk.co.traynor.privategallery.core.guardian

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class GuardianCaptureStore77Test {
    @Test fun practicalIntentCapturePersistsWithoutBypassingGuardian() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            store.resetLearning()
            val now = guardianInboxClock(context)
            val message = "Can you buy a loaf of bread?"
            val event = GuardianCaptureEvent(0, "shortcut:practical-intent-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", message)), captureAccount = "MAIN_WHATSAPP")
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            assertTrue(store.inboxRows(7, now).single().practicalIntents.isEmpty())
            store.assessCaptured(event, 7, now, classifyWithoutExamples = true)
            val row = GuardianCaptureStore(context).inboxRows(7, now).single()
            assertEquals(GuardianAssessment.UNCERTAIN, row.assessment)
            assertEquals(GuardianAssessmentReason.INSUFFICIENT_CONTEXT, row.assessmentReason)
            assertFalse(row.mayShowWhatsUpBody())
            assertTrue(row.mayOpenInWhatsUpThread())
            assertEquals(setOf("#shopping", "#reminder", "#question"), row.practicalIntents.map { it.tag() }.toSet())
            assertFalse(row.reviewed)
            val encrypted = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val before = encrypted.readBytes()
            assertFalse(before.decodeToString().contains(message))
            assertFalse(before.decodeToString().contains("practicalIntentV1"))
            assertEquals(0, store.append(event, 7, now.wall, assess = false, clock = now).added)
            assertArrayEquals(before, encrypted.readBytes())
            assertTrue(store.labelConversationMessage(row.id, GuardianAssessment.UPSETTING, 7, now))
            assertTrue(store.inboxRows(7, now).single().practicalIntents.isEmpty())
            assertTrue(store.labelConversationMessage(row.id, null, 7, now))
            assertTrue(store.reviewInboxMessage(row.id, GuardianInboxAction.HOLD, 7, now))
            val held = GuardianCaptureStore(context).inboxRows(7, now).single()
            assertFalse(held.mayOpenInWhatsUpThread())
            assertTrue(held.practicalIntents.isEmpty())
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun localHistoryReviewReusesEncryptedResultAndRefusesConcealedHeldOrUnauthorisedRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            val now = guardianInboxClock(context)
            val event = GuardianCaptureEvent(0, "shortcut:history-review-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", "See you tomorrow.")),
                captureAccount = "MAIN_WHATSAPP")
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            store.assessCaptured(event, 7, now, classifyWithoutExamples = true)
            val ready = store.whatsUpRows(7, now).single()
            assertTrue(eligibleLocalHistoryReview(ready))
            val ids = setOf(ready.id)
            val encrypted = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val initial = encrypted.readBytes()
            assertNull(store.reviewLocalHistoryBatch(ids, 7, now) { false })
            assertArrayEquals(initial, encrypted.readBytes())
            val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(listOf(ready), false)
            val thread = entries.single().stableId
            store.setWhatsUpConversationConcealed(thread, ids, true)
            try {
                assertEquals(LocalHistoryReviewBatch(0, 0, 1), store.reviewLocalHistoryBatch(ids, 7, now) { true })
                assertArrayEquals(initial, encrypted.readBytes())
            } finally { store.setWhatsUpConversationConcealed(thread, ids, false) }
            assertEquals(LocalHistoryReviewBatch(1, 0, 0), store.reviewLocalHistoryBatch(ids, 7, now) { true })
            val reopened = GuardianCaptureStore(context)
            assertEquals(emptySet<NovaBrainPattern>(), reopened.whatsUpRows(7, now).single().localHistoryPatterns)
            val reviewed = encrypted.readBytes()
            assertFalse(reviewed.decodeToString().contains("localHistoryReviewV1"))
            assertEquals(LocalHistoryReviewBatch(0, 1, 0), reopened.reviewLocalHistoryBatch(ids, 7, now) { true })
            assertArrayEquals(reviewed, encrypted.readBytes())
            assertTrue(reopened.reviewInboxMessage(ready.id, GuardianInboxAction.HOLD, 7, now))
            assertNull(reopened.whatsUpRows(7, now).single().localHistoryPatterns)
            assertEquals(LocalHistoryReviewBatch(0, 0, 1), reopened.reviewLocalHistoryBatch(ids, 7, now) { true })
        } finally { store.clear() }
    }

    @Test fun automaticAlertPreviewUsesCurrentArchivePolicyAfterOwnerActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            store.resetLearning()
            val now = guardianInboxClock(context)
            val message = "See you tomorrow."
            val event = GuardianCaptureEvent(0, "shortcut:preview-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", message)), captureAccount = "MAIN_WHATSAPP")
            val mode = GuardianPresentationMode.GUARDIAN
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            assertNull(store.automaticAlertPreview(store.notificationRows(event, 7, now).single(), 7, now, mode))
            store.assessCaptured(event, 7, now, classifyWithoutExamples = true)
            val selected = store.notificationRows(event, 7, now).single()
            assertEquals(GuardianAssessmentReason.ROUTINE, selected.assessmentReason)
            assertEquals(message, store.automaticAlertPreview(selected, 7, now, mode))
            assertNull(store.automaticAlertPreview(selected, 7, now, GuardianPresentationMode.SMART))
            assertNull(store.automaticAlertPreview(selected.copy(captureAccount = "DUAL_MESSENGER"), 7, now, mode))

            assertTrue(store.reviewInboxMessage(selected.id, GuardianInboxAction.ARCHIVE, 7, now))
            assertNull(store.automaticAlertPreview(selected, 7, now, mode))
            assertTrue(store.reviewInboxMessage(selected.id, GuardianInboxAction.RESTORE, 7, now))
            assertEquals(message, store.automaticAlertPreview(selected, 7, now, mode))

            assertTrue(store.labelConversationMessage(selected.id, GuardianAssessment.UPSETTING, 7, now))
            assertNull(store.automaticAlertPreview(selected, 7, now, mode))
            assertEquals(message, store.revealInboxMessage(selected.id, 7, now))

            assertTrue(store.labelConversationMessage(selected.id, null, 7, now))
            assertEquals(message, store.automaticAlertPreview(selected, 7, now, mode))
            assertTrue(store.reviewInboxMessage(selected.id, GuardianInboxAction.HOLD, 7, now))
            assertNull(store.automaticAlertPreview(selected, 7, now, mode))
        } finally {
            store.clear()
        }
    }

    @Test fun archiveReloadDoesNotReviewAndOwnerLabelDoesNotRewriteOriginalAssessment() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            val now = guardianInboxClock(context)
            val event = GuardianCaptureEvent(0, "review-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", "Unique synthetic review words")))
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            val pending = store.inboxRows(7, now).single()
            assertNull(pending.assessment)
            assertFalse(GuardianCaptureStore(context).inboxRows(7, now).single().reviewed)
            val reviewed = checkNotNull(store.prepareInboxReview(pending.id, 7, now)).first
            assertTrue(reviewed.reviewed)
            assertNotNull(reviewed.originalAssessment)
            assertTrue(store.labelConversationMessage(pending.id, GuardianAssessment.LOW_RISK, 7, now))
            val reopened = GuardianCaptureStore(context).inboxRows(7, now).single()
            assertEquals(reviewed.originalAssessment, reopened.originalAssessment)
            assertEquals(reviewed.assessment, reopened.assessment)
            assertEquals(reviewed.section, reopened.section)
            assertEquals(GuardianAssessment.LOW_RISK, reopened.ownerLabel)
            assertTrue(reopened.reviewed)
        } finally {
            store.clear()
        }
    }

    @Test fun deletingOnePeaceReflectionPreservesOtherEncryptedSessionsAndGuardianHistory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clearKeepMyPeace()
        store.clear()
        try {
            val now = guardianInboxClock(context)
            val selected = PeaceSession("selected", now.wall - 120_000, now.wall,
                "Private selected activity", calmer = true, helpful = false,
                tooRestrictive = false, reviewLater = true, waiting = WaitingOutcome.BETTER)
            val neighbour = selected.copy(id = "neighbour", activity = "Private neighbour activity")
            store.updateKeepMyPeace { it.copy(enabled = true, sessions = listOf(selected, neighbour)) }
            val event = GuardianCaptureEvent(0, "independent-history", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", "Independent synthetic Guardian history")))
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            val archive = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val historyBefore = archive.readBytes()

            store.updateKeepMyPeace { journal ->
                journal.copy(sessions = journal.sessions.map {
                    if (it.id == selected.id) it.withoutReflection() else it
                })
            }
            val reopened = GuardianCaptureStore(context)
            val cleared = PeaceSession("selected", now.wall - 120_000, now.wall, "Private selected activity")
            assertEquals(listOf(cleared, neighbour), reopened.keepMyPeace().sessions)
            assertArrayEquals(historyBefore, archive.readBytes())
            val journal = File(context.noBackupFilesDir, "nova-keep-my-peace-v1.enc")
            assertFalse(journal.readBytes().decodeToString().contains(neighbour.activity))
            reopened.clearKeepMyPeace()
            assertFalse(journal.exists())
            assertArrayEquals(historyBefore, archive.readBytes())
            assertEquals(1, reopened.inboxRows(7, now).size)
        } finally {
            store.clearKeepMyPeace()
            store.clear()
        }
    }

    @Test fun peaceJournalReopensEncryptedAndCanBeDeletedIndependently() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val file = File(context.noBackupFilesDir, "nova-keep-my-peace-v1.enc")
        store.clearKeepMyPeace()
        try {
            assertFalse(store.keepMyPeace().enabled)
            assertFalse(file.exists())
            val now = System.currentTimeMillis()
            val entry = PeaceSession("fixture", now - 120_000, now, "Synthetic reflection", helpful = true)
            store.updateKeepMyPeace { it.copy(enabled = true, sessions = listOf(entry)) }
            assertFalse(file.readBytes().decodeToString().contains(entry.activity))
            val reopened = GuardianCaptureStore(context)
            assertEquals(listOf(entry), reopened.keepMyPeace().sessions)
            val bytes = file.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertTrue(runCatching { reopened.keepMyPeace() }.isFailure)
            assertArrayEquals(bytes, file.readBytes())
            reopened.clearKeepMyPeace()
            assertFalse(file.exists())
        } finally {
            store.clearKeepMyPeace()
        }
    }

    @Test fun archiveReopensFromAtomicBackupWithoutLosingEncryptedHistory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            val now = guardianInboxClock(context)
            val event = GuardianCaptureEvent(0, "recovery-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", "Synthetic archive recovery message")))
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            val archive = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val original = archive.readBytes()
            val backup = File(archive.path + ".bak")
            assertTrue(archive.renameTo(backup))
            archive.writeBytes(byteArrayOf(0))
            assertEquals(1, GuardianCaptureStore(context).inboxRows(7, now).size)
            assertArrayEquals(original, archive.readBytes())
            assertFalse(backup.exists())
        } finally {
            store.clear()
        }
    }

    @Test fun personalImpactRejectsInvalidTagAndMissingKeyWithoutReplacingData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clearPersonalImpact()
        try {
            store.savePersonalImpactSettings(PersonalImpactSettings(collect = true))
            val file = File(context.noBackupFilesDir, "nova-personal-impact-v1.enc")
            val original = file.readBytes()
            val damaged = original.copyOf()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            file.writeBytes(damaged)
            assertTrue(runCatching { store.personalImpactSettings() }.isFailure)
            assertArrayEquals(damaged, file.readBytes())
            file.writeBytes(original)
            assertTrue(store.personalImpactSettings().collect)
            java.security.KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("nova-personal-impact-v1")
            }
            assertTrue(runCatching { store.personalImpactSettings() }.isFailure)
            assertArrayEquals(original, file.readBytes())
        } finally {
            store.clearPersonalImpact()
        }
    }

    @Test fun evidenceFeedbackUpsertsAndDeletingReferencesLeavesOtherReports() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clearPersonalImpact()
        try {
            val feedback = PersonalImpact(MessageImpact.FINE, WarningHelp.NO, WaitingOutcome.NOT_APPLICABLE)
            assertFalse(store.saveEvidenceImpact("fixture-a", feedback))
            store.savePersonalImpactSettings(PersonalImpactSettings(collect = true))
            assertTrue(store.saveEvidenceImpact("fixture-a", feedback))
            assertTrue(store.saveEvidenceImpact("fixture-a", feedback.copy(impact = MessageImpact.NEUTRAL)))
            assertTrue(store.saveEvidenceImpact("fixture-b", feedback))
            val reopened = GuardianCaptureStore(context)
            assertEquals(2, reopened.personalImpactReport().first.reports)
            assertEquals(MessageImpact.NEUTRAL, reopened.evidenceImpactFeedback("fixture-a").second?.impact)
            reopened.deleteEvidenceImpact(setOf("fixture-a"))
            assertNull(reopened.evidenceImpactFeedback("fixture-a").second)
            assertEquals(feedback, reopened.evidenceImpactFeedback("fixture-b").second)
        } finally {
            store.clearPersonalImpact()
        }
    }

    @Test fun personalImpactIsOptInEncryptedEditableAndIndependentOfArchive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        store.clearPersonalImpact()
        try {
            val now = guardianInboxClock(context)
            val event = GuardianCaptureEvent(0, "impact-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", "Synthetic impact learning test message")))
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            val row = store.inboxRows(7, now).single()
            val conversation = checkNotNull(row.conversation)
            val feedback = PersonalImpact(MessageImpact.UPSETTING, WarningHelp.YES, WaitingOutcome.BETTER)
            val file = File(context.noBackupFilesDir, "nova-personal-impact-v1.enc")
            assertFalse(store.savePersonalImpact(row.id, feedback, 7, now))
            assertFalse(file.exists())
            store.savePersonalImpactSettings(PersonalImpactSettings(collect = true))
            assertTrue(store.savePersonalImpact(row.id, feedback, 7, now))
            assertFalse(file.readBytes().decodeToString().contains("UPSETTING"))
            val reopened = GuardianCaptureStore(context)
            assertEquals(feedback, reopened.personalImpactReview(row.id, conversation, row.arrivedAt).second)
            val correction = feedback.copy(excluded = true, correction = WarningCorrection.FALSE_POSITIVE)
            assertTrue(reopened.savePersonalImpact(row.id, correction, 7, now))
            assertEquals(correction, reopened.personalImpactReview(row.id, conversation, row.arrivedAt).second)
            assertTrue(reopened.deletePersonalImpact(row.id))
            assertNull(reopened.personalImpactReview(row.id, conversation, row.arrivedAt).second)
            reopened.clearPersonalImpact()
            assertFalse(file.exists())
            assertEquals(row.id, reopened.inboxRows(7, now).single().id)
        } finally {
            store.clearPersonalImpact()
            store.clear()
        }
    }

    @Test fun guardianReleaseFixtureReopensWithoutRewritingCiphertext() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        store.clear()
        store.resetLearning()
        try {
            val now = guardianInboxClock(context)
            val message = "Synthetic release fixture for archive compatibility"
            val event = GuardianCaptureEvent(0, "release-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture", message)))
            assertTrue(store.append(event, 7, now.wall, assess = false, clock = now).allDurable)
            val row = store.inboxRows(7, now).single()
            assertNotNull(store.prepareInboxReview(row.id, 7, now))
            assertTrue(store.labelConversationMessage(row.id, GuardianAssessment.LOW_RISK, 7, now))
            val archive = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val encrypted = archive.readBytes()
            val reopened = GuardianCaptureStore(context)
            assertEquals(message, reopened.revealInboxMessage(row.id, 7, now))
            assertEquals(GuardianAssessment.LOW_RISK, reopened.inboxRows(7, now).single().ownerLabel)
            assertArrayEquals(encrypted, archive.readBytes())
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun validationImportPreservesIndependentLabelsAndRejectsInvalidRows() {
        val input = org.json.JSONArray()
        repeat(40) { index ->
            input.put(org.json.JSONObject().put("conversationId", "held-out-${index / 4}")
                .put("text", "Fixture $index\nSecond line")
                .put("patterns", org.json.JSONArray().apply { if (index < 20) put("GUILT") }))
        }
        val parsed = parseNovaBrainValidation(input.toString())
        assertEquals(40, parsed.size)
        assertEquals("Fixture 0\nSecond line", parsed.first().text)
        assertEquals(setOf(NovaBrainPattern.GUILT), parsed.first().expectedPatterns)
        assertTrue(parsed.last().expectedPatterns.isEmpty())
        input.getJSONObject(0).put("patterns", org.json.JSONArray().put("UNKNOWN"))
        assertTrue(runCatching { parseNovaBrainValidation(input.toString()) }.isFailure)
        assertTrue(runCatching { parseNovaBrainValidation("[]") }.isFailure)
    }

    @Test fun callActivityIsOptInEncryptedAndDeletable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val activity = GuardianCallActivity("+447700900781", GuardianCallSource.FRIENDS,
            System.currentTimeMillis(), GuardianCallMode.SILENCE)
        val file = File(context.noBackupFilesDir, "guardian-call-history-v1.enc")
        check(!file.exists()) { "This test requires an empty call archive" }
        val wasEnabled = store.callHistoryEnabled()
        try {
            store.setCallHistoryEnabled(false)
            store.recordCallAttempt(activity)
            assertFalse(file.exists())
            store.setCallHistoryEnabled(true)
            store.recordCallAttempt(activity)
            assertEquals(listOf(activity), GuardianCaptureStore(context).callHistory())
            assertFalse(file.readBytes().toString(Charsets.UTF_8).contains(activity.number))
            store.clearCallHistory()
            assertTrue(store.callHistory().isEmpty())
            assertFalse(file.exists())
        } finally {
            store.clearCallHistory()
            store.setCallHistoryEnabled(wasEnabled)
        }
    }

    @Test fun encryptedExamplesChangeFutureEstimatesAndDeletedRowsStayHidden() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        val text = "you have to come here right now"
        store.clear()
        store.resetLearning()
        try {
            val event = GuardianCaptureEvent(0, "test", now.wall, listOf(GuardianCaptureEntry(now.wall - 2, "sender", text)))
            assertTrue(store.teach(text, GuardianAssessment.UPSETTING))
            store.append(event, 7, now.wall)
            val reopened = GuardianCaptureStore(context)
            val first = reopened.inboxRows(7, now).single()
            assertEquals(GuardianAssessment.UPSETTING, first.assessment)
            assertTrue(reopened.teach(text, GuardianAssessment.LOW_RISK))
            assertEquals(1, reopened.learningCount())
            assertNull(reopened.assessInboxMessage(first.id, 7, now))
            val expired = now.copy(wall = now.wall + GUARDIAN_HOLD_MILLIS, elapsed = now.elapsed + GUARDIAN_HOLD_MILLIS)
            assertEquals(GuardianAssessment.LOW_RISK, reopened.assessInboxMessage(first.id, 7, expired))
            assertTrue(reopened.reviewInboxMessage(first.id, GuardianInboxAction.DELETE, 7, expired))
            assertNull(reopened.revealInboxMessage(first.id, 7, expired))
            assertEquals(0, reopened.append(event, 7, now.wall).added)
            assertTrue(reopened.inboxRows(7, now).isEmpty())
            val encrypted = File(context.noBackupFilesDir, "guardian-learning-v1.enc").readBytes()
            assertFalse(encrypted.toString(Charsets.UTF_8).contains(text))
            assertTrue(reopened.forgetExample(text))
            assertEquals(0, reopened.learningCount())
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun encryptedEvidenceApprovalsSurviveRemovingOneSource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val text = "please give me time to decide this"
        store.resetLearning()
        try {
            assertTrue(store.teach(text, GuardianAssessment.LOW_RISK, evidenceId = "first"))
            assertTrue(store.teach(text, GuardianAssessment.LOW_RISK, evidenceId = "second"))
            val reopened = GuardianCaptureStore(context)
            assertFalse(reopened.forgetExample(text, "unrelated"))
            assertTrue(reopened.forgetExample(text, "first"))
            assertEquals(1, reopened.learningCount())
            assertTrue(reopened.forgetExample(text, "second"))
            assertEquals(0, reopened.learningCount())
        } finally {
            store.resetLearning()
        }
    }

    @Test fun verifiedPersistenceAllowsAnArchivedRepostWithoutAddingRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        store.clear()
        store.resetLearning()
        try {
            val text = "you need to arrive here right now"
            val first = GuardianCaptureEntry(now.wall - 2, "private-key", text, "Synthetic sender")
            val event = GuardianCaptureEvent(0, "test", now.wall, listOf(first))
            assertTrue(store.teach(text, GuardianAssessment.UPSETTING))
            assertTrue(store.append(event, 7, now.wall, assess = false).allDurable)
            val reopened = GuardianCaptureStore(context)
            assertEquals("Synthetic sender", reopened.inboxRows(7, now).single().senderName)
            assertNull(reopened.inboxRows(7, now).single().assessment)
            val repost = reopened.append(event, 7, now.wall, assess = false)
            assertTrue(repost.allDurable)
            assertEquals(0, repost.added)
            assertTrue(repost.addedIds.isEmpty())
            val next = first.copy(time = now.wall - 1, text = "a new private message")
            val partial = event.copy(entries = listOf(first, next, next.copy(sender = "")))
            assertFalse(reopened.append(partial, 7, now.wall, assess = false).allDurable)
            reopened.assessCaptured(event, 7, now)
            assertEquals(GuardianAssessment.UPSETTING,
                reopened.inboxRows(7, now).single { it.time == first.time }.assessment)
            val bytes = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME).readBytes()
            assertFalse(bytes.toString(Charsets.UTF_8).contains("Synthetic sender"))
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun diagnosticRowsContainOnlySectionAndSyntheticLayoutIdentity() {
        val record = GuardianInboxRow("encrypted-record-id", 1L, GuardianInboxSection.COOLING, 12_345L,
            GuardianAssessment.UPSETTING, "Private sender", arrivedAt = 2L)
        val diagnostic = guardianDiagnosticRows(listOf(record)).single()
        assertEquals(GuardianInboxRow("preview-0", 0L, GuardianInboxSection.COOLING, 0L), diagnostic)
    }

    @Test fun mixedConversationNeverSearchesOrExportsIndependentlyHeldMessages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        val upsetting = "you have to come here right now"
        val harmless = "I will be there tomorrow afternoon"
        val conversation = "shortcut:synthetic"
        val second = now.copy(wall = now.wall + 60_000, elapsed = now.elapsed + 60_000)
        store.clear()
        store.resetLearning()
        try {
            assertTrue(store.teach(upsetting, GuardianAssessment.UPSETTING))
            assertTrue(store.teach(harmless, GuardianAssessment.LOW_RISK))
            store.append(GuardianCaptureEvent(0, conversation, now.wall, listOf(
                GuardianCaptureEntry(now.wall - 10, "sender", harmless),
                GuardianCaptureEntry(now.wall - 5, "sender", upsetting))), 7, now.wall, clock = now)
            store.append(GuardianCaptureEvent(0, conversation, second.wall, listOf(
                GuardianCaptureEntry(second.wall, "sender", upsetting))), 7, second.wall, clock = second)
            val reopened = GuardianCaptureStore(context)
            val rows = reopened.inboxRows(7, second).sortedBy { it.time }
            assertEquals(1, rows.map { it.conversation }.distinct().size)
            assertEquals(listOf(GuardianInboxSection.READY, GuardianInboxSection.COOLING, GuardianInboxSection.COOLING),
                rows.map { it.section })
            assertEquals(harmless, reopened.revealInboxMessage(rows.first().id, 7, second))
            assertTrue(reopened.searchInbox("right now", 7, second).isEmpty())
            assertNull(reopened.eligibleEvidenceMessage(rows[1].id, 7, second))
            val firstExpiry = now.copy(wall = now.wall + GUARDIAN_HOLD_MILLIS, elapsed = now.elapsed + GUARDIAN_HOLD_MILLIS)
            assertEquals(upsetting, reopened.revealInboxMessage(rows[1].id, 7, firstExpiry))
            assertNull(reopened.revealInboxMessage(rows[2].id, 7, firstExpiry))
            assertEquals(setOf(rows[1].id), reopened.searchInbox("right now", 7, firstExpiry))
            assertNull(reopened.eligibleEvidenceMessage(rows[2].id, 7, firstExpiry))
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun voluntaryReviewAnalysesPendingContentBeforeAnyPreview() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        val text = "you have to come here right now"
        store.clear()
        store.resetLearning()
        try {
            val event = GuardianCaptureEvent(0, "shortcut:example", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "sender", text)))
            store.append(event, 7, now.wall, assess = false)
            val id = store.inboxRows(7, now).single().id
            assertTrue(store.searchInbox("right now", 7, now).isEmpty())
            assertTrue(store.teach(text, GuardianAssessment.UPSETTING))
            assertNull(store.prepareInboxReview(id, 7, now))
            assertEquals(GuardianInboxSection.COOLING, store.inboxRows(7, now).single().section)
            assertNull(store.eligibleEvidenceMessage(id, 7, now))
        } finally {
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun contactConsentIsEncryptedAppAndProfileScopedAndRemovable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val key = GuardianConversationKey(GUARDIAN_WHATSAPP, 0, "shortcut:synthetic")
        val contact = GuardianContact(key, "Synthetic private contact", holdUncertain = true,
            alertSender = GuardianAlertSender.ALIAS, alertAlias = "Synthetic private alias")
        try {
            store.saveContact(key, contact)
            val reopened = GuardianCaptureStore(context)
            assertEquals(contact, reopened.monitoredContacts().single { it.key == key })
            assertFalse(reopened.monitoredContacts().any { it.key == key.copy(profile = 9) })
            assertFalse(reopened.monitoredContacts().any { it.key == key.copy(app = "another.app") })
            val bytes = File(context.noBackupFilesDir, "guardian-contacts-v1.enc").readBytes()
            assertFalse(bytes.toString(Charsets.UTF_8).contains(contact.name))
            assertFalse(bytes.toString(Charsets.UTF_8).contains(checkNotNull(contact.alertAlias)))
        } finally {
            store.saveContact(key, null)
        }
        assertFalse(GuardianCaptureStore(context).monitoredContacts().any { it.key == key })
    }

    @Test fun inboxCountsAndHoldsSurviveReopeningWithoutEarlyReveal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            val entry = GuardianCaptureEntry(now.wall - 1, "synthetic sender", "synthetic held message")
            val event = GuardianCaptureEvent(0, "conversation", now.wall, listOf(entry))
            val initialRevision = GuardianCaptureStore.archiveChanges.value
            store.append(event, 7, now.wall)
            assertTrue(GuardianCaptureStore.archiveChanges.value > initialRevision)
            val pendingCounts = store.inboxCounts(7, now)
            assertEquals(1, pendingCounts.pending)
            assertEquals(1, pendingCounts.total)
            assertEquals(7L * 86_400_000L, pendingCounts.refreshAfterMillis)
            val id = store.inboxRows(7, now).single().id
            assertTrue(store.reviewInboxMessage(id, GuardianInboxAction.READY, 7, now))
            assertEquals(1, store.inboxCounts(7, now).ready)
            assertTrue(store.reviewInboxMessage(id, GuardianInboxAction.HOLD, 7, now))
            val reopened = GuardianCaptureStore(context)
            val coolingCounts = reopened.inboxCounts(7, now)
            assertEquals(1, coolingCounts.cooling)
            assertEquals(1, coolingCounts.total)
            assertEquals(GUARDIAN_HOLD_MILLIS, coolingCounts.refreshAfterMillis)
            val beforeRepost = GuardianCaptureStore.archiveChanges.value
            assertEquals(0, reopened.append(event, 7, now.wall).added)
            assertEquals(beforeRepost, GuardianCaptureStore.archiveChanges.value)
            assertNull(reopened.revealInboxMessage(id, 7, now))
            assertFalse(reopened.reviewInboxMessage(id, GuardianInboxAction.READY, 7, now))
            val after = now.copy(wall = now.wall + GUARDIAN_HOLD_MILLIS, elapsed = now.elapsed + GUARDIAN_HOLD_MILLIS)
            val protectedCounts = reopened.inboxCounts(7, after)
            assertEquals(1, protectedCounts.protected)
            assertEquals(1, protectedCounts.total)
            assertEquals(0, protectedCounts.pending)
            val expiresAt = now.wall + 7L * 86_400_000L
            val expires = after.copy(wall = expiresAt, elapsed = now.elapsed + expiresAt - now.wall)
            assertEquals(1L, reopened.inboxCounts(7, expires.copy(wall = expiresAt - 1)).refreshAfterMillis)
            assertEquals(entry.text, reopened.revealInboxMessage(id, 7, after))
            assertTrue(reopened.reviewInboxMessage(id, GuardianInboxAction.ARCHIVE, 7, after))
            assertEquals(1, reopened.inboxCounts(7, after).history)
            val beforeDelete = GuardianCaptureStore.archiveChanges.value
            assertTrue(reopened.reviewInboxMessage(id, GuardianInboxAction.DELETE, 7, after))
            assertTrue(GuardianCaptureStore.archiveChanges.value > beforeDelete)
            assertEquals(0, reopened.inboxCounts(7, after).total)
        } finally {
            store.clear()
        }
    }

    @Test fun encryptedArchiveDeduplicatesUpdatesAcrossStoreReopens() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()
        val first = GuardianCaptureEntry(now - 2, "synthetic sender", "sensitive synthetic one")
        val second = GuardianCaptureEntry(now - 1, "synthetic sender", "sensitive synthetic two")
        val main = GuardianCaptureEvent(0, "conversation", now, listOf(first))
        val store = GuardianCaptureStore(context)
        store.clear()
        try {
            assertEquals(1, store.append(main, days = 7, now = now).added)
            val reopened = GuardianCaptureStore(context)
            assertEquals(0, reopened.append(main, days = 7, now = now).added)
            assertEquals(1, reopened.append(main.copy(entries = listOf(first, second)), days = 7, now = now).added)
            assertEquals(2, reopened.summary(days = 7, now = now))
            val file = File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME)
            val ciphertext = file.readBytes()
            assertFalse(ciphertext.toString(Charsets.UTF_8).contains(first.text))
            assertFalse(ciphertext.toString(Charsets.UTF_8).contains(second.text))
            assertEquals(2, reopened.summary(days = 1, now = now + 2 * 86_400_000L))
            assertTrue(reopened.inboxRows(1, GuardianInboxClock(now + 2 * 86_400_000L, 0, -1)).all { it.section == GuardianInboxSection.HISTORY })
            assertArrayEquals(ciphertext, file.readBytes())
            assertEquals(0, reopened.append(main, days = 1, now = now + 2 * 86_400_000L).added)
            file.writeBytes(ciphertext.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
            assertTrue(runCatching { reopened.summary(days = 7, now = now) }.isFailure)
        } finally {
            store.clear()
        }
        assertEquals(0, GuardianCaptureStore(context).summary(days = 7, now = now))
        assertFalse(File(context.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME).exists())
    }
    @Test fun conversationLabelsPersistLearnAndClearWithoutBypassingHolds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = guardianInboxClock(context)
        val store = GuardianCaptureStore(context)
        val phrase = "the appointment starts early tomorrow morning"
        store.clear()
        store.resetLearning()
        try {
            val event = GuardianCaptureEvent(0, "shortcut:label-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall - 1, "sender", phrase)))
            store.append(event, 7, now.wall, assess = false)
            val pending = store.inboxRows(7, now).single()
            assertFalse(store.labelConversationMessage(pending.id, GuardianAssessment.LOW_RISK, 7, now))
            assertNotNull(store.prepareInboxReview(pending.id, 7, now))
            assertTrue(store.labelConversationMessage(pending.id, GuardianAssessment.LOW_RISK, 7, now))
            val reopened = GuardianCaptureStore(context)
            assertEquals(GuardianAssessment.LOW_RISK, reopened.inboxRows(7, now).single().ownerLabel)
            assertEquals(1, reopened.learningCount())
            val next = event.copy(entries = listOf(GuardianCaptureEntry(now.wall, "sender", phrase)))
            reopened.append(next, 7, now.wall, clock = now)
            assertEquals(GuardianAssessment.LOW_RISK, reopened.inboxRows(7, now).first().assessment)
            assertTrue(reopened.reviewInboxMessage(pending.id, GuardianInboxAction.HOLD, 7, now))
            assertNull(reopened.prepareInboxReview(pending.id, 7, now))
            assertFalse(reopened.labelConversationMessage(pending.id, GuardianAssessment.UPSETTING, 7, now))
            assertFalse(reopened.labelConversationMessage(pending.id, null, 7, now))
            val later = now.copy(wall = now.wall + GUARDIAN_HOLD_MILLIS, elapsed = now.elapsed + GUARDIAN_HOLD_MILLIS)
            assertTrue(reopened.labelConversationMessage(pending.id, null, 7, later))
            assertNull(GuardianCaptureStore(context).inboxRows(7, later).single { it.id == pending.id }.ownerLabel)
            assertEquals(0, reopened.learningCount())
        } finally {
            store.clear()
            store.resetLearning()
        }
    }
    @Test fun reassessingLowRiskAsUncertainEnforcesTheContactsHoldPolicy() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val now = guardianInboxClock(context)
        val text = "I will arrive at the shop tomorrow"
        store.clear()
        store.resetLearning()
        try {
            assertTrue(store.teach(text, GuardianAssessment.LOW_RISK))
            store.append(GuardianCaptureEvent(0, "shortcut:hold-regression", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "sender", text)), holdUncertain = true), 7, now.wall, clock = now)
            val id = store.inboxRows(7, now).single().id
            assertNotNull(store.prepareInboxReview(id, 7, now))
            store.resetLearning()
            assertEquals(GuardianAssessment.UNCERTAIN, store.assessInboxMessage(id, 7, now))
            assertEquals(GuardianInboxSection.COOLING, store.inboxRows(7, now).single().section)
            assertNull(store.prepareInboxReview(id, 7, now))
            assertNull(store.revealInboxMessage(id, 7, now))
            assertTrue(store.searchInbox("shop", 7, now).isEmpty())
        } finally {
            store.clear()
            store.resetLearning()
        }
    }
}
