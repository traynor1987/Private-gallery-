package uk.co.traynor.privategallery.novaos2

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.home2.PanicHomeAlertDialog
import uk.co.traynor.privategallery.intelligence.IntelligenceQuestion
import uk.co.traynor.privategallery.intelligence.IntelligenceRequest
import uk.co.traynor.privategallery.intelligence.OwnerPreviewStore
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed

@Composable
internal fun StorageCloudAdvice(prompt: String, canUse: () -> Boolean) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val currentUse by rememberUpdatedState(canUse)
    val providers = remember(context) { AssistantProviderSelection(context) }
    val preview = remember(context) { OwnerPreviewStore(context) }
    var pending by remember(prompt) { mutableStateOf<AssistantProviderChoice?>(null) }
    var request by remember(prompt) { mutableStateOf<IntelligenceRequest?>(null) }
    var result by remember(prompt) { mutableStateOf<String?>(null) }

    fun permitted(choice: AssistantProviderChoice): Boolean =
        currentUse() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            intelligencePrivateAllowed(context) && providers.choice() == choice &&
            (choice.provider != AssistantProvider.NOVA_BRAIN || !preview.isEnabled())

    DisposableEffect(lifecycle, prompt) {
        fun retire() {
            pending = null
            request?.cancel()
            request = null
            result = null
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) retire() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            retire()
        }
    }

    OutlinedButton(enabled = request == null, onClick = {
        val choice = providers.choice()
        when {
            choice.provider == AssistantProvider.LOCAL_ONLY -> result = "Local-only is active."
            !permitted(choice) -> result = "Cloud storage advice is unavailable with the current Nova Brain settings."
            else -> pending = choice
        }
    }) { Text(if (request == null) "Review cloud request" else "Waiting for cloud advice…") }
    result?.let { Text(it) }
    pending?.let { choice ->
        PanicHomeAlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Send storage totals to ${choice.provider.title}?") },
            text = { Text("One paid request sends the exact text below to ${choice.provider.title} and OpenAI. File names, paths, contents and the text you typed stay on this device.\n\n$prompt") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    if (request != null) return@TextButton
                    if (!permitted(choice)) {
                        result = "The assistant provider or connection changed. Review the request again."
                        return@TextButton
                    }
                    result = null
                    val call = IntelligenceRequest(IntelligenceQuestion(prompt), choice.provider, choice)
                    request = call
                    scope.launch {
                        try {
                            val response = withContext(Dispatchers.IO) {
                                val store = NovaBrainConnectionStore(context, choice.provider)
                                call.execute(store::read, allowed = { permitted(choice) })
                            }
                            if (request === call && call.active && permitted(choice)) result = response.answer
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            if (request === call) result = "Cloud advice is unavailable. A submitted request may count toward the allowance."
                        } finally {
                            if (request === call) request = null
                        }
                    }
                }) { Text("Send one request") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
}
