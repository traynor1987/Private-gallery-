package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER_ACCOUNT
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_PHONE_MESSAGES_ACCOUNT
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import uk.co.traynor.privategallery.core.guardian.GuardianConversationKey
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.GuardianTrustedContactKey
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpIdentity
import uk.co.traynor.privategallery.core.guardian.NovaBrainPattern
import uk.co.traynor.privategallery.core.guardian.mayShowWhatsUpBody
import uk.co.traynor.privategallery.core.guardian.mayOpenInWhatsUpThread

class WhatsUpConversationsTest {
    @Test fun localInsightsUseOnlyReviewedExcerptsAndKeepThreatWordingSeparate() {
        val reviewed = linkedMapOf("one" to "After everything I have done for you.",
            "two" to "I will hurt you.")
        val result = novaLocalWordingReview(NovaConsent("What happened?", "Unreviewed context", reviewed))

        assertTrue(result.onDevice)
        assertEquals(reviewed, result.evidence)
        assertTrue(result.reply.startsWith("Behaviour signal: clear\nSafety:"))
        assertTrue(result.reply.contains("Guilt-tripping · “${reviewed.getValue("one")}”"))
        assertTrue(result.reply.contains("Threat · “${reviewed.getValue("two")}”"))
        assertFalse(result.reply.contains("Unreviewed context"))
        val ordinary = novaLocalWordingReview(NovaConsent("Follow-up", "", mapOf("three" to "See you soon.")))
        assertTrue(ordinary.reply.startsWith("Behaviour signal: none"))
        assertFalse(ordinary.reply.contains("Safety:"))

        // The bytes approved by the owner, not unshown suffixes from the archive,
        // are the only evidence that Nova may interpret.
        val archived = "A".repeat(520) + " I will hurt you."
        val source = row("source", 1L, GuardianInboxSection.READY, main)
        val excluded = row("excluded", 2L, GuardianInboxSection.COOLING, main)
        val selected = NovaAnalysisRange.SELECTED.rows(listOf(source, excluded), setOf("source"),
            java.time.LocalDate.of(2026, 12, 19), java.time.ZoneOffset.UTC, null, null)
        val consent = checkNotNull(novaAnalysisConsent("Review this selection", selected,
            mapOf(source.id to archived, excluded.id to "Excluded"), java.time.ZoneOffset.UTC))
        assertEquals(setOf(source.id), consent.excerpts.keys)
        assertEquals(archived, consent.excerpts.getValue(source.id)) // fresh archive read must still match
        assertFalse(consent.payload.contains("I will hurt you."))
        assertFalse(consent.payload.contains("Excluded"))
        assertTrue(consent.payload.contains("[E1]"))
        assertFalse(novaLocalWordingReview(consent).reply.contains("Threat"))
        assertEquals("A".repeat(480), consent.reviewedExcerpts.getValue(source.id))
        assertTrue(novaEvidenceStillAuthorized(consent.excerpts, consent.excerpts, true))
        assertFalse(novaEvidenceStillAuthorized(consent.excerpts, consent.excerpts, false))
        assertFalse(novaEvidenceStillAuthorized(consent.excerpts, emptyMap(), true))
        assertFalse(novaEvidenceStillAuthorized(consent.excerpts, mapOf(source.id to "Changed"), true))
        assertFalse(novaEvidenceStillAuthorized(consent.excerpts,
            consent.excerpts + (excluded.id to "Unapproved"), true))
    }

    @Test fun exactSourceLabelsDatesAndDuplicateRefusal() {
        val zone = java.time.ZoneId.of("Europe/London")
        val earlier = row("earlier", java.time.Instant.parse("2026-12-19T23:00:00Z").toEpochMilli(),
            GuardianInboxSection.READY, main)
        val later = row("later", java.time.Instant.parse("2026-12-20T10:00:00Z").toEpochMilli(),
            GuardianInboxSection.READY, main)
        val bodies = linkedMapOf("earlier" to "After everything I have done for you.", "later" to "I will hurt you.")
        val consent = checkNotNull(novaAnalysisConsent("Review", listOf(earlier, later), bodies, zone))
        assertEquals(listOf("later", "earlier"), consent.reviewedExcerpts.keys.toList())
        assertEquals(listOf("later", "earlier"), consent.reviewedDates.keys.toList())
        assertEquals(java.time.LocalDate.of(2026, 12, 20), consent.reviewedDates["later"])
        assertEquals(java.time.LocalDate.of(2026, 12, 19), consent.reviewedDates["earlier"])
        assertTrue(consent.payload.contains("[E1] 2026-12-20"))
        assertTrue(consent.payload.contains("[E2] 2026-12-19"))
        val reply = novaLocalWordingReview(consent)
        assertEquals(consent.reviewedDates, reply.reviewedDates)
        assertTrue(reply.reply.contains("[E1] Threat"))
        assertTrue(reply.reply.contains("[E2] Guilt-tripping"))
        assertNull(novaAnalysisConsent("Review", listOf(earlier, earlier.copy(time = later.time)), bodies, zone))
    }

    private val main = GuardianConversationKey("com.whatsapp", 1, "synthetic")
    private val dual = main.copy(profile = 2L)

    private fun row(id: String, time: Long, section: GuardianInboxSection, thread: GuardianConversationKey?) =
        GuardianInboxRow(id, time, section, 0, senderName = "Synthetic sender", conversation = thread)

    @Test fun sessionMemoReusesUnchangedPartitionsAndMatchesFullProjection() {
        val mainRow = row("main", 5, GuardianInboxSection.READY, main)
            .copy(captureAccount = "MAIN_WHATSAPP", assessment = GuardianAssessment.LOW_RISK)
        val dualRow = row("dual", 6, GuardianInboxSection.READY, dual)
            .copy(captureAccount = "DUAL_MESSENGER", assessment = GuardianAssessment.LOW_RISK)
        val memo = WhatsUpConversationMemo()
        val first = memo.update(listOf(mainRow, dualRow), true, emptySet(), emptyMap())
        val changed = listOf(mainRow, dualRow, mainRow.copy(id = "next", time = 7L))
        val second = memo.update(changed, true, setOf("main"), emptyMap())
        assertEquals(whatsUpConversationEntries(changed, true, readIds = setOf("main")), second)
        assertTrue(first.first { it.captureAccount == "DUAL_MESSENGER" } ===
            second.first { it.captureAccount == "DUAL_MESSENGER" })
        memo.clear()
        assertFalse(second.first { it.captureAccount == "DUAL_MESSENGER" } ===
            memo.update(changed, true, setOf("main"), emptyMap()).first { it.captureAccount == "DUAL_MESSENGER" })
    }

    @Test fun launcherCapturedBadgeExcludesConcealedPausedReadAndProtectedRows() {
        val safe = row("safe", 1, GuardianInboxSection.READY, main.copy(conversation = "person-key:safe"))
            .copy(captureAccount = "MAIN_WHATSAPP", assessment = GuardianAssessment.LOW_RISK,
                originalAssessment = GuardianAssessment.LOW_RISK)
        val read = safe.copy(id = "read", time = 2, whatsUpRead = true)
        val held = safe.copy(id = "held", time = 3, whatsUpHeld = true, section = GuardianInboxSection.PROTECTED)
        val ambiguous = safe.copy(id = "ambiguous", time = 4, captureAccount = null,
            conversation = main.copy(conversation = "person-key:ambiguous"))
        val concealed = safe.copy(id = "concealed", conversation = main.copy(conversation = "person-key:concealed"))
        val paused = safe.copy(id = "paused", conversation = main.copy(conversation = "person-key:paused"))
        val dualSafe = safe.copy(id = "dual-safe", captureAccount = "DUAL_MESSENGER", conversation = dual)
        val rows = listOf(safe, safe, read, held, ambiguous, concealed, paused, dualSafe)
        val concealment = mapOf("formerly-known-thread" to setOf(concealed.id))
        assertEquals(2, capturedLauncherUnreadCount(rows, concealment) { it.id == paused.id })
        assertEquals(0, capturedLauncherUnreadCount(rows, concealment) { true })
        assertEquals(0, capturedLauncherUnreadCount(emptyList(), emptyMap()) { false })
    }

    @Test fun launcherBadgeMatchesSharedUnreadFlagsAcrossRepostsAndReadTransitions() {
        val person = main.copy(conversation = "person-key:badge")
        val safe = row("safe", 1, GuardianInboxSection.READY, person).copy(
            captureAccount = "MAIN_WHATSAPP", assessment = GuardianAssessment.LOW_RISK,
            originalAssessment = GuardianAssessment.LOW_RISK, whatsUpRepost = "same-message")
        val repost = safe.copy(id = "alias", arrivedAt = 3L,
            conversation = main.copy(conversation = "shortcut:badge"),
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)))
        val next = safe.copy(id = "next", time = 4L, arrivedAt = 4L, whatsUpRepost = null)
        val rows = listOf(safe, repost, next)
        assertEquals(2, whatsUpConversationEntries(rows, false).single().unreadCount)
        assertEquals(2, capturedLauncherUnreadCount(rows, emptyMap()) { false })
        // Either original's persisted read flag clears the duplicate in both reader and launcher.
        val read = listOf(safe.copy(whatsUpRead = true), repost, next)
        assertEquals(1, whatsUpConversationEntries(read, false).single().unreadCount)
        assertEquals(1, capturedLauncherUnreadCount(read, emptyMap()) { false })
        // The older source is not the surviving representative, but its pause/concealment must still win.
        assertEquals(0, capturedLauncherUnreadCount(rows, emptyMap()) { it.id == safe.id })
        assertEquals(0, capturedLauncherUnreadCount(rows, mapOf("old" to setOf(safe.id))) { false })
        assertEquals(0, capturedLauncherUnreadCount(rows.map { it.copy(whatsUpRead = true) }, emptyMap()) { false })
    }

    @Test fun keepsSeparateAndroidProfilesAndUngroupedCapturesSortedWithStatusOnly() {
        val entries = whatsUpConversationEntries(listOf(
            row("old", 1, GuardianInboxSection.READY, main),
            row("other-profile", 3, GuardianInboxSection.PROTECTED, dual),
            row("new", 4, GuardianInboxSection.COOLING, main),
            row("no-thread", 2, GuardianInboxSection.HISTORY, null),
        ), showSenders = true)
        assertEquals(listOf("new", "other-profile", "no-thread"), entries.map { it.newestId })
        assertEquals(listOf(2, 1, 1), entries.map { it.count })
        assertEquals(listOf(main, dual, null), entries.map { it.thread })
        assertEquals(listOf("Cooling down · content hidden", "Protected · content hidden", "Archived capture"),
            entries.map { it.status })
    }

    @Test fun serviceThreadsWithIdenticalConversationIdsAndNamesStaySeparate() {
        val identity = main.copy(conversation = "shortcut:shared")
        val whatsapp = row("whatsapp", 1, GuardianInboxSection.READY, identity).copy(captureAccount = "MAIN_WHATSAPP")
        val messenger = row("messenger", 2, GuardianInboxSection.READY, identity.copy(app = GUARDIAN_MESSENGER))
            .copy(captureAccount = GUARDIAN_MESSENGER_ACCOUNT)
        val phone = row("phone", 3, GuardianInboxSection.READY, identity.copy(app = "example.default.messages"))
            .copy(captureAccount = GUARDIAN_PHONE_MESSAGES_ACCOUNT)
        val entries = whatsUpConversationEntries(listOf(whatsapp, messenger, phone), showSenders = true)
        assertEquals(listOf(GUARDIAN_PHONE_MESSAGES_ACCOUNT, GUARDIAN_MESSENGER_ACCOUNT, "MAIN_WHATSAPP"),
            entries.map { it.key.captureAccount })
        assertEquals(3, entries.map { it.stableId }.distinct().size)
        assertTrue(entries.all { it.title == "Synthetic sender" && it.count == 1 })
    }

    @Test fun messengerTrustRequiresDirectPersonAndShortcutInTheSameAndroidScope() {
        val shortcut = main.copy(app = GUARDIAN_MESSENGER, conversation = "shortcut:same")
        val proof = GuardianWhatsUpIdentity(false, setOf("person-key:sender"))
        val verified = row("verified", 1, GuardianInboxSection.READY, shortcut).copy(
            captureAccount = GUARDIAN_MESSENGER_ACCOUNT, whatsUpIdentity = proof)
        val legacy = verified.copy(id = "legacy", time = 0, whatsUpIdentity = null)
        val otherSender = verified.copy(id = "other-sender",
            whatsUpIdentity = proof.copy(directAliases = setOf("person-key:different")))
        val group = verified.copy(id = "group", whatsUpIdentity = GuardianWhatsUpIdentity(true))
        val otherShortcut = verified.copy(id = "other-shortcut", conversation = shortcut.copy(conversation = "shortcut:other"))
        val otherProfile = verified.copy(id = "other-profile", conversation = shortcut.copy(profile = 3))
        val phone = verified.copy(id = "phone", captureAccount = GUARDIAN_PHONE_MESSAGES_ACCOUNT,
            conversation = shortcut.copy(app = "example.default.messages"))
        val whatsapp = verified.copy(id = "whatsapp", captureAccount = "MAIN_WHATSAPP", conversation = main)
        val clean = whatsUpConversationEntries(listOf(legacy, verified), true).single()
        assertEquals(setOf(legacy.id, verified.id), clean.sourceIds)
        val trusted = clean.trustKeys
        assertEquals(1, trusted.size)
        assertEquals(setOf(verified.id), clean.openedIds(trusted, emptySet()))
        val entries = whatsUpConversationEntries(listOf(legacy, verified, otherSender, otherShortcut, otherProfile,
            phone, whatsapp), true)
        assertEquals(7, entries.size)
        assertEquals(setOf(verified.id), entries.flatMap { it.openedIds(trusted, emptySet()) }.toSet())
        assertTrue(entries.single { phone.id in it.sourceIds }.trustKeys.isEmpty())
        assertTrue(entries.single { legacy.id in it.sourceIds }.trustKeys.isEmpty())

        val conflicting = whatsUpConversationEntries(listOf(legacy, verified, otherSender, group), true)
        assertEquals(4, conflicting.size)
        assertTrue(conflicting.all { it.trustKeys.isEmpty() && it.openedIds(trusted, emptySet()).isEmpty() })
        assertEquals(setOf(legacy.id, verified.id, otherSender.id), conflicting.mapNotNull { it.key.isolatedId }.toSet())
    }

    @Test fun trustRequiresAnExplicitAccountAndVerifiedDirectIdentity() {
        val person = main.copy(conversation = "person-key:trusted")
        val uri = "person-uri:tel:+447700900321"
        val witness = GuardianWhatsUpIdentity(false, setOf(person.conversation, uri))
        val mainCapture = row("main", 1, GuardianInboxSection.READY, person).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = witness,
        )
        val dualCapture = mainCapture.copy(id = "dual", conversation = person.copy(profile = dual.profile),
            captureAccount = "DUAL_MESSENGER")
        val inferred = row("legacy", 3, GuardianInboxSection.READY, main.copy(conversation = "person-key:legacy"))
        val group = row("group", 4, GuardianInboxSection.READY, main.copy(conversation = "shortcut:group")).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(group = true),
        )
        val entries = whatsUpConversationEntries(listOf(mainCapture, dualCapture, inferred, group), true).associateBy { it.newestId }
        assertEquals(setOf(GuardianTrustedContactKey(person, "MAIN_WHATSAPP"),
            GuardianTrustedContactKey(person.copy(conversation = uri), "MAIN_WHATSAPP")), entries.getValue("main").trustKeys)
        assertTrue(entries.getValue("main").trustKeys.intersect(entries.getValue("dual").trustKeys).isEmpty())
        assertTrue(entries.getValue("legacy").trustKeys.isEmpty())
        assertTrue(entries.getValue("group").trustKeys.isEmpty())

        val second = person.copy(conversation = "person-key:conflict")
        val conflict = mainCapture.copy(id = "conflict", conversation = second,
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(second.conversation, uri)))
        assertTrue(whatsUpConversationEntries(listOf(mainCapture, conflict), true).all { it.trustKeys.isEmpty() })
    }

    @Test fun senderPreferenceHidesEveryRowTitleWithoutCombiningThreads() {
        val entries = whatsUpConversationEntries(listOf(
            row("main", 1, GuardianInboxSection.READY, main),
            row("pending", 2, GuardianInboxSection.PENDING, dual),
        ), showSenders = false)
        assertEquals(List(2) { "Captured conversation" }, entries.map { it.title })
        assertEquals("Awaiting analysis · content hidden", entries.first().status)
    }

    @Test fun verifiedDirectAliasesJoinHistoricalRowsAndKeepSameNameStrangersSeparate() {
        val shortcut = main.copy(conversation = "shortcut:alice")
        val key = main.copy(conversation = "person-key:alice")
        val uri = main.copy(conversation = "person-uri:tel:+447700900321")
        val historicalShortcut = row("old-shortcut", 1, GuardianInboxSection.READY, shortcut)
        val historicalKey = row("old-key", 2, GuardianInboxSection.HISTORY, key)
        val historicalUri = row("old-uri", 3, GuardianInboxSection.HISTORY, uri)
        val verified = row("verified", 4, GuardianInboxSection.READY, shortcut).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(key.conversation, uri.conversation)),
        )
        val stranger = row("other-alice", 5, GuardianInboxSection.READY, main.copy(conversation = "person-key:alice-2"))
        val otherProfile = historicalKey.copy(id = "other-profile", conversation = key.copy(profile = 7L))
        val entries = whatsUpConversationEntries(listOf(historicalUri, verified, historicalShortcut, historicalKey, stranger, otherProfile), true)
        val matched = entries.single { it.thread == key }
        assertEquals(listOf("old-shortcut", "old-key", "old-uri", "verified"), matched.messages.map { it.id })
        assertEquals("MAIN_WHATSAPP", matched.captureAccount)
        assertEquals("+447700900321", matched.avatarPhone)
        assertEquals("SS", matched.avatarInitials)
        assertEquals(3, entries.size)
        val hidden = whatsUpConversationEntries(listOf(historicalShortcut, verified), false).single()
        assertNull(hidden.avatarInitials)
        assertNull(hidden.avatarPhone)
    }

    @Test fun notificationFallbackAndAmbiguousHistoricalShortcutRemainIsolated() {
        val fallback = main.copy(conversation = "notification:verified-package-notification")
        val shortcut = main.copy(conversation = "shortcut:reused")
        val historical = row("legacy", 1, GuardianInboxSection.READY, shortcut)
        val first = row("first", 2, GuardianInboxSection.READY, shortcut).copy(
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf("person-key:first")),
        )
        val second = row("second", 3, GuardianInboxSection.READY, shortcut).copy(
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf("person-key:second")),
        )
        val knownGroup = row("group", 4, GuardianInboxSection.READY, shortcut).copy(
            whatsUpIdentity = GuardianWhatsUpIdentity(true),
        )
        val temporary = listOf("fallback-1", "fallback-2").map { row(it, 4, GuardianInboxSection.READY, fallback) }
        val entries = whatsUpConversationEntries(listOf(historical, first, second, knownGroup) + temporary, true)
        assertEquals(6, entries.size)
        assertEquals(setOf("legacy", "first", "second", "fallback-1", "fallback-2"), entries.mapNotNull { it.key.isolatedId }.toSet())
        assertEquals("Captured group", entries.single { it.key.group == true }.title)
    }

    @Test fun packageAccountAndProfileBoundariesPreventAliasInferenceAcrossAccounts() {
        val person = main.copy(conversation = "person-key:shared")
        val captures = listOf(
            row("main", 1, GuardianInboxSection.READY, person).copy(captureAccount = "MAIN_WHATSAPP"),
            row("dual", 2, GuardianInboxSection.READY, person).copy(captureAccount = "DUAL_MESSENGER"),
            row("legacy", 3, GuardianInboxSection.READY, person),
            row("other-app", 4, GuardianInboxSection.READY, person.copy(app = "com.example.messaging")),
            row("other-profile", 5, GuardianInboxSection.READY, person.copy(profile = 2L)),
        )
        val entries = whatsUpConversationEntries(captures, true)
        assertEquals(5, entries.map { it.key }.distinct().size)
        assertNull(entries.single { it.newestId == "legacy" }.captureAccount)
    }

    @Test fun androidNotificationFallbackRequiresDirectEvidenceOnEachRecord() {
        val thread = main.copy(conversation = "notification:reused-key")
        val key = main.copy(conversation = "person-key:verified")
        val witness = GuardianWhatsUpIdentity(false, setOf(key.conversation, "person-uri:tel:+447700900123"))
        val current = row("current", 5, GuardianInboxSection.READY, thread).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = witness)
        val archived = row("archived", 1, GuardianInboxSection.HISTORY, key)
        val unnamed = current.copy(id = "unnamed", whatsUpIdentity = null)
        val stranger = current.copy(id = "stranger", whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf("person-key:other")))
        val unknownAccount = current.copy(id = "unverified", captureAccount = null)
        val rows = listOf(current, archived, unnamed, stranger, unknownAccount)
        val entries = whatsUpConversationEntries(rows, true)
        assertEquals(4, entries.size)
        val joined = entries.single { it.thread == key }
        assertEquals(setOf("archived", "current"), joined.sourceIds)
        assertEquals(setOf("current"), joined.openedIds(joined.trustKeys, emptySet()))
        assertEquals(setOf("unnamed", "unverified"), entries.mapNotNull { it.key.isolatedId }.toSet())
        assertEquals(entries, whatsUpConversationEntries(rows.reversed(), true))
    }

    @Test fun groupCountSuffixesAreDisplayOnlyAndNeverIdentifyAConversation() {
        fun group(id: String, shortcut: String, name: String, time: Long) =
            row(id, time, GuardianInboxSection.HISTORY, main.copy(conversation = "shortcut:$shortcut")).copy(
                captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(true, groupName = name))
        val events = listOf(group("old", "a", "Cycling (1 message)", 1), group("new", "a", "Cycling (32 new messages)", 2),
            group("other", "b", "Cycling (15 messages)", 3), group("number", "c", "Cycling (2026)", 4))
        val entries = whatsUpConversationEntries(events, true)
        assertEquals(listOf("Cycling (2026)", "Cycling", "Cycling"), entries.map { it.title })
        assertEquals(listOf(1, 1, 2), entries.map { it.count })
        assertEquals(3, entries.map { it.stableId }.distinct().size)
        assertTrue(entries.all { it.trustKeys.isEmpty() })
        assertTrue(whatsUpConversationEntries(events, false).all { it.title == "Captured group" })
    }

    @Test fun aContradictoryUpdateCannotJoinATrustedDirectThreadAfterAGroupWitness() {
        val shortcut = main.copy(conversation = "shortcut:group-with-single-sender")
        val person = main.copy(conversation = "person-key:trusted-sender")
        val group = row("group", 1, GuardianInboxSection.READY, shortcut).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(group = true))
        val directIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation))
        val direct = row("direct", 2, GuardianInboxSection.READY, person).copy(
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = directIdentity)
        val contradiction = direct.copy(id = "ambiguous", time = 3, conversation = shortcut)
        val entries = whatsUpConversationEntries(listOf(group, direct, contradiction), true)
        assertEquals(setOf("direct"), entries.single { it.thread == person }.sourceIds)
        assertEquals(setOf("group"), entries.single { it.key.group == true }.sourceIds)
        assertTrue(entries.single { it.key.isolatedId == "ambiguous" }.trustKeys.isEmpty())
    }

    @Test fun stableEntryIdentityAndMessageTimeSurviveLateBundleReplay() {
        val contact = main.copy(conversation = "person-key:stable")
        val current = row("current", 3, GuardianInboxSection.READY, contact).copy(whatsUpRead = true)
        val historical = row("historical-replay", 1, GuardianInboxSection.HISTORY, contact).copy(arrivedAt = 10)
        val next = row("next", 4, GuardianInboxSection.READY, contact)
        val original = whatsUpConversationEntries(listOf(current), true).single()
        val replayed = whatsUpConversationEntries(listOf(historical, current), true).single()
        val currentEntry = whatsUpConversationEntries(listOf(next, historical, current), true).single()
        assertEquals(original.stableId, replayed.stableId)
        assertEquals(original.stableId, currentEntry.stableId)
        assertEquals(current.id, replayed.newestId)
        assertEquals(listOf(historical.id, current.id, next.id), currentEntry.messages.map { it.id })
        assertEquals(2, currentEntry.unreadCount)
    }

    @Test fun repostsUseMostProtectedCopyAndRepeatedMessagesAtDifferentTimesStayVisible() {
        val person = main.copy(conversation = "person-key:repeat")
        val shortcut = main.copy(conversation = "shortcut:repeat")
        val safe = row("safe-copy", 1, GuardianInboxSection.READY, person).copy(
            assessment = GuardianAssessment.LOW_RISK, whatsUpRepost = "same-time-and-message",
        )
        val held = row("held-copy", 1, GuardianInboxSection.COOLING, shortcut).copy(
            assessment = GuardianAssessment.UPSETTING, remainingMillis = 60_000L, arrivedAt = 4,
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)), whatsUpRepost = safe.whatsUpRepost,
        )
        val repeat = safe.copy(id = "repeat", time = 7, arrivedAt = 7, whatsUpRepost = "new-time-same-message")
        val ordered = whatsUpConversationEntries(listOf(safe, repeat, held, safe), true,
            safePreviews = mapOf(safe.id to "Hello", repeat.id to "Hello again"), readIds = setOf(safe.id)).single()
        assertEquals(listOf("held-copy", "repeat"), ordered.messages.map { it.id })
        assertEquals(setOf("safe-copy", "held-copy", "repeat"), ordered.sourceIds)
        assertEquals(1, ordered.unreadCount)
        assertEquals("Hello again", ordered.preview)
        assertEquals(7L, ordered.messageAt)
        assertNull(whatsUpConversationEntries(listOf(safe, held), true,
            safePreviews = mapOf(safe.id to "Hello", held.id to "Held text")).single().preview)
    }

    @Test fun sameSourceRecordsAndAmbiguousCrossAliasRepostsStayIndividuallyVisible() {
        val person = main.copy(conversation = "person-key:repeat")
        val shortcut = main.copy(conversation = "shortcut:repeat")
        val first = row("first", 1, GuardianInboxSection.READY, person).copy(whatsUpRepost = "matching-stored-fields")
        val second = first.copy(id = "second")
        val alias = first.copy(id = "alias", conversation = shortcut,
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)))
        val forOneSource = whatsUpConversationEntries(listOf(first, second), true).single()
        assertEquals(setOf(first.id, second.id), forOneSource.messages.map { it.id }.toSet())
        val ambiguous = whatsUpConversationEntries(listOf(first, second, alias), true).single()
        assertEquals(setOf(first.id, second.id, alias.id), ambiguous.messages.map { it.id }.toSet())
    }

    @Test fun equallyProtectedRepostPrefersVerifiedAccountWithoutOpeningAHeldCopy() {
        val person = main.copy(conversation = "person-key:repeat")
        val verified = row("verified", 1, GuardianInboxSection.HISTORY, person).copy(
            assessment = GuardianAssessment.UNCERTAIN,
            assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT,
            captureAccount = "MAIN_WHATSAPP",
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)),
            whatsUpRepost = "matching-stored-fields",
        )
        val olderFormat = verified.copy(id = "legacy", arrivedAt = 10,
            conversation = person.copy(conversation = "shortcut:repeat"), captureAccount = null)
        val merged = whatsUpConversationEntries(listOf(olderFormat, verified), true).single()
        assertEquals(setOf(verified.id, olderFormat.id), merged.sourceIds)
        assertEquals(listOf(verified.id), merged.messages.map { it.id })
        assertEquals(setOf(verified.id), merged.openedIds(merged.trustKeys, emptySet()))
        val heldLegacy = olderFormat.copy(section = GuardianInboxSection.PROTECTED, whatsUpHeld = true)
        val protected = whatsUpConversationEntries(listOf(verified, heldLegacy), true).single()
        assertEquals(listOf(heldLegacy.id), protected.messages.map { it.id })
        assertTrue(protected.openedIds(protected.trustKeys, emptySet()).isEmpty())
        assertFalse(protected.messages.single().mayOpenInWhatsUpThread())
    }

    @Test fun authenticatedThreadVisibilityExcludesMandatoryRestrictionsAndInferredAccounts() {
        val person = main.copy(conversation = "person-key:fixture")
        val direct = row("old", 1, GuardianInboxSection.HISTORY, person).copy(
            assessment = GuardianAssessment.UNCERTAIN, assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT,
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)),
        )
        assertFalse(direct.mayShowWhatsUpBody())
        assertTrue(direct.mayOpenInWhatsUpThread())
        listOf(
            direct.copy(whatsUpHeld = true), direct.copy(remainingMillis = 100),
            direct.copy(originalAssessment = GuardianAssessment.UPSETTING),
            direct.copy(assessment = GuardianAssessment.UPSETTING), direct.copy(ownerLabel = GuardianAssessment.UPSETTING),
            direct.copy(assessmentReason = GuardianAssessmentReason.CONCERNING_CUE),
            direct.copy(section = GuardianInboxSection.PROTECTED), direct.copy(section = GuardianInboxSection.PENDING),
            direct.copy(patterns = setOf(NovaBrainPattern.THREAT)),
        ).forEach { assertFalse(it.mayOpenInWhatsUpThread()) }

        val inferred = direct.copy(id = "legacy", captureAccount = null)
        val dualCapture = direct.copy(id = "dual", conversation = person.copy(profile = 2), captureAccount = "DUAL_MESSENGER")
        val conversations = whatsUpConversationEntries(listOf(direct, inferred, dualCapture), true)
        val trusted = setOf(GuardianTrustedContactKey(person, "MAIN_WHATSAPP"))
        val primary = conversations.single { direct.id in it.sourceIds }
        assertEquals(setOf(direct.id), primary.openedIds(trusted, emptySet()))
        assertEquals(setOf(inferred.id), primary.openedIds(emptySet(), setOf(inferred.id, dualCapture.id)))
        assertTrue(conversations.single { dualCapture.id in it.sourceIds }.openedIds(trusted, emptySet()).isEmpty())
    }

    @Test fun explicitLocalReassessmentAdmitsExactLegacyPersonButNeverInheritsTrust() {
        val person = main.copy(conversation = "person-key:fixture")
        val verified = row("verified", 9, GuardianInboxSection.READY, person).copy(
            captureAccount = "MAIN_WHATSAPP",
            whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(person.conversation)),
        )
        val old = row("old", 1, GuardianInboxSection.HISTORY, person)
        val wrongAccount = old.copy(id = "dual", captureAccount = "DUAL_MESSENGER", conversation = person.copy(profile = 2))
        val wrongPerson = old.copy(id = "stranger", conversation = person.copy(conversation = "person-key:stranger"))
        val hold = old.copy(id = "held", whatsUpHeld = true)
        val threat = old.copy(id = "threat", patterns = setOf(NovaBrainPattern.THREAT))
        val protected = old.copy(id = "protected", section = GuardianInboxSection.PROTECTED)
        val reviewed = old.copy(id = "reviewed", ownerLabel = GuardianAssessment.LOW_RISK)
        val group = old.copy(id = "group", whatsUpIdentity = GuardianWhatsUpIdentity(true))
        val concerning = old.copy(id = "concerning", assessmentReason = GuardianAssessmentReason.CONCERNING_CUE)
        val partial = old.copy(id = "partial", partialCapture = true)
        val mismatch = old.copy(id = "mismatch", whatsUpIdentity = GuardianWhatsUpIdentity(false,
            setOf("person-key:someone-else")))
        val rows = listOf(old, verified, wrongAccount, wrongPerson, hold, threat, protected, reviewed, group, concerning, partial, mismatch)
        val entries = whatsUpConversationEntries(rows, true)
        val trusted = setOf(GuardianTrustedContactKey(person, "MAIN_WHATSAPP"))
        val exact = entries.single { verified.id in it.sourceIds }
        assertEquals(setOf("verified"), exact.openedIds(trusted, emptySet()))
        assertEquals(setOf("verified", "old"), exact.localReassessmentIds(trusted))
        assertTrue(exact.localReassessmentIds(emptySet()).isEmpty())
        for (other in entries.filterNot { it == exact }) {
            assertTrue(other.localReassessmentIds(trusted).isEmpty())
        }
        // A conflicting account on the same profile prevents attribution of legacy rows.
        val contradictory = verified.copy(id = "conflict", captureAccount = "DUAL_MESSENGER")
        val conflictEntries = whatsUpConversationEntries(rows + contradictory, true)
        assertFalse(conflictEntries.any { old.id in it.localReassessmentIds(trusted) })
    }

    @Test fun cachedPreviewCannotOverrideCurrentIndividualAssessmentOrHold() {
        val ready = row("ready", 1, GuardianInboxSection.READY, main).copy(assessment = GuardianAssessment.LOW_RISK)
        assertTrue(ready.mayShowWhatsUpBody())
        assertTrue(ready.copy(section = GuardianInboxSection.HISTORY).mayShowWhatsUpBody())
        val blocked = listOf(
            ready.copy(assessment = null), ready.copy(assessment = GuardianAssessment.UNCERTAIN),
            ready.copy(ownerLabel = GuardianAssessment.UPSETTING), ready.copy(whatsUpHeld = true),
            ready.copy(originalAssessment = GuardianAssessment.UPSETTING),
            ready.copy(assessmentReason = GuardianAssessmentReason.OWNER_EXAMPLES, patterns = setOf(NovaBrainPattern.THREAT)),
            ready.copy(section = GuardianInboxSection.COOLING, remainingMillis = 1L),
            ready.copy(section = GuardianInboxSection.PROTECTED), ready.copy(section = GuardianInboxSection.PENDING),
        )
        blocked.forEach {
            assertFalse(it.mayShowWhatsUpBody())
            assertNull(whatsUpConversationEntries(listOf(it), true, mapOf(it.id to "Stale preview")).single().preview)
        }
        assertEquals("Sanitized preview", whatsUpConversationEntries(listOf(ready), true,
            mapOf(ready.id to "\nSanitized   preview\t")).single().preview)
    }
    @Test fun verifiedReaderPreviewIsNarrowAndNeverOverridesProtection() {
        val routine = row("routine", 1, GuardianInboxSection.READY, main).copy(
            assessment = GuardianAssessment.UNCERTAIN, originalAssessment = GuardianAssessment.UNCERTAIN,
            assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT,
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        assertFalse(routine.mayShowWhatsUpBody())
        assertTrue(routine.mayShowVerifiedListPreview())
        val verified = WhatsUpListPreview(WhatsUpPreviewState.BODY, "Synthetic normal message", verifiedNeutral = true)
        fun entry(row: GuardianInboxRow, projection: WhatsUpListPreview) =
            whatsUpConversationEntries(listOf(row), true, listPreviews = mapOf(row.id to projection)).single()
        assertEquals("Synthetic normal message", entry(routine, verified).preview)
        assertNull(entry(routine, verified.copy(verifiedNeutral = false)).preview)
        assertEquals(WhatsUpPreviewState.UNASSESSED, entry(routine,
            WhatsUpListPreview(WhatsUpPreviewState.UNASSESSED)).previewState)
        for (blocked in listOf(
            routine.copy(section = GuardianInboxSection.COOLING, remainingMillis = 5),
            routine.copy(section = GuardianInboxSection.PROTECTED),
            routine.copy(section = GuardianInboxSection.PENDING),
            routine.copy(whatsUpHeld = true),
            routine.copy(ownerLabel = GuardianAssessment.UPSETTING),
            routine.copy(originalAssessment = GuardianAssessment.UPSETTING),
            routine.copy(assessmentReason = GuardianAssessmentReason.CONCERNING_CUE),
            routine.copy(patterns = setOf(NovaBrainPattern.THREAT)),
            routine.copy(captureAccount = null), routine.copy(partialCapture = true))) {
            assertFalse(blocked.mayShowVerifiedListPreview())
            assertNull(entry(blocked, verified).preview)
        }
        val localSafe = routine.copy(assessment = GuardianAssessment.LOW_RISK, originalAssessment = GuardianAssessment.LOW_RISK)
        assertNull(entry(localSafe, WhatsUpListPreview(WhatsUpPreviewState.CAUTION)).preview)
        assertEquals(WhatsUpPreviewState.CAUTION, entry(localSafe,
            WhatsUpListPreview(WhatsUpPreviewState.CAUTION)).previewState)
        assertEquals(WhatsUpPreviewState.ANALYSING, entry(localSafe,
            WhatsUpListPreview(WhatsUpPreviewState.ANALYSING)).previewState)
    }

}
