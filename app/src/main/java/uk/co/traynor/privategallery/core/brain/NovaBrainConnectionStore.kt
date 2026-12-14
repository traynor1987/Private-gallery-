package uk.co.traynor.privategallery.core.brain

import android.content.Context
import org.json.JSONObject
import uk.co.traynor.privategallery.core.editor.AiCredentialStore

/** Existing AES256-GCM Android Keystore credential mechanism; excluded from backup. */
internal class NovaBrainConnectionStore(
    context: Context,
    private val provider: AssistantProvider? = null,
) {
    private val selection = AssistantProviderSelection(context)
    private val currentProvider get() = provider ?: selection.current()
    private val credentials = AiCredentialStore(context.applicationContext)
    fun read(): NovaBrainConfiguration? = readRecord()?.configuration
    fun readRecord(): BrainConnectionRecord? = synchronized(LOCK) {
        currentProvider.credentialId?.let(::readRecord)
    }

    private fun readRecord(id: String): BrainConnectionRecord? {
        val bytes = credentials.read(id) ?: return null
        return try {
            val json = JSONObject(bytes.decodeToString())
            val configuration = NovaBrainConfiguration(json.getString("origin"), json.getString("token"))
            // Build86 has only origin/token. Invalid optional history cannot invalidate its credential.
            val last = json.optJSONObject("lastAuthenticated")?.let { saved -> runCatching {
                val at = java.time.Instant.parse(saved.getString("at"))
                require(at.toEpochMilli() > 0)
                val staging = saved.getBoolean("staging")
                BrainAuthenticatedCheck(at, staging, saved.getBoolean("analysisEnabled") && !staging)
            }.getOrNull() }
            BrainConnectionRecord(configuration, last)
        } finally { bytes.fill(0) }
    }
    fun save(configuration: NovaBrainConfiguration) = synchronized(LOCK) {
        val selected = currentProvider
        val other = when (selected) {
            AssistantProvider.NOVA_BRAIN -> AssistantProvider.OPENAI_GATEWAY
            AssistantProvider.OPENAI_GATEWAY -> AssistantProvider.NOVA_BRAIN
            AssistantProvider.LOCAL_ONLY -> error("Select a cloud provider first.")
        }
        credentials.read(checkNotNull(other.credentialId))?.let { bytes ->
            try {
                val saved = JSONObject(bytes.decodeToString())
                require(!java.net.URI(saved.getString("origin")).host.equals(
                    java.net.URI(configuration.origin).host, ignoreCase = true) &&
                    saved.getString("token") != configuration.token) {
                    "Use an independent HTTPS host and access token for each provider."
                }
            } finally { bytes.fill(0) }
        }
        selection.connectionWillChange(selected)
        write(checkNotNull(selected.credentialId), configuration, null)
    }
    fun rememberAuthenticated(configuration: NovaBrainConfiguration, status: BrainConnectionStatus,
        at: java.time.Instant = java.time.Instant.now()): BrainAuthenticatedCheck? = synchronized(LOCK) {
        require(status.phase == BrainConnectionPhase.CONNECTED && at.toEpochMilli() > 0)
        // A late response for a changed/removed token must not resurrect a connection or its history.
        val id = currentProvider.credentialId ?: return@synchronized null
        if (readRecord(id)?.configuration != configuration) return@synchronized null
        val last = BrainAuthenticatedCheck(at, status.staging, status.analysisEnabledOnServer && !status.staging)
        write(id, configuration, last)
        last
    }
    private fun write(id: String, configuration: NovaBrainConfiguration, last: BrainAuthenticatedCheck?) {
        val json = JSONObject().put("origin", configuration.origin).put("token", configuration.token)
        if (last != null) json.put("lastAuthenticated", JSONObject().put("at", last.at.toString())
            .put("staging", last.staging).put("analysisEnabled", last.analysisEnabled))
        val bytes = json.toString().toByteArray()
        try { credentials.save(id, bytes) } finally { bytes.fill(0) }
    }
    fun clear() = synchronized(LOCK) {
        val selected = currentProvider
        selected.credentialId?.let { id ->
            selection.connectionWillChange(selected)
            credentials.clear(id)
        }
    }
    private companion object { val LOCK = Any() }
}
