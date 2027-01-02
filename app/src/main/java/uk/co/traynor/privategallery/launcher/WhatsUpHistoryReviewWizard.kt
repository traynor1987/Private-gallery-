package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalView
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uk.co.traynor.privategallery.core.guardian.OwnerHistoryJournal
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.CheckCircle
import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import uk.co.traynor.privategallery.ui.NovaCompactStatus
import uk.co.traynor.privategallery.ui.novaScene
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.PopupProperties
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.text.DateFormat
import java.util.Date
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.CloudTeacherStatus
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.guardian.ScopedMessageDispatchOutcome
import uk.co.traynor.privategallery.core.guardian.ScopedMessageDispatchResult
import uk.co.traynor.privategallery.core.guardian.LocalHistoryReviewBatch
import uk.co.traynor.privategallery.core.guardian.eligibleLocalHistoryReview
import uk.co.traynor.privategallery.core.guardian.eligibleOwnerLocalHistoryReview
import uk.co.traynor.privategallery.core.guardian.HistoryReviewPlan
import uk.co.traynor.privategallery.core.guardian.HistoryCaptureStatus

internal enum class LocalHistoryScope { ALL, SERVICES, CONVERSATIONS }
internal enum class MessageIntelligenceDestination { DASHBOARD, HISTORY }
private enum class IntelligenceReviewPage { DASHBOARD, LOCAL, CLOUD }

internal data class LocalHistoryTargets(val ids: Set<String>, val cached: Int, val retained: Int = ids.size)

internal fun localHistoryTargets(
    entries: List<WhatsUpConversationEntry>, scope: LocalHistoryScope, selected: Set<String>,
    ownerExpanded: Boolean = false,
    range: NovaAnalysisRange = NovaAnalysisRange.ALL,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    from: LocalDate? = null,
    to: LocalDate? = null,
): LocalHistoryTargets {
    val scopedRows = entries.asSequence().filter { entry ->
        when (scope) {
            LocalHistoryScope.ALL -> true
            LocalHistoryScope.SERVICES -> entry.captureAccount?.let { it in selected } == true
            LocalHistoryScope.CONVERSATIONS -> entry.stableId in selected
        }
    }.flatMap { it.messages.asSequence() }.distinctBy { it.id }.toList()
    // Range narrows the already selected population. It cannot expand capture eligibility or reveal bodies.
    val rows = if (range == NovaAnalysisRange.ALL) scopedRows else range.rows(scopedRows, emptySet(), today, zone, from, to)
    val eligible = rows.filter { if (ownerExpanded) eligibleOwnerLocalHistoryReview(it) else eligibleLocalHistoryReview(it) }
    return LocalHistoryTargets(eligible.mapTo(linkedSetOf()) { it.id },
        eligible.count { it.localHistoryReviewSaved }, rows.size)
}

@Composable
internal fun WhatsUpHistoryReviewWizard(
    entries: List<WhatsUpConversationEntry>,
    canReview: () -> Boolean,
    reviewBatch: suspend (Set<String>, Boolean, () -> Boolean) -> LocalHistoryReviewBatch?,
    onBack: () -> Unit,
    remote: RemoteMessageReviewActions? = null,
    initialDestination: MessageIntelligenceDestination = MessageIntelligenceDestination.HISTORY,
    exactConversation: String? = null,
) {
    if (exactConversation != null && remote == null) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text("Cloud review unavailable. No messages submitted.")
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }
    var page by remember { mutableStateOf(if (remote != null) IntelligenceReviewPage.CLOUD
        else if (initialDestination == MessageIntelligenceDestination.HISTORY) IntelligenceReviewPage.LOCAL else IntelligenceReviewPage.DASHBOARD) }
    var cloudTarget by remember(exactConversation) { mutableStateOf(if (exactConversation == null) LocalHistoryScope.ALL else LocalHistoryScope.CONVERSATIONS) }
    var cloudHistoryTab by remember { mutableStateOf(initialDestination == MessageIntelligenceDestination.HISTORY) }
    if (page == IntelligenceReviewPage.DASHBOARD) {
        MessageIntelligenceDashboard(entries, canReview, remote, onBack,
            showLocal = { page = IntelligenceReviewPage.LOCAL },
            showCloud = { target -> cloudTarget = target; page = IntelligenceReviewPage.CLOUD })
        return
    }
    if (page == IntelligenceReviewPage.CLOUD && remote != null) {
        WhatsUpCloudReviewWizard(entries, canReview, remote, cloudTarget,
            startOnHistory = cloudHistoryTab || exactConversation != null,
            exactConversation = exactConversation,
            onBack = onBack, showLocal = { fromHistory -> cloudHistoryTab = fromHistory; page = IntelligenceReviewPage.LOCAL })
        return
    }
    fun backFromLocal() {
        if (remote != null) page = IntelligenceReviewPage.CLOUD
        else if (initialDestination == MessageIntelligenceDestination.HISTORY) onBack() else page = IntelligenceReviewPage.DASHBOARD
    }
    val jobScope = rememberCoroutineScope()
    var selectedScope by remember { mutableStateOf(LocalHistoryScope.ALL) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmedIds by remember { mutableStateOf<Set<String>?>(null) }
    var range by remember { mutableStateOf(NovaAnalysisRange.ALL) }
    var from by remember { mutableStateOf<LocalDate?>(null) }
    var to by remember { mutableStateOf<LocalDate?>(null) }
    var datePicker by remember { mutableStateOf(false) }
    var localDetails by remember { mutableStateOf(false) }
    var ownerExpanded by remember { mutableStateOf(false) }
    var currentRun by remember { mutableStateOf<AtomicBoolean?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var total by remember { mutableIntStateOf(0) }
    var saved by remember { mutableIntStateOf(0) }
    var reused by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val targets = remember(entries, selectedScope, selected, ownerExpanded, range, today, zone, from, to) {
        localHistoryTargets(entries, selectedScope, selected, ownerExpanded, range, today, zone, from, to)
    }
    val confirmed = if (queue.isNotEmpty()) confirmedIds?.containsAll(queue) == true
        else confirmedIds == targets.ids && targets.ids.isNotEmpty()
    fun resetSelection() {
        confirmedIds = null
        total = 0
        status = null
    }
    val running = currentRun != null
    val latestCanReview by rememberUpdatedState(canReview)
    val latestBatch by rememberUpdatedState(reviewBatch)
    DisposableEffect(Unit) { onDispose { currentRun?.set(false) } }
    BackHandler {
        if (datePicker) datePicker = false
        else { currentRun?.set(false); backFromLocal() }
    }

    fun startOrResume() {
        if (!confirmed || currentRun != null || !latestCanReview()) return
        if (queue.isEmpty()) {
            queue = targets.ids.toList()
            total = queue.size
            saved = 0
            reused = 0
            unavailable = 0
        }
        if (queue.isEmpty()) return
        val run = AtomicBoolean(true)
        currentRun = run
        status = null
        jobScope.launch {
            try {
                while (queue.isNotEmpty() && run.get() && latestCanReview()) {
                    val ids = queue.take(32).toSet()
                    val result = latestBatch(ids, ownerExpanded) { run.get() && latestCanReview() }
                    if (result == null) {
                        status = if (!run.get()) "Paused. Completed results are retained."
                            else "Could not complete this batch. Retry when access is available."
                        break
                    }
                    saved += result.saved
                    reused += result.reused
                    unavailable += result.unavailable
                    queue = queue.drop(ids.size)
                }
                if (queue.isEmpty()) status = if (unavailable == 0) "Local review finished." else "Eligible queue checked; $unavailable became unavailable. Reopen to retry available records."
                else if (status == null) status = "Paused. Completed results are retained."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = "Could not complete this batch. Retry when access is available."
            } finally {
                run.set(false)
                currentRun = null
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().novaScene().padding(horizontal = 12.dp).testTag("whats-up-history-wizard"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { currentRun?.set(false); backFromLocal() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("Message Intelligence", style = MaterialTheme.typography.titleLarge)
                Text("Historical review · On this device", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (remote != null) {
            Row(Modifier.fillMaxWidth().testTag("whats-up-cloud-wizard"), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { cloudTarget = LocalHistoryScope.ALL; cloudHistoryTab = false; page = IntelligenceReviewPage.CLOUD },
                    enabled = !running && canReview(), modifier = Modifier.weight(1f).testTag("whats-up-intelligence-tab-automatic"),
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Automatic", style = MaterialTheme.typography.labelMedium) }
                OutlinedButton(onClick = { cloudTarget = LocalHistoryScope.ALL; cloudHistoryTab = true; page = IntelligenceReviewPage.CLOUD },
                    enabled = !running && canReview(), modifier = Modifier.weight(1f).testTag("whats-up-intelligence-tab-history"),
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Cloud history", style = MaterialTheme.typography.labelMedium) }
                Button(onClick = {}, modifier = Modifier.weight(1f).testTag("whats-up-intelligence-tab-local"),
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text("On-device", style = MaterialTheme.typography.labelMedium) }
            }
        }
        if (datePicker) {
            NovaCapturedDatePicker(from, to, onApply = { start, end ->
                if (latestCanReview() && NovaCapturedDateRangePolicy.valid(start, end, LocalDate.now())) {
                    from = start; to = end; resetSelection()
                }
                datePicker = false
            }, onCancel = { datePicker = false })
            return@Column
        }
        LazyColumn(Modifier.weight(1f).testTag("whats-up-local-review-list"), contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                NovaCompactStatus("On-device only · no API charges",
                    "No message sent to a provider and no message body revealed.", Icons.Outlined.PhoneAndroid)
            }
            item {
                NovaCompactCard {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(targets.retained to "retained", targets.ids.size to "eligible", targets.cached to "reviewed").forEach { (count, label) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(count.toString(), style = MaterialTheme.typography.titleLarge)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    Text("${targets.retained} listed retained messages · ${targets.ids.size} eligible · ${targets.cached} already reviewed",
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("whats-up-history-count"),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            if (queue.isEmpty() && !running) {
                item {
                    MessageIntelligenceCard("Review scope") {
                        IntelligenceDropdown(selectedScope, LocalHistoryScope.entries, { scope -> when (scope) {
                            LocalHistoryScope.ALL -> "All eligible captured history"
                            LocalHistoryScope.SERVICES -> "Specific messaging services"
                            LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                        } }, canReview(), "whats-up-local-scope") { scope ->
                            if (latestCanReview()) { selectedScope = scope; selected = emptySet(); resetSelection() }
                        }
                        IntelligenceScopeChoices(entries, selectedScope, selected, canReview()) { values ->
                            if (latestCanReview()) { selected = values; resetSelection() }
                        }
                        Text("Message range", style = MaterialTheme.typography.titleSmall)
                        IntelligenceDropdown(range, NovaAnalysisRange.entries.filter { it != NovaAnalysisRange.RECENT && it != NovaAnalysisRange.SELECTED },
                            { it.label }, canReview(), "whats-up-local-range") { value ->
                            if (latestCanReview()) { range = value; resetSelection() }
                        }
                        if (range == NovaAnalysisRange.CUSTOM) OutlinedButton(onClick = { if (latestCanReview()) datePicker = true },
                            enabled = canReview()) {
                            Text(if (from == null || to == null) "Choose dates" else "${NovaCapturedDateRangePolicy.label(from)} – ${NovaCapturedDateRangePolicy.label(to)}")
                        }
                        NovaCompactDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(ownerExpanded, enabled = canReview(), modifier = Modifier.testTag("whats-up-local-protected"),
                                onCheckedChange = { if (latestCanReview()) { ownerExpanded = it; resetSelection() } })
                            Column(Modifier.weight(1f)) {
                                Text("Include older and protected captures locally", style = MaterialTheme.typography.bodyMedium)
                                Text("Includes incomplete captures. Holds remain unchanged; bodies stay hidden.",
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        NovaCompactDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(confirmed, enabled = canReview() && targets.ids.isNotEmpty(),
                                onCheckedChange = { if (latestCanReview()) confirmedIds = if (it) targets.ids.toSet() else null },
                                modifier = Modifier.testTag("whats-up-history-consent"))
                            Column(Modifier.weight(1f)) {
                                Text("Save local review in encrypted archive", style = MaterialTheme.typography.bodyMedium)
                                Text("Review these exact captures on-device and retain the result.", style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = { localDetails = !localDetails }) {
                            Text(if (localDetails) "Hide local review details" else "Local review details")
                        }
                        if (localDetails) Text("Concealed and paused conversations stay excluded. No protection or read status changes. " +
                            "Current local reviews are reused after reopening; old classifications are reassessed separately from protection.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (total > 0) item {
                MessageIntelligenceCard("Review progress") {
                    val processed = saved + reused + unavailable
                    Text("$processed of $total checked", Modifier.testTag("whats-up-history-progress"))
                    LinearProgressIndicator(progress = { (processed.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text("$saved reviewed · $reused reused · $unavailable unavailable", style = MaterialTheme.typography.bodySmall)
                }
            }
            status?.let { message -> item { Text(message, Modifier.testTag("whats-up-history-status")) } }
            item {
                if (running) OutlinedButton(onClick = { currentRun?.set(false) },
                    modifier = Modifier.fillMaxWidth().testTag("whats-up-history-pause")) { Text("Pause") }
                else {
                    Button(onClick = ::startOrResume, enabled = confirmed && (queue.isNotEmpty() || targets.ids.isNotEmpty()) && canReview(),
                        modifier = Modifier.fillMaxWidth().testTag("whats-up-history-start")) {
                        Text(if (queue.isNotEmpty()) "Resume local review" else "Start local review")
                    }
                    if (queue.isNotEmpty()) TextButton(onClick = {
                        queue = emptyList()
                        resetSelection()
                    }) { Text("Choose another scope") }
                }
            }
        }
    }
}


/** Freeze effective consent to the exact provider and conversations/captures reviewed. */
internal data class RemoteGrantSelection(val choice: AssistantProviderChoice, val conversations: Set<String>, val all: Boolean = false) {
    fun matches(current: AssistantProviderChoice?, targets: Set<String>, allSelected: Boolean = false): Boolean =
        current == choice && targets == conversations && (targets.isNotEmpty() || allSelected) && all == allSelected
}

internal data class RemoteHistorySelection(val scopeId: String, val captures: List<String>, val includesProtected: Boolean = false) {
    fun matches(currentScopeId: String?, currentTargets: List<String>, remaining: List<String>): Boolean =
        currentScopeId == scopeId && if (remaining.isEmpty()) captures == currentTargets && captures.isNotEmpty()
            else captures.containsAll(remaining)
}

internal data class RemoteMessageReviewStatus(
    val choice: AssistantProviderChoice,
    val configured: Boolean,
    val scope: AutomaticMessageAnalysisScope?,
    val active: Boolean,
)

internal data class RemoteMessageReviewActions(
    val status: suspend () -> RemoteMessageReviewStatus?,
    val grant: suspend (AssistantProviderChoice, Set<String>, Boolean, () -> Boolean) -> Boolean,
    val revoke: suspend () -> Boolean,
    val review: suspend (AutomaticMessageAnalysisScope, String, Boolean, () -> Boolean) -> ScopedMessageDispatchResult,
    val plan: suspend (AutomaticMessageAnalysisScope, Set<String>, Boolean, Boolean, () -> Boolean) -> HistoryReviewPlan?,
    val budget: (suspend (AssistantProviderChoice, () -> Boolean) -> RemoteMessageReviewBudget?)? = null,
    val loadJournal: (suspend () -> OwnerHistoryJournal?)? = null,
    val saveJournal: (suspend (OwnerHistoryJournal?) -> Boolean)? = null,
)

internal data class RemoteMessageReviewBudget(
    val status: CloudTeacherStatus,
    val checkedAtMillis: Long,
    val moneyOnly: Boolean,
)

private fun budgetMoney(microUsd: Long?): String = microUsd?.let {
    "\$" + java.math.BigDecimal.valueOf(it, 6).stripTrailingZeros().toPlainString()
} ?: "Unavailable"

@Composable
private fun MessageIntelligenceCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    NovaCompactCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun MessageIntelligenceDashboard(
    entries: List<WhatsUpConversationEntry>,
    canReview: () -> Boolean,
    remote: RemoteMessageReviewActions?,
    onBack: () -> Unit,
    showLocal: () -> Unit,
    showCloud: (LocalHistoryScope) -> Unit,
) {
    val coroutine = rememberCoroutineScope()
    val permitted by rememberUpdatedState(canReview)
    val currentRemote by rememberUpdatedState(remote)
    var status by remember { mutableStateOf<RemoteMessageReviewStatus?>(null) }
    var budget by remember { mutableStateOf<RemoteMessageReviewBudget?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var budgetAttempted by remember { mutableStateOf(false) }
    var revokeDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val retained = entries.sumOf { it.count }
    suspend fun refreshStatus() {
        status = currentRemote?.status?.invoke()?.takeIf { permitted() }
        loaded = true
    }
    suspend fun refreshBudget() {
        budget = null
        val choice = status?.choice ?: return
        val read = currentRemote?.budget ?: return
        if (status?.configured != true || !permitted()) return
        checking = true
        budgetAttempted = true
        try { budget = read(choice) { permitted() }?.takeIf { permitted() && status?.choice == choice } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { budget = null }
        finally { checking = false }
    }
    LaunchedEffect(remote) { refreshStatus(); refreshBudget() }
    val colors = MaterialTheme.colorScheme
    if (revokeDialog) {
        BackHandler { revokeDialog = false }
        Column(Modifier.fillMaxSize().padding(16.dp).testTag("whats-up-history-revoke-confirmation"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Turn off automatic analysis?", style = MaterialTheme.typography.headlineSmall)
            Text("This revokes future cloud consent. Saved results and previous reservations stay retained.")
            Button(enabled = canReview(), onClick = {
                revokeDialog = false
                coroutine.launch {
                    notice = if (permitted() && currentRemote?.revoke?.invoke() == true) "Automatic analysis turned off."
                        else "Unable to revoke. Check access and retry."
                    refreshStatus()
                }
            }) { Text("Turn off") }
            TextButton(onClick = { revokeDialog = false }) { Text("Cancel") }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("whats-up-intelligence-dashboard")) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Message Intelligence", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("Back") }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("whats-up-intelligence-dashboard-list"), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                MessageIntelligenceCard("Nova Brain") {
                    Text(retained.toString(), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("whats-up-intelligence-retained"))
                    Text("Retained captured messages", color = colors.onSurfaceVariant)
                    Text("Only available, authorised history is eligible for review.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                MessageIntelligenceCard("Automatic analysis") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (status?.active == true) "Enabled" else if (!loaded) "Checking consent…" else "Off",
                                style = MaterialTheme.typography.titleSmall)
                            Text("With explicit provider consent", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = status?.active == true, enabled = loaded && remote != null && canReview(),
                            onCheckedChange = { enable -> if (canReview()) {
                                if (enable) showCloud(LocalHistoryScope.ALL) else revokeDialog = true
                            } }, modifier = Modifier.testTag("whats-up-automatic-analysis-toggle"))
                    }
                    OutlinedButton(onClick = { showCloud(LocalHistoryScope.ALL) }, enabled = remote != null && canReview(),
                        modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-wizard")) { Text("Manage provider consent") }
                }
            }
            item {
                MessageIntelligenceCard("Historical analysis") {
                    Text("$retained listed messages · eligible totals checked before analysis", color = colors.onSurfaceVariant)
                    Button(onClick = { if (remote != null) showCloud(LocalHistoryScope.ALL) else showLocal() },
                        enabled = canReview(), modifier = Modifier.fillMaxWidth().testTag("whats-up-dashboard-analyse-all")) { Text("Analyse all messages") }
                    OutlinedButton(onClick = { if (remote != null) showCloud(LocalHistoryScope.CONVERSATIONS) else showLocal() },
                        enabled = canReview(), modifier = Modifier.fillMaxWidth()) { Text("Choose conversations") }
                    TextButton(onClick = showLocal, enabled = canReview(), modifier = Modifier.fillMaxWidth()) { Text("Review on this device · no API charge") }
                }
            }
            item {
                MessageIntelligenceCard("AI provider") {
                    Text(status?.choice?.provider?.title ?: if (loaded) "Unavailable" else "Checking…", style = MaterialTheme.typography.titleMedium)
                    Text(if (status?.configured == true) "Selected provider configured" else "Remote analysis not configured or unavailable",
                        color = colors.onSurfaceVariant)
                    status?.choice?.let { Text("Data recipients: ${it.provider.dataRecipients}", style = MaterialTheme.typography.bodySmall) }
                }
            }
            item {
                MessageIntelligenceCard("Spending ceiling") {
                    val server = budget?.status
                    Text(when {
                        checking -> "Checking authenticated budget…"
                        server?.hasBudget == true -> budgetMoney(server.monthlyLimit)
                        else -> "Unavailable"
                    }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("whats-up-spending-ceiling"))
                    Text("Configured monthly maximum (UTC)", color = colors.onSurfaceVariant)
                    if (server?.hasBudget == true) {
                        Text("Remaining monthly room: ${budgetMoney(server.monthlyRemaining)}")
                        Text("Reserved or uncertain exposure: ${budgetMoney(server.monthlyExposure)}")
                        Text(if (budget?.moneyOnly == true && server.canAnalyzeMoneyOnly) "Budget permits eligible requests, subject to server checks."
                            else "Budget-only analysis unavailable or paused.", style = MaterialTheme.typography.bodySmall)
                        budget?.let { Text("Checked ${DateFormat.getDateTimeInstance().format(Date(it.checkedAtMillis))}", style = MaterialTheme.typography.labelSmall) }
                    } else if (budgetAttempted && !checking) Text("Authenticated budget could not be verified.", color = colors.onSurfaceVariant)
                    Text("Server ledger, not confirmed provider billing. Status checks send no messages.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { if (permitted()) coroutine.launch { refreshStatus(); refreshBudget() } },
                        enabled = !checking && remote?.budget != null && canReview(), modifier = Modifier.fillMaxWidth()) { Text("Check spending status") }
                }
            }
            notice?.let { item { Text(it, modifier = Modifier.testTag("whats-up-dashboard-notice")) } }
        }
    }

}

private enum class CloudReviewTab { AUTOMATIC, HISTORY }

/** Exact conversation identity includes its account. Never substitute another conversation or
 * permit broad plan/journal results to become part of a thread-scoped historical request. */
internal fun exactHistoryCaptureIds(entries: List<WhatsUpConversationEntry>, conversation: String): Set<String> =
    entries.singleOrNull { it.stableId == conversation }?.sourceIds?.toSet().orEmpty()

internal fun exactHistoryPlan(plan: HistoryReviewPlan, ids: Set<String>): HistoryReviewPlan =
    HistoryReviewPlan(plan.statusById.filterKeys { it in ids })

internal fun exactHistoryQueueMatches(queue: List<String>, ids: Set<String>): Boolean =
    ids.isNotEmpty() && queue.isNotEmpty() && queue.all(ids::contains)


internal fun cloudHistoryRangePlan(plan: HistoryReviewPlan, entries: List<WhatsUpConversationEntry>,
    range: NovaAnalysisRange, today: LocalDate, zone: ZoneId, from: LocalDate?, to: LocalDate?): HistoryReviewPlan {
    if (range == NovaAnalysisRange.ALL) return plan
    val ids = range.rows(entries.flatMap { it.messages }.distinctBy { it.id }, emptySet(), today, zone, from, to).mapTo(hashSetOf()) { it.id }
    return HistoryReviewPlan(plan.statusById.filterKeys { it in ids })
}

@Composable
private fun <T> IntelligenceDropdown(value: T, choices: List<T>, label: (T) -> String,
    enabled: Boolean, tag: String, change: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Text(label(value), Modifier.weight(1f))
            Icon(Icons.Outlined.ExpandMore, "Choose")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false },
            properties = PopupProperties(focusable = false)) {
            choices.forEach { item -> DropdownMenuItem(text = { Text(label(item)) }, onClick = {
                open = false; change(item)
            }) }
        }
    }
}

@Composable
private fun IntelligenceScopeChoices(entries: List<WhatsUpConversationEntry>, target: LocalHistoryScope,
    selected: Set<String>, enabled: Boolean, change: (Set<String>) -> Unit) {
    if (target == LocalHistoryScope.SERVICES) {
        entries.mapNotNull { it.captureAccount }.distinct().forEach { account ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(account in selected, enabled = enabled, onCheckedChange = { change(if (it) selected + account else selected - account) })
                Text(when (account) { "MAIN_WHATSAPP" -> "WhatsApp"; "DUAL_MESSENGER" -> "WhatsApp FE"; "MESSENGER" -> "Messenger"; else -> account })
            }
        }
    } else if (target == LocalHistoryScope.CONVERSATIONS) {
        // Independent selection list has a bounded viewport on the cover display.
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
            items(entries, key = { it.stableId }) { entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(entry.stableId in selected, enabled = enabled,
                        onCheckedChange = { change(if (it) selected + entry.stableId else selected - entry.stableId) })
                    Text(entry.title, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun WhatsUpCloudReviewWizard(
    entries: List<WhatsUpConversationEntry>,
    canReview: () -> Boolean,
    remote: RemoteMessageReviewActions,
    initialTarget: LocalHistoryScope,
    startOnHistory: Boolean,
    exactConversation: String? = null,
    onBack: () -> Unit,
    showLocal: (Boolean) -> Unit,
) {
    val coroutine = rememberCoroutineScope()
    val latestCanReview by rememberUpdatedState(canReview)
    val latestRemote by rememberUpdatedState(remote)
    val colors = MaterialTheme.colorScheme
    var tab by remember { mutableStateOf(if (startOnHistory) CloudReviewTab.HISTORY else CloudReviewTab.AUTOMATIC) }
    var current by remember { mutableStateOf<RemoteMessageReviewStatus?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var budget by remember { mutableStateOf<RemoteMessageReviewBudget?>(null) }
    var checkingBudget by remember { mutableStateOf(false) }
    var budgetReadGeneration by remember { mutableLongStateOf(0L) }
    var updating by remember { mutableStateOf(false) }
    // Draft selection is NOT the saved grant. History has its own independent selection.
    var grantTarget by remember { mutableStateOf(initialTarget) }
    var grantSelected by remember { mutableStateOf(emptySet<String>()) }
    var grantFuture by remember { mutableStateOf(false) }
    var grantConsent by remember { mutableStateOf<RemoteGrantSelection?>(null) }
    var historyTarget by remember { mutableStateOf(initialTarget) }
    var historySelected by remember(exactConversation) { mutableStateOf(setOfNotNull(exactConversation)) }
    var historyRange by remember { mutableStateOf(NovaAnalysisRange.ALL) }
    var historyFrom by remember { mutableStateOf<LocalDate?>(null) }
    var historyTo by remember { mutableStateOf<LocalDate?>(null) }
    var datePickerOpen by remember { mutableStateOf(false) }
    var historyConsent by remember { mutableStateOf<RemoteHistorySelection?>(null) }
    var includeProtected by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<HistoryReviewPlan?>(null) }
    var planLoading by remember { mutableStateOf(false) }
    var planRefresh by remember { mutableIntStateOf(0) }
    var resumeRefresh by remember { mutableIntStateOf(0) }
    var run by remember { mutableStateOf<AtomicBoolean?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var total by remember { mutableIntStateOf(0) }
    var saved by remember { mutableIntStateOf(0) }
    var skipped by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableIntStateOf(0) }
    var unconfirmed by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var grantDetails by remember { mutableStateOf(false) }
    var budgetDetails by remember { mutableStateOf(false) }
    var eligibilityDetails by remember { mutableStateOf(false) }
    var historyDetails by remember { mutableStateOf(false) }
    var journalReady by remember { mutableStateOf(remote.loadJournal == null) }
    var journalElsewhere by remember { mutableStateOf(false) }
    var inFlight by remember { mutableStateOf(false) }
    var consecutiveUnconfirmed by remember { mutableIntStateOf(0) }
    var showProgress by remember { mutableStateOf(false) }
    var keepAwake by remember { mutableStateOf(true) }
    var pauseRequested by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    var activeElapsed by remember { mutableLongStateOf(0L) }
    var runChecked by remember { mutableIntStateOf(0) }
    val running = run != null
    val busy = updating || running || stopping || !journalReady || journalElsewhere
    val activeScope = current?.scope?.takeIf { current?.active == true }
    val choice = current?.choice
    fun targets(target: LocalHistoryScope, selected: Set<String>) = entries.filter { entry -> when (target) {
        LocalHistoryScope.ALL -> true
        LocalHistoryScope.SERVICES -> entry.captureAccount?.let { it in selected } == true
        LocalHistoryScope.CONVERSATIONS -> entry.stableId in selected
    } }.mapTo(linkedSetOf()) { it.stableId }
    val grantTargets = targets(grantTarget, grantSelected)
    val allFuture = grantTarget == LocalHistoryScope.ALL && grantFuture
    val exactIds = exactConversation?.let { exactHistoryCaptureIds(entries, it) }
    val latestExactIds by rememberUpdatedState(exactIds)
    val historyTargetsByConversation = if (exactConversation == null) targets(historyTarget, historySelected)
        else if (exactIds?.isNotEmpty() == true) setOf(exactConversation) else emptySet()
    fun captureInScope(id: String) = latestExactIds?.contains(id) ?: true
    val historyTargets = plan?.pending.orEmpty().filter { captureInScope(it) }
    val grantConfirmed = grantConsent?.matches(choice, grantTargets, allFuture) == true
    val historyConfirmed = historyConsent?.includesProtected == includeProtected &&
        historyConsent?.matches(activeScope?.id, historyTargets, queue) == true &&
        queue.all { captureInScope(it) }

    suspend fun refresh() {
        // A status read is not a grant. Retire stale status on failure or loss of access.
        val previousChoice = current?.choice
        current = try {
            if (!latestCanReview()) null else latestRemote.status().takeIf { latestCanReview() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        if (previousChoice != current?.choice || current?.configured != true) {
            budgetReadGeneration++
            budget = null
            checkingBudget = false
        }
        loaded = true
    }
    suspend fun refreshBudget() {
        val expected = current?.choice ?: return
        val read = latestRemote.budget ?: return
        if (current?.configured != true || !latestCanReview()) return
        val generation = ++budgetReadGeneration
        checkingBudget = true
        try {
            val result = read(expected) { latestCanReview() && current?.choice == expected }
            if (generation == budgetReadGeneration && latestCanReview() && current?.choice == expected &&
                current?.configured == true && result != null) budget = result
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Retain last verified timestamp for unchanged provider. */ }
        finally { if (generation == budgetReadGeneration) checkingBudget = false }
    }
    suspend fun restoreJournal() {
        if (journalReady) return
        try {
            if (!latestCanReview()) {
                notice = "Saved review status is unavailable. Unlock and retry."
                return
            }
            val journal = latestRemote.loadJournal?.invoke()
            if (!latestCanReview()) {
                notice = "Saved review status is unavailable. Unlock and retry."
                return
            }
            if (journal != null) {
                if (exactConversation != null && journal.queue.isNotEmpty() &&
                    (!exactHistoryQueueMatches(journal.queue, latestExactIds.orEmpty()) ||
                        current?.scope?.id != journal.scopeId || current?.active != true)) {
                    // A narrow entry cannot discard or restore another conversation's queue.
                    journalElsewhere = true
                    notice = "Another historical review is paused. Open Message Intelligence from Settings to resume or stop it."
                } else if (exactConversation == null || journal.queue.isNotEmpty()) {
                    queue = journal.queue
                    total = journal.total
                    saved = journal.saved; skipped = journal.skipped; unavailable = journal.unavailable; unconfirmed = journal.unconfirmed
                    includeProtected = journal.includesProtected
                    inFlight = journal.inFlight
                    consecutiveUnconfirmed = journal.consecutiveUnconfirmed
                    // Restore only the original exact captured approval. Never manufacture a
                    // replacement approval from the current provider or a fresh scope.
                    historyConsent = RemoteHistorySelection(journal.scopeId, journal.queue, journal.includesProtected)
                    tab = CloudReviewTab.HISTORY
                    notice = when {
                        queue.isEmpty() -> "Historical review finished."
                        current?.scope?.id == journal.scopeId && current?.active == true ->
                            "Paused · exact queue restored. Resume to recheck permission and eligibility."
                        else -> "Paused · original consent is unavailable. Stop the saved review or restore access to its original scope. Nothing was submitted."
                    }
                    showProgress = true
                }
            } else {
                notice = null
            }
            journalReady = true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            notice = "Saved review progress unavailable. Retry saved review after unlocking."
            journalReady = false
        }
    }

    suspend fun refreshReadiness() {
        refresh()
        restoreJournal()
        // Recheck even when scope identity has not changed; an interrupted plan may be null.
        planRefresh++
    }

    fun retryReadiness() {
        // Not blocked by !journalReady or absent consent: this is the recovery path.
        if (updating || running || stopping || !latestCanReview()) return
        updating = true
        coroutine.launch {
            try { refreshReadiness() }
            finally { updating = false }
        }
    }

    LaunchedEffect(Unit) {
        updating = true
        try { refreshReadiness() }
        finally { updating = false }
        refreshBudget()
    }
    LaunchedEffect(resumeRefresh) {
        if (resumeRefresh != 0) retryReadiness()
    }
    val planIdentity = listOf(activeScope?.id, current?.choice, historyTargetsByConversation, historyTarget,
        includeProtected, historyRange, historyFrom, historyTo, planRefresh, exactIds, running, updating,
        journalReady, journalElsewhere)
    val latestPlanIdentity by rememberUpdatedState(planIdentity)
    LaunchedEffect(planIdentity) {
        val expectedIdentity = planIdentity
        plan = null
        planLoading = false
        if (running || updating || !journalReady || journalElsewhere || !latestCanReview()) return@LaunchedEffect
        val scope = activeScope ?: return@LaunchedEffect
        if (exactConversation != null && exactIds.isNullOrEmpty()) return@LaunchedEffect
        if (historyRange == NovaAnalysisRange.CUSTOM &&
            !NovaCapturedDateRangePolicy.valid(historyFrom, historyTo, LocalDate.now())) return@LaunchedEffect
        planLoading = true
        try {
            val exact = latestRemote.plan(scope, historyTargetsByConversation,
                exactConversation == null && historyTarget == LocalHistoryScope.ALL, includeProtected) {
                    latestCanReview() && latestPlanIdentity == expectedIdentity &&
                        (exactConversation == null || !latestExactIds.isNullOrEmpty())
                }
            currentCoroutineContext().ensureActive()
            if (latestCanReview() && latestPlanIdentity == expectedIdentity && current?.active == true &&
                current?.scope?.id == scope.id && run == null && !updating && journalReady && !journalElsewhere) plan = exact?.let {
                val scoped = latestExactIds?.let { ids -> exactHistoryPlan(it, ids) } ?: it
                cloudHistoryRangePlan(scoped, entries, historyRange, LocalDate.now(), ZoneId.systemDefault(), historyFrom, historyTo)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { if (latestPlanIdentity == expectedIdentity) plan = null }
        finally { if (latestPlanIdentity == expectedIdentity) planLoading = false }
    }
    LaunchedEffect(activeScope?.id) {
        val expires = activeScope?.takeUnless { it.persistentBudgetOnly }?.expiresAtMillis ?: return@LaunchedEffect
        kotlinx.coroutines.delay((expires - System.currentTimeMillis()).coerceAtLeast(0L))
        refresh()
    }
    val currentLease by rememberUpdatedState(run)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun reviewForeground() =
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && latestCanReview()
    fun pauseHistory(reason: String? = null) {
        pauseRequested = true
        run?.set(false)
        if (run != null && reason != null) notice = reason
    }
    DisposableEffect(lifecycle) {
        var hasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasPaused) {
                hasPaused = false
                resumeRefresh++
            }
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP ||
                event == Lifecycle.Event.ON_DESTROY) {
                hasPaused = true
                pauseRequested = true
                if (currentLease?.getAndSet(false) == true)
                    notice = "Paused · review no longer in the foreground. Progress retained."
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); currentLease?.set(false) }
    }
    // Retire the lease independently of a slow provider response. Keep-screen-on
    // is released by the progress effect as soon as pauseRequested changes.
    LaunchedEffect(run, lifecycle) {
        val lease = run ?: return@LaunchedEffect
        while (lease.get()) {
            if (!reviewForeground()) {
                pauseHistory("Paused · review access unavailable. Unlock and resume to recheck eligibility.")
                break
            }
            kotlinx.coroutines.delay(250)
        }
    }
    fun backFromProgress() {
        pauseHistory("Pausing safely · waiting for the current request to settle. Saved progress is retained.")
        showProgress = false
        // If no request is settling, check status now. The run's finally path
        // checks status and releases the queue only after its durable acknowledgement.
        if (!running) retryReadiness()
    }
    BackHandler {
        if (datePickerOpen) datePickerOpen = false
        else if (showProgress) backFromProgress()
        else { pauseHistory(); onBack() }
    }

    fun resetHistorySelection() {
        historyConsent = null
        plan = null
        queue = emptyList()
        total = 0
        saved = 0; skipped = 0; unavailable = 0; unconfirmed = 0
        inFlight = false; consecutiveUnconfirmed = 0
        notice = null
    }

    suspend fun persistHistory(scopeId: String): Boolean {
        val write = latestRemote.saveJournal ?: return true // legacy synthetic test adapter
        return write(OwnerHistoryJournal(scopeId, queue, total, saved, skipped, unavailable, unconfirmed,
            includeProtected, inFlight, consecutiveUnconfirmed))
    }

    suspend fun clearStoppedHistory() {
        val cleared = try {
            latestRemote.saveJournal?.invoke(null) != false
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        if (cleared) {
            resetHistorySelection()
            showProgress = false
            planRefresh++
        } else notice = "Could not stop the saved queue. Unlock and try again. No further messages submitted."
    }

    fun stopHistory() {
        if (journalElsewhere || stopping || !journalReady || !latestCanReview() ||
            (exactConversation != null && queue.isNotEmpty() && !historyConfirmed)) return
        stopping = true
        pauseHistory()
        if (run == null) coroutine.launch {
            try { clearStoppedHistory() } finally { stopping = false }
        }
    }

    fun startHistory() {
        val scope = activeScope ?: return
        if (!reviewForeground() || busy || !historyConfirmed) return
        if (queue.isEmpty()) {
            queue = historyConsent?.captures.orEmpty()
            total = queue.size
            saved = 0; skipped = 0; unavailable = 0; unconfirmed = 0
            inFlight = false; consecutiveUnconfirmed = 0
        }
        if (queue.isEmpty() || queue.any { !captureInScope(it) }) return
        val lease = AtomicBoolean(true)
        val approvedProtected = historyConsent?.includesProtected == true
        run = lease
        pauseRequested = false
        showProgress = true
        activeElapsed = 0L
        runChecked = 0
        notice = null
        coroutine.launch {
            val started = SystemClock.elapsedRealtime()
            try {
                if (!persistHistory(scope.id)) { notice = "Could not save the exact review queue. Nothing submitted."; return@launch }
                // A crash or lock may have interrupted the local acknowledgement. Consult the encrypted receipt inventory
                // before retrying; only READY can re-enter the dispatcher, which independently claims under its own lock.
                if (inFlight && queue.isNotEmpty()) {
                    val inventory = latestRemote.plan(scope, if (exactConversation == null) emptySet() else historyTargetsByConversation, exactConversation == null, approvedProtected) {
                        lease.get() && reviewForeground() && captureInScope(queue.first())
                    }
                    if (inventory == null) { notice = "Paused · could not reconcile the previous request."; return@launch }
                    val status = inventory.statusById[queue.first()]
                    when (status) {
                        HistoryCaptureStatus.READY -> Unit
                        HistoryCaptureStatus.SAVED -> { saved++; queue = queue.drop(1); consecutiveUnconfirmed = 0 }
                        HistoryCaptureStatus.CLAIMED -> { unconfirmed++; queue = queue.drop(1); consecutiveUnconfirmed++ }
                        else -> { skipped++; queue = queue.drop(1) }
                    }
                    inFlight = false; unavailable = 0
                    if (!persistHistory(scope.id)) { notice = "Paused · could not save reconciliation."; return@launch }
                }
                // A deliberate Resume begins a new run; it does not retry any claimed capture.
                consecutiveUnconfirmed = 0
                while (queue.isNotEmpty() && lease.get() && reviewForeground() && captureInScope(queue.first())) {
                    inFlight = true
                    if (!persistHistory(scope.id)) { notice = "Paused · could not save in-flight state."; break }
                    val capture = queue.first()
                    val result = latestRemote.review(scope, capture, approvedProtected) {
                        lease.get() && reviewForeground() && captureInScope(capture)
                    }
                    val outcome = result.outcome
                    when (outcome) {
                        ScopedMessageDispatchOutcome.SAVED -> saved++
                        ScopedMessageDispatchOutcome.NOT_ELIGIBLE -> skipped++
                        ScopedMessageDispatchOutcome.UNAVAILABLE -> unavailable = 1
                        ScopedMessageDispatchOutcome.UNCONFIRMED -> unconfirmed++
                    }
                    val decision = historyDispatchDecision(outcome, consecutiveUnconfirmed, result.pauseForProvider)
                    consecutiveUnconfirmed = decision.consecutiveUnconfirmed
                    if (decision.advance) { queue = queue.drop(1); unavailable = 0; runChecked++ }
                    inFlight = false
                    activeElapsed = SystemClock.elapsedRealtime() - started
                    if (!persistHistory(scope.id)) { notice = "Paused · the last acknowledgement needs reconciliation after unlock."; break }
                    if (decision.pause) {
                        notice = (result.explanation ?: "Review paused. Check your provider and configured spending.") + " Claimed captures will not be charged again."
                        break
                    }
                }
                if (queue.isEmpty() && notice == null) notice = if (skipped + unconfirmed == 0) "Eligible historical queue completed."
                    else "Eligible queue checked: $skipped skipped · $unconfirmed unconfirmed. Claimed requests are not retried."
                else if (notice == null || notice?.startsWith("Pausing safely") == true) notice = "Paused. Saved results and spent reservations are retained."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { notice = "Historical review unavailable. Saved queue retained." }
            finally {
                lease.set(false)
                // Keep the UI busy until Stop's durable journal clear has resolved.
                // A failed clear neither discards progress nor permits a concurrent resume.
                try {
                    if (stopping) clearStoppedHistory()
                    refresh()
                } finally {
                    run = null
                    stopping = false
                    planRefresh++
                }
                if (queue.isEmpty()) historyConsent = null
                if (reviewForeground()) refreshBudget()
            }
        }
    }

    if (showProgress && total > 0) {
        val view = LocalView.current
        DisposableEffect(view, running, keepAwake, pauseRequested) {
            val previous = view.keepScreenOn
            if (running && keepAwake && !pauseRequested && reviewForeground()) view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        val processed = (total - queue.size).coerceIn(0, total)
        val percentage = (100L * processed / total).toInt()
        val eta = if (runChecked >= 3 && running && activeElapsed > 0) {
            val seconds = activeElapsed / 1000.0 / runChecked * queue.size
            if (seconds < 60) "About ${seconds.toInt()} sec" else "About ${kotlin.math.ceil(seconds / 60).toInt()} min"
        } else if (running) "Calculating…" else if (queue.isEmpty()) "Complete" else "Available when resumed"
        // The protected reader deliberately locks whenever its Activity loses
        // window focus. A platform Dialog steals that focus even inside the
        // same app, cancelling the foreground lease the instant analysis starts.
        // Render this page inside the existing authenticated Activity instead.
        Column(Modifier.fillMaxSize().novaScene().padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("whats-up-history-progress-modal"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::backFromProgress, modifier = Modifier.testTag("whats-up-history-progress-back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (queue.isEmpty()) "Analysis finished" else "Analysing messages",
                        style = MaterialTheme.typography.titleLarge)
                    Text(choice?.provider?.title ?: "Provider unavailable",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = .65f))) {
                    Text(if (running && pauseRequested) "Pausing safely…" else if (running) "Running" else if (queue.isEmpty()) "Completed" else "Paused",
                        Modifier.padding(horizontal = 12.dp, vertical = 5.dp).testTag("whats-up-history-progress-status"),
                        style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
                AnalysisProgressSummary(processed, total, queue.size, percentage)
                AnalysisProgressMetrics(saved, skipped, unavailable, unconfirmed)
                if (unavailable > 0 && queue.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    Text("Unavailable pending item is still in the queue.", style = MaterialTheme.typography.bodySmall)
                }
                NovaCompactCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val status = budget?.status
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(26.dp), tint = colors.primary)
                            Column(Modifier.weight(1f)) {
                                Text(when {
                                    checkingBudget -> "Checking spending allowance…"
                                    status?.hasBudget == true && status.monthlyRemaining != null -> "${budgetMoney(status.monthlyRemaining)} remaining"
                                    else -> "Spending allowance unavailable"
                                }, style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.testTag("whats-up-history-progress-budget"))
                                if (!checkingBudget && status?.hasBudget == true && status.monthlyLimit != null)
                                    Text("${budgetMoney(status.monthlyLimit)} ceiling (last checked)", style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant)
                                budget?.let { Text("Checked ${DateFormat.getDateTimeInstance().format(Date(it.checkedAtMillis))}",
                                    style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.Schedule, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
                            Text("Estimated time left · $eta", style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("whats-up-history-progress-eta"))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Keep screen awake during review", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Switch(keepAwake, onCheckedChange = { keepAwake = it },
                        modifier = Modifier.testTag("whats-up-history-progress-keep-awake"))
                }
                NovaCompactStatus("Protected analysis session",
                    "No completed or unconfirmed claims are resubmitted. Leaving the reader or its security timeout pauses review.",
                    Icons.Outlined.Lock)
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (queue.isNotEmpty()) OutlinedButton(onClick = ::stopHistory, enabled = !stopping && canReview() &&
                    (exactConversation == null || historyConfirmed),
                    modifier = Modifier.weight(1f)) { Text("Stop") }
                Button(onClick = { if (running) pauseHistory() else if (queue.isEmpty()) showProgress = false else startHistory() },
                    enabled = !stopping && (!pauseRequested || !running) && (running || queue.isEmpty() || !busy && historyConfirmed && canReview()),
                    modifier = Modifier.weight(1f)) {
                    Text(if (running) "Pause" else if (queue.isEmpty()) "Done" else "Resume")
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().novaScene().padding(horizontal = 12.dp).testTag("whats-up-cloud-review"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { pauseHistory(); onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(if (exactConversation == null) "Message Intelligence" else "Review this conversation", style = MaterialTheme.typography.titleLarge)
                Text(if (exactConversation != null || tab == CloudReviewTab.HISTORY) "Historical review" else "Automatic analysis",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(choice?.provider?.title ?: if (loaded) "Provider unavailable" else "Checking provider…",
                    color = if (current?.configured == true) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        if (exactConversation == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(CloudReviewTab.AUTOMATIC to "Automatic", CloudReviewTab.HISTORY to "Cloud history").forEach { (value, title) ->
                val tabModifier = Modifier.weight(1f).testTag(
                    if (value == CloudReviewTab.AUTOMATIC) "whats-up-intelligence-tab-automatic" else "whats-up-intelligence-tab-history")
                if (tab == value) Button(onClick = {}, modifier = tabModifier,
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text(title, style = MaterialTheme.typography.labelMedium) }
                else OutlinedButton(onClick = { tab = value }, enabled = !updating && !running && !stopping, modifier = tabModifier,
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text(title, style = MaterialTheme.typography.labelMedium) }
            }
            OutlinedButton(onClick = { showLocal(tab == CloudReviewTab.HISTORY) }, enabled = !busy && canReview(),
                modifier = Modifier.weight(1f).testTag("whats-up-intelligence-tab-local"),
                contentPadding = PaddingValues(horizontal = 4.dp)) { Text("On-device", style = MaterialTheme.typography.labelMedium) }
        }
        if (datePickerOpen) {
            NovaCapturedDatePicker(historyFrom, historyTo, onApply = { from, to ->
                if (latestCanReview() && NovaCapturedDateRangePolicy.valid(from, to, LocalDate.now())) {
                    historyFrom = from; historyTo = to; resetHistorySelection()
                }
                datePickerOpen = false
            }, onCancel = { datePickerOpen = false })
            return@Column
        }
        LazyColumn(Modifier.weight(1f).testTag("whats-up-cloud-review-list"),
            verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (tab == CloudReviewTab.AUTOMATIC) {
                item {
                    NovaCompactCard {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (activeScope != null) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                                null, Modifier.size(22.dp), tint = if (activeScope != null) colors.primary else colors.tertiary)
                            Text(when {
                                !loaded -> "Checking consent…"
                                activeScope != null -> "Consent active"
                                current?.configured != true -> "Consent not ready"
                                else -> "Consent required"
                            }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        }
                        Text(when {
                            !loaded -> "Checking saved consent…"
                            current == null -> "Consent unavailable. Unlock and check connection."
                            activeScope?.allConversations == true -> "All authorised current and future conversations"
                            activeScope != null -> "${activeScope.conversationIds.size} authorised conversations"
                            current?.scope != null -> "Inactive · access or provider changed"
                            else -> "Off · explicit consent required"
                        }, Modifier.testTag("whats-up-cloud-consent-status"), style = MaterialTheme.typography.bodyMedium)
                        if (activeScope == null) {
                            Text("Check provider connection and review permission.", style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                        }
                        OutlinedButton(enabled = !updating && !running && !stopping && !checkingBudget && canReview(), onClick = {
                            updating = true
                            coroutine.launch {
                                try {
                                    if (latestCanReview()) refreshReadiness()
                                } catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { notice = "Provider connection status unavailable. Check access and retry." }
                                finally { updating = false }
                                refreshBudget()
                            }
                        }, modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-check-connection")) {
                            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Check connection")
                        }
                        if (activeScope != null && !activeScope.includeUnflaggedLowContext) {
                            Text("Earlier consent excludes unflagged messages hidden from previews. Save fresh consent to expand coverage.",
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (current?.scope != null) OutlinedButton(enabled = !busy && canReview(), onClick = {
                            updating = true
                            coroutine.launch {
                                try {
                                    val revoked = latestRemote.revoke()
                                    if (queue.isEmpty()) resetHistorySelection()
                                    grantConsent = null; refresh()
                                    notice = if (revoked) "Consent revoked. Saved results and reservations retained."
                                        else "Could not revoke. Reopen settings and try again." 
                                } finally { updating = false }
                            }
                        }, modifier = Modifier.testTag("whats-up-cloud-revoke")) { Text("Revoke") }
                        }
                    }
                }
                item {
                    MessageIntelligenceCard("Analysis scope") {
                        val grantEditable = !busy && queue.isEmpty() && canReview()
                        if (queue.isNotEmpty()) Text("Stop or finish the saved historical review before replacing its consent. Revocation remains available.", style = MaterialTheme.typography.bodySmall)
                        IntelligenceDropdown(grantTarget, LocalHistoryScope.entries, { target -> when (target) {
                            LocalHistoryScope.ALL -> "All conversations"
                            LocalHistoryScope.SERVICES -> "Specific messaging services"
                            LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                        } }, grantEditable, "whats-up-cloud-draft-scope") {
                            grantTarget = it; grantSelected = emptySet(); grantFuture = false; grantConsent = null
                        }
                        IntelligenceScopeChoices(entries, grantTarget, grantSelected, grantEditable) { grantSelected = it; grantConsent = null }
                        Text("${grantTargets.size} selected · draft, not saved consent", Modifier.testTag("whats-up-cloud-target-count"),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        if (grantTarget == LocalHistoryScope.ALL) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Current + future conversations", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(grantFuture, enabled = grantEditable, onCheckedChange = { grantFuture = it; grantConsent = null },
                                modifier = Modifier.testTag("whats-up-cloud-grant-future"))
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(grantConfirmed, enabled = grantEditable && current?.configured == true, onCheckedChange = { checked ->
                                grantConsent = choice?.takeIf { checked }?.let { RemoteGrantSelection(it, grantTargets.toSet(), allFuture) }
                            }, modifier = Modifier.testTag("whats-up-cloud-grant-consent"))
                            Column {
                                Text("Allow eligible new messages and up to 3 earlier messages as context", style = MaterialTheme.typography.bodyMedium)
                                Text("Includes eligible unflagged low-context messages hidden from previews. Held, protected, concealed, paused and sensitive messages excluded.",
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                        TextButton(onClick = { grantDetails = !grantDetails }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (grantDetails) "Hide full consent details" else "View data sharing details", modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.ExpandMore, null)
                        }
                        if (grantDetails) {
                            Text("Send eligible new messages to ${choice?.provider?.dataRecipients ?: "the selected provider"} in the saved scope, including up to three earlier eligible captures after consent. " +
                                "Only the selected scope is authorised; all future conversations require the explicit switch. Historical review needs separate consent. " +
                                "The encrypted queue can wait while locked; submission resumes only when unlocked and connected. Consent persists until revoked or provider/capture access changes. " +
                                "The gateway checks the configured spending ceiling on every request; no NovaOS request quota. Cached results and previous reservations remain after revocation. " +
                                "Revocation cannot recall data already sent. AI interpretations may be wrong; protection decisions stay unchanged.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (current?.configured != true) Text("Cloud consent needs a configured remote provider with permission to review, an authenticated private reader and capture access. Test Edition cannot submit.",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Shares only the authorised scope with ${choice?.provider?.dataRecipients ?: "selected provider"} within your spending cap until revoke.", style = MaterialTheme.typography.labelSmall)
                        Button(enabled = grantEditable && grantConfirmed && current?.configured == true && (grantTargets.isNotEmpty() || allFuture),
                            onClick = {
                                if (queue.isNotEmpty() || !latestCanReview()) return@Button
                                val expected = choice ?: return@Button
                                val ids = grantTargets.toSet()
                                val all = allFuture
                                val lease = AtomicBoolean(true)
                                updating = true
                                coroutine.launch {
                                    try {
                                        notice = if (latestRemote.grant(expected, ids, all) { lease.get() && latestCanReview() })
                                            "Cloud scope saved. Eligible new captures may now be submitted."
                                        else "Consent could not be saved; provider or access may have changed."
                                        grantConsent = null; resetHistorySelection(); refresh()
                                    } finally { lease.set(false); updating = false }
                                }
                            }, modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-grant")) { Text("Save consent") }
                        if (current?.configured != true) Text("Disabled – consent not ready.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            } else {
                item {
                    MessageIntelligenceCard("Historical review") {
                        Text(if (plan == null) "${if (exactConversation == null) entries.sumOf { it.count } else exactIds?.size ?: 0} listed"
                            else "${plan!!.statusById.size} retained",
                            style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("whats-up-intelligence-retained"))
                        if (!journalReady) {
                            Text(if (updating) "Restoring saved review…" else "Saved review status unavailable. Retry without starting an analysis.",
                                Modifier.testTag("whats-up-history-journal-readiness"), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = ::retryReadiness, enabled = !updating && !running && !stopping && canReview(),
                                modifier = Modifier.testTag("whats-up-history-retry-journal")) { Text("Retry saved review") }
                        }
                        if (journalElsewhere) Text("A different historical review is paused. Return to Message Intelligence settings.",
                            style = MaterialTheme.typography.bodySmall)
                        if (activeScope == null) Text(if (exactConversation == null) "Save provider consent in Automatic first. No messages submitted."
                            else "Save provider consent for this conversation in Message Intelligence settings. No messages submitted.", style = MaterialTheme.typography.bodySmall)
                        else if (exactConversation != null && exactIds.isNullOrEmpty()) Text("Conversation unavailable. No messages submitted.", style = MaterialTheme.typography.bodySmall)
                        else if (planLoading) Text("Checking retained archive…", style = MaterialTheme.typography.bodySmall)
                        else if (plan == null) Text("Eligibility unavailable. Refresh and check access.", style = MaterialTheme.typography.bodySmall)
                        if (queue.isNotEmpty() && !journalElsewhere) {
                            val processed = (total - queue.size).coerceIn(0, total)
                            HorizontalDivider()
                            Text(when {
                                stopping -> "Stopping safely…"
                                running && pauseRequested -> "Pausing safely · waiting for the current request…"
                                running -> "Analysing messages"
                                else -> "Paused · ${queue.size} remaining"
                            }, Modifier.testTag("whats-up-history-queue-readiness"), style = MaterialTheme.typography.titleMedium)
                            Text("$processed of $total checked · $saved saved · $skipped skipped · $unavailable unavailable · $unconfirmed unconfirmed",
                                Modifier.testTag("whats-up-cloud-history-progress"), style = MaterialTheme.typography.bodySmall)
                            if (!running && !historyConfirmed) Text("Original consent unavailable or changed. You can stop this saved review; no new request will run.",
                                style = MaterialTheme.typography.bodySmall)
                            if (running) OutlinedButton(onClick = { pauseHistory() }, enabled = !pauseRequested && !stopping,
                                modifier = Modifier.fillMaxWidth()) { Text("Pause") }
                            else Button(enabled = !busy && canReview() && activeScope != null && historyConfirmed,
                                onClick = ::startHistory, modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-history-start")) { Text("Resume analysis") }
                            TextButton(onClick = ::stopHistory, enabled = !running && !stopping && journalReady && canReview() && (exactConversation == null || historyConfirmed),
                                modifier = Modifier.testTag("whats-up-history-stop-remaining")) { Text("Stop remaining review") }
                            TextButton(onClick = { showProgress = true }) { Text("View progress") }
                            HorizontalDivider()
                        }
                        val counts = plan?.counts
                        if (counts != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column { Text((counts[HistoryCaptureStatus.READY] ?: 0).toString(), style = MaterialTheme.typography.titleMedium); Text("Ready") }
                                Column { Text((counts[HistoryCaptureStatus.SAVED] ?: 0).toString(), style = MaterialTheme.typography.titleMedium); Text("Analysed") }
                                Column { Text((counts[HistoryCaptureStatus.OUTSIDE_SCOPE] ?: 0).toString(), style = MaterialTheme.typography.titleMedium); Text("Outside consent") }
                            }
                            TextButton(onClick = { eligibilityDetails = !eligibilityDetails }) { Text(if (eligibilityDetails) "Hide eligibility details" else "Eligibility details") }
                            if (eligibilityDetails || exactConversation != null) counts.filterKeys { it != HistoryCaptureStatus.READY }.forEach { (reason, count) ->
                                Text("$count · ${reason.label}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item {
                    MessageIntelligenceCard("Review scope") {
                        val adjustable = !busy && queue.isEmpty() && canReview() && (exactConversation == null || !exactIds.isNullOrEmpty())
                        if (exactConversation != null) {
                            Text("This conversation only", Modifier.testTag("whats-up-history-exact-conversation"),
                                style = MaterialTheme.typography.labelMedium)
                            if (journalElsewhere) Text("An existing paused review must be finished or stopped in Message Intelligence settings first.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (exactConversation == null) {
                            IntelligenceDropdown(historyTarget, LocalHistoryScope.entries, { target -> when (target) {
                                LocalHistoryScope.ALL -> "All authorised conversations"
                                LocalHistoryScope.SERVICES -> "Specific messaging services"
                                LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                            } }, adjustable, "whats-up-history-scope") {
                                historyTarget = it; historySelected = emptySet(); resetHistorySelection()
                            }
                            IntelligenceScopeChoices(entries, historyTarget, historySelected, adjustable) { historySelected = it; resetHistorySelection() }
                        }
                        IntelligenceDropdown(historyRange, NovaAnalysisRange.entries.filter { it != NovaAnalysisRange.RECENT && it != NovaAnalysisRange.SELECTED },
                            { it.label }, adjustable, "whats-up-history-range") { historyRange = it; resetHistorySelection() }
                        if (historyRange == NovaAnalysisRange.CUSTOM) OutlinedButton(onClick = { datePickerOpen = true }, enabled = adjustable) {
                            Text(if (historyFrom == null || historyTo == null) "Choose dates"
                                else "${NovaCapturedDateRangePolicy.label(historyFrom)} – ${NovaCapturedDateRangePolicy.label(historyTo)}")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Refresh eligibility", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                            IconButton(enabled = !updating && !running && !stopping && canReview(), onClick = ::retryReadiness,
                                modifier = Modifier.testTag("whats-up-history-refresh-eligibility")) { Icon(Icons.Outlined.Refresh, "Refresh eligibility") }
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(includeProtected, enabled = adjustable, onCheckedChange = { includeProtected = it; resetHistorySelection() },
                                modifier = Modifier.testTag("whats-up-cloud-protected-history-consent"))
                            Column {
                                Text("Include eligible hidden captures", style = MaterialTheme.typography.bodyMedium)
                                Text("Held, cooling, concealed, paused, incomplete and sensitive messages remain excluded.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(historyConfirmed, enabled = adjustable && activeScope != null && plan != null && historyTargets.isNotEmpty() && canReview(),
                                onCheckedChange = { checked ->
                                    historyConsent = activeScope?.takeIf { checked }?.let { RemoteHistorySelection(it.id, historyTargets.toList(), includeProtected) }
                                }, modifier = Modifier.testTag("whats-up-cloud-history-consent"))
                            Column {
                                Text("Allow this selected history to be analysed within my spending cap", style = MaterialTheme.typography.bodyMedium)
                                Text("Up to 3 earlier authorised messages may be included. Recipient: ${choice?.provider?.dataRecipients ?: "selected provider"}.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        TextButton(onClick = { historyDetails = !historyDetails }) { Text(if (historyDetails) "Hide exact scope & data sharing" else "Review exact scope & data sharing") }
                        val eligibilitySummary = when {
                            queue.isNotEmpty() -> "${queue.size} captures remain in the exact saved queue. "
                            plan == null -> "Eligibility unavailable until the retained archive and consent are verified. "
                            else -> "${historyTargets.size} eligible captures currently in selection. "
                        }
                        if (historyDetails) Text(eligibilitySummary +
                            "Send only the exact authorised captures to ${choice?.provider?.dataRecipients ?: "selected provider"}, with up to three earlier authorised messages in that conversation as context, including already reviewed messages. " +
                            "History never changes a hold or reveals a protected body. Already saved and claimed captures are not separately charged again. " +
                            "Budget checked before every dispatch. Paused/unconfirmed outcomes are preserved; no automatic repeat of a claimed capture.",
                            style = MaterialTheme.typography.bodySmall)
                        if (queue.isEmpty()) {
                            Button(enabled = !busy && canReview() && activeScope != null && historyConfirmed && historyTargets.isNotEmpty(),
                                onClick = ::startHistory, modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-history-start")) {
                                Text("Analyse eligible messages")
                            }
                            if (total > 0) {
                                val processed = (total - queue.size).coerceIn(0, total)
                                Text("$processed of $total checked · $saved saved · $skipped skipped · $unavailable unavailable · $unconfirmed unconfirmed",
                                    Modifier.testTag("whats-up-cloud-history-progress"), style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { showProgress = true }) { Text("View progress") }
                            }
                        }
                        if (historyTargets.isEmpty() && queue.isEmpty() && plan != null) Text("No eligible messages in current scope", style = MaterialTheme.typography.bodySmall)
                        if (exactConversation == null) TextButton(onClick = { showLocal(tab == CloudReviewTab.HISTORY) }, enabled = !busy && canReview()) { Text("Review on this device · no API charge") }
                    }
                }
            }
            item {
                MessageIntelligenceCard("Provider & spending") {
                    val server = budget?.status
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(when {
                            checkingBudget -> "Checking budget…"
                            server?.hasBudget == true -> "${budgetMoney(server.monthlyLimit)} spending ceiling"
                            else -> "Spending ceiling unavailable"
                        }, modifier = Modifier.weight(1f).testTag("whats-up-spending-ceiling"), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { budgetDetails = !budgetDetails }) { Text(if (budgetDetails) "Hide details" else "View details") }
                    }
                    if (budgetDetails) {
                        Text(choice?.provider?.title ?: "Provider unavailable")
                        choice?.let { Text("Data recipients: ${it.provider.dataRecipients}", style = MaterialTheme.typography.bodySmall) }
                        if (server?.hasBudget == true) {
                            Text("Remaining monthly room: ${budgetMoney(server.monthlyRemaining)}")
                            Text("Reserved or uncertain exposure: ${budgetMoney(server.monthlyExposure)}")
                            Text(if (budget?.moneyOnly == true && server.canAnalyzeMoneyOnly) "Budget permits eligible requests, subject to server checks." else "Budget-only analysis unavailable or paused.")
                            budget?.let { Text("Checked ${DateFormat.getDateTimeInstance().format(Date(it.checkedAtMillis))}", style = MaterialTheme.typography.labelSmall) }
                        }
                        Text("Server ledger, not confirmed provider billing. Status checks send no messages. Monthly maximum (UTC).", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { if (latestCanReview()) coroutine.launch { refresh(); refreshBudget() } },
                            enabled = !checkingBudget && latestRemote.budget != null && canReview()) { Text("Check spending status") }
                    }
                }
            }
            notice?.let { item { Text(it, Modifier.testTag("whats-up-cloud-status"), style = MaterialTheme.typography.bodySmall) } }
        }
    }
}

/** Progress is rendered from the durable review counters only. The indicator is decorative;
 * the actual percentage and checked/remaining text remain available to accessibility services. */
@Composable
private fun AnalysisProgressSummary(processed: Int, total: Int, remaining: Int, percentage: Int) {
    val colors = MaterialTheme.colorScheme
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(112.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.8f)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { processed.toFloat() / total },
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                color = colors.primary, trackColor = colors.surfaceContainerHighest, strokeWidth = 9.dp)
            Text("$percentage%", style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag("whats-up-history-progress-percent"), textAlign = TextAlign.Center)
        }
    }
    val counts: @Composable () -> Unit = {
        Text("$processed of $total checked · $remaining remaining",
            Modifier.testTag("whats-up-history-modal-count"),
            style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (maxWidth >= 280.dp * LocalDensity.current.fontScale) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                ring()
                Box(Modifier.weight(1f)) { counts() }
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) { ring(); counts() }
        }
    }
}

private data class AnalysisProgressMetric(val label: String, val count: Int, val icon: ImageVector)

@Composable
private fun AnalysisProgressMetrics(saved: Int, skipped: Int, unavailable: Int, unconfirmed: Int) {
    val colors = MaterialTheme.colorScheme
    val metrics = listOf(
        AnalysisProgressMetric("Saved", saved, Icons.Outlined.BookmarkBorder),
        AnalysisProgressMetric("Skipped", skipped, Icons.Outlined.FastForward),
        AnalysisProgressMetric("Unavailable", unavailable, Icons.Outlined.Warning),
        AnalysisProgressMetric("Unconfirmed", unconfirmed, Icons.Outlined.HelpOutline),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val columns = when {
            maxWidth >= 350.dp * fontScale -> 4
            maxWidth >= 184.dp * fontScale -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { metric ->
                        NovaCompactCard(Modifier.weight(1f)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(metric.icon, null, Modifier.size(20.dp), tint = colors.primary)
                                Text(metric.label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                Text(metric.count.toString(), style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.testTag("whats-up-history-metric-${metric.label.lowercase()}"))
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class HistoryDispatchDecision(val advance: Boolean, val pause: Boolean, val consecutiveUnconfirmed: Int)
internal fun historyDispatchDecision(outcome: ScopedMessageDispatchOutcome, consecutiveUnconfirmed: Int, pauseForProvider: Boolean): HistoryDispatchDecision {
    val next = when (outcome) {
        ScopedMessageDispatchOutcome.SAVED -> 0
        ScopedMessageDispatchOutcome.UNCONFIRMED -> consecutiveUnconfirmed + 1
        else -> consecutiveUnconfirmed
    }
    return HistoryDispatchDecision(outcome != ScopedMessageDispatchOutcome.UNAVAILABLE,
        outcome == ScopedMessageDispatchOutcome.UNAVAILABLE || pauseForProvider || next >= 2, next)
}
