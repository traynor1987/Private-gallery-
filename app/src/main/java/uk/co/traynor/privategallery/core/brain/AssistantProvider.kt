package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import uk.co.traynor.privategallery.core.editor.AiCredentialStore

internal enum class AssistantProvider(val title: String, val credentialId: String?, val dataRecipients: String) {
    NOVA_BRAIN("Nova Brain Server", "nova-brain-connection", "Nova Brain Server and OpenAI"),
    OPENAI_GATEWAY("OpenAI API gateway", "nova-openai-gateway-connection", "your Cloudflare Worker and OpenAI"),
    LOCAL_ONLY("Local-only", null, "this device"),
}

internal data class AssistantProviderChoice(
    val provider: AssistantProvider,
    val selectionRevision: String?,
    val connectionRevision: String?,
    val manualAccess: ManualAssistantAccessPolicy.State = ManualAssistantAccessPolicy.defaultState(),
)

/** Read-only owner settings inventory; no connection credentials, routes or revisions are exposed. */
internal data class ManualAssistantAccessOverview(
    val selected: AssistantProvider,
    val novaBrain: ManualAssistantAccessPolicy.Presentation,
    val openAiGateway: ManualAssistantAccessPolicy.Presentation,
)

internal class AssistantProviderSelection(context: Context) {
    private val settings = context.applicationContext.getSharedPreferences("nova_assistant_provider", Context.MODE_PRIVATE)
    private val credentials = AiCredentialStore(context.applicationContext)

    private fun providerFrom(saved: Map<String, *>): AssistantProvider = when (val name = saved["provider"]) {
        null -> AssistantProvider.NOVA_BRAIN
        else -> AssistantProvider.entries.firstOrNull { it.name == name } ?: AssistantProvider.LOCAL_ONLY
    }

    fun current(): AssistantProvider = synchronized(LOCK) { providerFrom(settings.all) }

    fun choice(): AssistantProviderChoice = synchronized(LOCK) {
        val saved = settings.all
        val provider = providerFrom(saved)
        AssistantProviderChoice(provider, saved["selection_revision"] as? String,
            saved[connectionKey(provider)] as? String, readManualAccess(provider))
    }

    /** Read independent restriction records without switching provider or touching connection records. */
    fun manualAccessOverview(): ManualAssistantAccessOverview = synchronized(LOCK) {
        ManualAssistantAccessOverview(
            providerFrom(settings.all),
            ManualAssistantAccessPolicy.presentation(readManualAccess(AssistantProvider.NOVA_BRAIN, overviewOnly = true)),
            ManualAssistantAccessPolicy.presentation(readManualAccess(AssistantProvider.OPENAI_GATEWAY, overviewOnly = true)),
        )
    }

    fun select(provider: AssistantProvider): Boolean = synchronized(LOCK) {
        settings.edit().putString("provider", provider.name)
            .putString("selection_revision", UUID.randomUUID().toString()).commit()
    }

    fun connectionWillChange(provider: AssistantProvider) = synchronized(LOCK) {
        check(settings.edit().putString(connectionKey(provider), UUID.randomUUID().toString()).commit())
    }

    private fun readManualAccess(provider: AssistantProvider, overviewOnly: Boolean = false): ManualAssistantAccessPolicy.State {
        val id = manualAccessId(provider) ?: return ManualAssistantAccessPolicy.defaultState()
        return try {
            val bytes = if (overviewOnly) credentials.readExistingManualRestriction(id) else credentials.read(id)
            try {
                // A missing, mismatched or partially written record fails closed. The
                // marker has only a random revision and carries no grant on its own.
                val marker = settings.all[manualAccessMarker(provider)]
                if (marker != null && marker !is String) ManualAssistantAccessPolicy.unavailable()
                else ManualAssistantAccessPolicy.decodeBound(bytes, marker as? String)
            } finally { bytes?.fill(0) }
        } catch (_: Exception) { ManualAssistantAccessPolicy.unavailable() }
    }

    /** Restriction only. Never grants automatic requests or overrides the per-request approval.
     * Each explicit change has a new encrypted revision, invalidating previously reviewed questions
     * even if the owner turns the restriction off again immediately.
     */
    fun setManualAccess(expected: AssistantProviderChoice, decision: ManualAssistantAccessPolicy.Decision): Boolean =
        synchronized(LOCK) {
            val provider = expected.provider
            val id = manualAccessId(provider) ?: return@synchronized false
            if (choice() != expected) return@synchronized false
            // A broken/missing configured record must first be explicitly repaired
            // as Deny. Never move directly from unavailable to a review-eligible state.
            if (ManualAssistantAccessPolicy.presentation(expected.manualAccess) ==
                ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED &&
                decision != ManualAssistantAccessPolicy.Decision.DENY) return@synchronized false
            val state = ManualAssistantAccessPolicy.fresh(decision)
            // Non-authoritative marker/signal prevents a missing record from looking like a migration.
            // Publish the marker before changing ciphertext; a crash with no file fails closed.
            if (!settings.edit().putString(manualAccessMarker(provider), state.revision()).commit()) return@synchronized false
            val bytes = ManualAssistantAccessPolicy.encode(state)
            try {
                credentials.save(id, bytes)
                // Same marker value would not notify observers; a distinct signal is not an approval.
                settings.edit().putString(manualAccessSignal(provider), UUID.randomUUID().toString()).commit()
            } catch (_: Exception) { false }
            finally { bytes.fill(0) }
        }

    fun observe(onChanged: (AssistantProviderChoice) -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChanged(choice()) }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onChanged(choice())
        return AutoCloseable { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun connectionKey(provider: AssistantProvider) = "connection_revision_${provider.name}"
    private fun manualAccessMarker(provider: AssistantProvider) = "manual_access_marker_${provider.name}"
    private fun manualAccessSignal(provider: AssistantProvider) = "manual_access_signal_${provider.name}"
    private fun manualAccessId(provider: AssistantProvider): String? = when (provider) {
        AssistantProvider.NOVA_BRAIN -> "manual-assistant-nova-brain"
        AssistantProvider.OPENAI_GATEWAY -> "manual-assistant-openai-gateway"
        AssistantProvider.LOCAL_ONLY -> null
    }

    private companion object { val LOCK = Any() }
}
