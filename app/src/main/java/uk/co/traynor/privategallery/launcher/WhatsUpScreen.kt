package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import uk.co.traynor.privategallery.ui.NovaCompactStatus
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsAppBrand
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpIndexRow
import uk.co.traynor.privategallery.ui.NovaSegment
import uk.co.traynor.privategallery.ui.NovaSegments
import uk.co.traynor.privategallery.ui.novaPanel
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.core.guardian.companionReminderEligible
import uk.co.traynor.privategallery.core.guardian.GuardianTagEvidencePolicy
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER_ACCOUNT
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianActionPolicy
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianPolicy
import uk.co.traynor.privategallery.core.guardian.adaptiveGuardianMainProfile
import uk.co.traynor.privategallery.core.guardian.adaptiveRecommendation
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_PHONE_MESSAGES_ACCOUNT
import uk.co.traynor.privategallery.core.guardian.guardianCaptureSourceLabel
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAlertRouting
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.LocalHistoryReviewBatch
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationSource
import uk.co.traynor.privategallery.core.guardian.GuardianTrustedContactKey
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory
import uk.co.traynor.privategallery.core.guardian.eligibleMessageAdvisoryDisplay
import uk.co.traynor.privategallery.core.guardian.mayShowWhatsUpBody
import uk.co.traynor.privategallery.core.guardian.mayOpenInWhatsUpThread
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange
import uk.co.traynor.privategallery.intelligence.IntelligenceRequest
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
private const val ALL_MESSAGES = "all_messages"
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
    onComposeSms: () -> Unit,
    onBack: () -> Unit,
    onVisible: (Set<String>) -> Unit,
    onView: (GuardianInboxRow) -> Unit,
    onTrust: (WhatsUpConversationEntry, Boolean) -> Unit,
    onConcealThread: (WhatsUpConversationEntry, Boolean) -> Unit,
    onReassess: (WhatsUpConversationEntry) -> Unit,
    onRouting: (GuardianAlertRouting) -> Unit,
    canChangeAlerts: () -> Boolean,
    onForgetTrust: (GuardianTrustedContactKey) -> Unit,
    onConceal: () -> Unit,
    prepareNovaExcerpts: suspend (Set<String>) -> Map<String, String>,
    sendToNova: suspend (IntelligenceRequest, NovaConsent) -> IntelligenceExchange,
    onAdaptiveAction: (suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action, () -> Boolean) -> String?)? = null,
    onAdaptiveDismissal: (suspend (AdaptiveGuardianPolicy.Recommendation, Boolean, () -> Boolean) -> Boolean)? = null,
    onInsightFeedback: (suspend (GuardianInboxRow, uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback, () -> Boolean) -> Boolean)? = null,
    canReviewReminderSuggestion: ((GuardianInboxRow, String) -> Boolean)? = null,
    prepareReminderSuggestion: (suspend (GuardianInboxRow, String) -> CompanionMessageReminderPolicy.Suggestion?)? = null,
    openReminderSuggestion: (suspend (GuardianInboxRow, String, String) -> Boolean)? = null,
    automaticReminderAllowed: () -> Boolean = { false },
    automaticSourceReady: (String) -> Boolean = { false },
    prepareAutomaticReminder: (suspend (GuardianInboxRow, String, () -> Boolean) -> CompanionMessageReminderPolicy.Suggestion?)? = null,
    recheckAutomaticReminder: (suspend (GuardianInboxRow, String, () -> Boolean) -> Boolean)? = null,
    openAutomaticReminder: (suspend (GuardianInboxRow, String, String, () -> Boolean) -> Boolean)? = null,
    historyReviewEntries: List<WhatsUpConversationEntry> = emptyList(),
    reviewHistoryBatch: (suspend (Set<String>, Boolean, () -> Boolean) -> LocalHistoryReviewBatch?)? = null,
    nativeMessagingOptions: (@Composable () -> Unit)? = null,
    loadMessageAdvisories: (suspend (Set<String>, () -> Boolean) -> Map<String, ScopedMessageAdvisory>)? = null,
    remoteMessageReview: RemoteMessageReviewActions? = null,
    loadConversationEvidence: (suspend (Set<String>, () -> Boolean) -> Map<String, ConversationMessageEvidence>?)? = null,
    onShowSendersChanged: ((Boolean) -> Unit)? = null,
    onLockReader: (() -> Unit)? = null,
    scheduleMessageReminder: (suspend (GuardianInboxRow, String, String, CompanionReminderDraft, Boolean, () -> Boolean) -> Boolean)? = null,
    listLoading: Boolean = false,
    restoreHistoryDestination: MessageIntelligenceDestination? = null,
    onHistoryDestinationChanged: (MessageIntelligenceDestination?) -> Unit = {},
) {
    val stream = rememberLazyListState()
    val history = remember(thread?.key) { LazyListState() }
    val nova = remember(thread?.key) { WhatsUpNovaState().apply { enabled = true } }
    val novaHistory = remember(thread?.key) { LazyListState() }
    val threadHistory = if (nova.enabled) novaHistory else history
    var limit by remember(thread?.key) { mutableIntStateOf(PAGE_SIZE) }
    var expanded by remember(thread?.key) { mutableStateOf<String?>(null) }
    val accounts = listOf(ALL_MESSAGES, MAIN_ACCOUNT, DUAL_ACCOUNT, GUARDIAN_MESSENGER_ACCOUNT,
        GUARDIAN_PHONE_MESSAGES_ACCOUNT) + listOfNotNull("other".takeIf {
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
    var settingsInitialPage by remember { mutableStateOf<WhatsUpSettingsPage?>(null) }
    // Only the nonsensitive destination can be restored after authentication.
    // Exact conversation selection and consent always start afresh.
    var showHistoryReview by remember { mutableStateOf(restoreHistoryDestination != null) }
    var historyDestination by remember { mutableStateOf(restoreHistoryDestination ?: MessageIntelligenceDestination.DASHBOARD) }
    var historyConversation by remember { mutableStateOf<String?>(null) }
    fun closeHistoryReview() {
        showHistoryReview = false
        historyConversation = null
        onHistoryDestinationChanged(null)
    }
    LaunchedEffect(thread?.key) {
        if (thread != null && requestedAccount != ALL_MESSAGES) requestedAccount = thread.accountBucket()
    }
    val selectedAccount = requestedAccount?.takeIf { it in accounts }
        ?: thread?.accountBucket()
        ?: entries.firstOrNull { it.accountBucket() == MAIN_ACCOUNT }?.accountBucket()
        ?: entries.firstOrNull()?.accountBucket() ?: MAIN_ACCOUNT
    val accountEntries = entries.filter { selectedAccount == ALL_MESSAGES || it.accountBucket() == selectedAccount }
    // Counts use the authenticated, deduplicated conversation snapshot, not the selected filter.
    // They represent Nova's locally captured unread messages, not remote service receipts.
    val unreadByAccount = remember(entries) { whatsUpUnreadByAccount(entries) }
    // Authenticated composition only: keep list navigation while opening a thread on cover,
    // but discard it when switching provider, overview mode, or leaving the authenticated reader.
    val listNavigation = remember(selectedAccount, selectedOverview) { WhatsUpListNavigation() }
    BackHandler(showHistoryReview || showSettings || thread != null) {
        if (showHistoryReview) closeHistoryReview()
        else if (showSettings) showSettings = false else onBack()
    }
    if (showHistoryReview && reviewHistoryBatch != null) {
        WhatsUpHistoryReviewWizard(historyReviewEntries, canChangeAlerts, reviewHistoryBatch,
            onBack = ::closeHistoryReview, remote = remoteMessageReview,
            initialDestination = historyDestination, exactConversation = historyConversation)
        return
    }
    if (showSettings) {
        val matched = accountEntries.filter { it.trustKeys.any(trusted::contains) }
        val unavailable = trusted.filter { selectedAccount == ALL_MESSAGES || it.account == selectedAccount } -
            matched.flatMap { it.trustKeys }.toSet()
        WhatsUpSettings(matched, unavailable, accounts, selectedAccount, routing, failure = failure,
            opening = opening, onOpening = {
                opening = it
                display.edit().putString("opening", it.name).putBoolean("last_overview", selectedOverview).apply()
            },
            onAccount = { requestedAccount = it }, onRouting = onRouting, onUntrust = { onTrust(it, false) },
            onForgetTrust = onForgetTrust, canChangeAlerts = canChangeAlerts, onBack = { showSettings = false },
            onHistoryReview = if (reviewHistoryBatch != null) ({ destination ->
                historyDestination = destination
                historyConversation = null
                showHistoryReview = true
                onHistoryDestinationChanged(destination)
            }) else null,
            initialPage = settingsInitialPage,
            retainedCount = historyReviewEntries.sumOf { it.count },
            serviceCounts = historyReviewEntries.groupingBy { it.accountBucket() }.fold(0) { count, entry -> count + entry.count },
            showSenders = showSenders, onShowSendersChanged = onShowSendersChanged, onLockReader = onLockReader,
            nativeMessagingOptions = nativeMessagingOptions,
            onViewService = { serviceAccount ->
                requestedAccount = serviceAccount
                selectedOverview = false
                display.edit().putBoolean("last_overview", false).apply()
                showSettings = false
            })
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("whats-up-screen")) {
        val availableWidth = maxWidth
        val split = availableWidth >= 600.dp && !showOverview
        Row(Modifier.fillMaxSize()) {
            if (split || thread == null) {
                val panel = if (split) Modifier.width((availableWidth * .42f).coerceIn(282.dp, 376.dp))
                    else Modifier.weight(1f)
                WhatsUpList(
                    accountEntries,
                    accounts, unreadByAccount, selectedAccount, thread?.key, stream, listNavigation, failure.takeIf { thread == null },
                    onAccount = { account ->
                        requestedAccount = account
                        if (thread != null) onBack()
                    },
                    onSelect = { entry ->
                        if (requestedAccount != ALL_MESSAGES) requestedAccount = entry.accountBucket()
                        onSelect(entry)
                    },
                    trusted = trusted, showOverview = showOverview,
                    onComposeSms = onComposeSms,
                    onOverview = { overview ->
                        selectedOverview = overview
                        display.edit().putBoolean("last_overview", overview).apply()
                        if (overview && thread != null) onBack()
                    },
                    onSettings = {
                        if (thread != null) onBack()
                        settingsInitialPage = null
                        showSettings = true
                    },
                    onManageTrusted = {
                        if (thread != null) onBack()
                        settingsInitialPage = WhatsUpSettingsPage.TRUSTED
                        showSettings = true
                    },
                    modifier = panel,
                    loading = listLoading,
                )
            }
            if (split) VerticalDivider()
            if (thread != null) {
                val onViewport by rememberUpdatedState(onVisible)
                val descending = remember(thread.messages) { thread.messages.asReversed() }
                val visible = descending.take(limit)
                val descendingKeys = remember(visible) { visible.associateBy { "message-${it.id}" } }
                val olderWindow = visible.takeLast(4).mapTo(hashSetOf()) { it.id }
                LaunchedEffect(threadHistory, thread.key, descendingKeys, descending.size) {
                    snapshotFlow {
                        val items = threadHistory.layoutInfo.visibleItemsInfo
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
                    thread, visible, descending, threadHistory, bodies, revealed, expanded, failure, split, showSenders,
                    trusted = thread.trustKeys.any { it in trusted }, concealed = concealed, opened = opened,
                    onBack = onBack, onExpand = { expanded = if (expanded == it) null else it },
                    onView = { row -> expanded = null; onView(row) },
                    onTrust = { onTrust(thread, it) }, onConcealThread = { onConcealThread(thread, it) },
                    onReassess = { onReassess(thread) },
                    onConceal = onConceal, modifier = Modifier.weight(1f), nova = nova,
                    prepareNovaExcerpts = prepareNovaExcerpts, sendToNova = sendToNova, canUseNova = canChangeAlerts,
                    onAdaptiveAction = onAdaptiveAction,
                    onAdaptiveDismissal = onAdaptiveDismissal,
                    onInsightFeedback = onInsightFeedback,
                    canReviewReminderSuggestion = canReviewReminderSuggestion,
                    prepareReminderSuggestion = prepareReminderSuggestion,
                    openReminderSuggestion = openReminderSuggestion,
                    scheduleMessageReminder = scheduleMessageReminder,
                    automaticReminderAllowed = automaticReminderAllowed,
                    automaticSourceReady = automaticSourceReady,
                    prepareAutomaticReminder = prepareAutomaticReminder,
                    recheckAutomaticReminder = recheckAutomaticReminder,
                    openAutomaticReminder = openAutomaticReminder,
                    loadMessageAdvisories = loadMessageAdvisories,
                    loadConversationEvidence = loadConversationEvidence,
                    onReviewHistory = if (reviewHistoryBatch != null && remoteMessageReview != null &&
                        historyReviewEntries.any { it.stableId == thread.stableId }) ({
                        historyConversation = thread.stableId
                        historyDestination = MessageIntelligenceDestination.HISTORY
                        showHistoryReview = true
                        onHistoryDestinationChanged(MessageIntelligenceDestination.HISTORY)
                    }) else null,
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

private class WhatsUpListNavigation {
    var query by mutableStateOf<String?>(null)
    var filter by mutableStateOf(WhatsUpFilter.ALL)
    var filtering by mutableStateOf(false)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsUpList(
    entries: List<WhatsUpConversationEntry>,
    accounts: List<String>,
    unreadByAccount: Map<String, Int>,
    selectedAccount: String,
    selectedThread: WhatsUpConversationKey?,
    state: LazyListState,
    navigation: WhatsUpListNavigation,
    failure: String?,
    onAccount: (String) -> Unit,
    onSelect: (WhatsUpConversationEntry) -> Unit,
    trusted: Set<GuardianTrustedContactKey>,
    showOverview: Boolean,
    onOverview: (Boolean) -> Unit,
    onSettings: () -> Unit,
    onManageTrusted: () -> Unit,
    onComposeSms: () -> Unit,
    modifier: Modifier,
    loading: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val query = navigation.query
    val filter = navigation.filter
    val filtering = navigation.filtering
    val term = query.orEmpty().trim()
    val shown = remember(entries, term, filter, trusted) {
        entries.filter { entry ->
            (term.isEmpty() || entry.title.contains(term, ignoreCase = true)) && when (filter) {
                WhatsUpFilter.ALL -> true
                WhatsUpFilter.NEW -> entry.unreadCount > 0
                WhatsUpFilter.TRUSTED -> entry.trustKeys.any(trusted::contains)
                WhatsUpFilter.GROUPS -> entry.key.group == true
            }
        }
    }
    val scope = rememberCoroutineScope()
    BackHandler((query != null || filtering) && selectedThread == null) {
        if (filtering) navigation.filtering = false else navigation.query = null
    }
    val premium = LocalNovaPremium.current
    Column(modifier.fillMaxHeight().background(whatsUpBackground())) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WhatsUpMark(Modifier.size(if (premium) 51.dp else 42.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("What’s Up", Modifier.semantics { heading() },
                        style = if (premium) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (showOverview) "Your captured activity" else "Captured on this device",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
                if (!showOverview) IconButton(onClick = { navigation.query = if (query == null) "" else null }) {
                    if (query == null) Icon(Icons.Outlined.Search, "Search conversations")
                    else Icon(Icons.Outlined.Close, "Close search")
                }
                if (!showOverview && selectedThread == null) {
                    IconButton(onClick = onComposeSms) { Icon(Icons.Outlined.Edit, "Send SMS") }
                }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "What’s Up settings") }
            }
            Spacer(Modifier.height(8.dp))
            if (premium) NovaSegments(if (showOverview) "Overview" else "Conversations", listOf(
                NovaSegment("Conversations", Icons.Outlined.ChatBubbleOutline, { onOverview(false) }),
                NovaSegment("Overview", Icons.Outlined.GridView, { onOverview(true) }),
            )) else Row(Modifier.fillMaxWidth().clip(CircleShape).background(colors.surfaceContainerLow).padding(3.dp)) {
                for (overview in listOf(false, true)) {
                    val selected = overview == showOverview
                    val label = if (overview) "Overview" else "Conversations"
                    Surface(selected = selected, onClick = { onOverview(overview) }, shape = CircleShape,
                        modifier = Modifier.weight(if (overview) .45f else .55f),
                        border = if (selected) BorderStroke(1.dp, colors.primary.copy(alpha = .55f)) else null,
                        color = if (selected) colors.primaryContainer else Color.Transparent,
                        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                        BoxWithConstraints(contentAlignment = Alignment.Center) {
                            val roomy = maxWidth >= 145.dp
                            Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (roomy) Icon(if (overview) Icons.Outlined.GridView else Icons.Outlined.ChatBubbleOutline,
                                    null, Modifier.size(16.dp))
                                Text(label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
            if (!showOverview) {
                FilterChip(selected = filter != WhatsUpFilter.ALL, onClick = { navigation.filtering = !filtering },
                    shape = CircleShape, label = { Text(filter.label) },
                    trailingIcon = { Icon(Icons.Outlined.FilterList, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("whats-up-filter"))
            }
            // A focusable popup would suspend the authenticated reader.
            if (filtering) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in WhatsUpFilter.entries) {
                    FilterChip(selected = option == filter, label = { Text(option.label) },
                        modifier = Modifier.testTag("whats-up-filter-${option.name}"), onClick = {
                            navigation.filter = option
                            navigation.filtering = false
                            scope.launch { state.scrollToItem(0) }
                        })
                }
            }
            query?.let { value ->
                OutlinedTextField(value, {
                    navigation.query = it.take(100)
                    scope.launch { state.scrollToItem(0) }
                }, singleLine = true,
                    label = { Text("Search by conversation name") },
                    modifier = Modifier.fillMaxWidth().testTag("whats-up-search"))
            }
        }
        failure?.let { WhatsUpError(it) }
        if (loading && entries.isEmpty() && failure == null) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("whats-up-loading"), contentAlignment = Alignment.Center) {
                Text("Loading conversations…", color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        } else if (showOverview) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                WhatsUpOverview(entries, trusted, onSelect, onManageTrusted)
            }
        } else LazyColumn(state = state, modifier = Modifier.weight(1f).fillMaxWidth().testTag("whats-up-conversations"),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
            items(shown, key = { it.stableId }) { entry ->
                WhatsUpCompactConversation(entry, selectedThread == entry.key,
                    entry.trustKeys.any { it in trusted }, selectedAccount == ALL_MESSAGES,
                    onClick = { onSelect(entry) })
            }
            if (shown.isEmpty() && !loading && failure == null) item {
                Text(if (entries.isEmpty()) "No captured conversations" else "No matching conversations",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        WhatsUpProviderBar(accounts, selectedAccount, unreadByAccount) { account ->
            if (account != selectedAccount) {
                onAccount(account)
                if (!showOverview) scope.launch { state.scrollToItem(0) }
            }
        }
    }
}

/** Fast authenticated projection while the live archive and its eligibility rules are
 * revalidated. No previews, message bodies, trust changes or thread actions here. */
@Composable
internal fun WhatsUpFastIndexList(rows: List<GuardianWhatsUpIndexRow>, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val firstAccount = remember(rows) { rows.firstOrNull { it.account == MAIN_ACCOUNT }?.account ?: rows.firstOrNull()?.account }
    val shown = remember(rows, firstAccount) { rows.filter { it.account == firstAccount } }
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    Column(Modifier.fillMaxSize().background(whatsUpBackground()).testTag("whats-up-index-list")) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            WhatsUpMark(Modifier.size(42.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("What's Up", style = MaterialTheme.typography.titleLarge)
                Text("Checking message previews…", style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 14.dp)) {
            items(shown, key = { it.newestId }) { entry ->
                Row(Modifier.fillMaxWidth().clickable { onSelect(entry.newestId) }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = CircleShape, color = colors.secondaryContainer) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.ChatBubbleOutline, null, tint = colors.onSecondaryContainer)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall)
                        Text("Preview loading · ${entry.count} captured", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(timeFormat.format(java.util.Date(entry.messageAt)), style = MaterialTheme.typography.labelSmall)
                        if (entry.unreadCount > 0) Badge { Text(entry.unreadCount.coerceAtMost(999).toString()) }
                    }
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .5f))
            }
        }
    }
}

/** A flat conversation list, not a stack of settings panels. */
@Composable
private fun WhatsUpCompactConversation(entry: WhatsUpConversationEntry, selected: Boolean,
    trusted: Boolean, showAccount: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    val trustColor = if (dark) Color(0xFF89EFC0) else Color(0xFF086647)
    val previewColor = when (entry.previewState) {
        WhatsUpPreviewState.CAUTION -> if (dark) Color(0xFFFFCB76) else Color(0xFF875000)
        WhatsUpPreviewState.HARMFUL -> colors.error
        else -> colors.onSurfaceVariant
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().background(if (selected) colors.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).testTag("whats-up-conversation-row")
            .heightIn(min = 66.dp).padding(horizontal = 6.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WhatsUpAvatar(entry, compact = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entry.previewState in setOf(WhatsUpPreviewState.PROTECTED, WhatsUpPreviewState.COOLING,
                            WhatsUpPreviewState.CONCEALED))
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = previewColor)
                    // In the split layout the selected thread already renders the message.
                    // Retain the row, count, trust marker and protected-state label without repeating readable text.
                    val listPreview = if (selected && entry.preview != null) {
                        when (entry.previewState) {
                            WhatsUpPreviewState.CAUTION, WhatsUpPreviewState.HARMFUL,
                            WhatsUpPreviewState.PROTECTED, WhatsUpPreviewState.COOLING,
                            WhatsUpPreviewState.CONCEALED -> entry.previewState.label
                            else -> "Conversation open"
                        }
                    } else entry.preview ?: entry.previewState.label
                    Text(listPreview, Modifier.weight(1f, fill = false)
                        .testTag("whats-up-list-preview"), style = MaterialTheme.typography.bodySmall,
                        color = previewColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (trusted) Icon(Icons.Outlined.Shield, "Trusted contact", Modifier.size(16.dp)
                        .testTag("whats-up-trusted-shield"), tint = trustColor)
                }
                if (showAccount) Text(accountLabel(entry.accountBucket()), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (dateOf(entry.messageAt) == LocalDate.now()) timeOf(entry.messageAt)
                    else dateLabel(dateOf(entry.messageAt)), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("${entry.count} total", Modifier.testTag("whats-up-total-count"), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall)
                    if (entry.unreadCount > 0) Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                        Text(entry.unreadCount.toString(), Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("whats-up-unread-count").semantics { contentDescription = "${entry.unreadCount} unread messages" },
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
    }
}

/** Navigation filters captured sources, not conversation types; unavailable sources remain selectable. */
@OptIn(ExperimentalMaterial3Api::class)
internal fun whatsUpUnreadByAccount(entries: List<WhatsUpConversationEntry>): Map<String, Int> {
    val counts = entries.groupingBy { it.accountBucket() }
        .fold(0) { count, entry -> count + entry.unreadCount }
    return counts + (ALL_MESSAGES to entries.sumOf { it.unreadCount })
}

@Composable
internal fun WhatsUpProviderBar(accounts: List<String>, selectedAccount: String,
    unreadByAccount: Map<String, Int>, onAccount: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().testTag("whats-up-provider-bar")) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                accounts.forEach { account ->
                    val selected = account == selectedAccount
                    val label = when (account) {
                        ALL_MESSAGES -> "All messages"
                        MAIN_ACCOUNT -> "WhatsApp"
                        DUAL_ACCOUNT -> "WhatsApp FE"
                        GUARDIAN_MESSENGER_ACCOUNT -> "Messenger"
                        GUARDIAN_PHONE_MESSAGES_ACCOUNT -> "SMS"
                        else -> "Other"
                    }
                    val symbol = when (account) {
                        ALL_MESSAGES -> Icons.Outlined.GridView
                        MAIN_ACCOUNT -> Icons.Outlined.ChatBubbleOutline
                        DUAL_ACCOUNT -> Icons.Outlined.Groups
                        GUARDIAN_MESSENGER_ACCOUNT -> Icons.Outlined.Forum
                        GUARDIAN_PHONE_MESSAGES_ACCOUNT -> Icons.Outlined.Sms
                        else -> Icons.Outlined.MoreHoriz
                    }
                    Surface(selected = selected, onClick = { onAccount(account) },
                        modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                            .testTag("whats-up-provider-$account"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.primaryContainer else Color.Transparent,
                        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 1.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                            val unread = unreadByAccount[account] ?: 0
                            BadgedBox(badge = {
                                if (unread > 0) Badge(
                                    modifier = Modifier.testTag("whats-up-provider-unread-$account"),
                                    containerColor = Color(0xFFB91C1C), contentColor = Color.White,
                                ) { Text(if (unread > 99) "99+" else unread.toString()) }
                            }) { Icon(symbol, null, Modifier.size(20.dp)) }
                            Text(label, style = MaterialTheme.typography.labelSmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}

private enum class WhatsUpFilter(val label: String) {
    ALL("All"), NEW("New"), TRUSTED("Trusted"), GROUPS("Groups")
}

@Composable
private fun WhatsUpAccountChip(account: String, selected: String, onAccount: (String) -> Unit) {
    FilterChip(selected = account == selected, onClick = { onAccount(account) }, shape = CircleShape,
        label = { Text(accountLabel(account, short = true)) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsUpAccountChips(accounts: List<String>, selected: String, onAccount: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        accounts.forEach { account ->
            WhatsUpAccountChip(account, selected, onAccount)
        }
    }
}

private enum class WhatsUpSettingsPage(val title: String, val subtitle: String, val group: String) {
    INTELLIGENCE("Nova Intelligence", "Automatic message analysis", "INTELLIGENCE"),
    HISTORY("Analyse message history", "Review retained captured messages", "INTELLIGENCE"),
    APPEARANCE("Appearance", "Layout, previews and badges", "PREFERENCES"),
    NOTIFICATIONS("Notifications", "Routing, appearance and alerts", "PREFERENCES"),
    PRIVACY("Privacy & protection", "Guardian and lock screen", "PREFERENCES"),
    TRUSTED("Trusted contacts", "Manage people and permissions", "PREFERENCES"),
    WHATSAPP("WhatsApp", "Main WhatsApp", "CONNECTED SERVICES"),
    FRIENDS("WhatsApp Friends", "Friends WhatsApp", "CONNECTED SERVICES"),
    MESSENGER("Messenger", "Facebook Messenger", "CONNECTED SERVICES"),
    SMS("SMS & MMS", "Android messaging", "CONNECTED SERVICES"),
}

@Composable
private fun WhatsUpSettingsIcon(page: WhatsUpSettingsPage) = when (page) {
    WhatsUpSettingsPage.INTELLIGENCE -> Icons.Outlined.AutoAwesome
    WhatsUpSettingsPage.HISTORY -> Icons.Outlined.History
    WhatsUpSettingsPage.APPEARANCE -> Icons.Outlined.Palette
    WhatsUpSettingsPage.NOTIFICATIONS -> Icons.Outlined.Notifications
    WhatsUpSettingsPage.PRIVACY -> Icons.Outlined.Shield
    WhatsUpSettingsPage.TRUSTED -> Icons.Outlined.People
    WhatsUpSettingsPage.SMS -> Icons.Outlined.Sms
    else -> Icons.Outlined.ChatBubbleOutline
}

@Composable
private fun WhatsUpSettingsCard(content: @Composable ColumnScope.() -> Unit) {
    NovaCompactCard(content = content)
}

private fun whatsUpServiceLabel(account: String) = when (account) {
    ALL_MESSAGES -> "All services"
    MAIN_ACCOUNT -> "Main WhatsApp"
    DUAL_ACCOUNT -> "Friends WhatsApp"
    GUARDIAN_MESSENGER_ACCOUNT -> "Facebook Messenger"
    GUARDIAN_PHONE_MESSAGES_ACCOUNT -> "Phone Messages (SMS)"
    else -> "Other local captures"
}

private fun GuardianAlertService.accountId(): String = when (this) {
    GuardianAlertService.MAIN_WHATSAPP -> MAIN_ACCOUNT
    GuardianAlertService.FRIENDS_WHATSAPP -> DUAL_ACCOUNT
    GuardianAlertService.MESSENGER -> GUARDIAN_MESSENGER_ACCOUNT
    GuardianAlertService.PHONE_MESSAGES -> GUARDIAN_PHONE_MESSAGES_ACCOUNT
}

/** Account labels are distinct even when the same Android app serves two verified profiles. */
@Composable
private fun WhatsUpServiceIcon(account: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (icon, accent) = when (account) {
        MAIN_ACCOUNT, DUAL_ACCOUNT -> Icons.Outlined.Call to Color(0xFF259E69)
        GUARDIAN_MESSENGER_ACCOUNT -> Icons.Outlined.ChatBubbleOutline to Color(0xFF297BE6)
        GUARDIAN_PHONE_MESSAGES_ACCOUNT -> Icons.Outlined.Sms to colors.primary
        else -> Icons.Outlined.ChatBubbleOutline to colors.secondary
    }
    // Tinted service glyphs, not an assertion that an external app is installed or connected.
    Surface(modifier.size(34.dp), shape = RoundedCornerShape(11.dp), color = accent.copy(alpha = .17f)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = accent, modifier = Modifier.size(21.dp)) }
    }
}

@Composable
private fun <T> WhatsUpSettingsDropdown(value: T, values: List<T>, label: (T) -> String,
    enabled: Boolean, tag: String, optionTag: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { if (enabled) expanded = true }, enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
            shape = RoundedCornerShape(11.dp), contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)) {
            Text(label(value), style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Outlined.ExpandMore, null, modifier = Modifier.size(18.dp))
        }
        // Keep the authenticated Activity focused. Real focus loss still locks What’s Up.
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = false)) {
            values.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) },
                    leadingIcon = if (option == value) ({ Icon(Icons.Outlined.Check, "Selected") }) else null,
                    modifier = Modifier.testTag(optionTag(option)).semantics { stateDescription = if (option == value) "Selected" else "Not selected" },
                    enabled = enabled, onClick = { expanded = false; if (enabled) onSelect(option) })
            }
        }
    }
}

@Composable
private fun WhatsUpAndroidNotificationSettings(canChange: () -> Boolean, whatsUp: Boolean = false) {
    val context = LocalContext.current
    NovaCompactRow(
        title = if (whatsUp) "Android notification settings for What’s Up" else "Android notification settings",
        detail = if (whatsUp) "Android controls the app name and channel privacy." else "Guardian alert channel",
        icon = Icons.Outlined.Settings, enabled = canChange(),
        onClick = { if (canChange()) runCatching { context.startActivity(GuardianSafeNotifications.channelSettings(context, whatsUp)) } }
    )
}

@Composable
private fun WhatsUpBrandRoutingCard(canChange: () -> Boolean) {
    val context = LocalContext.current
    var brand by remember(context) { mutableStateOf(GuardianSafeNotifications.whatsAppBrand(context)) }
    var lockPreview by remember(context) { mutableStateOf(GuardianSafeNotifications.whatsUpLockPreview(context)) }
    WhatsUpSettingsCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Protected WhatsApp alerts", style = MaterialTheme.typography.titleSmall)
            Text("Applies to Guardian-protected notifications for Main and Friends WhatsApp.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WhatsUpSettingsDropdown(brand, GuardianWhatsAppBrand.entries, { it.label }, canChange(),
                "whatsapp-brand-current", { "whatsapp-brand-${it.name}" }) { choice ->
                if (canChange()) { GuardianSafeNotifications.setWhatsAppBrand(context, choice); brand = choice }
            }
        }
        if (brand == GuardianWhatsAppBrand.WHATS_UP) {
            NovaCompactDivider()
            NovaCompactRow(title = "Allow trusted previews on the lock screen", icon = Icons.Outlined.Lock,
                detail = "Only previews permitted by Guardian and Android. When off, message text stays hidden.",
                trailing = {
                    Switch(checked = lockPreview, enabled = canChange(), modifier = Modifier.testTag("whats-up-lock-preview"),
                        onCheckedChange = { enabled ->
                            if (canChange()) {
                                GuardianSafeNotifications.setWhatsUpLockPreview(context, enabled); lockPreview = enabled
                            }
                        })
                })
            NovaCompactDivider()
            WhatsUpAndroidNotificationSettings(canChange, whatsUp = true)
            Text("What’s Up opens the conversation after unlock. Trusted previews also require Follow unlocked-device preferences in Notification Privacy.",
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WhatsUpTrustedRow(entry: WhatsUpConversationEntry, canChange: () -> Boolean,
    onUntrust: () -> Unit) {
    var menu by remember(entry.stableId) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WhatsUpAvatar(entry, compact = true)
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WhatsUpServiceIcon(entry.accountBucket(), Modifier.size(24.dp))
                Text(whatsUpServiceLabel(entry.accountBucket()), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Outlined.Shield, "Trusted contact", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Box {
            IconButton(onClick = { if (canChange()) menu = true }, enabled = canChange(),
                modifier = Modifier.testTag("whats-up-trusted-menu-${entry.stableId}")) {
                Icon(Icons.Outlined.MoreVert, "Trusted contact actions")
            }
            // Keep the authenticated Activity focused. Real focus loss still locks What’s Up.
            DropdownMenu(expanded = menu && canChange(), onDismissRequest = { menu = false },
                properties = PopupProperties(focusable = false)) {
                DropdownMenuItem(text = { Text("Remove trust") }, onClick = {
                    menu = false
                    if (canChange()) onUntrust()
                })
            }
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
    canChangeAlerts: () -> Boolean,
    onUntrust: (WhatsUpConversationEntry) -> Unit, onForgetTrust: (GuardianTrustedContactKey) -> Unit, onBack: () -> Unit,
    onHistoryReview: ((MessageIntelligenceDestination) -> Unit)?,
    initialPage: WhatsUpSettingsPage?,
    retainedCount: Int, serviceCounts: Map<String, Int>, showSenders: Boolean,
    onShowSendersChanged: ((Boolean) -> Unit)?, onLockReader: (() -> Unit)?,
    nativeMessagingOptions: (@Composable () -> Unit)?,
    onViewService: (String) -> Unit,
) {
    val context = LocalContext.current
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    var query by remember { mutableStateOf("") }
    var trustedQuery by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val currentPage = page
    fun backFromSettings() {
        if (page == initialPage) onBack() else page = initialPage
    }
    BackHandler(currentPage != null) { backFromSettings() }
    val service = when (currentPage) {
        WhatsUpSettingsPage.WHATSAPP -> GuardianAlertService.MAIN_WHATSAPP
        WhatsUpSettingsPage.FRIENDS -> GuardianAlertService.FRIENDS_WHATSAPP
        WhatsUpSettingsPage.MESSENGER -> GuardianAlertService.MESSENGER
        WhatsUpSettingsPage.SMS -> GuardianAlertService.PHONE_MESSAGES
        else -> null
    }
    val serviceAccount = when (currentPage) {
        WhatsUpSettingsPage.WHATSAPP -> MAIN_ACCOUNT
        WhatsUpSettingsPage.FRIENDS -> DUAL_ACCOUNT
        WhatsUpSettingsPage.MESSENGER -> GUARDIAN_MESSENGER_ACCOUNT
        WhatsUpSettingsPage.SMS -> GUARDIAN_PHONE_MESSAGES_ACCOUNT
        else -> null
    }
    fun subtitle(option: WhatsUpSettingsPage): String {
        val account = when (option) {
            WhatsUpSettingsPage.WHATSAPP -> MAIN_ACCOUNT
            WhatsUpSettingsPage.FRIENDS -> DUAL_ACCOUNT
            WhatsUpSettingsPage.MESSENGER -> GUARDIAN_MESSENGER_ACCOUNT
            WhatsUpSettingsPage.SMS -> GUARDIAN_PHONE_MESSAGES_ACCOUNT
            else -> null
        }
        return when {
            option == WhatsUpSettingsPage.HISTORY -> "$retainedCount retained captured messages"
            account != null -> "${serviceCounts[account] ?: 0} retained captured messages"
            else -> option.subtitle
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::backFromSettings) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back from What’s Up settings")
            }
            if (serviceAccount != null) WhatsUpServiceIcon(serviceAccount, Modifier.padding(end = 8.dp))
            else if (currentPage == WhatsUpSettingsPage.TRUSTED) Icon(Icons.Outlined.Shield, null,
                tint = colors.primary, modifier = Modifier.padding(end = 8.dp).size(26.dp))
            Column(Modifier.weight(1f)) {
                Text(currentPage?.title ?: "Settings", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                if (currentPage == WhatsUpSettingsPage.NOTIFICATIONS) Text("What’s Up · NovaOS",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (currentPage == WhatsUpSettingsPage.TRUSTED) Text("Trusted previews follow Guardian rules.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        key(currentPage) {
            LazyColumn(Modifier.fillMaxSize().testTag("whats-up-settings"), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)) {
                if (currentPage == null) {
                    item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("whats-up-settings-search"),
                            singleLine = true, placeholder = { Text("Search settings") },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(16.dp))
                    }
                    if (query.isBlank()) item {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFF2563EB)),
                                contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChatBubbleOutline, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
                            Column {
                                Text("What’s Up", style = MaterialTheme.typography.titleLarge)
                                Text("Unified messaging", color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    val visible = WhatsUpSettingsPage.entries.filter {
                        (it.group != "INTELLIGENCE" || onHistoryReview != null) &&
                            (query.isBlank() || listOf(it.title, it.subtitle, subtitle(it), it.group).any { value -> value.contains(query.trim(), ignoreCase = true) })
                    }
                    if (visible.isEmpty()) item { Text("No matching settings", color = colors.onSurfaceVariant) }
                    visible.groupBy { it.group }.forEach { (group, pages) ->
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(group, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                WhatsUpSettingsCard {
                                    pages.forEachIndexed { index, option ->
                                        if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = colors.outlineVariant.copy(alpha = .55f))
                                        val tag = if (option == WhatsUpSettingsPage.HISTORY) "whats-up-history-open"
                                            else "whats-up-settings-${option.name.lowercase()}"
                                        Row(Modifier.fillMaxWidth().testTag(tag).clickable {
                                            when (option) {
                                                WhatsUpSettingsPage.INTELLIGENCE -> if (canChangeAlerts()) onHistoryReview?.invoke(MessageIntelligenceDestination.DASHBOARD)
                                                WhatsUpSettingsPage.HISTORY -> if (canChangeAlerts()) onHistoryReview?.invoke(MessageIntelligenceDestination.HISTORY)
                                                else -> page = option
                                            }
                                        }.heightIn(min = 56.dp).padding(vertical = 8.dp, horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            val iconAccount = when (option) {
                                                WhatsUpSettingsPage.WHATSAPP -> MAIN_ACCOUNT
                                                WhatsUpSettingsPage.FRIENDS -> DUAL_ACCOUNT
                                                WhatsUpSettingsPage.MESSENGER -> GUARDIAN_MESSENGER_ACCOUNT
                                                WhatsUpSettingsPage.SMS -> GUARDIAN_PHONE_MESSAGES_ACCOUNT
                                                else -> null
                                            }
                                            if (iconAccount != null) WhatsUpServiceIcon(iconAccount)
                                            else Icon(WhatsUpSettingsIcon(option), null, tint = colors.primary, modifier = Modifier.size(24.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(option.title, style = MaterialTheme.typography.titleMedium)
                                                Text(subtitle(option), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                            }
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else when (currentPage) {
                    WhatsUpSettingsPage.APPEARANCE -> item {
                        Text("Open What’s Up on", style = MaterialTheme.typography.titleMedium)
                        WhatsUpSettingsCard {
                            Column(Modifier.padding(12.dp)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WhatsUpOpening.entries.forEach { option ->
                                        FilterChip(selected = option == opening, enabled = canChangeAlerts(),
                                            onClick = { if (canChangeAlerts()) onOpening(option) }, label = { Text(option.label) })
                                    }
                                }
                                if (onShowSendersChanged != null) ListItem(
                                    headlineContent = { Text("Show sender names in authenticated previews") },
                                    trailingContent = { Switch(showSenders, { if (canChangeAlerts()) onShowSendersChanged(it) }, enabled = canChangeAlerts()) })
                                val badge = LauncherCapturedUnreadBadgePreference.observe(context)
                                ListItem(headlineContent = { Text("Safe unread launcher badge") },
                                    supportingContent = { Text("Shows eligible unread captures on Home and App Library.") },
                                    trailingContent = { Switch(badge, { if (canChangeAlerts()) LauncherCapturedUnreadBadgePreference.set(context, it) },
                                        enabled = canChangeAlerts(), modifier = Modifier.testTag("whats-up-settings-badge")) })
                            }
                        }
                    }
                    WhatsUpSettingsPage.NOTIFICATIONS -> {
                        item {
                            WhatsUpSettingsCard {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Default routing", style = MaterialTheme.typography.titleSmall)
                                    Text("Where supported NovaOS alerts open.", style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant)
                                    WhatsUpSettingsDropdown(routing, GuardianAlertRouting.entries, { it.label }, canChangeAlerts(),
                                        "whats-up-default-routing", { "whats-up-default-option-${it.name}" }) { option ->
                                        if (canChangeAlerts()) onRouting(option)
                                    }
                                }
                            }
                        }
                        item { WhatsUpBrandRoutingCard(canChangeAlerts) }
                        item {
                            Text("Routing by service", style = MaterialTheme.typography.titleMedium)
                            Text("Where alerts posted by NovaOS open; original service alerts are unchanged.", style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                            WhatsUpSettingsCard {
                                GuardianAlertService.entries.forEachIndexed { index, source ->
                                    if (index > 0) NovaCompactDivider()
                                    WhatsUpServiceRouting(source, canChangeAlerts)
                                }
                            }
                        }
                        item { WhatsUpSettingsCard { WhatsUpAndroidNotificationSettings(canChangeAlerts) } }
                    }
                    WhatsUpSettingsPage.PRIVACY -> {
                        item {
                            WhatsUpSettingsCard {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Guardian protection", style = MaterialTheme.typography.titleMedium)
                                    Text("Message bodies require authentication. Holds always hide protected text. Concealed and paused conversations stay excluded from automatic analysis.")
                                    if (onShowSendersChanged != null) ListItem(headlineContent = { Text("Show sender names after authentication") },
                                        trailingContent = { Switch(showSenders, { if (canChangeAlerts()) onShowSendersChanged(it) }, enabled = canChangeAlerts()) })
                                    onLockReader?.let { lock ->
                                        OutlinedButton(onClick = { if (canChangeAlerts()) lock() }, enabled = canChangeAlerts(),
                                            modifier = Modifier.fillMaxWidth()) { Text("Lock What’s Up now") }
                                    }
                                }
                            }
                        }
                        item { WhatsUpNotificationSources(canChangeAlerts) }
                    }
                    WhatsUpSettingsPage.TRUSTED -> {
                        item {
                            OutlinedTextField(trustedQuery, { trustedQuery = it.take(120) },
                                Modifier.fillMaxWidth().testTag("whats-up-trusted-search"), singleLine = true,
                                placeholder = { Text("Search contacts") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                shape = RoundedCornerShape(14.dp))
                        }
                        item {
                            WhatsUpSettingsDropdown(selected, accounts, ::whatsUpServiceLabel, canChangeAlerts(),
                                "whats-up-trusted-account", { "whats-up-trusted-account-option-$it" }) { option ->
                                if (canChangeAlerts()) onAccount(option)
                            }
                        }
                        val shown = trustedEntries.filter {
                            trustedQuery.isBlank() || it.title.contains(trustedQuery.trim(), ignoreCase = true) ||
                                whatsUpServiceLabel(it.accountBucket()).contains(trustedQuery.trim(), ignoreCase = true)
                        }
                        val unresolvedShown = if (trustedQuery.isBlank() ||
                            "Unavailable conversation".contains(trustedQuery.trim(), ignoreCase = true)) unavailable else emptyList()
                        // Group rows in bounded chunks to retain lazy rendering for a large trusted list.
                        items(shown.chunked(20)) { group ->
                            WhatsUpSettingsCard {
                                group.forEachIndexed { index, entry ->
                                    if (index > 0) NovaCompactDivider()
                                    WhatsUpTrustedRow(entry, canChangeAlerts) { onUntrust(entry) }
                                }
                            }
                        }
                        items(unresolvedShown.chunked(20)) { group ->
                            WhatsUpSettingsCard {
                                group.forEachIndexed { index, contact ->
                                    if (index > 0) NovaCompactDivider()
                                    NovaCompactRow(title = "Unavailable conversation",
                                        detail = "No currently verified conversation", icon = Icons.Outlined.Shield, trailing = {
                                            TextButton(enabled = canChangeAlerts(), onClick = { if (canChangeAlerts()) onForgetTrust(contact) }) {
                                                Text("Remove trust")
                                            }
                                        })
                                }
                            }
                        }
                        if (shown.isEmpty() && unresolvedShown.isEmpty()) item {
                            Text(if (trustedQuery.isBlank()) "No trusted contacts for this account" else "No matching trusted contacts",
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    else -> {
                        if (service != null && serviceAccount != null) {
                            item {
                                NovaCompactStatus("${serviceCounts[serviceAccount] ?: 0} retained captured messages",
                                    "Local history, not a live account or remote unread.",
                                    Icons.Outlined.ChatBubbleOutline)
                            }
                            item { WhatsUpSettingsCard { WhatsUpServiceRouting(service, canChangeAlerts, standalone = true) } }
                            if (currentPage == WhatsUpSettingsPage.MESSENGER || currentPage == WhatsUpSettingsPage.SMS) {
                                val source = if (currentPage == WhatsUpSettingsPage.MESSENGER) GuardianNotificationSource.MESSENGER
                                    else GuardianNotificationSource.PHONE_MESSAGES
                                item { WhatsUpNotificationSources(canChangeAlerts, source) }
                            } else {
                                if (currentPage == WhatsUpSettingsPage.FRIENDS) item { WhatsUpFriendsCapture(canChangeAlerts) }
                                item { WhatsUpBrandRoutingCard(canChangeAlerts) }
                            }
                            if (currentPage == WhatsUpSettingsPage.SMS) item {
                                if (nativeMessagingOptions != null) nativeMessagingOptions()
                                else NovaCompactStatus("Android messaging",
                                    "Default messaging role unavailable here. Notification capture is separate.",
                                    Icons.Outlined.Info)
                            }
                            item {
                                WhatsUpSettingsCard {
                                    NovaCompactRow(title = "View captured messages", detail = "Review locally retained ${whatsUpServiceLabel(serviceAccount)} conversations",
                                        icon = Icons.Outlined.List, enabled = canChangeAlerts(),
                                        onClick = { if (canChangeAlerts()) onViewService(serviceAccount) })
                                }
                            }
                        }
                    }
                }
                failure?.let { item { WhatsUpError(it) } }
            }
        }
    }
}

@Composable
private fun WhatsUpServiceRouting(service: GuardianAlertService, canChange: () -> Boolean, standalone: Boolean = false) {
    val context = LocalContext.current
    var route by remember(context, service) { mutableStateOf(GuardianSafeNotifications.serviceAlertRouting(context, service)) }
    // Route configuration does not change capture preferences, holds or the Android default SMS role.
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WhatsUpServiceIcon(service.accountId())
            Column(Modifier.weight(1f)) {
                Text(if (standalone) "Notification route" else service.label, style = MaterialTheme.typography.titleSmall)
                Text(if (standalone) "Where NovaOS-posted alerts open" else "NovaOS alerts only",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Box(Modifier.align(Alignment.End)) {
            WhatsUpSettingsDropdown(route, listOf(null) + GuardianAlertRouting.entries,
                { it?.label ?: "Use default" }, canChange(),
                "whats-up-routing-${service.name}", { "whats-up-route-option-${it?.name ?: "DEFAULT"}" }) { option ->
                if (canChange()) {
                    GuardianSafeNotifications.setServiceAlertRouting(context, service, option)
                    route = option
                }
            }
        }
    }
}

@Composable
private fun WhatsUpFriendsCapture(canChange: () -> Boolean) {
    val context = LocalContext.current.applicationContext
    val capture by GuardianCapture.state.collectAsState()
    val authorised by rememberUpdatedState(canChange)
    val enrolled = GuardianNotificationListener.configuredFriendsSerial(context)
    val selected = capture.includesFriends && GuardianCapture.hasFriendsCaptureConsent(context)
    var pendingProfile by remember(enrolled) { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { GuardianCapture.refresh(context) }
    LaunchedEffect(capture.busy) { if (!capture.busy && !capture.limited) saving = false }

    fun save(profile: Long, enabled: Boolean) {
        val permitted = { authorised() && GuardianNotificationListener.configuredFriendsSerial(context) == profile }
        if (!permitted()) return
        pendingProfile = null
        saving = true
        GuardianCapture.setFriendsCapture(context, enabled, permitted)
    }

    WhatsUpSettingsCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Capture notification text", style = MaterialTheme.typography.titleMedium)
            Text("Save supported incoming Friends WhatsApp notifications in encrypted local history.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        NovaCompactDivider()
        NovaCompactRow(title = "Friends WhatsApp", detail = when {
            enrolled == null -> "Enroll Friends WhatsApp in Sanctuary first."
            !capture.enabled || !GuardianNotificationListener.hasAccess(context) -> "Enable Guardian notification capture first."
            selected -> "Enrolled profile selected for local capture"
            else -> "Enrolled profile: capture not selected"
        }, icon = Icons.Outlined.ChatBubbleOutline, trailing = {
            Switch(checked = selected,
                enabled = enrolled != null && capture.enabled && GuardianNotificationListener.hasAccess(context) && !capture.busy && authorised(),
                onCheckedChange = { enable ->
                    if (enrolled != null && authorised()) {
                        if (enable) pendingProfile = enrolled else save(enrolled, false)
                    }
                }, modifier = Modifier.testTag("whats-up-capture-friends"))
        })
        pendingProfile?.let { profile ->
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NovaCompactDivider()
                Text("Save Friends WhatsApp notifications?", style = MaterialTheme.typography.titleSmall)
                Text("Applies only to the enrolled Friends profile. Conversation exclusions still apply. This does not enable cloud analysis or notification dismissal.",
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { pendingProfile = null }) { Text("Cancel") }
                    Button(enabled = capture.enabled && GuardianNotificationListener.hasAccess(context) && !capture.busy && authorised() && enrolled == profile,
                        onClick = { save(profile, true) }) { Text("Enable capture") }
                }
            }
        }
        if (saving && !capture.busy && capture.limited) Text("Could not update message capture.",
            modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WhatsUpNotificationSources(canChange: () -> Boolean, onlySource: GuardianNotificationSource? = null) {
    val context = LocalContext.current.applicationContext
    val capture by GuardianCapture.state.collectAsState()
    val authorised by rememberUpdatedState(canChange)
    var pending by remember { mutableStateOf<GuardianNotificationSource?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { GuardianCapture.refresh(context) }
    LaunchedEffect(capture.busy) { if (!capture.busy && !capture.limited) saving = false }

    fun save(source: GuardianNotificationSource, enabled: Boolean) {
        if (!authorised()) return
        saving = true
        pending = null
        GuardianCapture.setServiceCapture(context, source, enabled) { authorised() }
    }

    WhatsUpSettingsCard {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Capture notification text", style = MaterialTheme.typography.titleMedium)
            Text("Save supported incoming notifications in encrypted local history.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!capture.enabled) Text("Turn on notification capture in Guardian to add these sources.", style = MaterialTheme.typography.bodySmall)
        }
        GuardianNotificationSource.entries.filter { onlySource == null || it == onlySource }.forEach { source ->
            NovaCompactDivider()
            NovaCompactRow(title = source.label, detail = if (source in capture.optedInSources) "Selected for local capture" else "Not selected",
                icon = if (source == GuardianNotificationSource.MESSENGER) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Sms,
                trailing = {
                    Switch(checked = source in capture.optedInSources, enabled = capture.enabled && !capture.busy && authorised(),
                        onCheckedChange = { enabled ->
                            if (!enabled) save(source, false) else if (authorised()) pending = source
                        }, modifier = Modifier.testTag("whats-up-capture-${source.name.lowercase()}"))
                })
        }
        pending?.let { source ->
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NovaCompactDivider()
                Text("Save ${source.label} notifications?", style = MaterialTheme.typography.titleSmall)
                Text(when (source) {
                    GuardianNotificationSource.MESSENGER -> "Supported personal-profile Messenger conversations will be saved locally."
                    GuardianNotificationSource.PHONE_MESSAGES -> "Supported messages from the current default Android messaging app will be saved locally. Security codes are skipped. Capture pauses when a different messaging app is selected."
                }, style = MaterialTheme.typography.bodySmall)
                Text("A contact exclusion limits this source to individually monitored conversations.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { pending = null }) { Text("Cancel") }
                    Button(enabled = capture.enabled && !capture.busy && authorised(), onClick = { save(source, true) }) {
                        Text("Enable capture")
                    }
                }
            }
        }
        if (saving && !capture.busy && capture.limited) Text("Could not update message capture.",
            modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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
            Text(entry.preview ?: entry.previewState.label, style = MaterialTheme.typography.bodySmall,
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

@OptIn(ExperimentalLayoutApi::class)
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
    onReassess: () -> Unit,
    onConceal: () -> Unit,
    modifier: Modifier,
    nova: WhatsUpNovaState,
    prepareNovaExcerpts: suspend (Set<String>) -> Map<String, String>,
    sendToNova: suspend (IntelligenceRequest, NovaConsent) -> IntelligenceExchange,
    canUseNova: () -> Boolean,
    onAdaptiveAction: (suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action, () -> Boolean) -> String?)?,
    onAdaptiveDismissal: (suspend (AdaptiveGuardianPolicy.Recommendation, Boolean, () -> Boolean) -> Boolean)?,
    onInsightFeedback: (suspend (GuardianInboxRow, uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback, () -> Boolean) -> Boolean)?,
    canReviewReminderSuggestion: ((GuardianInboxRow, String) -> Boolean)?,
    prepareReminderSuggestion: (suspend (GuardianInboxRow, String) -> CompanionMessageReminderPolicy.Suggestion?)?,
    openReminderSuggestion: (suspend (GuardianInboxRow, String, String) -> Boolean)?,
    scheduleMessageReminder: (suspend (GuardianInboxRow, String, String, CompanionReminderDraft, Boolean, () -> Boolean) -> Boolean)?,
    automaticReminderAllowed: () -> Boolean,
    automaticSourceReady: (String) -> Boolean,
    prepareAutomaticReminder: (suspend (GuardianInboxRow, String, () -> Boolean) -> CompanionMessageReminderPolicy.Suggestion?)?,
    recheckAutomaticReminder: (suspend (GuardianInboxRow, String, () -> Boolean) -> Boolean)?,
    openAutomaticReminder: (suspend (GuardianInboxRow, String, String, () -> Boolean) -> Boolean)?,
    loadMessageAdvisories: (suspend (Set<String>, () -> Boolean) -> Map<String, ScopedMessageAdvisory>)?,
    loadConversationEvidence: (suspend (Set<String>, () -> Boolean) -> Map<String, ConversationMessageEvidence>?)?,
    onReviewHistory: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val list = history
    val adaptiveContext = LocalContext.current
    val adaptiveSettings = rememberGuardianAdaptiveSettings()
    val latestConcealed by rememberUpdatedState(concealed)
    val latestNovaAccess by rememberUpdatedState(canUseNova)
    val latestAction by rememberUpdatedState(onAdaptiveAction)
    val latestDismissal by rememberUpdatedState(onAdaptiveDismissal)
    val latestInsightFeedback by rememberUpdatedState(onInsightFeedback)
    val latestVisible by rememberUpdatedState(visible)
    val latestAdaptiveSettings by rememberUpdatedState(adaptiveSettings)
    val latestCanReviewReminder by rememberUpdatedState(canReviewReminderSuggestion)
    val latestPrepareReminder by rememberUpdatedState(prepareReminderSuggestion)
    val latestOpenReminder by rememberUpdatedState(openReminderSuggestion)
    val latestScheduleReminder by rememberUpdatedState(scheduleMessageReminder)
    val latestAutomaticAllowed by rememberUpdatedState(automaticReminderAllowed)
    val latestAutomaticSourceReady by rememberUpdatedState(automaticSourceReady)
    val latestAutoPrepare by rememberUpdatedState(prepareAutomaticReminder)
    val latestAutoRecheck by rememberUpdatedState(recheckAutomaticReminder)
    val latestAutoOpen by rememberUpdatedState(openAutomaticReminder)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    var autoReminders by remember(thread.key) { mutableStateOf(false) }
    fun sessionAllowed(): Boolean = nova.enabled && !latestConcealed && latestNovaAccess() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && latestAutomaticAllowed()
    fun autoAllowed(row: GuardianInboxRow, source: String): Boolean = autoReminders && sessionAllowed() &&
        latestAutomaticSourceReady(row.id) &&
        list.layoutInfo.visibleItemsInfo.any { it.key == "message-${row.id}" } &&
        latestCanReviewReminder?.invoke(row, source) == true
    DisposableEffect(thread.key, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY)
                autoReminders = false
        }
        lifecycle.addObserver(observer)
        onDispose { autoReminders = false; lifecycle.removeObserver(observer) }
    }
    var advisoryForeground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            advisoryForeground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val currentBodies by rememberUpdatedState(bodies)
    // Render from current parameters; retain updated callbacks only for asynchronous checks.
    val advisoryRenderAllowed = nova.enabled && !concealed && canUseNova() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && !nova.datePickerOpen
    fun advisoryAllowed(): Boolean = nova.enabled && !latestConcealed && latestNovaAccess() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && !nova.datePickerOpen
    // Keep the read cache around the active history page, not every previously
    // loaded body. The overlapping window avoids churning while a tag changes item height.
    val messageIndex = remember(visible) { visible.mapIndexed { index, row -> "message-${row.id}" to index }.toMap() }
    val advisoryPage by remember(list, messageIndex) {
        derivedStateOf { (list.layoutInfo.visibleItemsInfo.mapNotNull { messageIndex[it.key as? String] }.minOrNull() ?: 0) / 64 }
    }
    val advisoryWindow = visible.drop((advisoryPage * 64 - 64).coerceAtLeast(0)).take(192)
    val advisoryIds = if (advisoryForeground && advisoryRenderAllowed && loadMessageAdvisories != null) advisoryWindow.asSequence()
        .filter { eligibleMessageAdvisoryDisplay(it) && it.id in bodies && it.id != revealed?.first }
        .map { it.id }.toSet() else emptySet()
    val liveAdvisoryIds by rememberUpdatedState(advisoryIds)
    val advisorySources = visible.filter { it.id in advisoryIds }
    val advisories = rememberScopedMessageAdvisories(advisoryIds, thread.key to advisorySources,
        advisoryForeground && advisoryRenderAllowed, allowed = {
            advisoryAllowed() && advisoryIds == liveAdvisoryIds && advisoryIds.all { id ->
                id in currentBodies && latestVisible.any { it.id == id && eligibleMessageAdvisoryDisplay(it) }
            }
        }, load = loadMessageAdvisories)
    // The meter is always visible in an authenticated thread. Its aggregate-only
    // evidence is not a chat action: disabling the Nova composer must not erase
    // verified health evidence or reveal any individual off-screen messages.
    val evidenceIds = remember(thread.messages) { thread.messages.mapTo(linkedSetOf()) { it.id } }
    val meterRenderAllowed = !concealed && canUseNova() && advisoryForeground &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && !nova.datePickerOpen
    val meterProvider = remember(adaptiveContext) {
        uk.co.traynor.privategallery.core.brain.AssistantProviderSelection(adaptiveContext.applicationContext)
    }
    val meterProviderChoice = uk.co.traynor.privategallery.core.brain.rememberAssistantProviderChoice(meterProvider)
    val cloudEvidence = rememberConversationMeterEvidence(
        ids = evidenceIds, sourceKey = thread.key to meterProviderChoice, enabled = meterRenderAllowed,
        allowed = {
            !latestConcealed && latestNovaAccess() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                window.isWindowFocused && !nova.datePickerOpen
        }, load = loadConversationEvidence,
    )
    val sessionNow = nova.enabled && !concealed && canUseNova() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && window.isWindowFocused && automaticReminderAllowed()
    LaunchedEffect(sessionNow, autoReminders) {
        while (autoReminders) {
            if (!sessionAllowed()) { autoReminders = false; break }
            delay(250L)
        }
    }
    fun adaptiveStillAllowed() = nova.enabled && !latestConcealed && latestNovaAccess()
    var adaptiveNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val adaptiveAuthorized = nova.enabled && !concealed && adaptiveSettings.enabled && canUseNova()
    val adaptiveProfile = if (adaptiveAuthorized) adaptiveGuardianMainProfile(adaptiveContext) else -1L
    val recommendationNow = adaptiveNow
    LaunchedEffect(adaptiveAuthorized) {
        if (adaptiveAuthorized) {
            do {
                adaptiveNow = System.currentTimeMillis()
                delay(15_000L)
            } while (true)
        }
    }
    LaunchedEffect(nova.turns.size, nova.enabled) {
        if (nova.enabled && nova.turns.isNotEmpty()) list.scrollToItem(0)
    }
    val selectableIds = if (nova.enabled && !concealed && canUseNova()) thread.messages.asSequence()
        .filter { row ->
            row.section != GuardianInboxSection.COOLING && row.remainingMillis == 0L &&
                ((row.mayShowWhatsUpBody() && bodies.containsKey(row.id)) || revealed?.first == row.id)
        }.map { it.id }.toSet() else emptySet()
    val currentSelectableIds by rememberUpdatedState(selectableIds)
    LaunchedEffect(selectableIds) {
        // Keep off-screen selected messages only while their current exact source is still readable.
        // A revoked body must vanish from selection as well as from the bubble.
        nova.selected = nova.selected.intersect(selectableIds)
    }
    fun toggleNovaSelection(rowId: String) {
        if (!nova.enabled || nova.busy || nova.consent != null || nova.datePickerOpen ||
            latestConcealed || !latestNovaAccess() || rowId !in currentSelectableIds) return
        nova.options = true
        nova.range = NovaAnalysisRange.SELECTED
        nova.selected = if (rowId in nova.selected) nova.selected - rowId else nova.selected + rowId
    }
    var selectedLink by remember(thread.key, concealed, revealed?.first) { mutableStateOf<WhatsUpLinkSelection?>(null) }
    val link = selectedLink
    if (link != null) {
        val row = thread.messages.singleOrNull { it.id == link.id }
        val source = row?.takeUnless { it.section == GuardianInboxSection.COOLING }?.let {
            revealed?.takeIf { reveal -> reveal.first == it.id }?.second
                ?: bodies[it.id].takeIf { _ -> !concealed &&
                    (it.mayShowWhatsUpBody() || (it.id in opened && it.mayOpenInWhatsUpThread())) }
        }
        if (!concealed && canUseNova() && source == link.source) {
            Box(modifier.fillMaxHeight()) {
                WhatsUpLinkReader(link, prepareNovaExcerpts, canUseNova, onClose = { selectedLink = null })
            }
            return
        }
        LaunchedEffect(link) { selectedLink = null }
    }
    val premium = LocalNovaPremium.current
    Column(modifier.fillMaxHeight().imePadding().then(if (premium) Modifier.background(whatsUpThreadColor()) else Modifier)
        .testTag("whats-up-thread")) {
        Row(Modifier.fillMaxWidth().then(if (premium) Modifier.background(colors.surfaceContainer) else Modifier)
            .padding(start = if (split) 12.dp else 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            .testTag("whats-up-thread-header"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (!split) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to conversations")
            }
            WhatsUpAvatar(thread, compact = true)
            Column(Modifier.weight(1f)) {
                Text(thread.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(accountLabel(thread.accountBucket()), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, maxLines = if (premium) 2 else 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    if (thread.trustKeys.isNotEmpty()) Surface(
                        modifier = Modifier.clickable { onTrust(!trusted) }.testTag("whats-up-thread-trust"),
                        shape = RoundedCornerShape(14.dp), color = if (premium && trusted) colors.primary.copy(alpha = .12f) else colors.surface,
                        border = BorderStroke(1.dp, if (trusted) colors.primary else colors.outlineVariant)) {
                        Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Shield, if (trusted) "Trusted contact shield" else null,
                                Modifier.size(14.dp), tint = if (trusted) conversationEvidenceColor(ConversationEvidenceKind.EMPATHETIC) else colors.primary)
                            Text(if (trusted) "Trusted contact" else "Trust contact",
                                color = if (trusted) conversationEvidenceColor(ConversationEvidenceKind.EMPATHETIC) else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall, maxLines = 2)
                        }
                    }
                }
            }
            val eligible = thread.messages.filter { it.mayOpenInWhatsUpThread() }
            val canReveal = eligible.any { row ->
                row.id != revealed?.first && (concealed || (!row.mayShowWhatsUpBody() && row.id !in opened))
            }
            val canConceal = revealed != null || (!concealed && eligible.any {
                it.mayShowWhatsUpBody() || it.id in opened
            })
            var showVisibility by remember(thread.key) { mutableStateOf(false) }
            BackHandler(showVisibility) { showVisibility = false }
            Box {
                IconButton(onClick = { showVisibility = true },
                    modifier = Modifier.testTag("whats-up-visibility")) {
                    Icon(Icons.Outlined.MoreVert, "Message visibility")
                }
                DropdownMenu(expanded = showVisibility, onDismissRequest = { showVisibility = false },
                    properties = PopupProperties(focusable = false)) {
                    if (thread.trustKeys.isNotEmpty()) DropdownMenuItem(
                        text = { Text(if (trusted) "Remove trusted contact" else "Trust contact") },
                        leadingIcon = { Icon(Icons.Outlined.Shield, null) },
                        onClick = { showVisibility = false; onTrust(!trusted) },
                    )
                    DropdownMenuItem(
                        text = { Text("Reveal all") }, enabled = canReveal,
                        leadingIcon = { Icon(Icons.Outlined.Visibility, null) },
                        onClick = { showVisibility = false; onConcealThread(false) },
                    )
                    DropdownMenuItem(
                        text = { Text("Conceal all") }, enabled = canConceal,
                        leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                        onClick = { showVisibility = false; autoReminders = false; onConcealThread(true) },
                    )
                    if (onReviewHistory != null && !concealed && canUseNova()) DropdownMenuItem(
                        text = { Column {
                            Text("Review this conversation with Nova")
                            Text("Include eligible hidden history without revealing it", style = MaterialTheme.typography.labelSmall)
                        } },
                        modifier = Modifier.testTag("whats-up-thread-history-review"),
                        onClick = { showVisibility = false; autoReminders = false; onReviewHistory() },
                    )
                    if (trusted) DropdownMenuItem(
                        text = { Text("Reassess saved messages on device") },
                        onClick = { showVisibility = false; onReassess() },
                    )
                    if (sessionNow && prepareAutomaticReminder != null && openAutomaticReminder != null && recheckAutomaticReminder != null) {
                        DropdownMenuItem(
                            text = { Column {
                                Text(if (autoReminders) "Pause automatic reminder offers" else "Enable automatic reminder offers")
                                Text("This open conversation only · on-device", style = MaterialTheme.typography.labelSmall)
                            } }, modifier = Modifier.testTag("whats-up-companion-auto"),
                            onClick = { showVisibility = false; autoReminders = sessionAllowed() && !autoReminders },
                        )
                    }
                }
            }
        }
        if (!concealed) {
            val verified = cloudEvidence.takeIf { meterRenderAllowed }
            ConversationConcernMeter(thread.messages, verified.orEmpty(), remoteEvidenceChecked = verified != null)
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
        val editingDates = nova.enabled && nova.datePickerOpen && !concealed
        if (!editingDates) Box(Modifier.fillMaxWidth().weight(1f).background(whatsUpThreadColor())) {
            val scope = rememberCoroutineScope()
            LazyColumn(state = list, reverseLayout = true,
                modifier = Modifier.fillMaxSize().testTag("guardian-conversation-history"),
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom),
                contentPadding = PaddingValues(horizontal = if (premium) 12.dp else 10.dp, vertical = 8.dp)) {
                if (nova.enabled && !concealed) nova.turns.asReversed().forEachIndexed { index, turn ->
                    item(key = "nova-${nova.turns.size - index}") {
                        WhatsUpNovaReply(turn, sourceAccessKey = thread.messages to revealed?.first,
                            prepareSources = prepareNovaExcerpts, canUseSources = canUseNova)
                    }
                }
                visible.forEachIndexed { index, row ->
                    item(key = "message-${row.id}") {
                        val explicit = revealed?.takeIf { it.first == row.id }?.second
                        MessageBubble(row, bodies[row.id], explicit, expanded == row.id,
                            !concealed && (row.mayShowWhatsUpBody() || (row.id in opened && row.mayOpenInWhatsUpThread())),
                            needsAccountReview = row.captureAccount == null && thread.captureAccount != null &&
                                row.mayOpenInWhatsUpThread() && !row.mayShowWhatsUpBody() && !concealed,
                            sender = row.senderName.takeIf { showSenders && thread.key.group == true },
                            onExpand = { onExpand(row.id) }, onView = { onView(row) }, onConceal = onConceal,
                            reminderReview = if (!concealed && row.companionReminderEligible() &&
                                prepareReminderSuggestion != null && openReminderSuggestion != null) ({ source ->
                                key(row.id, source) {
                                    CompanionReminderReview(
                                        canReview = { !latestConcealed && latestNovaAccess() && latestCanReviewReminder?.invoke(row, source) == true },
                                        shoppingCue = CompanionLocalIntentPolicy.Intent.SHOPPING in row.practicalIntents,
                                        prepare = { latestPrepareReminder?.invoke(row, source) },
                                        openApproved = { excerpt -> latestOpenReminder?.invoke(row, source, excerpt) == true },
                                        automaticOffer = autoReminders,
                                        automaticAllowed = { autoAllowed(row, source) },
                                        prepareAutomatic = { latestAutoPrepare?.invoke(row, source) { autoAllowed(row, source) } },
                                        recheckAutomatic = { latestAutoRecheck?.invoke(row, source) { autoAllowed(row, source) } == true },
                                        openAutomatic = { excerpt -> latestAutoOpen?.invoke(row, source, excerpt) { autoAllowed(row, source) } == true },
                                        scheduleApproved = if (scheduleMessageReminder != null) ({ excerpt, draft, automatic ->
                                            fun allowed() = !latestConcealed && latestNovaAccess() &&
                                                latestCanReviewReminder?.invoke(row, source) == true && (!automatic || autoAllowed(row, source))
                                            latestScheduleReminder?.invoke(row, source, excerpt, draft, automatic, ::allowed) == true
                                        }) else null,
                                    )
                                }
                            }) else null,
                            onOpenLink = if (!concealed && canUseNova()) ({ source, url ->
                                selectedLink = WhatsUpLinkSelection(row.id, source, url)
                            }) else null,
                            onSelectForNova = if (!nova.busy && nova.consent == null && !nova.datePickerOpen &&
                                row.id in selectableIds) ({ toggleNovaSelection(row.id) }) else null,
                            selectedForNova = row.id in nova.selected,
                            showNovaTag = nova.enabled && !concealed,
                            advisory = advisories[row.id],
                            onInsightFeedback = if (onInsightFeedback != null) ({ feedback ->
                                fun allowed() = !latestConcealed && latestNovaAccess() && latestVisible.any { it.id == row.id && eligibleMessageAdvisoryDisplay(it) }
                                latestInsightFeedback?.invoke(row, feedback, ::allowed) == true
                            }) else null,
                            recommendation = if (adaptiveAuthorized && adaptiveProfile >= 0L) {
                                row.adaptiveRecommendation(adaptiveSettings, true, adaptiveProfile, recommendationNow)
                            } else null,
                            adaptiveAllowed = ::adaptiveStillAllowed,
                            adaptiveDispatch = if (onAdaptiveAction != null) ({ permit, action ->
                                latestAction?.let { it(permit, action, ::adaptiveStillAllowed) }
                            }) else null,
                            adaptiveDismissal = if (onAdaptiveDismissal != null) ({ proposed, dismiss ->
                                fun allowed() = adaptiveStillAllowed() && latestVisible.any { current ->
                                    current.id == proposed.source().messageId() &&
                                        current.adaptiveRecommendation(latestAdaptiveSettings, true,
                                            adaptiveGuardianMainProfile(adaptiveContext), System.currentTimeMillis()) == proposed
                                }
                                latestDismissal?.invoke(proposed, dismiss, ::allowed) == true
                            }) else null)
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
            if (list.firstVisibleItemIndex > 1) {
                FilledTonalButton(onClick = { scope.launch { list.scrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).testTag("whats-up-jump-latest")) {
                    Text("Jump to latest")
                }
            }
        }
        if (nova.enabled) WhatsUpNovaComposer(nova, thread.messages, concealed, revealed?.first,
            prepareNovaExcerpts, sendToNova, canUseNova, modifier = if (editingDates) Modifier.weight(1f) else Modifier,
            onReviewEligibleHistory = onReviewHistory)
    }
}

/** The actual animated drawing position, absent when the needle is not drawn. */
internal val ConversationNeedlePosition = SemanticsPropertyKey<Float>("ConversationNeedlePosition")

/** Compact evidence meter. Neither neutral nor unassessed counts can shrink the concern bar. */
@Composable
internal fun ConversationConcernMeter(messages: List<GuardianInboxRow>, cloudEvidence: Map<String, ConversationMessageEvidence>, remoteEvidenceChecked: Boolean = true) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val evidence = if (remoteEvidenceChecked) cloudEvidence else emptyMap()
    val totals = remember(messages, evidence, now) { conversationEvidenceTotals(messages, evidence, now) }
    val trend = remember(messages, evidence, now) { conversationRecentTrend(messages, evidence, now) }
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val caution = conversationEvidenceColor(ConversationEvidenceKind.CAUTION)
    val harmful = conversationEvidenceColor(ConversationEvidenceKind.HARMFUL)
    val empathy = conversationEvidenceColor(ConversationEvidenceKind.EMPATHETIC)
    val position = trend.needle.takeIf { remoteEvidenceChecked }
    val needle by animateFloatAsState(position ?: .5f, label = "Conversation spectrum needle")
    val recentPercent = if (trend.recentRetained == 0) 0 else (100L * trend.recentDecisive / trend.recentRetained).toInt()
    val headline = if (position == null) "Score pending" else checkNotNull(trend.score).let { if (it > 0) "+$it" else it.toString() }
    val scoreColor = when {
        position == null -> colors.onSurface
        position >= .72f -> lerp(caution, harmful, ((position - .72f) / .28f).coerceIn(0f, 1f))
        trend.score!! > 0 -> caution
        trend.score!! < 0 -> empathy
        else -> colors.onSurface
    }
    val spectrumState = when {
        !remoteEvidenceChecked -> "AI evidence unavailable or checking · local evidence only"
        position == null -> "Insufficient AI evidence for recent trend"
        else -> "Recent seven-day score: ${trend.score} of −500 to +500"
    }
    val premium = LocalNovaPremium.current
    val panelColor = if (premium && colors.surface.luminance() < .35f) Color(0xFF132332) else colors.surfaceContainerHigh
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag("whats-up-conversation-meter"),
        shape = RoundedCornerShape(16.dp), color = panelColor,
        border = BorderStroke(1.dp, if (premium) colors.primary.copy(alpha = .34f) else colors.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(16.dp), tint = colors.primary)
                Text("Conversation health", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
                Text(headline, modifier = Modifier.testTag("whats-up-conversation-score"),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    color = scoreColor)
            }
            Text("${trend.recentDecisive} of ${trend.recentRetained} recent messages · $recentPercent% decisive AI coverage",
                modifier = Modifier.testTag("whats-up-cloud-meter"),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            if (position == null) Text(if (!remoteEvidenceChecked) "AI assessment not verified" else "Insufficient AI evidence",
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Canvas(Modifier.fillMaxWidth().height(16.dp).testTag("whats-up-conversation-spectrum")
                .semantics {
                    contentDescription = "Recent conversation trend: Empathetic −500, Neutral 0, Harmful +500"
                    stateDescription = spectrumState
                    if (position != null) this[ConversationNeedlePosition] = needle.coerceIn(0f, 1f)
                }) {
                val left = 8.dp.toPx()
                val right = (size.width - left).coerceAtLeast(left)
                val centre = size.height / 2f
                drawLine(brush = Brush.horizontalGradient(0f to empathy, .5f to colors.outline, .72f to caution, 1f to harmful,
                    startX = left, endX = right), start = Offset(left, centre), end = Offset(right, centre),
                    strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
                val zero = left + (right - left) * .5f
                drawLine(colors.onSurface, Offset(zero, centre - 7.dp.toPx()), Offset(zero, centre + 7.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                if (position != null) {
                    val x = left + (right - left) * needle.coerceIn(0f, 1f)
                    drawCircle(colors.onSurface, radius = 6.dp.toPx(), center = Offset(x, centre))
                    drawCircle(panelColor, radius = 3.5.dp.toPx(), center = Offset(x, centre))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Empathetic", color = empathy, style = MaterialTheme.typography.labelSmall)
                Text("Neutral", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                Text("Harmful", color = harmful, style = MaterialTheme.typography.labelSmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("−500", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text("0", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text("+500", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${totals.all.points} concern pts", modifier = Modifier.testTag("whats-up-conversation-points"),
                        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Text("Cumulative", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.testTag("whats-up-conversation-details")) {
                    Text(if (expanded) "Hide details" else "Details")
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        if (expanded) "Hide assessment details" else "Show assessment details")
                }
            }
            if (expanded) {
                Text("Cumulative concern is separate from the recent score.", style = MaterialTheme.typography.bodySmall)
                val day = 86_400_000L
                listOf(Triple("Last 7 days", now - 7 * day, now),
                    Triple("Previous 7 days", now - 14 * day, now - 7 * day - 1),
                    Triple("Last 30 days", now - 30 * day, now)).forEach { (label, start, end) ->
                    val coverage = conversationPeriodCoverage(messages, evidence, start, end)
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text("${coverage.decisive} of ${coverage.retained} · ${coverage.percentage}%", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Last 7 days: ${totals.last7.points} points · ${totals.last7.concerning} concerning messages")
                Text("Previous 7 days: ${totals.previous7.points} points · ${totals.previous7.concerning} concerning messages")
                Text("Last 30 days: ${totals.last30.points} points · ${totals.last30.concerning} concerning messages")
                Text("${totals.reviewed} assessed including on-device · ${totals.count(ConversationEvidenceKind.UNASSESSED)} not analysed")
                Text("${totals.count(ConversationEvidenceKind.EMPATHETIC)} empathetic · ${totals.count(ConversationEvidenceKind.NEUTRAL)} neutral · " +
                    "${totals.count(ConversationEvidenceKind.CAUTION)} concern · ${totals.count(ConversationEvidenceKind.HARMFUL)} potential harm")
                Text("Recent trend: ${trend.recentDecisive}/${trend.recentRetained} decisive AI results in the last seven days. " +
                    "At least 60% decisive coverage is needed for a recent score. Empathetic cues add −25, ordinary messages zero, and distinct concern families add positive weights up to +150 per message. " +
                    "The score is bounded to −500…+500; cumulative concern never subtracts supportive messages. Interpretations may be wrong, protected bodies stay hidden, and this is not a diagnosis.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    row: GuardianInboxRow,
    safe: String?,
    explicit: String?,
    expanded: Boolean,
    showSafe: Boolean,
    needsAccountReview: Boolean,
    sender: String?,
    onExpand: () -> Unit,
    onView: () -> Unit,
    onConceal: () -> Unit,
    onSelectForNova: (() -> Unit)? = null,
    selectedForNova: Boolean = false,
    showNovaTag: Boolean = false,
    advisory: ScopedMessageAdvisory? = null,
    onInsightFeedback: (suspend (uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback) -> Boolean)? = null,
    recommendation: AdaptiveGuardianPolicy.Recommendation? = null,
    adaptiveAllowed: () -> Boolean = { false },
    adaptiveDispatch: (suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action) -> String?)? = null,
    adaptiveDismissal: (suspend (AdaptiveGuardianPolicy.Recommendation, Boolean) -> Boolean)? = null,
    onOpenLink: ((String, String) -> Unit)? = null,
    reminderReview: (@Composable (String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val cooling = row.section == GuardianInboxSection.COOLING
    val revealed = explicit.takeUnless { cooling }
    val canShowSafe = showSafe
    val body = revealed ?: safe.takeIf { canShowSafe }
    val loading = body == null && canShowSafe
    val hidden = body == null && !loading
    val name = if (hidden) "Hidden message" else "Viewed on this device"
    val currentSelection by rememberUpdatedState(onSelectForNova)
    val localConcern = localConversationEvidence(row).kind
    val visibleAdvisory = advisory.takeIf { showNovaTag && body != null && revealed == null &&
        canShowSafe && eligibleMessageAdvisoryDisplay(row) }
    val premium = LocalNovaPremium.current
    val darkPremium = premium && colors.surface.luminance() < .35f
    val base = if (hidden) colors.secondaryContainer else if (darkPremium) Color(0xFF182A3A) else colors.surfaceContainerLowest
    // A saved cloud reassessment supersedes a provisional local color for readable
    // messages. Owner labels and actual protection remain independent and unchanged.
    val protected = row.whatsUpHeld || cooling || row.remainingMillis > 0L ||
        row.section == GuardianInboxSection.PROTECTED
    val displayConcern = conversationMessageEvidence(row, visibleAdvisory?.conversationEvidence()).kind
    val tint = if (protected || !showNovaTag || displayConcern in setOf(ConversationEvidenceKind.NEUTRAL,
            ConversationEvidenceKind.UNASSESSED, ConversationEvidenceKind.INCONCLUSIVE)) null
        else conversationEvidenceColor(displayConcern)
    val bubbleColor = if (tint == null) base else lerp(base, tint, .12f)
    var tagExpanded by remember(row.id, displayConcern, showNovaTag) { mutableStateOf(false) }
    var feedbackStatus by remember(row.id) { mutableStateOf<String?>(null) }
    val feedbackScope = rememberCoroutineScope()
    val latestFeedback by rememberUpdatedState(onInsightFeedback)
    Surface(
        modifier = Modifier.widthIn(max = 440.dp).then(if (hidden) Modifier.clickable(onClick = onExpand) else Modifier)
            .testTag(when { hidden -> "whats-up-hidden-${row.id}"; revealed != null -> "whats-up-revealed-bubble"; else -> "whats-up-message-${row.id}" }),
        shape = RoundedCornerShape(topStart = 5.dp, topEnd = 15.dp, bottomEnd = 15.dp, bottomStart = 15.dp),
        border = BorderStroke(1.dp, when {
            revealed != null -> colors.primary
            premium && tint != null -> tint.copy(alpha = .38f)
            else -> colors.outlineVariant
        }),
        color = bubbleColor,
        contentColor = if (hidden) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(Modifier.widthIn(min = if (hidden) 148.dp else 72.dp).padding(horizontal = 9.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (sender != null) Text(sender, color = colors.primary, style = MaterialTheme.typography.labelMedium)
            if (onSelectForNova != null && selectedForNova) FilterChip(selected = true, onClick = onSelectForNova,
                label = { Text(if (selectedForNova) "Selected for Nova" else "Select for Nova") },
                modifier = Modifier.testTag("whats-up-nova-select-${row.id}"))

            if (hidden || revealed != null) {
                // Keep the hidden-message action distinct from the adjacent AI/Guardian tag.
                // Tapping the tag must not expand or reveal the message.
                Row(Modifier.then(if (hidden) Modifier.testTag("whats-up-expand-${row.id}")
                    .clickable(onClickLabel = if (expanded) "Collapse message review" else "Expand message review", onClick = onExpand)
                    else Modifier), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(15.dp), tint = colors.primary)
                    Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            if (loading) Text("Loading message…", style = MaterialTheme.typography.bodyMedium)
            body?.let { content ->
                val gesture = if (onSelectForNova != null && !cooling) {
                    Modifier.testTag("whats-up-message-select-gesture-${row.id}")
                        .combinedClickable(
                            onClick = { currentSelection?.invoke() },
                            onLongClick = { currentSelection?.invoke() },
                            onClickLabel = "Select or deselect message for Nova",
                            onLongClickLabel = "Select or deselect message for Nova",
                        )
                } else Modifier
                Text(content, modifier = gesture, style = MaterialTheme.typography.bodyMedium)
                if (onOpenLink != null) WhatsUpLinkPolicy.visibleLinks(content).forEach { url ->
                    TextButton(onClick = { onOpenLink(content, url) },
                        modifier = Modifier.testTag("whats-up-link-${row.id}")) {
                        Icon(Icons.Outlined.Link, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Open link · ${WhatsUpLinkPolicy.parse(url)?.host.orEmpty()}",
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (showNovaTag && !cooling && !row.localHistoryPatterns.isNullOrEmpty()) {
                    Text(row.localHistoryPatterns.joinToString(" · ") { "Local cue: " + it.label },
                        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
                if (showNovaTag && !cooling && row.practicalIntents.isNotEmpty()) {
                    Text(row.practicalIntents.joinToString(" · ") { it.tag() },
                        Modifier.testTag("whats-up-practical-tags-${row.id}"),
                        style = MaterialTheme.typography.labelSmall, color = colors.primary)
                }
                // A cloud intent alone cannot grant an action: the existing exact-source
                // local suggestion and explicit confirmation must still permit the reminder.
                if (CompanionMessageReminderPolicy.looksActionable(content)) reminderReview?.invoke(content)
            }
            if (hidden && expanded) {
                val warning = when {
                    cooling -> row.availableAfter?.let { "Cooling down until ${timeOf(it)}." }
                        ?: "This message is cooling down."
                    needsAccountReview -> "This saved message has no verified account. You can view it individually."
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
            // Guardian tags are separate from the saved Nova advisory above. No message text is
            // inferred, no cloud request is made, and no visibility gate is changed.
            if (showNovaTag) {
                val warning = row.whatsUpHeld || cooling || row.remainingMillis > 0L ||
                    row.assessment == GuardianAssessment.UPSETTING || row.ownerLabel == GuardianAssessment.UPSETTING ||
                    row.originalAssessment == GuardianAssessment.UPSETTING || row.section == GuardianInboxSection.PROTECTED
                val label = when {
                    protected -> "Guardian · Protected"
                    row.ownerLabel == GuardianAssessment.UPSETTING -> "Guardian · Owner marked upsetting"
                    row.ownerLabel == GuardianAssessment.LOW_RISK -> "Guardian · Owner marked low risk"
                    visibleAdvisory != null -> "Nova insight · ${displayConcern.label}"
                    else -> "Guardian · ${localConcern.label}"
                }
                val tagColor = if (protected) colors.onSurfaceVariant else conversationEvidenceColor(if (visibleAdvisory != null) displayConcern else localConcern)
                Row(Modifier.testTag("whats-up-nova-tag-${row.id}")
                    .clip(RoundedCornerShape(6.dp)).background(tagColor.copy(alpha = .10f))
                    .clickable { tagExpanded = !tagExpanded }.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.Shield, null, Modifier.size(13.dp), tint = tagColor)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = tagColor,
                        modifier = if (visibleAdvisory != null) Modifier.testTag("whats-up-cloud-summary-${row.id}")
                            .clickable { tagExpanded = !tagExpanded } else Modifier)
                    Icon(if (tagExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        if (tagExpanded) "Hide insight" else "Show insight", Modifier.size(14.dp), tint = tagColor)
                }
                val reason = when (row.assessmentReason) {
                    GuardianAssessmentReason.ROUTINE -> GuardianTagEvidencePolicy.Reason.ROUTINE
                    GuardianAssessmentReason.OWNER_EXAMPLES -> GuardianTagEvidencePolicy.Reason.OWNER_EXAMPLES
                    GuardianAssessmentReason.CONCERNING_CUE -> GuardianTagEvidencePolicy.Reason.CONCERNING_CUE
                    GuardianAssessmentReason.INSUFFICIENT_CONTEXT -> GuardianTagEvidencePolicy.Reason.INSUFFICIENT_CONTEXT
                    null -> null
                }
                // Pattern hints appear inline for readable messages. The explanation is still
                // a tap away, and held/hidden content never becomes visible through a tag.
                if (!cooling && (body != null || (tagExpanded && expanded)) && !row.patterns.isNullOrEmpty()) {
                    Text(row.patterns.joinToString(" · ") { "#possible" + it.label.lowercase().replace(" ", "").replace("-", "") },
                        style = MaterialTheme.typography.labelSmall, color = tagColor,
                        modifier = Modifier.clickable { tagExpanded = !tagExpanded })
                }
                if (tagExpanded) {
                    if (visibleAdvisory != null) {
                        ScopedMessageAdvisoryCard(visibleAdvisory, showSummary = true)
                        val points = conversationMessageEvidence(row, visibleAdvisory.conversationEvidence())
                        val recent = if (points.kind == ConversationEvidenceKind.EMPATHETIC) -25 else points.trendPoints
                        Text("Recent contribution: ${if (recent > 0) "+" else ""}$recent · ${points.points} cumulative concern points",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Analysis source: ${if (visibleAdvisory.restored) "Restored verified AI assessment" else "Saved verified AI assessment"} · Uncertainty: ${visibleAdvisory.lesson.uncertainty.lowercase()}",
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        GuardianTagEvidenceUi(GuardianTagEvidencePolicy.basis(warning, row.assessment != null,
                            row.ownerLabel != null, row.partialCapture == false, row.localModelVersion == 2,
                            row.assessment == GuardianAssessment.UNCERTAIN, reason))
                        if (!hidden && !protected) {
                            val points = localConversationEvidence(row)
                            Text("On-device evidence · ${points.points} cumulative concern points",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (body != null && !protected && revealed == null && canShowSafe && onInsightFeedback != null) {
                        Text("How did this affect you?", style = MaterialTheme.typography.titleSmall)
                        uk.co.traynor.privategallery.core.guardian.NovaInsightFeedback.entries.forEach { feedback ->
                            OutlinedButton(onClick = {
                                feedbackScope.launch {
                                    val saved = latestFeedback?.invoke(feedback) == true
                                    feedbackStatus = if (saved) "Feedback saved locally · ${feedback.label}" else "Feedback not saved. Reopen to retry."
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(feedback.label) }
                        }
                        (feedbackStatus ?: row.insightFeedback?.let { "Saved feedback · ${it.label}" })?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Original assessment and Guardian protection unchanged.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                recommendation?.let { proposed ->
                    key(proposed) {
                        val persist: (suspend (Boolean) -> Boolean)? = if (adaptiveDismissal == null) null
                            else { dismiss -> adaptiveDismissal(proposed, dismiss) }
                        GuardianAdaptiveRecommendationCard(proposed, adaptiveAllowed,
                            priorMessageProtection = row.whatsUpHeld || row.section == GuardianInboxSection.PROTECTED,
                            activeMessageCooldown = row.remainingMillis > 0L,
                            savedDismissal = row.adaptiveDismissedKey == AdaptiveGuardianActionPolicy.presentationKey(proposed),
                            persistDismissal = persist, dispatch = adaptiveDispatch)
                    }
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
private fun WhatsUpAvatar(entry: WhatsUpConversationEntry, compact: Boolean = false) {
    val context = LocalContext.current
    val picture by key(entry.key, entry.avatarPhone) {
        produceState<android.graphics.Bitmap?>(null) {
            value = withContext(Dispatchers.IO) { whatsUpContactPicture(context, entry) }
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.size(if (compact) 40.dp else if (LocalNovaPremium.current) 47.dp else 40.dp), shape = CircleShape, color = colors.secondaryContainer,
        border = BorderStroke(1.dp, if (entry.key.group == true) colors.tertiary else colors.primary),
        contentColor = colors.onSecondaryContainer) {
        Box(Modifier.fillMaxSize().novaPanel(base = colors.secondaryContainer, shape = CircleShape), contentAlignment = Alignment.Center) {
            val bitmap = picture
            if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop)
            else if (entry.key.group == true) Icon(Icons.Outlined.Groups, null, Modifier.size(22.dp))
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
private fun whatsUpThreadColor() = MaterialTheme.colorScheme.let {
    if (LocalNovaPremium.current && it.surface.luminance() < .35f) Color(0xFF0B1826)
    else lerp(it.surfaceContainer, it.secondaryContainer, .22f)
}

private fun WhatsUpConversationEntry.accountBucket() = key.captureAccount ?: "other"

private fun accountLabel(account: String, short: Boolean = false) = if (short) when (account) {
    ALL_MESSAGES -> "All messages"
    MAIN_ACCOUNT -> "Main"
    DUAL_ACCOUNT -> "Dual Messenger"
    GUARDIAN_MESSENGER_ACCOUNT -> "Facebook Messenger"
    GUARDIAN_PHONE_MESSAGES_ACCOUNT -> "Phone Messages"
    else -> "Other"
} else guardianCaptureSourceLabel(account) ?: "Captured on this device"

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

