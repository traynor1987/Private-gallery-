package uk.co.traynor.privategallery.intelligence

import uk.co.traynor.privategallery.ui.NovaPanelAction
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Today
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaIlluminatedIcon
import uk.co.traynor.privategallery.ui.NovaSegment
import uk.co.traynor.privategallery.ui.NovaSegments
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.AssistantProviderPicker
import uk.co.traynor.privategallery.core.brain.rememberAssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.launcher.novaNotificationSwipe
import uk.co.traynor.privategallery.launcher.GuardianAlertDialog
import uk.co.traynor.privategallery.launcher.GuardianTheme
import uk.co.traynor.privategallery.launcher.LauncherExpandedWidth
import uk.co.traynor.privategallery.launcher.guardianCardColors
import uk.co.traynor.privategallery.novaos2.NovaSurfaceBarAppearance
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState
import org.json.JSONObject

internal enum class IntelligenceTab { BRIEFING, ASK_NOVA, INSIGHTS }

internal class IntelligenceConversation(initialTab: IntelligenceTab = IntelligenceTab.BRIEFING) {
    val history = mutableStateOf(emptyList<IntelligenceExchange>())
    val input = mutableStateOf("")
    val taskDate = mutableStateOf<LocalDate?>(null)
    val showCoverChat = mutableStateOf(initialTab == IntelligenceTab.ASK_NOVA)
    val showInsights = mutableStateOf(initialTab == IntelligenceTab.INSIGHTS)
    val selectedTab: IntelligenceTab
        get() = when {
            showInsights.value -> IntelligenceTab.INSIGHTS
            showCoverChat.value -> IntelligenceTab.ASK_NOVA
            else -> IntelligenceTab.BRIEFING
        }
    val conversationId = mutableStateOf(IntelligenceWorkspace.newRecordId())
    val retry = mutableStateOf<IntelligenceQuestion?>(null)

    fun clear() {
        history.value = emptyList()
        input.value = ""
        taskDate.value = null
        retry.value = null
        conversationId.value = IntelligenceWorkspace.newRecordId()
    }
}

private data class IntelligenceConfirmation(val title: String, val detail: String, val label: String, val action: () -> Unit)

@Composable
internal fun IntelligenceScreen(
    active: Boolean,
    guardianVisible: Boolean,
    protectedBySanctuary: Boolean,
    openPrivate: (() -> Unit)?,
    openDestination: (IntelligenceDestination) -> Boolean,
    workspace: IntelligenceWorkspace? = null,
    apps: List<IntelligenceApp> = emptyList(),
    openApp: (String) -> Boolean = { false },
    openEvidence: (String) -> Boolean = { false },
    onBack: (() -> Unit)? = null,
    emailProvider: IntelligenceEmailProvider = disconnectedIntelligenceEmail,
    conversation: IntelligenceConversation = remember(protectedBySanctuary) { IntelligenceConversation() },
    openPrivateAt: ((IntelligenceTab) -> Unit)? = null,
) {
    GuardianTheme {
        Surface(Modifier.fillMaxSize().testTag("nova-home-intelligence"), color = MaterialTheme.colorScheme.background) {
            if (active) key(protectedBySanctuary) {
                NovaSurfaceBarAppearance()
                val openPrivateOnSelectedTab: (() -> Unit)? =
                    openPrivateAt?.let { open -> { open(conversation.selectedTab) } } ?: openPrivate
                IntelligenceContent(guardianVisible, protectedBySanctuary, openPrivateOnSelectedTab, openDestination,
                    workspace, apps, openApp, openEvidence, onBack, emailProvider, conversation)
            } else {
                // Keep the incoming page visible while the pager settles. Its data is loaded by the active page.
                Column(Modifier.fillMaxSize().novaScene().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    IntelligenceHeader()
                    IntelligenceGreeting(ZonedDateTime.now(), Modifier.testTag("intelligence-incoming-briefing"))
                    // Same card geometry as the active page, without reading or exposing private
                    // data while merely swiping. Authenticated readers still start on activation.
                    IntelligenceCard("Daily briefing") {
                        Text(if(protectedBySanctuary) "Sanctuary active · private summaries paused" else "Briefing opens when the page settles",color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(!protectedBySanctuary)Text("Guardian and provider status pending",style=MaterialTheme.typography.bodySmall)
                    }
                    if(guardianVisible)IntelligenceCard("Guardian") {Text(if(protectedBySanctuary)"Private review paused" else "Protected review",style=MaterialTheme.typography.bodySmall)}
                    if(!protectedBySanctuary)IntelligenceCard("Tasks & calendar") {Text("Unlock Primary Space for private summaries.",style=MaterialTheme.typography.bodySmall)}
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntelligenceContent(
    guardianVisible: Boolean,
    protectedBySanctuary: Boolean,
    openPrivate: (() -> Unit)?,
    openDestination: (IntelligenceDestination) -> Boolean,
    workspace: IntelligenceWorkspace?,
    apps: List<IntelligenceApp>,
    openApp: (String) -> Boolean,
    openEvidence: (String) -> Boolean,
    onBack: (() -> Unit)?,
    emailProvider: IntelligenceEmailProvider,
    chatSession: IntelligenceConversation,
) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val archiveRevision by GuardianCaptureStore.archiveChanges.collectAsState()
    val briefingRevision by IntelligenceBriefings.revision.collectAsState()
    val ownerScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    var guardian by remember { mutableStateOf<IntelligenceGuardian?>(null) }
    var guardianState by remember { mutableStateOf("Checking Guardian…") }
    var connection by remember { mutableStateOf("Checking local configuration…") }
    val previewStore = remember(context) { OwnerPreviewStore(context) }
    val providers = remember(context) { AssistantProviderSelection(context) }
    val selectedProvider = rememberAssistantProviderChoice(providers)
    var ownerPreviewEnabled by remember(context) { mutableStateOf(false) }
    var email by remember(emailProvider) { mutableStateOf<String?>(
        if (emailProvider === disconnectedIntelligenceEmail) "No email provider connected" else null
    ) }
    var agenda by remember { mutableStateOf<Result<IntelligenceAgenda>?>(null) }
    var agendaRevision by remember { mutableIntStateOf(0) }
    var chat by chatSession.history
    var saved by remember(workspace) { mutableStateOf<List<SavedConversation>?>(null) }
    var work by remember(workspace) { mutableStateOf<String?>(null) }
    var goal by remember(workspace) { mutableStateOf<Result<String?>?>(null) }
    var insights by chatSession.showInsights
    var diagnostics by remember { mutableStateOf(false) }
    var retry by chatSession.retry
    var conversationId by chatSession.conversationId
    var cloudCall by remember { mutableStateOf<IntelligenceRequest?>(null) }
    var input by chatSession.input
    var localBusy by remember { mutableStateOf(false) }
    var memoryBusy by remember { mutableStateOf(false) }
    var memoryReady by remember { mutableStateOf(false) }
    var launcherMemoryId by remember { mutableStateOf<String?>(null) }
    var primaryRememberedId by remember { mutableStateOf<String?>(null) }
    val coverMemory = workspace == null && openPrivate != null && !protectedBySanctuary
    val launcherMemory = remember(context, lifecycle, coverMemory) {
        LauncherConversationMemory(context) {
            coverMemory && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
                WorkingState.decode(NovaSystemConfig(context, "working-mode").read()?.let(::JSONObject))
                    .active?.driving != true
        }
    }
    val busy = localBusy || cloudCall != null || memoryBusy || ((coverMemory || workspace != null) && !memoryReady)
    var feedback by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<IntelligenceConfirmation?>(null) }
    var manageMemory by remember { mutableStateOf(false) }
    var scheduleOpen by remember { mutableStateOf(false) }
    var privatePrompt by remember { mutableStateOf(false) }
    var taskDate by chatSession.taskDate
    val privateAllowed = !protectedBySanctuary && workspace != null
    val today = now.toLocalDate()

    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    DisposableEffect(lifecycle, ownerScope, workspace, coverMemory) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                confirmation = null
                cloudCall?.cancel()
                cloudCall = null
                ownerScope.coroutineContext.cancelChildren()
                guardian = null
                guardianState = "Checking Guardian…"
                if (emailProvider !== disconnectedIntelligenceEmail) email = null
                goal = null
                memoryReady = false
                memoryBusy = false
                primaryRememberedId = null
                launcherMemoryId = null
                if (workspace != null || coverMemory) {
                    chatSession.clear()
                    saved = null
                    agenda = null
                    work = null
                    manageMemory = false
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { cloudCall?.cancel(); lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(lifecycle, briefingRevision) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                now = ZonedDateTime.now()
                delay(30_000)
            }
        }
    }
    LaunchedEffect(lifecycle, archiveRevision, now.toEpochSecond() / 60, guardianVisible, protectedBySanctuary) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            when {
                protectedBySanctuary -> { guardian = null; guardianState = "Briefing paused during Sanctuary" }
                !guardianVisible -> { guardian = null; guardianState = "Guardian briefing hidden in launcher settings" }
                else -> {
                    fun allowed() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        intelligencePrivateAllowed(context)
                    if (!allowed()) { guardian = null; guardianState = "Guardian briefing unavailable while locked" }
                    else {
                        loadIntelligenceGuardianBriefing(
                            allowed = ::allowed,
                            readStatus = { withContext(Dispatchers.IO) { intelligenceGuardianStatus(context) } },
                            readSummary = { withContext(Dispatchers.IO) { intelligenceGuardian(context, today, now.zone) } },
                            publish = { summary, status ->
                                // Keep the last admitted summary during a same-session refresh.
                                // A failed load, hidden briefing or lost authority must clear it.
                                if (summary != null || status == "Encrypted archive unavailable") guardian = summary
                                guardianState = status
                            },
                        )
                        if (!allowed()) { guardian = null; guardianState = "Guardian briefing unavailable while locked" }
                    }
                }
            }
        }
    }
    LaunchedEffect(lifecycle, privateAllowed, emailProvider) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (protectedBySanctuary) return@repeatOnLifecycle
            val (previewEnabled, connectionStatus) = withContext(Dispatchers.IO) {
                runCatching {
                    val enabled = previewStore.isEnabled()
                    enabled to if (enabled) "Owner Preview enabled · synthetic question only" else intelligenceConnection(context)
                }.getOrDefault(false to "Connection settings unavailable · local commands available")
            }
            ownerPreviewEnabled = previewEnabled
            connection = connectionStatus
            email = if (!privateAllowed && emailProvider !== disconnectedIntelligenceEmail) "Unlock Primary Space for email"
            else withContext(Dispatchers.IO) {
                runCatching {
                    emailProvider.authorisedSummary()?.let { "${it.providerLabel} · ${it.importantUnread} important unread" }
                        ?: "No email provider connected"
                }.getOrDefault("Email summary unavailable")
            }
        }
    }
    LaunchedEffect(workspace, privateAllowed, now.toEpochSecond() / 60, agendaRevision, lifecycle) {
        if (privateAllowed) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            work = withContext(Dispatchers.IO) {
                runCatching { checkNotNull(workspace).workSummary() }.getOrDefault("Work summary unavailable")
            }
            goal = withContext(Dispatchers.IO) {
                runCatching { checkNotNull(workspace).personalGoal() }
            }
            agenda = withContext(Dispatchers.IO) {
                runCatching { checkNotNull(workspace).agenda(today, today.plusDays(7), now.zone, includeOverdue = true) }
            }
        } else {
            agenda = null
            goal = null
        }
    }
    LaunchedEffect(workspace, privateAllowed, coverMemory, lifecycle) {
        if (!privateAllowed) {
            saved = null
            if (openPrivate == null) {
                chat = emptyList()
                input = ""
                confirmation = null
            }
        }
        if (privateAllowed || coverMemory) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                if (privateAllowed) {
                    val privateWorkspace = checkNotNull(workspace)
                    val result = withContext(Dispatchers.IO) { runCatching {
                        privateWorkspace.conversations() to privateWorkspace.rememberedConversation()
                    } }
                    if (privateWorkspace.permitted()) {
                        result.getOrNull()?.let { (history, remembered) ->
                            saved = history
                            remembered?.let {
                                chat = it.exchanges
                                conversationId = it.id
                                primaryRememberedId = it.id
                            }
                        }
                    }
                } else {
                    val result = withContext(Dispatchers.IO) { runCatching { launcherMemory.load() } }
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && intelligencePrivateAllowed(context)) {
                        result.getOrNull()?.let { remembered ->
                            launcherMemoryId = remembered.id
                            chat = remembered.exchanges
                        }
                        if (result.isFailure) feedback = "Encrypted launcher chat memory is unavailable."
                    }
                }
            } finally {
                memoryReady = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
        }
    }

    fun addExchange(exchange: IntelligenceExchange) {
        chat = (chat + exchange).takeLast(if (coverMemory) ConversationMemoryCodec.LIMIT else IntelligenceWorkspace.HISTORY_LIMIT)
        val primaryId = primaryRememberedId?.takeIf { it == conversationId }
        val launcherId = launcherMemoryId
        // Only approved, successfully returned manual cloud questions enter shared cover history.
        // Local summaries/Guardian results and synthetic preview replies are never bridged.
        if (primaryId == null && (launcherId == null || !exchange.cloud || exchange.providerChoice == null)) return
        val snapshot = chat
        memoryBusy = true
        ownerScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (primaryId != null && workspace != null) {
                    val result = withContext(Dispatchers.IO) { workspace.appendRememberedConversation(primaryId, snapshot) }
                    if (workspace.permitted()) {
                        if (result == null) primaryRememberedId = null
                        else saved = result
                    }
                } else if (coverMemory && launcherId != null) {
                    val result = withContext(Dispatchers.IO) { launcherMemory.append(launcherId, exchange) }
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && intelligencePrivateAllowed(context)) {
                        launcherMemoryId = result?.id
                        if (result?.id != launcherId) chat = result?.exchanges.orEmpty()
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                feedback = "Chat memory could not save this reply."
                primaryRememberedId = null
                launcherMemoryId = null
            } finally { memoryBusy = false }
        }
    }

    fun respond(question: String, answer: String, cloud: Boolean = false) {
        addExchange(IntelligenceExchange(question, answer, cloud))
    }

    fun <T> runWork(error: String, work: (Job) -> T, done: (T) -> Unit) {
        if (localBusy || memoryBusy || cloudCall != null || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        localBusy = true
        feedback = null
        ownerScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val operation = coroutineContext.job
                val result = withContext(Dispatchers.IO) { work(operation) }
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) done(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                feedback = error
            } finally {
                localBusy = false
            }
        }
    }

    fun confirm(title: String, detail: String, label: String, action: () -> Unit) {
        confirmation = IntelligenceConfirmation(title, detail, label, action)
    }

    fun requirePrivate(question: String, context: String = "") {
        val response = when {
            protectedBySanctuary -> "Private assistant actions are paused during Sanctuary."
            openPrivate == null -> "The private workspace is temporarily unavailable."
            else -> "Open the private briefing to use your Primary records."
        }
        respond(question, listOf(context, response).filter(String::isNotEmpty).joinToString("\n"))
        privatePrompt = openPrivate != null && !protectedBySanctuary
    }

    fun navigate(destination: IntelligenceDestination) {
        if (!openDestination(destination)) feedback = "This destination is unavailable under the current protection settings."
    }

    fun checkCloudChat() {
        if (protectedBySanctuary) return
        runWork("Nova Brain connection settings are unavailable.", work = {
            val choice = providers.choice()
            val provider = choice.provider
            val preview = if (provider == AssistantProvider.NOVA_BRAIN) previewStore.read() else null
            if (provider == AssistantProvider.LOCAL_ONLY) "Local-only is active."
            else if (!intelligencePrivateAllowed(context)) "Cloud chat is paused during Sanctuary."
            else if (preview != null) {
                val status = OwnerPreviewClient().check(preview) {
                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        providers.choice() == choice && intelligencePrivateAllowed(context) && previewStore.isCurrent(preview)
                }
                when {
                    !status.armed -> "Owner Preview authenticated · paid analysis off"
                    !status.allowed -> "Owner Preview authenticated · paid requests unavailable"
                    else -> "Owner Preview authenticated · ${status.remaining} approved requests remaining"
                }
            } else {
                val configuration = NovaBrainConnectionStore(context, provider).read()
                if (configuration == null) "${provider.title} is disconnected. Configure it in Settings."
                else try {
                    val status = IntelligenceCloud().status(configuration, provider)
                    status.unavailableFor(provider) ?: buildString {
                        append("${provider.title} is authenticated")
                        status.allowanceSummary?.let { append(" · $it") }
                    }
                } catch (missing: IntelligenceRouteUnavailable) {
                    if (provider == AssistantProvider.OPENAI_GATEWAY)
                        "The assistant route is unavailable on the configured OpenAI gateway."
                    else checkNotNull(missing.message)
                } catch (failure: CloudTeacherException) {
                    failure.failure.userMessage
                }
            }
        }) { status -> connection = status }
    }

    fun askCloud(question: IntelligenceQuestion, includeContext: Boolean = false) {
        if (protectedBySanctuary) {
            respond(question.text, "Cloud questions are paused during Sanctuary. Local app shortcuts are available.")
            return
        }
        val choice = providers.choice()
        val provider = choice.provider
        if (provider == AssistantProvider.LOCAL_ONLY) {
            respond(question.text, "Local-only is active. Try local commands for your day, shift, tasks or important messages.")
            return
        }
        if (!choice.manualAccess.allowsReview()) {
            respond(question.text, "Manual cloud questions are denied for this provider. Review AI provider settings.")
            return
        }
        if (ownerPreviewEnabled && provider == AssistantProvider.NOVA_BRAIN) {
            val test = OwnerPreviewTest.ASK_NOVA
            if (!question.text.equals(test.fixture, ignoreCase = true)) {
                respond(question.text, "Owner Preview accepts only “${test.fixture}”. Local commands are still available.")
                return
            }
            confirm("Send synthetic question to Owner Preview?",
                "Only this fixed question goes to the isolated Nova Brain preview and OpenAI. It uses one approved request.\n\n${test.fixture}",
                "Send question") {
                runWork("Owner Preview did not return a reply. Check its connection and allowance before sending again.",
                    work = { operation ->
                        val preview = checkNotNull(previewStore.read())
                        OwnerPreviewClient().send(preview, test, approved = true) {
                            operation.isActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                                intelligencePrivateAllowed(context) && (workspace == null || workspace.permitted()) &&
                                providers.choice() == choice && previewStore.isCurrent(preview)
                        }
                    }) { reply -> respond(test.fixture, reply.text, cloud = true) }
            }
            return
        }
        val previous = if (includeContext) chat.takeLastWhile { it.cloud && it.providerChoice == choice }.takeLast(ConversationMemoryCodec.CONTEXT_LIMIT).map { it.question to it.answer } else emptyList()
        val payload = assistantConversationFollowUp(question.text, previous, ASSISTANT_QUESTION_LIMIT)
        val detail = if (payload == question.text)
            "Only this question goes to ${provider.dataRecipients}. Paid limits apply."
        else "This question and the exact excerpts of recent exchanges with the selected provider below go to ${provider.dataRecipients}. Paid limits apply."
        confirm("Send one question to ${provider.title}?", "$detail\n\n$payload", "Send question") {
            if (providers.choice() != choice) {
                feedback = "The AI provider or connection changed. Review the question again."
                return@confirm
            }
            if (cloudCall == null && !localBusy && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                val request = IntelligenceRequest(question, provider, choice)
                cloudCall = request
                retry = question.takeIf { payload == it.text }
                ownerScope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            val store = NovaBrainConnectionStore(context, provider)
                            request.execute({
                                check(provider != AssistantProvider.NOVA_BRAIN || !previewStore.isEnabled())
                                store.read()
                            }, allowed = {
                                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && intelligencePrivateAllowed(context) &&
                                    (workspace == null || workspace.permitted()) && providers.choice() == choice
                            }, approvedText = payload)
                        }
                        if (cloudCall === request && request.active && providers.choice() == choice &&
                            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            if (result.cloud) retry = null
                            addExchange(result)
                        }
                    } catch (cancelled: CancellationException) {
                        if (cloudCall === request && request.active) feedback = "Cloud request stopped. Check your connection before retrying."
                        throw cancelled
                    } catch (_: Exception) {
                        if (cloudCall === request) respond(question.text, "${provider.title} is unavailable. A submitted request may have been charged.")
                    } finally {
                        if (cloudCall === request) cloudCall = null
                    }
                }
            }
        }
    }

    fun send() {
        val question = input.trim()
        if (question.isEmpty() || busy || confirmation != null) return
        input = ""
        focus.clearFocus()
        privatePrompt = false
        feedback = null
        retry = null
        val pendingDue = taskDate
        taskDate = null
        val parsed = intelligenceCommand(question, today)
        val command = if (pendingDue != null && parsed is IntelligenceCommand.Ask)
            IntelligenceCommand.CreateTask(question.take(200), pendingDue) else parsed
        when (command) {
            IntelligenceCommand.Greeting -> if (providers.current() == AssistantProvider.LOCAL_ONLY) {
                respond(question, "Hi! I’m here on this device. How can I help?")
            } else askCloud(IntelligenceQuestion(question), includeContext = true)
            IntelligenceCommand.Help -> respond(question,
                "Try “My day”, “My shift”, “Important messages”, “Find shopping” or “Add task for tomorrow: Call the garage”. Other questions need cloud consent.")
            IntelligenceCommand.Clock -> respond(question, now.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)))
            IntelligenceCommand.Work -> if (!privateAllowed) requirePrivate(question) else {
                runWork("Work summary unavailable.", { checkNotNull(workspace).workSummary() }) { respond(question, it) }
            }
            is IntelligenceCommand.Briefing -> {
                val counts = guardian
                val message = if (command.day == today && counts != null)
                    "Guardian captured ${counts.newToday} today. ${counts.importantToday} flagged for attention." else ""
                if (!privateAllowed) {
                    requirePrivate(question, message)
                } else {
                    runWork("Could not read the private agenda.", work = {
                        checkNotNull(workspace).assistantAgenda(command.day, command.day.plusDays(1), now.zone, command.day == today)
                    }) { brief ->
                        respond(question, listOfNotNull(message.takeIf(String::isNotEmpty),
                            "Tasks · assistant read access is blocked; open Nova Tasks for your tasks.", agendaLine("Calendar", brief.events),
                            agendaLine("Calendar reminders", brief.reminders)).joinToString("\n"))
                    }
                }
            }
            IntelligenceCommand.Notifications -> respond(question, guardian?.let {
                "${it.newToday} messages captured today. ${it.importantToday} flagged for attention. Open Safe Notifications for the approved list."
            } ?: guardianState)
            IntelligenceCommand.Held, IntelligenceCommand.Inbox -> {
                val held = command == IntelligenceCommand.Held
                val destination = if (held) IntelligenceDestination.HELD else IntelligenceDestination.GUARDIAN
                confirm(if (held) "Open held messages?" else "Open Guardian Inbox?",
                    "Guardian will apply its own authentication and review rules.", "Open Guardian") { navigate(destination) }
            }
            is IntelligenceCommand.Open -> {
                val destination = intelligenceDestination(command.name)
                val app = intelligenceApp(command.name, apps)
                when {
                    destination == IntelligenceDestination.GUARDIAN ->
                        confirm("Open Guardian Inbox?", "Guardian will apply its own authentication and review rules.",
                            "Open Guardian") { navigate(destination) }
                    destination != null -> navigate(destination)
                    app != null -> confirm("Open ${app.label}?", "Nova Launcher will check whether this app can open.",
                        "Open app") { if (!openApp(app.component)) feedback = "This app is unavailable." }
                    else -> respond(question, "That app is outside the assistant's approved destinations.")
                }
            }
            is IntelligenceCommand.CreateTask -> if (!privateAllowed) requirePrivate(question) else {
                val id = IntelligenceWorkspace.newRecordId()
                val detail = listOfNotNull(command.title, command.due?.format(IntelligenceWorkspace.dateFormat)).joinToString("\n")
                confirm("Create this task?", detail, "Create task") {
                    runWork("The task could not be saved. Check Nova Tasks before trying again.",
                        work = { checkNotNull(workspace).createTask(id, command.title, command.due) }) {
                        agendaRevision++
                        respond(question, "Task saved in Nova Tasks.")
                    }
                }
            }
            is IntelligenceCommand.CreateNote -> if (!privateAllowed) requirePrivate(question) else {
                if (command.title.isBlank()) respond(question, "The note needs a title.") else {
                    val id = IntelligenceWorkspace.newRecordId()
                    confirm("Create this note?", listOf(command.title, command.body).filter(String::isNotEmpty).joinToString("\n"), "Create note") {
                        runWork("The note could not be saved. Check Nova Notes before trying again.",
                            work = { checkNotNull(workspace).createNote(id, command.title, command.body) }) {
                            respond(question, "Note saved in Nova Notes.")
                        }
                    }
                }
            }
            is IntelligenceCommand.Find -> if (!privateAllowed) requirePrivate(question) else {
                runWork("The local search could not finish.", work = { checkNotNull(workspace).find(command.query) }) { matches ->
                    respond(question, matches.joinToString("\n") { (area, title) ->
                        "${area.name.lowercase().replaceFirstChar { it.titlecase() }} · $title"
                    }.ifEmpty { "No matching notes or calendar records. Protected notebooks can be searched in Nova Notes." } +
                        "\nTasks were not searched: assistant task read access is blocked. Open Nova Tasks.")
                }
            }
            IntelligenceCommand.LatestHeldEvidence -> {
                if (protectedBySanctuary || !guardianVisible) respond(question, "The Guardian briefing is unavailable.")
                else confirm("Open the latest held evidence?", "Guardian will authenticate you and apply the record’s existing hold.",
                    "Open evidence") {
                    runWork("Guardian evidence is unavailable.", { latestHeldIntelligenceEvidence(context) }) { id ->
                        if (id == null) respond(question, "Guardian has no held evidence to open.")
                        else if (!openEvidence(id)) feedback = "Guardian evidence is unavailable."
                    }
                }
            }
            is IntelligenceCommand.Evidence -> confirm("Open Guardian evidence?", "Guardian will authenticate you before opening this record.",
                "Open evidence") { if (!openEvidence(command.id)) feedback = "Guardian evidence is unavailable." }
            is IntelligenceCommand.Ask -> askCloud(IntelligenceQuestion(command.question), includeContext = true)
            is IntelligenceCommand.Clarify -> {
                taskDate = command.taskDue
                respond(question, command.instruction)
            }
        }
    }

    var briefing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(briefingRevision, now, protectedBySanctuary) {
        briefing = if (protectedBySanctuary) null else withContext(Dispatchers.IO) {
            runCatching { IntelligenceBriefings.ready(context, now) }.getOrNull()
        }
    }
    val premium = LocalNovaPremium.current
    val greetingPreferences = remember(context) { context.getSharedPreferences("nova_intelligence_appearance", Context.MODE_PRIVATE) }
    var greetingName by remember(greetingPreferences) { mutableStateOf(greetingPreferences.getString("briefing_name", "").orEmpty()) }
    val layout: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IntelligenceGreeting(now, name = greetingName)
            briefing?.let { Text("$it briefing ready", color = MaterialTheme.colorScheme.primary) }
            if (insights) {
                IntelligenceCard("Insights") {
                    Text("On this device · no cloud request", color = MaterialTheme.colorScheme.primary)
                    guardian?.let {
                        Text("${it.safe} low-risk captures · ${it.reviewable} awaiting review")
                        if (it.held > 0) Text("Guardian is protecting ${it.held} messages. Holds stay in place.")
                    } ?: Text(guardianState)
                    Text(work ?: if (privateAllowed) "Checking your shift…" else "Work · unlock Primary Space")
                    agenda?.getOrNull()?.let { data ->
                        Text(data.events.firstOrNull()?.let { "Next calendar entry · $it" } ?: "No events in the next seven days")
                        Text(data.tasks.firstOrNull()?.let { "First outstanding task · $it" } ?: "No tasks due in the next seven days")
                    } ?: Text(if (privateAllowed) "Agenda unavailable" else "Unlock Primary Space for agenda insights.")
                    if (workspace == null && !protectedBySanctuary && openPrivate != null) {
                        TextButton(onClick = openPrivate) { Text("Unlock private insights") }
                    }
                }
            }
            IntelligenceCard("Daily briefing") {
                Text(guardian?.let { "${it.newToday} Guardian captures today · ${it.importantToday} flagged for attention" }
                    ?: "Guardian activity · $guardianState")
                Text(if (protectedBySanctuary) "Sanctuary active · private summaries paused" else "Sanctuary protection inactive",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!protectedBySanctuary) {
                    Text(if (!privateAllowed && emailProvider !== disconnectedIntelligenceEmail)
                        "Unlock Primary Space for email" else email ?: "Checking email connection…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(work ?: if (privateAllowed) "Checking your shift…" else "Work · unlock Primary Space")
                    if (privateAllowed) agenda?.getOrNull()?.let { summary ->
                        summary.events.firstOrNull()?.let { Text("Next event · $it") }
                        summary.tasks.firstOrNull()?.let { Text("Outstanding · $it") }
                        summary.reminders.firstOrNull()?.let { Text("Reminder · $it") }
                    }
                    if (privateAllowed) {
                        val personalGoal = goal
                        if (personalGoal == null) Text("Checking personal goal…")
                        else personalGoal.fold(
                            onSuccess = { Text(it?.let { "Personal goal · $it" } ?: "No personal goal set in Health & Mind") },
                            onFailure = { Text("Personal goal unavailable") },
                        )
                        IntelligenceWeather()
                    }
                    if (premium) NovaPanelAction("Safe Notifications", Icons.Outlined.Notifications,
                        { navigate(IntelligenceDestination.NOTIFICATIONS) })
                    else FlowRow {
                        TextButton(enabled = !busy, onClick = ::checkCloudChat) { Text("Check cloud chat") }
                        TextButton(onClick = { navigate(IntelligenceDestination.NOTIFICATIONS) }) { Text("Safe Notifications") }
                    }
                    Text(connection, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("intelligence-connection"))
                }
            }
            IntelligenceCard("Guardian") {
                Text(guardianState)
                guardian?.let {
                    Text("${it.retained} captured  ·  ${it.safe} safe  ·  ${it.held} held", style = MaterialTheme.typography.titleMedium)
                    Text("${it.pending} awaiting analysis · ${it.reviewable} ready for review", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (it.evidencePresent) "Encrypted archive on this device" else "No preserved captures", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                NovaPanelAction("Open Guardian Inbox", Icons.Outlined.Shield, {
                    confirm("Open Guardian Inbox?", "Guardian will apply its own authentication and review rules.",
                        "Open Guardian") { navigate(IntelligenceDestination.GUARDIAN) }
                }, enabled = guardianVisible && !protectedBySanctuary)
            }
            IntelligenceCard("Tasks & calendar") {
                val upcoming = agenda?.getOrNull()
                when {
                    protectedBySanctuary -> Text("Private briefing paused during Sanctuary")
                    workspace == null -> {
                        Text("Unlock Primary Space to see upcoming tasks, events and reminders.")
                        NovaPanelAction("Unlock private briefing", Icons.Outlined.Lock,
                            { openPrivate?.invoke() }, enabled = openPrivate != null)
                    }
                    agenda == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    upcoming == null -> Text("Tasks and calendar unavailable")
                    else -> {
                        AgendaItems("Tasks", upcoming.tasks, "No tasks due in the next seven days")
                        AgendaItems("Calendar", upcoming.events, "No events in the next seven days")
                        AgendaItems("Reminders", upcoming.reminders, "No reminders on this agenda")
                    }
                }
                FlowRow {
                    TextButton(onClick = { navigate(IntelligenceDestination.TASKS) }) { Text("Nova Tasks") }
                    TextButton(onClick = { navigate(IntelligenceDestination.CALENDAR) }) { Text("Nova Calendar") }
                }
            }
            if (workspace != null && privateAllowed) {
                TextButton(onClick = { scheduleOpen = true }) { Text("Briefing schedule") }
            }
        }
    }

    val conversation: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantProviderPicker(selectedProvider.provider, enabled = !busy && confirmation == null) { picked ->
                if (providers.select(picked)) {
                    retry = null
                    feedback = null
                } else feedback = "Could not save the AI provider."
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = !busy, onClick = {
                    val id = launcherMemoryId
                    if (workspace != null) {
                        runWork("Could not start a new unsaved chat.", { workspace.stopRememberingConversation() }) {
                            primaryRememberedId = null
                            chatSession.clear()
                            privatePrompt = false
                        }
                    } else if (coverMemory && id != null) {
                        runWork("Could not clear remembered launcher chat.", { launcherMemory.newChat(id) }) {
                            launcherMemoryId = it?.id
                            chatSession.clear()
                            chat = it?.exchanges.orEmpty()
                            privatePrompt = false
                        }
                    } else {
                        chatSession.clear()
                        feedback = null
                        privatePrompt = false
                    }
                }) { Text("New chat") }
                if (privateAllowed) {
                    TextButton(onClick = { manageMemory = true }, enabled = !busy) { Text("Chat history") }
                } else if (openPrivate != null && !protectedBySanctuary) {
                    TextButton(onClick = openPrivate, enabled = !busy) { Text("Unlock history") }
                }
            }
            if (coverMemory && memoryReady) {
                if (launcherMemoryId == null) {
                    TextButton(enabled = !busy && confirmation == null, onClick = {
                        confirm("Remember future launcher chats on this device?",
                            "Approved cloud exchanges and owner-entered Companion conversations are shared between Home Ask Nova and Companion. Encrypted, up to 32 exchanges, not Primary or Hidden history. Backup is a separate Primary opt-in. Existing unsaved text is not copied.", "Remember future chats") {
                            runWork("Could not enable encrypted launcher chat memory.", { launcherMemory.enable() }) {
                                launcherMemoryId = it.id
                                chat = it.exchanges
                            }
                        }
                    }) { Text("Remember chats on this device") }
                    if (feedback?.contains("memory", ignoreCase = true) == true) TextButton(enabled = !busy, onClick = {
                        confirm("Delete launcher chat memory?", "This removes the saved launcher transcript.", "Delete memory") {
                            runWork("Could not delete launcher chat memory.", { launcherMemory.disable() }) {
                                launcherMemoryId = null; chatSession.clear()
                            }
                        }
                    }) { Text("Delete launcher memory") }
                } else {
                    TextButton(enabled = !busy && confirmation == null, onClick = {
                        confirm("Turn off and delete launcher chat memory?", "This removes the remembered conversation shared with Companion.", "Delete memory") {
                            runWork("Could not delete launcher chat memory.", { launcherMemory.disable() }) {
                                launcherMemoryId = null; chatSession.clear()
                            }
                        }
                    }) { Text("Turn off & delete memory") }
                }
            }
            val scroll = rememberScrollState()
            LaunchedEffect(chat, busy, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (chat.isEmpty() && !busy && retry == null) {
                    Text("What can I help with?", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() })
                    Text("Local commands work offline. Cloud questions need your approval.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (ownerPreviewEnabled && !protectedBySanctuary) {
                        val sample = OwnerPreviewTest.ASK_NOVA.fixture
                        SuggestionChip(onClick = { input = sample; send() }, label = { Text("Ask Nova Owner Preview") })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("My day", "My shift", "Important messages", "Help").forEach { suggestion ->
                            SuggestionChip(onClick = { input = suggestion; send() }, label = { Text(suggestion) })
                        }
                        SuggestionChip(onClick = { navigate(IntelligenceDestination.NOTES) }, label = { Text("Open Nova Notes") })
                        SuggestionChip(onClick = { navigate(IntelligenceDestination.TASKS) }, label = { Text("Open Nova Tasks") })
                    }
                }
                chat.forEach { message ->
                    QuestionBubble(message.question)
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        modifier = Modifier.fillMaxWidth(.94f)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(when {
                                message.cloud -> message.providerChoice?.provider?.title ?: "Nova · cloud"
                                message.providerChoice != null -> "${message.providerChoice.provider.title} · request unavailable"
                                else -> "Nova · on device"
                            },
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(message.answer, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (privatePrompt) TextButton(onClick = { openPrivate?.invoke() }) { Text("Continue in private briefing") }
                cloudCall?.let { call ->
                    QuestionBubble(call.question.text)
                    Text("Waiting for ${call.provider?.title ?: "Nova Brain"}…", color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = {
                        call.cancel()
                        cloudCall = null
                        respond(call.question.text, "Stopped waiting. The server may have already processed this request.")
                    }) { Text("Cancel request") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                else retry?.let { question ->
                    TextButton(onClick = { askCloud(question) }) { Text("Retry with same request ID") }
                }
            }
            IntelligenceInput(input, { input = it.take(600) }, busy, focus) { send() }
        }
    }

    // The cover uses tabs. The inner screen keeps the briefing and chat in sight.
    BoxWithConstraints(Modifier.fillMaxSize().novaScene().then(if (onBack != null) Modifier.safeDrawingPadding() else Modifier)
        .imePadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        val expanded = maxWidth >= (LauncherExpandedWidth - 32).dp
        var showChat by chatSession.showCoverChat
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IntelligenceHeader(onBack) { diagnostics = true }
            feedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (expanded) {
                Row(Modifier.weight(1f).testTag("intelligence-inner"), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        FilterChip(insights, onClick = { insights = !insights }, label = { Text("Insights") })
                        layout(Modifier.weight(1f).fillMaxWidth())
                    }
                    conversation(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                if (premium) NovaSegments(when {
                    insights -> "Insights"
                    showChat -> "Ask Nova"
                    else -> "Briefing"
                }, listOf(
                    NovaSegment("Briefing", Icons.Outlined.Home, { showChat = false; insights = false }),
                    NovaSegment("Ask Nova", Icons.Outlined.ChatBubbleOutline, { showChat = true; insights = false }),
                    NovaSegment("Insights", Icons.Outlined.BarChart, { showChat = false; insights = true }),
                ), Modifier.testTag("intelligence-cover")) else Row(Modifier.testTag("intelligence-cover"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!showChat && !insights, onClick = { showChat = false; insights = false }, label = { Text("Briefing") })
                    FilterChip(showChat, onClick = { showChat = true; insights = false }, label = { Text("Ask Nova") })
                    FilterChip(insights, onClick = { showChat = false; insights = true }, label = { Text("Insights") })
                }
                if (showChat) conversation(Modifier.weight(1f).fillMaxWidth())
                else layout(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    confirmation?.let { pending ->
        GuardianAlertDialog(onDismissRequest = { confirmation = null }, title = { Text(pending.title) },
            text = { Text(pending.detail, Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pending.action()
                }) { Text(pending.label) }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } })
    }
    if (diagnostics) {
        GuardianAlertDialog(onDismissRequest = { diagnostics = false }, title = { Text("Intelligence settings") },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (protectedBySanctuary) Text("Cloud checks paused during Sanctuary.")
                    else {
                        Text(connection)
                        Text("Configure the authenticated server in Nova Brain settings. Checking availability sends no message.")
                        TextButton(enabled = !busy, onClick = ::checkCloudChat) { Text("Check connection") }
                    }
                    if (premium) OutlinedTextField(greetingName, {
                        greetingName = it.filterNot(Char::isISOControl).take(32)
                        greetingPreferences.edit().putString("briefing_name", greetingName.trim()).apply()
                    }, label = { Text("Briefing name") }, singleLine = true,
                        supportingText = { Text("Optional. Shown on the launcher briefing.") })
                    Text("Replies arrive in full. No automatic cloud retries. Chat history stays in encrypted Primary Space when saved.")
                    if (privateAllowed) TextButton(onClick = { diagnostics = false; scheduleOpen = true }) { Text("Edit schedule") }
                }
            }, confirmButton = { TextButton(onClick = { diagnostics = false }) { Text("Close") } })
    }
    if (manageMemory && privateAllowed) {
        GuardianAlertDialog(onDismissRequest = { manageMemory = false }, title = { Text("Chat history") },
            text = {
                Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState())) {
                    Text("Save up to ${IntelligenceWorkspace.CHAT_LIMIT} chats in encrypted Primary Space. Save & continue remembers this chat, including new replies, and resumes it after unlocking. Only the last ${IntelligenceWorkspace.HISTORY_LIMIT} replies per chat are saved. History stays on this device and is not backed up.")
                    when {
                        saved == null -> Text("History unavailable")
                        saved.orEmpty().isEmpty() -> Text("No saved conversation", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    saved.orEmpty().forEach { item ->
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(item.exchanges.first().question, maxLines = 2, style = MaterialTheme.typography.titleSmall)
                        Row {
                            TextButton(onClick = {
                                chatSession.clear()
                                chat = item.exchanges
                                conversationId = item.id
                                // Viewing an older saved chat does not implicitly enable auto-save.
                                primaryRememberedId = primaryRememberedId?.takeIf { it == item.id }
                                privatePrompt = false
                                manageMemory = false
                            }) { Text("Load chat") }
                            TextButton(onClick = {
                                manageMemory = false
                                confirm("Delete saved conversation?", item.exchanges.first().question, "Delete memory") {
                                    runWork("Could not delete chat.", { checkNotNull(workspace).changeConversation(item.id, null) }) {
                                        saved = it
                                        if (primaryRememberedId == item.id) primaryRememberedId = null
                                        if (conversationId == item.id) chatSession.clear()
                                    }
                                }
                            }) { Text("Delete chat") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = chat.isNotEmpty() && saved != null, onClick = {
                    val snapshot = chat
                    val id = conversationId
                    manageMemory = false
                    runWork("Could not save. Check your history limit and unlock state.",
                        { checkNotNull(workspace).changeConversation(id, snapshot) }) {
                            saved = it
                            primaryRememberedId = id
                        }
                }) { Text("Save & continue") }
            }, dismissButton = { TextButton(onClick = { manageMemory = false }) { Text("Close") } })
    }
    if (scheduleOpen && privateAllowed) IntelligenceScheduleDialog(context, onClose = { scheduleOpen = false }) { times ->
        scheduleOpen = false
        runWork("Could not save the briefing schedule.", {
            check(workspace?.permitted() == true)
            IntelligenceBriefings.save(context, times)
        }) { now = ZonedDateTime.now() }
    }
}

@Composable
private fun IntelligenceHeader(onBack: (() -> Unit)? = null, settings: (() -> Unit)? = null) {
    Row(Modifier.novaNotificationSwipe(enabled = settings != null && onBack == null),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        val premium = LocalNovaPremium.current
        if (premium) IntelligenceMark() else
            Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text("Nova Intelligence", style = if (premium) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            Text("Your personal NovaOS assistant", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
        if (settings != null) IconButton(onClick = settings) { Icon(Icons.Filled.Settings, "Intelligence settings") }
    }
}

@Composable
private fun IntelligenceMark() {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(48.dp)) {
        val d = size.minDimension
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .46f), Color.Transparent)))
        rotate(-29f) {
            drawOval(accent.copy(alpha = .19f), topLeft = Offset(.02f*d, .245f*d),
                size = Size(.96f*d, .51f*d), style = Stroke(.12f*d))
            drawOval(Brush.linearGradient(listOf(accent, accent.copy(alpha = .18f), accent)),
                topLeft = Offset(.02f*d, .245f*d), size = Size(.96f*d, .51f*d), style = Stroke(.032f*d))
        }
        val n = Path().apply {
            moveTo(.35f*d, .66f*d); lineTo(.35f*d, .33f*d); lineTo(.65f*d, .66f*d); lineTo(.65f*d, .33f*d)
        }
        drawPath(n, accent, style = Stroke(.056f*d, cap = StrokeCap.Round, join = StrokeJoin.Round))
        for (point in listOf(Offset(.77f*d, .20f*d), Offset(.14f*d, .57f*d))) {
            drawLine(accent, point - Offset(.05f*d, 0f), point + Offset(.05f*d, 0f), .022f*d, StrokeCap.Round)
            drawLine(accent, point - Offset(0f, .05f*d), point + Offset(0f, .05f*d), .022f*d, StrokeCap.Round)
        }
    }
}

@Composable
private fun IntelligenceGreeting(now: ZonedDateTime, modifier: Modifier = Modifier, name: String = "") {
    val greeting = when (now.hour) {
        in 0..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    if (LocalNovaPremium.current) {
        val c = MaterialTheme.colorScheme
        Box(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
            Canvas(Modifier.matchParentSize()) {
                val origin = Offset(size.width * .84f, size.height * .62f)
                drawRect(Brush.radialGradient(listOf(c.primary.copy(alpha = .44f), c.primary.copy(alpha = .09f), Color.Transparent),
                    center = origin, radius = size.width * .51f))
                val ridge = Path().apply {
                    moveTo(size.width * .35f, size.height)
                    lineTo(size.width * .56f, size.height * .69f)
                    lineTo(size.width * .69f, size.height * .82f)
                    lineTo(size.width * .83f, size.height * .56f)
                    lineTo(size.width, size.height * .78f)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(ridge, Brush.verticalGradient(listOf(c.primary.copy(alpha = .43f), c.background)))
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Outlined.Event, null, Modifier.size(17.dp), tint = c.onSurfaceVariant)
                    Text(now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) + " · " +
                        now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)), color = c.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge)
                }
                Text(name.trim().takeIf { it.isNotBlank() }?.let { "$greeting, $it" } ?: greeting,
                    style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            }
        }
        return
    }
    Column(modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.background,
        MaterialTheme.colorScheme.surfaceContainerHigh)), RoundedCornerShape(18.dp)).padding(10.dp)) {
        Text(now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) + " · " +
            now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge)
        Text(greeting, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun ColumnScope.QuestionBubble(message: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
        modifier = Modifier.align(Alignment.End).widthIn(max = 320.dp)) {
        Text(message, Modifier.padding(12.dp))
    }
}

@Composable
private fun IntelligenceCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = guardianCardColors(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().novaPanel(shape = MaterialTheme.shapes.large).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (LocalNovaPremium.current) NovaIlluminatedIcon(when (title) {
                    "Guardian" -> Icons.Outlined.Shield
                    "Insights" -> Icons.Outlined.BarChart
                    "Tasks & calendar" -> Icons.Outlined.Event
                    else -> Icons.Outlined.Today
                })
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

@Composable
private fun AgendaItems(title: String, items: List<String>, empty: String) {
    Text(title, style = MaterialTheme.typography.labelLarge)
    if (items.isEmpty()) Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else items.take(4).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

private fun agendaLine(label: String, entries: List<String>) =
    "$label · " + entries.joinToString("; ").ifEmpty { "None scheduled" }

@Composable
private fun IntelligenceInput(input: String, onText: (String) -> Unit, busy: Boolean, focus: FocusManager, send: () -> Unit) {
    val canSend = input.isNotBlank() && !busy
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = input,
        onValueChange = onText,
        modifier = Modifier.fillMaxWidth().testTag("intelligence-input")
            .semantics { contentDescription = "Message Nova" },
        placeholder = { Text("Message Nova") },
        shape = RoundedCornerShape(28.dp),
        maxLines = 4,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        trailingIcon = {
            FilledIconButton(onClick = send, enabled = canSend, modifier = Modifier.padding(end = 6.dp)) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send message")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { if (canSend) { focus.clearFocus(); send() } }),
    )
}

@Composable
private fun IntelligenceScheduleDialog(context: Context, onClose: () -> Unit, onSave: (IntelligenceBriefingTimes) -> Unit) {
    val times = remember { IntelligenceBriefings.read(context) }
    val format = remember { DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT) }
    var morning by remember { mutableStateOf(times.morning?.format(format).orEmpty()) }
    var evening by remember { mutableStateOf(times.evening?.format(format).orEmpty()) }
    var afterWork by remember { mutableStateOf(times.afterWork?.format(format).orEmpty()) }
    fun parse(value: String) = runCatching { LocalTime.parse(value, format) }.getOrNull()
    val valid = listOf(morning, evening, afterWork).all { it.isBlank() || parse(it) != null }
    GuardianAlertDialog(onDismissRequest = onClose, title = { Text("Briefing schedule") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Use 24-hour times. Leave a field empty to turn it off. Briefings appear silently in Nova Intelligence.")
            OutlinedTextField(morning, { morning = it.take(5) }, label = { Text("Morning · HH:mm") }, singleLine = true)
            OutlinedTextField(evening, { evening = it.take(5) }, label = { Text("Evening · HH:mm") }, singleLine = true)
            OutlinedTextField(afterWork, { afterWork = it.take(5) }, label = { Text("After work · HH:mm") }, singleLine = true)
        }
    }, confirmButton = {
        TextButton(enabled = valid, onClick = {
            onSave(IntelligenceBriefingTimes(parse(morning), parse(evening), parse(afterWork)))
        }) { Text("Save schedule") }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

