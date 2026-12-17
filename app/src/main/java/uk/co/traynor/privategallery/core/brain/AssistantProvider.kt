package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

internal enum class AssistantProvider(val title: String, val credentialId: String?, val dataRecipients: String) {
    NOVA_BRAIN("Nova Brain Server", "nova-brain-connection", "Nova Brain Server and OpenAI"),
    OPENAI_GATEWAY("OpenAI API gateway", "nova-openai-gateway-connection", "your Cloudflare Worker and OpenAI"),
    LOCAL_ONLY("Local-only", null, "this device"),
}

internal data class AssistantProviderChoice(
    val provider: AssistantProvider,
    val selectionRevision: String?,
    val connectionRevision: String?,
)

internal class AssistantProviderSelection(context: Context) {
    private val settings = context.applicationContext.getSharedPreferences("nova_assistant_provider", Context.MODE_PRIVATE)

    fun current(): AssistantProvider = choice().provider

    fun choice(): AssistantProviderChoice {
        val saved = settings.all
        val provider = when (val name = saved["provider"]) {
            null -> AssistantProvider.NOVA_BRAIN
            else -> AssistantProvider.entries.firstOrNull { it.name == name } ?: AssistantProvider.LOCAL_ONLY
        }
        return AssistantProviderChoice(provider, saved["selection_revision"] as? String,
            saved[connectionKey(provider)] as? String)
    }

    fun select(provider: AssistantProvider): Boolean =
        settings.edit().putString("provider", provider.name)
            .putString("selection_revision", UUID.randomUUID().toString()).commit()

    fun connectionWillChange(provider: AssistantProvider) {
        check(settings.edit().putString(connectionKey(provider), UUID.randomUUID().toString()).commit())
    }

    fun observe(onChanged: (AssistantProviderChoice) -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChanged(choice()) }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onChanged(choice())
        return AutoCloseable { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun connectionKey(provider: AssistantProvider) = "connection_revision_${provider.name}"
}
