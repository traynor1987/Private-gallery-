package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.launcher.WhatsUpConversationMemo
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries
import java.io.File
import java.util.UUID

/** Synthetic-only populated storage benchmark. No provider consent, requests,
 * user notifications, real contacts or production archive are used. */
@RunWith(AndroidJUnit4::class)
class WhatsUpPerformance113Test {
    @Test fun populatedIndexAuthorityInvalidationAndTimings() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "whats-up-113-benchmark-$token")
        check(root.mkdir())
        val preferenceNames = mutableSetOf<String>()
        val ctx = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val isolated = "whats-up-113-$token-$name"
                preferenceNames.add(isolated)
                return base.getSharedPreferences(isolated, mode)
            }
        }
        try {
            val store = GuardianCaptureStore(ctx)
            val now = guardianInboxClock(ctx)
            val days = GuardianCapture.retention(ctx)
            val accounts = listOf(
                Triple("MAIN_WHATSAPP", GUARDIAN_WHATSAPP, 1L),
                Triple("DUAL_MESSENGER", GUARDIAN_WHATSAPP, 2L),
                Triple(GUARDIAN_MESSENGER_ACCOUNT, GUARDIAN_MESSENGER, 1L),
                Triple(GUARDIAN_PHONE_MESSAGES_ACCOUNT, "com.google.android.apps.messaging", 1L),
            )
            val fixtureBody = "Synthetic benchmark body"
            for ((account, app, profile) in accounts) repeat(5) { conversation ->
                val entries = List(100) { i ->
                    GuardianCaptureEntry(now.wall - (100-i)*60_000L - conversation*1_000L,
                        "fixture-sender-$conversation", "$fixtureBody $account/$conversation/$i", "Fixture $conversation")
                }
                assertTrue(store.append(GuardianCaptureEvent(profile, "shortcut:$account-$conversation",
                    now.wall, entries, app = app, captureAccount = account), days, now.wall,
                    assess = false, clock = now).allDurable)
            }
            var allowed = true
            fun clock() = SystemClock.elapsedRealtimeNanos()
            fun ms(start: Long) = (clock()-start)/1_000_000.0
            // Legacy-shaped reference: repeat full archive projections and grouping before
            // exposing the list, as the pre-113 path did. This is not a physical old-APK launch.
            val baselineStart = clock()
            val baselineRows = store.whatsUpRows(days, now)
            assertEquals(2000, baselineRows.size)
            val baselineGroups = whatsUpConversationEntries(baselineRows, true)
            store.whatsUpRows(days, now)
            store.whatsUpListPreviews(baselineGroups, days, now) { allowed }
            whatsUpConversationEntries(baselineRows, true)
            val baselineMs = ms(baselineStart)

            val storeMemo = WhatsUpConversationMemo()
            val reader = GuardianWhatsUpReadSession()
            val coldStart = clock()
            var firstMetadataMs = -1.0
            val (rows, entries) = store.whatsUpInitialSnapshot(days, now, true, storeMemo, reader,
                onMetadataReady = { metadata, conversations ->
                    assertEquals(2000, metadata.size)
                    assertEquals(20, conversations.size)
                    firstMetadataMs = ms(coldStart)
                }) { allowed }
            val coldMs = ms(coldStart)
            assertTrue(firstMetadataMs in 0.0..coldMs)
            assertEquals(baselineRows, rows)
            assertEquals(baselineGroups, entries)
            assertEquals(accounts.map { it.first }.toSet(), entries.mapNotNull { it.captureAccount }.toSet())
            assertEquals(2000, entries.sumOf { it.count })
            assertEquals(20, entries.size)
            val targetIds = setOf(rows.first().id)
            val fullBodyStart = clock()
            val fullBodies = store.whatsUpThreadBodies(targetIds, days, now, targetIds)
            val fullBodyMs = ms(fullBodyStart)
            val partialStart = clock()
            assertEquals(fullBodies, store.whatsUpThreadBodies(targetIds, days, now, targetIds, readSession = reader) { allowed })
            val partialMs = ms(partialStart)
            val stats = checkNotNull(reader.lastSelectionStats())
            assertEquals(1, stats.first)
            assertTrue("exact lookup decodes less than entire history", stats.second in 1 until 2000)
            assertEquals(store.whatsUpListPreviews(entries, days, now) { allowed },
                store.whatsUpListPreviews(entries, days, now, reader) { allowed })
            assertTrue(checkNotNull(reader.lastSelectionStats()).second < 2000)
            Log.i("WhatsUpPerformance113", "exact_full_ms=$fullBodyMs; exact_paged_ms=$partialMs; pages=${stats.first}; decoded_rows=${stats.second}")
            assertTrue(store.whatsUpThreadBodies(targetIds, days, now, targetIds, readSession = reader) { false }.isEmpty())

            val warmStart = clock()
            val index = GuardianCaptureStore(ctx).readWhatsUpIndex(days, true) { allowed }
            val warmMs = ms(warmStart)
            assertNotNull(index)
            assertEquals(entries.map { it.newestId }, index!!.map { it.newestId })
            assertEquals(entries.sumOf { it.unreadCount }, index.sumOf { it.unreadCount })
            assertNull(store.readWhatsUpIndex(days, false) { allowed })
            val encrypted = File(root, "whats-up-list-index-v1.enc")
            assertTrue(encrypted.isFile)
            assertFalse(encrypted.readBytes().decodeToString().contains(fixtureBody))
            assertFalse(encrypted.readBytes().decodeToString().contains("Fixture 0"))
            val pages = File(root, "whats-up-index-pages-v2")
            fun pageFiles() = pages.listFiles().orEmpty().associateBy { it.name }
            fun pageNames() = pageFiles().keys
            val initialPages = pageNames()
            assertTrue(initialPages.size > 1)
            pageFiles().values.forEach {
                val ciphertext = it.readBytes().decodeToString()
                assertFalse(ciphertext.contains(fixtureBody))
                assertFalse(ciphertext.contains("Fixture 0"))
            }
            allowed = false
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
            allowed = true

            val memo = WhatsUpConversationMemo()
            memo.update(rows, true, emptySet(), emptyMap())
            val recompositionStart = clock()
            assertEquals(entries, memo.update(rows, true, emptySet(), emptyMap()))
            val memoMs = ms(recompositionStart)
            Log.i("WhatsUpPerformance113", "rows=2000; conversations=20; legacy_shaped_reference_ms=$baselineMs; cold_metadata_ms=$coldMs; warm_index_ms=$warmMs; memo_ms=$memoMs")

            val readWriteStart = clock()
            assertTrue(store.markWhatsUpRead(setOf(rows.first().id), days, now))
            val readWriteMs = ms(readWriteStart)
            assertEquals(fullBodies, store.whatsUpThreadBodies(targetIds, days, now, targetIds, readSession = reader) { allowed })
            assertNull("changed archive invalidates reader pages", reader.lastSelectionStats())
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
            store.whatsUpInitialSnapshot(days, now, true, storeMemo, reader) { allowed }
            assertNotNull(store.readWhatsUpIndex(days, true) { allowed })
            val afterRead = pageNames()
            assertEquals("one changed bucket on a read receipt", 1, (afterRead - initialPages).size)
            assertEquals(1, (initialPages - afterRead).size)
            // Tamper with a referenced encrypted page: entire fast projection fails closed;
            // a fresh authoritative snapshot reconstructs only the damaged page.
            val corrupt = pageFiles().values.first()
            val damaged = corrupt.readBytes()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            corrupt.writeBytes(damaged)
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
            store.whatsUpInitialSnapshot(days, now, true, storeMemo, reader) { allowed }
            assertNotNull(store.readWhatsUpIndex(days, true) { allowed })
            assertEquals(1, (pageNames() - afterRead).size)
            val first = entries.first()
            store.setWhatsUpConversationConcealed(first.stableId, first.sourceIds, true)
            assertFalse(pages.exists())
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
            store.whatsUpInitialSnapshot(days, now, true, storeMemo, reader) { allowed }
            assertFalse(store.readWhatsUpIndex(days, true) { allowed }!!.any { it.newestId == first.newestId })
            val (account, app, profile) = accounts.first()
            val beforeIncoming = pageNames()
            val event = GuardianCaptureEvent(profile, "shortcut:$account-4", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "fixture-sender-4", "Synthetic incoming update", "Fixture 4")),
                app = app, captureAccount = account)
            val appendStart = clock()
            assertTrue(store.append(event, days, now.wall, assess = false, clock = now).allDurable)
            val appendMs = ms(appendStart)
            val authority = File(root, GuardianCaptureStore.ARCHIVE_NAME)
            val capturedBytes = authority.readBytes()
            val capturedRevision = GuardianCaptureStore.archiveChanges.value
            val duplicateStart = clock()
            val duplicate = store.append(event, days, now.wall, assess = false, clock = now)
            val duplicateMs = ms(duplicateStart)
            assertTrue(duplicate.allDurable)
            assertEquals(0, duplicate.added)
            assertArrayEquals(capturedBytes, authority.readBytes())
            assertEquals(capturedRevision, GuardianCaptureStore.archiveChanges.value)
            val denied = event.copy(entries = listOf(GuardianCaptureEntry(now.wall, "fixture-sender-4", "Synthetic denied capture", "Fixture 4")))
            assertFalse(store.append(denied, days, now.wall, assess = false, clock = now, mayCommit = { false }).allDurable)
            assertArrayEquals(capturedBytes, authority.readBytes())
            assertEquals(capturedRevision, GuardianCaptureStore.archiveChanges.value)
            Log.i("WhatsUpPerformance113", "first_metadata_ms=$firstMetadataMs; total_preparation_ms=$coldMs; read_write_ms=$readWriteMs; append_ms=$appendMs; duplicate_ms=$duplicateMs")
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
            val incomingStart = clock()
            assertEquals(2001, store.whatsUpInitialSnapshot(days, now, true, storeMemo, reader) { allowed }.first.size)
            val incomingMs = ms(incomingStart)
            assertEquals("only affected bucket rewritten on new capture", 1, (pageNames() - beforeIncoming).size)
            assertEquals(1, (beforeIncoming - pageNames()).size)
            assertNotNull(GuardianCaptureStore(ctx).readWhatsUpIndex(days, true) { allowed })
            Log.i("WhatsUpPerformance113", "incremental_update_ms=$incomingMs; rewritten_pages=1; retained_pages=${pageNames().size - 1}")
            val deleted = store.deleteInboxMessages(setOf(rows.last().id), false, now)
            assertEquals(1, deleted.deleted)
            assertTrue(store.whatsUpThreadBodies(setOf(rows.last().id), days, now, setOf(rows.last().id),
                readSession = reader) { allowed }.isEmpty())
            assertNull(reader.lastSelectionStats())
            reader.close()
            assertNull(reader.lastSelectionStats())
            assertFalse(encrypted.exists())
            assertFalse(pages.exists())
            assertNull(store.readWhatsUpIndex(days, true) { allowed })
        } finally {
            preferenceNames.forEach { base.deleteSharedPreferences(it) }
            assertTrue(root.deleteRecursively())
        }
    }
}
