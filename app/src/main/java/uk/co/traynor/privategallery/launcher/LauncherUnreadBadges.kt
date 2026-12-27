package uk.co.traynor.privategallery.launcher

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Telephony
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.messaging.NativeSms
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.core.guardian.mayShowWhatsUpBody
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment

/** Opt-in stays device local; no messages, receipt state, or counts are persisted. */
internal object LauncherUnreadBadgePreference {
    private const val KEY = "carrier-unread-home"
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("nova_launcher_unread_display", Context.MODE_PRIVATE)
    fun enabled(context: Context) = runCatching { prefs(context).getBoolean(KEY, false) }.getOrDefault(false)
    fun set(context: Context, enabled: Boolean) {
        if (!enabled || intelligencePrivateAllowed(context) && LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL)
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

/** Native carrier provider only. No remote notification is interpreted as an unread receipt. */
internal class LauncherCarrierUnread(private val context: Context) {
    private val app = context.applicationContext

    fun allowed(): Boolean = runCatching {
        app.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            LauncherUnreadBadgePreference.enabled(app) &&
            LauncherEnvironment.current(app) == LauncherEnvironment.NORMAL &&
            intelligencePrivateAllowed(app) && NativeSms(app).hasRole() &&
            app.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun count(): Int? = LauncherUnreadBadgePolicy.readCombined(
        { allowed() },
        {
            app.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms._ID),
                "${Telephony.Sms.READ} = ?", arrayOf("0"), null)?.use { it.count }
        },
        {
            // Native unread Inbox notice and retrieved rows, never outgoing delivery/read reports.
            app.contentResolver.query(Telephony.Mms.Inbox.CONTENT_URI, arrayOf(Telephony.Mms._ID),
                "${Telephony.BaseMmsColumns.READ} = ? AND ${Telephony.BaseMmsColumns.MESSAGE_TYPE} IN (?, ?)",
                arrayOf("0", "130", "132"), null)?.use { it.count }
        },
    )
}

/** Device-local safe archive display; absent preference is enabled, explicit opt-out is retained. */
internal object LauncherCapturedUnreadBadgePreference {
    private const val KEY = "captured-safe-unread-home"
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

internal fun capturedBadgeDisplayAllowed(context: Context): Boolean = runCatching {
    val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return@runCatching false
    context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
        !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked &&
        LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
        intelligencePrivateAllowed(context)
}.getOrDefault(false)

internal class LauncherCapturedUnread(private val context: Context) {
    private val app = context.applicationContext
    fun allowed(): Boolean = capturedBadgeDisplayAllowed(app) &&
        LauncherCapturedUnreadBadgePreference.enabled(app)

    // The archive's existing conversation mapper deduplicates reposts. It never returns
    // message bodies to this reader; only a scalar count leaves it. Protected, waiting,
    // concealed, ambiguous and paused captures do not contribute to Home's visible badge.
    fun count(): Int? = runCatching {
        if (!allowed()) return@runCatching null
        val store = GuardianCaptureStore(app)
        val now = guardianInboxClock(app)
        val revision = GuardianCaptureStore.archiveChanges.value
        val rows = store.whatsUpRows(GuardianCapture.retention(app), now)
        val concealed = store.whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(app)
        val count = capturedLauncherUnreadCount(rows, concealed) { pause?.blocks(it) == true }
        // Do not publish a snapshot if archive/read/concealment or pause authority changed during the read.
        count.takeIf { GuardianWhatsUpPause.current(app) == pause &&
            store.whatsUpConcealedConversations() == concealed &&
            revision == GuardianCaptureStore.archiveChanges.value && allowed() }
    }.getOrNull()
}

internal fun capturedLauncherUnreadCount(
    rows: List<GuardianInboxRow>, concealed: Map<String, Set<String>>,
    blocked: (GuardianInboxRow) -> Boolean,
): Int {
    // Use the very same deduplicated entries/read flags as the authenticated reader.
    // A paused source record must not be counted indirectly through a repost representative.
    val blockedIds = rows.asSequence().filter(blocked).mapTo(hashSetOf()) { it.id }
    return whatsUpConversationEntries(rows, showSenders = false)
        .filterNot { entry -> entry.isConcealed(concealed) || entry.sourceIds.any(blockedIds::contains) }
        .sumOf { entry -> entry.messages.count {
            !it.whatsUpRead && it.captureAccount != null && it.mayShowWhatsUpBody()
        } }
}

internal val LocalLauncherUnreadCounts = compositionLocalOf<Map<String, Int>> { emptyMap() }

@Composable
internal fun rememberLauncherUnreadCounts(ordinaryHome: Boolean): Map<String, Int> {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val optedIn = LauncherUnreadBadgePreference.observe(context)
    val captured = LauncherCapturedUnreadBadgePreference.observe(context)
    val active = ordinaryHome && (captured || optedIn) && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val reader = remember(context) { LauncherCarrierUnread(context) }
    val capturedReader = remember(context) { LauncherCapturedUnread(context) }
    var count by remember(context, active, optedIn, captured) { mutableStateOf<Int?>(null) }
    var changed by remember(context, active, optedIn, captured) { mutableIntStateOf(0) }

    DisposableEffect(active, context, optedIn, captured) {
        if (!active) onDispose { }
        else {
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            var disposed = false
            fun invalidate() {
                if (!disposed) { count = null; changed++ }
            }
            val observer = object : android.database.ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) { invalidate() }
            }
            // Observing does not request permission; role loss and screen-off invalidate the count.
            val registered = runCatching {
                if (!captured && reader.allowed()) {
                    context.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
                    context.contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
                }
                true
            }.getOrDefault(false)
            if (!registered) runCatching { context.contentResolver.unregisterContentObserver(observer) }
            val role = uk.co.traynor.privategallery.core.messaging.NativeMessagingRole(context)
                .observeRoleChanges { handler.post { invalidate() } }
            val screen = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: android.content.Intent?) { invalidate() }
            }
            val listening = runCatching {
                context.registerReceiver(screen, android.content.IntentFilter().apply {
                    addAction(android.content.Intent.ACTION_SCREEN_OFF)
                    addAction(android.content.Intent.ACTION_USER_PRESENT)
                }, Context.RECEIVER_NOT_EXPORTED)
                true
            }.getOrDefault(false)
            onDispose {
                disposed = true
                role.close()
                if (registered) runCatching { context.contentResolver.unregisterContentObserver(observer) }
                if (listening) runCatching { context.unregisterReceiver(screen) }
            }
        }
    }
    LaunchedEffect(active, optedIn, captured) {
        if (active && captured) GuardianCaptureStore.archiveChanges.collectLatest {
            count = null
            changed++
        }
    }
    LaunchedEffect(active, optedIn, captured) {
        if (active && captured) GuardianWhatsUpPause.state.collectLatest {
            count = null
            changed++
        }
    }
    LaunchedEffect(active, changed, reader, capturedReader, optedIn, captured) {
        if (!active) return@LaunchedEffect
        while (isActive) {
            val epoch = changed
            // Captured mode takes precedence; combining with carrier totals would double count SMS.
            val current = withContext(Dispatchers.IO) { if (captured) capturedReader.count() else reader.count() }
            if (epoch == changed) count = current?.takeIf { if (captured) capturedReader.allowed() else reader.allowed() }
            delay(5_000L)
        }
    }
    return if (active && (if (captured) capturedReader.allowed() else reader.allowed())) count?.takeIf { it > 0 }?.let {
        mapOf(LauncherBuiltIn.WHATS_UP.app(context.packageName).component to it)
    } ?: emptyMap() else emptyMap()
}
