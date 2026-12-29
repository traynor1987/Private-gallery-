package uk.co.traynor.privategallery.core.sanctuary

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class SanctuaryStoreTest {
    private class Disk : SanctuaryPersistence {
        var snapshot: SanctuarySnapshot? = null
        var writable = true
        override fun read() = snapshot
        override fun write(value: SanctuarySnapshot): Boolean {
            if (!writable) return false
            snapshot = value
            return true
        }
    }

    private class Fixture {
        val disk = Disk()
        var now = SanctuaryTime(1_000_000_000L, 120_000L, 1)
        fun open() = SanctuaryStore(disk) { now }
        fun advance(minutes: Int) {
            val millis = minutes * 60_000L
            now = now.copy(wall = now.wall + millis, elapsed = now.elapsed + millis)
        }
    }

    @Test fun companionCooldownRequiresExactProfileOwnerAuthorityAndBoundedDuration() {
        val fixture = Fixture()
        val store = fixture.open()
        val preset = SanctuaryPreset(120, setOf("com.example.video"), setOf("mind"),
            enableDnd = true, offerPinning = true, enableGuardian = true, allowWhatsApp = true)
        assertTrue(store.savePreset(SanctuaryMode.SELF_CARE, preset))
        val reviewed = store.guardianSanctuaryReview()
        assertFalse(store.startCompanionCooldownReviewed(reviewed, 60) { true })
        assertFalse(store.startCompanionCooldownReviewed(reviewed, 5) { false })
        assertTrue(store.savePreset(SanctuaryMode.SELF_CARE, preset.copy(minutes = 90)))
        assertFalse(store.startCompanionCooldownReviewed(reviewed, 5) { true })
        val current = store.guardianSanctuaryReview()
        fixture.disk.writable = false
        assertFalse(store.startCompanionCooldownReviewed(current, 15) { true })
        assertNull(store.current.value)
        fixture.disk.writable = true
        assertTrue(store.startCompanionCooldownReviewed(current, 15) { true })
        val session = checkNotNull(store.current.value)
        assertEquals(15 * 60_000L, store.remainingMillis(session))
        assertEquals(preset.androidApps, session.androidApps)
        assertEquals(preset.novaApps, session.novaApps)
        assertFalse(session.enableDnd)
        assertFalse(session.offerPinning)
        assertFalse(session.enableGuardian)
        assertFalse(session.allowWhatsApp)
        assertNull(session.adaptiveReason)
        assertFalse(store.startCompanionCooldownReviewed(current, 5) { true })
        fixture.advance(15)
        assertNull(store.refresh())
    }

    @Test fun presetsHaveDistinctDurationsAndAllowLists() {
        val store = Fixture().open()
        assertEquals(listOf(120, 60, 90, 240, 720), SanctuaryMode.entries.map { store.preset(it).minutes })
        assertEquals(5, SanctuaryMode.entries.map { store.preset(it).novaApps }.distinct().size)
        assertTrue("com.google.android.apps.maps" in store.preset(SanctuaryMode.WORK).androidApps)
        assertFalse(store.preset(SanctuaryMode.WORK).offerPinning)
        assertTrue("com.whatsapp" !in store.preset(SanctuaryMode.PANIC).androidApps)
        for (mode in SanctuaryMode.entries) {
            assertTrue(store.start(mode))
            val session = checkNotNull(store.current.value)
            assertEquals(mode, session.mode)
            assertEquals(mode.defaultMinutes * 60_000L, store.remainingMillis(session))
            assertTrue(store.end(SanctuaryStore.END_PHRASE))
        }
    }

    @Test fun persistsPresetAndSessionAcrossStoreRecreation() {
        val fixture = Fixture()
        val first = fixture.open()
        val preset = SanctuaryPreset(120, setOf("com.example.work"), setOf("arcade", "web:1234"))
        assertTrue(first.savePreset(SanctuaryMode.WORK, preset))
        assertTrue(first.start(SanctuaryMode.WORK))
        val session = checkNotNull(first.current.value)
        fixture.advance(10)
        val reopened = fixture.open()
        assertEquals(preset, reopened.preset(SanctuaryMode.WORK))
        assertEquals(session, reopened.current.value)
        assertEquals(110 * 60_000L, reopened.remainingMillis(session))
        assertFalse(reopened.start(SanctuaryMode.PANIC))
        assertEquals(session, reopened.current.value)
    }

    @Test fun countdownUsesElapsedTimeOnSameBootAndOriginalWallDeadlineAfterReboot() {
        val fixture = Fixture()
        val store = fixture.open()
        assertTrue(store.start(SanctuaryMode.LEARNING))
        val session = checkNotNull(store.current.value)
        fixture.advance(10)
        fixture.now = fixture.now.copy(wall = fixture.now.wall + 900_000)
        assertEquals(50 * 60_000L, store.remainingMillis(session))
        fixture.now = fixture.now.copy(boot = 2, elapsed = 500)
        assertEquals(35 * 60_000L, fixture.open().remainingMillis(session))
        assertEquals(session.expiresAt, fixture.open().current.value?.expiresAt)
    }

    @Test fun expirationAndEarlyEndHaveDistinctDurableOutcomes() {
        val fixture = Fixture()
        val store = fixture.open()
        assertTrue(store.start(SanctuaryMode.LEARNING))
        val session = checkNotNull(store.current.value)
        assertFalse(store.end("I CHOOSE TO END"))
        assertEquals(session, store.current.value)
        assertTrue(store.end(SanctuaryStore.END_PHRASE))
        assertNull(fixture.open().current.value)
        assertEquals(SanctuaryOutcome.ENDED, fixture.open().history().single().outcome)
        assertTrue(store.start(SanctuaryMode.GAMING))
        fixture.advance(120)
        assertNull(store.refresh())
        assertEquals(listOf(SanctuaryOutcome.EXPIRED, SanctuaryOutcome.ENDED), fixture.open().history().map { it.outcome })
    }

    @Test fun expiredSessionReleasesProtectionEvenWhenHistoryCommitFailsAndReconcilesOnce() {
        val fixture = Fixture()
        val store = fixture.open()
        assertTrue(store.start(SanctuaryMode.LEARNING))
        val expired = checkNotNull(store.current.value)
        fixture.disk.writable = false
        fixture.advance(SanctuaryMode.LEARNING.defaultMinutes)
        assertNull(store.refresh())
        assertNull("A storage failure cannot keep the expired session active", store.current.value)
        assertFalse(store.end(SanctuaryStore.END_PHRASE, expired.id))
        assertFalse("Do not discard the unrecorded expired session", store.start(SanctuaryMode.WORK))
        assertTrue(store.history().isEmpty())
        assertEquals(expired, fixture.disk.snapshot?.session)

        val reopened = fixture.open()
        assertNull(reopened.current.value)
        assertFalse(reopened.start(SanctuaryMode.WORK))
        assertTrue(reopened.history().isEmpty())

        fixture.disk.writable = true
        assertNull(reopened.refresh())
        assertNull(reopened.refresh())
        val history = fixture.open().history()
        assertEquals(1, history.size)
        assertEquals(SanctuaryOutcome.EXPIRED, history.single().outcome)
        assertEquals(expired.expiresAt, history.single().endedAt)
        assertTrue(reopened.start(SanctuaryMode.WORK))
        val replacement = checkNotNull(reopened.current.value)
        assertFalse(reopened.end(SanctuaryStore.END_PHRASE, expired.id))
        assertEquals(replacement, reopened.current.value)
    }

    @Test fun expiredSessionConfirmationCannotEndAReplacementSession() {
        val fixture = Fixture()
        val store = fixture.open()
        assertTrue(store.start(SanctuaryMode.LEARNING))
        val reviewed = checkNotNull(store.current.value)
        fixture.advance(SanctuaryMode.LEARNING.defaultMinutes)
        assertTrue(store.start(SanctuaryMode.WORK))
        val replacement = checkNotNull(store.current.value)

        assertFalse(store.end(SanctuaryStore.END_PHRASE, reviewed.id))
        assertEquals(replacement, store.current.value)
        assertTrue(store.end(SanctuaryStore.END_PHRASE, replacement.id))
    }

    @Test fun panicExtensionIsExplicitAndKeepsOriginalDeadlineAsItsBase() {
        val fixture = Fixture()
        val store = fixture.open()
        assertTrue(store.start(SanctuaryMode.PANIC))
        val initial = checkNotNull(store.current.value)
        fixture.advance(120)
        assertFalse(store.extend(2))
        assertEquals(initial, store.current.value)
        assertTrue(store.extend(3))
        val extended = checkNotNull(fixture.open().current.value)
        assertEquals(initial.expiresAt + 3 * 3_600_000L, extended.expiresAt)
        assertEquals(1, extended.extensions)
        assertEquals(13 * 3_600_000L, store.remainingMillis(extended))
    }

    @Test fun failedStorageCommitNeverClaimsStartOrChangesExistingSession() {
        val fixture = Fixture()
        val store = fixture.open()
        fixture.disk.writable = false
        assertFalse(store.start(SanctuaryMode.PANIC))
        assertNull(store.current.value)
        fixture.disk.writable = true
        assertTrue(store.start(SanctuaryMode.PANIC))
        val initial = store.current.value
        fixture.disk.writable = false
        assertFalse(store.extend(3))
        assertFalse(store.end(SanctuaryStore.END_PHRASE))
        assertEquals(initial, store.current.value)
    }

    @Test fun runningSessionKeepsItsOptionsAfterPresetEditsAndProcessRecreation() {
        val fixture = Fixture()
        val store = fixture.open()
        val defaults = store.preset(SanctuaryMode.PANIC)
        val options = defaults.copy(
            enableDnd = true, offerPinning = true, enableGuardian = false, allowExternalApps = false,
        )
        assertTrue(store.savePreset(SanctuaryMode.PANIC, options))
        assertTrue(store.start(SanctuaryMode.PANIC))
        assertTrue(store.savePreset(SanctuaryMode.PANIC, defaults))
        assertTrue(store.extend(1))
        fixture.disk.snapshot = SanctuaryCodec.decode(SanctuaryCodec.encode(checkNotNull(fixture.disk.snapshot)))
        val restored = fixture.open()
        val active = checkNotNull(restored.current.value)
        assertEquals(defaults, restored.preset(SanctuaryMode.PANIC))
        assertTrue(active.enableDnd)
        assertTrue(active.offerPinning)
        assertFalse(active.enableGuardian)
        assertFalse(active.allowExternalApps)
    }

    @Test fun legacyRecordsKeepTheirSessionAndUseCompatibleOptionDefaults() {
        val fixture = Fixture()
        val store = fixture.open()
        val legacyPreset = store.preset(SanctuaryMode.WORK)
        assertTrue(store.savePreset(SanctuaryMode.WORK, legacyPreset))
        assertTrue(store.start(SanctuaryMode.WORK))
        val original = checkNotNull(fixture.disk.snapshot)
        val legacyJson = JSONObject(SanctuaryCodec.encode(original).decodeToString())
        val preset = legacyJson.getJSONObject("presets").getJSONObject(SanctuaryMode.WORK.name)
        val session = legacyJson.getJSONObject("session")
        for (field in listOf("enableDnd", "offerPinning", "enableGuardian", "allowExternalApps")) {
            preset.remove(field)
            session.remove(field)
        }
        assertEquals(original, SanctuaryCodec.decode(legacyJson.toString().encodeToByteArray()))
    }

    @Test fun foldTestUsesFiveMinutesAndLeavesSavedModeAndItsRestrictionsIntact() {
        val fixture = Fixture()
        val store = fixture.open()
        val preset = store.preset(SanctuaryMode.WORK).copy(
            enableDnd = true,
            offerPinning = true,
            enableGuardian = false,
            blockedNovaApps = setOf("web:distraction"),
            allowWhatsApp = true,
        )
        assertTrue(store.savePreset(SanctuaryMode.WORK, preset))
        assertTrue(store.startFoldTest(SanctuaryMode.WORK))
        val session = checkNotNull(store.current.value)
        assertEquals(300_000L, store.remainingMillis(session))
        assertFalse(session.enableDnd)
        assertFalse(session.offerPinning)
        assertTrue(session.enableGuardian)
        assertTrue(session.allowWhatsApp)
        assertFalse(session.allowsNovaApp("web:distraction"))
        assertTrue(session.allowsNovaApp("web:installed-after-start"))
        assertEquals(preset, fixture.open().preset(SanctuaryMode.WORK))
        fixture.advance(5)
        assertNull(fixture.open().current.value)
    }

    @Test fun legacyExplicitRemovalsArePreservedWithoutDenyingOtherInternalApps() {
        val fixture = Fixture()
        val store = fixture.open()
        val previous = store.preset(SanctuaryMode.WORK).copy(novaApps = emptySet())
        assertTrue(store.savePreset(SanctuaryMode.WORK, previous))
        assertTrue(store.start(SanctuaryMode.WORK))
        val legacy = JSONObject(SanctuaryCodec.encode(checkNotNull(fixture.disk.snapshot)).decodeToString())
        listOf(legacy.getJSONObject("presets").getJSONObject("WORK"), legacy.getJSONObject("session")).forEach {
            it.remove("blockedNovaApps")
            it.remove("allowWhatsApp")
        }
        val migrated = SanctuaryCodec.decode(legacy.toString().encodeToByteArray())
        assertEquals(setOf("nova-calculator"), migrated.presets.getValue(SanctuaryMode.WORK).blockedNovaApps)
        val session = checkNotNull(migrated.session)
        assertFalse(session.allowsNovaApp("nova-calculator"))
        assertTrue(session.allowsNovaApp("gallery"))
        assertFalse(session.allowsNovaApp("chat"))
    }

    @Test fun liveAndroidApprovalsPersistAndAuditWithoutChangingSessionOptions() {
        val fixture = Fixture()
        val store = fixture.open()
        val original = store.preset(SanctuaryMode.WORK).copy(allowExternalApps = false, enableDnd = true)
        assertTrue(store.savePreset(SanctuaryMode.WORK, original))
        assertTrue(store.start(SanctuaryMode.WORK))
        val live = checkNotNull(store.current.value)
        assertFalse(store.saveAndroidApprovals(live.id, SanctuaryMode.GAMING, setOf("com.example.work")))
        fixture.disk.writable = false
        assertFalse(store.saveAndroidApprovals(live.id, SanctuaryMode.WORK, setOf("com.example.work")))
        assertEquals(live, store.current.value)
        fixture.disk.writable = true
        assertTrue(store.saveAndroidApprovals(live.id, SanctuaryMode.WORK, setOf("com.example.work")))
        fixture.disk.snapshot = SanctuaryCodec.decode(SanctuaryCodec.encode(checkNotNull(fixture.disk.snapshot)))
        val reopened = fixture.open()
        assertEquals(live.copy(androidApps = setOf("com.example.work")), reopened.current.value)
        assertEquals(original.copy(androidApps = setOf("com.example.work")), reopened.preset(SanctuaryMode.WORK))
        assertTrue(reopened.approvalHistory().any { it.packageName == "com.example.work" && it.approved })
        assertTrue(reopened.approvalHistory().any { it.packageName == "com.google.android.apps.maps" && !it.approved })
        assertTrue(reopened.end(SanctuaryStore.END_PHRASE))
        assertTrue(reopened.start(SanctuaryMode.WORK))
        assertFalse(reopened.saveAndroidApprovals(live.id, SanctuaryMode.WORK, emptySet()))
        assertEquals(setOf("com.example.work"), reopened.current.value?.androidApps)
    }

    @Test fun serializedStateIsBoundedAndCarriesOnlySessionMetadata() {
        val fixture = Fixture()
        val store = fixture.open()
        repeat(35) {
            assertTrue(store.start(SanctuaryMode.GAMING))
            assertTrue(store.end(SanctuaryStore.END_PHRASE))
        }
        assertTrue(store.start(SanctuaryMode.WORK))
        val snapshot = checkNotNull(fixture.disk.snapshot)
        assertEquals(30, snapshot.history.size)
        assertEquals(snapshot, SanctuaryCodec.decode(SanctuaryCodec.encode(snapshot)))
    }

    private fun Fixture.adaptiveSession(): SanctuarySession = SanctuarySession(
        id = "b7196b20-29e8-4e12-8f84-9e0dfc979b42", mode = SanctuaryMode.SELF_CARE, startedAt = now.wall,
        expiresAt = now.wall + 15 * 60_000L, androidApps = setOf("com.example.music"),
        novaApps = setOf("mind"), extensions = 0, elapsedExpiry = now.elapsed + 15 * 60_000L,
        bootCount = now.boot, enableDnd = false, offerPinning = false,
        enableGuardian = false, allowWhatsApp = false, adaptiveReason = AdaptiveSanctuaryReason.THREAT_LIKE,
    ).also { disk.snapshot = SanctuarySnapshot(session = it) }

    @Test fun ownerReviewedAdaptiveExtensionIsBoundedAndPersistsWithoutChangingProtection() {
        val fixture = Fixture()
        val original = fixture.adaptiveSession()
        val store = fixture.open()
        assertFalse(store.extendAdaptiveReviewed(original, 15) { true })
        assertFalse(store.extendAdaptiveReviewed(original, 120) { true })
        assertFalse(store.extendAdaptiveReviewed(original, 30) { false })
        fixture.disk.writable = false
        assertFalse(store.extendAdaptiveReviewed(original, 30) { true })
        assertEquals(original, store.current.value)
        fixture.disk.writable = true
        fixture.advance(3)
        assertTrue(store.extendAdaptiveReviewed(original, 30) { true })
        val extended = checkNotNull(store.current.value)
        assertEquals(original.copy(expiresAt = original.expiresAt + 300_000L,
            elapsedExpiry = original.elapsedExpiry + 300_000L, extensions = 1,
            adaptiveExtensionOffsetsMillis = listOf(180_000L)), extended)
        assertFalse(store.extendAdaptiveReviewed(original, 30) { true })
        assertEquals(17 * 60_000L, store.remainingMillis(extended))
        fixture.disk.snapshot = SanctuaryCodec.decode(SanctuaryCodec.encode(checkNotNull(fixture.disk.snapshot)))
        assertEquals(extended, fixture.open().current.value)
        repeat(2) {
            assertTrue(store.extendAdaptiveReviewed(checkNotNull(store.current.value), 30) { true })
        }
        assertFalse(store.extendAdaptiveReviewed(checkNotNull(store.current.value), 30) { true })
        fixture.now = fixture.now.copy(boot = fixture.now.boot + 1)
        assertFalse(store.extendAdaptiveReviewed(checkNotNull(store.current.value), 60) { true })
        assertNull(store.current.value)
        assertEquals(3, store.history().first().extensions)
        assertEquals(listOf(180_000L, 180_000L, 180_000L), store.history().first().adaptiveExtensionOffsetsMillis)
        assertEquals(store.history(), SanctuaryCodec.decode(SanctuaryCodec.encode(
            checkNotNull(fixture.disk.snapshot))).history)
    }

    @Test fun adaptiveExtensionOffsetsUseElapsedTimeAndPreserveLegacyUnknowns() {
        val fixture = Fixture()
        val original = fixture.adaptiveSession()
        // Existing aggregate extension count with no event timestamps: still valid.
        val legacy = original.copy(extensions = 1, expiresAt = original.expiresAt + 300_000L,
            elapsedExpiry = original.elapsedExpiry + 300_000L)
        fixture.disk.snapshot = SanctuaryCodec.decode(SanctuaryCodec.encode(SanctuarySnapshot(session = legacy)))
        val store = fixture.open()
        assertTrue(checkNotNull(store.current.value).adaptiveExtensionOffsetsMillis.isEmpty())
        fixture.advance(4)
        fixture.now = fixture.now.copy(wall = fixture.now.wall - 60_000L)
        assertTrue(store.extendAdaptiveReviewed(legacy, 30) { true })
        val actual = checkNotNull(store.current.value)
        assertEquals(2, actual.extensions)
        assertEquals(listOf(240_000L), actual.adaptiveExtensionOffsetsMillis)
        assertEquals(actual, SanctuaryCodec.decode(SanctuaryCodec.encode(
            checkNotNull(fixture.disk.snapshot))).session)
        val damaged = actual.copy(adaptiveExtensionOffsetsMillis = listOf(240_000L, 180_000L))
        // Malformed informational history must not drop active protection.
        assertEquals(actual.copy(adaptiveExtensionOffsetsMillis = emptyList()),
            SanctuaryCodec.decode(SanctuaryCodec.encode(SanctuarySnapshot(session = damaged))).session)
    }

    @Test fun adaptiveDndRequiresSeparateOwnerReviewAndDoesNotChangeOtherRules() {
        val fixture = Fixture()
        val original = fixture.adaptiveSession()
        val store = fixture.open()
        assertFalse(store.setAdaptiveDndReviewed(original, true) { false })
        fixture.disk.writable = false
        assertFalse(store.setAdaptiveDndReviewed(original, true) { true })
        fixture.disk.writable = true
        assertTrue(store.setAdaptiveDndReviewed(original, true) { true })
        val active = checkNotNull(store.current.value)
        assertEquals(original.copy(enableDnd = true), active)
        assertFalse(store.setAdaptiveDndReviewed(original, false) { true })
        assertTrue(store.setAdaptiveDndReviewed(active, false) { true })
        assertEquals(original, store.current.value)
        assertTrue(store.end(SanctuaryStore.END_PHRASE))
        assertTrue(store.start(SanctuaryMode.SELF_CARE))
        val manual = checkNotNull(store.current.value)
        assertFalse(store.setAdaptiveDndReviewed(manual, true) { true })
        assertFalse(store.extendAdaptiveReviewed(manual, 60) { true })
    }
}
