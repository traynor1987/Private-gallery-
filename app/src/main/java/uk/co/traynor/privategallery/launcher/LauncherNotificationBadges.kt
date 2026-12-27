package uk.co.traynor.privategallery.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause

/** No messages or notification counts are persisted; opt out independently of What's Up unread. */
internal object LauncherNotificationBadgePreference {
    private const val KEY = "active-app-notification-badges"
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nova_launcher_unread_display", Context.MODE_PRIVATE)
    fun enabled(context: Context) = runCatching { prefs(context).getBoolean(KEY, true) }.getOrDefault(false)
    fun set(context: Context, enabled: Boolean) {
        if (!enabled || capturedBadgeDisplayAllowed(context))
            prefs(context).edit().putBoolean(KEY, enabled).apply()
    }

    @Composable
    fun observe(context: Context): Boolean {
        var optedIn by remember(context) { mutableStateOf(enabled(context)) }
        DisposableEffect(context) {
            val store = prefs(context)
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == KEY || key == null) optedIn = enabled(context)
            }
            store.registerOnSharedPreferenceChangeListener(listener)
            optedIn = enabled(context)
            onDispose { store.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return optedIn
    }
}

internal val LocalLauncherNotificationBadges =
    compositionLocalOf<Map<LauncherNotificationBadgePolicy.Source, LauncherNotificationBadgePolicy.Badge>> { emptyMap() }
internal val LocalLauncherCapturedUnreadMode = compositionLocalOf { false }

@Composable
internal fun rememberLauncherNotificationBadges(ordinaryHome: Boolean):
    Map<LauncherNotificationBadgePolicy.Source, LauncherNotificationBadgePolicy.Badge> {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val optedIn = LauncherNotificationBadgePreference.observe(context)
    val active = ordinaryHome && optedIn && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val currentActive by rememberUpdatedState(active)
    fun allowed() = currentActive && capturedBadgeDisplayAllowed(context) &&
        LauncherNotificationBadgePreference.enabled(context) && GuardianNotificationListener.hasConnectedAccess(context) &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    var result by remember(context, active) {
        mutableStateOf<Map<LauncherNotificationBadgePolicy.Source, LauncherNotificationBadgePolicy.Badge>>(emptyMap())
    }
    var changed by remember(context, active) { mutableIntStateOf(0) }

    DisposableEffect(context, active) {
        if (!active) onDispose { } else {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: android.content.Intent?) {
                    result = emptyMap()
                    changed++
                }
            }
            val registered = runCatching {
                context.registerReceiver(receiver, android.content.IntentFilter().apply {
                    addAction(android.content.Intent.ACTION_SCREEN_OFF)
                    addAction(android.content.Intent.ACTION_USER_PRESENT)
                    addAction(android.content.Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                    addAction(android.content.Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                }, Context.RECEIVER_NOT_EXPORTED)
                true
            }.getOrDefault(false)
            onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
        }
    }
    LaunchedEffect(context, active) {
        if (active) GuardianNotificationListener.launcherNotificationChanges.collectLatest {
            result = emptyMap()
            changed++
        }
    }
    LaunchedEffect(context, active) {
        if (active) GuardianCaptureStore.archiveChanges.collectLatest {
            result = emptyMap()
            changed++
        }
    }
    LaunchedEffect(context, active) {
        if (active) GuardianWhatsUpPause.state.collectLatest {
            result = emptyMap()
            changed++
        }
    }

    LaunchedEffect(context, active, changed) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            val epoch = changed
            val snapshot = withContext(Dispatchers.IO) {
                GuardianNotificationListener.launcherNotificationBadges(context, ::allowed)
            }
            if (epoch == changed) result = snapshot?.takeIf { allowed() }.orEmpty()
            // Also recheck Android access/ranking if a platform callback was missed.
            delay(3_000L)
        }
    }
    return if (active && allowed()) result else emptyMap()
}

internal data class LauncherTileBadge(val number: Int?, val unreadOnly: Boolean) {
    val description: String get() = when {
        number == null -> "new notifications"
        unreadOnly -> "$number unread messages"
        else -> "$number notifications"
    }
    val label: String? get() = number?.let { if (it > 99) "99+" else it.toString() }
    val tag: String get() = when {
        number == null -> "launcher-notification-dot"
        unreadOnly -> "launcher-carrier-unread-$number"
        else -> "launcher-notification-badge-$number"
    }
}

/** Folder totals use distinct package/profile sources, not repeated activity icons. */
internal fun launcherTileBadge(
    members: List<LauncherApp>,
    unread: Map<String, Int>,
    notifications: Map<LauncherNotificationBadgePolicy.Source, LauncherNotificationBadgePolicy.Badge>,
    capturedUnreadMode: Boolean,
): LauncherTileBadge? {
    val distinct = members.distinctBy { it.component }
    val unreadCount = LauncherUnreadBadgePolicy.forMembers(distinct.map { it.component }, unread)
    val badgeSources = distinct.asSequence()
        .filter { (unread[it.component] ?: 0) <= 0 }
        .map { LauncherNotificationBadgePolicy.Source(it.packageName, it.profileSerial) }
        .distinct()
        .mapNotNull(notifications::get)
        // What's Up's safe aggregate already covers verified safe Guardian source
        // messages. A folder with What's Up must not count those originals twice.
        .filterNot { capturedUnreadMode && unreadCount > 0 && it.guarded() }
        .toList()
    if (badgeSources.isEmpty()) return unreadCount.takeIf { it > 0 }?.let { LauncherTileBadge(it, true) }
    if (badgeSources.any { it.number() == null }) return LauncherTileBadge(null, false)
    val count = unreadCount.toLong() + badgeSources.sumOf { it.number().toLong() }
    return LauncherTileBadge(count.takeIf { it > 0L && it <= Int.MAX_VALUE.toLong() }?.toInt(), false)
}
