package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import java.util.Locale
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisClient
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianMessageAnalysisScheduler
import uk.co.traynor.privategallery.intelligence.*
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState
import org.json.JSONObject

/** The same live device, Sanctuary and driving gates apply to active and minimized dialogue.
 * This reads only the existing authority settings, never a conversation or assistant credential. */
internal fun companionChatAuthority(context: Context): Boolean = runCatching {
    intelligencePrivateAllowed(context) &&
        LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
        WorkingState.decode(NovaSystemConfig(context.applicationContext, "working-mode")
            .read()?.let { JSONObject(it) }).active?.driving != true
}.getOrDefault(false)

/** Home and outside Companion share a single authorised live controller. Each
 * surface must explicitly retire its own lease; an old surface cannot clear
 * a newer lease. The process-local lease is not memory or cloud consent. */
internal class CompanionConversationLease {
    private var owner: Any? = null
    @Synchronized fun claim(candidate: Any): Boolean {
        if (owner != null && owner !== candidate) return false
        owner = candidate
        return true
    }
    @Synchronized fun owns(candidate: Any): Boolean = owner === candidate
    @Synchronized fun release(candidate: Any) {
        if (owner === candidate) owner = null
    }
}
private val companionConversationLease = CompanionConversationLease()

/** Metadata only: exact reviewed grant revisions and effective statuses. A result
 * cannot survive a grant change, expiry, unavailable state, or new review. */
internal data class CompanionResultConsent(
    val general: CompanionCloudConsentPolicy.Snapshot,
    val generalStatus: CompanionCloudConsentPolicy.Status,
    val captured: CompanionCloudConsentPolicy.Snapshot,
    val capturedStatus: CompanionCloudConsentPolicy.Status,
) {
    fun matches(current: CompanionResultConsent): Boolean =
        CompanionCloudConsentPolicy.canReview(generalStatus) &&
            CompanionCloudConsentPolicy.canReview(capturedStatus) && this == current
}

/** Owner-entered dialogue and transient, permission-scoped local results.
 * Explicitly opted-in launcher history is separate from Primary. Local query results
 * never enter memory or ordinary cloud context; a separate exact message-context review is permitted. Only a recognised query kind may be
 * remembered when the owner has opted into encrypted launcher chat memory. Every cloud send uses the current provider's existing
 * manual restriction, exact payload approval and authenticated request budget. */
internal class CompanionChat(
    private val context: Context,
    private val scope: CoroutineScope,
    private val assistantTransport: IntelligenceRequestTransport?,
    private val allowed: () -> Boolean,
) {
    // Existing production callers always use the tracked HTTPS transport.
    // Only raw request I/O can be substituted; all controller authority stays live.
    constructor(context: Context, scope: CoroutineScope, allowed: () -> Boolean) :
        this(context, scope, null, allowed)

    data class Review(val question: IntelligenceQuestion, val choice: AssistantProviderChoice, val payload: String,
        val consent: CompanionCloudConsentPolicy.Snapshot, val consentStatus: CompanionCloudConsentPolicy.Status,
        val messageEpoch: CompanionLocalData.Epoch? = null, val messageReceipt: String? = null,
        val messageReviewDeadline: Long = 0L,
        val capturedConsent: CompanionCloudConsentPolicy.Snapshot? = null,
        val capturedConsentStatus: CompanionCloudConsentPolicy.Status? = null,
        val includeConversation: Boolean = false, val contextReceipts: List<String> = emptyList(),
        val conversationId: String? = null, val previousQuestion: String? = null, val previousAnswer: String? = null,
        val capturedAuthority: String? = null, val capturedSources: List<String> = emptyList(),
        val messageTarget: CompanionMessageTarget? = null,
        val lookupHistory: Boolean = includeConversation,
        val lookupReceipt: String? = null,
        val contextBinding: CompanionContextBinding? = null) {
        override fun toString() = "CompanionReview(redacted)"
    }
    data class State(
        val exchanges: List<IntelligenceExchange> = emptyList(),
        val review: Review? = null,
        val reminder: CompanionReminderDraft? = null,
        val busy: Boolean = false,
        val memoryReady: Boolean = false,
        val memorySaving: Boolean = false,
        val memoryId: String? = null,
        val memoryError: Boolean = false,
        val connectionStatus: String = "Checking local connection configuration…",
        val checkingConnection: Boolean = false,
        val checkingIncomingConnection: Boolean = false,
        val incomingConnectionStatus: String = "Message AI readiness not checked",
        val anotherPanelOpen: Boolean = false,
        val localResult: IntelligenceExchange? = null,
        val localPrimaryIntent: CompanionLocalIntent? = null,
        val localPermissionRevision: Long = 0,
        val cloudConsentStatus: CompanionCloudConsentPolicy.Status? = null,
        val cloudConsentNotice: String? = null,
        val capturedConsentStatus: CompanionCloudConsentPolicy.Status? = null,
        val capturedConsentNotice: String? = null,
        val localAccessNotice: String? = null,
        val localFailedAccess: CompanionLocalData.Access? = null,
    )
    private val providers = AssistantProviderSelection(context.applicationContext)
    private val cloudConsent = CompanionCloudConsentStore(context)
    fun refreshCloudConsent() {
        if (!active()) return
        if (contextResultDeadline != 0L && !contextResultCurrent()) retireChangedLocalResult()
        if (liveContext?.let { !contextFollowUpCurrent(it.authority) } == true) cancelLocal()
        val choice = runCatching { providers.choice() }.getOrNull()
        state.value = state.value.copy(cloudConsentStatus = cloudConsent.status(cloudConsent.read(), choice),
            capturedConsentStatus = capturedConsent.status(capturedConsent.read(), choice))
    }

    fun canGrantCloud(review: Review, mode: CompanionCloudConsentPolicy.Mode): Boolean =
        mode in setOf(CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW) &&
            review.messageEpoch == null && state.value.review === review && cloudConsent.supports(mode, review.choice)

    fun canGrantCapturedContext(review: Review, mode: CompanionCloudConsentPolicy.Mode): Boolean =
        mode in setOf(CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW) &&
            review.messageEpoch != null && state.value.review === review && contextReviewCurrent(review) &&
            capturedConsent.supports(mode, review.choice)

    fun changeCapturedConsent(mode: CompanionCloudConsentPolicy.Mode) {
        if (!active() || mode !in setOf(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME,
                CompanionCloudConsentPolicy.Mode.REVOKED)) return
        cancelLocal()
        if (state.value.review?.messageEpoch != null) state.value = state.value.copy(review = null)
        if (contextRequestEpoch != null) cancelCloudRequest()
        val choice = runCatching { providers.choice() }.getOrNull()
        val updated = capturedConsent.replace(capturedConsent.read(), mode, choice)
        state.value = state.value.copy(capturedConsentStatus = capturedConsent.status(capturedConsent.read(), choice),
            capturedConsentNotice = if (updated != null) null else "Message-context consent could not be saved. Sharing is blocked if unavailable.")
    }

    /** Consent changes cannot submit a question. Revoke retires any pending or in-flight cloud operation first.
     * This leaves live local queries, historical consent and automatic message analysis entirely independent. */
    fun changeCloudConsent(mode: CompanionCloudConsentPolicy.Mode) {
        if (!active() || mode !in setOf(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME,
                CompanionCloudConsentPolicy.Mode.REVOKED)) return
        if (mode != CompanionCloudConsentPolicy.Mode.REVOKED && (request != null || state.value.review != null)) return
        // Explicit changes retire only cloud-derived capture results, not independent local queries.
        if (contextResultDeadline != 0L || liveContext != null) cancelLocal()
        if (mode == CompanionCloudConsentPolicy.Mode.REVOKED) {
            state.value = state.value.copy(review = null)
            if (request != null) cancelCloudRequest()
        }
        val choice = runCatching { providers.choice() }.getOrNull()
        val updated = cloudConsent.replace(cloudConsent.read(), mode, choice)
        state.value = state.value.copy(cloudConsentStatus = cloudConsent.status(cloudConsent.read(), choice),
            cloudConsentNotice = if (updated != null) null else
                "Cloud consent change could not be saved. Cloud requests are blocked if consent is unavailable. For a permanent block, deny manual cloud access in provider settings.")
    }

    private val preview = OwnerPreviewStore(context.applicationContext)
    private val state = MutableStateFlow(State())
    private val memory = LauncherConversationMemory(context, ::active)
    private val data = CompanionLocalData(context, ::active)
    private val capturedConsent = CompanionCloudConsentStore(context, CompanionConsentScope.CAPTURED_CONTEXT,
        data::messageConsentAuthority)
    private var previousLocalIntent: CompanionLocalIntent? = null
    private var localOperation: Job? = null
    @Volatile private var localToken = 0L
    private var localEpoch: CompanionLocalData.Epoch? = null
    private var localVisibility: Job? = null
    private var contextRequestEpoch: CompanionLocalData.Epoch? = null
    private var contextRequestDeadline = 0L
    private var contextResultDeadline = 0L
    private data class ResultAuthority(
        val choice: AssistantProviderChoice,
        val epoch: CompanionLocalData.Epoch,
        val deadline: Long,
        val consent: CompanionResultConsent,
        val capturePolicy: String,
        val sources: List<String>,
    )
    private var resultAuthority: ResultAuthority? = null
    // Only an inert, transient binding can survive a data-only revision. This
    // predicate is NOT authority to display or transmit any captured content.
    private fun contextFollowUpCurrent(expected: ResultAuthority?): Boolean = runCatching {
        expected != null && active() && SystemClock.elapsedRealtime() < expected.deadline &&
            data.followUpAuthorityAllowed(expected.epoch) && providers.choice() == expected.choice &&
            data.messageConsentAuthority() == expected.capturePolicy && data.messageConsentSources() == expected.sources &&
            run {
                val general = cloudConsent.read()
                val captured = capturedConsent.read()
                expected.consent.matches(CompanionResultConsent(general, cloudConsent.status(general, expected.choice),
                    captured, capturedConsent.status(captured, expected.choice)))
            }
    }.getOrDefault(false)
    private fun contextResultCurrent(expected: ResultAuthority? = resultAuthority): Boolean = runCatching {
        expected != null && contextFollowUpCurrent(expected) && data.latestContextAllowed(expected.epoch)
    }.getOrDefault(false)

    private data class LiveContext(val binding: CompanionContextBinding, val question: String,
        val answer: String?, val lookupHistory: Boolean, val messageTarget: CompanionMessageTarget?,
        val authority: ResultAuthority) {
        override fun toString() = "LiveContext(redacted)"
    }
    private var liveContext: LiveContext? = null

    // Immediately hide stale results. Only the exact receipt/ordered binding and
    // owner question may remain, and only if every protection/consent gate still
    // matches. Never carry an answer from a retired archive epoch.
    private fun retireChangedLocalResult() {
        val retained = liveContext?.takeIf { contextFollowUpCurrent(it.authority) }?.copy(answer = null)
        cancelLocal()
        liveContext = retained
    }

    private fun contextReviewCurrent(review: Review) = review.messageEpoch?.let { snapshot ->
        active() && SystemClock.elapsedRealtime() < review.messageReviewDeadline && data.latestContextAllowed(snapshot) &&
            runCatching { providers.choice() == review.choice &&
                cloudConsent.read() == review.consent &&
                cloudConsent.status(review.consent, review.choice) == review.consentStatus &&
                review.capturedAuthority != null && data.messageConsentAuthority() == review.capturedAuthority &&
                data.messageConsentSources() == review.capturedSources &&
                review.capturedConsent != null && capturedConsent.read() == review.capturedConsent &&
                capturedConsent.status(review.capturedConsent, review.choice) == review.capturedConsentStatus
            }.getOrDefault(false)
    } ?: active()

    fun visibleReview(): Review? = state.value.review?.takeIf { contextReviewCurrent(it) }
    fun visibleLocalResult(): IntelligenceExchange? = state.value.localResult?.takeIf {
        active() && state.value.localPermissionRevision == data.revision() &&
            (localEpoch == null || localEpoch == data.epoch()) &&
            (contextResultDeadline == 0L || contextResultCurrent())
    }
    fun localPrimaryReviewLabel(expected: IntelligenceExchange): String? {
        val intent = state.value.localPrimaryIntent ?: return null
        if (visibleLocalResult() !== expected) return null
        val question = expected.question
        return if (CompanionLocalQuery.primaryDomainAiIntent(question) == intent)
            "Unlock Nova Space to review AI request" else "Review in authenticated Nova Space"
    }
    fun openLocalPrimary(expected: IntelligenceExchange): Boolean {
        val intent = state.value.localPrimaryIntent ?: return false
        if (!active() || visibleLocalResult() !== expected || data.primaryScopes(intent).none(data::enabled)) return false
        val revision = data.revision()
        return uk.co.traynor.privategallery.home2.openCompanionPrimaryQuery(context, intent, revision, expected.question) {
            active() && revision == data.revision()
        }
    }
    fun localAccessEnabled(access: CompanionLocalData.Access) = data.enabled(access)
    fun setLocalAccess(access: CompanionLocalData.Access, enabled: Boolean) {
        if (!active()) return
        cancelLocal()
        if (state.value.review?.messageEpoch != null) state.value = state.value.copy(review = null)
        if (contextRequestEpoch != null) cancelCloudRequest()
        // Persist an independent encrypted denial first when revoking message access.
        // Never report durable revocation when both storage boundaries are uncertain.
        val capturedRetired = if (access == CompanionLocalData.Access.LATEST_MESSAGE && !enabled)
            capturedConsent.replace(capturedConsent.read(), CompanionCloudConsentPolicy.Mode.REVOKED,
                runCatching { providers.choice() }.getOrNull()) != null else true
        val domainRetired = if (!enabled) access.domainCloudScope()?.let { domain ->
            val store = CompanionCloudConsentStore(context, domain)
            store.replace(store.read(), CompanionCloudConsentPolicy.Mode.REVOKED,
                runCatching { providers.choice() }.getOrNull()) != null
        } ?: true else true
        val saved = data.set(access, enabled)
        refreshCloudConsent()
        state.value = state.value.copy(localPermissionRevision = data.revision(), localResult = null,
            localFailedAccess = if (saved && capturedRetired && domainRetired) null else access,
            localAccessNotice = if (saved && capturedRetired && domainRetired) null else
                "Permission change was not fully saved. Do not rely on it surviving a restart until you retry revocation.",
            capturedConsentNotice = if (!capturedRetired) "Message AI revocation could not be verified. Retry revocation." else state.value.capturedConsentNotice)
    }
    private fun cancelLocal() {
        localToken++
        contextResultDeadline = 0L
        resultAuthority = null
        liveContext = null
        localEpoch = null
        localOperation?.cancel()
        if (localOperation != null) state.value = state.value.copy(busy = false)
        localOperation = null
        state.value = state.value.copy(localResult = null, localPrimaryIntent = null)
    }
    private fun queryLocal(intent: CompanionLocalIntent, question: String) {
        previousLocalIntent = intent
        val revision = data.revision()
        val token = ++localToken
        val epoch = data.epoch()
        // Analysis requests transfer a question and a scope, not a floating
        // record projection. Nothing is read here (including Guardian metadata).
        val domainReview = CompanionLocalQuery.primaryDomainIntent(question) == intent
        val domainAi = CompanionLocalQuery.primaryDomainAiIntent(question) == intent
        localEpoch = epoch
        state.value = state.value.copy(busy = true, localResult = null, localPermissionRevision = revision)
        val memoryId = state.value.memoryId
        localOperation = scope.launch {
            try {
                val (answer, refreshSaved) = withContext(Dispatchers.IO) {
                    val saved = memoryId == null || runCatching {
                        check(active() && localToken == token && data.revision() == revision)
                        memory.saveLocalRefresh(memoryId, intent)
                    }.isSuccess
                    val answer = if (domainReview) {
                        if (data.primaryScopes(intent).any(data::enabled))
                            if (domainAi) "Unlock Nova Space to review permitted records for this AI question. I won't read records here or send anything without your exact approval."
                            else "Unlock Nova Space for a local-only review of permitted records. Nothing was read or sent."
                        else "The requested domain access is off. Grant the individual access in Companion options. Nothing was read or sent."
                    } else data.answer(intent)
                    answer to saved
                }
                if (active() && localToken == token && data.revision() == revision && data.epoch() == epoch)
                    state.value = state.value.copy(localResult = IntelligenceExchange(question,
                        answer + if (refreshSaved) "" else "\nI couldn't remember this query type for restart."),

                        localPrimaryIntent = intent.takeIf { data.primaryScopes(it).any(data::enabled) })
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (active() && localToken == token && data.revision() == revision && data.epoch() == epoch)
                    state.value = state.value.copy(localResult = IntelligenceExchange(question, "Live local data is unavailable. No cloud request was sent."))
            } finally {
                if (localToken == token) {
                    if (active()) state.value = state.value.copy(busy = false)
                    localOperation = null
                }
            }
        }
    }
    /** Explicit owner message/conversation request; one-shot review or newly scoped recurring permission.
     * Captured content and AI replies are never appended to ordinary durable chat history. */
    private fun queryLatestContext(question: String, includeConversation: Boolean = false,
                                   continuation: LiveContext? = null,
                                   messageTarget: CompanionMessageTarget? = continuation?.messageTarget): Boolean {
        if (!data.enabled(CompanionLocalData.Access.LATEST_MESSAGE)) return false
        val choice = runCatching { providers.choice() }.getOrNull() ?: return false
        if (choice.provider == AssistantProvider.LOCAL_ONLY || !choice.manualAccess.allowsReview()) return false
        if (choice.provider == AssistantProvider.NOVA_BRAIN &&
            runCatching { preview.isEnabled() }.getOrDefault(true)) return false
        val disconnected = runCatching {
            context.getSystemService(ConnectivityManager::class.java)?.let { it.activeNetwork == null } == true
        }.getOrDefault(false)
        if (disconnected) return false
        val consent = cloudConsent.read()
        val status = cloudConsent.status(consent, choice)
        if (!CompanionCloudConsentPolicy.canReview(status)) return false
        val authority = data.messageConsentAuthority() ?: return false
        val sources = data.messageConsentSources()
        if (sources.isEmpty() || data.messageConsentAuthority() != authority) return false
        val captured = capturedConsent.read()
        val capturedStatus = capturedConsent.status(captured, choice)
        if (!CompanionCloudConsentPolicy.canReview(capturedStatus)) return false
        val snapshot = data.epoch()
        if (!data.latestContextAllowed(snapshot) || continuation?.let {
                !it.authority.epoch.sameProtectionAs(snapshot) || it.authority.choice != choice ||
                    !contextFollowUpCurrent(it.authority) ||
                    !it.authority.consent.matches(CompanionResultConsent(consent, status, captured, capturedStatus)) ||
                    it.authority.capturePolicy != authority || it.authority.sources != sources
            } == true) return false
        // No fresh timer is granted by an unrelated inbox change. A follow-up
        // reuses only the previously reviewed window, not new earlier/later bodies.
        val deadline = minOf(SystemClock.elapsedRealtime() + 120_000L,
            continuation?.authority?.deadline ?: Long.MAX_VALUE)
        val lookupHistory = continuation?.lookupHistory ?: includeConversation
        val lookupReceipt = continuation?.binding?.receipt()
        previousLocalIntent = when {
            continuation != null -> null
            messageTarget?.globalUnread() == true -> CompanionLocalIntent.LATEST_UNREAD_MESSAGE
            messageTarget == null -> CompanionLocalIntent.LATEST_MESSAGE
            else -> null
        }
        val token = ++localToken
        localEpoch = snapshot
        state.value = state.value.copy(busy = true, localPermissionRevision = data.revision(),
            cloudConsentStatus = status, capturedConsentStatus = capturedStatus)
        fun current() = active() && localToken == token && SystemClock.elapsedRealtime() < deadline && data.latestContextAllowed(snapshot) &&
            runCatching { providers.choice() == choice && cloudConsent.read() == consent &&
                cloudConsent.status(consent, choice) == status && capturedConsent.read() == captured &&
                capturedConsent.status(captured, choice) == capturedStatus &&
                data.messageConsentAuthority() == authority && data.messageConsentSources() == sources }.getOrDefault(false)
        localOperation = scope.launch {
            var autoReview: Review? = null
            try {
                val review = withContext(Dispatchers.IO) {
                    if (!current() || NovaBrainConnectionStore(context, choice.provider).read() == null)
                        return@withContext null
                    val message = data.latestContext(snapshot, lookupHistory, messageTarget, lookupReceipt, ::current)
                        ?: return@withContext null
                    val binding = message.binding()
                    if (message.source !in sources || continuation != null &&
                        !continuation.binding.matches(binding)) return@withContext null
                    val previousAnswer = continuation?.answer?.take(600)?.trimEnd(Char::isHighSurrogate)
                    // The formatter accepts only a paired reference exchange; after a
                    // data-only revision omit both and rely on the reauthorised bodies.
                    val previousQuestion = continuation?.question?.takeIf { previousAnswer != null }
                        ?.take(300)?.trimEnd(Char::isHighSurrogate)
                    val payload = (if (includeConversation)
                        CompanionMessageContextPayload.buildConversation(question, message.source, message.contextBodies,
                            // Single-message initial review cannot claim full conversation coverage.
                            message.contextComplete && (lookupHistory || continuation == null),
                            previousQuestion, previousAnswer, ASSISTANT_CONTEXT_LIMIT)
                    else CompanionMessageContextPayload.build(question, message.source, message.body, ASSISTANT_CONTEXT_LIMIT))
                        ?: return@withContext null
                    Review(IntelligenceQuestion(question), choice, payload, consent, status, snapshot,
                        message.receipt, deadline, capturedConsent = captured, capturedConsentStatus = capturedStatus,
                        includeConversation = includeConversation, contextReceipts = message.contextReceipts,
                        conversationId = message.conversationId, previousQuestion = previousQuestion,
                        previousAnswer = previousAnswer, capturedAuthority = authority, capturedSources = sources,
                        messageTarget = messageTarget, lookupHistory = lookupHistory, lookupReceipt = lookupReceipt,
                        contextBinding = binding).takeIf { current() }
                }
                if (current()) {
                    if (review != null) {
                        state.value = state.value.copy(review = review)
                        if (CompanionConsentScope.CAPTURED_CONTEXT.allowsAutomatic(capturedStatus.name, true))
                            autoReview = review
                    } else state.value = state.value.copy(localResult = IntelligenceExchange(question,
                        "No eligible message context is available for AI review. Protected, unverified and oversized messages stay private. No request was sent."))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (current()) state.value = state.value.copy(localResult = IntelligenceExchange(question,
                    "Message context is unavailable. No AI request was sent."))
            } finally {
                if (localToken == token) {
                    if (active()) state.value = state.value.copy(busy = false)
                    localOperation = null
                }
            }
            // Only explicit owner questions enter this path. Never triggered by a notification or background task.
            autoReview?.let { if (current() && state.value.review === it) approveInternal(it, automatic = true) }
        }
        return true
    }

    private var memoryOperation: Job? = null
    private var minimizeOperation: Job? = null
    private var connectionOperation: Job? = null
    private var incomingConnectionOperation: Job? = null
    val current = state.asStateFlow()
    private var request: IntelligenceRequest? = null
    private var operation: Job? = null
    @Volatile private var attached = true

    private fun admitted() = attached && runCatching {
        allowed() && companionChatAuthority(context)
    }.getOrDefault(false)

    fun active() = admitted() && companionConversationLease.owns(this)
    fun providerTitle() = runCatching { providers.current().title }.getOrDefault("Provider unavailable")
    /** Initial state uses only local configuration. Explicit check calls the same
     * authenticated, non-paid readiness GET as full Ask Nova, never submits text. */
    fun checkConnection(authenticate: Boolean = true) {
        if (!active() || state.value.checkingConnection || state.value.busy || state.value.review != null) return
        state.value = state.value.copy(checkingConnection = true,
            connectionStatus = if (authenticate) "Checking provider connection… (no question sent)" else "Checking local connection configuration…")
        connectionOperation = scope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    check(active())
                    val choice = providers.choice()
                    fun current() = active() && providers.choice() == choice
                    val provider = choice.provider
                    val result = when {
                        provider == AssistantProvider.LOCAL_ONLY -> "Local-only · no network needed"
                        !choice.manualAccess.allowsReview() -> "Cloud questions blocked by provider access settings."
                        provider == AssistantProvider.NOVA_BRAIN && preview.isEnabled() -> "Owner Preview enabled · floating cloud unavailable"
                        else -> {
                            val configuration = NovaBrainConnectionStore(context, provider).read()
                            if (configuration == null) "Cloud disconnected · local commands available"
                            else if (!authenticate) intelligenceConnection(context)
                            else {
                                val status = IntelligenceCloud().status(configuration, provider) { check(current()) }
                                status.unavailableFor(provider) ?: buildString {
                                    append("Connected · authenticated at check")
                                    status.allowanceSummary?.let { append(" · $it") }
                                }
                            }
                        }
                    }
                    check(current())
                    choice to result
                }
                if (active() && providers.choice() == report.first) state.value = state.value.copy(connectionStatus = report.second)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (active()) state.value = state.value.copy(connectionStatus = "Provider connection unavailable. Local commands available.")
            } finally {
                if (active()) state.value = state.value.copy(checkingConnection = false)
            }
        }
    }
    /** Explicit authenticated status GET only; no capture body, scheduler trigger, reservation,
     * provider POST or consent write. Status is a point-in-time report, never dispatch authority. */
    fun checkIncomingConnection() {
        if (!active() || state.value.checkingIncomingConnection || state.value.busy ||
            state.value.review != null) return
        state.value = state.value.copy(checkingIncomingConnection = true,
            incomingConnectionStatus = "Checking message AI readiness… (no message sent)")
        incomingConnectionOperation = scope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    check(active())
                    val choice = providers.choice()
                    val generation = GuardianCapture.messageAnalysisCaptureGeneration()
                    fun current() = active() && providers.choice() == choice &&
                        GuardianCapture.messageAnalysisCaptureGeneration() == generation
                    val result = when {
                        choice.provider == AssistantProvider.LOCAL_ONLY -> "Local-only · no online message AI"
                        !choice.manualAccess.allowsReview() -> "Provider access blocks message AI"
                        choice.provider == AssistantProvider.NOVA_BRAIN && preview.isEnabled() -> "Owner Preview enabled · production message AI not checked"
                        else -> {
                            val connection = NovaBrainConnectionStore(context, choice.provider)
                            val configuration = connection.read()
                            if (configuration == null) "Message AI disconnected"
                            else {
                                val (status, budgetOnlyEnabled) = AutomaticMessageAnalysisClient().readStatus(
                                    configuration, choice) { current() && connection.read() == configuration }
                                check(current() && connection.read() == configuration)
                                val store = GuardianCaptureStore(context)
                                val grant = store.readMessageAnalysisScope()
                                val granted = grant != null && store.isMessageAnalysisScopeCurrent(grant, choice,
                                    System.currentTimeMillis())
                                val capture = GuardianCapture.isEnabled(context) && GuardianNotificationListener.hasConnectedAccess(context)
                                val friends = capture && GuardianCapture.hasFriendsCaptureConsent(context)
                                val admission = GuardianMessageAnalysisScheduler.allowed(context)
                                buildString {
                                    append(if (!budgetOnlyEnabled) "Authenticated · persistent-budget message analysis unavailable"
                                        else if (!status.canAnalyzeMoneyOnly || status.reservation == null) "Authenticated · spending or pricing gate blocks analysis"
                                        else "Authenticated · message AI route and budget available")
                                    append(if (capture) "\nNotification capture connected" else "\nNotification capture not connected")
                                    append(if (friends) "\nFriends WhatsApp consent detected · exact sender/profile evidence still required"
                                        else "\nFriends WhatsApp capture consent unavailable")
                                    append(if (!granted) "\nAutomatic analysis consent missing or stale"
                                        else if (grant?.persistentBudgetOnly != true) "\nFinite automatic grant · check remaining allowance"
                                        else "\nPersistent automatic analysis consent current")
                                    if (!admission) append("\nCurrent device state blocks background dispatch")
                                    append("\nChecked snapshot · recheck after settings change · no message sent or budget reserved")
                                }
                            }
                        }
                    }
                    check(current())
                    choice to result
                }
                if (active() && providers.choice() == report.first)
                    state.value = state.value.copy(incomingConnectionStatus = report.second)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (active()) state.value = state.value.copy(incomingConnectionStatus =
                    "Message AI readiness unavailable or changed during check · no message sent")
            } finally {
                if (active()) state.value = state.value.copy(checkingIncomingConnection = false)
            }
        }
    }

    /** Called only after the live panel is attached. No memory is read from a minimized orb. */
    fun restoreRemembered(volatile: List<IntelligenceExchange> = emptyList()) {
        if (!admitted() || state.value.memoryReady || state.value.memorySaving) return
        if (!companionConversationLease.claim(this)) {
            state.value = State(anotherPanelOpen = true,
                connectionStatus = "Another Nova Companion panel is open. Minimise it and reopen this one.")
            return
        }
        if (!active()) {
            companionConversationLease.release(this)
            return
        }
        state.value = state.value.copy(anotherPanelOpen = false,
            exchanges = volatile.takeLast(ConversationMemoryCodec.LIMIT))
        localVisibility = scope.launch {
            while (active()) {
                if (state.value.localPermissionRevision != data.revision() ||
                    (localEpoch != null && localEpoch != data.epoch())) {
                    retireChangedLocalResult()
                    state.value = state.value.copy(localPermissionRevision = data.revision())
                }
                state.value.review?.takeIf { it.messageEpoch != null && !contextReviewCurrent(it) }?.let {
                    state.value = state.value.copy(review = null)
                }
                contextRequestEpoch?.let {
                    if (!data.latestContextAllowed(it) || SystemClock.elapsedRealtime() >= contextRequestDeadline) cancelCloudRequest()
                }
                if (contextResultDeadline != 0L && !contextResultCurrent()) retireChangedLocalResult()
                // Hidden continuation is still live-authority bound. Do not wait
                // for an explicit question to retire a revoked/expired receipt.
                if (liveContext?.let { !contextFollowUpCurrent(it.authority) } == true) cancelLocal()
                delay(100L)
            }
            // The controller cannot resurrect previously reviewed capture text after an observed lock/authority loss.
            cancelLocal()
            if (contextRequestEpoch != null) cancelCloudRequest()
            state.value = state.value.copy(localResult = null, localPrimaryIntent = null,
                review = state.value.review?.takeIf { it.messageEpoch == null })
        }
        refreshCloudConsent()
        checkConnection(authenticate = false)
        memoryWork(restoreRefresh = true) { memory.load() }
    }
    fun enableMemory() {
        if (!active() || !state.value.memoryReady || state.value.memorySaving || state.value.busy || state.value.review != null) return
        // Consent starts a new durable thread; previous unsaved text or local
        // follow-up target is not silently copied.
        previousLocalIntent = null
        cancelLocal()
        memoryWork { memory.enable() }
    }
    fun disableMemory() {
        if (!active() || state.value.memorySaving || state.value.busy || state.value.review != null) return
        previousLocalIntent = null
        cancelLocal()
        memoryWork(clear = true) { memory.disable(); null }
    }
    fun newChat() {
        if (!active() || state.value.memorySaving || state.value.busy || state.value.review != null) return
        previousLocalIntent = null
        cancelLocal()
        val id = state.value.memoryId
        if (id == null) state.value = state.value.copy(exchanges = emptyList(), reminder = null)
        else memoryWork(clear = true) { memory.newChat(id) }
    }
    private fun memoryWork(clear: Boolean = false, restoreRefresh: Boolean = false, retainThreadOnFailure: Boolean = false, work: () -> ConversationMemoryCodec.Transcript?) {
        state.value = state.value.copy(memorySaving = true, memoryError = false)
        memoryOperation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val (result, rememberedIntent) = withContext(Dispatchers.IO) {
                    val transcript = work()
                    transcript to if (restoreRefresh && transcript != null)
                        memory.loadLocalRefresh(transcript.id) else null
                }
                if (active()) {
                    if (restoreRefresh) previousLocalIntent = rememberedIntent
                    state.value = state.value.copy(
                        memoryReady = true, memoryId = result?.id,
                        exchanges = result?.exchanges ?: if (clear) emptyList() else state.value.exchanges,
                        reminder = if (clear) null else state.value.reminder)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: StaleConversationThreadException) {
                // A deleted or replaced thread is not still authorised for display.
                if (active()) {
                    previousLocalIntent = null
                    cancelLocal()
                    state.value = state.value.copy(memoryReady = true, memoryError = true,
                        memoryId = null, exchanges = emptyList(), reminder = null)
                }
            } catch (_: Exception) {
                if (active()) state.value = state.value.copy(memoryReady = true, memoryError = true,
                    memoryId = state.value.memoryId.takeIf { retainThreadOnFailure })
            } finally {
                if (active()) state.value = state.value.copy(memorySaving = false)
            }
        }
    }
    fun send(raw: String) {
        if (!active() || !state.value.memoryReady || state.value.memorySaving || state.value.busy || state.value.review != null) return
        val text = raw.trim().take(ASSISTANT_QUESTION_LIMIT)
        if (text.isBlank()) return
        val continuation = liveContext?.takeIf { contextFollowUpCurrent(it.authority) }?.let {
            if (contextResultCurrent(it.authority) && visibleLocalResult()?.cloud == true) it
            else it.copy(answer = null)
        }
        val followUpToken = localToken
        liveContext = null
        contextResultDeadline = 0L
        resultAuthority = null
        state.value = state.value.copy(localResult = null, localPrimaryIntent = null)
        // A short follow-up belongs to the displayed draft. Never turn it into a
        // paid question, implicitly approve the task, or reconstruct a retired draft.
        val followUp = text.lowercase(Locale.ROOT).trimEnd('!', '.', '?').replace(",", "").trim()
        val currentDraft = state.value.reminder
        if (currentDraft != null) {
            when (followUp) {
                "yes", "yes please", "add it", "add it please", "add reminder", "save it",
                "save it please", "set it", "set it please", "confirm" -> {
                    append(IntelligenceExchange(text, "Check the reminder below and tap Add reminder to confirm. Nothing has been saved yet."))
                    return
                }
                "dismiss", "dismiss it", "no", "no thanks", "cancel", "cancel reminder", "cancel this reminder" -> {
                    clearReminder()
                    append(IntelligenceExchange(text, "Draft dismissed. No reminder was created."))
                    return
                }
            }
            val revised = CompanionReminderDraft.withOwnerSchedule(currentDraft, text)
            if (revised != null) {
                state.value = state.value.copy(reminder = revised)
                append(IntelligenceExchange(text, if (revised.date != null && revised.time != null)
                    "I've updated the date and time. Tap Add reminder to confirm the exact draft; nothing is saved yet."
                    else "I've updated your draft. Choose the missing date or time, then tap Add reminder."))
                return
            }
            // Non-confirming follow-ups never retire a visible draft or turn into
            // cloud questions. The owner can dismiss it to start a different task.
            append(IntelligenceExchange(text, "Your reminder is still waiting for review. Say “tomorrow at 10am”, choose the date and time below, or dismiss the draft. Nothing was saved or sent."))
            return
        }
        // Existing exact generic local grammar stays first; explicit named/source-specific
        // grammar never falls back to a global latest message or ordinary cloud question.
        CompanionLocalQuery.intent(text, previousLocalIntent)?.let {
            val messageIntent = it == CompanionLocalIntent.LATEST_MESSAGE || it == CompanionLocalIntent.LATEST_UNREAD_MESSAGE
            val target = if (it == CompanionLocalIntent.LATEST_UNREAD_MESSAGE) CompanionMessageTarget.latestUnread() else null
            if (!messageIntent || !CompanionLocalQuery.latestMessageAiIntent(text) ||
                !queryLatestContext(text, CompanionLocalQuery.includeConversation(text), messageTarget = target)) queryLocal(it, text)
            return
        }
        // A scoped request supersedes the global refresh marker, including offline
        // and invalid/ambiguous targets. Retire it durably before showing any result.
        if (CompanionLocalQuery.explicitLocalOnly(text)) {
            retireRefreshBefore(text) {
                state.value = state.value.copy(localResult = IntelligenceExchange(text,
                    "Local-only request. No cloud question was sent. I can show permitted latest messages, but cannot interpret arbitrary conversation context offline."))
            }
            return
        }
        if (CompanionLocalQuery.capturedFollowUp(text)) {
            retireRefreshBefore(text) {
                if (continuation == null || followUpToken != localToken ||
                    !queryLatestContext(text, includeConversation = true, continuation = continuation))
                    state.value = state.value.copy(localResult = IntelligenceExchange(text,
                        "Ask me to analyse your latest conversation first, or reconnect your permitted AI provider. No message context was sent."))
            }
            return
        }
        CompanionMessageTarget.parse(text)?.let { target ->
            retireRefreshBefore(text) {
                if (!target.isValid() || !queryLatestContext(text, target.includeConversation(), messageTarget = target))
                    state.value = state.value.copy(localResult = IntelligenceExchange(text,
                        "No targeted message context was sent. Try ‘What did Leo ask me to buy on Friends WhatsApp?’ or ‘Analyse latest SMS conversation’. Use the exact conversation name and Main WhatsApp, Friends WhatsApp, Messenger or SMS. Protected and offline requests stay private."))
            }
            return
        }
        if (followUp.trimEnd('?') in setOf("now", "and now", "refresh", "check again", "what about now")) {
            state.value = state.value.copy(localResult = IntelligenceExchange(text, "Tell me which local information to check first. No cloud request was sent."))
            return
        }
        retireRefreshBefore(text) { sendNonLocal(text) }
    }

    private fun retireRefreshBefore(text: String, next: () -> Unit) {
        val rememberedThread = state.value.memoryId
        if (rememberedThread != null && previousLocalIntent != null) {
            state.value = state.value.copy(memorySaving = true)
            memoryOperation = scope.launch {
                val retired = try {
                    withContext(Dispatchers.IO) { memory.saveLocalRefresh(rememberedThread, null) }
                    true
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
                finally {
                    if (active()) state.value = state.value.copy(memorySaving = false)
                }
                if (active()) {
                    if (retired) {
                        previousLocalIntent = null
                        next()
                    } else state.value = state.value.copy(localResult = IntelligenceExchange(text,
                        "Could not retire the encrypted local refresh target. Nothing was sent. Try again."))
                }
            }
            return
        }
        previousLocalIntent = null
        next()
    }

    private fun sendNonLocal(text: String) {
        if (!active()) return
        val reminder = CompanionReminderDraft.fromOwnerText(text)
        if (reminder != null) {
            append(IntelligenceExchange(text, "I can remind you to ${reminder.title}. Review the date and time below before confirming."))
            state.value = state.value.copy(reminder = reminder)
            return
        }
        if (text.startsWith("remind me to ", ignoreCase = true)) {
            append(IntelligenceExchange(text, "Please give me one clear reminder, optionally with today or tomorrow at HH:MM. Nothing was saved."))
            return
        }
        // Treat an ordinary greeting as conversation, not a request to open a workspace.
        // Kept text-based so this controller also works with the legacy Help parser.
        val greeting = text.lowercase(Locale.ROOT).trimEnd('!', '.', '?') in
            setOf("hello", "hi", "hey", "hey nova", "hello nova", "hi nova", "good morning", "good afternoon", "good evening")
        if (!greeting) when (val command = intelligenceCommand(text, LocalDate.now())) {
            IntelligenceCommand.Help -> {
                append(IntelligenceExchange(text, "Ask me about your permitted messages, reminders, tasks and calendar, or say “Remind me to call the garage”. I never read the app underneath."))
                return
            }
            IntelligenceCommand.Clock -> {
                append(IntelligenceExchange(text, ZonedDateTime.now().format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM))))
                return
            }
            is IntelligenceCommand.Clarify -> {
                append(IntelligenceExchange(text, command.instruction))
                return
            }
            is IntelligenceCommand.CreateTask -> {
                state.value = state.value.copy(reminder = CompanionReminderDraft(command.title, command.due, null))
                append(IntelligenceExchange(text, "I can turn that task into a scheduled reminder. Choose the date and time, then confirm it in Nova Space."))
                return
            }
            is IntelligenceCommand.Ask -> Unit
            else -> {
                append(IntelligenceExchange(text, "That action needs the authenticated Nova workspace. Use the appropriate tool in the options menu or authenticated workspace. I haven't accessed any private records."))
                return
            }
        }
        CompanionLocalQuery.localUtility(text)?.let { answer ->
            append(IntelligenceExchange(text, answer))
            return
        }
        val choice = runCatching { providers.choice() }.getOrNull()
        // A known absence of a default network does not create a paid review.
        // Unknown network state is not treated as proof that a provider is unavailable.
        val disconnected = runCatching {
            context.getSystemService(ConnectivityManager::class.java)?.let { it.activeNetwork == null } == true
        }.getOrDefault(false)
        if (choice == null || choice.provider == AssistantProvider.LOCAL_ONLY || disconnected) {
            append(IntelligenceExchange(text, CompanionLocalQuery.offlineHelp(text, disconnected)))
            return
        }
        if (!choice.manualAccess.allowsReview()) {
            append(IntelligenceExchange(text, "Manual cloud questions are denied for this provider. Review AI provider settings."))
            return
        }
        if (choice.provider == AssistantProvider.NOVA_BRAIN && runCatching { preview.isEnabled() }.getOrDefault(true)) {
            append(IntelligenceExchange(text, "Owner Preview is enabled. Use its isolated synthetic-question screen; no floating request was sent."))
            return
        }
        val consent = cloudConsent.read()
        val consentStatus = cloudConsent.status(consent, choice)
        state.value = state.value.copy(cloudConsentStatus = consentStatus)
        if (!CompanionCloudConsentPolicy.canReview(consentStatus)) {
            append(IntelligenceExchange(text, consentStatus.label + ". Open Companion options to manage cloud consent. No cloud question was sent."))
            return
        }
        val previous = state.value.exchanges.takeLastWhile { it.cloud && it.providerChoice == choice }
            .takeLast(ConversationMemoryCodec.CONTEXT_LIMIT).map { it.question to it.answer }
        val payload = assistantConversationFollowUp(text, previous, ASSISTANT_QUESTION_LIMIT)
        state.value = state.value.copy(review = Review(IntelligenceQuestion(text), choice, payload, consent, consentStatus))
    }

    fun approve(review: Review, grant: CompanionCloudConsentPolicy.Mode? = null) =
        approveInternal(review, grant)

    private fun approveInternal(review: Review, grant: CompanionCloudConsentPolicy.Mode? = null,
                                automatic: Boolean = false) {
        if (!active() || state.value.review !== review || state.value.busy) return
        if (review.messageEpoch != null && !contextReviewCurrent(review) ||
            automatic && (review.messageEpoch == null ||
                !CompanionConsentScope.CAPTURED_CONTEXT.allowsAutomatic(review.capturedConsentStatus?.name, true))) {
            state.value = state.value.copy(review = null)
            return
        }
        if (runCatching { providers.choice() }.getOrNull() != review.choice) {
            state.value = state.value.copy(review = null)
            val failure = IntelligenceExchange(review.question.text, "The provider or access setting changed. Review again.")
            if (review.messageEpoch != null) state.value = state.value.copy(localResult = failure) else append(failure)
            return
        }
        val existing = cloudConsent.read()
        val status = cloudConsent.status(existing, review.choice)
        if (existing != review.consent || status != review.consentStatus || !CompanionCloudConsentPolicy.canReview(status)) {
            state.value = state.value.copy(review = null, cloudConsentStatus = status)
            val failure = IntelligenceExchange(review.question.text, "Cloud consent changed or expired. Review again; nothing was sent.")
            if (review.messageEpoch != null) state.value = state.value.copy(localResult = failure) else append(failure)
            return
        }
        val expected = if (grant == null || review.messageEpoch != null) existing else {
            if (!canGrantCloud(review, grant)) return
            cloudConsent.replace(existing, grant, review.choice) ?: run {
                refreshCloudConsent()
                state.value = state.value.copy(review = null, cloudConsentNotice = "Cloud consent could not be saved. Nothing was sent.")
                return
            }
        }
        val expectedStatus = cloudConsent.status(expected, review.choice)
        if (!CompanionCloudConsentPolicy.canReview(expectedStatus)) {
            state.value = state.value.copy(review = null, cloudConsentStatus = expectedStatus)
            return
        }
        val expectedCaptured = if (review.messageEpoch == null) null else {
            val current = capturedConsent.read()
            if (current != review.capturedConsent || capturedConsent.status(current, review.choice) != review.capturedConsentStatus) {
                state.value = state.value.copy(review = null)
                return
            }
            if (grant == null) current else {
                if (!canGrantCapturedContext(review, grant)) return
                capturedConsent.replace(current, grant, review.choice, review.capturedAuthority) ?: run {
                    refreshCloudConsent()
                    state.value = state.value.copy(review = null, capturedConsentNotice = "Message sharing grant could not be saved. Nothing was sent.")
                    return
                }
            }
        }
        val expectedCapturedStatus = expectedCaptured?.let { capturedConsent.status(it, review.choice) }
        if (expectedCapturedStatus != null && !CompanionCloudConsentPolicy.canReview(expectedCapturedStatus) ||
            automatic && !CompanionConsentScope.CAPTURED_CONTEXT.allowsAutomatic(expectedCapturedStatus?.name, true) ||
            review.messageEpoch != null && (data.messageConsentAuthority() != review.capturedAuthority ||
                data.messageConsentSources() != review.capturedSources ||
                grant != null && !CompanionConsentScope.CAPTURED_CONTEXT.allowsAutomatic(expectedCapturedStatus?.name, true))) {
            state.value = state.value.copy(review = null)
            return
        }
        // Explicit review or an independently persistent, current message-context grant.
        // Both general and message-scope consent are checked again at every transport boundary.
        fun currentConsent() = cloudConsent.read() == expected &&
            cloudConsent.status(expected, review.choice) == expectedStatus &&
            (review.messageEpoch?.let {
                SystemClock.elapsedRealtime() < review.messageReviewDeadline && data.latestContextAllowed(it) &&
                    data.messageConsentAuthority() == review.capturedAuthority &&
                    data.messageConsentSources() == review.capturedSources &&
                    expectedCaptured != null && capturedConsent.read() == expectedCaptured &&
                    capturedConsent.status(expectedCaptured, review.choice) == expectedCapturedStatus &&
                    (!automatic || CompanionConsentScope.CAPTURED_CONTEXT.allowsAutomatic(expectedCapturedStatus?.name, true))
            } ?: true)
        // Only called on Dispatchers.IO by the request transport. Verify the exact receipt,
        // present eligibility and exact sanitized payload again, including before the POST,
        // not just a possibly stale epoch or a newer message with identical wording.
        fun currentCapturedMessage(): Boolean {
            val snapshot = review.messageEpoch ?: return true
            val current = data.latestContext(snapshot, review.lookupHistory, review.messageTarget, review.lookupReceipt) { active() && currentConsent() &&
                providers.choice() == review.choice } ?: return false
            val payload = if (review.includeConversation)
                CompanionMessageContextPayload.buildConversation(review.question.text, current.source, current.contextBodies,
                    current.contextComplete && (review.lookupHistory || review.lookupReceipt == null),
                    review.previousQuestion, review.previousAnswer, ASSISTANT_CONTEXT_LIMIT)
            else CompanionMessageContextPayload.build(review.question.text, current.source, current.body, ASSISTANT_CONTEXT_LIMIT)
            return current.source in review.capturedSources && current.receipt == review.messageReceipt &&
                current.contextReceipts == review.contextReceipts &&
                current.conversationId == review.conversationId && review.contextBinding?.matches(current.binding()) == true &&
                payload == review.payload && currentConsent()
        }
        // Bind accepted results to the actual grants after any reviewed grant replacement.
        val capturedResultAuthority = review.messageEpoch?.let { epoch ->
            ResultAuthority(review.choice, epoch, review.messageReviewDeadline,
                CompanionResultConsent(expected, expectedStatus, checkNotNull(expectedCaptured), checkNotNull(expectedCapturedStatus)),
                checkNotNull(review.capturedAuthority), review.capturedSources.toList())
        }
        val call = IntelligenceRequest(review.question, review.choice.provider, review.choice,
            transport = assistantTransport)
        request = call
        contextRequestEpoch = review.messageEpoch
        contextRequestDeadline = review.messageReviewDeadline
        state.value = state.value.copy(review = null, busy = true, cloudConsentStatus = expectedStatus, cloudConsentNotice = null,
            capturedConsentStatus = expectedCapturedStatus ?: state.value.capturedConsentStatus, capturedConsentNotice = null)
        operation = scope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    val store = NovaBrainConnectionStore(context, review.choice.provider)
                    val result = call.execute(read = {
                        check(review.choice.provider != AssistantProvider.NOVA_BRAIN || !preview.isEnabled())
                        store.read()
                    }, allowed = {
                        active() && providers.choice() == review.choice && currentConsent() && currentCapturedMessage()
                    }, approvedText = review.payload)
                    // The network result is not display authority. Check the exact
                    // retained receipt/bodies once more under current owner scope.
                    if (review.messageEpoch != null && !currentCapturedMessage()) throw CancellationException("Captured context retired")
                    result
                }
                if (active() && request === call && call.active && providers.choice() == review.choice && currentConsent()) {
                    if (review.messageEpoch == null) append(reply)
                    else {
                        localEpoch = review.messageEpoch
                        contextResultDeadline = review.messageReviewDeadline
                        resultAuthority = checkNotNull(capturedResultAuthority)
                        if (reply.cloud && review.contextBinding != null)
                            liveContext = LiveContext(review.contextBinding, review.question.text, reply.answer,
                                review.lookupHistory, review.messageTarget, checkNotNull(capturedResultAuthority))
                        state.value = state.value.copy(localResult = reply,
                            localPermissionRevision = data.revision())
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (active() && request === call && currentConsent()) {
                    val failure = IntelligenceExchange(review.question.text,
                        "The selected provider is unavailable. A submitted request may have been charged.")
                    if (review.messageEpoch == null) append(failure)
                    else {
                        localEpoch = review.messageEpoch
                        contextResultDeadline = review.messageReviewDeadline
                        resultAuthority = checkNotNull(capturedResultAuthority)
                        state.value = state.value.copy(localResult = failure, localPermissionRevision = data.revision())
                    }
                }
            } finally {
                if (request === call) {
                    request = null
                    contextRequestEpoch = null
                    contextRequestDeadline = 0L
                    state.value = state.value.copy(busy = false)
                }
            }
        }
    }

    fun cancelReview() { state.value = state.value.copy(review = null) }
    fun cancelRequest() {
        cancelLocal()
        cancelCloudRequest()
    }
    private fun cancelCloudRequest() {
        request?.cancel()
        request = null
        contextRequestEpoch = null
        contextRequestDeadline = 0L
        operation?.cancel()
        operation = null
        state.value = state.value.copy(busy = false)
    }
    fun newReminder() {
        if (active() && state.value.memoryReady && !state.value.busy && !state.value.memorySaving && state.value.review == null)
            state.value = state.value.copy(reminder = CompanionReminderDraft("", null, null))
    }
    fun clearReminder() { state.value = state.value.copy(reminder = null) }
    /** Explicit minimize waits for an authorised encrypted write; forced loss of
     * authority still retires immediately. No background lease or plaintext cache. */
    fun minimizeWhenSettled(onReady: () -> Unit) {
        if (!active() || !state.value.memorySaving) { onReady(); return }
        if (minimizeOperation?.isActive == true) return
        minimizeOperation = scope.launch {
            current.first { !it.memorySaving }
            if (active()) onReady()
        }
    }
    fun retire() {
        attached = false
        minimizeOperation?.cancel()
        minimizeOperation = null
        localVisibility?.cancel()
        localVisibility = null
        previousLocalIntent = null
        memoryOperation?.cancel()
        memoryOperation = null
        connectionOperation?.cancel()
        connectionOperation = null
        incomingConnectionOperation?.cancel()
        incomingConnectionOperation = null
        cancelRequest()
        state.value = State()
        companionConversationLease.release(this)
    }
    private fun append(exchange: IntelligenceExchange) {
        if (!active()) return
        previousLocalIntent = null
        val id = state.value.memoryId
        if (id == null) {
            state.value = state.value.copy(exchanges = (state.value.exchanges + exchange).takeLast(ConversationMemoryCodec.LIMIT))
        } else {
            // Never present a durable turn before its authenticated commit completes.
            // While writing, the previous verified history remains visible.
            memoryWork(retainThreadOnFailure = true) { memory.append(id, exchange) }
        }
    }
}


