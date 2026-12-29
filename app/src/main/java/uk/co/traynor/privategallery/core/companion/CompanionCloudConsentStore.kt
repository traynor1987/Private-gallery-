package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.util.UUID
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.editor.AiCredentialStore
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Mode
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Snapshot

/** Device-only encrypted grant. An independent marker invalidates stale encrypted records, including after an
 * interrupted write or a platform preference restore. Neither record contains credentials or private content. */
internal class CompanionCloudConsentStore(context: Context) {
    private val app = context.applicationContext
    private val credentials = AiCredentialStore(app)
    private val marker = app.getSharedPreferences("nova_companion_cloud_consent", Context.MODE_PRIVATE)
    fun elapsed() = SystemClock.elapsedRealtime()
    fun boot(): Int = runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)

    fun read(): Snapshot = synchronized(lock) { if (failedClosed) CompanionCloudConsentPolicy.unavailable else readRaw() }
    fun status(snapshot: Snapshot, choice: AssistantProviderChoice?) =
        CompanionCloudConsentPolicy.status(snapshot, choice, elapsed(), boot())

    fun supports(mode: Mode, choice: AssistantProviderChoice) = CompanionCloudConsentPolicy.newRecord(mode, choice, elapsed(), boot()) != null

    /** Compare-and-set the exact reviewed permission state. A broken record may only be repaired by explicit revoke. */
    fun replace(expected: Snapshot, mode: Mode, choice: AssistantProviderChoice?): Snapshot? = synchronized(lock) {
        val current = read()
        if (current != expected || (!current.available && mode != Mode.REVOKED)) return@synchronized null
        val record = CompanionCloudConsentPolicy.newRecord(mode, choice, elapsed(), boot()) ?: return@synchronized null
        val next = Snapshot(record)
        val bytes = CompanionCloudConsentPolicy.encode(record)
        // Publish an independently stored random marker first. Never accept a partially written grant.
        val markerSaved = runCatching { marker.edit().putString(MARKER, record.revision).commit() }.getOrDefault(false)
        // Even if marker persistence failed, attempt the second independent write to retire old authority.
        // A new unmatched encrypted revision cannot restore an old grant.
        val recordSaved = try {
            runCatching { credentials.save(ID, bytes) }.isSuccess
        } finally { bytes.fill(0) }
        if (markerSaved && recordSaved && readRaw() == next) {
            failedClosed = false
            return@synchronized next
        }
        failedClosed = true
        // If either write reported an error, do not leave an unintended valid grant on disk.
        // Retire at least one revision independently; verify before ever claiming success.
        runCatching { marker.edit().putString(MARKER, UUID.randomUUID().toString()).commit() }
        val denial = CompanionCloudConsentPolicy.newRecord(Mode.REVOKED, null, elapsed(), boot())!!
        val denialBytes = CompanionCloudConsentPolicy.encode(denial)
        try { runCatching { credentials.save(ID, denialBytes) } } finally { denialBytes.fill(0) }
        null
    }

    private fun readRaw(): Snapshot = runCatching {
        val revision = marker.all[MARKER]
        if (revision != null && revision !is String) return@runCatching CompanionCloudConsentPolicy.unavailable
        val bytes = credentials.read(ID)
        try { CompanionCloudConsentPolicy.decode(bytes, revision as? String) }
        finally { bytes?.fill(0) }
    }.getOrDefault(CompanionCloudConsentPolicy.unavailable)

    private companion object {
        const val ID = "companion-cloud-consent-v1"
        const val MARKER = "revision"
        val lock = Any()
        var failedClosed = false
    }
}
