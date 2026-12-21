package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState

/** No protected-mode or driving exception for the private owner-input review. */
internal fun companionOwnerReviewAllowed(space: SpaceContext): Boolean =
    runCatching {
        space.spaceId == "primary" && space.current() &&
            intelligencePrivateAllowed(space.baseContext) &&
            LauncherEnvironment.current(space.baseContext) == LauncherEnvironment.NORMAL &&
            WorkingState.decode(NovaSystemConfig(space.baseContext.applicationContext, "working-mode")
                .read()?.let { JSONObject(it) }).active?.driving != true
    }.getOrDefault(false)

/**
 * Owner-typed/pasted material stays in this authenticated editor only. No clipboard read,
 * captured-message fetch, intent payload, saveable state, or writes from this component.
 */
@Composable
internal fun CompanionOwnerTextReminder(
    space: SpaceContext, taskId: String, enabled: Boolean, onApply: (String) -> Boolean,
) {
    key(space, taskId) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val window = LocalWindowInfo.current
        val liveEnabled by rememberUpdatedState(enabled)
        val liveApply by rememberUpdatedState(onApply)
        var attached by remember { mutableStateOf(true) }
        var open by remember { mutableStateOf(false) }
        var input by remember { mutableStateOf("") }
        var reviewed by remember { mutableStateOf<CompanionMessageReminderPolicy.Suggestion?>(null) }
        var noSuggestion by remember { mutableStateOf(false) }
        var available by remember { mutableStateOf(false) }

        fun clear() {
            open = false
            input = ""
            reviewed = null
            noSuggestion = false
        }
        fun mayReview(): Boolean = attached && liveEnabled && window.isWindowFocused &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && companionOwnerReviewAllowed(space)

        DisposableEffect(space, lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP ||
                    event == Lifecycle.Event.ON_DESTROY) {
                    available = false
                    clear()
                }
            }
            lifecycle.addObserver(observer)
            val retirement = space.onRetire {
                available = false
                clear()
            }
            onDispose {
                attached = false
                clear()
                lifecycle.removeObserver(observer)
                retirement.close()
            }
        }
        LaunchedEffect(space, lifecycle, window.isWindowFocused, enabled) {
            while (attached && space.current()) {
                available = mayReview()
                if (!available) clear()
                delay(500)
            }
            available = false
            clear()
        }

        if (available && !open) {
            OutlinedButton(onClick = {
                if (mayReview()) { clear(); open = true }
            }, modifier = Modifier.testTag("companion-owner-text-open")) { Text("Review a message I enter") }
        }
        if (available && open && window.isWindowFocused && enabled) {
            Text("Type or paste one request you choose to review. Only an approved task title is copied; choose its date and time separately.")
            OutlinedTextField(input, onValueChange = { next ->
                if (mayReview() && open) {
                    input = next.take(221)
                    reviewed = null
                    noSuggestion = false
                }
            }, modifier = Modifier.fillMaxWidth().testTag("companion-owner-text-input"),
                label = { Text("Message to review") }, maxLines = 3)
            OutlinedButton(enabled = input.isNotBlank(), onClick = {
                if (!mayReview() || !open) { clear(); return@OutlinedButton }
                reviewed = CompanionMessageReminderPolicy.suggestOwnerInput(
                    true, space.current(), mayReview(), true, false
                ) { input }.orElse(null)
                noSuggestion = reviewed == null
            }, modifier = Modifier.testTag("companion-owner-text-review")) { Text("Review task title") }
            if (noSuggestion) Text("No single clear task found. Enter a title directly instead.")
            reviewed?.let { suggestion ->
                Text("Suggested title: ${suggestion.excerpt()}", modifier = Modifier.testTag("companion-owner-text-suggestion"))
                OutlinedButton(onClick = {
                    if (!mayReview() || !open || reviewed !== suggestion) { clear(); return@OutlinedButton }
                    val fresh = CompanionMessageReminderPolicy.suggestOwnerInput(
                        true, space.current(), mayReview(), true, false
                    ) { input }.orElse(null)
                    if (fresh != null && fresh.excerpt() == suggestion.excerpt() && mayReview() &&
                        liveApply(fresh.excerpt())) clear()
                    else clear()
                }, modifier = Modifier.testTag("companion-owner-text-apply")) { Text("Use reviewed title") }
            }
            TextButton(onClick = { clear() }, modifier = Modifier.testTag("companion-owner-text-cancel")) { Text("Cancel message review") }
        }
    }
}
