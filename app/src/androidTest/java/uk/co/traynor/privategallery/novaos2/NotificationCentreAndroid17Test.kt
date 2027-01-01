package uk.co.traynor.privategallery.novaos2

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.UserManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_WHATSAPP
import uk.co.traynor.privategallery.core.guardian.GuardianAlertRouting
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureEntry
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureEvent
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianConversationKey
import uk.co.traynor.privategallery.core.guardian.GuardianPresentationMode
import uk.co.traynor.privategallery.core.guardian.GuardianTrustedContactKey
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsAppBrand
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpIdentity
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.launcher.GuardianSafeNotifications
import uk.co.traynor.privategallery.launcher.CentreWhatsUpPreview
import uk.co.traynor.privategallery.launcher.centreReadPreviewReceipts
import uk.co.traynor.privategallery.launcher.LauncherGesture
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.NovaLauncherScreen
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class NotificationCentreAndroid17Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    @Test fun coverDefaultSwipeOpensNotificationsAndDashboardStillOpensControls() =
        verifyRoutes("cover", LauncherGesture.NONE)

    @Test fun innerPreviouslySavedWorkspaceSwipeOpensNotifications() =
        verifyRoutes("inner", LauncherGesture.SWIPE_DOWN)

    private fun verifyRoutes(display: String, gesture: LauncherGesture) {
        val protected = mutableStateOf(false)
        var workspaceOpens = 0
        compose.setContent {
            NovaLauncherScreen(NovaLauncherState(configured = true, workspaceGesture = gesture),
                emptyList(), emptyList(), emptyMap(), true, false,
                actions().copy(openWorkspace = { workspaceOpens++ }), launcherProtected = protected.value,
                novaSystems = platform())
        }
        swipeHomeHeader()
        compose.onNodeWithTag("notification-centre-$display").assertIsDisplayed()
        compose.onNodeWithTag("control-centre-$display").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, workspaceOpens)
            assertTrue(compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        captureNovaOwnerView(compose.activity, "notification-centre-$display")
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { output ->
            val folder = java.io.File(output, "nova115-updates-about").apply { check(isDirectory || mkdirs()) }
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(folder, "notifications-$display.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        compose.onNodeWithTag("notification-centre-filter-messages").assertIsDisplayed().performClick()
        compose.onNodeWithText("What’s Up").assertIsDisplayed()
        compose.onNodeWithText("Android notifications").assertDoesNotExist()
        compose.onNodeWithTag("notification-centre-filter-android").performClick()
        compose.onNodeWithText("Android notifications").assertIsDisplayed()
        compose.onNodeWithText("What’s Up").assertDoesNotExist()
        compose.onNodeWithTag("notification-centre-filter-priority").performClick()
        compose.onNodeWithText("Priority protection").assertIsDisplayed()
        compose.onNodeWithText("What’s Up").assertDoesNotExist()
        compose.onNodeWithText("Android notifications").assertDoesNotExist()
        compose.onNodeWithTag("notification-centre-filter-all").performClick()
        compose.onNodeWithText("Control Centre").performClick()
        awaitControls(display)
        captureNovaOwnerView(compose.activity, "control-centre-$display", secure = false)
        compose.onNodeWithTag("control-open-notification-centre").performScrollTo().performClick()
        compose.onNodeWithTag("notification-centre-$display").assertIsDisplayed()
        compose.runOnIdle { protected.value = true }
        compose.onNodeWithTag("notification-centre-$display").assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Control Centre").assertDoesNotExist()
        compose.runOnIdle { protected.value = false }
        compose.onNodeWithContentDescription("Open Control Centre").performClick()
        awaitControls(display)
    }

    @Test fun coverFooterNotificationActionIsDistinctFromControlCentre() {
        val protected = mutableStateOf(false)
        val state = NovaLauncherState(configured = true)
        compose.setContent {
            NovaLauncherScreen(state, emptyList(), emptyList(), emptyMap(), true, false,
                actions(), launcherProtected = protected.value, novaSystems = platform())
        }
        // The visual bell is retired; the pager's accessibility action is retained.
        compose.onNodeWithTag("launcher-open-notifications").assertDoesNotExist()
        val action = compose.onNodeWithTag("launcher-open-drawer").assertIsDisplayed()
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "Open Nova notifications" }
        compose.runOnIdle { assertTrue(action.action()) }
        compose.onNodeWithTag("notification-centre-cover").assertIsDisplayed()
        compose.onNodeWithTag("control-centre-cover").assertDoesNotExist()
        compose.runOnIdle { protected.value = true }
        compose.onNodeWithTag("launcher-open-notifications").assertDoesNotExist()
        compose.onNodeWithTag("notification-centre-cover").assertDoesNotExist()
        val protectedActions = compose.onNodeWithTag("launcher-open-drawer").fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertFalse(protectedActions.any { it.label == "Open Nova notifications" })
        compose.runOnIdle { assertFalse(action.action()) }
        compose.onNodeWithTag("notification-centre-cover").assertDoesNotExist()
        compose.runOnIdle { protected.value = false }
        compose.onNodeWithContentDescription("Open Control Centre").performClick()
        awaitControls("cover")
    }

    @Test fun innerFooterControlCentreProvidesCutoutIndependentRoute() {
        val protected = mutableStateOf(false)
        compose.setContent {
            NovaLauncherScreen(NovaLauncherState(configured = true), emptyList(), emptyList(), emptyMap(), true, false,
                actions(), launcherProtected = protected.value, novaSystems = platform())
        }
        compose.onNodeWithTag("launcher-footer-control-centre").assertIsDisplayed().performClick()
        awaitControls("inner")
        compose.onNodeWithTag("notification-centre-inner").assertDoesNotExist()
        compose.runOnIdle { protected.value = true }
        compose.onNodeWithTag("launcher-footer-control-centre").assertDoesNotExist()
    }

    @Test fun coverShowsRealAndroidNotificationWithoutOpeningOrRemovingIt() = withListener {
        showPanels(NovaSystemId.NOTIFICATIONS, wide = false)
        val tag = "nova-notification-centre-fixture"
        try {
            val result = shell("cmd notification post -t Harmless-status $tag Harmless-fixture")
            check(result.contains("posting") || result.contains("posted")) { result }
            compose.waitUntil(15_000) {
                GuardianNotificationListener.centreNotifications(context)?.any { it.tag == tag } == true &&
                    compose.onAllNodesWithText("Active notification").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Harmless-fixture").assertDoesNotExist()
            assertTrue(GuardianNotificationListener.centreNotifications(context).orEmpty().any { it.tag == tag })
            shell("input swipe 125 1 125 440 300")
            compose.waitUntil(5_000) {
                shell("dumpsys window displays").lineSequence().any {
                    "mCurrentFocus" in it && it.contains("NotificationShade", ignoreCase = true)
                }
            }
        } finally {
            shell("cmd statusbar collapse")
        }
    }

    @Test fun coverWhatsUpShowsOnlyPreviouslyApprovedCurrentlySafePreviewWithoutReadingIt() = withListener {
        check(shell("getprop ro.kernel.qemu").trim() == "1")
        val prefs = GuardianSafeNotifications.prefs(context)
        check(!GuardianCapture.isEnabled(context) && prefs.all.isEmpty())
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val store = GuardianCaptureStore(context)
        val user = context.getSystemService(UserManager::class.java)!!.getSerialNumberForUser(Process.myUserHandle())
        val eventTime = System.currentTimeMillis()
        val identity = "person-key:test-notification-centre"
        val thread = "shortcut:notification-centre"
        val body = "Good morning."
        val trusted = GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, user, identity), "MAIN_WHATSAPP")
        val event = GuardianCaptureEvent(user, thread, eventTime,
            listOf(GuardianCaptureEntry(eventTime, thread, body, "Test courier")),
            captureAccount = "MAIN_WHATSAPP", whatsUpIdentity = GuardianWhatsUpIdentity(false, setOf(identity)))
        val now = guardianInboxClock(context)
        check(store.append(event, 7, eventTime, assess = false, clock = now).allDurable)
        store.assessCaptured(event, 7, now, classifyWithoutExamples = true)
        val row = store.notificationRows(event, 7, now).single()
        val ids = setOf(row.id)
        assertEquals(GuardianAssessmentReason.ROUTINE, row.assessmentReason)
        try {
            GuardianCapture.setEnabled(context, true, includeMain = true)
            compose.waitUntil(5_000) { GuardianCapture.isEnabled(context) }
            check(prefs.edit().putBoolean("enabled", true).putBoolean("main", true)
                .putBoolean("heads_up", false).putBoolean("alert_validated_preview", true).commit())
            GuardianSafeNotifications.setPresentationMode(context, GuardianPresentationMode.SMART)
            GuardianSafeNotifications.setAlertRouting(context, GuardianAlertRouting.SMART)
            GuardianSafeNotifications.setWhatsAppBrand(context, GuardianWhatsAppBrand.WHATS_UP)
            assertTrue(GuardianSafeNotifications.post(context, row))
            store.setWhatsUpContactTrusted(setOf(trusted), true)
            assertTrue(GuardianSafeNotifications.centreWhatsUpPreviews(context).isEmpty())
            assertTrue(GuardianSafeNotifications.post(context, row))
            showPanels(NovaSystemId.NOTIFICATIONS, wide = false)
            compose.waitUntil(12_000) { compose.onAllNodesWithText(body).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(body).performScrollTo().assertIsDisplayed()
            assertEquals("Main WhatsApp", GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = false).single().source)
            assertEquals(false, GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = false).single().read)
            captureNovaOwnerView(compose.activity, "notification-centre-cover-safe-fixture")
            compose.onNodeWithTag("notification-centre-filter-android").performScrollTo().performClick()
            compose.onNodeWithText(body).assertDoesNotExist()
            compose.onNodeWithTag("notification-centre-filter-messages").performScrollTo().performClick()
            compose.onNodeWithText(body).performScrollTo().assertIsDisplayed()
            assertFalse(store.whatsUpRows(7, now).single { it.id == row.id }.whatsUpRead)
            // Dismiss the Android alert without deleting the encrypted Guardian row.
            val manager = context.getSystemService(NotificationManager::class.java)!!
            val notice = manager.activeNotifications.single { it.tag?.endsWith(row.id) == true }
            manager.cancel(notice.tag, notice.id)
            compose.waitUntil(8_000) {
                GuardianSafeNotifications.centreWhatsUpPreviews(context).isEmpty() &&
                    compose.onAllNodesWithText("What’s Up history").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(body).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("notification-centre-clear-read").performScrollTo().assertIsNotEnabled()
            assertTrue(GuardianSafeNotifications.clearCentreReadPreviews(context,
                GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = true).mapTo(mutableSetOf()) { it.receipt }
            ).isEmpty())
            store.setWhatsUpConversationConcealed(thread, ids, true)
            compose.waitUntil(8_000) { compose.onAllNodesWithText(body).fetchSemanticsNodes().isEmpty() }
            assertFalse(store.whatsUpRows(7, now).single { it.id == row.id }.whatsUpRead)
            store.setWhatsUpConversationConcealed(thread, ids, false)
            check(store.markWhatsUpRead(ids, 7, now))
            compose.waitUntil(8_000) {
                GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = true).singleOrNull()?.read == true &&
                    compose.onAllNodesWithText(body).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("notification-centre-clear-read").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(8_000) { GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = true).isEmpty() }
            // Clearing the read preview cannot delete the encrypted original or reset its read marker.
            assertTrue(store.whatsUpRows(7, now).single { it.id == row.id }.whatsUpRead)
        } finally {
            GuardianSafeNotifications.cancelForRows(context, ids)
            store.setWhatsUpConversationConcealed(thread, ids, false)
            store.setWhatsUpContactTrusted(setOf(trusted), false)
            store.deleteInboxMessages(ids, includeTraining = false, now = now)
            GuardianCapture.setEnabled(context, false)
            compose.waitUntil(5_000) { !GuardianCapture.isEnabled(context) && !GuardianCapture.state.value.busy }
            // Capture disable itself writes a duplicate-notice preference. Clear only once the
            // worker is done, retaining the strict disposable empty baseline for later tests.
            check(prefs.edit().clear().commit())
        }
    }

    @Test fun centreGroupsActualDatesAndUnknownTimeWithoutInventingDates() {
        val zone = java.time.ZoneId.of("Europe/London")
        val today = java.time.LocalDate.of(2027, 1, 1)
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals("Today", centreNoticeDay(midnight, today, zone))
        assertEquals("Earlier", centreNoticeDay(midnight - 1, today, zone))
        assertEquals("Time unavailable", centreNoticeDay(0, today, zone))
    }

    @Test fun clearReadReceiptSelectionNeverTreatsDismissalAsRead() {
        val dismissed = listOf(CentreWhatsUpPreview("unread", "preview"),
            CentreWhatsUpPreview("read", "preview", read = true),
            CentreWhatsUpPreview("not-requested", "preview", read = true))
        assertEquals(setOf("read"), centreReadPreviewReceipts(dismissed, setOf("read", "unread", "active", "unknown")))
    }

    @Test fun coverContentProjectionExcludesMessagesAndPrivateBodies() {
        fun project(
            pkg: String, visibility: Int, category: String, public: Notification? = null,
        ): CentreAndroidNotice? {
            val notice = Notification.Builder(context, "fixture").setVisibility(visibility).setCategory(category)
                .setContentTitle("Fixture title").setContentText("Protected fixture body")
                .setPublicVersion(public).build()
            return centreAndroidNotice(notice, pkg, context.packageName, "sms.fixture") { "Fixture app" }
        }
        assertNull(project("example.alerts", Notification.VISIBILITY_SECRET, Notification.CATEGORY_STATUS))
        assertNull(project("example.alerts", Notification.VISIBILITY_PUBLIC, Notification.CATEGORY_MESSAGE))
        assertNull(project("sms.fixture", Notification.VISIBILITY_PUBLIC, Notification.CATEGORY_STATUS))
        assertNull(project("com.whatsapp", Notification.VISIBILITY_PUBLIC, Notification.CATEGORY_STATUS))
        assertEquals(CentreAndroidNotice("Fixture app", null, null),
            project("example.alerts", Notification.VISIBILITY_PRIVATE, Notification.CATEGORY_STATUS))
        val public = Notification.Builder(context, "fixture").setContentTitle("Public status").build()
        assertEquals(CentreAndroidNotice("Fixture app", "Public status", null),
            project("example.alerts", Notification.VISIBILITY_PRIVATE, Notification.CATEGORY_STATUS, public))
    }

    @Test fun innerActiveSessionShowsArtworkAndSendsSupportedMediaCommands() = withListener {
        val store = NovaSystemConfig(context, "control-centre")
        val previous = store.read()
        val session = MediaSession(context, "NovaOS synthetic audio")
        val command = AtomicReference<String>()
        try {
            store.write(ControlCentreLayout(mediaEnabled = true).encode())
            session.setCallback(object : MediaSession.Callback() {
                override fun onPause() { command.set("pause") }
                override fun onSkipToNext() { command.set("next") }
                override fun onSkipToPrevious() { command.set("previous") }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
            session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Fixture track")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Fixture artist")
                .putBitmap(MediaMetadata.METADATA_KEY_ART, Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(Color.BLUE) }).build())
            session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT)
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f).build())
            session.isActive = true
            showPanels(NovaSystemId.CONTROL, wide = true)
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Fixture track").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Fixture artist").performScrollTo().assertIsDisplayed()
            compose.onNodeWithContentDescription("Track artwork").assertIsDisplayed()
            listOf("Pause" to "pause", "Next" to "next", "Previous" to "previous").forEach { (label, expected) ->
                compose.onNodeWithContentDescription(label).performScrollTo().performClick()
                compose.waitUntil(5_000) { command.get() == expected }
            }
        } finally {
            session.release()
            if (previous == null) store.clear() else store.write(previous)
        }
    }

    private fun swipeHomeHeader() {
        compose.onNodeWithTag("launcher-notification-gesture").performTouchInput {
            swipe(Offset(width * .38f, height * .2f), Offset(width * .38f, height + 140f), durationMillis = 260)
        }
    }

    private fun awaitControls(display: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("control-tile-internet").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("control-centre-$display").assertIsDisplayed()
    }

    private fun showPanels(id: NovaSystemId, wide: Boolean) = compose.setContent {
        NovaSystemsPanel(novaSystemFeatures, id, NovaSystemHost(NovaLauncherState(), emptyList(), emptyMap(),
            actions(), wide, NovaSystemId.entries.toSet(), {}, { false }, platform()))
    }

    private fun actions() = LauncherUiActions(
        save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {}, selectHome = {},
        continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {}, setOutsideProtection = {},
        chooseWallpaper = {}, addWidget = {}, removeWidget = {}, exportLayout = {}, importLayout = {},
        renderWidget = { _, _ -> },
    )

    private fun platform() = LauncherNovaSystemsActions(
        foregroundAllowed = { true }, launch = { false }, openCoreApp = { false },
        openSystemSettings = { false }, openUpdates = { false },
    )

    private fun withListener(block: () -> Unit) {
        val listener = "${context.packageName}/${GuardianNotificationListener::class.java.name}"
        check(context.packageName.endsWith(".hiddenprototype"))
        val hadAccess = GuardianNotificationListener.hasAccess(context)
        try {
            if (!hadAccess) shell("cmd notification allow_listener $listener")
            compose.waitUntil(15_000) { GuardianNotificationListener.state.value.connected }
            block()
        } finally {
            if (!hadAccess) shell("cmd notification disallow_listener $listener")
        }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText() }
}

