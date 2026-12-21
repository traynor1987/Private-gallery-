package uk.co.traynor.privategallery.core.guardian

import android.app.UiAutomation
import android.content.ComponentName
import android.content.SharedPreferences
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Controller-level tests on a disposable API 37 debug emulator only. No archive, cloud,
 * real incoming messages, actual app launches or DND changes. One method exercises a
 * disposable manual fold-test session without altering preset settings. */
@RunWith(AndroidJUnit4::class)
class GuardianWhatsUpPauseController107Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val pause = GuardianWhatsUpPause

    @Test fun durablePresentationDismissalAndRestorePreserveProtectionAndRejectStaleAuthority() = withFixture {
        val archive = GuardianCaptureStore(context)
        val now = guardianInboxClock(context)
        val days = GuardianCapture.retention(context)
        // Existing withFixture admits only disposable API 37 debug emulator. Never clear
        // another fixture's data or accept an archive left populated by another case.
        check(archive.inboxRows(days, now).isEmpty())
        val profile = adaptiveGuardianMainProfile(context)
        check(profile >= 0)
        val event = GuardianCaptureEvent(profile, "shortcut:adaptive-dismissal-fixture", now.wall,
            listOf(GuardianCaptureEntry(now.wall, "synthetic", "I will hit you.")),
            captureAccount = "MAIN_WHATSAPP")
        try {
            assertTrue(archive.append(event, days, now.wall, assess = false, clock = now).allDurable)
            archive.assessCaptured(event, days, now, classifyWithoutExamples = true)
            val original = archive.whatsUpRows(days, now).single()
            val settings = GuardianAdaptiveSettings.read(context)
            val proposed = checkNotNull(original.adaptiveRecommendation(settings, true, profile, now.wall))
            assertEquals(GuardianInboxSection.COOLING, original.section)
            assertFalse(archive.setAdaptiveSuggestionDismissed(proposed, true, days) { false })
            assertNull(GuardianCaptureStore(context).whatsUpRows(days, now).single().adaptiveDismissedKey)
            assertTrue(archive.setAdaptiveSuggestionDismissed(proposed, true, days) { true })
            val reopened = GuardianCaptureStore(context).whatsUpRows(days, now).single()
            assertEquals(original.copy(adaptiveDismissedKey = AdaptiveGuardianActionPolicy.presentationKey(proposed)), reopened)
            assertNull(pause.current(context))
            assertNull(SanctuaryStore.get(context).current.value)
            assertFalse(archive.setAdaptiveSuggestionDismissed(AdaptiveGuardianPolicy.Recommendation(proposed.source(), proposed.scope(), proposed.minutes() - 1), false, days) { true })
            val permit = checkNotNull(AdaptiveGuardianActionPolicy.approve(proposed,
                AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS, true, true, SystemClock.elapsedRealtime()))
            assertEquals(GuardianAdaptiveActionResult.REJECTED, archive.dispatchAdaptiveAction(permit,
                AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS, days) { true })
            assertTrue(archive.setAdaptiveSuggestionDismissed(proposed, false, days) { true })
            assertEquals(original, GuardianCaptureStore(context).whatsUpRows(days, now).single())
            assertNull(pause.current(context))
            assertNull(SanctuaryStore.get(context).current.value)
        } finally { archive.clear() }
    }

    @Test fun immediateMainPauseFromCurrentEncryptedRowIsExactCappedAndCancellable() = withFixture {
        val archive = GuardianCaptureStore(context)
        val now = guardianInboxClock(context)
        val days = GuardianCapture.retention(context)
        check(archive.inboxRows(days, now).isEmpty())
        val profile = adaptiveGuardianMainProfile(context)
        check(profile >= 0)
        val event = GuardianCaptureEvent(profile, "shortcut:immediate-main-pause-fixture", now.wall,
            listOf(GuardianCaptureEntry(now.wall, "synthetic", "I will hit you.")),
            captureAccount = "MAIN_WHATSAPP")
        val action = AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS
        try {
            assertTrue(archive.append(event, days, now.wall, assess = false, clock = now).allDurable)
            archive.assessCaptured(event, days, now, classifyWithoutExamples = true)
            val row = archive.whatsUpRows(days, now).single()
            val settings = GuardianAdaptiveSettings.read(context)
            val proposed = checkNotNull(row.adaptiveRecommendation(settings, true, profile, now.wall))
            fun permit(requested: AdaptiveGuardianActionPolicy.Action = action) =
                checkNotNull(AdaptiveGuardianActionPolicy.approve(proposed, requested, true, true,
                    SystemClock.elapsedRealtime()))
            assertEquals(GuardianAdaptiveActionResult.REJECTED,
                archive.dispatchAdaptiveAction(permit(AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS),
                    action, days) { true })
            assertEquals(GuardianAdaptiveActionResult.REJECTED,
                archive.dispatchAdaptiveAction(permit(), action, days) { false })
            assertNull(pause.current(context))
            assertTrue(pause.arm(context, true))
            val armed = checkNotNull(pause.current(context))
            assertEquals(GuardianAdaptiveActionResult.REJECTED,
                archive.dispatchAdaptiveAction(permit(), action, days) { true })
            assertEquals(armed, pause.current(context))
            assertTrue(pause.revokeReviewed(context, armed) { true })

            val once = permit()
            assertEquals(GuardianAdaptiveActionResult.MAIN_ROWS_PAUSED,
                archive.dispatchAdaptiveAction(once, action, days) { true })
            val active = checkNotNull(pause.current(context))
            assertTrue(active.active)
            assertFalse(active.restrictNovaLaunch)
            assertFalse(active.quietNovaNotices)
            assertFalse(active.automaticSanctuary)
            assertTrue(active.expires - SystemClock.elapsedRealtime() in 1L..(proposed.minutes() * 60_000L))
            assertTrue(pause.blocks(context, row))
            assertFalse(pause.blocks(context, row.copy(captureAccount = "FRIENDS_WHATSAPP")))
            assertFalse(pause.blocks(context, row.copy(conversation = row.conversation?.copy(profile = profile + 1))))
            assertFalse(pause.blocksNovaLaunch(context, GUARDIAN_WHATSAPP, true))
            assertFalse(pause.quietNovaNotice(context, row))
            assertNull(SanctuaryStore.get(context).current.value)
            assertEquals(GuardianAdaptiveActionResult.REJECTED,
                archive.dispatchAdaptiveAction(once, action, days) { true })
            assertEquals(GuardianAdaptiveActionResult.REJECTED,
                archive.dispatchAdaptiveAction(permit(), action, days) { true })
            assertEquals(active, pause.current(context))
            assertFalse(pause.revokeReviewed(context, active) { false })
            assertTrue(pause.revokeReviewed(context, active) { true })
            assertNull(pause.current(context))
            assertFalse(pause.blocks(context, row))
            assertEquals(row, GuardianCaptureStore(context).whatsUpRows(days, now).single())
        } finally { pause.revoke(); archive.clear() }
    }

    @Test fun exactOwnerConsentAndLaunchBoundaryKeepFriendsAndPhoneAvailable() = withFixture {
        assertFalse(pause.arm(context, false, restrictNovaLaunch = true, quietNovaNotices = true))
        assertTrue(pause.arm(context, true, restrictNovaLaunch = true, quietNovaNotices = true))
        val armed = checkNotNull(pause.current(context))
        val row = assessed(armed.profile)
        assertFalse(pause.activate(context, row.copy(time = armed.armedWall - 1)) { true })
        assertFalse(pause.activate(context, row.copy(captureAccount = "FRIENDS_WHATSAPP")) { true })
        assertFalse(pause.activate(context, row.copy(conversation = row.conversation?.copy(profile = armed.profile + 1))) { true })
        assertFalse(pause.activate(context, row.copy(partialCapture = true)) { true })
        assertFalse(pause.activate(context, row.copy(reviewed = true)) { true })
        assertTrue(pause.activate(context, row) { true })
        assertTrue(checkNotNull(pause.current(context)).active)
        assertTrue(pause.blocks(context, row))
        assertTrue(pause.quietNovaNotice(context, row))
        assertFalse(pause.quietNovaNotice(context, row.copy(captureAccount = "FRIENDS_WHATSAPP")))

        var starts = 0
        fun simulatedStart() { starts++ }
        assertTrue(runCatching { pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, true, ::simulatedStart) }.isFailure)
        assertEquals(0, starts)
        pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, false, ::simulatedStart)
        pause.withNovaLaunchPolicy(context, "com.android.dialer", true, ::simulatedStart)
        assertEquals(2, starts)
        assertFalse(pause.activate(context, row) { true })
        assertNull(SanctuaryStore.get(context).current.value)

        pause.revoke()
        assertFalse(pause.blocks(context, row))
        pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, true, ::simulatedStart)
        assertEquals(3, starts)
    }

    @Test fun confirmedSettingsAndCurrentOwnerAreRequiredAtCommit() = withFixture {
        val displayed = GuardianAdaptiveSettings.read(context)
        assertTrue(GuardianAdaptiveSettings.save(context, displayed.copy(maximumMinutes = 30)))
        assertFalse(pause.armReviewed(context, displayed, true, true) { true })
        assertNull(pause.current(context))
        val current = GuardianAdaptiveSettings.read(context)
        var checks = 0
        assertFalse(pause.armReviewed(context, current, true, true) { ++checks == 1 })
        assertNull(pause.current(context))
        assertTrue(pause.armReviewed(context, current, false, false) { true })
        assertFalse(checkNotNull(pause.current(context)).restrictNovaLaunch)
    }

    @Test fun staleCancelCannotRevokeNewPermissionButCanCancelSameActivatedGrant() = withFixture {
        val settings = GuardianAdaptiveSettings.read(context)
        assertTrue(pause.armReviewed(context, settings, true, false) { true })
        val old = checkNotNull(pause.current(context))
        assertFalse(pause.revokeReviewed(context, old) { false })
        assertEquals(old, pause.current(context))
        assertTrue(pause.revokeReviewed(context, old) { true })
        assertTrue(pause.armReviewed(context, settings, false, false) { true })
        val current = checkNotNull(pause.current(context))
        assertNotEquals(old.consentId, current.consentId)
        assertFalse(pause.revokeReviewed(context, old) { true })
        assertEquals(current, pause.current(context))
        assertTrue(pause.activate(context, assessed(current.profile)) { true })
        assertTrue(checkNotNull(pause.current(context)).active)
        assertTrue(pause.revokeReviewed(context, current) { true })
        assertNull(pause.current(context))
    }

    @Test fun captureAuthorizationLossRetiresArmedConsent() = withFixture {
        assertTrue(pause.arm(context, true))
        val row = assessed(checkNotNull(pause.current(context)).profile)
        assertFalse(pause.activate(context, row) { false })
        assertNull(pause.current(context))
        assertFalse(pause.activate(context, row) { true })
    }

    @Test fun successfulManualSanctuarySupersedesConsentEvenWhenEndedBeforeNextPolicyRead() = withFixture {
        val store = SanctuaryStore.get(context)
        assertTrue(pause.arm(context, true, restrictNovaLaunch = true))
        val row = assessed(checkNotNull(pause.current(context)).profile)
        assertFalse(pause.withManualSanctuaryStart { false })
        assertNotNull(pause.current(context))
        // A fold-test session deliberately does not enable DND or pinning. This disposable
        // emulator case uses the real store start/end path, and never changes presets.
        try {
            assertTrue(store.startFoldTest(SanctuaryMode.SELF_CARE))
            val manual = checkNotNull(store.current.value)
            assertFalse(manual.enableDnd)
            assertFalse(manual.offerPinning)
            assertTrue(store.end(SanctuaryStore.END_PHRASE, manual.id))
            assertNull(pause.current(context))
            assertFalse(pause.activate(context, row) { true })
            assertTrue(pause.arm(context, true))
        } finally {
            store.current.value?.let { store.end(SanctuaryStore.END_PHRASE, it.id) }
        }
    }

    @Test fun launchAlreadyAdmittedCompletesBeforeConcurrentActivation() = withFixture {
        assertTrue(pause.arm(context, true, restrictNovaLaunch = true))
        val row = assessed(checkNotNull(pause.current(context)).profile)
        val workers = Executors.newFixedThreadPool(2)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val activating = CountDownLatch(1)
        try {
            val launch = workers.submit<Boolean> {
                pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, true) {
                    entered.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val activation = workers.submit<Boolean> {
                activating.countDown()
                pause.activate(context, row) { true }
            }
            assertTrue(activating.await(5, TimeUnit.SECONDS))
            // An activation cannot finish while an admitted handoff holds the policy boundary.
            assertTrue(runCatching { activation.get(200, TimeUnit.MILLISECONDS) }.exceptionOrNull() is TimeoutException)
            release.countDown()
            assertTrue(launch.get(5, TimeUnit.SECONDS))
            assertTrue(activation.get(5, TimeUnit.SECONDS))
            var launched = false
            assertTrue(runCatching { pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, true) { launched = true } }.isFailure)
            assertFalse(launched)
            assertEquals("Friends", pause.withNovaLaunchPolicy(context, GUARDIAN_WHATSAPP, false) { "Friends" })
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test fun automaticSanctuaryRequiresExactPresetAndSevereRow() = withFixture {
        val store = SanctuaryStore.get(context)
        val policy = store.guardianSanctuaryReview()
        val preset = policy.preset
        val settings = GuardianAdaptiveSettings.read(context)
        assertFalse("Automatic Sanctuary checkpoint 1", pause.armSanctuaryReviewed(context, settings, policy.copy(preset=preset.copy(minutes = preset.minutes + 1))) { true })
        assertFalse("Automatic Sanctuary checkpoint 2", pause.armSanctuaryReviewed(context, settings, policy) { false })
        assertTrue("Automatic Sanctuary checkpoint 3", pause.armSanctuaryReviewed(context, settings, policy) { true })
        val armed = checkNotNull(pause.current(context))
        assertTrue("Automatic Sanctuary checkpoint 4", armed.automaticSanctuary)
        val row = assessed(armed.profile)
        assertFalse("Automatic Sanctuary checkpoint 5", pause.activate(context, row.copy(captureAccount = "FRIENDS_WHATSAPP")) { true })
        assertFalse("Automatic Sanctuary checkpoint 6", pause.activate(context, row.copy(partialCapture = true)) { true })
        assertNull("Automatic Sanctuary checkpoint 7", store.current.value)
        try {
            assertTrue("Automatic Sanctuary checkpoint 8", pause.activate(context, row) { true })
            val session = checkNotNull(store.current.value)
            assertEquals(SanctuaryMode.SELF_CARE, session.mode)
            assertEquals(preset.androidApps, session.androidApps)
            assertEquals(preset.novaApps, session.novaApps)
            assertFalse("Automatic Sanctuary checkpoint 9", session.enableDnd)
            assertFalse("Automatic Sanctuary checkpoint 10", session.enableGuardian)
            assertFalse("Automatic Sanctuary checkpoint 11", session.offerPinning)
            assertFalse("Automatic Sanctuary checkpoint 12", session.allowWhatsApp)
            assertTrue("Automatic Sanctuary checkpoint 13", session.expiresAt - session.startedAt <= 15 * 60_000L)
            assertNull("Automatic Sanctuary checkpoint 14", pause.current(context))
            assertFalse("Automatic Sanctuary checkpoint 15", pause.activate(context, row) { true })
        } finally {
            store.current.value?.let { store.end(SanctuaryStore.END_PHRASE, it.id) }
        }
    }

    @Test fun automaticSanctuaryRetiresConsentWhenLauncherPolicyChanges() = withFixture {
        val store=SanctuaryStore.get(context)
        val policy=store.guardianSanctuaryReview()
        val settings=GuardianAdaptiveSettings.read(context)
        val old=policy.launcher.visibility
        assertFalse(pause.armSanctuaryReviewed(context,settings,policy.copy(launcher=policy.launcher.copy(autoEnrolFriends=!policy.launcher.autoEnrolFriends))) { true })
        assertTrue(pause.armSanctuaryReviewed(context,settings,policy){true})
        val row=assessed(checkNotNull(pause.current(context)).profile)
        try {
            assertTrue(store.saveLauncherVisibility(old.copy(hideBlockedApps=!old.hideBlockedApps)))
            assertFalse(pause.activate(context,row){true})
            assertNull(pause.current(context))
            assertNull(store.current.value)
            assertFalse(pause.armSanctuaryReviewed(context,settings,policy){true})
        } finally {
            assertTrue(store.saveLauncherVisibility(old))
        }
    }

    @Test fun drivingModeRetiresArmedGuardianConsent() = withFixture {
        val previous=uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)
        try {
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL.activate(context)
            assertTrue(pause.arm(context,true))
            val row=assessed(checkNotNull(pause.current(context)).profile)
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.DRIVING.activate(context)
            assertNull(pause.current(context))
            assertFalse(pause.activate(context,row){true})
            assertNull(SanctuaryStore.get(context).current.value)
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL.activate(context)
            assertFalse(pause.activate(context,row){true})
        }finally { previous.activate(context) }
    }

    private fun assessed(profile: Long): GuardianInboxRow {
        val now = System.currentTimeMillis()
        return GuardianInboxRow("a".repeat(64), now, GuardianInboxSection.COOLING, 60_000L,
            assessment = GuardianAssessment.UPSETTING,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, profile, "shortcut:synthetic"),
            patterns = setOf(NovaBrainPattern.THREAT), captureAccount = "MAIN_WHATSAPP",
            partialCapture = false, localModelVersion = 2)
    }

    private inline fun withFixture(test: () -> Unit) {
        check(Build.VERSION.SDK_INT == 37 && BuildConfig.DEBUG && !BuildConfig.NOVAOS_TEST_EDITION &&
            context.packageName.endsWith(".hiddenprototype") && shell("getprop ro.kernel.qemu").trim() == "1")
        check(SanctuaryStore.get(context).refresh() == null && pause.current(context) == null)
        val capture = context.getSharedPreferences("nova_guardian_capture", 0)
        val adaptive = GuardianAdaptiveSettings.preferences(context)
        val keys = listOf(capture to listOf("enabled", "include_main_whatsapp"),
            adaptive to listOf("enabled", "maximum_minutes"))
        val settings = keys.map { (prefs, names) -> prefs to names.associateWith { prefs.all[it] } }
        val hadAccess = GuardianNotificationListener.hasAccess(context)
        val listener = ComponentName(context, GuardianNotificationListener::class.java).flattenToString()
        try {
            if (!hadAccess) shell("cmd notification allow_listener $listener")
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (!GuardianNotificationListener.hasConnectedAccess(context) && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
            assertTrue("Fixture listener did not connect", GuardianNotificationListener.hasConnectedAccess(context))
            assertTrue(capture.edit().putBoolean("enabled", true).putBoolean("include_main_whatsapp", true).commit())
            assertTrue(GuardianAdaptiveSettings.save(context, GuardianAdaptiveSettings(true, 15)))
            test()
        } finally {
            pause.revoke()
            settings.forEach { (prefs, snapshot) ->
                val editor = prefs.edit()
                snapshot.forEach { (key, value) -> restore(editor, key, value) }
                assertTrue(editor.commit())
            }
            if (!hadAccess) shell("cmd notification disallow_listener $listener")
        }
    }

    private fun restore(editor: SharedPreferences.Editor, key: String, value: Any?) {
        when (value) {
            null -> editor.remove(key)
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            else -> error("Unexpected fixture preference type")
        }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).executeShellCommand(command)
    ).use { it.readBytes().decodeToString() }
}

