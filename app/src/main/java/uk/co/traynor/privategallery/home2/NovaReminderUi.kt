package uk.co.traynor.privategallery.home2

import android.Manifest
import android.content.Intent
import android.provider.Settings
import uk.co.traynor.privategallery.BuildConfig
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
internal fun NovaReminderPermission(space: SpaceContext, enabled: Boolean, persistent: Boolean = false) {
    if (space.spaceId != "primary") return
    if (BuildConfig.NOVAOS_TEST_EDITION) {
        Text("Android notifications are disabled in Test Edition. Reminder settings can still be saved.")
        return
    }
    var allowed by remember(space) { mutableStateOf(NovaReminders.canNotify(space)) }
    var persistentAllowed by remember(space) { mutableStateOf(NovaReminders.canNotifyPersistent(space)) }
    var refreshFailed by remember(space) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun refresh() {
        if (space.spaceId != "primary" || !space.current()) return
        val nowAllowed = NovaReminders.canNotify(space)
        val nowPersistentAllowed = NovaReminders.canNotifyPersistent(space)
        if (allowed == nowAllowed && persistentAllowed == nowPersistentAllowed) return
        allowed = nowAllowed
        persistentAllowed = nowPersistentAllowed
        refreshFailed = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { NovaReminders.refreshNotificationPermission(space) }
            }
            if (space.current() && allowed == nowAllowed && persistentAllowed == nowPersistentAllowed) refreshFailed = result.isFailure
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
    } else if (persistent && !persistentAllowed) {
        Text("Android has blocked the persistent reminder notification channel. Your reminder stays saved.")
        TextButton(enabled = enabled, onClick = {
            if (space.current()) runCatching {
                space.baseContext.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, space.baseContext.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, NovaReminders.PERSISTENT_CHANNEL)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { refreshFailed = true }
        }) { Text("Open reminder notification settings") }
    }
}
