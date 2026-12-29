package uk.co.traynor.privategallery.core.companion

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanionAlwaysGrant112Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val packages = setOf("com.google.android.youtube")
    private fun pins(@Suppress("UNUSED_PARAMETER") context: Context, apps: Set<String>) =
        apps.associateWith { "a".repeat(64) }
    private val marker = "nova-companion-outside-always-admission-v1.json"
    private val grant = "nova-companion-outside-always-v1.json"

    private fun fixture(body: (File) -> Unit) {
        val directory = File(context.cacheDir, "always-grant-" + java.util.UUID.randomUUID())
        check(directory.mkdir())
        try { body(directory) } finally { directory.deleteRecursively() }
    }

    @Test fun durablePauseAndRevokeSurviveReopenedStore() = fixture { dir ->
        fun store() = CompanionAlwaysGrant.Store({ dir }, signerIdentity = ::pins)
        val first = store()
        val enabled = first.create(context, packages)!!
        assertEquals(enabled, store().current(context))
        val paused = first.pause(context, enabled, true)!!
        assertTrue(paused.paused)
        assertEquals(paused, store().current(context))
        assertTrue(first.revoke(context))
        assertNull(first.current(context))
        assertNull(store().current(context))
    }

    @Test fun failedPauseWriteRetiresOldUnpausedGrant() = fixture { dir ->
        var failMain = false
        val first = CompanionAlwaysGrant.Store({ dir }, { !failMain || it.name != grant }, { it.name != grant }, ::pins)
        val enabled = first.create(context, packages)!!
        failMain = true
        assertNull(first.pause(context, enabled, true))
        assertNotNull(first.failure.value)
        assertNull(first.current(context))
        // Main record survives injected failure, but its independently verified
        // admission tombstone prevents stale unpaused restoration.
        assertTrue(File(dir, grant).exists())
        assertNull(CompanionAlwaysGrant.Store({ dir }, signerIdentity = ::pins).current(context))
    }

    @Test fun failedRevocationReportsUncertaintyAndImmediatelyRetiresCache() = fixture { dir ->
        var failed = false
        val first = CompanionAlwaysGrant.Store({ dir }, { !failed }, { !failed }, ::pins)
        assertNotNull(first.create(context, packages))
        failed = true
        assertFalse(first.revoke(context))
        assertNull(first.current(context))
        assertNotNull(first.failure.value)
        // No device software can attest durable revocation when all disk operations fail.
        // Retry after permissions/storage recover must retire both files.
        failed = false
        assertTrue(first.revoke(context))
        assertNull(CompanionAlwaysGrant.Store({ dir }, signerIdentity = ::pins).current(context))
    }

    @Test fun changedOrMissingSignerRetiresRestorationAndLiveGrant() = fixture { dir ->
        var currentSigner: String? = "a".repeat(64)
        fun store() = CompanionAlwaysGrant.Store({ dir }, signerIdentity = { _, apps ->
            currentSigner?.let { signer -> apps.associateWith { signer } }
        })
        val first = store()
        val review = pins(context, packages)
        val enabled = first.create(context, packages, review)!!
        assertEquals(enabled, store().current(context))
        currentSigner = "b".repeat(64)
        assertNull(first.current(context))
        assertNull(store().current(context))
        assertNull(store().create(context, packages, review))
        currentSigner = null
        assertNull(store().create(context, packages))
    }

    @Test fun legacyBackupCannotRestoreWithoutExactAdmission() = fixture { dir ->
        val first = CompanionAlwaysGrant.Store({ dir }, signerIdentity = ::pins)
        assertNotNull(first.create(context, packages))
        File(dir, grant).copyTo(File(dir, grant + ".bak"))
        // Simulate an interrupted/revoked admission record, not a new approval.
        check(File(dir, marker).delete())
        assertNull(CompanionAlwaysGrant.Store({ dir }, signerIdentity = ::pins).current(context))
    }
}
