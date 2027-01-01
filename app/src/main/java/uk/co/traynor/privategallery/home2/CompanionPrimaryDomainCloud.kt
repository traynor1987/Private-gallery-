package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentStore
import uk.co.traynor.privategallery.core.companion.CompanionConsentScope
import uk.co.traynor.privategallery.core.companion.CompanionDomainPayload
import uk.co.traynor.privategallery.core.companion.CompanionLocalData
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntent
import uk.co.traynor.privategallery.core.companion.CompanionLocalQuery
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.intelligence.ASSISTANT_CONTEXT_LIMIT
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT
import uk.co.traynor.privategallery.intelligence.IntelligenceRequest
import uk.co.traynor.privategallery.intelligence.IntelligenceQuestion
import uk.co.traynor.privategallery.intelligence.OwnerPreviewStore

internal fun companionDomainDay(intent: CompanionLocalIntent, question: String, today: LocalDate = LocalDate.now()): LocalDate {
    return today.plusDays(CompanionLocalQuery.explicitDomainDayOffset(question)
        ?: if (intent == CompanionLocalIntent.TOMORROW) 1L else 0L)
}

internal fun companionDomainDayQuery(intent: CompanionLocalIntent, question: String): Boolean {
    return intent in setOf(CompanionLocalIntent.TODAY, CompanionLocalIntent.TOMORROW) ||
        CompanionLocalQuery.explicitDomainDayOffset(question) != null
}

/** No response or private payload crosses back into launcher chat. Only the
 * explicitly selected domain of a freshly authenticated Primary presentation is read.
 * Protected notebooks, attachments, linked notes, source message texts and IDs are omitted. */
internal fun readCompanionDomainPayload(space: SpaceContext, intent: CompanionLocalIntent,
    data: CompanionLocalData, access: CompanionLocalData.Access, question: String,
    authorized: () -> Boolean): String? = runCatching {
    fun current() = space.spaceId == "primary" && space.current() && authorized() &&
        data.enabled(access) && access in data.primaryScopes(intent)
    if (!current() || CompanionLocalQuery.explicitLocalOnly(question)) return@runCatching null
    val domain = access.domainCloudScope() ?: return@runCatching null
    val day = companionDomainDay(intent, question)
    val dayQuery = companionDomainDayQuery(intent, question)
    // These two sources have no day-specific read contract; never silently
    // widen a dated request to all notes or the retained Guardian aggregate.
    if (dayQuery && access in setOf(CompanionLocalData.Access.NOTES, CompanionLocalData.Access.GUARDIAN))
        return@runCatching null
    val records = when (access) {
        CompanionLocalData.Access.GUARDIAN -> {
            // Existing verified, source-free, eligibility-checked assessments only.
            val statuses = data.guardianRecent() ?: return@runCatching null
            listOf(CompanionLocalQuery.guardian(statuses))
        }
        CompanionLocalData.Access.CALENDAR -> {
            val zone = ZoneId.systemDefault()
            val events = NovaCalendarLibrary(space).read().events.flatMap { it.occurrencesOn(day, zone) }.sortedBy { it.start }
            if (events.isEmpty()) listOf("No calendar occurrences on $day in permitted Primary calendar.")
            else events.take(8).map {
                "Date: $day; time: ${it.start?.atZone(zone)?.toLocalTime() ?: "All day"}; " +
                    "duration: ${it.event.minutes} min. Title: ${it.event.title}\nDescription: ${it.event.description}"
            }
        }
        CompanionLocalData.Access.REMINDERS -> {
            val tasks = NovaTaskLibrary(space).read().tasks.filter {
                !it.completed && it.due != null && it.remindAt != null && (!dayQuery || it.due == day)
            }.sortedWith(compareBy<NovaTask> { it.due }.thenBy { it.remindAt })
            if (tasks.isEmpty()) listOf("No permitted incomplete scheduled task reminders in this selection.")
            else tasks.take(8).map { "Reminder: ${it.title}; due: ${it.due} ${it.remindAt}" }
        }
        CompanionLocalData.Access.TASKS -> {
            val tasks = NovaTaskLibrary(space).read().tasks.filter { !it.completed && (!dayQuery || it.due == day) }
                .sortedBy { it.due }
            if (tasks.isEmpty()) listOf("No permitted incomplete tasks in this selection.")
            else tasks.take(8).map { "Task: ${it.title}; due: ${it.due ?: "Not scheduled"}; priority: ${it.priority.label}\nDescription: ${it.description}" }
        }
        CompanionLocalData.Access.NOTES -> {
            val library = NovaNotesLibrary(space).read()
            val notes = library.notes.filterNot(library::isProtected)
            if (notes.isEmpty()) listOf("No permitted notes in this selection. Protected notebooks are excluded.")
            else notes.take(8).map { "Note title: ${it.title}\nNote text excerpt:\n${it.body}" }
        }
        else -> return@runCatching null
    }
    if (!current()) return@runCatching null
    CompanionDomainPayload.build(domain, question, records, ASSISTANT_CONTEXT_LIMIT)
}.getOrNull()

private class DomainReview(val access: CompanionLocalData.Access, val question: IntelligenceQuestion,
    val payload: String, val choice: AssistantProviderChoice,
    val general: CompanionCloudConsentPolicy.Snapshot, val generalStatus: CompanionCloudConsentPolicy.Status,
    val domain: CompanionCloudConsentPolicy.Snapshot, val domainStatus: CompanionCloudConsentPolicy.Status) {
    override fun toString() = "CompanionDomainReview(redacted)"
}

/** Selected-provider, explicit owner action only; the normal assistant transport
 * retains the shared server ledger, request UUID, budget, and exact body approval.
 * A recurring domain grant does not auto-send from authenticated Primary. */
@Composable
internal fun CompanionPrimaryDomainCloud(space: SpaceContext, intent: CompanionLocalIntent,
    revision: Long, originalQuestion: String, data: CompanionLocalData, authorized: () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveAuthorized by rememberUpdatedState(authorized)
    val providers = remember(context) { AssistantProviderSelection(context) }
    val preview = remember(context) { OwnerPreviewStore(context) }
    val general = remember(context) { CompanionCloudConsentStore(context) }
    fun current(access: CompanionLocalData.Access) = runCatching {
        liveAuthorized() && space.spaceId == "primary" && space.current() &&
            data.revision() == revision && data.enabled(access) && access in data.primaryScopes(intent)
    }.getOrDefault(false)
    val available = data.primaryScopes(intent).filter { current(it) && it.domainCloudScope() != null }
    var access by remember { mutableStateOf(available.firstOrNull()) }
    val selected = access?.takeIf { it in available } ?: return
    val store = remember(context, selected, revision) {
        CompanionCloudConsentStore(context, checkNotNull(selected.domainCloudScope())) {
            revision.toString().takeIf { current(selected) }
        }
    }
    var question by remember { mutableStateOf(originalQuestion.take(ASSISTANT_QUESTION_LIMIT)) }
    var review by remember { mutableStateOf<DomainReview?>(null) }
    var call by remember { mutableStateOf<IntelligenceRequest?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<String?>(null) }
    var resultReview by remember { mutableStateOf<DomainReview?>(null) }
    var resultGrant by remember { mutableStateOf<CompanionCloudConsentPolicy.Snapshot?>(null) }
    var resultStatus by remember { mutableStateOf<CompanionCloudConsentPolicy.Status?>(null) }
    var disclosureRevision by remember { mutableIntStateOf(0) }
    var generation by remember { mutableIntStateOf(0) }

    fun providerCurrent(expected: AssistantProviderChoice) = runCatching {
        providers.choice() == expected && expected.provider != AssistantProvider.LOCAL_ONLY &&
            expected.manualAccess.allowsReview() && (expected.provider != AssistantProvider.NOVA_BRAIN || !preview.isEnabled())
    }.getOrDefault(false)
    fun reviewedCurrent(approved: DomainReview, expected: CompanionCloudConsentPolicy.Snapshot,
        status: CompanionCloudConsentPolicy.Status): Boolean = runCatching {
        current(approved.access) && providerCurrent(approved.choice) &&
            general.read() == approved.general && general.status(approved.general, approved.choice) == approved.generalStatus &&
            CompanionCloudConsentPolicy.canReview(approved.generalStatus) &&
            store.read() == expected && store.status(expected, approved.choice) == status &&
            CompanionCloudConsentPolicy.canReview(status)
    }.getOrDefault(false)
    fun clear() {
        generation++
        call?.cancel()
        call = null
        review = null
        answer = null
        resultReview = null
        resultGrant = null
        resultStatus = null
        busy = false
    }
    DisposableEffect(space, selected) { onDispose { call?.cancel() } }
    LaunchedEffect(space, selected) {
        while (current(selected)) {
            review?.let { if (!reviewedCurrent(it, it.domain, it.domainStatus)) review = null }
            val completed = resultReview
            val grant = resultGrant
            val status = resultStatus
            if (completed != null && grant != null && status != null) {
                val stillCurrent = reviewedCurrent(completed, grant, status) && withContext(Dispatchers.IO) {
                    readCompanionDomainPayload(space, intent, data, completed.access, completed.question.text) {
                        reviewedCurrent(completed, grant, status)
                    } == completed.payload
                }
                if (!stillCurrent && resultReview === completed) {
                    answer = null; resultReview = null; resultGrant = null; resultStatus = null
                }
            }
            delay(if (answer == null) 150 else 2000)
        }
        clear()
    }

    fun prepare() {
        if (busy || !current(selected) || question.isBlank()) return
        clear()
        message = null
        busy = true
        val requested = question.trim()
        val token = generation
        scope.launch {
            try {
                val next = withContext(Dispatchers.IO) {
                    val choice = providers.choice()
                    if (!providerCurrent(choice)) return@withContext null
                    val generalSnapshot = general.read()
                    val generalStatus = general.status(generalSnapshot, choice)
                    val domainSnapshot = store.read()
                    val domainStatus = store.status(domainSnapshot, choice)
                    if (!CompanionCloudConsentPolicy.canReview(generalStatus) ||
                        !CompanionCloudConsentPolicy.canReview(domainStatus)) return@withContext null
                    val payload = readCompanionDomainPayload(space, intent, data, selected, requested) {
                        current(selected) && providerCurrent(choice) && general.read() == generalSnapshot && store.read() == domainSnapshot
                    } ?: return@withContext null
                    DomainReview(selected, IntelligenceQuestion(requested), payload, choice, generalSnapshot, generalStatus, domainSnapshot, domainStatus)
                }
                if (token != generation) return@launch
                if (current(selected) && next != null && reviewedCurrent(next, next.domain, next.domainStatus)) review = next
                else message = "Selected provider, domain consent or permitted records unavailable. No cloud request was sent."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (token == generation) message = "AI review unavailable. Nothing was sent." }
            finally { if (token == generation) busy = false }
        }
    }

    fun submit(approved: DomainReview, recurring: Boolean) {
        if (busy || review !== approved || !reviewedCurrent(approved, approved.domain, approved.domainStatus)) return
        // Consume the exact review before launching. Never retry an uncertain request.
        review = null
        busy = true
        message = null
        val token = ++generation
        scope.launch {
            if (token != generation) return@launch
            val request = IntelligenceRequest(approved.question, approved.choice.provider, approved.choice)
            call = request
            try {
                val expected = withContext(Dispatchers.IO) {
                    if (!request.active || !reviewedCurrent(approved, approved.domain, approved.domainStatus)) null
                    else if (recurring) store.replace(approved.domain, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW,
                        approved.choice, revision.toString()) else approved.domain
                }
                if (call !== request || token != generation) return@launch
                if (expected == null) {
                    message = "Could not verify domain consent. Nothing was sent."
                    return@launch
                }
                disclosureRevision++
                val status = store.status(expected, approved.choice)
                fun allowed() = request.active && reviewedCurrent(approved, expected, status)
                fun sameRecords() = readCompanionDomainPayload(space, intent, data, approved.access,
                    approved.question.text, ::allowed) == approved.payload
                val reply = withContext(Dispatchers.IO) {
                    check(allowed() && sameRecords())
                    val providerStore = NovaBrainConnectionStore(context, approved.choice.provider)
                    request.execute(read = {
                        check(allowed())
                        providerStore.read()
                    }, allowed = { allowed() && sameRecords() }, approvedText = approved.payload)
                }
                val finalRecords = withContext(Dispatchers.IO) { allowed() && sameRecords() }
                if (call === request && finalRecords && allowed()) {
                    answer = (if (reply.cloud) "Connected AI · " else "Provider unavailable · ") + reply.answer
                    resultReview = approved
                    resultGrant = expected
                    resultStatus = status
                }
            } catch (cancelled: CancellationException) {
                if (call === request && current(selected)) message = "Request interrupted; a submitted request may have been charged. No automatic retry."
            } catch (_: Exception) {
                if (call === request && current(selected)) message = "Request unavailable or records changed. A submitted request may have been charged. No automatic retry."
            } finally {
                if (call === request) { call = null; busy = false }
            }
        }
    }

    fun changeConsent(mode: CompanionCloudConsentPolicy.Mode) {
        clear()
        busy = true
        val token = generation
        scope.launch {
            val saved = try { withContext(Dispatchers.IO) {
                if (!current(selected)) false
                else store.replace(store.read(), mode, providers.choice()) != null
            } } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { false }
            if (token != generation) return@launch
            disclosureRevision++
            message = if (saved) "Domain permission updated. No request sent."
                else "Unable to verify consent update. Retry revocation; no request sent."
            busy = false
        }
    }

    HorizontalDivider()
    Text("Ask the selected AI about permitted records", style = MaterialTheme.typography.titleMedium)
    Text("One data domain at a time. Protected notebooks, attachments, linked notes, message text and Hidden Space are excluded. Review the exact outgoing text. Responses remain in unlocked Primary.")
    if (available.size > 1) available.forEach { domain ->
        TextButton(enabled = !busy, onClick = { clear(); access = domain; message = null }) {
            Text((if (domain == selected) "Selected: " else "Select: ") + domain.label)
        }
    }
    val status = remember(disclosureRevision, selected, busy, review) {
        runCatching { store.status(store.read(), providers.choice()) }.getOrDefault(CompanionCloudConsentPolicy.Status.UNAVAILABLE)
    }
    Text("${selected.label} AI sharing: ${status.label}")
    val localOnlyQuestion = CompanionLocalQuery.explicitLocalOnly(question)
    val unsupportedDay = companionDomainDayQuery(intent, question) &&
        selected in setOf(CompanionLocalData.Access.NOTES, CompanionLocalData.Access.GUARDIAN)
    if (localOnlyQuestion)
        Text("Local-only question. No AI records will be selected.")
    else if (unsupportedDay)
        Text("Date-specific selection is unavailable for this domain. Edit the question if you want an undated review. No records have been selected.")
    else if (selected == CompanionLocalData.Access.CALENDAR ||
        (selected in setOf(CompanionLocalData.Access.TASKS, CompanionLocalData.Access.REMINDERS) &&
            companionDomainDayQuery(intent, question)))
        Text("AI record selection date: ${companionDomainDay(intent, question)}")
    else if (selected in setOf(CompanionLocalData.Access.TASKS, CompanionLocalData.Access.REMINDERS))
        Text("AI record selection: incomplete tasks or reminders; up to eight excerpts.")

    OutlinedTextField(value = question, onValueChange = { raw ->
        clear(); question = raw.take(ASSISTANT_QUESTION_LIMIT); message = null
    }, enabled = !busy && review == null, label = { Text("Question about this domain") }, modifier = Modifier.fillMaxWidth())
    Button(enabled = !busy && review == null && current(selected) && question.isNotBlank() && !unsupportedDay && !localOnlyQuestion &&
        CompanionCloudConsentPolicy.canReview(status), onClick = ::prepare) { Text("Review AI request") }
    TextButton(enabled = current(selected), onClick = { changeConsent(CompanionCloudConsentPolicy.Mode.REVOKED) }) { Text("Revoke domain AI sharing") }
    if (status in setOf(CompanionCloudConsentPolicy.Status.REVOKED, CompanionCloudConsentPolicy.Status.UNAVAILABLE))
        TextButton(enabled = !busy && status == CompanionCloudConsentPolicy.Status.REVOKED,
            onClick = { changeConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME) }) { Text("Enable exact review again") }
    review?.takeIf { reviewedCurrent(it, it.domain, it.domainStatus) }?.let { approved ->
        Text("Recipient: ${approved.choice.provider.dataRecipients}. Shared provider budget applies. No uploads until you confirm.")
        Text(approved.payload)
        Button(onClick = { submit(approved, false) }) { Text("Send this exact request") }
        if (store.supports(CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW, approved.choice))
            TextButton(onClick = { submit(approved, true) }) { Text("Always allow this domain and send reviewed request") }
        TextButton(onClick = { review = null }) { Text("Cancel review") }
    }
    if (busy) Text("Preparing or waiting for selected provider…")
    message?.let { Text(it) }
    answer?.let { text ->
        val completed = resultReview
        val grant = resultGrant
        val completedStatus = resultStatus
        if (completed != null && grant != null && completedStatus != null && reviewedCurrent(completed, grant, completedStatus))
            Text(text)
    }
}
