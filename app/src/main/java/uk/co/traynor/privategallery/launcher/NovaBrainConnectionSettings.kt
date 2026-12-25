package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Security
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import uk.co.traynor.privategallery.core.brain.*
import uk.co.traynor.privategallery.intelligence.IntelligenceCloud
import uk.co.traynor.privategallery.intelligence.IntelligenceRouteUnavailable
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaFeaturePanel
import uk.co.traynor.privategallery.ui.NovaFeatureSurface
import uk.co.traynor.privategallery.ui.NovaSegment
import uk.co.traynor.privategallery.ui.NovaSegments

@Composable
internal fun NovaBrainConnectionSettings(canUse: () -> Boolean = { true }, onConfigurationChanged: () -> Unit = {},
    connection: NovaBrainConnection = NovaBrainConnection(), clock: () -> java.time.Instant = java.time.Instant::now,
    assistant: IntelligenceCloud = IntelligenceCloud(),
) {
    val context = LocalContext.current.applicationContext
    val selection = remember(context) { AssistantProviderSelection(context) }
    var provider by remember { mutableStateOf(selection.current()) }
    var error by remember { mutableStateOf(false) }
    val manualChoice = rememberAssistantProviderChoice(selection)
    val manualScope = rememberCoroutineScope()
    var manualSaving by remember { mutableStateOf(false) }
    var manualError by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestCanUse by rememberUpdatedState(canUse)
    val reviewAllowed = canUse()
    var accessOverview by remember { mutableStateOf<ManualAssistantAccessOverview?>(null) }
    var overviewRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(context, lifecycle, manualChoice, reviewAllowed, overviewRefresh) {
        accessOverview = null
        if (reviewAllowed) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                if (latestCanUse()) {
                    val read = withContext(Dispatchers.IO) { runCatching { selection.manualAccessOverview() }.getOrNull() }
                    if (latestCanUse()) accessOverview = read
                }
                awaitCancellation()
            } finally { accessOverview = null }
        }
    }
    fun select(choice: AssistantProvider) {
        if (canUse() && !manualSaving && provider != choice) {
            error = !selection.select(choice)
            if (!error) {
                provider = choice
                onConfigurationChanged()
            }
        }
    }
    fun providerTag(choice: AssistantProvider) = "ai-provider-${choice.name.lowercase(java.util.Locale.ROOT)}"
    NovaFeatureSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AI provider", Modifier.fillMaxWidth().testTag("nova-ai-title-area"), style = MaterialTheme.typography.titleLarge)
            if (LocalNovaPremium.current) {
                NovaSegments(provider.title, AssistantProvider.entries.map { choice ->
                    NovaSegment(choice.title,
                        if (choice == AssistantProvider.LOCAL_ONLY) Icons.Outlined.Security else Icons.Outlined.Cloud,
                        { select(choice) }, providerTag(choice))
                }, stacked = true)
            } else {
                AssistantProvider.entries.forEach { choice ->
                    FilterChip(selected = provider == choice, onClick = { select(choice) },
                        label = { Text(choice.title) }, modifier = Modifier.testTag(providerTag(choice)))
                }
            }
            if (error) Text("The provider choice could not be saved.", color = MaterialTheme.colorScheme.error)
            if (reviewAllowed) {
                ManualAssistantAccessOverviewPanel(accessOverview?.takeIf { it.selected == provider }) {
                    if (canUse()) overviewRefresh++
                }
            }
            if (provider == AssistantProvider.LOCAL_ONLY) {
                NovaFeaturePanel(Modifier.fillMaxWidth()) {
                    Text("Local-only is active. Nova commands and on-device Guardian protection stay available.")
                }
            } else key(provider) {
                if (manualChoice.provider == provider) {
                    NovaFeaturePanel(Modifier.fillMaxWidth()) {
                        val access = manualChoice.manualAccess
                        val presentation = ManualAssistantAccessPolicy.presentation(access)
                        Text("Manual cloud assistant access", style = MaterialTheme.typography.titleMedium)
                        Text("Applies to Ask Nova and What’s Up questions sent to this provider. Every question and exact excerpt still requires explicit approval. Guardian’s separate controls are unchanged.")
                        if (presentation == ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED) {
                            Text("Restriction unavailable · blocked. Confirm Don’t allow to restore a restrictive record before changing it.",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("manual-assistant-restriction-unavailable"))
                        }
                        ManualAssistantAccessPolicy.Decision.values().forEach { decision ->
                            FilterChip(selected = when (presentation) {
                                    ManualAssistantAccessPolicy.Presentation.ASK_EVERY_TIME -> decision == ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME
                                    ManualAssistantAccessPolicy.Presentation.DENIED -> decision == ManualAssistantAccessPolicy.Decision.DENY
                                    ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED -> false
                                },
                                enabled = !manualSaving && canUse() &&
                                    (presentation != ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED ||
                                        decision == ManualAssistantAccessPolicy.Decision.DENY),
                                onClick = {
                                    if (canUse() && !manualSaving && ManualAssistantAccessPolicy.canChoose(access, decision)) {
                                        val expected = manualChoice
                                        manualSaving = true
                                        manualError = false
                                        manualScope.launch {
                                            try {
                                                manualError = !withContext(Dispatchers.IO) { selection.setManualAccess(expected, decision) }
                                            } catch (cancelled: CancellationException) { throw cancelled }
                                            catch (_: Exception) { manualError = true }
                                            finally { manualSaving = false }
                                            onConfigurationChanged()
                                        }
                                    }
                                },
                                label = { Text(if (decision == ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME) "Ask every time" else "Don’t allow") },
                                modifier = Modifier.testTag("manual-assistant-${decision.name.lowercase(java.util.Locale.ROOT)}"))
                        }
                        if (manualError) Text("Could not confirm the change. Check the current selection before sending anything.", color = MaterialTheme.colorScheme.error)
                    }
                }
                NovaProviderConnectionCard(provider, canUse, onConfigurationChanged, connection, clock, assistant)
            }
        }
    }
}

@Composable
internal fun ManualAssistantAccessOverviewPanel(overview: ManualAssistantAccessOverview?, refresh: (() -> Unit)? = null) {
    fun label(status: ManualAssistantAccessPolicy.Presentation?) = when (status) {
        ManualAssistantAccessPolicy.Presentation.ASK_EVERY_TIME -> "Ask every time"
        ManualAssistantAccessPolicy.Presentation.DENIED -> "Don’t allow"
        ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED -> "Unavailable · blocked"
        null -> "Unavailable"
    }
    NovaFeaturePanel(Modifier.fillMaxWidth().testTag("manual-assistant-access-overview")) {
        Text("Saved manual assistant restrictions", style = MaterialTheme.typography.titleMedium)
        Text("Nova Brain Server · " + label(overview?.novaBrain),
            modifier = Modifier.testTag("manual-assistant-overview-nova-brain"))
        Text("OpenAI API gateway · " + label(overview?.openAiGateway),
            modifier = Modifier.testTag("manual-assistant-overview-openai-gateway"))
        Text("These are provider-wide restrictions, not account or workspace grants. Every external question still requires exact approval. Change a restriction in its provider controls; Local-only keeps manual cloud requests off.",
            style = MaterialTheme.typography.bodySmall)
        refresh?.let { TextButton(onClick = it) { Text("Refresh saved restrictions") } }
    }
}

@Composable
private fun NovaProviderConnectionCard(
    provider: AssistantProvider, canUse: () -> Boolean, onConfigurationChanged: () -> Unit,
    connection: NovaBrainConnection, clock: () -> java.time.Instant, assistant: IntelligenceCloud,
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context, provider) { NovaBrainConnectionStore(context, provider) }
    val scope = rememberCoroutineScope()
    var configured by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(BrainConnectionStatus()) }
    var lastAuthenticated by remember { mutableStateOf<BrainAuthenticatedCheck?>(null) }
    var setup by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf("") }
    var configuredOrigin by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Job?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var assistantStatus by remember { mutableStateOf<String?>(null) }
    var testingAssistant by remember { mutableStateOf(false) }
    val selection = remember(context) { AssistantProviderSelection(context) }
    fun reloadConfiguration() {
        if (saving || testingAssistant || status.phase == BrainConnectionPhase.CHECKING) return
        val ticket = ++revision
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { store.readRecord() }
                if (ticket == revision) {
                    configured = saved != null
                    configuredOrigin = saved?.configuration?.origin.orEmpty()
                    if (!setup) origin = configuredOrigin
                    lastAuthenticated = saved?.lastAuthenticated
                }
            } catch (_: Exception) {
                if (ticket == revision) message = "Saved connection could not be read securely. Configure it again or retry."
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { revision++; pending?.cancel(); token = ""; setup = false; testingAssistant = false; assistantStatus = null; status = BrainConnectionStatus() }
            if (event == Lifecycle.Event.ON_START) reloadConfiguration()
        }
        lifecycle.addObserver(observer)
        onDispose { revision++; pending?.cancel(); token = ""; lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(store) { reloadConfiguration() }
    NovaFeaturePanel(Modifier.fillMaxWidth()) {
            Text(if (provider == AssistantProvider.NOVA_BRAIN) "Nova Brain connection" else "OpenAI API gateway connection", style = MaterialTheme.typography.titleLarge)
            if (provider == AssistantProvider.NOVA_BRAIN) {
                Text(when (status.phase) {
                    BrainConnectionPhase.CONNECTED -> "Connected · authenticated test passed"
                    BrainConnectionPhase.AUTHENTICATION_REQUIRED -> "Authentication required"
                    BrainConnectionPhase.OFFLINE -> "Server unavailable"
                    BrainConnectionPhase.ERROR -> "Connection error"
                    BrainConnectionPhase.CHECKING -> "Testing connection…"
                    BrainConnectionPhase.DISCONNECTED -> if (configured) "Disconnected · test the saved connection" else "Disconnected · no backend configured"
                }, Modifier.testTag("nova-brain-status"), style = MaterialTheme.typography.titleMedium)
                if (status.phase !in setOf(BrainConnectionPhase.DISCONNECTED, BrainConnectionPhase.CHECKING)) Text(status.message)
                Text("Backend environment: " + (lastAuthenticated?.let { if (it.staging) "Staging" else "Production configuration" } ?: "Not yet verified"), Modifier.testTag("nova-brain-environment"))
                Text("Last successful authenticated connection: " + (lastAuthenticated?.at?.let {
                    java.text.DateFormat.getDateTimeInstance().format(java.util.Date.from(it))
                } ?: "Never"), Modifier.testTag("nova-brain-last-authenticated"))
                if (lastAuthenticated != null) Text("Environment and server analysis below describe that authenticated response, not a live deployment inspection.", style = MaterialTheme.typography.bodySmall)
                Text(if (status.phase == BrainConnectionPhase.CONNECTED) "Offline fallback: Ready · local protection remains available" else "Offline mode: Active · local protection remains available", Modifier.testTag("nova-brain-offline"))
                Text("Cloud analysis: " + (lastAuthenticated?.let { if (it.analysisEnabled) "Server reports available · owner consent still required" else "Disabled by server" } ?: "Not verified"), Modifier.testTag("nova-brain-analysis"))
                Text("Automatic Cloud Teacher: Off · connection tests do not activate paid analysis")
                status.cloudStatus?.let { teacherStatus ->
                     Text("Guardian teacher ledger · separate from manual chat admission", style = MaterialTheme.typography.labelSmall)
                     teacherStatus.lines().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                 }
                Text("Data sharing: No automatic messages, evidence or private feedback uploads", Modifier.testTag("nova-brain-privacy"))
                Text("Guardian and Evidence Locker remain local-first. Their existing optional cloud requests require a reviewed excerpt and explicit consent. Sanctuary works offline.")
                Text("Connection tests send only your access token to the status endpoint. Local Knowledge evaluation is separate from backend connectivity.")
                if (configured) Text("HTTPS backend configured")
                if (status.phase == BrainConnectionPhase.CHECKING) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(modifier = Modifier.weight(1f), enabled = !saving && !testingAssistant && status.phase != BrainConnectionPhase.CHECKING, onClick = { if (canUse()) { origin = configuredOrigin; token = ""; setup = true } }) { Text(if (configured) "Configure" else "Connect") }
                    TextButton(modifier = Modifier.weight(1f), enabled = configured && !saving && !testingAssistant && status.phase != BrainConnectionPhase.CHECKING, onClick = {
                        if (!canUse()) return@TextButton
                        val ticket = ++revision
                        status = BrainConnectionStatus(BrainConnectionPhase.CHECKING, "Checking HTTPS and authentication…")
                        pending = scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                try {
                                    val saved = store.read()
                                    if (saved == null) BrainConnectionStatus() to null else {
                                        val checked = connection.check(saved) { !isActive }
                                        ensureActive()
                                        val receipt = if (checked.phase == BrainConnectionPhase.CONNECTED) store.rememberAuthenticated(saved, checked, clock()) else null
                                        if (checked.phase == BrainConnectionPhase.CONNECTED && receipt == null) BrainConnectionStatus(BrainConnectionPhase.DISCONNECTED, "Configuration changed · test the current connection again") to null
                                        else checked to receipt
                                    }
                                } catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { BrainConnectionStatus(BrainConnectionPhase.ERROR, "Secure connection configuration unavailable · configure or retry. Local processing continues.") to null }
                            }
                            if (ticket == revision && canUse()) { status = result.first; result.second?.let { lastAuthenticated = it } }
                        }
                    }) { Text("Test connection") }
                }
            } else {
                Text(if (configured) "HTTPS gateway configured" else "No gateway configured")
                OutlinedButton(enabled = !saving && !testingAssistant, onClick = {
                    if (canUse()) { origin = configuredOrigin; token = ""; setup = true }
                }) { Text(if (configured) "Configure" else "Connect") }
            }
            TextButton(enabled = configured && !saving && !testingAssistant && status.phase != BrainConnectionPhase.CHECKING, onClick = {
                if (!canUse()) return@TextButton
                val choice = selection.choice()
                if (choice.provider != provider) return@TextButton
                val ticket = ++revision
                testingAssistant = true
                assistantStatus = "Testing the authenticated assistant route…"
                pending = scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            val saved = store.read() ?: return@withContext "No backend is configured."
                            val checked = assistant.status(saved, provider) {
                                ensureActive()
                                if (selection.choice() != choice) throw CancellationException()
                            }
                            checked.unavailableFor(provider) ?: buildString {
                                append("Assistant authenticated and ready")
                                checked.allowanceSummary?.let { append(" · $it") }
                            }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (missing: IntelligenceRouteUnavailable) {
                            if (provider == AssistantProvider.OPENAI_GATEWAY)
                                "The assistant route is unavailable on the configured OpenAI gateway."
                            else checkNotNull(missing.message)
                        }
                        catch (failure: CloudTeacherException) { failure.failure.userMessage }
                        catch (_: Exception) { "Assistant connection could not be verified." }
                    }
                    if (ticket == revision) {
                        testingAssistant = false
                        assistantStatus = if (canUse() && selection.choice() == choice) result else null
                    }
                }
            }) { Text(if (provider == AssistantProvider.OPENAI_GATEWAY) "Test connection" else "Test assistant route") }
            assistantStatus?.let { Text(it, Modifier.testTag("nova-assistant-status")) }
            message?.let { Text(it) }
    }
    if (setup) AlertDialog(
        onDismissRequest = { if (!saving) { token = ""; setup = false } },
        title = { Text("Connect ${provider.title}") },
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (provider == AssistantProvider.OPENAI_GATEWAY)
                    "Use your independent HTTPS gateway and its access token. The gateway holds the OpenAI key and its own request allowance."
                else "Use your existing HTTPS backend and its owner token. Saving does not send any data or activate analysis.")
                OutlinedTextField(origin, { origin = it.take(512); message = null }, enabled = !saving, label = { Text("HTTPS server address") }, singleLine = true)
                OutlinedTextField(token, { token = it.take(256); message = null }, enabled = !saving, label = { Text("Backend owner token") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Text("The address and token are encrypted using Android Keystore and excluded from backups. Never enter an OpenAI API key here.")
                message?.let { Text(it) }
            }
        },
        confirmButton = { TextButton(enabled = !saving && runCatching { NovaBrainConfiguration(origin.trim(), token) }.isSuccess, onClick = {
            if (!canUse()) return@TextButton
            val configuration = NovaBrainConfiguration(origin.trim(), token)
            revision++; pending?.cancel()
            token = ""
            saving = true
            pending = scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.save(configuration) }
                    if (canUse()) { configuredOrigin = configuration.origin; configured = true; lastAuthenticated = null; setup = false; status = BrainConnectionStatus(); assistantStatus = null; message = "Connection saved · tap Test connection"; onConfigurationChanged() }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = "Connection could not be saved. Use a different host and access token for each provider." }
                finally { saving = false }
            }
        }) { Text("Save securely") } },
        dismissButton = {
            Row {
                if (configured) TextButton(enabled = !saving, onClick = {
                    if (!canUse()) return@TextButton
                    revision++; pending?.cancel(); token = ""; saving = true
                    pending = scope.launch {
                        try {
                            withContext(Dispatchers.IO) { store.clear() }
                            configured = false; configuredOrigin = ""; origin = ""; lastAuthenticated = null; setup = false; status = BrainConnectionStatus(); assistantStatus = null; message = "Connection removed"; onConfigurationChanged()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { message = "Connection could not be removed. Retry." }
                        finally { saving = false }
                    }
                }) { Text("Disconnect") }
                TextButton(enabled = !saving, onClick = { token = ""; setup = false }) { Text("Cancel") }
            }
        },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}
