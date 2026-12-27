package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory
import uk.co.traynor.privategallery.core.guardian.companionReminderEligible

/** Exact owner-selected notification review. The pane receives metadata, saved AI advisory
 * and a derived reminder title, never the notification body. No private results appear while Guardian authentication is absent.
 */
@Composable
internal fun CompanionNotificationReviewPane(
    authenticated: Boolean,
    canReview: () -> Boolean,
    unlock: () -> Unit,
    close: () -> Unit,
    sourceLabel: (GuardianInboxRow) -> String,
    load: suspend () -> List<GuardianInboxRow>,
    prepare: suspend (GuardianInboxRow, () -> Boolean) -> CompanionMessageReminderPolicy.Suggestion?,
    open: (CompanionMessageReminderPolicy.Suggestion, () -> Boolean) -> Boolean,
    loadAdvisories: (suspend (Set<String>, () -> Boolean) -> Map<String, ScopedMessageAdvisory>)? = null,
    openConversation: (suspend (GuardianInboxRow, () -> Boolean) -> Boolean)? = null,
    claimAttention: (() -> String?)? = null,
    loadAnalysisStatus: (suspend (String, () -> Boolean) -> CompanionIncomingAnalysis?)? = null,
    openScheduled: ((CompanionReminderDraft, () -> Boolean) -> Boolean)? = null,
) {
    val currentAllowed by rememberUpdatedState(canReview)
    val currentLoad by rememberUpdatedState(load)
    val currentPrepare by rememberUpdatedState(prepare)
    val currentOpen by rememberUpdatedState(open)
    val currentSchedule by rememberUpdatedState(openScheduled)
    val currentOpenConversation by rememberUpdatedState(openConversation)
    val currentClaim by rememberUpdatedState(claimAttention)
    val currentStatus by rememberUpdatedState(loadAnalysisStatus)
    var attentionPending by remember { mutableStateOf(claimAttention != null) }
    var attentionUnavailable by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<GuardianInboxRow>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var reviewNow by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    fun retireSelection() { selected = null; reviewNow = false }
    LaunchedEffect(authenticated) {
        while (authenticated) {
            if (!currentAllowed()) {
                rows = emptyList(); retireSelection(); active = false; checked = false
                delay(250)
                continue
            }
            val result = try { currentLoad() } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) {
                    rows = emptyList(); retireSelection(); active = false; checked = false
                    loadFailed = true
                    delay(1_000)
                    continue
                }
            loadFailed = false
            if (currentAllowed()) {
                active = true
                rows = result
                if (selected != null && result.none { it.id == selected }) retireSelection()
                // Claim only once, after a fresh authenticated eligible-row read. Never fall
                // back to another source when the exact marker was deleted, held or expired.
                if (attentionPending) {
                    attentionPending = false
                    val exact = currentClaim?.invoke()
                    val target = result.singleOrNull { it.id == exact && it.companionReminderEligible() &&
                        !it.reviewed && !it.whatsUpRead }
                    if (target != null && currentAllowed()) {
                        selected = target.id
                        reviewNow = false
                    } else attentionUnavailable = true
                }
                checked = true
            } else {
                rows = emptyList(); retireSelection(); active = false; checked = false
            }
            delay(1_000)
        }
        rows = emptyList(); retireSelection(); active = false; checked = false
    }
    // This is the authenticated Activity, not a translucent display over another
    // app. The compact bottom pane keeps existing Guardian auth and exact-source review.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp)) {
        val paneHeight = minOf(maxHeight, if (authenticated) 640.dp else 300.dp)
        Surface(Modifier.align(Alignment.BottomCenter).widthIn(max = 620.dp).fillMaxWidth()
            .height(paneHeight).testTag("companion-private-review-pane"),
            color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            tonalElevation = 4.dp, shadowElevation = 10.dp) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Nova Companion", style = MaterialTheme.typography.titleLarge)
                    Text("Private message review", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = close) { Text("Close") }
            }
        if (!authenticated) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Unlock Guardian to inspect an eligible captured notification. No message previews appear here.")
                Button(onClick = unlock, modifier = Modifier.testTag("companion-notification-unlock")) { Text("Unlock Guardian") }
            }
        } else if (active && currentAllowed()) {
            Text("Review this captured notification and choose any action.", style = MaterialTheme.typography.bodySmall)
            val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            val row = rows.singleOrNull { it.id == selected }
            if (row == null) {
                if (attentionUnavailable) Text("The original incoming message is no longer available for this review. Choose another captured notification only if you wish.",
                    modifier = Modifier.testTag("companion-attention-unavailable"),
                    style = MaterialTheme.typography.bodyMedium)
                if (checked && rows.isEmpty()) Text("No currently eligible notifications.")
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.id }) { item ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = {
                                    if (currentAllowed() && rows.any { it.id == item.id }) {
                                        attentionUnavailable = false
                                        reviewNow = false; selected = item.id
                                    }
                                }, modifier = Modifier.fillMaxWidth().testTag("companion-notification-select")) {
                                    Text("${sourceLabel(item)} · ${date.format(Date(item.arrivedAt))}")
                                }
                                // Explicitly select this exact source AND authorise its local reminder
                                // inspection. No content access from an ordinary selection alone.
                                TextButton(onClick = {
                                    if (currentAllowed() && rows.any { it.id == item.id }) {
                                        attentionUnavailable = false
                                        reviewNow = true; selected = item.id
                                    }
                                }, modifier = Modifier.testTag("companion-notification-review-now")) {
                                    Text("Review this notification locally")
                                }
                            }
                        }
                    }
                }
            } else key(row.id) {
                val scope = rememberCoroutineScope()
                fun stillSelected(): Boolean = currentAllowed() && selected == row.id &&
                    rows.any { it == row && it.companionReminderEligible() }
                val advisory = rememberScopedMessageAdvisories(setOf(row.id), row, stillSelected(),
                    ::stillSelected, loadAdvisories)[row.id]
                var analysisStatus by remember(row) { mutableStateOf(CompanionIncomingAnalysis.PENDING) }
                LaunchedEffect(row, loadAnalysisStatus != null) {
                    if (currentStatus != null) {
                        while (true) {
                            if (!stillSelected()) {
                                analysisStatus = CompanionIncomingAnalysis.PENDING
                                delay(250)
                                continue
                            }
                            val fresh = try { currentStatus?.invoke(row.id, ::stillSelected) }
                                catch (cancel: CancellationException) { throw cancel }
                                catch (_: Exception) { null }
                            if (stillSelected()) analysisStatus = fresh ?: CompanionIncomingAnalysis.UNAVAILABLE
                            delay(1_000)
                        }
                    }
                }
                // Until status is verified, don't surface a saved prediction or
                // any derived purpose hint as though the incoming AI lane succeeded.
                val status = if (loadAnalysisStatus == null) null else analysisStatus
                val pending = status == CompanionIncomingAnalysis.PENDING
                val saved = status == null || status in setOf(CompanionIncomingAnalysis.LOWER,
                    CompanionIncomingAnalysis.INSUFFICIENT, CompanionIncomingAnalysis.CAUTION, CompanionIncomingAnalysis.HARMFUL)
                val advisoryMatchesStatus = advisory != null && saved && (status == null || when (advisory.concern()) {
                    ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL -> status == CompanionIncomingAnalysis.LOWER
                    ConversationEvidenceKind.INCONCLUSIVE, ConversationEvidenceKind.UNASSESSED -> status == CompanionIncomingAnalysis.INSUFFICIENT
                    ConversationEvidenceKind.HARMFUL -> status == CompanionIncomingAnalysis.HARMFUL
                    ConversationEvidenceKind.CAUTION -> status == CompanionIncomingAnalysis.CAUTION
                })
                fun reviewAllowed() = stillSelected() && (loadAnalysisStatus == null ||
                    analysisStatus != CompanionIncomingAnalysis.PENDING)
                var openingThread by remember(row.id) { mutableStateOf(false) }
                var openFailed by remember(row.id) { mutableStateOf(false) }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${sourceLabel(row)} · ${date.format(Date(row.arrivedAt))}")
                if (row.companionReminderEligible() && stillSelected()) {
                    val hints = row.practicalIntents
                    val summary = when {
                        Intent.SHOPPING in hints -> "This message appears to contain a shopping request."
                        Intent.REMINDER in hints -> "This message appears to contain a practical request."
                        Intent.PLANNING in hints -> "This message appears to be about making plans."
                        Intent.SHARED_LINK in hints -> "This message appears to contain a link. Its destination has not been verified."
                        Intent.QUESTION in hints -> "This message appears to ask a question."
                        Intent.GREETING in hints -> "This appears to be a greeting."
                        else -> null
                    }
                    if (status != null) Text(status.label,
                        modifier = Modifier.testTag("companion-incoming-analysis-status"),
                        style = MaterialTheme.typography.labelMedium,
                        color = when (status) {
                            CompanionIncomingAnalysis.HARMFUL -> conversationEvidenceColor(ConversationEvidenceKind.HARMFUL)
                            CompanionIncomingAnalysis.CAUTION -> conversationEvidenceColor(ConversationEvidenceKind.CAUTION)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        })
                    if (advisory != null && advisoryMatchesStatus) {
                        Card(Modifier.fillMaxWidth().testTag("companion-cloud-summary")) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                row.senderName?.let { Text("Reported sender: $it", style = MaterialTheme.typography.bodySmall) }
                                ScopedMessageAdvisoryCard(advisory)
                                if (advisory.intents.any { it in setOf("SHOPPING", "REMINDER") }) {
                                    Text(if (status == CompanionIncomingAnalysis.LOWER)
                                        "Review a possible reminder below. Nova will check the exact captured message locally before you can save it."
                                    else "A practical request may be present. You can choose local review; nothing is saved automatically.",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    } else if (summary != null && (!pending && !saved || loadAnalysisStatus == null)) {
                        Card(Modifier.fillMaxWidth().testTag("companion-practical-summary")) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("On-device message summary", style = MaterialTheme.typography.labelLarge)
                                row.senderName?.let { Text("Reported sender: $it", style = MaterialTheme.typography.bodySmall) }
                                Text(summary, style = MaterialTheme.typography.bodyMedium)
                                Text("A purpose hint, not a safety assessment.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    // Link hints are also available locally: links/contact-like strings are
                    // deliberately excluded from the paid message-analysis protocol.
                    // Any exact eligible source may be opened, including a classified message
                    // without a practical intent. Opening a thread never opens a link automatically.
                    if (openConversation != null) {
                        OutlinedButton(enabled = !openingThread, onClick = {
                            if (stillSelected() && !openingThread) {
                                openingThread = true
                                openFailed = false
                                scope.launch {
                                    try {
                                        val opened = currentOpenConversation?.invoke(row, ::stillSelected) == true
                                        if (stillSelected()) openFailed = !opened
                                    } catch (cancel: CancellationException) { throw cancel }
                                    catch (_: Exception) { if (stillSelected()) openFailed = true }
                                    finally { openingThread = false }
                                }
                            }
                        }, modifier = Modifier.testTag("companion-open-conversation")) {
                            Text(if (!pending && Intent.SHARED_LINK in hints) "Review link in What’s Up" else "Open conversation in WhatsUp")
                        }
                        if (openFailed) Text("The conversation is no longer available. Review another message.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (pending) Text("Waiting for the approved automatic analysis. No preview or warning has been produced.",
                    style = MaterialTheme.typography.bodySmall)
                else if (openScheduled == null) CompanionReminderReview(
                    canReview = ::reviewAllowed,
                    initialExplicitReview = reviewNow,
                    prepare = { currentPrepare(row, ::reviewAllowed) },
                    openApproved = { excerpt ->
                        val fresh = currentPrepare(row, ::reviewAllowed)
                        fresh != null && fresh.excerpt() == excerpt && reviewAllowed() &&
                            currentOpen(fresh, ::reviewAllowed)
                    },
                )
                else {
                    // A selected, authorised notification can propose an editable draft, but
                    // the exact local source is rechecked again before opening the secure save receipt.
                    var proposal by remember(row.id) { mutableStateOf<CompanionMessageReminderPolicy.Suggestion?>(null) }
                    var proposalExplicit by remember(row.id) { mutableStateOf(false) }
                    var checkingProposal by remember(row.id) { mutableStateOf(false) }
                    var dismissProposal by remember(row.id) { mutableStateOf(false) }
                    var scheduleFailed by remember(row.id) { mutableStateOf(false) }
                    // A draft automatically offered by Companion must correspond to a current
                    // saved lower-concern AI result. Pending, unavailable or harmful signals
                    // do not create an automatic draft. Explicit local review stays distinct.
                    val contextualOffer = status == CompanionIncomingAnalysis.LOWER && advisoryMatchesStatus &&
                        advisory?.intents?.any { it in setOf("SHOPPING", "REMINDER") } == true
                    val liveContextualOffer by rememberUpdatedState(contextualOffer)
                    val liveExplicitReview by rememberUpdatedState(reviewNow)
                    fun offerAllowed(explicit: Boolean): Boolean = reviewAllowed() &&
                        (if (explicit) liveExplicitReview else liveContextualOffer && analysisStatus == CompanionIncomingAnalysis.LOWER)
                    suspend fun verifyOffer(explicit: Boolean): Boolean {
                        if (!offerAllowed(explicit)) return false
                        if (explicit) return true
                        val verified = try { currentStatus?.invoke(row.id, { offerAllowed(false) }) }
                            catch (cancel: CancellationException) { throw cancel }
                            catch (_: Exception) { null }
                        return verified == CompanionIncomingAnalysis.LOWER && offerAllowed(false)
                    }
                    suspend fun prepareProposal(explicit: Boolean) {
                        if (!verifyOffer(explicit)) return
                        checkingProposal = true
                        scheduleFailed = false
                        try {
                            val result = currentPrepare(row) { offerAllowed(explicit) }
                            if (verifyOffer(explicit)) {
                                proposalExplicit = explicit
                                proposal = result
                            }
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { proposal = null }
                        finally { checkingProposal = false }
                    }
                    LaunchedEffect(contextualOffer, reviewNow, row.id) {
                        // Losing the exact saved advisory retires its unsaved title and
                        // all editable fields instead of silently turning it into local review.
                        if (!offerAllowed(proposalExplicit)) proposal = null
                        if ((contextualOffer || reviewNow) && !dismissProposal && proposal == null)
                            prepareProposal(reviewNow)
                    }
                    val offer = proposal.takeIf { offerAllowed(proposalExplicit) }
                    if (offer != null && !dismissProposal) {
                        val draft = remember(offer.excerpt()) { CompanionReminderDraft.fromSelectedSuggestion(offer) }
                        CompanionScheduleForm(draft, canConfirm = { offerAllowed(proposalExplicit) && !checkingProposal },
                            onConfirm = { confirmed ->
                                val explicit = proposalExplicit
                                if (!offerAllowed(explicit) || checkingProposal || proposal !== offer) false
                                else {
                                    checkingProposal = true
                                    scheduleFailed = false
                                    scope.launch {
                                        try {
                                            val sourceAllowed = { offerAllowed(explicit) && proposal === offer }
                                            val fresh = if (verifyOffer(explicit) && sourceAllowed())
                                                currentPrepare(row, sourceAllowed) else null
                                            scheduleFailed = fresh?.excerpt() != offer.excerpt() ||
                                                !verifyOffer(explicit) || !sourceAllowed() ||
                                                currentSchedule?.invoke(confirmed, sourceAllowed) != true
                                        } catch (cancel: CancellationException) { throw cancel }
                                        catch (_: Exception) { scheduleFailed = true }
                                        finally { checkingProposal = false }
                                    }
                                    true
                                }
                            }, cancel = { dismissProposal = true; proposal = null })
                    } else if (!dismissProposal && (contextualOffer || reviewNow)) {
                        Text(if (checkingProposal) "Checking the selected reminder request…" else "No confirmed reminder details available for this message.",
                            style = MaterialTheme.typography.bodySmall)
                    } else if (reviewAllowed() && !checkingProposal && !dismissProposal) {
                        TextButton(onClick = { if (reviewAllowed()) reviewNow = true },
                            modifier = Modifier.testTag("companion-review-reminder")) { Text("Review reminder locally") }
                    }
                    if (scheduleFailed) Text("The exact reminder source changed or secure confirmation was unavailable. Nothing was saved.",
                        style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = ::retireSelection) { Text("Choose another notification") }
                }
            }
        } else if (loadFailed && currentAllowed()) Text("Could not load eligible notifications. Retrying locally…")
        else Text("Message reminder review is unavailable under current protection or capture settings.")
        }
        }
    }
}
