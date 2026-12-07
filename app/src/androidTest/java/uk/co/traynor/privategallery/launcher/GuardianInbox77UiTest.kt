package uk.co.traynor.privategallery.launcher

import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import android.os.ParcelFileDescriptor
import android.app.KeyguardManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.math.max
import kotlin.math.min
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureEntry
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureEvent
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_HOLD_MILLIS
import uk.co.traynor.privategallery.core.guardian.GuardianInboxClock
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

class GuardianInbox77UiTest {
    @get:Rule val compose = createAndroidComposeRule<GuardianInboxActivity>()

    @Test fun safeNotificationActionsKeepSanctuaryActiveAndOpenOnlyLockedGuardian() {
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk_gphone"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = compose.activity
        val manager = checkNotNull(context.getSystemService(android.app.NotificationManager::class.java))
        val listener = android.content.ComponentName(context,
            uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener::class.java).flattenToString()
        val preferences = GuardianSafeNotifications.prefs(context)
        val sanctuary = uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
        val own = checkNotNull(context.getSystemService(android.os.UserManager::class.java))
            .getSerialNumberForUser(android.os.Process.myUserHandle())
        val permission = android.Manifest.permission.POST_NOTIFICATIONS
        val hadAccess = uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener.hasAccess(context)
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }
        fun posted() = manager.activeNotifications.singleOrNull { it.tag == "guardian-safe:private-row-id" }?.notification
        check(preferences.all.isEmpty()) { "Safe notification fixture requires clean preferences" }
        check(sanctuary.refresh() == null)
        var opened: GuardianInboxActivity? = null
        try {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
            if (!hadAccess) shell("cmd notification allow_listener $listener")
            compose.waitUntil(10_000) {
                uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener.hasAccess(context)
            }
            check(preferences.edit().putBoolean("enabled", true).putBoolean("main", true)
                .putBoolean("quiet", false).putString("alert_sender", "HIDDEN").putInt("duration", 5).commit())
            assertTrue(sanctuary.startFoldTest(uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode.PANIC))
            val session = checkNotNull(sanctuary.refresh()).id
            val row = uk.co.traynor.privategallery.core.guardian.GuardianInboxRow(
                "private-row-id", System.currentTimeMillis(),
                uk.co.traynor.privategallery.core.guardian.GuardianInboxSection.COOLING, 60_000,
                uk.co.traynor.privategallery.core.guardian.GuardianAssessment.UPSETTING,
                senderName = "Private sender fixture", conversation =
                    uk.co.traynor.privategallery.core.guardian.GuardianConversationKey("com.whatsapp", own, "private-thread"),
            )
            GuardianSafeNotifications.post(context, row)
            compose.waitUntil(5_000) { posted() != null }
            val alert = checkNotNull(posted())
            // NotificationManager can apply its own multi-day cap after posting.
            assertTrue(alert.timeoutAfter == 0L || alert.timeoutAfter > 24 * 60 * 60_000L)
            org.junit.Assert.assertEquals(android.app.Notification.VISIBILITY_SECRET, alert.visibility)
            org.junit.Assert.assertNull(alert.publicVersion)
            val preview = listOf(android.app.Notification.EXTRA_TITLE, android.app.Notification.EXTRA_TEXT,
                android.app.Notification.EXTRA_BIG_TEXT, android.app.Notification.EXTRA_SUB_TEXT,
                android.app.Notification.EXTRA_SUMMARY_TEXT)
                .mapNotNull { alert.extras.getCharSequence(it)?.toString() }.joinToString("\n")
            assertTrue(preview.contains("Nova Guardian"))
            assertTrue(preview.let {
                !it.contains("Private sender fixture") && !it.contains("private-thread") && !it.contains("private-row-id")
            })
            assertTrue(alert.contentIntent.isImmutable)
            org.junit.Assert.assertEquals(context.packageName, alert.contentIntent.creatorPackage)
            val open = alert.actions.single { it.title.toString() == "Open Safe Notifications" }.actionIntent
            org.junit.Assert.assertEquals(alert.contentIntent, open)
            val later = alert.actions.single { it.title.toString() == "Review later" }.actionIntent
            assertTrue(later.isImmutable)
            later.send()
            compose.waitUntil(5_000) { posted() == null }
            org.junit.Assert.assertEquals(session, sanctuary.refresh()?.id)
            compose.onNodeWithText("Unlock Guardian Inbox").assertIsDisplayed()

            // Exercise the actual immutable activity PendingIntent, including an
            // attempted foreign fill-in: it must still enter locked Guardian.
            instrumentation.runOnMainSync {
                open.send(context, 0, android.content.Intent().setClassName("com.whatsapp", "com.whatsapp.Main"))
            }
            compose.waitUntil(10_000) {
                instrumentation.runOnMainSync {
                    opened = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                        .filterIsInstance<GuardianInboxActivity>().singleOrNull { it !== context }
                }
                opened != null
            }
            compose.onNodeWithText("Unlock Guardian Inbox").assertIsDisplayed()
            compose.onNodeWithText("Private sender fixture").assertDoesNotExist()
            assertTrue(checkNotNull(opened).window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            org.junit.Assert.assertEquals(session, sanctuary.refresh()?.id)
            org.junit.Assert.assertEquals(
                uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision.UNAPPROVED,
                uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.decision(context, "com.whatsapp"),
            )
        } finally {
            instrumentation.runOnMainSync { opened?.finish() }
            GuardianSafeNotifications.cancel(context)
            preferences.edit().clear().commit()
            sanctuary.end(uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.END_PHRASE)
            if (!hadAccess) shell("cmd notification disallow_listener $listener")
            // Runtime permission revocation can kill this instrumented process.
            // The isolated emulator owns the grant, as in the listener fixture.
        }
    }

    @Test fun reviewLaterOnlyClearsTheMatchingGuardianAlert() {
        val context = compose.activity
        val manager = checkNotNull(context.getSystemService(android.app.NotificationManager::class.java))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val channel = "guardian-review-later-fixture"
        manager.createNotificationChannel(android.app.NotificationChannel(channel, "Synthetic alerts",
            android.app.NotificationManager.IMPORTANCE_LOW))
        val selected = "guardian-safe:synthetic-first"
        val other = "guardian-safe:synthetic-second"
        val action = "uk.co.traynor.privategallery.GUARDIAN_REVIEW_LATER"
        val receiver = GuardianReviewLaterReceiver()
        val fixture = android.app.Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("Synthetic Guardian alert").build()
        fun active() = manager.activeNotifications.mapNotNull { it.tag }.toSet()
        try {
            manager.notify(selected, 1, fixture)
            manager.notify(other, 1, fixture)
            compose.waitUntil(5_000) { active().containsAll(listOf(selected, other)) }
            receiver.onReceive(context, android.content.Intent(action).setIdentifier("guardian-safe:stale-alert"))
            receiver.onReceive(context, android.content.Intent("unrelated").setIdentifier(selected))
            assertTrue(active().containsAll(listOf(selected, other)))
            receiver.onReceive(context, android.content.Intent(action).setIdentifier(selected))
            compose.waitUntil(5_000) { selected !in active() }
            assertTrue(other in active())
        } finally {
            GuardianSafeNotifications.cancel(context)
            manager.deleteNotificationChannel(channel)
        }
    }

    @Test fun privateInboxStartsLockedEvenWhenArchiveContainsMessages() {
        val activity = compose.activity
        val store = GuardianCaptureStore(activity)
        store.clear()
        try {
            val now = System.currentTimeMillis()
            val entry = GuardianCaptureEntry(now - 1, "private key", "private sample inbox text", "synthetic sender")
            store.append(GuardianCaptureEvent(0, "conversation", now, listOf(entry)), 7, now)
            compose.onNodeWithText("Unlock Guardian Inbox").assertIsDisplayed()
            compose.onNodeWithText("private sample inbox text").assertDoesNotExist()
            compose.onNodeWithText("synthetic sender").assertDoesNotExist()
            compose.onNodeWithText("Reveal message").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
        } finally {
            store.clear()
        }
    }
    @Test fun inboxNotificationOpensFullScreenConversationAfterDeviceAuthentication() {
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk_gphone"))
        val activity = compose.activity
        val store = GuardianCaptureStore(activity)
        val keyguard = checkNotNull(activity.getSystemService(KeyguardManager::class.java))
        check(!keyguard.isDeviceSecure) { "Expected a credential-free disposable emulator." }
        val pin = "436890"
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }
        withSyntheticCredentialCleanup(
            keyguard, pin, ::shell,
            { store.clear() },
        ) {
            assertTrue(shell("locksettings set-pin $pin").contains("Pin set", ignoreCase = true))
            compose.waitUntil(5_000) { keyguard.isDeviceSecure }
            store.clear()
            val now = System.currentTimeMillis()
            val message = "After everything I have done for you. Synthetic fixture."
            val arrived = now - GUARDIAN_HOLD_MILLIS - 5_000
            val receipt = GuardianInboxClock(arrived, 0L, -1)
            val event = GuardianCaptureEvent(0, "conversation", arrived,
                listOf(GuardianCaptureEntry(arrived - 1, "sender-key", message, "Fixture contact")))
            assertTrue(store.append(event, 7, arrived, assess = false, clock = receipt).allDurable)
            store.assessCaptured(event, 7, receipt, classifyWithoutExamples = true)
            assertEquals(GuardianInboxSection.COOLING, store.inboxRows(7, receipt).single().section)
            assertEquals(GuardianInboxSection.PROTECTED,
                store.inboxRows(7, GuardianInboxClock(now, 0L, -1)).single().section)
            val ordinary = event.copy(conversation = "ordinary-conversation", observedAt = now, entries = listOf(
                GuardianCaptureEntry(now - 1, "ordinary-fixture", "Hi", "Ordinary fixture contact"),
            ))
            val ordinaryClock = GuardianInboxClock(now, 0L, -1)
            assertTrue(store.append(ordinary, 7, now, assess = false, clock = ordinaryClock).allDurable)
            store.assessCaptured(ordinary, 7, ordinaryClock, classifyWithoutExamples = true)
            assertEquals(GuardianInboxSection.READY, store.notificationRows(ordinary, 7, ordinaryClock).single().section)
            compose.onNodeWithText("Ordinary fixture contact").assertDoesNotExist()
            compose.onNodeWithText("Unlock Guardian Inbox").performClick()
            fun credentialWindowFocused() = shell("dumpsys window").lineSequence().any {
                "mCurrentFocus=" in it && ("ConfirmLock" in it || "BiometricPrompt" in it)
            }
            compose.waitUntil(15_000) { credentialWindowFocused() }
            SystemClock.sleep(1_000)
            var returnedFromCredential = false
            for (attempt in 1..2) {
                if (!credentialWindowFocused()) break
                // Secure system credential fields may withhold accessibility nodes. Use native
                // keyboard input on the emulator display and retry only on the same system prompt.
                if (attempt > 1) {
                    shell("input -d 0 keyevent KEYCODE_MOVE_END ${"KEYCODE_DEL ".repeat(pin.length)}")
                }
                android.util.Log.i("NovaUnlockTrace", "guardian: synthetic text injection requested; attempt=$attempt")
                shell("input -d 0 text $pin")
                SystemClock.sleep(250)
                val submitWhilePromptFocused = credentialWindowFocused()
                android.util.Log.i("NovaUnlockTrace", "guardian: Enter requested=$submitWhilePromptFocused; attempt=$attempt")
                if (submitWhilePromptFocused) shell("input -d 0 keyevent KEYCODE_ENTER")
                try {
                    compose.waitUntil(7_000) { activity.hasWindowFocus() }
                    returnedFromCredential = true
                    android.util.Log.i("NovaUnlockTrace", "guardian: original inbox focused; attempt=$attempt")
                    break
                } catch (_: ComposeTimeoutException) {
                    // The system still owns the prompt. The disposable PIN may be entered once more.
                }
            }
            assertTrue("Android returned to Guardian after system credential confirmation", returnedFromCredential)
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Ordinary fixture contact").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Ordinary fixture contact").assertIsDisplayed()
            compose.onNodeWithText("Hi").assertDoesNotExist()
            compose.onNodeWithText(GuardianInboxSection.PROTECTED.label).performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Fixture contact").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Fixture contact").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Guardian Conversation").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("guardian-conversation-history")
                .performScrollToNode(hasText("Possible patterns · Guilt-tripping"))
            compose.onNodeWithText(message).assertDoesNotExist()
            compose.onNodeWithText("Possible patterns · Guilt-tripping").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Review message").performScrollTo().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(message).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Copy Message").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Save to Evidence Locker").performScrollTo().performClick()
            compose.onNodeWithText("Primary Vault PIN").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.waitUntil(10_000) { activity.hasWindowFocus() }
            compose.onNodeWithText("Primary Vault PIN").assertDoesNotExist()
            compose.onNodeWithText("Save Screenshot").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Save to Gallery").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Save to Gallery").assertIsDisplayed()
            compose.onNodeWithText("Cancel export").performClick()
            compose.onNodeWithText("Not Upsetting").performScrollTo().performClick()
            compose.onNodeWithText("Save learning example").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Remove learning example").fetchSemanticsNodes().isNotEmpty() }
            val finished = GuardianInboxClock(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime(), -1)
            assertEquals(2, store.inboxRows(7, finished).size)
            val saved = store.notificationRows(event, 7, finished).single()
            assertEquals(GuardianAssessment.LOW_RISK, saved.ownerLabel)
            assertNull(store.notificationRows(ordinary, 7, finished).single().ownerLabel)
        }
    }

    @Test fun guardianScreenshotCommitsEncryptedEvidenceAndDeduplicatesByEvent() {
        val activity = compose.activity
        val root = java.io.File(activity.cacheDir, "guardian-evidence-" + java.util.UUID.randomUUID())
        val context = object : android.content.ContextWrapper(activity) {
            override fun getFilesDir() = java.io.File(root, "files").apply { mkdirs() }
        }
        val key = ByteArray(32) { 51 }
        val identity = Any()
        val access = uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(
            context, identity, { identity }, { true }, { key.copyOf() }, Any(),
        )
        val controller = compose.runOnUiThread {
            uk.co.traynor.privategallery.core.evidence.EvidenceController(context, access)
        }
        val bytes = java.io.ByteArrayOutputStream().also {
            renderGuardianScreenshot("Synthetic message with an emoji 👋\nand a second line.", it)
        }.toByteArray()
        val messageId = "12".repeat(32)
        try {
            kotlinx.coroutines.runBlocking {
                val id = controller.saveGuardianScreenshot(messageId) { bytes.inputStream() }
                assertTrue(controller.saveGuardianScreenshot(messageId) { error("Duplicate should not import") } == id)
                val record = access.store.read().evidence().single()
                assertTrue(record.metadata().embedded()["Guardian event"] == "guardian-$messageId")
                assertTrue(record.metadata().vaultOnly())
                val original = access.reader().readVerified(record.sourceId()) { _, input -> input.readBytes() }
                assertTrue(original.contentEquals(bytes))
                val payload = java.io.File(context.filesDir, "vault/payloads/${record.sourceId()}.vault")
                assertTrue(payload.isFile && !payload.readBytes().contentEquals(bytes))
                access.store.update { it.removeEvidence(id, System.currentTimeMillis()) }
                assertTrue(access.store.read().evidence().isEmpty())
            }
        } finally {
            compose.runOnUiThread { controller.close() }
            key.fill(0)
            bytes.fill(0)
            root.deleteRecursively()
        }
    }

    @Test fun guardianExportPreservesClipboardAndRendersLongMessage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val message = "First line! 👋\nSecond line — exact.\n".repeat(55)
        val clip = guardianSensitiveMessageClip(message)
        assertTrue(clip.description.extras!!.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE))
        assertTrue(clip.getItemAt(0).text.toString() == message)
        val short = createGuardianShareFile(context, "Short")
        val long = createGuardianShareFile(context, message)
        try {
            val shortSize = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val longSize = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(short.path, shortSize)
            android.graphics.BitmapFactory.decodeFile(long.path, longSize)
            assertTrue(longSize.outMimeType == "image/png")
            assertTrue(longSize.outWidth == shortSize.outWidth)
            assertTrue(longSize.outHeight > shortSize.outHeight * 10)
            val shared = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", long)
            val send = guardianImageSendIntent(shared)
            assertTrue(send.type == "image/png")
            assertTrue(send.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertTrue(send.clipData?.getItemAt(0)?.uri == shared)
            assertTrue(context.contentResolver.openInputStream(shared)!!.use { it.readBytes() }.contentEquals(long.readBytes()))
            val uri = stageGuardianGalleryImage(context, long)
            try {
                publishGuardianGalleryImage(context, uri)
                val published = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                assertTrue(published.contentEquals(long.readBytes()))
            } finally {
                context.contentResolver.delete(uri, null, null)
            }
            assertTrue(long.setLastModified(System.currentTimeMillis() - 16 * 60_000L))
            assertTrue(runCatching { context.contentResolver.openInputStream(shared)?.close() }.isFailure)
            assertTrue(!long.exists())
        } finally {
            short.delete()
            long.delete()
        }
    }

    @Test fun primarySecondaryAndAccentTextMeetNormalTextContrast() {
        for (foreground in listOf(GuardianPrimary, GuardianMuted, GuardianBlue, GuardianAmber, GuardianMint)) {
            for (background in listOf(GuardianNavy, GuardianGlass)) {
                val a = foreground.luminance()
                val b = background.luminance()
                assertTrue("Contrast for $foreground on $background",
                    (max(a, b) + .05f) / (min(a, b) + .05f) >= 4.5f)
            }
        }
    }
}
