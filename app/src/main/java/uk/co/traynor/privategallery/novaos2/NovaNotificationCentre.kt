package uk.co.traynor.privategallery.novaos2

import android.app.Notification
import android.content.Context
import android.provider.Settings
import android.provider.Telephony
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.AppSettingsAlt
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_WHATSAPP
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.intelligence.IntelligenceGuardian
import uk.co.traynor.privategallery.intelligence.intelligenceGuardian
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.launcher.GuardianSafeNotifications
import uk.co.traynor.privategallery.launcher.CentreWhatsUpPreview
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import uk.co.traynor.privategallery.launcher.forLauncherApp
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.ZoneId

internal data class CentreAndroidNotice(val app: String, val title: String?, val body: String?)

private data class NotificationCentreState(
    val access: Boolean,
    val connected: Boolean,
    val android: List<CentreTimedAndroidNotice>,
    val priorityAndroid: Set<String>,
    val previews: List<CentreWhatsUpPreview>,
    val history: List<CentreWhatsUpPreview>,
    val guardian: IntelligenceGuardian?,
)

private enum class CentreFilter(val title: String, val tag: String) {
    ALL("All", "all"), MESSAGES("Messages", "messages"), PRIORITY("Priority", "priority"), ANDROID("Android", "android")
}

private data class CentreTimedAndroidNotice(val id: String, val postedAt: Long, val notice: CentreAndroidNotice)

internal fun centreNoticeDay(at: Long, today: LocalDate, zone: ZoneId): String = when {
    at <= 0 -> "Time unavailable"
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == today -> "Today"
    else -> "Earlier"
}

private fun centreNoticeTime(at: Long, zone: ZoneId): String? =
    at.takeIf { it > 0 }?.let {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(it).atZone(zone))
    }

private data class CentreCardModel(
    val id: String, val source: String, val at: Long, val title: String, val body: String?,
    val message: Boolean, val read: Boolean? = null,
)


@Composable
private fun CentreSection(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(19.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Only already-admitted preview fields are rendered, including when expanded. */
@Composable
private fun CentreNoticeCard(
    item: CentreCardModel, zone: ZoneId,
    actionLabel: String? = null, onAction: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().testTag("notification-centre-card").semantics {
            stateDescription = if (expanded) "Expanded" else "Collapsed"
        },
        shape = shape, color = colors.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer) {
                    Icon(if (item.message) Icons.Default.Sms else Icons.Default.Notifications,
                        contentDescription = null, tint = colors.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp).size(20.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.source, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        centreNoticeTime(item.at, zone)?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                    Text(item.title, style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                    item.body?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            if (expanded) {
                item.read?.let {
                    Text(if (it) "Read in What’s Up" else "Unread in What’s Up",
                        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction) { Text(actionLabel) }
                } else if (!item.message) {
                    Text("Android owns notification actions and dismissal.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

private val publicStatusCategories = setOf(
    Notification.CATEGORY_STATUS, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_TRANSPORT,
)

private fun CharSequence.sanitized(limit: Int): String =
    take(limit).filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
        .toString().trim().trimEnd(Char::isHighSurrogate)

/** Only explicitly public status content reaches the launcher. Android owns actions and dismissal. */
internal fun centreAndroidNotice(
    notification: Notification, sourcePackage: String, localPackage: String, smsPackage: String?, appLabel: () -> String,
): CentreAndroidNotice? {
    if (sourcePackage in setOf(localPackage, smsPackage, GUARDIAN_WHATSAPP, GUARDIAN_MESSENGER) ||
        notification.visibility == Notification.VISIBILITY_SECRET ||
        notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
        notification.category in setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_EMAIL,
            Notification.CATEGORY_CALL, Notification.CATEGORY_SOCIAL) ||
        notification.extras.containsKey(Notification.EXTRA_MESSAGES) ||
        notification.extras.getString(Notification.EXTRA_TEMPLATE) == Notification.MessagingStyle::class.java.name
    ) return null
    val public = notification.takeIf { it.category in publicStatusCategories }?.let {
        it.publicVersion ?: it.takeIf { version -> version.visibility == Notification.VISIBILITY_PUBLIC }
    }
    fun field(key: String, limit: Int) = public?.extras?.getCharSequence(key)?.sanitized(limit)?.takeIf(String::isNotBlank)
    val label = appLabel().sanitized(72).ifBlank { "Android app" }
    return CentreAndroidNotice(label, field(Notification.EXTRA_TITLE, 100), field(Notification.EXTRA_TEXT, 180))
}

private fun loadNotificationCentre(context: Context, refreshGuardian: Boolean, previous: IntelligenceGuardian?): NotificationCentreState {
    val access = GuardianNotificationListener.hasAccess(context)
    val active = if (access) GuardianNotificationListener.centreNotifications(context) else null
    val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
    val packages = context.packageManager
    val android = active.orEmpty().asSequence().sortedByDescending { it.postTime }.mapNotNull { notice ->
        runCatching {
            centreAndroidNotice(notice.notification, notice.packageName, context.packageName, sms) {
                runCatching { packages.getApplicationLabel(packages.getApplicationInfo(notice.packageName, 0)).toString() }
                    .getOrDefault("Android app")
            }?.let { CentreTimedAndroidNotice(notice.key, notice.postTime, it) }
        }.getOrNull()
    }.take(32).toList()
    val previews = if (active == null) emptyList() else runCatching {
        GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = false)
    }.getOrDefault(emptyList())
    val history = if (active == null) emptyList() else runCatching {
        GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = true)
    }.getOrDefault(emptyList())
    val guardian = if (!refreshGuardian) previous else runCatching {
        val zone = ZoneId.systemDefault()
        intelligenceGuardian(context, LocalDate.now(zone), zone)
    }.getOrNull()
    val priorityAndroid = GuardianNotificationListener.centrePriorityNotifications(context, android.mapTo(mutableSetOf()) { it.id })
    return NotificationCentreState(access, active != null, android, priorityAndroid, previews, history, guardian)
}

@Composable
internal fun NovaNotificationCentre(host: NovaSystemHost) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    val active = resumed.isAtLeast(Lifecycle.State.RESUMED) && host.foregroundAllowed()
    val window = LocalActivity.current?.window
    var feed by remember(active) { mutableStateOf<NotificationCentreState?>(null) }
    var query by remember(active) { mutableStateOf("") }
    var filter by remember(active) { mutableStateOf(CentreFilter.ALL) }
    var removed by remember(active) { mutableStateOf(emptySet<String>()) }
    // Read-clearing requests contain only the currently visible opaque receipts.
    var clearing by remember(active) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(active, clearing) {
        val requested = clearing ?: return@LaunchedEffect
        try {
            if (active && host.foregroundAllowed() && intelligencePrivateAllowed(context)) {
                val cleared = withContext(Dispatchers.IO) {
                    GuardianSafeNotifications.clearCentreReadPreviews(context, requested)
                }
                if (active && host.foregroundAllowed() && intelligencePrivateAllowed(context)) removed = removed + cleared
            }
        } finally { clearing = null }
    }
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure = (window?.attributes?.flags ?: 0) and flag != 0
        window?.addFlags(flag)
        onDispose { if (!alreadySecure) window?.clearFlags(flag) }
    }
    LaunchedEffect(active, context, lifecycle) {
        if (!active) return@LaunchedEffect
        try {
            var poll = 0
            while (isActive && host.foregroundAllowed() && intelligencePrivateAllowed(context)) {
                val refreshGuardian = poll++ % 6 == 0
                val previous = feed?.guardian
                val next = withContext(Dispatchers.IO) {
                    if (intelligencePrivateAllowed(context)) loadNotificationCentre(context, refreshGuardian, previous) else null
                }
                feed = next.takeIf { host.foregroundAllowed() && intelligencePrivateAllowed(context) }
                delay(2_500)
            }
        } finally { feed = null }
    }

    fun openBuiltIn(destination: LauncherBuiltIn) {
        if (!active || !host.foregroundAllowed() || !intelligencePrivateAllowed(context)) return
        val app = host.apps.firstOrNull { it.component == destination.app(context.packageName).component }
        if (app != null && host.decisions.forLauncherApp(app)?.canLaunch == true) host.launch(app)
    }
    Column(
        Modifier.fillMaxWidth().testTag(if (host.wide) "notification-centre-inner" else "notification-centre-cover")
            .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val current = feed.takeIf { active && host.foregroundAllowed() && intelligencePrivateAllowed(context) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Android shade: swipe from the top edge.", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { host.open(NovaSystemId.CONTROL) },
                enabled = active && NovaSystemId.CONTROL in host.available) {
                Icon(Icons.Default.Tune, null, Modifier.size(18.dp))
                Text("Control Centre", Modifier.padding(start = 6.dp))
            }
        }
        if (active) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("notification-centre-search"),
                label = { Text("Search notifications") }, singleLine = true,
                shape = RoundedCornerShape(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Keep the legacy Android-only route alongside the requested three filters.
                CentreFilter.entries.forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option },
                        label = { Text(option.title, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        modifier = Modifier.testTag("notification-centre-filter-${option.tag}"))
                }
            }
        }

        fun matches(vararg fields: String?) = query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }
        val androidVisible = filter == CentreFilter.ALL || filter == CentreFilter.ANDROID
        val messagesVisible = filter == CentreFilter.ALL || filter == CentreFilter.MESSAGES
        val guardianVisible = filter != CentreFilter.ANDROID
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val currentConnected = current?.connected == true && GuardianNotificationListener.hasAccess(context)
        val cards = buildList {
            if ((androidVisible || filter == CentreFilter.PRIORITY) && currentConnected) current?.android.orEmpty().forEach { item ->
                if (filter == CentreFilter.PRIORITY && item.id !in current?.priorityAndroid.orEmpty()) return@forEach
                val n = item.notice
                if (matches(n.app, n.title, n.body)) add(CentreCardModel("android:${item.id}", n.app,
                    item.postedAt, n.title ?: "Active notification", n.body, message = false))
            }
            if (messagesVisible && currentConnected) current?.previews.orEmpty()
                .filter { it.receipt !in removed && matches("What’s Up", it.source, it.text) }
                .forEach { add(CentreCardModel("message:${it.receipt}", it.source, it.arrivedAt,
                    it.text, null, message = true, read = it.read)) }
        }.sortedByDescending { it.at }
        listOf("Today", "Earlier", "Time unavailable").forEach { day ->
            val notices = cards.filter { centreNoticeDay(it.at, today, zone) == day }
            if (notices.isNotEmpty()) {
                Text(day, style = MaterialTheme.typography.titleLarge)
                // Each card bears its actual source; stable keys prevent wrong expansion on updates.
                // Group sources within each time section, keeping each source newest-first.
                notices.groupBy { it.source }.values.flatten().forEach { item ->
                    key(item.id) {
                        CentreNoticeCard(item, zone, actionLabel = if (item.message && !BuildConfig.NOVAOS_TEST_EDITION)
                            "Open What’s Up" else null, onAction = { openBuiltIn(LauncherBuiltIn.WHATS_UP) })
                    }
                }
            }
        }
        if (androidVisible) CentreSection("Android notifications", Icons.Default.Notifications) {
            when {
                !active -> Text("Notifications are paused while Nova Home is out of focus.")
                BuildConfig.NOVAOS_TEST_EDITION -> Text("Android notification access is available in Production.")
                current == null -> Text("Checking notifications…")
                !current.access || !GuardianNotificationListener.hasAccess(context) -> ControlActionCard(
                    "Allow notification access", Icons.Default.AppSettingsAlt, active,
                    subtitle = "Manage access in Android", onClick = {
                        host.openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    })
                !current.connected -> Text("Waiting for Android notification access.")
                current.android.isEmpty() -> Text("You’re all caught up.")
                cards.none { !it.message } -> Text("No matching notifications.")
                else -> Text("Open the Android shade to manage these notifications.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (messagesVisible) {
            CentreSection("What’s Up", Icons.Default.Sms) {
                if (cards.none { it.message }) Text("No safe previews to show.")
                if (!BuildConfig.NOVAOS_TEST_EDITION) {
                    ControlActionCard("Open What’s Up", Icons.Default.Sms, active) { openBuiltIn(LauncherBuiltIn.WHATS_UP) }
                }
            }
            Text("Dismissed safe previews", style = MaterialTheme.typography.titleLarge)
            val history = if (currentConnected) current?.history.orEmpty().filter {
                it.receipt !in removed && matches("What’s Up", it.source, it.text)
            } else emptyList()
            if (history.isEmpty()) Text("No available dismissed previews.", style = MaterialTheme.typography.bodySmall)
            history.forEach { preview ->
                key(preview.receipt) {
                    CentreNoticeCard(CentreCardModel("history:${preview.receipt}", preview.source, preview.arrivedAt,
                        "What’s Up history", preview.text, message = true, read = preview.read), zone)
                    TextButton(
                        onClick = {
                            if (active && host.foregroundAllowed() && intelligencePrivateAllowed(context) &&
                                GuardianNotificationListener.hasAccess(context)) {
                                GuardianSafeNotifications.forgetCentrePreview(context, preview.receipt)
                                removed = removed + preview.receipt
                            }
                        },
                        modifier = Modifier.testTag("notification-centre-remove-preview"),
                    ) { Text("Remove from history") }
                }
            }
            val readReceipts = history.filter { it.read }.mapTo(mutableSetOf()) { it.receipt }
            Surface(onClick = { clearing = readReceipts },
                enabled = active && currentConnected && readReceipts.isNotEmpty() && clearing == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("notification-centre-clear-read"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DeleteSweep, null, Modifier.size(20.dp))
                    Text("Clear read", Modifier.padding(start = 8.dp))
                }
            }
            Text("Clears visible dismissed previews read in What’s Up, not messages or active Android notifications.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (filter == CentreFilter.PRIORITY && cards.isEmpty() && currentConnected) {
            Text("No high-priority Android notifications available.", style = MaterialTheme.typography.bodySmall)
        }
        if (guardianVisible) CentreSection(
            if (filter == CentreFilter.PRIORITY) "Priority protection" else "Guardian protection", Icons.Default.Security) {
            val summary = current?.guardian
            if (summary == null) Text("Guardian summary is unavailable.")
            else if (filter == CentreFilter.PRIORITY) {
                Text("${summary.importantToday} important alerts today")
                Text("${summary.held} held for protected review", style = MaterialTheme.typography.bodySmall)
                Text("Priority includes high-importance Android notifications and Guardian protection activity. Protected message content is not displayed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else ControlNoticeCards(summary)
            if (!BuildConfig.NOVAOS_TEST_EDITION) {
                ControlActionCard("Safe Notifications history", Icons.Default.Security, active) {
                    openBuiltIn(LauncherBuiltIn.SAFE_NOTIFICATIONS)
                }
            }
        }
    }
}
