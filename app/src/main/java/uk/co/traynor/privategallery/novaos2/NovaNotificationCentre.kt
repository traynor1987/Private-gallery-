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
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.AppSettingsAlt
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import java.time.LocalDate
import java.time.ZoneId

internal data class CentreAndroidNotice(val app: String, val title: String?, val body: String?)

private data class NotificationCentreState(
    val access: Boolean,
    val connected: Boolean,
    val android: List<CentreAndroidNotice>,
    val previews: List<String>,
    val history: List<CentreWhatsUpPreview>,
    val guardian: IntelligenceGuardian?,
)

private enum class CentreFilter(val title: String, val tag: String) {
    ALL("All", "all"), MESSAGES("Messages", "messages"), ANDROID("Android", "android")
}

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

@Composable
private fun CentreNoticeText(title: String, detail: String?) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
            }
        }.getOrNull()
    }.take(32).toList()
    val previews = if (active == null) emptyList() else runCatching {
        GuardianSafeNotifications.centreWhatsUpPreviews(context)
    }.getOrDefault(emptyList())
    val history = if (active == null) emptyList() else runCatching {
        GuardianSafeNotifications.centreWhatsUpPreviewFeed(context, dismissed = true)
    }.getOrDefault(emptyList())
    val guardian = if (!refreshGuardian) previous else runCatching {
        val zone = ZoneId.systemDefault()
        intelligenceGuardian(context, LocalDate.now(zone), zone)
    }.getOrNull()
    return NotificationCentreState(access, active != null, android, previews, history, guardian)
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CentreFilter.entries.forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option },
                        label = { Text(option.title) },
                        modifier = Modifier.testTag("notification-centre-filter-${option.tag}"))
                }
            }
        }

        fun matches(vararg fields: String?) = query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }
        val android: @Composable () -> Unit = {
            CentreSection("Android notifications", Icons.Default.Notifications) {
                when {
                    !active -> Text("Notifications are paused while Nova Home is out of focus.")
                    BuildConfig.NOVAOS_TEST_EDITION -> Text("Android notification access is available in Production.")
                    current == null -> Text("Checking notifications…")
                    !current.access -> ControlActionCard("Allow notification access", Icons.Default.AppSettingsAlt, active,
                        subtitle = "Manage access in Android", onClick = {
                            host.openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        })
                    !current.connected -> Text("Waiting for Android notification access.")
                    current.android.isEmpty() -> Text("You’re all caught up.")
                    else -> {
                        val filtered = current.android.filter { matches(it.app, it.title, it.body) }
                        if (filtered.isEmpty()) Text("No matching notifications.")
                        filtered.groupBy(CentreAndroidNotice::app).entries.forEachIndexed { groupIndex, (app, notices) ->
                            if (groupIndex > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(app, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            notices.forEachIndexed { index, notice ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                CentreNoticeText(notice.title ?: "Active notification", notice.body)
                            }
                        }
                    }
                }
            }
        }
        val protection: @Composable () -> Unit = {
            CentreSection("What’s Up", Icons.Default.Sms) {
                val previews = current?.previews.orEmpty().filter { matches("What’s Up", it) }
                if (previews.isEmpty()) Text("No safe previews to show.")
                previews.forEachIndexed { index, preview ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CentreNoticeText("Safe preview", preview)
                }
                if (!BuildConfig.NOVAOS_TEST_EDITION) {
                    ControlActionCard("Open What’s Up", Icons.Default.Sms, active) { openBuiltIn(LauncherBuiltIn.WHATS_UP) }
                }
            }
            CentreSection("Dismissed safe previews", Icons.Default.Sms) {
                val history = current?.history.orEmpty().filter {
                    it.receipt !in removed && matches("What’s Up", it.text)
                }
                if (history.isEmpty()) Text("No available dismissed previews.")
                history.forEachIndexed { index, preview ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CentreNoticeText("What’s Up history", preview.text)
                    TextButton(
                        onClick = {
                            if (active && host.foregroundAllowed() && intelligencePrivateAllowed(context)) {
                                GuardianSafeNotifications.forgetCentrePreview(context, preview.receipt)
                                removed = removed + preview.receipt
                            }
                        },
                        modifier = Modifier.testTag("notification-centre-remove-preview"),
                    ) { Text("Remove from history") }
                }
            }
            CentreSection("Guardian protection", Icons.Default.Security) {
                current?.guardian?.let { ControlNoticeCards(it) } ?: Text("Guardian summary is unavailable.")
                if (!BuildConfig.NOVAOS_TEST_EDITION) {
                    ControlActionCard("Safe Notifications history", Icons.Default.Security, active) {
                        openBuiltIn(LauncherBuiltIn.SAFE_NOTIFICATIONS)
                    }
                }
            }
        }
        when {
            active && filter == CentreFilter.MESSAGES -> protection()
            active && filter == CentreFilter.ANDROID -> android()
            host.wide -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { android() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { protection() }
            }
            else -> {
                android()
                protection()
            }
        }
    }
}

