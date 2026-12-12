package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAlertRouting
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.GuardianTrustedContactKey
import uk.co.traynor.privategallery.core.guardian.mayShowWhatsUpBody
import uk.co.traynor.privategallery.core.guardian.mayOpenInWhatsUpThread
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

internal const val WHATS_UP_DISPLAY = "whats_up_display"
internal enum class WhatsUpOpening(val label: String) {
    CONVERSATIONS("Conversations"), OVERVIEW("Overview"), LAST("Remember last opened tab"),
}

private const val PAGE_SIZE = 32
private const val MAIN_ACCOUNT = "MAIN_WHATSAPP"
private const val DUAL_ACCOUNT = "DUAL_MESSENGER"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatsUpScreen(
    entries: List<WhatsUpConversationEntry>,
    thread: WhatsUpConversationEntry?,
    bodies: Map<String, String>,
    revealed: Pair<String, String>?,
    failure: String?,
    showSenders: Boolean,
    trusted: Set<GuardianTrustedContactKey>,
    concealed: Boolean,
    opened: Set<String>,
    routing: GuardianAlertRouting,
    onSelect: (WhatsUpConversationEntry) -> Unit,
    onBack: () -> Unit,
    onVisible: (Set<String>) -> Unit,
    onView: (GuardianInboxRow) -> Unit,
    onTrust: (WhatsUpConversationEntry, Boolean) -> Unit,
    onConcealThread: (WhatsUpConversationEntry, Boolean) -> Unit,
    onRouting: (GuardianAlertRouting) -> Unit,
    onForgetTrust: (GuardianTrustedContactKey) -> Unit,
    onConceal: () -> Unit,
) {
    val stream = rememberLazyListState()
    val history = remember(thread?.key) { LazyListState() }
    var limit by remember(thread?.key) { mutableIntStateOf(PAGE_SIZE) }
    var expanded by remember(thread?.key) { mutableStateOf<String?>(null) }
    val accounts = listOf(MAIN_ACCOUNT, DUAL_ACCOUNT) + listOfNotNull("other".takeIf {
        entries.any { entry -> entry.accountBucket() == "other" }
    })
    var requestedAccount by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val display = remember(context) { context.getSharedPreferences(WHATS_UP_DISPLAY, android.content.Context.MODE_PRIVATE) }
    var opening by remember(display) {
        mutableStateOf(WhatsUpOpening.entries.firstOrNull { it.name == display.getString("opening", null) }
            ?: WhatsUpOpening.CONVERSATIONS)
    }
    var selectedOverview by remember(display) {
        mutableStateOf(when (opening) {
            WhatsUpOpening.CONVERSATIONS -> false
            WhatsUpOpening.OVERVIEW -> true
            WhatsUpOpening.LAST -> display.getBoolean("last_overview", false)
        })
    }
    val showOverview = selectedOverview && thread == null
    var showSettings by remember { mutableStateOf(false) }
    LaunchedEffect(thread?.key) {
        if (thread != null) {
            requestedAccount = thread.accountBucket()
        }
    }
    val selectedAccount = thread?.accountBucket() ?: requestedAccount?.takeIf { it in accounts }
        ?: entries.firstOrNull { it.accountBucket() == MAIN_ACCOUNT }?.accountBucket()
        ?: entries.firstOrNull()?.accountBucket() ?: MAIN_ACCOUNT
    BackHandler(showSettings || thread != null) { if (showSettings) showSettings = false else onBack() }
    if (showSettings) {
        val matched = entries.filter { it.accountBucket() == selectedAccount && it.trustKeys.any(trusted::contains) }
        val unavailable = trusted.filter { it.account == selectedAccount } - matched.flatMap { it.trustKeys }.toSet()
        WhatsUpSettings(matched, unavailable, accounts, selectedAccount, routing, failure = failure,
            opening = opening, onOpening = {
                opening = it
                display.edit().putString("opening", it.name).putBoolean("last_overview", selectedOverview).apply()
            },
            onAccount = { requestedAccount = it }, onRouting = onRouting, onUntrust = { onTrust(it, false) },
            onForgetTrust = onForgetTrust, onBack = { showSettings = false })
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("whats-up-screen")) {
        val availableWidth = maxWidth
        val split = availableWidth >= 600.dp && !showOverview
        Row(Modifier.fillMaxSize()) {
            if (split || thread == null) {
                val panel = if (split) Modifier.width((availableWidth * .38f).coerceIn(228.dp, 340.dp))
                    else Modifier.weight(1f)
                WhatsUpList(
                    entries.filter { it.accountBucket() == selectedAccount },
                    accounts, selectedAccount, thread?.key, stream, failure.takeIf { thread == null },
                    onAccount = { account ->
                        requestedAccount = account
                        if (thread != null) onBack()
                    },
                    onSelect = { entry ->
                        requestedAccount = entry.accountBucket()
                        onSelect(entry)
                    },
                    trusted = trusted, showOverview = showOverview,
                    onOverview = { overview ->
                        selectedOverview = overview
                        display.edit().putBoolean("last_overview", overview).apply()
                        if (overview && thread != null) onBack()
                    },
                    onSettings = {
                        if (thread != null) onBack()
                        showSettings = true
                    },
                    modifier = panel,
                )
            }
            if (split) VerticalDivider()
            if (thread != null) {
                val onViewport by rememberUpdatedState(onVisible)
                val descending = remember(thread.messages) { thread.messages.asReversed() }
                val visible = descending.take(limit)
                val descendingKeys = remember(visible) { visible.associateBy { "message-${it.id}" } }
                val olderWindow = visible.takeLast(4).mapTo(hashSetOf()) { it.id }
                LaunchedEffect(history, thread.key, descendingKeys, descending.size) {
                    snapshotFlow {
                        val items = history.layoutInfo.visibleItemsInfo
                        val ids = items.mapNotNull { descendingKeys[it.key as? String]?.id }.toSet()
                        val oldest = items.filter { (it.key as? String) in descendingKeys }.maxByOrNull { it.index }
                            ?.let { descendingKeys[it.key as? String]?.id }
                        ids to (oldest != null && oldest in olderWindow)
                    }.collectLatest { (ids, needsOlder) ->
                        if (ids.isNotEmpty()) onViewport(ids)
                        if (needsOlder && limit < descending.size) limit += PAGE_SIZE
                    }
                }
                WhatsUpThread(
                    thread, visible, descending, history, bodies, revealed, expanded, failure, split, showSenders,
                    trusted = thread.trustKeys.any { it in trusted }, concealed = concealed, opened = opened,
                    onBack = onBack, onExpand = { expanded = if (expanded == it) null else it },
                    onView = { row -> expanded = null; onView(row) },
                    onTrust = { onTrust(thread, it) }, onConcealThread = { onConcealThread(thread, it) },
                    onConceal = onConceal, modifier = Modifier.weight(1f),
                )
            } else if (split) {
                Box(Modifier.weight(1f).fillMaxHeight().background(whatsUpThreadColor()),
                    contentAlignment = Alignment.Center) {
                    Text("Select a conversation", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsUpList(
    entries: List<WhatsUpConversationEntry>,
    accounts: List<String>,
    selectedAccount: String,
    selectedThread: WhatsUpConversationKey?,
    state: LazyListState,
    failure: String?,
    onAccount: (String) -> Unit,
    onSelect: (WhatsUpConversationEntry) -> Unit,
    trusted: Set<GuardianTrustedContactKey>,
    showOverview: Boolean,
    onOverview: (Boolean) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxHeight()) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What’s Up", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium)
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "What’s Up settings") }
            }
            Text(if (showOverview) "Your captured activity" else "Incoming messages captured on this device",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !showOverview, onClick = { onOverview(false) }, label = { Text("Conversations") })
                FilterChip(selected = showOverview, onClick = { onOverview(true) }, label = { Text("Overview") })
            }
            WhatsUpAccountChips(accounts, selectedAccount, onAccount)
        }
        failure?.let { WhatsUpError(it) }
        if (showOverview) {
            WhatsUpOverview(entries, trusted, onSelect, onSettings)
            return@Column
        }
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().testTag("whats-up-conversations"),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            items(entries, key = { it.stableId }) { entry ->
                val colors = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth()
                    .background(if (selectedThread == entry.key) colors.secondaryContainer else colors.surface)
                    .clickable { onSelect(entry) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WhatsUpAvatar(entry)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.preview ?: "Hidden message",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (entry.trustKeys.any { it in trusted }) Text("Trusted contact", style = MaterialTheme.typography.labelSmall)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (dateOf(entry.messageAt) == LocalDate.now()) timeOf(entry.messageAt)
                            else dateLabel(dateOf(entry.messageAt)), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall)
                        if (entry.unreadCount > 0) {
                            Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                                Text("${entry.unreadCount} new", Modifier.defaultMinSize(minWidth = 18.dp)
                                    .padding(horizontal = 5.dp, vertical = 2.dp).testTag("whats-up-unread-count"),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text("${entry.count} total", Modifier.testTag("whats-up-total-count"),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = colors.outlineVariant)
            }
            if (entries.isEmpty()) item {
                Text("No captured conversations", Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsUpAccountChips(accounts: List<String>, selected: String, onAccount: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        accounts.forEach { account ->
            FilterChip(selected = account == selected, onClick = { onAccount(account) },
                label = { Text(accountLabel(account, short = true)) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsUpSettings(
    trustedEntries: List<WhatsUpConversationEntry>, unavailable: List<GuardianTrustedContactKey>, accounts: List<String>,
    selected: String, routing: GuardianAlertRouting,
    opening: WhatsUpOpening, onOpening: (WhatsUpOpening) -> Unit,
    failure: String?, onAccount: (String) -> Unit, onRouting: (GuardianAlertRouting) -> Unit,
    onUntrust: (WhatsUpConversationEntry) -> Unit, onForgetTrust: (GuardianTrustedContactKey) -> Unit, onBack: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().testTag("whats-up-settings"), contentPadding = PaddingValues(horizontal = 16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back from What’s Up settings") }
                Text("What’s Up settings", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            Text("Open What’s Up on", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhatsUpOpening.entries.forEach { option ->
                    FilterChip(selected = option == opening, onClick = { onOpening(option) },
                        label = { Text(option.label) })
                }
            }
            Text("Notification routing", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuardianAlertRouting.entries.forEach { option ->
                    FilterChip(selected = option == routing, onClick = { onRouting(option) }, label = { Text(option.label) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Trusted contacts", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            WhatsUpAccountChips(accounts, selected, onAccount)
            failure?.let { WhatsUpError(it) }
        }
        items(trustedEntries, key = { it.stableId }) { entry ->
            ListItem(headlineContent = { Text(entry.title) }, leadingContent = { WhatsUpAvatar(entry) },
                trailingContent = { TextButton(onClick = { onUntrust(entry) }) { Text("Remove trust") } })
        }
        items(unavailable) { contact ->
            ListItem(headlineContent = { Text("Unavailable conversation") },
                trailingContent = { TextButton(onClick = { onForgetTrust(contact) }) { Text("Remove trust") } })
        }
        if (trustedEntries.isEmpty() && unavailable.isEmpty()) item { Text("No trusted contacts for this account") }
    }
}

@Composable
private fun WhatsUpOverview(
    entries: List<WhatsUpConversationEntry>, trusted: Set<GuardianTrustedContactKey>, onSelect: (WhatsUpConversationEntry) -> Unit,
    onManage: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val trustedEntries = entries.filter { entry -> entry.trustKeys.any { it in trusted } }
    val recent = entries.asSequence().filter { entry -> entry.trustKeys.none(trusted::contains) }.take(5).toList()
    val protected = entries.firstNotNullOfOrNull { entry ->
        val count = entry.messages.count { it.section == GuardianInboxSection.COOLING || it.whatsUpHeld }
        count.takeIf { it > 0 }?.let { entry to it }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("whats-up-overview"),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WhatsUpOverviewCount("New", entries.sumOf { it.unreadCount }, Modifier.weight(1f),
                    colors.primaryContainer, colors.onPrimaryContainer)
                WhatsUpOverviewCount("Total", entries.sumOf { it.count }, Modifier.weight(1f),
                    colors.surfaceContainerHigh, colors.onSurface)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(18.dp), tint = colors.primary)
                Text("Trusted contacts", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onManage) { Text("Manage") }
            }
        }
        items(trustedEntries, key = { it.stableId }) { entry ->
            WhatsUpOverviewConversation(entry, "Trusted contact") { onSelect(entry) }
        }
        if (trustedEntries.isEmpty()) item {
            Text("Open a verified one-to-one conversation to add a trusted contact.",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        protected?.let { (entry, count) ->
            item {
                Surface(onClick = { onSelect(entry) }, modifier = Modifier.fillMaxWidth().testTag("whats-up-overview-protected"),
                    shape = RoundedCornerShape(16.dp), color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Protected messages", style = MaterialTheme.typography.titleSmall)
                            Text("${entry.title} · $count hidden", style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("Open conversation", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (recent.isNotEmpty()) item {
            Text("Recent conversations", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        items(recent, key = { it.stableId }) { entry ->
            WhatsUpOverviewConversation(entry, if (entry.key.group == true) "Group" else null) { onSelect(entry) }
        }
    }
}

@Composable
private fun WhatsUpOverviewConversation(entry: WhatsUpConversationEntry, category: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val time = if (dateOf(entry.messageAt) == LocalDate.now()) timeOf(entry.messageAt) else dateLabel(dateOf(entry.messageAt))
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhatsUpAvatar(entry)
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(category, time).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Surface(shape = CircleShape, color = if (entry.unreadCount > 0) colors.primaryContainer else colors.surfaceContainerHighest,
                    contentColor = if (entry.unreadCount > 0) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                    Text("${entry.unreadCount} new · ${entry.count} total", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Text(entry.preview?.let { "Latest · $it" } ?: entry.status, style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WhatsUpOverviewCount(
    label: String, count: Int, modifier: Modifier,
    containerColor: Color, contentColor: Color,
) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = containerColor, contentColor = contentColor) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(count.toString(), Modifier.testTag("whats-up-overview-${label.lowercase()}"),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun WhatsUpThread(
    thread: WhatsUpConversationEntry,
    visible: List<GuardianInboxRow>,
    descending: List<GuardianInboxRow>,
    history: LazyListState,
    bodies: Map<String, String>,
    revealed: Pair<String, String>?,
    expanded: String?,
    failure: String?,
    split: Boolean,
    showSenders: Boolean,
    trusted: Boolean,
    concealed: Boolean,
    opened: Set<String>,
    onBack: () -> Unit,
    onExpand: (String) -> Unit,
    onView: (GuardianInboxRow) -> Unit,
    onTrust: (Boolean) -> Unit,
    onConcealThread: (Boolean) -> Unit,
    onConceal: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxHeight().testTag("whats-up-thread")) {
        Row(Modifier.fillMaxWidth().padding(start = if (split) 14.dp else 4.dp, end = 12.dp, top = 6.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!split) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to conversations")
            }
            WhatsUpAvatar(thread)
            Column(Modifier.weight(1f)) {
                Text(thread.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(accountLabel(thread.accountBucket()), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (thread.trustKeys.isNotEmpty()) {
                FilterChip(selected = trusted, onClick = { onTrust(!trusted) },
                    label = { Text(if (trusted) "Trusted contact" else "Trust contact") })
            }
            val eligible = thread.messages.filter { it.mayOpenInWhatsUpThread() }
            val canShowMore = eligible.any { row ->
                row.id != revealed?.first && (concealed || (!row.mayShowWhatsUpBody() && row.id !in opened))
            }
            val showing = revealed != null || (!concealed && eligible.any { it.id in bodies })
            val conceal = showing && !canShowMore
            TextButton(onClick = { onConcealThread(conceal) }, enabled = showing || canShowMore) {
                Text(if (conceal) "Conceal all" else "Reveal all")
            }
        }
        val guarded = thread.messages.filter { !it.mayOpenInWhatsUpThread() && it.id != revealed?.first }
        if (guarded.isNotEmpty()) {
            val reasons = buildList {
                if (guarded.any { it.section == GuardianInboxSection.COOLING }) add("cooldown active")
                if (guarded.any { it.section != GuardianInboxSection.COOLING }) add("individual Guardian review needed")
            }
            Text("Some messages stay hidden · " + reasons.joinToString(" · "), Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        failure?.let { WhatsUpError(it) }
        Box(Modifier.fillMaxWidth().weight(1f).background(whatsUpThreadColor())) {
            val scope = rememberCoroutineScope()
            LazyColumn(state = history, reverseLayout = true,
                modifier = Modifier.fillMaxSize().testTag("guardian-conversation-history"),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)) {
                visible.forEachIndexed { index, row ->
                    item(key = "message-${row.id}") {
                        val explicit = revealed?.takeIf { it.first == row.id }?.second
                        MessageBubble(row, bodies[row.id], explicit, expanded == row.id,
                            !concealed && (row.mayShowWhatsUpBody() || (row.id in opened && row.mayOpenInWhatsUpThread())),
                            sender = row.senderName.takeIf { showSenders && thread.key.group == true },
                            onExpand = { onExpand(row.id) }, onView = { onView(row) }, onConceal = onConceal)
                    }
                    val date = dateOf(row.time)
                    if (descending.getOrNull(index + 1)?.let { dateOf(it.time) } != date) {
                        item(key = "date-$date") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Surface(shape = CircleShape, color = colors.surfaceContainerHigh,
                                    contentColor = colors.onSurfaceVariant) {
                                    Text(dateLabel(date), Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
            if (history.firstVisibleItemIndex > 1) {
                FilledTonalButton(onClick = { scope.launch { history.scrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).testTag("whats-up-jump-latest")) {
                    Text("Jump to latest")
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    row: GuardianInboxRow,
    safe: String?,
    explicit: String?,
    expanded: Boolean,
    showSafe: Boolean,
    sender: String?,
    onExpand: () -> Unit,
    onView: () -> Unit,
    onConceal: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cooling = row.section == GuardianInboxSection.COOLING
    val revealed = explicit.takeUnless { cooling }
    val canShowSafe = showSafe
    val body = revealed ?: safe.takeIf { canShowSafe }
    val loading = body == null && canShowSafe
    val hidden = body == null && !loading
    val name = if (hidden) "Hidden message" else "Viewed on this device"
    Surface(
        modifier = Modifier.widthIn(max = 440.dp).then(if (hidden) Modifier.clickable(onClick = onExpand) else Modifier)
            .testTag(when { hidden -> "whats-up-hidden-${row.id}"; revealed != null -> "whats-up-revealed-bubble"; else -> "whats-up-message-${row.id}" }),
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (revealed != null) colors.primary else colors.outlineVariant),
        color = if (hidden) colors.secondaryContainer else colors.surfaceContainerLowest,
        contentColor = if (hidden) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(Modifier.widthIn(min = if (hidden) 172.dp else 105.dp).padding(horizontal = 11.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (sender != null) Text(sender, color = colors.primary, style = MaterialTheme.typography.labelMedium)
            if (hidden || revealed != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(15.dp), tint = colors.primary)
                    Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            if (loading) Text("Loading message…", style = MaterialTheme.typography.bodyMedium)
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (hidden && expanded) {
                val warning = when {
                    cooling -> row.availableAfter?.let { "Cooling down until ${timeOf(it)}." }
                        ?: "This message is cooling down."
                    row.assessment == GuardianAssessment.UPSETTING -> "Guardian flagged potentially upsetting content."
                    row.assessment == GuardianAssessment.UNCERTAIN -> "Guardian is unsure how this message may affect you."
                    row.assessment == null -> "Guardian will check this message before opening it."
                    else -> "View this message only."
                }
                Text(warning, color = colors.onSecondaryContainer, style = MaterialTheme.typography.bodySmall)
                if (!cooling && !row.patterns.isNullOrEmpty()) {
                    Text(row.patterns.joinToString { it.label }, style = MaterialTheme.typography.labelSmall)
                }
                if (!cooling) Button(onClick = onView, modifier = Modifier.testTag("whats-up-view-${row.id}")) {
                    Text("View")
                }
            }
            if (revealed != null) {
                TextButton(onClick = onConceal, contentPadding = PaddingValues(horizontal = 3.dp)) { Text("Conceal") }
            }
            Text(timeOf(row.time), Modifier.align(Alignment.End), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun WhatsUpAvatar(entry: WhatsUpConversationEntry) {
    val context = LocalContext.current
    val picture by key(entry.key, entry.avatarPhone) {
        produceState<android.graphics.Bitmap?>(null) {
            value = withContext(Dispatchers.IO) { whatsUpContactPicture(context, entry) }
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.size(40.dp), shape = CircleShape, color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            val bitmap = picture
            if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop)
            else Text(entry.avatarInitials ?: "?", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WhatsUpError(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 7.dp), color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun whatsUpThreadColor() = MaterialTheme.colorScheme.let { lerp(it.surfaceContainer, it.secondaryContainer, .22f) }

private fun WhatsUpConversationEntry.accountBucket() = captureAccount ?: "other"

private fun accountLabel(account: String, short: Boolean = false) = when (account) {
    MAIN_ACCOUNT -> if (short) "Main" else "Main WhatsApp"
    DUAL_ACCOUNT -> "Dual Messenger"
    else -> if (short) "Other" else "Captured on this device"
}

private fun dateOf(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
private fun timeOf(time: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))
private fun dateLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM)
            .format(Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant()))
    }
}
