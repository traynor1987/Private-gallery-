package uk.co.traynor.privategallery.core.companion

import java.security.MessageDigest
import java.util.UUID
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice

/** Additional Companion-only cloud sharing permission, never transport or payment authority.
 * Exact outgoing payload review remains required even with recurring permission. */
internal object CompanionCloudConsentPolicy {
    const val HOUR_MILLIS = 60L * 60L * 1000L
    // Bump on any expansion of the material disclosed by the manual chat path.
    const val SCOPE = "owner-entered-question-and-exact-provider-approved-cloud-context-v1"

    enum class Mode { ASK_EVERY_TIME, ALLOW_ONCE, ALLOW_ONE_HOUR, ALWAYS_ALLOW, REVOKED }
    enum class Status(val label: String) {
        ASK_EVERY_TIME("Ask every time"),
        ALLOW_ONE_HOUR("Allow for one hour"),
        ALWAYS_ALLOW("Always allow"),
        FRESH_CONSENT_REQUIRED("New consent required · provider, scope or time changed"),
        REVOKED("Revoked · no cloud chat"),
        UNAVAILABLE("Consent unavailable · cloud chat blocked"),
        PROVIDER_BLOCKED("Provider disallows cloud review"),
    }
    data class Record(val mode: Mode, val revision: String, val binding: String? = null,
        val boot: Int = -1, val expiresElapsed: Long = 0)
    // Null record represents truly absent consent only, never malformed storage.
    data class Snapshot(val record: Record? = null, val available: Boolean = true)

    val absent = Snapshot()
    val unavailable = Snapshot(available = false)

    private fun uuid(value: String?) = value != null &&
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    /** Include the current provider, selection, connection, provider-wide restriction and disclosure scope.
     * Long grants require actual revision-bound provider/connection configuration. */
    fun binding(choice: AssistantProviderChoice, scope: CompanionConsentScope = CompanionConsentScope.CHAT,
                authority: String? = null): String? {
        if (choice.provider == AssistantProvider.LOCAL_ONLY || !choice.manualAccess.allowsReview() ||
            !uuid(choice.selectionRevision) || !uuid(choice.connectionRevision) ||
            (choice.manualAccess.revision() != null && !uuid(choice.manualAccess.revision()))) return null
        val scopeMaterial = scope.bindingMaterial(authority) ?: return null
        val material = listOf(scopeMaterial, choice.provider.name, choice.selectionRevision,
            choice.connectionRevision, choice.manualAccess.decision()?.name ?: return null, choice.manualAccess.revision() ?: "-")
            .joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun status(snapshot: Snapshot, choice: AssistantProviderChoice?, elapsed: Long, boot: Int,
               scope: CompanionConsentScope = CompanionConsentScope.CHAT, authority: String? = null): Status {
        if (!snapshot.available) return Status.UNAVAILABLE
        val record = snapshot.record
        if (record?.mode == Mode.REVOKED) return Status.REVOKED
        if (choice == null || choice.provider == AssistantProvider.LOCAL_ONLY || !choice.manualAccess.allowsReview())
            return Status.PROVIDER_BLOCKED
        if (record == null || record.mode == Mode.ASK_EVERY_TIME) return Status.ASK_EVERY_TIME
        if (record.binding == null || record.binding != binding(choice, scope, authority)) return Status.FRESH_CONSENT_REQUIRED
        return when (record.mode) {
            Mode.ALWAYS_ALLOW -> Status.ALWAYS_ALLOW
            Mode.ALLOW_ONE_HOUR -> if (boot >= 0 && boot == record.boot && elapsed >= 0 &&
                elapsed < record.expiresElapsed && record.expiresElapsed - elapsed <= HOUR_MILLIS)
                Status.ALLOW_ONE_HOUR else Status.FRESH_CONSENT_REQUIRED
            else -> Status.UNAVAILABLE
        }
    }

    fun canReview(status: Status): Boolean = status in setOf(Status.ASK_EVERY_TIME,
        Status.ALLOW_ONE_HOUR, Status.ALWAYS_ALLOW, Status.FRESH_CONSENT_REQUIRED)

    fun newRecord(mode: Mode, choice: AssistantProviderChoice?, elapsed: Long, boot: Int,
                  scope: CompanionConsentScope = CompanionConsentScope.CHAT, authority: String? = null): Record? {
        val revision = UUID.randomUUID().toString()
        return when (mode) {
            Mode.ALLOW_ONCE -> null // exact in-memory review, consumed on submit; no reusable grant
            Mode.ASK_EVERY_TIME, Mode.REVOKED -> Record(mode, revision)
            Mode.ALWAYS_ALLOW -> choice?.let { binding(it, scope, authority) }?.let { Record(mode, revision, binding = it) }
            Mode.ALLOW_ONE_HOUR -> {
                if (boot < 0 || elapsed < 0 || elapsed > Long.MAX_VALUE - HOUR_MILLIS) null
                else choice?.let { binding(it, scope, authority) }?.let { Record(mode, revision, it, boot, elapsed + HOUR_MILLIS) }
            }
        }
    }

    private fun isWellFormed(record: Record): Boolean {
        if (!uuid(record.revision)) return false
        val bound = record.binding?.matches(Regex("[0-9a-f]{64}")) == true
        return when (record.mode) {
            Mode.ASK_EVERY_TIME, Mode.REVOKED -> record.binding == null && record.boot == -1 && record.expiresElapsed == 0L
            Mode.ALWAYS_ALLOW -> bound && record.boot == -1 && record.expiresElapsed == 0L
            Mode.ALLOW_ONE_HOUR -> bound && record.boot >= 0 && record.expiresElapsed > 0
            Mode.ALLOW_ONCE -> false
        }
    }

    /** Encrypted storage uses this narrow canonical record; no question, memory ID,
     * message body, provider address, origin token or local record is persisted. */
    fun encode(record: Record, scope: CompanionConsentScope = CompanionConsentScope.CHAT): ByteArray {
        require(isWellFormed(record))
        return listOf(scope.id, record.mode.name, record.revision, record.binding ?: "-",
            record.boot.toString(), record.expiresElapsed.toString()).joinToString("|").toByteArray(Charsets.US_ASCII)
    }

    fun decode(bytes: ByteArray?, revision: String?, scope: CompanionConsentScope = CompanionConsentScope.CHAT): Snapshot {
        if (bytes == null && revision == null) return absent
        if (bytes == null || !uuid(revision) || bytes.size !in 1..256 ||
            bytes.any { it.toInt() !in 32..126 }) return unavailable
        return runCatching {
            val fields = bytes.toString(Charsets.US_ASCII).split('|')
            require(fields.size == 6 && fields[0] == scope.id && fields[2] == revision)
            val record = Record(Mode.valueOf(fields[1]), fields[2], fields[3].takeUnless { it == "-" },
                fields[4].toInt(), fields[5].toLong())
            require(isWellFormed(record) && encode(record, scope).contentEquals(bytes))
            Snapshot(record)
        }.getOrDefault(unavailable)
    }
}
