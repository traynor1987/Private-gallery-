package uk.co.traynor.privategallery.core.brain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberAssistantProviderChoice(selection: AssistantProviderSelection): AssistantProviderChoice {
    var choice by remember(selection) { mutableStateOf(selection.choice()) }
    DisposableEffect(selection) {
        val subscription = selection.observe { choice = it }
        onDispose { subscription.close() }
    }
    return choice
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantProviderPicker(
    selected: AssistantProvider,
    enabled: Boolean,
    onSelect: (AssistantProvider) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    // Keep the controls in the authenticated window. A focusable popup would lock What's Up.
    Column {
        OutlinedButton(onClick = { open = !open }, enabled = enabled,
            modifier = Modifier.testTag("assistant-provider-picker")) {
            Text("AI provider · ${selected.title}")
        }
        if (open && enabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistantProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = provider == selected,
                        onClick = {
                            open = false
                            if (provider != selected) onSelect(provider)
                        },
                        label = {
                            Text(when (provider) {
                                AssistantProvider.NOVA_BRAIN -> "Nova Brain"
                                AssistantProvider.OPENAI_GATEWAY -> "OpenAI"
                                AssistantProvider.LOCAL_ONLY -> "Local-only"
                            })
                        },
                        modifier = Modifier.testTag("assistant-provider-${provider.name}"),
                    )
                }
            }
        }
    }
}
