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
internal class CompanionCloudConsentStore(context: Context,
    private val scope: CompanionConsentScope = CompanionConsentScope.CHAT,
    private val authority: () -> String? = { null },
) {
    private val app = context.applicationContext
    private val credentials = AiCredentialStore(app)
    private val marker = app.getSharedPreferences(scope.preferencesName, Context.MODE_PRIVATE)
    fun elapsed() = SystemClock.elapsedRealtime()
    fun boot(): Int = runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)

    fun read(): Snapshot = synchronized(lock) { if (scope in failedClosedScopes) CompanionCloudConsentPolicy.unavailable else readRaw() }
    fun status(snapshot: Snapshot, choice: AssistantProviderChoice?) =
        CompanionCloudConsentPolicy.status(snapshot, choice, elapsed(), boot(), scope, runCatching(authority).getOrNull())

    fun supports(mode: Mode, choice: AssistantProviderChoice) = CompanionCloudConsentPolicy.newRecord(mode, choice, elapsed(), boot(), scope, runCatching(authority).getOrNull()) != null

    /** Compare-and-set the exact reviewed permission state. A broken record may only be repaired by explicit revoke. */
    fun replace(expected: Snapshot, mode: Mode, choice: AssistantProviderChoice?,
                reviewedAuthority: String? = null): Snapshot? = synchronized(lock) {
        val current = read()
        if (current != expected || (!current.available && mode != Mode.REVOKED)) return@synchronized null
        val exactAuthority = runCatching(authority).getOrNull()
        if (scope == CompanionConsentScope.CAPTURED_CONTEXT &&
            mode in setOf(Mode.ALLOW_ONE_HOUR, Mode.ALWAYS_ALLOW) &&
            (reviewedAuthority == null || exactAuthority != reviewedAuthority)) return@synchronized null
        val record = CompanionCloudConsentPolicy.newRecord(mode, choice, elapsed(), boot(), scope, exactAuthority)
            ?: return@synchronized null
        val next = Snapshot(record)
        val bytes = CompanionCloudConsentPolicy.encode(record, scope)
        // Publish an independently stored random marker first. Never accept a partially written grant.
        val markerSaved = runCatching { marker.edit().putString(MARKER, record.revision).commit() }.getOrDefault(false)
        // Even if marker persistence failed, attempt the second independent write to retire old authority.
        // A new unmatched encrypted revision cannot restore an old grant.
        val recordSaved = try {
            runCatching { credentials.save(scope.credentialId, bytes) }.isSuccess
        } finally { bytes.fill(0) }
        val sameAuthority = scope != CompanionConsentScope.CAPTURED_CONTEXT ||
            mode !in setOf(Mode.ALLOW_ONE_HOUR, Mode.ALWAYS_ALLOW) ||
            runCatching(authority).getOrNull() == reviewedAuthority
        if (markerSaved && recordSaved && sameAuthority && readRaw() == next) {
            failedClosedScopes.remove(scope)
            return@synchronized next
        }
        failedClosedScopes.add(scope)
        // If either write reported an error, do not leave an unintended valid grant on disk.
        // Retire at least one revision independently; verify before ever claiming success.
        runCatching { marker.edit().putString(MARKER, UUID.randomUUID().toString()).commit() }
        val denial = CompanionCloudConsentPolicy.newRecord(Mode.REVOKED, null, elapsed(), boot(), scope)!!
        val denialBytes = CompanionCloudConsentPolicy.encode(denial, scope)
        try { runCatching { credentials.save(scope.credentialId, denialBytes) } } finally { denialBytes.fill(0) }
        null
    }

    private fun readRaw(): Snapshot = runCatching {
        val revision = marker.all[MARKER]
        if (revision != null && revision !is String) return@runCatching CompanionCloudConsentPolicy.unavailable
        val bytes = credentials.read(scope.credentialId)
        try { CompanionCloudConsentPolicy.decode(bytes, revision as? String, scope) }
        finally { bytes?.fill(0) }
    }.getOrDefault(CompanionCloudConsentPolicy.unavailable)

    private companion object {
        const val MARKER = "revision"
        val lock = Any()
        val failedClosedScopes = mutableSetOf<CompanionConsentScope>()
    }
}
