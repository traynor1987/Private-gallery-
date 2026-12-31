package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Small, isolated authority regression. No real message, provider call, account or
 * production archive; the 2,000-row benchmark remains a separate passing receipt. */
@RunWith(AndroidJUnit4::class)
class WhatsUpIndexAuthority113Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val base = instrumentation.targetContext

    private fun isolated(block: (Context, File) -> Unit) {
        val token = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "whats-up-113-authority-$token")
        check(root.mkdir())
        val preferenceNames = mutableSetOf<String>()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val isolatedName = "whats-up-113-authority-$token-$name"
                preferenceNames.add(isolatedName)
                return base.getSharedPreferences(isolatedName, mode)
            }
        }
        try {
            block(context, root)
        } finally {
            preferenceNames.forEach { base.deleteSharedPreferences(it) }
            assertTrue(root.deleteRecursively())
        }
    }

    private fun appendSafe(store: GuardianCaptureStore, days: Int, now: GuardianInboxClock, index: Int): String {
        val event = GuardianCaptureEvent(1L, "shortcut:synthetic-$index", now.wall,
            listOf(GuardianCaptureEntry(now.wall - index, "fixture-$index", "Good morning.", "Fixture $index")),
            app = GUARDIAN_WHATSAPP, captureAccount = "MAIN_WHATSAPP")
        val result = store.append(event, days, now.wall, assess = false, clock = now)
        assertTrue(result.allDurable)
        // The return value means a cloud request was queued, not that local
        // assessment succeeded. No automatic IDs were supplied here.
        assertFalse(store.assessCaptured(event, days, now, classifyWithoutExamples = true))
        val id = result.addedIds.single()
        val row = store.whatsUpRows(days, now).single { it.id == id }
        assertTrue(row.mayShowWhatsUpBody())
        return id
    }

    @Test fun scopeAndRestoredCiphertextInvalidateIndexAndReadSession() = isolated { context, root ->
        val capture = context.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
        val provider = context.getSharedPreferences("nova_assistant_provider", Context.MODE_PRIVATE)
        // Only isolated prefs, never change live capture or grant remote transmission.
        check(provider.edit().putString("provider", "LOCAL_ONLY").commit())
        var days = GuardianCapture.retention(context)
        val store = GuardianCaptureStore(context)
        val now = guardianInboxClock(context)
        val reader = GuardianWhatsUpReadSession()
        var allowed = true
        fun snapshot() = store.whatsUpInitialSnapshot(days, now, true, readSession = reader) { allowed }
        fun index() = store.readWhatsUpIndex(days, true) { allowed }
        try {
            val firstId = appendSafe(store, days, now, 1)
            val archive = File(root, GuardianCaptureStore.ARCHIVE_NAME)
            val olderCiphertext = archive.readBytes()
            val newerId = appendSafe(store, days, now, 2)
            assertEquals(2, snapshot().first.size)
            assertEquals(setOf(firstId, newerId), index()!!.map { it.newestId }.toSet())
            val expectedBody = mapOf(newerId to "Good morning.")
            fun readNewer() = store.whatsUpThreadBodies(setOf(newerId), days, now,
                setOf(newerId), readSession = reader) { allowed }
            assertEquals(expectedBody, readNewer())
            assertNotNull(reader.lastSelectionStats())

            allowed = false
            assertNull(index())
            assertTrue(readNewer().isEmpty())
            allowed = true
            assertNotNull(index())

            // Source settings change the exact cache authority even if archive bytes
            // remain unchanged. Re-authenticated history remains available via full reads.
            check(capture.edit().putBoolean("include_main_whatsapp", true)
                .putLong("include_friends_whatsapp_profile", 7L).commit())
            assertNull(index())
            assertEquals(expectedBody, readNewer())
            assertNull(reader.lastSelectionStats())
            snapshot()
            assertNotNull(index())
            check(capture.edit().remove("include_friends_whatsapp_profile")
                .putString("capture_phone_messages_package", "synthetic.sms").commit())
            assertNull(index())
            snapshot()
            assertNotNull(index())

            check(provider.edit().putString("selection_revision", "synthetic-revision").commit())
            assertNull(index())
            assertEquals(expectedBody, readNewer())
            assertNull(reader.lastSelectionStats())
            snapshot()
            assertNotNull(index())

            val previousDays = days
            days = if (days == 7) 30 else 7
            check(capture.edit().putInt("retention", days).commit())
            assertNull(store.readWhatsUpIndex(previousDays, true) { allowed })
            assertNull(index())
            snapshot()
            assertNotNull(index())

            // An in-progress AtomicFile recovery must not reuse old cache authority.
            val pendingRecovery = File(archive.path + ".bak")
            check(!pendingRecovery.exists())
            pendingRecovery.writeBytes(olderCiphertext)
            assertNull(index())
            check(pendingRecovery.delete())
            assertNotNull(index())

            // Simulate replacement by a previously valid encrypted backup of this
            // isolated synthetic archive, without changing the in-memory revision.
            // The old capture archive is authoritative, not cached newer metadata.
            archive.writeBytes(olderCiphertext)
            assertNull(index())
            assertTrue(readNewer().isEmpty())
            assertNull(reader.lastSelectionStats())
            val restored = GuardianCaptureStore(context).whatsUpInitialSnapshot(days, now, true) { allowed }
            assertEquals(listOf(firstId), restored.first.map { it.id })
            assertEquals(listOf(firstId), GuardianCaptureStore(context)
                .readWhatsUpIndex(days, true) { allowed }!!.map { it.newestId })
        } finally {
            reader.close()
        }
    }

    @Test fun notificationListenerGrantAndRevocationInvalidateIndex() = isolated { context, _ ->
        // This case touches Android's listener permission ONLY on the disposable
        // source-only emulator app. Never run the permission toggle on an owner device.
        check(base.packageName.endsWith(".hiddenprototype"))
        check(shell("getprop ro.kernel.qemu").trim() == "1")
        check(!GuardianCapture.isEnabled(base))
        val component = "${base.packageName}/${GuardianNotificationListener::class.java.name}"
        val originallyGranted = GuardianNotificationListener.hasAccess(base)
        fun setAccess(granted: Boolean) {
            shell("cmd notification ${if (granted) "allow_listener" else "disallow_listener"} $component")
            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (GuardianNotificationListener.hasAccess(base) != granted && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
            }
            assertEquals(granted, GuardianNotificationListener.hasAccess(base))
        }
        try {
            val store = GuardianCaptureStore(context)
            val days = GuardianCapture.retention(context)
            val now = guardianInboxClock(context)
            val id = appendSafe(store, days, now, 1)
            fun snapshot() { store.whatsUpInitialSnapshot(days, now, true) { true } }
            fun index() = store.readWhatsUpIndex(days, true) { true }
            snapshot()
            assertEquals(listOf(id), index()!!.map { it.newestId })
            setAccess(!originallyGranted)
            assertNull(index())
            snapshot()
            assertEquals(listOf(id), index()!!.map { it.newestId })
            setAccess(originallyGranted)
            assertNull(index())
        } finally {
            setAccess(originallyGranted)
        }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText() }
}
