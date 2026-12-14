package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.core.messaging.SmsComposeDraft
import uk.co.traynor.privategallery.core.messaging.SmsComposeTarget
import uk.co.traynor.privategallery.ui.NovaFeaturePanel
import uk.co.traynor.privategallery.ui.NovaFeatureSurface

@Composable
internal fun WhatsUpSmsComposer(
    target: SmsComposeTarget,
    onOpenMessages: suspend (SmsComposeDraft, SmsComposeTarget) -> String?,
    onClose: () -> Unit,
) {
    var recipient by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<SmsComposeDraft?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val draft = remember(recipient, message) { SmsComposeDraft.prepare(recipient, message) }
    fun back() {
        if (!busy) {
            if (reviewed != null) reviewed = null else onClose()
        }
    }
    BackHandler(onBack = ::back)
    NovaFeatureSurface(Modifier.fillMaxSize().testTag("whats-up-sms-composer")) {
      Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().testTag("whats-up-sms-title-area"), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back from SMS composer") }
            Text("Send SMS", style = MaterialTheme.typography.titleLarge)
        }
        Text("Finish sending in ${target.label}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val approved = reviewed
        if (approved == null) {
            OutlinedTextField(recipient, { recipient = it; problem = null },
                label = { Text("Recipient number") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth().testTag("whats-up-sms-recipient"))
            OutlinedTextField(message, {
                if (it.length <= 2_000) {
                    message = it
                    problem = null
                } else problem = "SMS drafts can contain up to 2,000 characters."
            },
                label = { Text("SMS message") }, minLines = 3, maxLines = 6,
                modifier = Modifier.fillMaxWidth().testTag("whats-up-sms-message"))
            Button(onClick = { reviewed = draft; problem = null }, enabled = draft != null) { Text("Review draft") }
        } else {
            NovaFeaturePanel(Modifier.fillMaxWidth()) {
                Text("To ${approved.recipient}", Modifier.fillMaxWidth().testTag("whats-up-sms-review-title"),
                    style = MaterialTheme.typography.titleMedium)
                Text(approved.message)
            }
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        problem = onOpenMessages(approved, target)
                        if (problem == null) onClose() else reviewed = null
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Open ${target.label}") }
            TextButton(onClick = ::back, enabled = !busy) { Text("Edit draft") }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      }
    }
}
