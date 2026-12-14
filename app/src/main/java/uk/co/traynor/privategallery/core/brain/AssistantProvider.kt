package uk.co.traynor.privategallery.core.brain

import android.content.Context

internal enum class AssistantProvider(val title: String, val credentialId: String?) {
    NOVA_BRAIN("Nova Brain Server", "nova-brain-connection"),
    OPENAI_GATEWAY("OpenAI API gateway", "nova-openai-gateway-connection"),
    LOCAL_ONLY("Local-only", null),
}

internal class AssistantProviderSelection(context: Context) {
    private val settings = context.applicationContext.getSharedPreferences("nova_assistant_provider", Context.MODE_PRIVATE)

    fun current(): AssistantProvider = when (val saved = settings.getString("provider", null)) {
        null -> AssistantProvider.NOVA_BRAIN
        else -> AssistantProvider.entries.firstOrNull { it.name == saved } ?: AssistantProvider.LOCAL_ONLY
    }

    fun select(provider: AssistantProvider): Boolean =
        settings.edit().putString("provider", provider.name).commit()
}
