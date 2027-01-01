package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionReminderTransfer
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.openNovaPrimaryPresentation

/** The existing single-use opaque Primary presentation action carries no private extras.
 * A separate expiring ticket retains only the explicitly approved title, not the source/ID/lease.
 */
internal fun openApprovedCompanionReminder(
    context: Context, approved: CompanionMessageReminderPolicy.Suggestion, sourceAllowed: () -> Boolean,
): Boolean {
    val ticket = CompanionReminderTransfer.issue(approved, runCatching(sourceAllowed).getOrDefault(false), true, SystemClock.elapsedRealtime())
        ?: return false
    if (!runCatching(sourceAllowed).getOrDefault(false)) { ticket.discard(); return false }
    // Expire even if Primary authentication never completes or the destination is abandoned.
    Handler(Looper.getMainLooper()).postDelayed({ ticket.discard() }, CompanionReminderTransfer.EXPIRY_MS)
    return openNovaPrimaryPresentation(context) { space, close, allowed ->
        TransferredCompanionReminderScreen(space, ticket, close, allowed)
    }.also { if (!it) ticket.discard() }
}

@Composable
internal fun TransferredCompanionReminderScreen(
    space: SpaceContext, ticket: CompanionReminderTransfer, close: () -> Unit, allowed: () -> Boolean,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    val latestAllowed by rememberUpdatedState(allowed)
    val latestClose by rememberUpdatedState(close)
    var attached by remember(space, ticket) { mutableStateOf(true) }
    var preview by remember(space, ticket) { mutableStateOf<String?>(null) }
    var applied by remember(space, ticket) { mutableStateOf(false) }
    var seed by remember(space, ticket) { mutableStateOf<String?>(null) }
    var checked by remember(space, ticket) { mutableStateOf(false) }
    var retired by remember(space, ticket) { mutableStateOf(false) }
    fun gate(): Boolean = runCatching {
        attached && !retired && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            window.isWindowFocused && latestAllowed() && companionOwnerReviewAllowed(space)
    }.getOrDefault(false)
    fun retire() {
        ticket.discard()
        retired = true
        preview = null
        seed = null
    }
    DisposableEffect(space, ticket, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP ||
                event == Lifecycle.Event.ON_DESTROY) retire()
        }
        lifecycle.addObserver(observer)
        val retirement = space.onRetire { retire() }
        onDispose {
            attached = false
            retire()
            retirement.close()
            lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(space, ticket) {
        while (attached) {
            if (retired || !space.current() || !companionOwnerReviewAllowed(space) ||
                ((preview != null || applied) && !gate())) {
                retire()
                latestClose()
                return@LaunchedEffect
            }
            if (!applied && gate()) {
                val now = SystemClock.elapsedRealtime()
                if (!checked) {
                    preview = ticket.review(now, true)
                    checked = true
                } else if (preview != null && !ticket.stillReviewable(now, true)) preview = null
            }
            delay(250)
        }
    }
    if (retired) return
    if (applied && gate()) {
        NovaTasksScreen(space, onBack = { retire(); latestClose() }, initialReminderDraft = true,
            takeApprovedReminderTitle = {
                val title = seed.takeIf { gate() }
                seed = null
                title
            },
            transferredReminderAuthority = ::gate)
    } else if (!applied) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Review transferred reminder", style = MaterialTheme.typography.headlineSmall)
            val shown = preview
            if (shown != null && gate()) {
                Text(shown, modifier = Modifier.testTag("companion-transferred-title"))
                Text("Only this action title was transferred. Nothing has been saved. Choose a date and time after applying it.")
                Button(onClick = {
                    if (!gate() || preview != shown || applied) { retire(); latestClose(); return@Button }
                    val title = ticket.apply(shown, SystemClock.elapsedRealtime(), gate(), true)
                    if (title == null) {
                        preview = null
                        checked = true
                    } else {
                        preview = null
                        seed = title
                        applied = true
                    }
                }, modifier = Modifier.testTag("companion-transferred-apply")) { Text("Use title in reminder") }
            } else if (checked) {
                Text("The reminder transfer expired or is unavailable. No task was saved.")
            } else Text("Checking current Nova Space access…")
            TextButton(onClick = { retire(); latestClose() }) { Text("Cancel") }
        }
    }
}
