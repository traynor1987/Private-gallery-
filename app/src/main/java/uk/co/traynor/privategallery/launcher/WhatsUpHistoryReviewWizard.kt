package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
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
): LocalHistoryTargets {
    val rows = entries.asSequence().filter { entry ->
        when (scope) {
            LocalHistoryScope.ALL -> true
            LocalHistoryScope.SERVICES -> entry.captureAccount?.let { it in selected } == true
            LocalHistoryScope.CONVERSATIONS -> entry.stableId in selected
        }
    }.flatMap { it.messages.asSequence() }.distinctBy { it.id }.toList()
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
) {
    var page by remember { mutableStateOf(if (initialDestination == MessageIntelligenceDestination.HISTORY)
        IntelligenceReviewPage.LOCAL else IntelligenceReviewPage.DASHBOARD) }
    var cloudTarget by remember { mutableStateOf(LocalHistoryScope.ALL) }
    if (page == IntelligenceReviewPage.DASHBOARD) {
        MessageIntelligenceDashboard(entries, canReview, remote, onBack,
            showLocal = { page = IntelligenceReviewPage.LOCAL },
            showCloud = { target -> cloudTarget = target; page = IntelligenceReviewPage.CLOUD })
        return
    }
    if (page == IntelligenceReviewPage.CLOUD && remote != null) {
        WhatsUpCloudReviewWizard(entries, canReview, remote, cloudTarget) { page = IntelligenceReviewPage.DASHBOARD }
        return
    }
    fun backFromLocal() {
        if (initialDestination == MessageIntelligenceDestination.HISTORY) onBack() else page = IntelligenceReviewPage.DASHBOARD
    }
    val jobScope = rememberCoroutineScope()
    var selectedScope by remember { mutableStateOf(LocalHistoryScope.ALL) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmed by remember { mutableStateOf(false) }
    var ownerExpanded by remember { mutableStateOf(false) }
    var currentRun by remember { mutableStateOf<AtomicBoolean?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var total by remember { mutableIntStateOf(0) }
    var saved by remember { mutableIntStateOf(0) }
    var reused by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    val targets = remember(entries, selectedScope, selected, ownerExpanded) { localHistoryTargets(entries, selectedScope, selected, ownerExpanded) }
    val running = currentRun != null
    val latestCanReview by rememberUpdatedState(canReview)
    val latestBatch by rememberUpdatedState(reviewBatch)
    DisposableEffect(Unit) { onDispose { currentRun?.set(false) } }
    BackHandler {
        currentRun?.set(false)
        backFromLocal()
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
                var consecutiveUnconfirmed = 0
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
    Column(Modifier.fillMaxSize().padding(16.dp).testTag("whats-up-history-wizard"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Message Intelligence", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { currentRun?.set(false); backFromLocal() }) { Text("Back") }
        }
        Text("Historical review · On this device", style = MaterialTheme.typography.titleMedium)
        Text("Review retained captured messages on this device, without sending them anywhere or changing protection. Concealed and paused conversations stay excluded. No message body is revealed.")
        if (remote != null) OutlinedButton(onClick = { cloudTarget = LocalHistoryScope.ALL; page = IntelligenceReviewPage.CLOUD }, enabled = !running && canReview(),
            modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-wizard")) { Text("Automatic and cloud history review") }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (queue.isEmpty() && !running) {
                items(LocalHistoryScope.entries) { scope ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedScope == scope, onClick = {
                            selectedScope = scope
                            selected = emptySet()
                            confirmed = false
                            status = null
                            total = 0
                        })
                        Text(when (scope) {
                            LocalHistoryScope.ALL -> "All eligible captured history"
                            LocalHistoryScope.SERVICES -> "Specific messaging services"
                            LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                        })
                    }
                }
                if (selectedScope == LocalHistoryScope.SERVICES) {
                    items(entries.mapNotNull { it.captureAccount }.distinct()) { account ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(account in selected, onCheckedChange = { checked ->
                                selected = if (checked) selected + account else selected - account
                                confirmed = false
                            })
                            Text(when (account) {
                                "MAIN_WHATSAPP" -> "WhatsApp"
                                "DUAL_MESSENGER" -> "WhatsApp FE"
                                "MESSENGER" -> "Messenger"
                                else -> account
                            })
                        }
                    }
                } else if (selectedScope == LocalHistoryScope.CONVERSATIONS) {
                    items(entries, key = { it.stableId }) { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(entry.stableId in selected, onCheckedChange = { checked ->
                                selected = if (checked) selected + entry.stableId else selected - entry.stableId
                                confirmed = false
                            })
                            Text(entry.title)
                        }
                    }
                }
                item {
                    Text("${targets.retained} listed retained messages · ${targets.ids.size} eligible · ${targets.cached} already reviewed",
                        Modifier.testTag("whats-up-history-count"), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (total > 0) item {
                val processed = saved + reused + unavailable
                Text("$processed of $total checked", Modifier.testTag("whats-up-history-progress"))
                LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text("$saved reviewed · $reused reused · $unavailable unavailable")
            }
            status?.let { message -> item { Text(message, Modifier.testTag("whats-up-history-status")) } }
        }
        if (queue.isEmpty() && !running) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(ownerExpanded, onCheckedChange = { ownerExpanded = it; confirmed = false; total = 0; status = null })
            Text("Include older, incomplete and protected captures for local analysis only. Existing holds and hidden bodies remain unchanged.")
        }
        if (queue.isEmpty() && !running) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(confirmed, onCheckedChange = { confirmed = it }, modifier = Modifier.testTag("whats-up-history-consent"))
            Text("Review these captures locally and retain the result in the encrypted message archive.")
        }
        if (running) OutlinedButton(onClick = { currentRun?.set(false) }, modifier = Modifier.fillMaxWidth().testTag("whats-up-history-pause")) {
            Text("Pause")
        } else {
            Button(onClick = ::startOrResume, enabled = confirmed && (queue.isNotEmpty() || targets.ids.isNotEmpty()) && canReview(),
                modifier = Modifier.fillMaxWidth().testTag("whats-up-history-start")) {
                Text(if (queue.isNotEmpty()) "Resume local review" else "Start local review")
            }
            if (queue.isNotEmpty()) TextButton(onClick = {
                queue = emptyList()
                total = 0
                confirmed = false
                status = null
            }) { Text("Choose another scope") }
        }
        Text("No AI API charges. Current local reviews are reused after reopening; old classifications are reassessed separately from protection.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), color = if (colors.surface.luminance() < .35f)
        Color(0xFF151F36) else colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    if (revokeDialog) AlertDialog(onDismissRequest = { revokeDialog = false },
        title = { Text("Turn off automatic analysis?") },
        text = { Text("This revokes future cloud consent. Saved results and previous reservations stay retained.") },
        confirmButton = { TextButton(onClick = {
            revokeDialog = false
            coroutine.launch {
                notice = if (permitted() && currentRemote?.revoke?.invoke() == true) "Automatic analysis turned off." else "Unable to revoke. Check access and retry."
                refreshStatus()
            }
        }) { Text("Turn off") } }, dismissButton = { TextButton(onClick = { revokeDialog = false }) { Text("Cancel") } })
}

@Composable
private fun WhatsUpCloudReviewWizard(
    entries: List<WhatsUpConversationEntry>,
    canReview: () -> Boolean,
    remote: RemoteMessageReviewActions,
    initialTarget: LocalHistoryScope,
    onBack: () -> Unit,
) {
    val coroutine = rememberCoroutineScope()
    val latestCanReview by rememberUpdatedState(canReview)
    val latestRemote by rememberUpdatedState(remote)
    var current by remember { mutableStateOf<RemoteMessageReviewStatus?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var updating by remember { mutableStateOf(false) }
    var targeted by remember { mutableStateOf(initialTarget) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var grantConsent by remember { mutableStateOf<RemoteGrantSelection?>(null) }
    var historyConsent by remember { mutableStateOf<RemoteHistorySelection?>(null) }
    var includeProtected by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<HistoryReviewPlan?>(null) }
    var planLoading by remember { mutableStateOf(false) }
    var planRefresh by remember { mutableIntStateOf(0) }
    var run by remember { mutableStateOf<AtomicBoolean?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var total by remember { mutableIntStateOf(0) }
    var saved by remember { mutableIntStateOf(0) }
    var skipped by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableIntStateOf(0) }
    var unconfirmed by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    val running = run != null
    val busy = updating || running
    val activeScope = current?.scope?.takeIf { current?.active == true }
    val choice = current?.choice
    val selectedEntries = entries.filter { entry -> when (targeted) {
        LocalHistoryScope.ALL -> true
        LocalHistoryScope.SERVICES -> entry.captureAccount?.let { it in selected } == true
        LocalHistoryScope.CONVERSATIONS -> entry.stableId in selected
    } }
    val grantTargets = selectedEntries.mapTo(linkedSetOf()) { it.stableId }
    val historyTargets = plan?.pending.orEmpty()
    val grantConfirmed = grantConsent?.matches(choice, grantTargets, targeted == LocalHistoryScope.ALL) == true
    val historyConfirmed = historyConsent?.includesProtected == includeProtected &&
        historyConsent?.matches(activeScope?.id, historyTargets, queue) == true

    suspend fun refresh() {
        current = latestRemote.status()
        loaded = true
    }
    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(activeScope?.id, grantTargets, targeted, includeProtected, planRefresh) {
        if (running) return@LaunchedEffect
        plan = null
        val scope = activeScope ?: return@LaunchedEffect
        planLoading = true
        try {
            plan = latestRemote.plan(scope, grantTargets, targeted == LocalHistoryScope.ALL, includeProtected) { latestCanReview() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { plan = null }
        finally { planLoading = false }
    }
    LaunchedEffect(activeScope?.id) {
        val expires = activeScope?.takeUnless { it.persistentBudgetOnly }?.expiresAtMillis ?: return@LaunchedEffect
        kotlinx.coroutines.delay((expires - System.currentTimeMillis()).coerceAtLeast(0L))
        refresh()
    }
    DisposableEffect(Unit) { onDispose { run?.set(false) } }
    BackHandler { run?.set(false); onBack() }

    fun resetSelection() {
        grantConsent = null
        historyConsent = null
        plan = null
        queue = emptyList()
        total = 0
        notice = null
    }

    fun startHistory() {
        val scope = activeScope ?: return
        if (!latestCanReview() || busy || !historyConfirmed) return
        if (queue.isEmpty()) {
            queue = historyConsent?.captures.orEmpty()
            total = queue.size
            saved = 0
            skipped = 0
            unavailable = 0
            unconfirmed = 0
        }
        if (queue.isEmpty()) return
        val lease = AtomicBoolean(true)
        run = lease
        notice = null
        coroutine.launch {
            try {
                var consecutiveUnconfirmed = 0
                while (queue.isNotEmpty() && lease.get() && latestCanReview()) {
                    // Each request is separately rechecked, claimed once, and persisted.
                    val result = latestRemote.review(scope, queue.first(), historyConsent?.includesProtected == true) { lease.get() && latestCanReview() }
                    val outcome = result.outcome
                    when (outcome) {
                        ScopedMessageDispatchOutcome.SAVED -> saved++
                        ScopedMessageDispatchOutcome.NOT_ELIGIBLE -> skipped++
                        ScopedMessageDispatchOutcome.UNAVAILABLE -> unavailable = 1
                        ScopedMessageDispatchOutcome.UNCONFIRMED -> unconfirmed++
                    }
                    val decision = historyDispatchDecision(outcome, consecutiveUnconfirmed, result.pauseForProvider)
                    consecutiveUnconfirmed = decision.consecutiveUnconfirmed
                    if (decision.advance) { queue = queue.drop(1); unavailable = 0 }
                    if (decision.pause) {
                        notice = (result.explanation ?: "Review paused. Check your provider and configured spending.") + " Claimed captures will not be charged again."
                        break
                    }
                }
                if (queue.isEmpty() && notice == null) notice = if (skipped + unconfirmed == 0) "Eligible historical queue completed." else "Eligible queue checked with $skipped skipped and $unconfirmed unconfirmed. Review the refreshed inventory; no unconfirmed charge is retried."
                else if (notice == null) notice = "Paused. Saved results and spent reservations are retained."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { notice = "Historical review unavailable. Check your connection." }
            finally { lease.set(false); run = null; if (queue.isEmpty()) { historyConsent = null; planRefresh++ }; refresh() }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp).testTag("whats-up-cloud-review"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Message Intelligence", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            TextButton(onClick = { run?.set(false); onBack() }) { Text("Back") }
        }
        LazyColumn(Modifier.weight(1f).testTag("whats-up-cloud-review-list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Automatic analysis", style = MaterialTheme.typography.titleMedium)
                Text(when {
                    !loaded -> "Checking saved consent…"
                    current == null -> "Consent is unavailable. Unlock and reopen to check."
                    activeScope?.allConversations == true -> "Automatic analysis on for all eligible current and future conversations until consent or access changes."
                    activeScope?.persistentBudgetOnly == true -> "Automatic consent saved for ${activeScope.conversationIds.size} conversations until you revoke it or provider/capture access changes."
                    activeScope != null -> "Older limited consent expires ${DateFormat.getDateTimeInstance().format(Date(activeScope.expiresAtMillis))}. Replace consent to use your configured spending cap only."
                    current?.scope != null -> "Inactive: provider/capture access changed or older limited consent expired."
                    else -> "Off. Earlier permissions do not cover conversation context. Review and confirm below to turn on automatic analysis."
                }, Modifier.testTag("whats-up-cloud-consent-status"))
                if (current?.scope != null) OutlinedButton(enabled = !busy && canReview(), onClick = {
                    updating = true
                    coroutine.launch {
                        try {
                            notice = if (latestRemote.revoke()) "Automatic scope revoked; saved results and prior reservations retained."
                                else "Could not revoke. Reopen settings and try again."
                            queue = emptyList()
                            total = 0
                            historyConsent = null
                            grantConsent = null
                            refresh()
                        } finally { updating = false }
                    }
                }, modifier = Modifier.testTag("whats-up-cloud-revoke")) { Text("Revoke cloud consent") }
                Text("Provider: ${choice?.provider?.title ?: "Unavailable"}")
                choice?.let { Text("Data recipients: ${it.provider.dataRecipients}.") }
                if (current?.configured != true) Text("Cloud consent needs a configured remote provider with permission to review, an authenticated private reader, and active capture access. Remote submission is unavailable in test edition.")
                Text("Automatic analysis covers eligible future captures in the approved scope, with up to three eligible messages captured after consent as context. History requires separate consent. Protected, concealed, paused and sensitive messages are excluded.")
                var details by remember { mutableStateOf(false) }
                TextButton(onClick = { details = !details }) { Text(if (details) "Hide consent details" else "How consent and spending work") }
                if (details) {
                    Text("All-conversation consent includes future eligible conversations; a restricted selection covers only the approved existing conversations. While locked, eligible captures may wait in the encrypted local queue; remote analysis resumes only when unlocked and connected. Source capture or retention changes revoke consent. AI interpretations may be wrong; protection decisions stay unchanged.")
                    Text("No NovaOS request quota or consent expiry for new grants. The gateway verifies and enforces your configured monetary budget before every request. Actual provider billing is not independently verified. If the gateway cannot confirm budget-only operation, nothing is sent. Revocation cannot recall data already sent.")
                }
            }
            items(LocalHistoryScope.entries) { option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = targeted == option, enabled = !busy, onClick = {
                        targeted = option; selected = emptySet(); resetSelection()
                    })
                    Text(when (option) {
                        LocalHistoryScope.ALL -> "All listed conversations"
                        LocalHistoryScope.SERVICES -> "Specific messaging services"
                        LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                    })
                }
            }
            if (targeted == LocalHistoryScope.SERVICES) {
                items(entries.mapNotNull { it.captureAccount }.distinct()) { account ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(account in selected, enabled = !busy, onCheckedChange = {
                            selected = if (it) selected + account else selected - account
                            resetSelection()
                        })
                        Text(when (account) {
                            "MAIN_WHATSAPP" -> "WhatsApp"
                            "DUAL_MESSENGER" -> "WhatsApp FE"
                            "MESSENGER" -> "Messenger"
                            else -> account
                        })
                    }
                }
            } else if (targeted == LocalHistoryScope.CONVERSATIONS) {
                items(entries, key = { it.stableId }) { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(entry.stableId in selected, enabled = !busy, onCheckedChange = {
                            selected = if (it) selected + entry.stableId else selected - entry.stableId
                            resetSelection()
                        })
                        Text(entry.title)
                    }
                }
            }
            item {
                Text("${grantTargets.size} selected conversations", Modifier.testTag("whats-up-cloud-target-count"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(grantConfirmed, enabled = !busy, onCheckedChange = { checked ->
                        grantConsent = choice?.takeIf { checked }?.let { RemoteGrantSelection(it, grantTargets.toSet(), targeted == LocalHistoryScope.ALL) }
                    },
                        modifier = Modifier.testTag("whats-up-cloud-grant-consent"))
                    Text(if (targeted == LocalHistoryScope.ALL) "I allow my provider to analyse eligible new messages from all authorised current and future conversations, with up to three earlier eligible messages from the same conversation captured after consent, within my spending cap until I revoke consent." else "I allow my provider to analyse eligible new messages in the selected conversations, with up to three earlier eligible messages from the same conversation captured after consent, within my spending cap until I revoke consent.")
                }
                Button(enabled = !busy && canReview() && grantConfirmed && current?.configured == true && (grantTargets.isNotEmpty() || targeted == LocalHistoryScope.ALL),
                    onClick = {
                        val expected = choice ?: return@Button
                        val ids = grantTargets.toSet()
                        val all = targeted == LocalHistoryScope.ALL
                        val lease = AtomicBoolean(true)
                        updating = true
                        coroutine.launch {
                            try {
                                notice = if (latestRemote.grant(expected, ids, all) { lease.get() && latestCanReview() })
                                    "Cloud scope saved. Eligible new captures may now be submitted."
                                else "Consent could not be saved; provider or access may have changed."
                                grantConsent = null
                                historyConsent = null
                                queue = emptyList()
                                total = 0
                                refresh()
                            } finally { lease.set(false); updating = false }
                        }
                    }, modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-grant")) {
                    Text(if (current?.scope != null) "Replace cloud consent" else "Grant automatic cloud consent")
                }
                HorizontalDivider()
                Text("Historical cloud review", style = MaterialTheme.typography.titleMedium)
                Text("Review previous captured messages only on request and within the same saved conversation scope and configured spending cap. Granting automatic consent does not send history.")
                Text(when {
                    activeScope == null -> "Grant cloud consent to inspect eligibility without submitting data."
                    planLoading -> "Checking retained archive eligibility…"
                    plan == null -> "Eligibility unavailable. Recheck privacy, source access and provider."
                    else -> "${plan!!.statusById.size} retained captures · ${historyTargets.size} ready to submit."
                })
                plan?.counts?.filterKeys { it != HistoryCaptureStatus.READY }?.forEach { (reason, count) ->
                    Text("$count · ${reason.label}", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(enabled = !busy && activeScope != null, onClick = { planRefresh++ }) { Text("Refresh eligibility") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(includeProtected, enabled = !busy && queue.isEmpty(), onCheckedChange = {
                        includeProtected = it; historyConsent = null; plan = null
                    }, modifier = Modifier.testTag("whats-up-cloud-protected-history-consent"))
                    Text("Separately allow the selected provider to analyse otherwise hidden captures that are not held, cooling, concealed, paused, incomplete or sensitive. This does not reveal, release or change protection.")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(historyConfirmed, enabled = !busy && activeScope != null && plan != null, onCheckedChange = { checked ->
                        historyConsent = activeScope?.takeIf { checked }?.let { RemoteHistorySelection(it.id, historyTargets.toList(), includeProtected) }
                    },
                        modifier = Modifier.testTag("whats-up-cloud-history-consent"))
                    Text("I allow the exact eligible previous captures shown above to be assessed within my spending cap. Up to three authorised earlier messages in the same conversation may be used as context, including already reviewed messages. Saved and claimed captures are not separately charged again.")
                }
                if (running) OutlinedButton(onClick = { run?.set(false) }, modifier = Modifier.fillMaxWidth()) { Text("Pause") }
                else Button(enabled = !busy && canReview() && activeScope != null && historyConfirmed &&
                    (queue.isNotEmpty() || historyTargets.isNotEmpty()), onClick = ::startHistory,
                    modifier = Modifier.fillMaxWidth().testTag("whats-up-cloud-history-start")) {
                    Text(if (queue.isNotEmpty()) "Resume analysis" else if (targeted == LocalHistoryScope.ALL) "Analyse all messages" else "Analyse selected messages")
                }
                if (total > 0) {
                    // A temporarily unavailable capture stays in the queue; retrying it must not advance progress.
                    val processed = (total - queue.size).coerceIn(0, total)
                    Text("$processed of $total checked • $saved saved • $skipped skipped • $unavailable unavailable • $unconfirmed unconfirmed",
                        Modifier.testTag("whats-up-cloud-history-progress"))
                    LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                }
                notice?.let { Text(it, Modifier.testTag("whats-up-cloud-status")) }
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
