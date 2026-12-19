package uk.co.traynor.privategallery.home2

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.SpaceContext

@Composable
internal fun NovaReminderPermission(space: SpaceContext, enabled: Boolean) {
    if (space.spaceId != "primary") return
    var allowed by remember(space) { mutableStateOf(NovaReminders.canNotify(space)) }
    var refreshFailed by remember(space) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun refresh() {
        if (space.spaceId != "primary" || !space.current()) return
        val nowAllowed = NovaReminders.canNotify(space)
        if (allowed == nowAllowed) return
        allowed = nowAllowed
        refreshFailed = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { NovaReminders.refreshNotificationPermission(space) }
            }
            if (space.current() && allowed == nowAllowed) refreshFailed = result.isFailure
        }
    }
    val latestRefresh by rememberUpdatedState(newValue = { refresh() })
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, space) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) latestRefresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
    }
    if (refreshFailed) Text("Reminder notifications could not be refreshed. Reopen the tool to retry.")
    if (!allowed) {
        Text("Android notifications are off. Your reminder settings can still be saved.")
        TextButton(enabled = enabled, onClick = {
            if (space.current()) request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) { Text("Allow reminder notifications") }
    }
}
