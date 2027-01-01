package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaIlluminatedIcon
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Layers
import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.messaging.NativeMessagingRole
import uk.co.traynor.privategallery.core.messaging.NativeMessagingRoleSnapshot
import uk.co.traynor.privategallery.core.messaging.NativeSms
import uk.co.traynor.privategallery.core.messaging.NativeSmsDraft
import uk.co.traynor.privategallery.core.messaging.NativeSmsSim
import uk.co.traynor.privategallery.core.messaging.nativeMmsSendFailure
import uk.co.traynor.privategallery.core.messaging.sendNativeMmsAndWaitForReceipt
import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.privateWorkspaceEntryIntent
import uk.co.traynor.privategallery.home2.openApprovedCompanionReminder
import uk.co.traynor.privategallery.home2.openCompanionScheduledReminder
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.core.messaging.SmsComposeDraft
import uk.co.traynor.privategallery.core.messaging.SmsComposeTarget
import uk.co.traynor.privategallery.core.messaging.currentSmsComposeTarget
import uk.co.traynor.privategallery.core.messaging.smsComposeIntent
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisClient
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange
import uk.co.traynor.privategallery.intelligence.IntelligenceRequest
import uk.co.traynor.privategallery.intelligence.OwnerPreviewStore
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.ui.AuthenticatedScreenCapture
import java.io.File
import java.util.UUID
import java.text.DateFormat
import java.util.Date
import java.time.ZoneId

/** Device-authenticated reader for the Guardian archive. No Vault authority is created here. */
class GuardianInboxActivity : ComponentActivity() {
    private lateinit var screenshotPolicy: AuthenticatedScreenCapture
    private val biometrics by lazy { WhatsUpBiometrics(this) }
    private var biometricAttempted = false
    private var whatsUpTopResumed = false
    private val whatsUpProof = WhatsUpProofHandoff()
    private val finishWhatsUpHandoff = Runnable { resumeWhatsUp() }
    private var whatsUpPinRequested = false
    private var whatsUpSelected by mutableStateOf<WhatsUpConversationKey?>(null)
    private var whatsUpAnchor by mutableStateOf<String?>(null)
    private var whatsUpPreviews by mutableStateOf(emptyMap<String, WhatsUpListPreview>())
    private var whatsUpReadIds by mutableStateOf(emptySet<String>())
    private var whatsUpBodies by mutableStateOf(emptyMap<String, String>())
    private var whatsUpVisible by mutableStateOf(emptySet<String>())
    private var whatsUpReveal by mutableStateOf<Pair<String, String>?>(null)
    private var whatsUpTrusted by mutableStateOf(emptySet<GuardianTrustedContactKey>())
    private var whatsUpAlertRouting by mutableStateOf(GuardianAlertRouting.SMART)
    private var whatsUpOpened by mutableStateOf(emptySet<String>())
    private var whatsUpConcealed by mutableStateOf(emptyMap<String, Set<String>>())
    private var whatsUpConcealmentLoaded by mutableStateOf(false)
    private var whatsUpListLoaded by mutableStateOf(false)
    // Only a non-sensitive navigation destination survives a reader lock.
    // The wizard reloads encrypted progress and requires explicit Resume.
    private var whatsUpHistoryDestination by mutableStateOf<MessageIntelligenceDestination?>(null)
    private var whatsUpIndexRows by mutableStateOf(emptyList<GuardianWhatsUpIndexRow>())
    private val whatsUpConversationMemo = WhatsUpConversationMemo()
    // Worker-side grouping cache contains metadata only, never decrypted message bodies.
    private var whatsUpSnapshotMemo = WhatsUpConversationMemo()
    private var whatsUpReadSession = GuardianWhatsUpReadSession()
    private var whatsUpLoad = 0
    private var whatsUpArchiveGeneration = 0L
    private var whatsUpRevealVersion = 0L
    private var authenticated by mutableStateOf(false)
    private var rows by mutableStateOf<List<GuardianInboxRow>>(emptyList())
    private var selected by mutableStateOf(GuardianInboxSection.READY)
    private var detail by mutableStateOf<GuardianInboxRow?>(null)
    private var failure by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var confirmDelete by mutableStateOf(false)
    private var retentionOpen by mutableStateOf(false)
    private var evidenceMode by mutableStateOf(false)
    private var teachMode by mutableStateOf(false)
    private var evidenceBytes by mutableLongStateOf(0L)
    private var advisory by mutableStateOf<GuardianCloudAdvisory?>(null)
    private var recoveryReport by mutableStateOf<GuardianRecoveryReport89?>(null)
    private var retentionNotice by mutableStateOf<String?>(null)
    private var teachOpen by mutableStateOf(false)
    private var settingsOpen by mutableStateOf(false)
    private var cloudHistoryOpen by mutableStateOf(false)
    private var impactSettings by mutableStateOf(PersonalImpactSettings())
    private var impactSuggestions by mutableStateOf<List<String>>(emptyList())
    private var impactMessage by mutableStateOf<String?>(null)
    private var pastImpact by mutableStateOf<MessageImpact?>(null)
    private var feedbackNotice by mutableStateOf<String?>(null)
    private var impactFeedback by mutableStateOf<PersonalImpact?>(null)
    private var clearImpactOpen by mutableStateOf(false)
    private var safeCategory by mutableStateOf<GuardianNoticeKind?>(null)
    private var safeCentre by mutableStateOf(false)
    private var companionNotificationReview = false
    private var companionReviewToken: String? = null
    private var whatsUp = false
    private val whatsUpSanctuary by lazy { SanctuaryStore.get(applicationContext) }
    private var safeSettings by mutableStateOf(false)
    private var alertPage by mutableStateOf<GuardianAlertPage?>(null)
    private var validationOpen by mutableStateOf(false)
    private var callShieldOpen by mutableStateOf(false)
    private val privacy by lazy { getSharedPreferences("guardian_inbox_privacy", MODE_PRIVATE) }
    private var showSenders by mutableStateOf(true)
    private var diagnostic by mutableStateOf(false)
    private var conversationsOpen by mutableStateOf(false)
    private var conversation by mutableStateOf<GuardianConversationKey?>(null)
    private var conversationPreview by mutableStateOf<Pair<String, String>?>(null)
    private var cloudConversations by mutableStateOf(emptySet<GuardianConversationKey>())
    private var contactsOpen by mutableStateOf(false)
    private var contacts by mutableStateOf<List<GuardianContact>>(emptyList())
    private var query by mutableStateOf("")
    private var matches by mutableStateOf<Set<String>?>(null)
    private var conversationContext by mutableStateOf(true)
    private var authenticationPending by mutableStateOf(false)
    private var operation: Job? = null
    private var expiry: Job? = null
    private var countdown: Job? = null
    private var linkedMessageId: String? = null
    private var whatsUpLinkedMessageId: String? = null
    private val nativeMessagingRole by lazy { NativeMessagingRole(applicationContext) }
    private var nativeRole by mutableStateOf<NativeMessagingRoleSnapshot?>(null)
    private var nativeRoleObserver: AutoCloseable? = null
    private var nativePickerUntil = 0L
    private var nativePickedImages by mutableStateOf(emptyList<Uri>())
    private var nativePickerReturned by mutableStateOf(false)
    private val nativeRoleChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updateNativeRole(nativeMessagingRole.finishRequest())
    }
    private val nativePhotoPicker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { selected ->
        if (nativePickerUntil > SystemClock.elapsedRealtime() && nativeMessagingRole.snapshot().canCompose && whatsUpAllowed()) {
            nativePickedImages = selected.take(8)
            nativePickerReturned = true
        } else clearNativePicker()
    }

    private val credential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val requested = authenticationPending
        authenticationPending = false
        if (!requested || result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        if (!whatsUp) completeAuthentication()
    }

    private fun completeAuthentication() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || deviceLocked() || !whatsUpAllowed()) return
        authenticated = true
        expiry = lifecycleScope.launch {
            delay(120_000)
            lock()
        }
        if (whatsUp || companionNotificationReview) return
        if (intent.getBooleanExtra(OPEN_IMPACT, false)) {
            intent.removeExtra(OPEN_IMPACT)
            openLearning(reload = true)
        } else {
            when (intent.getStringExtra(OPEN_SETTINGS)) {
                GuardianAlertPage.PRESENTATION.name -> alertPage = GuardianAlertPage.PRESENTATION
                GuardianAlertPage.PRIVACY.name -> alertPage = GuardianAlertPage.PRIVACY
                GuardianAlertPage.RETENTION.name -> alertPage = GuardianAlertPage.RETENTION
                "contacts" -> {
                    loadArchive({ store, _, _ -> store.monitoredContacts() }) { contacts = it; contactsOpen = true }
                }
                "call-shield" -> callShieldOpen = true
                "cloud-history" -> cloudHistoryOpen = true
                "message-retention" -> retentionOpen = true
                "evidence" -> { retentionOpen = true; evidenceMode = true }
                "teach" -> { retentionOpen = true; evidenceMode = true; teachMode = true }
                "learning" -> openLearning(reload = true)
            }
            intent.removeExtra(OPEN_SETTINGS)
            if (!busy) refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        whatsUp = intent.getBooleanExtra(WHATS_UP, false)
        if (whatsUp) nativeRoleObserver = nativeMessagingRole.observeRoleChanges(::updateNativeRole)
        companionNotificationReview = !whatsUp && intent.getBooleanExtra(COMPANION_NOTIFICATION_REVIEW, false)
        companionReviewToken = if (companionNotificationReview) intent.getStringExtra(COMPANION_REVIEW_TOKEN)
            ?.takeIf { it.length == 36 && runCatching { java.util.UUID.fromString(it).toString() == it }.getOrDefault(false) } else null
        intent.removeExtra(COMPANION_REVIEW_TOKEN)
        safeCentre = !whatsUp && !companionNotificationReview && intent.getBooleanExtra(SAFE_CENTRE, false)
        linkedMessageId = if (whatsUp || companionNotificationReview) null else intent.getStringExtra(LINKED_MESSAGE)
        intent.removeExtra(LINKED_MESSAGE)
        whatsUpLinkedMessageId = if (whatsUp) intent.getStringExtra(WHATS_UP_LINKED_MESSAGE)
            ?.takeIf { it.length == 64 && it.all { character -> character in '0'..'9' || character in 'a'..'f' } } else null
        showSenders = privacy.getBoolean("authenticated_sender_names", true)
        screenshotPolicy = AuthenticatedScreenCapture(this,
            authorized = { canReview() && !diagnostic && (!whatsUp || whatsUpSanctuary.current.value == null) },
            onProtectionFailed = { lock(protectWindow = false); finish() })
        screenshotPolicy.start()
        selected = GuardianInboxSection.entries.firstOrNull { it.name == intent.getStringExtra(SECTION) }
            ?: GuardianInboxSection.READY
        if (whatsUp) enableEdgeToEdge()
        setContent {
            if (whatsUp) {
                WhatsUpRoute()
                return@setContent
            }
            if (companionNotificationReview) {
                val displayAuthorized = authenticated && companionNotificationModeAllowed()
                SideEffect { updateCaptureAfterComposition(displayAuthorized) }
                GuardianTheme {
                    Surface(Modifier.fillMaxSize(), color = guardianBackdrop, contentColor = MaterialTheme.colorScheme.onSurface) {
                        CompanionNotificationReviewRoute()
                    }
                }
                return@setContent
            }
            val displayAuthorized = authenticated && !deviceLocked() && !diagnostic
            SideEffect { updateCaptureAfterComposition(displayAuthorized) }
            GuardianTheme {
                val lightBars = guardianBackdrop.luminance() > .35f
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = lightBars
                    bars.isAppearanceLightNavigationBars = lightBars
                }
                Surface(Modifier.fillMaxSize(), color = guardianBackdrop, contentColor = MaterialTheme.colorScheme.onSurface) {
                    Box(Modifier.fillMaxSize().novaScene().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                        val layer = rememberGraphicsLayer()
                        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().then(if (diagnostic) Modifier.drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        } else Modifier).then(if (LocalNovaPremium.current) Modifier else Modifier.background(guardianBackdrop)).padding(horizontal = 16.dp)) {
                            val thread = conversation.takeIf { authenticated && !deviceLocked() && !diagnostic && !contactsOpen }
                            BackHandler(enabled = retentionOpen || diagnostic || contactsOpen || conversationsOpen || thread != null || detail != null) { navigateBack() }
                            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = ::navigateBack) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary)
                                }
                                if (!diagnostic && thread == null && detail == null) GuardianShieldMark()
                                Column(Modifier.weight(1f)) {
                                    Text(when {
                                        thread != null || detail != null -> "Guardian Conversation"
                                        safeCentre -> "Safe Notifications"
                                        else -> "Guardian Inbox"
                                    },
                                        Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                                    Text(if (!authenticated || deviceLocked()) "Protected by Nova Guardian"
                                        else if (thread != null) conversationSubtitle(thread) else detail?.let { row -> listOfNotNull(row.senderName.takeIf { showSenders }, appLabel(row.conversation)).joinToString(" · ") } ?: "Protected by Nova Guardian",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (thread != null || detail != null) {
                                    Icon(Icons.Outlined.Shield, null, tint = guardianPositive)
                                } else if (authenticated && !deviceLocked() && !diagnostic) IconButton(onClick = {
                                    loadArchive({ store, _, _ -> store.usesConversationContext() }) {
                                        conversationContext = it
                                        settingsOpen = true
                                    }
                                }) {
                                    Icon(Icons.Outlined.Tune, "Inbox settings", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (authenticated && !deviceLocked()) {
                                if (!diagnostic && !safeCentre && thread == null && detail == null && !contactsOpen) {
                                    GuardianEvidenceNavigation(
                                        selected = when {
                                            validationOpen -> "Learning"
                                            teachMode -> "Teach Guardian"
                                            evidenceMode -> "Evidence"
                                            else -> "Inbox"
                                        },
                                        inbox = { retentionOpen = false; evidenceMode = false; teachMode = false },
                                        evidence = { retentionOpen = true; evidenceMode = true; teachMode = false },
                                        teach = { retentionOpen = true; evidenceMode = true; teachMode = true },
                                        learning = { openLearning() },
                                    )
                                }
                                if (diagnostic) {
                                    Text("Safe diagnostic preview · names, dates and messages omitted", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(enabled = !busy, onClick = {
                                        if (canReview() && !busy) {
                                            busy = true
                                            operation = lifecycleScope.launch {
                                                val result = runCatching {
                                                    val bitmap = layer.toImageBitmap().asAndroidBitmap()
                                                    withContext(Dispatchers.IO) { diagnosticImage(bitmap) }
                                                }
                                                if (!canReview() || !diagnostic) return@launch
                                                busy = false
                                                result.onSuccess { file ->
                                                    val uri = FileProvider.getUriForFile(this@GuardianInboxActivity,
                                                        "$packageName.fileprovider", file)
                                                    val send = Intent(Intent.ACTION_SEND).setType("image/png")
                                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    send.clipData = ClipData.newUri(contentResolver, "Guardian diagnostic", uri)
                                                    if (runCatching { startActivity(Intent.createChooser(send, "Share safe diagnostic view")) }.isFailure) {
                                                        failure = "Android could not open the share menu."
                                                    }
                                                }.onFailure { failure = "The safe diagnostic image could not be created." }
                                            }
                                        }
                                    }) { Text("Share redacted image") }
                                }
                                if (retentionOpen && !diagnostic) RetentionManagement89()
                                else if (contactsOpen && !diagnostic) MonitoredContacts()
                                else if (thread != null || detail != null) ConversationDetail(thread)
                                else if (conversationsOpen && !diagnostic) Conversations()
                                else if (safeCentre && !diagnostic) SafeCentre()
                                else InboxContent(redacted = diagnostic)
                                InboxDialogs()
                            }
                            else Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                GuardianCard("Inbox locked") {
                                    Text("Unlock with your device credential to review captured messages.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Button(onClick = ::authenticate, enabled = !authenticationPending) {
                                        Text("Unlock Guardian Inbox")
                                    }
                                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        screenshotPolicy.resume()
        if (whatsUp) {
            updateNativeRole(nativeMessagingRole.snapshot())
            window.decorView.post(::resumeWhatsUp)
        }
    }

    override fun onStop() {
        if (whatsUp) {
            clearWhatsUpProof()
            whatsUpPinRequested = false
            if (!authenticationPending) biometrics.cancel()
        }
        super.onStop()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        whatsUpTopResumed = isTopResumedActivity
        if (whatsUp) {
            if (isTopResumedActivity) resumeWhatsUp() else if (authenticated) lock()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (::screenshotPolicy.isInitialized) screenshotPolicy.focusChanged()
        if (whatsUp) {
            if (hasFocus) resumeWhatsUp() else if (authenticated) lock()
        }
    }

    private fun whatsUpInForeground(): Boolean =
        whatsUpTopResumed && hasWindowFocus() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun acceptWhatsUpProof() {
        if (!whatsUpAllowed() || isFinishing || isDestroyed) return
        // System UI can deliver proof before it hands focus and keyguard state back.
        whatsUpProof.offer(SystemClock.elapsedRealtime())
        resumeWhatsUp()
    }

    private fun clearWhatsUpProof() {
        whatsUpProof.clear()
        window.decorView.removeCallbacks(finishWhatsUpHandoff)
    }

    private fun resumeWhatsUp() {
        val ready = whatsUpInForeground() && !deviceLocked()
        when (whatsUpProof.advance(SystemClock.elapsedRealtime(), whatsUpAllowed() && !isFinishing && !isDestroyed, ready)) {
            WhatsUpProofHandoff.Outcome.WAITING -> {
                window.decorView.removeCallbacks(finishWhatsUpHandoff)
                window.decorView.postDelayed(finishWhatsUpHandoff, 50L)
                return
            }
            WhatsUpProofHandoff.Outcome.ACCEPTED -> {
                window.decorView.removeCallbacks(finishWhatsUpHandoff)
                completeAuthentication()
                return
            }
            WhatsUpProofHandoff.Outcome.DISCARDED -> return
            WhatsUpProofHandoff.Outcome.IDLE -> Unit
        }
        if (!ready || !whatsUpAllowed()) return
        if (whatsUpPinRequested) {
            whatsUpPinRequested = false
            authenticate()
        } else if (!biometricAttempted && !authenticated && !authenticationPending) {
            biometricAttempted = true
            openWhatsUpBiometrics()
        }
    }

    override fun onUserLeaveHint() {
        screenshotPolicy.userLeaving()
        if (whatsUp) {
            if (authenticated) lock()
            biometrics.cancel()
            clearWhatsUpProof()
            whatsUpPinRequested = false
            authenticationPending = false
        }
        super.onUserLeaveHint()
    }

    override fun onDestroy() {
        uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.discardReview(companionReviewToken)
        companionReviewToken = null
        if (whatsUp) {
            clearWhatsUpProof()
            biometrics.cancel()
            whatsUpReadSession.close()
        }
        nativeRoleObserver?.close()
        clearNativePicker()
        screenshotPolicy.close()
        super.onDestroy()
    }

    private fun openWhatsUpBiometrics() {
        if (authenticationPending || authenticated || !whatsUpInForeground() || !whatsUpAllowed() || deviceLocked()) return
        failure = null
        val started = biometrics.authenticate(pin = ::requestWhatsUpPin) { passed ->
            if (passed) acceptWhatsUpProof()
            else if (whatsUpAllowed() && !authenticated) failure = "Use your device PIN to unlock What’s Up."
        }
        if (!started && biometrics.available()) failure = "Use your device PIN to unlock What’s Up."
    }

    override fun onPause() {
        screenshotPolicy.pause()
        if (authenticated) lock()
        super.onPause()
    }

    private fun deviceLocked(): Boolean = getSystemService(KeyguardManager::class.java)
        ?.let { it.isDeviceLocked || it.isKeyguardLocked } ?: true

    private fun requestWhatsUpPin() {
        if (!whatsUp || authenticated || authenticationPending || !whatsUpAllowed()) return
        clearWhatsUpProof()
        biometrics.cancel()
        // A notification can focus the entry surface before Android sends top-resumed.
        // Keep the tap until both signals agree. Loss of the route clears it in onStop.
        whatsUpPinRequested = true
        resumeWhatsUp()
    }

    @Suppress("DEPRECATION")
    private fun authenticate() {
        if (!whatsUpAllowed() || whatsUp && !whatsUpInForeground()) return
        if (authenticationPending || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (whatsUp) {
            failure = null
            authenticationPending = true
            if (!biometrics.authenticateDeviceCredential { passed ->
                    authenticationPending = false
                    if (passed) {
                        biometrics.renewIfInvalidated()
                        acceptWhatsUpProof()
                    }
                }) {
                authenticationPending = false
                failure = "Android device credential authentication is unavailable."
            }
            return
        }
        val prompt = getSystemService(KeyguardManager::class.java)
            ?.createConfirmDeviceCredentialIntent("Guardian Inbox",
                "Confirm your device credential to review messages.")
        val system = prompt?.let { packageManager.resolveActivity(it, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo }
        if (prompt == null || system == null) {
            failure = "Set up a secure Android screen lock before opening Guardian Inbox."
            return
        }
        failure = null
        authenticationPending = true
        if (runCatching { credential.launch(prompt.setComponent(ComponentName(system.packageName, system.name))) }.isFailure) {
            authenticationPending = false
            failure = "Android authentication could not be opened."
        }
    }

    private fun lock(protectWindow: Boolean = true) {
        authenticated = false
        if (protectWindow) screenshotPolicy.protect()
        if (whatsUp) {
            if (nativePickerUntil == 0L || nativePickerReturned) clearNativePicker()
            biometrics.cancel()
            clearWhatsUpProof()
            whatsUpPinRequested = false
            ++whatsUpArchiveGeneration
            closeWhatsUpThread()
            whatsUpPreviews = emptyMap()
            whatsUpReadIds = emptySet()
            whatsUpTrusted = emptySet()
            whatsUpConcealed = emptyMap()
            whatsUpConcealmentLoaded = false
            whatsUpListLoaded = false
            whatsUpIndexRows = emptyList()
            whatsUpConversationMemo.clear()
            whatsUpSnapshotMemo = WhatsUpConversationMemo()
            whatsUpReadSession.close()
            whatsUpReadSession = GuardianWhatsUpReadSession()
        }
        cloudConversations = emptySet()
        operation?.cancel()
        expiry?.cancel()
        countdown?.cancel()
        rows = emptyList()
        detail = null
        busy = false
        failure = null
        confirmDelete = false
        settingsOpen = false
        retentionOpen = false
        evidenceMode = false
        teachMode = false
        advisory = null
        evidenceBytes = 0
        recoveryReport = null
        retentionNotice = null
        teachOpen = false
        cloudHistoryOpen = false
        impactSettings = PersonalImpactSettings()
        impactSuggestions = emptyList()
        impactMessage = null
        impactFeedback = null
        feedbackNotice = null
        pastImpact = null
        clearImpactOpen = false
        safeSettings = false
        alertPage = null
        safeCategory = null
        validationOpen = false
        callShieldOpen = false
        diagnostic = false
        conversationsOpen = false
        conversation = null
        conversationPreview = null
        contactsOpen = false
        contacts = emptyList()
        query = ""
        matches = null
        GuardianCapture.stopContactDiscovery()
    }

    private fun navigateBack() {
        when {
            retentionOpen -> { retentionOpen = false; evidenceMode = false; teachMode = false }
            diagnostic -> diagnostic = false
            contactsOpen -> { contactsOpen = false; GuardianCapture.stopContactDiscovery() }
            conversation != null || detail != null -> {
                detail = null
                confirmDelete = false
                conversation = null
                conversationPreview = null
                query = ""
                matches = null
                failure = null
            }
            conversationsOpen -> conversationsOpen = false
            else -> finish()
        }
    }

    private fun companionNotificationModeAllowed(): Boolean = runCatching {
        intelligencePrivateAllowed(this) && LauncherEnvironment.current(this) == LauncherEnvironment.NORMAL &&
            whatsUpSanctuary.current.value == null && GuardianCapture.isEnabled(applicationContext) &&
            GuardianNotificationListener.hasAccess(applicationContext) &&
            WorkingState.decode(NovaSystemConfig(applicationContext, "working-mode").read()
                ?.let { org.json.JSONObject(it) }).active?.driving != true
    }.getOrDefault(false)

    private fun whatsUpAllowed() = if (companionNotificationReview) companionNotificationModeAllowed()
        else !whatsUp || intelligencePrivateAllowed(this)

    private fun canReview() = authenticated && !deviceLocked() && whatsUpAllowed() &&
        if (whatsUp) whatsUpInForeground() else lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun updateCaptureAfterComposition(displayAuthorized: Boolean) {
        runOnUiThread {
            // Window changes belong to the UI thread, and the policy rechecks current authority.
            if (displayAuthorized) screenshotPolicy.contentCommitted() else screenshotPolicy.protect()
        }
    }

    private fun openLearning(reload: Boolean = false) {
        loadArchive({ store, _, _ -> store.impactLearningSettings() }) {
            impactSettings = it.first
            impactSuggestions = it.second
            settingsOpen = false
            validationOpen = true
            if (reload) refresh()
        }
    }

    private fun updateImpactSettings(updated: PersonalImpactSettings) {
        loadArchive({ store, _, _ ->
            store.savePersonalImpactSettings(updated)
            store.impactLearningSettings()
        }) {
            impactSettings = it.first
            impactSuggestions = it.second
        }
    }

    private fun refresh(): Unit = loadArchive({ store, days, now ->
        store.inboxRows(days, now) to store.evidenceStorageBytes()
    }) { (loaded, bytes) ->
        rows = loaded
        evidenceBytes = bytes
        linkedMessageId?.let { id ->
            linkedMessageId = null
            val linked = loaded.firstOrNull { it.id == id }
            if (linked == null) failure = "The linked Guardian message is no longer available."
            else {
                selected = linked.section
                detail = linked
                conversation = linked.conversation
                conversationPreview = null
            }
        }
        if (conversationPreview?.first?.let { id ->
                loaded.none { it.id == id && it.section != GuardianInboxSection.COOLING }
            } == true) conversationPreview = null
        matches = null
        query = ""
        countdown?.cancel()
        loaded.map { it.remainingMillis }.filter { it > 0L }.minOrNull()?.let { remaining ->
            countdown = lifecycleScope.launch {
                delay(remaining)
                refresh()
            }
        }
    }

    private fun reveal(row: GuardianInboxRow) {
        if (!canReview() || busy) return
        detail = row
        conversation = row.conversation
        conversationPreview = null
    }

    private fun review(row: GuardianInboxRow, action: GuardianInboxAction) {
        conversationPreview = null
        confirmDelete = false
        loadArchive({ store, days, now -> store.reviewInboxMessage(row.id, action, days, now) }) { saved ->
            if (saved) {
                GuardianSafeNotifications.reviewed(this, row.id)
                GuardianCapture.refresh(applicationContext)
                refresh()
            } else failure = "This message could not be updated."
        }
    }

    private fun <T> loadArchive(
        read: (GuardianCaptureStore, Int, GuardianInboxClock) -> T,
        publish: (T) -> Unit,
    ) {
        if (!canReview() || busy) return
        busy = true
        failure = null
        operation = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    read(GuardianCaptureStore(applicationContext), GuardianCapture.retention(applicationContext),
                        guardianInboxClock(applicationContext))
                }
            }
            if (!canReview()) return@launch
            busy = false
            result.onSuccess(publish).onFailure { failure = "The encrypted Guardian archive could not be read." }
        }
    }

    private fun diagnosticImage(bitmap: android.graphics.Bitmap): File {
        val directory = File(cacheDir, "share-copies").apply { mkdirs() }
        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() >= 15 * 60 * 1000L }
            ?.forEach { it.delete() }
        val output = File(directory, "${UUID.randomUUID()}.png")
        try {
            output.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        } catch (failure: Exception) {
            output.delete()
            throw failure
        }
        return output
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun ColumnScope.InboxContent(redacted: Boolean) {
        val displayed = if (redacted) guardianDiagnosticRows(rows) else rows
        val listed = displayed.filter { it.section == selected }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 18.dp)) {
            item {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val overview = listOf(GuardianInboxSection.PENDING to "Awaiting", GuardianInboxSection.READY to "Ready",
                        GuardianInboxSection.COOLING to "Cooling")
                    overview.forEach { (section, label) ->
                        Card(onClick = { selected = section }, modifier = Modifier.weight(1f).fillMaxHeight(),
                            shape = RoundedCornerShape(18.dp), colors = guardianCardColors(),
                            border = BorderStroke(1.dp, if (section == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.fillMaxWidth().novaPanel(emphasis = selected == section, shape = RoundedCornerShape(18.dp))
                                .padding(horizontal = 5.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (LocalNovaPremium.current) NovaIlluminatedIcon(when (section) {
                                    GuardianInboxSection.PENDING -> Icons.Outlined.HourglassEmpty
                                    GuardianInboxSection.COOLING -> Icons.Outlined.Lock
                                    else -> Icons.Outlined.Layers
                                })
                                Text(if (busy && rows.isEmpty()) "…" else displayed.count { it.section == section }.toString(),
                                    style = MaterialTheme.typography.headlineSmall)
                                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!redacted) TextButton(onClick = { conversationsOpen = true }) {
                        Text("Conversations", style = MaterialTheme.typography.titleMedium)
                    }
                    GuardianInboxSection.entries.forEach { section ->
                        FilterChip(selected = selected == section, onClick = { selected = section },
                            label = { Text(section.label) })
                    }
                }
            }
            item {
                GuardianCard(selected.label, badge = if (busy) "Checking" else listed.size.toString()) {
                    if (!redacted) {
                        Text("${rows.size} retained · ${rows.count { it.assessment != null }} analysed · " +
                            "${rows.count { it.assessment == GuardianAssessment.UNCERTAIN }} uncertain · " +
                            "${rows.count { it.reviewed }} reviewed", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(when (selected) {
                            GuardianInboxSection.PENDING -> "Only messages without an assessment appear here."
                            GuardianInboxSection.PROTECTED -> "Uncertain messages and messages with elapsed holds can appear here."
                            GuardianInboxSection.COOLING -> "Only messages with an active hold appear here."
                            GuardianInboxSection.READY -> "Low-risk messages, uncertain messages without a hold, and messages you marked ready."
                            GuardianInboxSection.HISTORY -> "Messages you move to history appear here."
                        }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (listed.isEmpty() && !busy) "No messages in this section."
                        else "Message previews stay hidden until you choose to review them.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            items(listed, key = { it.id }) { row -> MessageCard(row, redacted) }
            item {
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Nova Brain uses local examples. Its assessments are estimates.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    @Composable
    private fun InboxDialogs() {
        if (canReview()) impactMessage?.let { id ->
            PersonalImpactDialog(impactFeedback, pastImpact, busy, onSave = { feedback ->
                loadArchive({ store, days, now -> store.savePersonalImpact(id, feedback, days, now) }) {
                    if (it) {
                        impactFeedback = feedback
                        feedbackNotice = "Personal impact feedback saved on this device."
                        impactMessage = null
                    } else failure = "Feedback could not be saved for this message."
                }
            }, onDelete = {
                loadArchive({ store, _, _ -> store.deletePersonalImpact(id) }) {
                    impactMessage = null
                    impactFeedback = null
                }
            }, onClose = { impactMessage = null; impactFeedback = null }, canCollect = impactSettings.collect)
        }
        if (clearImpactOpen && canReview()) GuardianAlertDialog(
            onDismissRequest = { clearImpactOpen = false },
            title = { Text("Delete all personal impact feedback?") },
            text = { Text("This also turns off collection and learning. Guardian and Evidence Locker records are kept.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    loadArchive({ store, _, _ -> store.clearPersonalImpact() }) {
                        impactSettings = PersonalImpactSettings()
                        impactSuggestions = emptyList()
                        clearImpactOpen = false
                    }
                }) { Text("Delete all feedback") }
            },
            dismissButton = { TextButton(onClick = { clearImpactOpen = false }) { Text("Cancel") } },
        )

        if (cloudHistoryOpen && canReview()) CloudTeacherHistory(
            canUse = { cloudHistoryOpen && canReview() },
            onClose = { cloudHistoryOpen = false },
            onManageLearning = { cloudHistoryOpen = false; settingsOpen = true },
        )

        if (validationOpen && canReview()) {
            var validationScope by remember { mutableStateOf(NovaBrainValidationScope.CONVERSATION) }
            var input by remember { mutableStateOf("") }
            var result by remember { mutableStateOf<String?>(null) }
            GuardianAlertDialog(
                onDismissRequest = { if (!busy) validationOpen = false },
                title = { Text("Nova Brain settings") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("Personal impact", style = MaterialTheme.typography.titleMedium)
                        Text("Optional answers stay encrypted on this device. You can record feedback without allowing local learning. Neither choice changes holds or sends your answers to the cloud.")
                        if (impactSettings.collect && impactSettings.learn) impactSuggestions.forEach { Text(it) }
                        LauncherToggle("Collect personal impact feedback", impactSettings.collect) { enabled ->
                            val updated = impactSettings.copy(collect = enabled, learn = enabled && impactSettings.learn)
                            updateImpactSettings(updated)
                        }
                        if (impactSettings.collect) LauncherToggle("Use feedback for local personalisation", impactSettings.learn) { enabled ->
                            val updated = impactSettings.copy(learn = enabled)
                            updateImpactSettings(updated)
                        }
                        Text("Feedback retention · ${impactSettings.days} days")
                        GuardianCaptureStore.RETENTION_DAYS.sorted().forEach { days ->
                            TextButton(enabled = !busy && days != impactSettings.days, onClick = {
                                val updated = impactSettings.copy(days = days)
                                updateImpactSettings(updated)
                            }) { Text("Keep for $days days") }
                        }
                        TextButton(enabled = !busy, onClick = { clearImpactOpen = true }) { Text("Delete all personal impact feedback") }
                        NovaBrainKnowledgeCard(showPersonalImpact = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NovaBrainValidationScope.entries.forEach { option ->
                                FilterChip(selected = validationScope == option, enabled = !busy,
                                    onClick = { validationScope = option; input = ""; result = null },
                                    label = { Text(if (option == NovaBrainValidationScope.INCIDENT) "Incidents" else "Conversations") })
                            }
                        }
                        Text(if (validationScope == NovaBrainValidationScope.INCIDENT)
                            "Paste independently labelled OCR from held-out incidents. Each JSON row needs incidentId, a unique Evidence Locker evidenceId, text, and patterns."
                            else "Paste independently labelled examples from held-out conversations. Each JSON row needs conversationId, text, and patterns.")
                        Text("Use an empty patterns array for ordinary examples.")
                        Text("Pattern labels: " + NovaBrainPattern.entries.joinToString { it.name })
                        OutlinedTextField(input, { if (it.length <= MAX_VALIDATION_INPUT) input = it },
                            enabled = !busy, label = { Text("Held-out examples JSON") }, maxLines = 6)
                        result?.let { Text(it) }
                        failure?.let { Text(it) }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !busy && input.isNotBlank(), onClick = {
                        val approved = input
                        val approvedScope = validationScope
                        input = ""
                        loadArchive({ store, _, _ ->
                            runCatching { store.measureKnowledge(parseNovaBrainValidation(approved, approvedScope), approvedScope) }.getOrNull()
                        }) { measured ->
                            result = measured?.let {
                                if (approvedScope == NovaBrainValidationScope.INCIDENT) "Incident validation saved."
                                else it.knowledgePercent()?.let { score -> "Validation score saved: $score%" }
                            }
                                ?: "Validation rejected. Check the format, sample counts and overlap with training."
                        }
                    }) { Text("Run local evaluation") }
                },
                dismissButton = { TextButton(enabled = !busy, onClick = { validationOpen = false }) { Text("Close") } },
            )
        }
        if (callShieldOpen) GuardianCallShieldScreen { callShieldOpen = false }
        alertPage?.let { page ->
            GuardianAlertSettings(page, ::canReview) { alertPage = null }
        }
        if (settingsOpen) GuardianAlertDialog(
            onDismissRequest = { settingsOpen = false },
            title = { Text("Inbox privacy") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    LauncherToggle("Show sender names after authentication", showSenders) { enabled ->
                        privacy.edit().putBoolean("authenticated_sender_names", enabled).apply()
                        showSenders = enabled
                    }
                    Text("Android alert previews use separate privacy settings.")
                    TextButton(onClick = { settingsOpen = false; alertPage = GuardianAlertPage.PRIVACY }) {
                        Text("Notification Privacy")
                    }
                    TextButton(onClick = { settingsOpen = false; alertPage = GuardianAlertPage.RETENTION }) {
                        Text("Alert retention")
                    }
                    TextButton(onClick = { settingsOpen = false; retentionOpen = true }) {
                        Text("Messages, retention & recovery")
                    }
                    Text("Message details require authentication. Active holds always hide message text.")
                    TextButton(onClick = {
                        loadArchive({ store, _, _ -> store.monitoredContacts() }) {
                            contacts = it
                            settingsOpen = false
                            contactsOpen = true
                        }
                    }) { Text("Monitored Contacts") }
                    GuardianCard("Cloud assistance") {
                        Text("Review and approve each cloud transfer from a message or conversation.")
                    }
                    GuardianCloudTeacher { settingsOpen && canReview() }
                    TextButton(onClick = {
                        openLearning()
                    }) {
                        Text("Nova Brain settings")
                    }
                    TextButton(onClick = { settingsOpen = false; callShieldOpen = true }) { Text("Call Shield") }
                    TextButton(onClick = { settingsOpen = false; diagnostic = true }) {
                        Text("Share safe diagnostic view")
                    }
                    Text("Cloud Teacher is optional and requires approval for each message. Reset removes saved local learning examples.")
                    LauncherToggle("Use recent local conversation context", conversationContext) { enabled ->
                        loadArchive({ store, _, _ -> store.setConversationContext(enabled) }) { conversationContext = enabled }
                    }
                }
            },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                settingsOpen = false
                loadArchive({ store, _, _ -> store.resetLearning() }) {
                    GuardianCapture.refresh(applicationContext)
                    refresh()
                }
            }) { Text("Reset local learning") } },
            dismissButton = { TextButton(onClick = { settingsOpen = false }) { Text("Cancel") } },
        )
    }

    private var noticePermissionRevision by mutableIntStateOf(0)
    private val requestNoticePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { noticePermissionRevision++ }

    @Composable
    private fun ColumnScope.SafeCentre() {
        val filtered = rows.filter {
            safeCategory == null || safeCategory == it.noticeKind()
        }
        val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("guardian-safe-centre"),
            contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GuardianCard("Protected notifications") {
                    Text("Previews stay hidden until you choose to review. Classifications are local estimates.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { safeSettings = true }) { Text("Safe Notifications settings") }
                    TextButton(enabled = companionNotificationModeAllowed() && canReview(), onClick = {
                        if (canReview() && companionNotificationModeAllowed())
                            startActivity(companionNotificationReviewIntent(this@GuardianInboxActivity))
                    }) { Text("Review message reminders") }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(safeCategory == null, { safeCategory = null }, { Text("All") })
                    GuardianNoticeKind.entries.forEach { kind ->
                        FilterChip(safeCategory == kind, { safeCategory = kind }, { Text(kind.title) })
                    }
                }
            }
            if (filtered.isEmpty()) item {
                GuardianCard(if (rows.isEmpty()) "No retained notifications" else "No notifications in this category") {
                    if (rows.isNotEmpty()) TextButton(onClick = { safeCategory = null }) { Text("Show all notifications") }
                }
            }
            items(filtered, key = { it.id }) { row ->
                val kind = row.noticeKind()
                val color = when (kind) {
                    GuardianNoticeKind.LOW -> guardianPositive
                    GuardianNoticeKind.UPSETTING, GuardianNoticeKind.HIGH -> guardianCaution
                    GuardianNoticeKind.UNCERTAIN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                GuardianCard(kind.title, badge = appLabel(row.conversation), badgeColor = color) {
                    Text(kind.description)
                    Text(date.format(Date(row.arrivedAt)), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    row.patterns.orEmpty().takeIf { it.isNotEmpty() }?.let { cues ->
                        Text(cues.joinToString { it.label })
                    }
                    if (row.section == GuardianInboxSection.COOLING) Text("Cooling down · content hidden")
                    TextButton(enabled = !busy, onClick = { reveal(row) }) { Text("Open protected review") }
                }
            }
        }
        if (safeSettings) {
            val preferences = remember { GuardianSafeNotifications.prefs(this@GuardianInboxActivity) }
            var revision by remember { mutableIntStateOf(0) }
            GuardianAlertDialog(
                onDismissRequest = { safeSettings = false },
                title = { Text("Safe Notifications settings") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("Android controls heads-up duration, sound and vibration. Alert retention controls the shade entry separately.")
                        key(noticePermissionRevision) {
                            Text(if (GuardianSafeNotifications.mayPost(this@GuardianInboxActivity))
                                "Android notification posting allowed" else "Android notification posting disabled")
                        }
                        key(revision) {
                            listOf("enabled" to "Enable Nova Guardian alerts", "main" to "Main WhatsApp",
                                "friends" to "Friends WhatsApp", "sms" to "Monitored SMS/MMS", "tick" to "Low-concern tick")
                                .forEach { (id, label) ->
                                    LauncherToggle(label, preferences.getBoolean(id, id == "tick")) { enabled ->
                                        preferences.edit().putBoolean(id, enabled).apply()
                                        if (!enabled && id != "tick") GuardianSafeNotifications.cancel(this@GuardianInboxActivity)
                                        revision++
                                    }
                                }
                            LauncherToggle("Messenger · additional Nova alert (keeps original)",
                                GuardianSafeNotifications.messengerDuplicateEnabled(this@GuardianInboxActivity)) { enabled ->
                                GuardianSafeNotifications.setMessengerDuplicateEnabled(this@GuardianInboxActivity, enabled)
                                revision++
                            }
                            Text("Requires Messenger capture and Nova Guardian alerts. The additional alert never removes the original or displays conversation details.")
                            LauncherToggle("Quiet hours", preferences.getBoolean("quiet", false)) { enabled ->
                                preferences.edit().putBoolean("quiet", enabled).apply()
                                revision++
                            }
                            LauncherToggle("Use heads-up channel", preferences.getBoolean("heads_up", true)) { enabled ->
                                preferences.edit().putBoolean("heads_up", enabled).apply()
                                revision++
                            }
                            if (preferences.getBoolean("quiet", false)) {
                                fun time(key: String, fallback: Int): String {
                                    val value = preferences.getInt("${key}_minute", preferences.getInt(key, fallback) * 60)
                                    return String.format(java.util.Locale.ROOT, "%02d:%02d", value / 60, value % 60)
                                }
                                var start by remember { mutableStateOf(time("quiet_start", 22)) }
                                var end by remember { mutableStateOf(time("quiet_end", 7)) }
                                OutlinedTextField(start, { start = it.take(5) }, label = { Text("Start (HH:MM)") }, singleLine = true)
                                OutlinedTextField(end, { end = it.take(5) }, label = { Text("End (HH:MM)") }, singleLine = true)
                                val startMinute = guardianNoticeTime(start)
                                val endMinute = guardianNoticeTime(end)
                                TextButton(enabled = startMinute != null && endMinute != null && startMinute != endMinute,
                                    onClick = {
                                        preferences.edit().putInt("quiet_start_minute", checkNotNull(startMinute))
                                            .putInt("quiet_end_minute", checkNotNull(endMinute)).apply()
                                        revision++
                                    }) { Text("Save quiet hours") }
                                GuardianNoticeKind.entries.forEach { kind ->
                                    val key = "quiet_rule_${kind.name}"
                                    val rule = GuardianQuietRule.entries.firstOrNull {
                                        it.name == preferences.getString(key, null)
                                    } ?: GuardianQuietRule.HIDE
                                    TextButton(onClick = {
                                        val next = GuardianQuietRule.entries[(rule.ordinal + 1) % GuardianQuietRule.entries.size]
                                        preferences.edit().putString(key, next.name).apply()
                                        revision++
                                    }) { Text("${kind.title} · ${rule.label}") }
                                }
                                Text("Quiet hours follow local time. Guardian does not replay alerts afterward. Phone and emergency alerts follow their own Android settings.")
                            }
                            TextButton(onClick = { safeSettings = false; alertPage = GuardianAlertPage.RETENTION }) {
                                Text("Alert retention · ${GuardianSafeNotifications.retention(this@GuardianInboxActivity).label}")
                            }
                            TextButton(onClick = { safeSettings = false; alertPage = GuardianAlertPage.PRIVACY }) {
                                Text("Notification Privacy")
                            }
                        }
                        TextButton(onClick = {
                            runCatching { startActivity(GuardianSafeNotifications.channelSettings(this@GuardianInboxActivity)) }
                        }) { Text("Android sound and vibration settings") }
                        val listener by GuardianNotificationListener.state.collectAsState()
                        val listenerAccess = GuardianNotificationListener.hasAccess(this@GuardianInboxActivity)
                        Text(when {
                            !listenerAccess -> "Android notification access is off. Existing archive is available."
                            !listener.connected -> "Android notification access granted. Listener is disconnected."
                            else -> "Guardian notification listener connected"
                        })
                        if (listenerAccess && !listener.connected) TextButton(onClick = {
                            if (GuardianNotificationListener.hasAccess(this@GuardianInboxActivity)) {
                                runCatching {
                                    android.service.notification.NotificationListenerService.requestRebind(
                                        ComponentName(this@GuardianInboxActivity, GuardianNotificationListener::class.java),
                                    )
                                }
                            }
                        }) { Text("Reconnect Guardian listener") }
                        TextButton(onClick = { requestNoticePermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Request Android notification permission")
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { safeSettings = false }) { Text("Done") } },
            )
        }
    }

    private fun appLabel(key: GuardianConversationKey?): String = when {
        key == null -> "Unknown source"
        key.app == GUARDIAN_MESSENGER -> "Facebook Messenger · personal profile"
        key.app != GUARDIAN_WHATSAPP -> "Phone Messages · ${key.app}"
        else -> GuardianSafeNotifications.source(this, key)
    }

    @Composable
    private fun MessageCard(row: GuardianInboxRow, redacted: Boolean) {
        val cooling = row.section == GuardianInboxSection.COOLING
        val caption = when {
            redacted -> "Preview redacted"
            row.assessment == null -> "Awaiting analysis · preview hidden"
            row.assessment == GuardianAssessment.UNCERTAIN && row.section == GuardianInboxSection.READY ->
                "Uncertain · available to read"
            row.assessment == GuardianAssessment.UNCERTAIN -> "Uncertain · preview hidden until reviewed"
            else -> "Content hidden until reviewed"
        }
        Card(onClick = { if (!redacted) reveal(row) }, enabled = !busy && !redacted, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp), colors = guardianCardColors()) {
            val accent = if (cooling) guardianCaution else MaterialTheme.colorScheme.primary
            Row(Modifier.fillMaxWidth().novaPanel(accent, shape = RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val sender = if (showSenders && !redacted) row.senderName else null
                val initials = if (cooling) "" else sender.orEmpty().trim().split(Regex("\\s+")).take(2)
                    .mapNotNull { it.firstOrNull()?.takeIf(Char::isLetterOrDigit) }
                    .joinToString("").uppercase(java.util.Locale.getDefault())
                if (LocalNovaPremium.current && initials.isNotEmpty()) {
                    val colors = MaterialTheme.colorScheme
                    Surface(Modifier.size(42.dp), shape = RoundedCornerShape(50), color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer, border = BorderStroke(1.dp, accent)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(initials, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else if (LocalNovaPremium.current) NovaIlluminatedIcon(Icons.Outlined.Lock, tint = accent)
                else Icon(Icons.Outlined.Lock, null, tint = accent, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (cooling) {
                        GuardianCooldownCopy(if (redacted) null else row.availableAfter,
                            potentiallyUpsetting = row.assessment == GuardianAssessment.UPSETTING)
                        sender?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    } else {
                        Text(when {
                            redacted -> "Sender redacted"
                            showSenders -> sender ?: "Sender unavailable"
                            else -> "Protected message"
                        }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(caption, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(if (redacted) "App and profile redacted" else appLabel(row.conversation),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    row.assessment?.let { Text("Local estimate · ${it.label}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall) }
                    Text(if (redacted) "Arrival time redacted"
                        else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(row.arrivedAt)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                if (!cooling) Icon(Icons.Outlined.ChevronRight, if (redacted) null else "Reveal message", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }

    @Composable
    private fun ColumnScope.Conversations() {
        val grouped = rows.filter { it.conversation != null }.groupBy { checkNotNull(it.conversation) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 18.dp)) {
            item {
                GuardianCard("Conversations") {
                    Text("Incoming Android notifications only. Some messages or outgoing replies may be missing.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        loadArchive({ store, _, _ -> store.monitoredContacts() }) { contacts = it; contactsOpen = true }
                    }) { Text("Monitored Contacts") }
                    TextButton(onClick = { settingsOpen = false; callShieldOpen = true }) { Text("Call Shield") }
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            items(grouped.entries.toList()) { (key, messages) ->
                val newest = messages.maxBy { it.arrivedAt }
                Card(onClick = { conversation = key }, colors = guardianCardColors(), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (showSenders) newest.senderName ?: "Conversation" else "Conversation",
                            style = MaterialTheme.typography.titleMedium)
                        Text("${appLabel(key)} · ${messages.size} captured", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    private suspend fun checkSmsComposerAccess(): String? {
        if (!canReview()) return "Unlock What’s Up to continue."
        if (LauncherEnvironment.current(this) == LauncherEnvironment.DRIVING) {
            return "Exit Driving Mode to prepare an SMS."
        }
        val shiftDriving = withContext(Dispatchers.IO) {
            runCatching {
                val saved = NovaSystemConfig(applicationContext, "working-mode").read()
                WorkingState.decode(saved?.let { org.json.JSONObject(it) }).active?.driving == true
            }.getOrNull()
        } ?: return "Driving Mode status is unavailable."
        if (!canReview()) return "Unlock What’s Up to continue."
        val driving = shiftDriving || LauncherEnvironment.current(this) == LauncherEnvironment.DRIVING
        return "Exit Driving Mode to prepare an SMS.".takeIf { driving }
    }

    private fun clearNativePicker() {
        nativePickerUntil = 0L
        nativePickedImages = emptyList()
        nativePickerReturned = false
    }

    private fun updateNativeRole(snapshot: NativeMessagingRoleSnapshot) {
        nativeRole = snapshot
        if (!snapshot.canCompose) clearNativePicker()
    }

    private fun requestNativeMessagingRole() {
        if (!canReview()) return
        val chooser = nativeMessagingRole.requestIntent()
        if (chooser == null) {
            failure = "Android could not open the default messaging chooser."
            return
        }
        if (runCatching { nativeRoleChooser.launch(chooser) }.isFailure) {
            updateNativeRole(nativeMessagingRole.finishRequest())
            failure = "Android could not open the default messaging chooser."
        }
    }

    private fun openAndroidMessagingDefaults() {
        if (!canReview()) return
        val opened = runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }.isSuccess
        if (!opened) failure = "Open Android Settings and choose your default messaging app under Apps."
    }

    private fun pickNativeImages() {
        if (!canReview() || !nativeMessagingRole.snapshot().canCompose) return
        clearNativePicker()
        nativePickerUntil = SystemClock.elapsedRealtime() + 120_000L
        if (runCatching { nativePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.isFailure) {
            clearNativePicker()
            failure = "The Android photo picker could not be opened."
        }
    }

    private fun canUseNativeMessaging(): Boolean = canReview() && whatsUpSanctuary.current.value == null &&
        nativeMessagingRole.snapshot().holdsRole

    private fun canTransferNativeMessaging(): Boolean = canUseNativeMessaging() &&
        LauncherEnvironment.current(this) != LauncherEnvironment.DRIVING && runCatching {
            val state = NovaSystemConfig(applicationContext, "working-mode").read()
            WorkingState.decode(state?.let { org.json.JSONObject(it) }).active?.driving != true
        }.getOrDefault(false)

    private suspend fun submitNativeDraft(draft: WhatsUpNativeDraft, approved: () -> Boolean): String? {
        checkSmsComposerAccess()?.let { return it }
        val allowed = {
            approved() && draft.isOpen() && canTransferNativeMessaging() && nativeMessagingRole.snapshot().canCompose
        }
        if (!withContext(Dispatchers.IO) { allowed() }) return "Unlock What’s Up and review the draft again."
        return try {
            if (!draft.isMms) {
                withContext(Dispatchers.IO) {
                    NativeSms(applicationContext).send(NativeSmsDraft(draft.recipient, draft.message, draft.subscriptionId),
                        System.currentTimeMillis(), allowed)
                }
                null
            } else {
                val images = draft.images
                try {
                    nativeMmsSendFailure(sendNativeMmsAndWaitForReceipt(applicationContext, draft.subscriptionId,
                        draft.recipient, draft.message, images, allowed))
                } finally { images.forEach { it.bytes.fill(0) } }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "Android could not confirm submission. Review carrier status before sending again."
        }
    }

    private suspend fun openApprovedSmsDraft(draft: SmsComposeDraft, target: SmsComposeTarget): String? {
        if (!canReview()) return "Unlock What’s Up to continue."
        val current = currentSmsComposeTarget(this)
            ?: return "The default messaging app is unavailable."
        if (current.packageName != target.packageName) return "The default messaging app changed. Reopen the SMS composer."
        checkSmsComposerAccess()?.let { return it }
        return try {
            startActivity(smsComposeIntent(draft, current))
            null
        } catch (_: android.content.ActivityNotFoundException) {
            "The default messaging app could not open this draft."
        } catch (_: SecurityException) {
            "Android denied the draft handoff."
        }
    }

    @Composable
    private fun WhatsUpRoute() {
        val appearance = remember { NovaLauncherStore(this).read().appearance }
        val protection by whatsUpSanctuary.current.collectAsState()
        val adaptivePause by GuardianWhatsUpPause.state.collectAsState()
        LaunchedEffect(adaptivePause) {
            while (GuardianWhatsUpPause.current(applicationContext) != null) delay(1000L)
        }
        LaunchedEffect(adaptivePause, rows) {
            val pausedIds = rows.filter { adaptivePause?.blocks(it) == true }.mapTo(hashSetOf()) { it.id }
            if (pausedIds.isNotEmpty()) {
                ++whatsUpArchiveGeneration
                if (whatsUpAnchor in pausedIds || whatsUpVisible.any(pausedIds::contains)) closeWhatsUpThread()
                whatsUpBodies = whatsUpBodies.filterKeys { it !in pausedIds }
                whatsUpOpened = whatsUpOpened - pausedIds
                if (whatsUpReveal?.first in pausedIds) { ++whatsUpRevealVersion; whatsUpReveal = null }
            }
        }
        val allowed = protection == null && whatsUpAllowed()
        val active = allowed && canReview()
        var priorAdaptivePause by remember { mutableStateOf(false) }
        LaunchedEffect(adaptivePause, active) {
            val ended = priorAdaptivePause && adaptivePause?.active != true
            priorAdaptivePause = adaptivePause?.active == true
            if (ended && active) updateWhatsUp()
        }
        val scope = rememberCoroutineScope()
        var smsTarget by remember(active) { mutableStateOf<SmsComposeTarget?>(null) }
        var smsError by remember(active) { mutableStateOf<String?>(null) }
        val currentRole = nativeRole
        var nativeCompose by remember(active, currentRole?.canCompose) { mutableStateOf(false) }
        var nativeHistory by remember(active, currentRole?.holdsRole) { mutableStateOf(false) }
        var composerPhotos by remember(active, currentRole?.canCompose) { mutableStateOf(emptyList<Uri>()) }
        val sims by produceState(emptyList<NativeSmsSim>(), nativeCompose, active, currentRole?.canCompose) {
            if (nativeCompose && active && currentRole?.canCompose == true) {
                value = withContext(Dispatchers.IO) {
                    runCatching { NativeSms(applicationContext).activeSims() }.getOrDefault(emptyList())
                }
            }
        }
        LaunchedEffect(active, nativePickerReturned, currentRole?.canCompose) {
            if (active && nativePickerReturned && currentRole?.canCompose == true) {
                if (SystemClock.elapsedRealtime() < nativePickerUntil && checkSmsComposerAccess() == null) {
                    composerPhotos = nativePickedImages
                    nativeCompose = true
                }
                clearNativePicker()
            }
        }
        SideEffect { updateCaptureAfterComposition(active && whatsUpConcealmentLoaded) }
        LaunchedEffect(allowed) {
            if (!allowed) {
                authenticationPending = false
                lock()
            }
        }
        LaunchedEffect(active) {
            if (active) {
                whatsUpAlertRouting = GuardianSafeNotifications.alertRouting(this@GuardianInboxActivity)
                val personalSettings = withContext(Dispatchers.IO) {
                    runCatching {
                        val store = GuardianCaptureStore(applicationContext)
                        store.whatsUpTrustedContacts() to store.whatsUpConcealedConversations()
                    }
                }
                if (!canReview()) return@LaunchedEffect
                val (trusted, concealedThreads) = personalSettings.getOrElse {
                    failure = "What’s Up privacy settings could not be opened."
                    return@LaunchedEffect
                }
                whatsUpTrusted = trusted
                whatsUpConcealed = concealedThreads
                whatsUpConcealmentLoaded = true
                GuardianCaptureStore.archiveChanges.collectLatest { updateWhatsUp() }
            }
        }
        val remaining = remember(rows) { rows.map { it.remainingMillis }.filter { it > 0L }.minOrNull() }
        LaunchedEffect(active, remaining, whatsUpLoad) {
            if (active && remaining != null) {
                delay(remaining)
                updateWhatsUp()
            }
        }
        val entries = remember(rows, showSenders, whatsUpPreviews, whatsUpReadIds, whatsUpConcealed, adaptivePause) {
            whatsUpConversationMemo.update(rows.filterNot { adaptivePause?.blocks(it) == true }, showSenders,
                whatsUpReadIds, whatsUpPreviews).map { entry ->
                if (whatsUpThreadConcealed(entry)) entry.copy(preview = null, previewState = WhatsUpPreviewState.CONCEALED) else entry
            }
        }
        val thread = entries.firstOrNull { it.key == whatsUpSelected }
            ?: whatsUpAnchor?.let { anchor -> entries.firstOrNull { entry -> anchor in entry.sourceIds } }
        val concealed = thread?.let(::whatsUpThreadConcealed) == true
        val opened = remember(thread, whatsUpTrusted, whatsUpOpened, concealed) {
            if (thread == null || concealed) emptySet() else thread.openedIds(whatsUpTrusted, whatsUpOpened)
        }
        LaunchedEffect(active, thread?.key, whatsUpVisible, whatsUpLoad, concealed, opened) {
            if (active && thread != null && !concealed && whatsUpVisible.isNotEmpty()) {
                val allowedIds = thread.messages.mapTo(hashSetOf()) { it.id }
                val visibleIds = whatsUpVisible.intersect(allowedIds)
                if (visibleIds.isNotEmpty()) loadWhatsUpBodies(visibleIds, thread, opened)
            }
        }
        LauncherStudioTheme(appearance) {
            val light = MaterialTheme.colorScheme.surface.luminance() > .35f
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = light
                bars.isAppearanceLightNavigationBars = light
            }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val composeTarget = smsTarget
                    if (active && whatsUpConcealmentLoaded && nativeCompose && currentRole?.canCompose == true) {
                        WhatsUpNativeComposer(sims, canSendMms = true,
                            canUse = { canUseNativeMessaging() && nativeMessagingRole.snapshot().canCompose },
                            pickedImages = composerPhotos,
                            onPickImages = ::pickNativeImages,
                            onSend = ::submitNativeDraft,
                            onClose = { nativeCompose = false; composerPhotos = emptyList() })
                    } else if (active && whatsUpConcealmentLoaded && nativeHistory && currentRole?.holdsRole == true) {
                        WhatsUpNativeHistory(showSenders, canRead = ::canUseNativeMessaging,
                            canTransfer = ::canTransferNativeMessaging, onClose = { nativeHistory = false })
                    } else if (active && whatsUpConcealmentLoaded && composeTarget != null) {
                        WhatsUpSmsComposer(composeTarget, ::openApprovedSmsDraft) { smsTarget = null }
                    } else if (active && whatsUpConcealmentLoaded && !whatsUpListLoaded && whatsUpHistoryDestination != null) {
                        // Restore only after current metadata and concealment have
                        // been revalidated. No request starts automatically.
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text(failure ?: "Restoring review after unlock…")
                                if (failure != null) TextButton(onClick = { whatsUpHistoryDestination = null }) { Text("Back") }
                            }
                        }
                    } else if (active && whatsUpConcealmentLoaded && !whatsUpListLoaded &&
                        whatsUpIndexRows.isNotEmpty() && adaptivePause == null) {
                        WhatsUpFastIndexList(whatsUpIndexRows) { id ->
                            // Only resolve this capture against the live archive; the
                            // projection never grants thread access or marks a row read.
                            if (canReview() && !whatsUpListLoaded) whatsUpLinkedMessageId = id
                        }
                    } else if (active && whatsUpConcealmentLoaded) {
                        Column(Modifier.fillMaxSize()) {
                            GuardianWhatsUpPauseControls(adaptivePause, showArm = thread == null, canReview = ::canReview)
                            Box(Modifier.weight(1f)) {
                                WhatsUpScreen(entries, thread, whatsUpBodies, whatsUpReveal, smsError ?: failure, showSenders,
                                    whatsUpTrusted, concealed, opened, whatsUpAlertRouting,
                                    onSelect = ::openWhatsUpThread, onBack = ::closeWhatsUpThread,
                                    onComposeSms = {
                                        scope.launch {
                                            smsError = checkSmsComposerAccess()
                                            if (smsError == null) {
                                                val role = nativeMessagingRole.snapshot().also(::updateNativeRole)
                                                when {
                                                    role.canCompose -> nativeCompose = true
                                                    role.needsRecovery -> smsError = "Android could not activate native messaging. Choose your default app in What’s Up settings."
                                                    role.holdsRole -> smsError = "Android messaging permission is required to send from What’s Up."
                                                    else -> {
                                                        smsTarget = currentSmsComposeTarget(this@GuardianInboxActivity)
                                                        if (smsTarget == null) smsError = "Choose a default messaging app in Android settings."
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onVisible = { whatsUpVisible = it }, onView = ::viewWhatsUpMessage,
                                    onTrust = ::setWhatsUpTrusted, onConcealThread = ::setWhatsUpThreadConcealed,
                                    onReassess = ::reassessWhatsUpHistory,
                                    onRouting = ::changeWhatsUpAlertRouting, onForgetTrust = ::forgetWhatsUpTrust,
                                    canChangeAlerts = { canReview() && (thread == null || !adaptivePauseBlocks(thread)) },
                                    onAdaptiveAction = { permit, action, stillEnabled ->
                                        if (thread == null) {
                                            AdaptiveGuardianActionPolicy.retire(permit)
                                            "Approval expired. Review again."
                                        } else dispatchWhatsUpAdaptiveAction(thread, permit, action, stillEnabled)
                                    },
                                    onAdaptiveDismissal = { recommendation, dismissed, stillEnabled ->
                                        thread?.let { saveWhatsUpAdaptiveDismissal(it, recommendation, dismissed, stillEnabled) } == true
                                    },
                                    onInsightFeedback = { row, feedback, stillVisible ->
                                        val selected = thread
                                        if (selected == null) false else withContext(Dispatchers.IO) {
                                            fun authorized() = stillVisible() && canReview() &&
                                                companionReminderAuthority() && canUseWhatsUpNova(selected, withExcerpts = true)
                                            if (!authorized()) false else runCatching {
                                                GuardianCaptureStore(applicationContext).saveInsightFeedback(
                                                    selected.stableId, row.id, feedback, GuardianCapture.retention(applicationContext), ::authorized)
                                            }.getOrDefault(false)
                                        }
                                    },
                                    canReviewReminderSuggestion = { row, source ->
                                        thread?.let { canReviewCompanionWhatsUp(it, row, source) } == true
                                    },
                                    prepareReminderSuggestion = { row, source ->
                                        thread?.let { currentCompanionSuggestion(row, source, it.stableId) {
                                            canReviewCompanionWhatsUp(it, row, source)
                                        } }
                                    },
                                    automaticReminderAllowed = { companionReminderAuthority() && GuardianCapture.isEnabled(applicationContext) &&
                                        GuardianNotificationListener.hasAccess(applicationContext) },
                                    // Wait for the exact archive row acknowledgement. The thread's merged/read
                                    // badge may already be optimistic while its durable write is still in flight.
                                    automaticSourceReady = { id -> rows.companionAutomaticSourceReady(id) },
                                    prepareAutomaticReminder = { row, source, stillVisible ->
                                        thread?.let { currentCompanionSuggestion(row, source, it.stableId, automatic = true) {
                                            stillVisible() && canReviewCompanionWhatsUp(it, row, source) &&
                                                GuardianCapture.isEnabled(applicationContext) && GuardianNotificationListener.hasAccess(applicationContext)
                                        } }
                                    },
                                    recheckAutomaticReminder = { row, source, stillVisible ->
                                        thread?.let { currentAutomaticCompanionSource(row, it.stableId) {
                                            stillVisible() && canReviewCompanionWhatsUp(it, row, source) &&
                                                GuardianCapture.isEnabled(applicationContext) && GuardianNotificationListener.hasAccess(applicationContext)
                                        } } == true
                                    },
                                    openAutomaticReminder = { row, source, excerpt, stillVisible ->
                                        thread?.let { openCompanionSuggestion(row, source, excerpt, it.stableId, automatic = true) {
                                            stillVisible() && canReviewCompanionWhatsUp(it, row, source) &&
                                                GuardianCapture.isEnabled(applicationContext) && GuardianNotificationListener.hasAccess(applicationContext)
                                        } } == true
                                    },
                                    openReminderSuggestion = { row, source, excerpt ->
                                        thread?.let { openCompanionSuggestion(row, source, excerpt, it.stableId) {
                                            canReviewCompanionWhatsUp(it, row, source)
                                        } } == true
                                    },
                                    scheduleMessageReminder = { row, source, excerpt, draft, automatic, stillSelected ->
                                        val sourceThread = thread
                                        if (sourceThread == null) false else {
                                            fun allowed() = stillSelected() && canReviewCompanionWhatsUp(sourceThread, row, source) &&
                                                (!automatic || (GuardianCapture.isEnabled(applicationContext) && GuardianNotificationListener.hasAccess(applicationContext)))
                                            val exact = currentCompanionSuggestion(row, source, sourceThread.stableId, automatic, ::allowed)
                                            val confirmed = CompanionReminderDraft.confirmed(draft.title, draft.date?.toString().orEmpty(), draft.time?.toString().orEmpty())
                                            exact?.excerpt() == excerpt && confirmed == draft && allowed() &&
                                                openCompanionScheduledReminder(this@GuardianInboxActivity, draft, ::allowed)
                                        }
                                    },
                                    onConceal = { ++whatsUpRevealVersion; whatsUpReveal = null },
                                    prepareNovaExcerpts = { ids -> thread?.let { prepareWhatsUpNova(it, ids) }.orEmpty() },
                                    sendToNova = { request, consent ->
                                        val current = checkNotNull(thread)
                                        sendWhatsUpNova(current, request, consent)
                                    },
                                    historyReviewEntries = entries.filterNot(::whatsUpThreadConcealed),
                                    reviewHistoryBatch = { ids, ownerExpanded, stillRunning ->
                                        withContext(Dispatchers.IO) {
                                            fun authorized() = stillRunning() && canReview() && whatsUpConcealmentLoaded
                                            if (!authorized()) null else runCatching {
                                                val ctx = applicationContext
                                                GuardianCaptureStore(ctx).reviewLocalHistoryBatch(
                                                    ids, GuardianCapture.retention(ctx), guardianInboxClock(ctx), ::authorized, ownerExpanded = ownerExpanded)
                                            }.getOrNull()
                                        }
                                    },
                                    // Connect the authenticated reader to the same scoped archive used by Companion.
                                    // No advisory read may outlive the exact visible source, reader or provider authority.
                                    loadMessageAdvisories = { ids, stillSelected ->
                                        val current = thread
                                        if (current == null || ids.isEmpty() || !current.sourceIds.containsAll(ids)) emptyMap()
                                        else withContext(Dispatchers.IO) {
                                            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                                            fun authorized() = job?.isActive == true && stillSelected() &&
                                                companionReminderAuthority() && canUseWhatsUpNova(current, withExcerpts = true)
                                            if (!authorized()) emptyMap() else runCatching {
                                                GuardianCaptureStore(applicationContext).messageAnalysisAdvisories(
                                                    ids, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext), ::authorized)
                                            }.getOrDefault(emptyMap()).takeIf { authorized() }.orEmpty()
                                        }
                                    },
                                    loadConversationEvidence = { ids, stillSelected ->
                                        val current = thread
                                        if (current == null || ids.isEmpty() || !current.sourceIds.containsAll(ids)) null
                                        else withContext(Dispatchers.IO) {
                                            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                                            fun authorized() = job?.isActive == true && stillSelected() &&
                                                companionReminderAuthority() && canUseWhatsUpNova(current, withExcerpts = true)
                                            if (!authorized()) null else runCatching {
                                                GuardianCaptureStore(applicationContext).conversationMessageEvidence(
                                                    ids, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext), ::authorized)
                                            }.getOrNull().takeIf { authorized() }
                                        }
                                    },
                                    remoteMessageReview = RemoteMessageReviewActions(
                                        status = ::remoteMessageReviewStatus,
                                        grant = ::grantRemoteMessageScope,
                                        revoke = ::revokeRemoteMessageScope,
                                        review = ::reviewRemoteMessage,
                                        plan = ::remoteHistoryPlan,
                                        budget = ::remoteMessageReviewBudget,
                                        loadJournal = {
                                            withContext(Dispatchers.IO) {
                                                if (!canReview() || !whatsUpConcealmentLoaded || diagnostic) null
                                                else GuardianCaptureStore(applicationContext).readOwnerHistoryJournal {
                                                    canReview() && whatsUpConcealmentLoaded && !diagnostic
                                                }
                                            }
                                        },
                                        saveJournal = { journal ->
                                            withContext(Dispatchers.IO) {
                                                GuardianCaptureStore(applicationContext).writeOwnerHistoryJournal(journal) {
                                                    canReview() && whatsUpConcealmentLoaded && !diagnostic
                                                }
                                            }
                                        },
                                    ),
                                    onShowSendersChanged = { enabled ->
                                        if (canReview() && !diagnostic) {
                                            privacy.edit().putBoolean("authenticated_sender_names", enabled).apply()
                                            showSenders = enabled
                                        }
                                    },
                                    onLockReader = { if (canReview()) lock() },
                                    listLoading = !whatsUpListLoaded,
                                    restoreHistoryDestination = whatsUpHistoryDestination,
                                    onHistoryDestinationChanged = { destination ->
                                        if (canReview()) whatsUpHistoryDestination = destination
                                    },
                                    nativeMessagingOptions = if (currentRole != null &&
                                        (currentRole.canRequest || currentRole.holdsRole || currentRole.needsRecovery)) {
                                        {
                                            NovaCompactCard {
                                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text("Android messaging", style = MaterialTheme.typography.titleMedium)
                                                    NovaCompactDivider()
                                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                        Column(Modifier.weight(1f)) {
                                                            Text("Default SMS app", style = MaterialTheme.typography.titleSmall)
                                                            Text("Current status in Android", style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                        Text(when {
                                                            currentRole.needsRecovery -> "Needs recovery"
                                                            currentRole.holdsRole -> "What’s Up"
                                                            else -> "Not selected"
                                                        }, style = MaterialTheme.typography.labelLarge,
                                                            color = if (currentRole.needsRecovery) MaterialTheme.colorScheme.error
                                                            else MaterialTheme.colorScheme.primary)
                                                    }
                                                    if (currentRole.needsRecovery) {
                                                        Text("Android selected What’s Up but did not grant usable SMS access. Choose another messaging app in Android to restore message delivery and draft handoff.",
                                                            style = MaterialTheme.typography.bodySmall)
                                                        Button(onClick = ::openAndroidMessagingDefaults, modifier = Modifier.fillMaxWidth()) { Text("Open Android default apps") }
                                                    } else if (currentRole.holdsRole) {
                                                        Text("What’s Up is the current default messaging app. Switching apps in Android restores notification history and SMS draft handoff.",
                                                            style = MaterialTheme.typography.bodySmall)
                                                        Button(onClick = { if (canUseNativeMessaging()) nativeHistory = true }, modifier = Modifier.fillMaxWidth()) {
                                                            Text("Review native SMS and MMS history")
                                                        }
                                                        TextButton(onClick = ::openAndroidMessagingDefaults) { Text("Change default messaging app") }
                                                    } else {
                                                        Text("Choose What’s Up in Android to receive SMS and review carrier MMS here. Android lets you switch back to your previous messaging app.",
                                                            style = MaterialTheme.typography.bodySmall)
                                                        Button(onClick = ::requestNativeMessagingRole, modifier = Modifier.fillMaxWidth()) { Text("Choose default messaging app") }
                                                    }
                                                }
                                            }
                                        }
                                    } else null)
                            }
                        }
                    } else {
                        WhatsUpLocked(
                            allowed = allowed, fingerprint = allowed && biometrics.available(),
                            pending = authenticationPending, failure = failure,
                            onFingerprint = ::openWhatsUpBiometrics, onPin = ::requestWhatsUpPin,
                        )
                    }
                }
            }
        }
    }

    private suspend fun saveWhatsUpAdaptiveDismissal(
        thread: WhatsUpConversationEntry,
        recommendation: AdaptiveGuardianPolicy.Recommendation,
        dismissed: Boolean,
        stillEnabled: () -> Boolean,
    ): Boolean {
        fun allowed() = runCatching {
            stillEnabled() && canUseWhatsUpNova(thread, withExcerpts = true) && !diagnostic &&
                LauncherEnvironment.current(this) == LauncherEnvironment.NORMAL &&
                recommendation.source().messageId() in thread.sourceIds && whatsUpSanctuary.current.value == null
        }.getOrDefault(false)
        if (!allowed()) return false
        val result = withContext(Dispatchers.IO) {
            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
            runCatching {
                GuardianCaptureStore(applicationContext).setAdaptiveSuggestionDismissed(
                    recommendation, dismissed, GuardianCapture.retention(applicationContext),
                    mayCommit = { job?.isActive == true && allowed() },
                )
            }.getOrDefault(false)
        }
        if (!allowed()) return false
        if (result) updateWhatsUp()
        return result
    }

    private suspend fun dispatchWhatsUpAdaptiveAction(
        thread: WhatsUpConversationEntry,
        permit: AdaptiveGuardianActionPolicy.Permit,
        action: AdaptiveGuardianActionPolicy.Action,
        stillEnabled: () -> Boolean,
    ): String? {
        fun allowed() = runCatching {
            stillEnabled() && canUseWhatsUpNova(thread, withExcerpts = true) &&
                permit.source().messageId() in thread.sourceIds && whatsUpSanctuary.current.value == null
        }.getOrDefault(false)
        fun burn() {
            AdaptiveGuardianActionPolicy.retire(permit)
        }
        if (!allowed()) {
            burn()
            return "Approval expired. Review again."
        }
        val outcome = try {
            withContext(Dispatchers.IO) {
                val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                runCatching {
                    GuardianCaptureStore(applicationContext).dispatchAdaptiveAction(
                        permit, action, GuardianCapture.retention(applicationContext),
                        mayCommit = { job?.isActive == true && allowed() },
                    )
                }.getOrDefault(GuardianAdaptiveActionResult.REJECTED)
            }
        } finally { burn() }
        // A successful Main-only pause intentionally retires the source thread and its
        // view authority. The live pause flow closes that thread and shows its timer.
        if (outcome == GuardianAdaptiveActionResult.MAIN_ROWS_PAUSED) return null
        if (!allowed()) return "Approval expired. Review again."
        return when (outcome) {
            GuardianAdaptiveActionResult.HELD -> {
                updateWhatsUp()
                "Message cooldown applied."
            }
            GuardianAdaptiveActionResult.ALREADY_PROTECTED -> "This message already has a protection decision. Nova did not change it."
            GuardianAdaptiveActionResult.REVIEW_CONTROLS -> {
                // Existing no-payload workspace entry retires old authentication. No
                // session, preset, app rule, timer or DND change is made by this route.
                if (runCatching { startActivity(privateWorkspaceEntryIntent(this)) }.isSuccess) null
                else "Open NovaOS and select Sanctuary to review its controls."
            }
            GuardianAdaptiveActionResult.MAIN_ROWS_PAUSED -> null
            GuardianAdaptiveActionResult.REJECTED -> "The evidence, permission or protection state changed. Nothing was applied."
        }
    }

    @Composable
    private fun CompanionNotificationReviewRoute() {
        fun current(): Boolean = companionNotificationReview && companionReminderAuthority() && companionNotificationModeAllowed()
        CompanionNotificationReviewPane(
            authenticated = authenticated,
            canReview = ::current,
            unlock = ::authenticate,
            close = ::finish,
            claimAttention = if (companionReviewToken != null) ({
                if (!current()) null else {
                    val token = companionReviewToken
                    companionReviewToken = null
                    uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.claimReview(
                        applicationContext, token, current())
                }
            }) else null,
            sourceLabel = { row -> appLabel(row.conversation) },
            load = {
                withContext(Dispatchers.IO) {
                    val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                    runCatching { GuardianCaptureStore(applicationContext).companionNotificationReviewRows(
                        GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext)
                    ) { job?.isActive == true && current() } }.getOrDefault(emptyList())
                }
            },
            openConversation = { row, stillSelected ->
                if (!current() || !stillSelected()) false else {
                    val stillRetained = withContext(Dispatchers.IO) {
                        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                        runCatching { GuardianCaptureStore(applicationContext).companionNotificationReviewRows(
                            GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext)
                        ) { job?.isActive == true && current() && stillSelected() }.any { it.id == row.id } }.getOrDefault(false)
                    }
                    if (!stillRetained || !current() || !stillSelected()) false else runCatching {
                        startActivity(whatsUpIntent(this@GuardianInboxActivity, row.id))
                    }.isSuccess
                }
            },
            loadAnalysisStatus = { id, stillSelected ->
                withContext(Dispatchers.IO) {
                    val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                    fun authorized() = job?.isActive == true && current() && stillSelected()
                    runCatching { GuardianCaptureStore(applicationContext).companionIncomingAnalysis(
                        id, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext), allowed = ::authorized)
                    }.getOrNull().takeIf { authorized() }
                }
            },
            loadAdvisories = { ids, stillSelected ->
                withContext(Dispatchers.IO) {
                    val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                    fun authorized() = job?.isActive == true && current() && stillSelected()
                    if (!authorized()) emptyMap() else runCatching { GuardianCaptureStore(applicationContext).messageAnalysisAdvisories(
                        ids, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext), ::authorized)
                    }.getOrDefault(emptyMap()).takeIf { authorized() }.orEmpty()
                }
            },
            prepare = { row, stillSelected ->
                withContext(Dispatchers.IO) {
                    val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                    runCatching { GuardianCaptureStore(applicationContext).companionNotificationReviewSuggestion(
                        row.id, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext)
                    ) { job?.isActive == true && current() && stillSelected() } }.getOrNull()
                }.takeIf { current() && stillSelected() }
            },
            open = { suggestion, stillSelected ->
                current() && stillSelected() &&
                    openApprovedCompanionReminder(this, suggestion) { current() && stillSelected() }
            },
            openScheduled = { draft, stillSelected ->
                current() && stillSelected() &&
                    openCompanionScheduledReminder(this, draft) { current() && stillSelected() }
            },
        )
    }

    private fun companionReminderAuthority(): Boolean = canReview() && !busy && !diagnostic &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && hasWindowFocus() &&
        whatsUpSanctuary.current.value == null && intelligencePrivateAllowed(this) &&
        LauncherEnvironment.current(this) == LauncherEnvironment.NORMAL && runCatching {
            val state = NovaSystemConfig(applicationContext, "working-mode").read()
            WorkingState.decode(state?.let { org.json.JSONObject(it) }).active?.driving != true
        }.getOrDefault(false)

    private fun canReviewCompanionWhatsUp(thread: WhatsUpConversationEntry, row: GuardianInboxRow, source: String): Boolean =
        companionReminderAuthority() && canUseWhatsUpNova(thread, withExcerpts = true) &&
            row.id in whatsUpVisible && rows.any { it.id == row.id && it.companionReminderEligible() } &&
            (whatsUpReveal?.takeIf { it.first == row.id }?.second ?: whatsUpBodies[row.id]) == source

    private fun canReviewCompanionGuardian(row: GuardianInboxRow, source: String): Boolean =
        companionReminderAuthority() && canAnalyseGuardianMessage(row, source) &&
            rows.any { it.id == row.id && it.companionReminderEligible() }

    private suspend fun currentCompanionSuggestion(
        row: GuardianInboxRow, source: String, threadStableId: String?, automatic: Boolean = false, allowed: () -> Boolean,
    ): CompanionMessageReminderPolicy.Suggestion? {
        if (!allowed()) return null
        val result = withContext(Dispatchers.IO) {
            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
            runCatching {
                GuardianCaptureStore(applicationContext).companionReminderSuggestion(
                    row.id, source, threadStableId, GuardianCapture.retention(applicationContext),
                    guardianInboxClock(applicationContext), automatic = automatic, allowed = { job?.isActive == true && allowed() },
                )
            }.getOrNull()
        }
        return result.takeIf { allowed() }
    }

    private suspend fun currentAutomaticCompanionSource(
        row: GuardianInboxRow, threadStableId: String, allowed: () -> Boolean,
    ): Boolean {
        if (!allowed()) return false
        val current = withContext(Dispatchers.IO) {
            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
            runCatching {
                GuardianCaptureStore(applicationContext).automaticCompanionReminderSourceCurrent(
                    row.id, threadStableId, GuardianCapture.retention(applicationContext),
                    guardianInboxClock(applicationContext), allowed = { job?.isActive == true && allowed() },
                )
            }.getOrDefault(false)
        }
        return current && allowed()
    }

    private suspend fun openCompanionSuggestion(
        row: GuardianInboxRow, source: String, approvedExcerpt: String, threadStableId: String?,
        automatic: Boolean = false, allowed: () -> Boolean,
    ): Boolean {
        // Re-read after the explicit owner review. A stale or changed source never authorizes navigation.
        val current = currentCompanionSuggestion(row, source, threadStableId, automatic, allowed) ?: return false
        if (current.excerpt() != approvedExcerpt || !allowed()) return false
        // Only the exact explicitly approved action title may enter the one-use private presentation.
        // The existing Primary route carries an opaque action; the message, source ID and lease never leave here.
        return openApprovedCompanionReminder(this, current, allowed)
    }

    private fun adaptivePauseBlocks(thread: WhatsUpConversationEntry): Boolean {
        val snapshot = GuardianWhatsUpPause.current(applicationContext) ?: return false
        return thread.messages.any { snapshot.blocks(it) }
    }

    private fun canUseWhatsUpNova(thread: WhatsUpConversationEntry, withExcerpts: Boolean): Boolean =
        canReview() && !adaptivePauseBlocks(thread) && whatsUpAnchor in thread.sourceIds && whatsUpSelected == thread.key &&
            (!withExcerpts || !whatsUpThreadConcealed(thread))

    private fun readWhatsUpNovaExcerpts(ids: Set<String>): Map<String, String> {
        val store = GuardianCaptureStore(applicationContext)
        val days = GuardianCapture.retention(applicationContext)
        val now = guardianInboxClock(applicationContext)
        val safe = store.whatsUpSafeBodies(ids, days, now, maxLength = 768)
        val explicit = whatsUpReveal?.takeIf { it.first in ids && it.first !in safe } ?: return safe
        val current = store.eligibleEvidenceMessage(explicit.first, days, now)?.takeIf { it == explicit.second } ?: return safe
        return safe + (explicit.first to current.take(768).trimEnd(Char::isHighSurrogate))
    }

    private suspend fun prepareWhatsUpNova(thread: WhatsUpConversationEntry, ids: Set<String>): Map<String, String> {
        if (!canUseWhatsUpNova(thread, withExcerpts = true)) return emptyMap()
        val excerpts = withContext(Dispatchers.IO) { readWhatsUpNovaExcerpts(ids.intersect(thread.sourceIds)) }
        return excerpts.takeIf { canUseWhatsUpNova(thread, withExcerpts = true) }.orEmpty()
    }

    private suspend fun sendWhatsUpNova(
        thread: WhatsUpConversationEntry, request: IntelligenceRequest, consent: NovaConsent,
    ): IntelligenceExchange = withContext(Dispatchers.IO) {
        if (consent.analysis && readWhatsUpNovaExcerpts(consent.excerpts.keys) != consent.excerpts) {
            return@withContext IntelligenceExchange(consent.question, "Guardian access changed. Review the selection again.")
        }
        val providers = AssistantProviderSelection(applicationContext)
        val provider = request.provider ?: return@withContext IntelligenceExchange(consent.question, "Select an AI provider first.")
        if (request.choice != consent.providerChoice) {
            return@withContext IntelligenceExchange(consent.question, "Review the question for the selected AI provider.")
        }
        val store = NovaBrainConnectionStore(applicationContext, provider)
        val preview = OwnerPreviewStore(applicationContext)
        request.execute(
            read = { store.read().takeUnless { provider == AssistantProvider.NOVA_BRAIN && preview.isEnabled() } },
            allowed = {
                (!consent.analysis || readWhatsUpNovaExcerpts(consent.excerpts.keys) == consent.excerpts) &&
                    canUseWhatsUpNova(thread, consent.analysis) && providers.choice() == request.choice
            },
            approvedText = consent.payload,
        )
    }


    /** Actual persisted remote permission, separate from manual assistant access.
     * Grant, history dispatch, and advisory reads are authenticated private surfaces.
     * A provider switch or access revision mismatch cannot transfer the previous grant. */
    private fun remoteMessageReviewAuthority() = whatsUp && whatsUpConcealmentLoaded &&
        companionReminderAuthority() && GuardianMessageAnalysisScheduler.allowed(applicationContext)

    private fun remoteMessageConnection(): Pair<NovaBrainConfiguration, AssistantProviderChoice>? {
        val ctx = applicationContext
        val choice = AssistantProviderSelection(ctx).choice()
        if (choice.provider == AssistantProvider.LOCAL_ONLY || choice.selectionRevision.isNullOrBlank() ||
            choice.connectionRevision.isNullOrBlank() || !choice.manualAccess.allowsReview() ||
            (choice.provider == AssistantProvider.NOVA_BRAIN && OwnerPreviewStore(ctx).isEnabled())) return null
        val configuration = NovaBrainConnectionStore(ctx, choice.provider).read() ?: return null
        return (configuration to choice).takeIf { AssistantProviderSelection(ctx).choice() == choice }
    }

    private suspend fun remoteMessageReviewStatus(): RemoteMessageReviewStatus? = withContext(Dispatchers.IO) {
        if (!canReview() || !whatsUpConcealmentLoaded) return@withContext null
        runCatching {
            val ctx = applicationContext
            val choice = AssistantProviderSelection(ctx).choice()
            val store = GuardianCaptureStore(ctx)
            val scope = store.readMessageAnalysisScope()
            val configured = remoteMessageReviewAuthority() && remoteMessageConnection()?.second == choice
            val active = configured && scope?.let { store.isMessageAnalysisScopeCurrent(it, choice, System.currentTimeMillis()) } == true
            RemoteMessageReviewStatus(choice, configured, scope, active)
        }.getOrNull()?.takeIf { canReview() && whatsUpConcealmentLoaded }
    }

    private suspend fun remoteMessageReviewBudget(expected: AssistantProviderChoice,
        stillRunning: () -> Boolean): RemoteMessageReviewBudget? = withContext(Dispatchers.IO) {
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        fun authorized() = job?.isActive == true && stillRunning() && remoteMessageReviewAuthority()
        if (!authorized()) return@withContext null
        try {
            val connection = remoteMessageConnection()?.takeIf { it.second == expected } ?: return@withContext null
            fun current() = authorized() && remoteMessageConnection() == connection
            if (!current()) return@withContext null
            val (status, moneyOnly) = AutomaticMessageAnalysisClient().readStatus(connection.first, expected, ::current)
            RemoteMessageReviewBudget(status, System.currentTimeMillis(), moneyOnly).takeIf { current() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { null }
    }

    private suspend fun grantRemoteMessageScope(expected: AssistantProviderChoice, ids: Set<String>, allConversations: Boolean,
        stillRunning: () -> Boolean): Boolean = withContext(Dispatchers.IO) {
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        fun authorized() = job?.isActive == true && stillRunning() && remoteMessageReviewAuthority()
        if (!authorized() || (ids.isEmpty() && !allConversations)) return@withContext false
        runCatching {
            val ctx = applicationContext
            val connection = remoteMessageConnection()?.takeIf { it.second == expected } ?: return@runCatching false
            val store = GuardianCaptureStore(ctx)
            val now = guardianInboxClock(ctx)
            val pause = GuardianWhatsUpPause.current(ctx)
            val concealed = store.whatsUpConcealedConversations()
            val current = whatsUpConversationEntries(store.whatsUpRows(GuardianCapture.retention(ctx), now), showSenders = false)
                .filterNot { entry -> entry.isConcealed(concealed) || entry.messages.any { pause?.blocks(it) == true } }
                .mapTo(hashSetOf()) { it.stableId }
            if (!current.containsAll(ids)) return@runCatching false
            val granted = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), expected.provider,
                checkNotNull(expected.selectionRevision), checkNotNull(expected.connectionRevision), ids, allConversations, includeUnflaggedLowContext = true)
            store.grantMessageAnalysisScope(granted, now.wall) {
                authorized() && remoteMessageConnection() == connection &&
                    GuardianWhatsUpPause.current(ctx) == pause && store.whatsUpConcealedConversations() == concealed
            }
        }.getOrDefault(false)
    }

    private suspend fun revokeRemoteMessageScope(): Boolean = withContext(Dispatchers.IO) {
        // Revocation remains available even if provider/capture access has been disabled.
        if (!canReview() || !whatsUpConcealmentLoaded || diagnostic) return@withContext false
        runCatching { GuardianCaptureStore(applicationContext).revokeMessageAnalysisScope() }.getOrDefault(false)
    }

    private suspend fun remoteHistoryPlan(scope: AutomaticMessageAnalysisScope, selected: Set<String>,
        allSelected: Boolean, includeProtected: Boolean, stillRunning: () -> Boolean):
        uk.co.traynor.privategallery.core.guardian.HistoryReviewPlan? = withContext(Dispatchers.IO) {
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        fun authorized() = job?.isActive == true && stillRunning() && remoteMessageReviewAuthority()
        if (!authorized()) return@withContext null
        runCatching {
            val ctx = applicationContext
            val choice = remoteMessageConnection()?.second ?: return@runCatching null
            GuardianCaptureStore(ctx).historyReviewPlan(scope, choice, selected, allSelected, includeProtected,
                GuardianCapture.retention(ctx), guardianInboxClock(ctx), ::authorized)
        }.getOrNull()
    }

    private suspend fun reviewRemoteMessage(scope: AutomaticMessageAnalysisScope, id: String, includeProtected: Boolean,
        stillRunning: () -> Boolean): ScopedMessageDispatchResult = withContext(Dispatchers.IO) {
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        fun authorized() = job?.isActive == true && stillRunning() && remoteMessageReviewAuthority()
        if (!authorized()) return@withContext ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.UNAVAILABLE)
        runCatching {
            val ctx = applicationContext
            val store = GuardianCaptureStore(ctx)
            val choice = remoteMessageConnection()?.second ?: return@runCatching ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.UNAVAILABLE)
            val days = GuardianCapture.retention(ctx)
            val candidate = store.messageAnalysisCandidates(scope, choice, setOf(id), days, guardianInboxClock(ctx),
                ::authorized, incomingOnly = false, ownerHistoryProtected = includeProtected).singleOrNull() ?: return@runCatching ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.NOT_ELIGIBLE)
            GuardianMessageAnalysisDispatcher(store).dispatchDetailed(scope, candidate.conversationId, candidate.captureId, days,
                clock = { guardianInboxClock(ctx) }, ownerAuthorized = ::authorized, currentConnection = ::remoteMessageConnection, ownerHistoryProtected = includeProtected, automaticFutureOnly = false)
        }.getOrDefault(ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.UNAVAILABLE))
    }

    private suspend fun updateWhatsUp() {
        if (!canReview()) return
        val generation = ++whatsUpArchiveGeneration
        val revision = GuardianCaptureStore.archiveChanges.value
        fun current() = canReview() && generation == whatsUpArchiveGeneration &&
            revision == GuardianCaptureStore.archiveChanges.value
        val startedAt = SystemClock.elapsedRealtime()
        val snapshotMemo = whatsUpSnapshotMemo
        val readSession = whatsUpReadSession
        fun publishInitialMetadata(snapshot: List<GuardianInboxRow>) {
            if (!current() || whatsUpListLoaded) return
            rows = snapshot
            whatsUpPreviews = emptyMap()
            whatsUpListLoaded = true
            whatsUpIndexRows = emptyList()
            ++whatsUpLoad
            if (uk.co.traynor.privategallery.BuildConfig.DEBUG)
                android.util.Log.d("WhatsUpPerformance", "first_metadata_ms=${SystemClock.elapsedRealtime()-startedAt} rows=${snapshot.size}")
        }
        if (!whatsUpListLoaded) {
            whatsUpIndexRows = emptyList()
            val index = withContext(Dispatchers.IO) {
                GuardianCaptureStore(applicationContext).readWhatsUpIndex(
                    GuardianCapture.retention(applicationContext), showSenders, ::current)
            }
            if (!current()) return
            whatsUpIndexRows = index.orEmpty()
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val store = GuardianCaptureStore(applicationContext)
                val days = GuardianCapture.retention(applicationContext)
                val now = guardianInboxClock(applicationContext)
                store.whatsUpInitialSnapshot(days, now, showSenders, snapshotMemo, readSession,
                    onMetadataReady = { metadata, _ ->
                        runOnUiThread { publishInitialMetadata(metadata) }
                    }, allowed = ::current)
            }
        }
        if (!current()) return
        val (snapshot, entries) = result.getOrElse {
            closeWhatsUpThread()
            whatsUpPreviews = emptyMap()
            rows = emptyList()
            whatsUpListLoaded = false
            whatsUpIndexRows = emptyList()
            failure = "The encrypted Guardian archive could not be read."
            return
        }
        // A queued main-thread publication may have painted already. The
        // authoritative result is still required before resolving exact links.
        publishInitialMetadata(snapshot)
        whatsUpLinkedMessageId?.let { id ->
            whatsUpLinkedMessageId = null
            intent.removeExtra(WHATS_UP_LINKED_MESSAGE)
            val linked = entries.firstOrNull { id in it.sourceIds }
            if (linked != null) openWhatsUpThread(linked)
            else failure = "The linked message is no longer available."
        }
        if (uk.co.traynor.privategallery.BuildConfig.DEBUG)
            android.util.Log.d("WhatsUpPerformance", "metadata_ms=${SystemClock.elapsedRealtime()-startedAt} rows=${snapshot.size}")
        val previews = withContext(Dispatchers.IO) {
            runCatching {
                val store = GuardianCaptureStore(applicationContext)
                val days = GuardianCapture.retention(applicationContext)
                val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                store.whatsUpListPreviews(entries, days, guardianInboxClock(applicationContext), readSession) {
                    job?.isActive == true && current()
                }
            }
        }
        if (!current()) return
        // Drop previously shown bodies the moment the new metadata retracts eligibility.
        val safeIds = snapshot.filter { it.mayShowWhatsUpBody() }.mapTo(hashSetOf()) { it.id }
        whatsUpBodies = whatsUpBodies.filterKeys { it in safeIds }
        if (whatsUpReveal?.first?.let { id ->
                snapshot.none { it.id == id && it.section != GuardianInboxSection.COOLING }
            } == true) { ++whatsUpRevealVersion; whatsUpReveal = null }
        rows = snapshot
        whatsUpPreviews = previews.getOrElse { emptyMap() }
        whatsUpListLoaded = true
        if (previews.isFailure) failure = "Conversation previews could not be verified. Message history remains available."
        ++whatsUpLoad
        if (uk.co.traynor.privategallery.BuildConfig.DEBUG)
            android.util.Log.d("WhatsUpPerformance", "preview_ms=${SystemClock.elapsedRealtime()-startedAt} conversations=${entries.size}")
        whatsUpLinkedMessageId?.let { id ->
            whatsUpLinkedMessageId = null
            intent.removeExtra(WHATS_UP_LINKED_MESSAGE)
            val linked = entries.firstOrNull { id in it.sourceIds }
            if (linked != null) openWhatsUpThread(linked)
            else failure = "The linked message is no longer available."
        }
    }

    private suspend fun loadWhatsUpBodies(ids: Set<String>, thread: WhatsUpConversationEntry, opened: Set<String>) {
        if (!canReview() || adaptivePauseBlocks(thread)) return
        val generation = whatsUpArchiveGeneration
        val readSession = whatsUpReadSession
        val revision = GuardianCaptureStore.archiveChanges.value
        val unload = ids - whatsUpBodies.keys
        if (unload.isEmpty()) return
        val unread = thread.messages.asSequence().filterNot { it.whatsUpRead || it.id in whatsUpReadIds }
            .map { it.id }.toSet()
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val store = GuardianCaptureStore(applicationContext)
                val days = GuardianCapture.retention(applicationContext)
                val clock = guardianInboxClock(applicationContext)
                store.whatsUpThreadBodies(unload, days, clock, opened, readSession = readSession) {
                    canReview() && generation == whatsUpArchiveGeneration &&
                        revision == GuardianCaptureStore.archiveChanges.value
                }
            }
        }
        if (!canReview() || generation != whatsUpArchiveGeneration || revision != GuardianCaptureStore.archiveChanges.value ||
            whatsUpAnchor !in thread.sourceIds || whatsUpThreadConcealed(thread) || adaptivePauseBlocks(thread)) return
        result.onSuccess { bodies ->
            whatsUpBodies = whatsUpBodies + bodies
            val readIds = bodies.keys.intersect(unread)
            if (readIds.isNotEmpty()) {
                whatsUpReadIds = whatsUpReadIds + readIds
                withContext(Dispatchers.IO) {
                    if (kotlinx.coroutines.currentCoroutineContext().isActive) runCatching {
                        GuardianCaptureStore(applicationContext).markWhatsUpRead(
                            readIds, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext))
                    }
                }
            }
        }.onFailure {
            whatsUpBodies = whatsUpBodies - unload
            failure = "These messages could not be read."
        }
    }

    private fun openWhatsUpThread(entry: WhatsUpConversationEntry) {
        if (!canReview() || adaptivePauseBlocks(entry) || whatsUpSelected == entry.key) return
        closeWhatsUpThread()
        whatsUpSelected = entry.key
        whatsUpAnchor = entry.newestId
        if (entry.unreadCount == 0) return

        // Save the local acknowledgement independently of content access and Guardian review.
        val ids = entry.sourceIds - whatsUpReadIds
        lifecycleScope.launch {
            if (!canReview() || adaptivePauseBlocks(entry)) return@launch
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    if (adaptivePauseBlocks(entry)) return@runCatching false
                    GuardianCaptureStore(applicationContext).markWhatsUpRead(
                        ids, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext),
                    )
                }.getOrDefault(false)
            }
            if (!canReview()) return@launch
            if (saved) whatsUpReadIds = whatsUpReadIds + ids
            else if (whatsUpAnchor in entry.sourceIds) failure = "The new-message badge could not be cleared."
        }
    }

    private fun closeWhatsUpThread() {
        whatsUpOpened = emptySet()
        whatsUpSelected = null
        whatsUpAnchor = null
        whatsUpBodies = emptyMap()
        whatsUpVisible = emptySet()
        ++whatsUpRevealVersion
        whatsUpReveal = null
        failure = null
    }

    private fun whatsUpThreadConcealed(thread: WhatsUpConversationEntry): Boolean =
        thread.isConcealed(whatsUpConcealed)

    private fun setWhatsUpThreadConcealed(thread: WhatsUpConversationEntry, concealed: Boolean) {
        if (!canReview() || adaptivePauseBlocks(thread) || busy || whatsUpAnchor !in thread.sourceIds) return
        if (concealed) {
            whatsUpConcealed = whatsUpConcealed + (thread.stableId to thread.sourceIds)
            whatsUpPreviews = whatsUpPreviews - thread.sourceIds
            whatsUpOpened = emptySet()
            whatsUpBodies = emptyMap()
            ++whatsUpRevealVersion
            whatsUpReveal = null
        }
        loadArchive({ store, _, _ ->
            store.setWhatsUpConversationConcealed(thread.stableId, thread.sourceIds, concealed).also {
                if (concealed) GuardianSafeNotifications.cancelForRows(applicationContext, thread.sourceIds)
            }
        }) { saved ->
            whatsUpConcealed = saved
            if (!concealed && whatsUpAnchor in thread.sourceIds) {
                whatsUpOpened = thread.messages.filter { it.mayOpenInWhatsUpThread() }.mapTo(hashSetOf()) { it.id }
            }
        }
    }

    private fun setWhatsUpTrusted(thread: WhatsUpConversationEntry, trusted: Boolean) {
        if (!canReview() || adaptivePauseBlocks(thread) || (trusted && whatsUpAnchor !in thread.sourceIds) || thread.trustKeys.isEmpty()) return
        loadArchive({ store, days, now ->
            val current = whatsUpConversationEntries(store.whatsUpRows(days, now), showSenders = false)
                .firstOrNull { thread.newestId in it.sourceIds && it.key == thread.key }
            val keys = current?.trustKeys?.takeIf { it == thread.trustKeys }
            keys?.let { store.setWhatsUpContactTrusted(it, trusted) }
        }) { saved ->
            if (saved == null) failure = "This conversation’s identity could not be verified."
            else {
                whatsUpTrusted = saved
                if (!trusted) GuardianSafeNotifications.cancelWhatsUp(this)
                if (whatsUpAnchor in thread.sourceIds) {
                    whatsUpOpened = emptySet()
                    if (!trusted) whatsUpBodies = emptyMap()
                    ++whatsUpLoad
                }
            }
        }
    }

    private fun reassessWhatsUpHistory(thread: WhatsUpConversationEntry) {
        if (!canReview() || adaptivePauseBlocks(thread) || whatsUpAnchor !in thread.sourceIds) return
        loadArchive({ store, days, now ->
            val current = whatsUpConversationEntries(store.whatsUpRows(days, now), showSenders = false)
                .firstOrNull { thread.newestId in it.sourceIds && it.key == thread.key }
                ?: return@loadArchive null
            val trustedIds = current.localReassessmentIds(store.whatsUpTrustedContacts())
            if (adaptivePauseBlocks(current)) return@loadArchive null
            store.reassessWhatsUpHistory(trustedIds, days, now)
        }) { updated ->
            if (updated == null) failure = "This conversation’s identity could not be verified."
        }
    }

    private fun changeWhatsUpAlertRouting(routing: GuardianAlertRouting) {
        if (!canReview()) return
        GuardianSafeNotifications.setAlertRouting(this, routing)
        whatsUpAlertRouting = routing
    }

    private fun forgetWhatsUpTrust(key: GuardianTrustedContactKey) {
        if (!canReview() || key !in whatsUpTrusted) return
        loadArchive({ store, _, _ -> store.setWhatsUpContactTrusted(setOf(key), false) }) {
            whatsUpTrusted = it
            GuardianSafeNotifications.cancelWhatsUp(this)
        }
    }

    private fun viewWhatsUpMessage(row: GuardianInboxRow) {
        if (!canReview() || GuardianWhatsUpPause.blocks(applicationContext, row) || busy || row.id !in whatsUpVisible ||
            rows.none { it.id == row.id && it.section != GuardianInboxSection.COOLING }) return
        val version = ++whatsUpRevealVersion
        val anchor = whatsUpAnchor ?: return
        whatsUpReveal = null
        loadArchive({ store, days, now ->
            if (GuardianWhatsUpPause.blocks(applicationContext, row)) null else
                store.prepareInboxReview(row.id, days, now)?.also { store.markWhatsUpRead(setOf(row.id), days, now) }
        }) { message ->
            if (GuardianWhatsUpPause.blocks(applicationContext, row) || version != whatsUpRevealVersion || anchor != whatsUpAnchor ||
                rows.none { it.id == row.id && it.section != GuardianInboxSection.COOLING }) return@loadArchive
            if (message == null) failure = "Guardian is still protecting this message."
            else {
                whatsUpReadIds = whatsUpReadIds + row.id
                whatsUpReveal = row.id to message.second
            }
        }
    }

    private fun conversationSubtitle(key: GuardianConversationKey): String {
        val sender = if (showSenders) rows.filter { it.conversation == key }.maxByOrNull { it.arrivedAt }?.senderName
            else null
        return listOfNotNull(sender, appLabel(key)).joinToString(" · ")
    }

    @Composable
    private fun ColumnScope.ConversationDetail(thread: GuardianConversationKey?) {
        val ordered = rows.filter { (if (thread == null) it.id == detail?.id else it.conversation == thread) && (matches?.contains(it.id) ?: true) }.sortedBy { it.arrivedAt }
        val dates = ordered.groupBy { DateFormat.getDateInstance(DateFormat.FULL).format(Date(it.arrivedAt)) }
        val scroll = rememberLazyListState()
        val openedId = detail?.id
        LaunchedEffect(openedId) {
            if (openedId == null) return@LaunchedEffect
            var index = 1 // The introduction precedes the date groups.
            for (messages in dates.values) {
                val offset = messages.indexOfFirst { it.id == openedId }
                if (offset >= 0) {
                    scroll.scrollToItem(index + 1 + offset)
                    break
                }
                index += 1 + messages.size
            }
        }
        LazyColumn(Modifier.weight(1f).testTag("guardian-conversation-history"), state = scroll, verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 22.dp)) {
            item {
                GuardianCard("Notification-derived history") {
                    Text("Incoming messages only. The history may be incomplete.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!whatsUp) {
                        OutlinedTextField(query, { query = it.take(100); matches = null }, modifier = Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("Search eligible message text") })
                        TextButton(enabled = query.isNotBlank() && !busy, onClick = {
                            val requested = query.trim()
                            conversationPreview = null
                            loadArchive({ store, days, now -> store.searchInbox(requested, days, now) }) {
                                if (conversation == thread && query.trim() == requested) matches = it
                            }
                        }) { Text("Search") }
                    }
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            dates.forEach { (date, messages) ->
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant, shape = RoundedCornerShape(20.dp)) {
                            Text(date, Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                items(messages, key = { it.id }) { row ->
                    GuardianConversationCard(row, conversationPreview?.takeIf { it.first == row.id }?.second,
                        busy = busy, onReview = { reviewConversationMessage(thread, row) },
                        onLabel = { label -> labelConversationMessage(thread, row, label) },
                        onSkip = { conversationPreview = null; confirmDelete = false })
                    if (conversationPreview?.first == row.id && row.section != GuardianInboxSection.COOLING) {
                        MessageActions(row)
                    }
                }
            }
            if (ordered.isEmpty()) item { Text("No eligible messages found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }

    private fun canAnalyseGuardianMessage(row: GuardianInboxRow, preview: String): Boolean =
        canReview() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && hasWindowFocus() &&
            intelligencePrivateAllowed(this) && conversationPreview == (row.id to preview) &&
            rows.any { it.id == row.id && it.section != GuardianInboxSection.COOLING }

    private fun currentGuardianNovaExcerpt(row: GuardianInboxRow, preview: String): Map<String, String> {
        if (!canAnalyseGuardianMessage(row, preview)) return emptyMap()
        val current = GuardianCaptureStore(applicationContext).eligibleEvidenceMessage(
            row.id, GuardianCapture.retention(applicationContext), guardianInboxClock(applicationContext),
        )
        return if (current == preview) mapOf(row.id to preview.take(768).trimEnd(Char::isHighSurrogate)) else emptyMap()
    }

    @Composable
    private fun GuardianNovaMessage(row: GuardianInboxRow, preview: String) {
        val state = remember(row.id, preview) { WhatsUpNovaState() }
        val available = canAnalyseGuardianMessage(row, preview)
        if (!available) return
        TextButton(enabled = !busy, onClick = {
            state.enabled = !state.enabled
            if (state.enabled) {
                val approvedExcerpt = preview.take(768).trimEnd(Char::isHighSurrogate)
                state.options = true
                state.range = NovaAnalysisRange.SELECTED
                state.selected = setOf(row.id)
                state.consent = novaAnalysisConsent("What patterns does this captured message support?", listOf(row),
                    mapOf(row.id to approvedExcerpt), ZoneId.systemDefault(),
                    AssistantProviderSelection(applicationContext).choice())
            } else state.dismiss()
        }) { Text(if (state.enabled) "Close Nova analysis" else "Analyse with Nova") }
        if (state.enabled) {
            state.turns.takeLast(3).forEach { turn ->
                WhatsUpNovaReply(turn, sourceAccessKey = row to preview,
                    prepareSources = { ids ->
                        withContext(Dispatchers.IO) {
                            currentGuardianNovaExcerpt(row, preview).filterKeys { it in ids }
                        }
                    }, canUseSources = { canAnalyseGuardianMessage(row, preview) })
            }
            WhatsUpNovaComposer(state, listOf(row), concealed = false, explicitlyRevealed = row.id,
                prepare = { ids ->
                    withContext(Dispatchers.IO) {
                        currentGuardianNovaExcerpt(row, preview).filterKeys { it in ids }
                    }
                }, send = { request, consent ->
                    withContext(Dispatchers.IO) {
                        val providers = AssistantProviderSelection(applicationContext)
                        val provider = request.provider
                            ?: return@withContext IntelligenceExchange(consent.question, "Select an AI provider first.")
                        if (request.choice != consent.providerChoice) {
                            return@withContext IntelligenceExchange(consent.question, "Review the question for the selected AI provider.")
                        }
                        val configuration = NovaBrainConnectionStore(applicationContext, provider)
                        val previewConnection = OwnerPreviewStore(applicationContext)
                        request.execute(read = {
                            configuration.read().takeUnless {
                                provider == AssistantProvider.NOVA_BRAIN && previewConnection.isEnabled()
                            }
                        }, allowed = {
                            (!consent.analysis || currentGuardianNovaExcerpt(row, preview) == consent.excerpts) &&
                                canAnalyseGuardianMessage(row, preview) && providers.choice() == request.choice
                            }, approvedText = consent.payload)
                    }
                }, canUse = { canAnalyseGuardianMessage(row, preview) }, embeddedInParentScroll = true)
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun MessageActions(row: GuardianInboxRow) {
        val preview = conversationPreview?.takeIf { it.first == row.id }?.second ?: return
        var explanation by remember(row.id, preview) { mutableStateOf<List<String>?>(null) }
        TextButton(enabled = !busy, onClick = {
            if (explanation != null) explanation = null
            else loadArchive({ store, days, now -> store.impactAdvice(row.id, days, now) }) { advice ->
                if (conversationPreview == (row.id to preview) &&
                    rows.any { it.id == row.id && it.section != GuardianInboxSection.COOLING }) {
                    explanation = listOf(row.wordingExplanation()) + advice
                }
            }
        }) { Text(if (explanation == null) "Why this assessment?" else "Hide explanation") }
        explanation?.let { lines ->
            GuardianCard("Wording and personal impact", badge = "On device") {
                lines.forEach { Text(it) }
                Text("A local estimate cannot tell you how you feel. Protection rules still apply.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GuardianMessageCopyActions(row, preview, appLabel(row.conversation), !busy && canReview(), showSenders) {
            canReview() && !busy && conversationPreview == (row.id to preview) &&
                rows.any { it.id == row.id && it.section != GuardianInboxSection.COOLING }
        }
        GuardianNovaMessage(row, preview)
        if (row.companionReminderEligible()) key(row.id, preview) {
            CompanionReminderReview(
                canReview = { canReviewCompanionGuardian(row, preview) },
                prepare = { currentCompanionSuggestion(row, preview, null) { canReviewCompanionGuardian(row, preview) } },
                openApproved = { excerpt -> openCompanionSuggestion(row, preview, excerpt, null) { canReviewCompanionGuardian(row, preview) } },
            )
        }
        val cloudKey = row.conversation
        val cloudAllowed = cloudKey != null && cloudKey in cloudConversations
        if (cloudKey != null && cloudAllowed) {
            GuardianCloudTeacher(preview) {
                canReview() && !busy && cloudKey in cloudConversations &&
                    conversationPreview == (row.id to preview) &&
                    rows.any { it.id == row.id && it.section != GuardianInboxSection.COOLING }
            }
        }
        if (teachOpen) GuardianAlertDialog(onDismissRequest = { teachOpen = false },
            title = { Text("Teach Guardian locally") }, text = { Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                Text("This exact captured message will be saved as encrypted training evidence. Choose your assessment. Nothing is sent to the VPS or Cloud Teacher; Guardian rules and validation are unchanged.")
                Text(preview)
                GuardianAssessment.entries.forEach { label -> TextButton(enabled = !busy, onClick = {
                    teachOpen = false
                    loadArchive({ store, days, now -> store.saveInboxForTraining(row.id, label, days, now) }) { saved ->
                        feedbackNotice = if (saved) "Saved encrypted original and owner label for the shared local Nova Brain." else "This message is held or unavailable."
                        GuardianCapture.refresh(applicationContext)
                        refresh()
                    }
                }) { Text(when (label) { GuardianAssessment.LOW_RISK -> "Low risk"; GuardianAssessment.UPSETTING -> "Potentially upsetting"; GuardianAssessment.UNCERTAIN -> "Uncertain" }) } }
            } }, confirmButton = { TextButton(onClick = { teachOpen = false }) { Text("Cancel") } })
        GuardianCard("Message actions") {
            Text("Saved locally · notification excerpt")
            row.captureAccount?.let(::guardianCaptureSourceLabel)?.let { Text(it) }
            if (row.partialCapture == true) Text("Partial notification capture")
            Text("Local assessment · ${row.assessment?.label ?: "Pending"}")
            row.assessmentReason?.let { Text(it.label) }
            if (row.learningRevisions > 0) {
                Text("Owner label · ${row.ownerLabel?.label ?: "Cleared"} · ${row.learningRevisions} recent changes")
            }
            row.cloudState?.let { Text(if (it == GuardianCloudState.QUEUED) GuardianCloudState.LOCAL_ONLY.label else it.label) }
            advisory?.let { result ->
                Text("Cloud Teacher advisory · ${result.lesson.assessment}")
                Text(result.lesson.summary)
                Text("${result.model} · Uncertainty ${result.lesson.uncertainty.lowercase()} · ${DateFormat.getDateTimeInstance().format(Date(result.at))}")
                Text("Training label · ${row.ownerLabel?.label ?: "Awaiting owner feedback"}")
            }
            feedbackNotice?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (cloudKey != null) TextButton(enabled = !busy, onClick = {
                explanation = null
                loadArchive({ store, _, _ -> store.personalImpactReview(row.id, cloudKey, row.arrivedAt) }) {
                    impactSettings = it.first
                    if (it.first.collect || it.second != null) {
                        impactFeedback = it.second
                        pastImpact = it.third
                        impactMessage = row.id
                    } else {
                        validationOpen = true
                    }
                }
            }) { Text("Personal impact feedback") }
            if (cloudKey != null) LauncherToggle("Allow Cloud Teacher for this conversation until lock", cloudAllowed) { enabled ->
                if (canReview() && !busy && conversationPreview == (row.id to preview)) {
                    cloudConversations = if (enabled) cloudConversations + cloudKey
                    else cloudConversations - cloudKey
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy, onClick = {
                    conversationPreview = null
                    loadArchive({ store, days, now -> store.assessInboxMessage(row.id, days, now) }) {
                        GuardianCapture.refresh(applicationContext)
                        refresh()
                    }
                }) { Text("Analyse on this device") }
                TextButton(enabled = !busy, onClick = { teachOpen = true }) { Text("Teach Guardian") }
                TextButton(enabled = !busy, onClick = {
                    loadArchive({ store, days, now -> store.saveInboxForTraining(row.id, null, days, now) }) { saved ->
                        feedbackNotice = if (saved) "Encrypted original saved for training. No upload." else "This message is held or unavailable."
                        refresh()
                    }
                }) { Text("Save original for training") }
                TextButton(enabled = !busy, onClick = {
                    conversationPreview = null
                    loadArchive({ store, days, now ->
                        store.forgetInboxTeaching(row.id, days, now)
                    }) { removed ->
                        if (removed) {
                            GuardianCapture.refresh(applicationContext)
                            refresh()
                        } else failure = "No saved example matched this message."
                    }
                }) { Text("Forget saved training example") }
                TextButton(enabled = !busy, onClick = { review(row, GuardianInboxAction.READY) }) { Text("Mark ready") }
                TextButton(enabled = !busy, onClick = { review(row, GuardianInboxAction.HOLD) }) { Text("Hold for four hours") }
                if (row.section == GuardianInboxSection.HISTORY) {
                    TextButton(enabled = !busy, onClick = { review(row, GuardianInboxAction.RESTORE) }) { Text("Restore to Inbox") }
                } else {
                    TextButton(enabled = !busy, onClick = { review(row, GuardianInboxAction.ARCHIVE) }) { Text("Move to history") }
                }
                TextButton(enabled = !busy, onClick = { confirmDelete = true }) { Text("Delete message") }
            }
            if (confirmDelete) {
                Text("Permanently delete this ordinary capture and local recovery copies? Saved training originals move to History. Permanent deletion cannot recall excerpts already processed by your VPS or OpenAI.")
                TextButton(enabled = !busy, onClick = { review(row, GuardianInboxAction.DELETE) }) { Text("Delete copy") }
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        }
    }

    @Composable
    private fun RetentionManagement89() {
        val health by GuardianCapture.state.collectAsState()
        LaunchedEffect(Unit) { GuardianCapture.refresh(applicationContext) }
        LaunchedEffect(health.retentionDays) { refresh() }
        GuardianRetentionScreen89(rows, health.retentionDays, busy || health.busy, recoveryReport,
            retentionNotice ?: failure, showSenders,
            title = if (teachMode) "Teach Guardian" else if (evidenceMode) "Guardian Evidence" else "Messages, retention & recovery",
            storageBytes = evidenceBytes,
            onRetention = { GuardianCapture.setRetention(applicationContext, it); refresh() },
            onOpen = { row -> retentionOpen = false; detail = row; conversation = null },
            onDelete = { ids, training ->
                loadArchive({ store, _, now -> store.deleteInboxMessages(ids, training, now) }) {
                    retentionNotice = "${it.deleted} deleted · ${it.trainingPreserved} training originals kept in History · ${it.held} held messages skipped."
                    recoveryReport = null
                    GuardianCapture.refresh(applicationContext)
                    refresh()
                }
            },
            onArchive = { ids -> loadArchive({ store, days, now ->
                ids.count { store.reviewInboxMessage(it, GuardianInboxAction.ARCHIVE, days, now) }
            }) { retentionNotice = "$it moved to History. No permanent deletion."; refresh() } },
            onInspect = { loadArchive({ store, _, _ -> store.inspectRecovery() }) { recoveryReport = it } },
            onRestore = { loadArchive({ store, _, _ -> store.restoreRecovery() }) {
                retentionNotice = "$it authenticated captures restored to History."
                recoveryReport = null
                refresh()
            } })
    }

    private fun reviewConversationMessage(thread: GuardianConversationKey?, row: GuardianInboxRow) {
        val openedDetail = detail
        confirmDelete = false
        teachOpen = false
        feedbackNotice = null
        conversationPreview = null
        advisory = null
        loadArchive({ store, days, now ->
            store.prepareInboxReview(row.id, days, now) to store.cloudAdvisory(row.id, now)
        }) { (reviewed, cloud) ->
            if (reviewed != null) GuardianSafeNotifications.reviewed(this, row.id)
            if (conversation != thread || (thread == null && detail != openedDetail)) return@loadArchive
            advisory = cloud
            if (reviewed == null) {
                GuardianCapture.refresh(applicationContext)
                refresh()
            } else {
                rows = rows.map { if (it.id == row.id) reviewed.first else it }
                conversationPreview = row.id to reviewed.second
            }
        }
    }

    private fun labelConversationMessage(thread: GuardianConversationKey?, row: GuardianInboxRow, label: GuardianAssessment?) {
        if (conversationPreview?.first != row.id) return
        val openedDetail = detail
        loadArchive({ store, days, now -> store.labelConversationMessage(row.id, label, days, now) }) { saved ->
            if (conversation != thread || (thread == null && detail != openedDetail)) return@loadArchive
            if (saved) {
                rows = rows.map { if (it.id == row.id) it.copy(ownerLabel = label) else it }
                GuardianCapture.refresh(applicationContext)
            } else {
                conversationPreview = null
                refresh()
            }
        }
    }

    private fun saveContact(key: GuardianConversationKey, contact: GuardianContact?, clearAlerts: Boolean = false) {
        if (busy || !canReview()) return
        GuardianCapture.invalidatePending()
        loadArchive({ store, _, _ ->
            store.saveContact(key, contact)
            if (clearAlerts) GuardianSafeNotifications.cancel(applicationContext)
            store.monitoredContacts()
        }) { contacts = it }
    }

    @Composable
    private fun ColumnScope.MonitoredContacts() {
        val discovered by GuardianCapture.contactCandidates.collectAsState()
        val existing = if (showSenders) rows.mapNotNull { row ->
            val key = row.conversation ?: return@mapNotNull null
            val name = row.senderName ?: return@mapNotNull null
            if (key.conversation.startsWith("notification:")) null else GuardianContact(key, name)
        } else emptyList()
        val available = (discovered + existing).distinctBy { it.key }.filterNot { entry -> contacts.any { it.key == entry.key } }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 18.dp)) {
            item {
                GuardianCard("Monitored Contacts") {
                    Text("Choose individual WhatsApp, Facebook Messenger or Phone Messages conversations to capture. Keep this screen open and ask the contact to send a message. Detection runs for 90 seconds and shows supported conversations without retaining message text.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { GuardianCapture.startContactDiscovery() }) { Text("Detect incoming contacts for 90 seconds") }
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            items(available, key = { it.key.toString() }) { candidate ->
                GuardianCard(if (showSenders) candidate.name else "Detected conversation") {
                    Text(appLabel(candidate.key), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(enabled = !busy, onClick = { saveContact(candidate.key, candidate) }) { Text("Monitor this conversation") }
                }
            }
            items(contacts, key = { it.key.toString() }) { entry ->
                GuardianCard(if (showSenders) entry.name else "Monitored conversation") {
                    Text(appLabel(entry.key), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LauncherToggle("Monitoring enabled", entry.enabled) {
                        saveContact(entry.key, entry.copy(enabled = it))
                    }
                    LauncherToggle("Retain captured messages", entry.retain) {
                        saveContact(entry.key, entry.copy(retain = it))
                    }
                    if (entry.key.app == GUARDIAN_WHATSAPP && entry.key.profile == getSystemService(android.os.UserManager::class.java)
                            ?.getSerialNumberForUser(android.os.Process.myUserHandle())) {
                        LauncherToggle("Dismiss supported alerts after encrypted capture", entry.quietCollection) {
                            saveContact(entry.key, entry.copy(quietCollection = it))
                        }
                    }
                    LauncherToggle("Hold uncertain messages for four hours", entry.holdUncertain) {
                        saveContact(entry.key, entry.copy(holdUncertain = it))
                    }
                    Text("Sensitivity · ${entry.sensitivity.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(enabled = !busy, onClick = {
                        val levels = GuardianSensitivity.entries
                        saveContact(entry.key, entry.copy(sensitivity = levels[(entry.sensitivity.ordinal + 1) % levels.size]))
                    }) { Text("Change sensitivity") }
                    GuardianAlertContactOptions(entry, busy) { changed ->
                        saveContact(entry.key, changed, clearAlerts = true)
                    }
                    TextButton(enabled = !busy, onClick = { saveContact(entry.key, null) }) { Text("Remove monitoring") }
                }
            }
        }
    }

    companion object {
        private const val WHATS_UP = "guardian-whats-up"
        private const val WHATS_UP_LINKED_MESSAGE = "guardian-whats-up-linked-message"
        internal fun whatsUpIntent(context: android.content.Context, messageId: String? = null) =
            Intent(context, GuardianInboxActivity::class.java).putExtra(WHATS_UP, true).apply {
                if (messageId != null) putExtra(WHATS_UP_LINKED_MESSAGE, messageId)
            }

        private const val COMPANION_NOTIFICATION_REVIEW = "guardian-companion-notification-review"
        private const val COMPANION_REVIEW_TOKEN = "guardian-companion-review-token"
        /** Generic entry or opaque process-local handoff. No capture ID travels in the Intent;
         * the selected source must still be eligible after authentication. */
        internal fun companionNotificationReviewIntent(context: android.content.Context, token: String? = null) =
            Intent(context, GuardianInboxActivity::class.java).putExtra(COMPANION_NOTIFICATION_REVIEW, true).apply {
                if (token != null) putExtra(COMPANION_REVIEW_TOKEN, token)
            }

        private const val SAFE_CENTRE = "guardian-safe-centre"
        internal fun safeNotificationsIntent(context: android.content.Context) =
            Intent(context, GuardianInboxActivity::class.java).putExtra(SAFE_CENTRE, true)

        private const val SECTION = "guardian-inbox-section"
        private const val OPEN_IMPACT = "guardian-open-personal-impact"
        private const val OPEN_SETTINGS = "guardian-open-settings"

        internal fun openEvidence(context: android.content.Context) {
            context.startActivity(Intent(context, GuardianInboxActivity::class.java).putExtra(OPEN_SETTINGS, "evidence"))
        }

        internal fun openSettings(activity: Activity, destination: String) {
            activity.startActivity(Intent(activity, GuardianInboxActivity::class.java).putExtra(OPEN_SETTINGS, destination))
        }
        private const val LINKED_MESSAGE = "guardian-linked-message"

        internal fun notificationInboxIntent(context: android.content.Context, messageId: String) =
            Intent(context, GuardianInboxActivity::class.java).putExtra(LINKED_MESSAGE, messageId)

        internal fun openPersonalImpact(activity: Activity) {
            activity.startActivity(Intent(activity, GuardianInboxActivity::class.java).putExtra(OPEN_IMPACT, true))
        }

        internal fun openEvidenceSource(context: android.content.Context, messageId: String) {
            context.startActivity(notificationInboxIntent(context, messageId))
        }

        internal fun open(activity: Activity, section: GuardianInboxSection) {
            activity.startActivity(Intent(activity, GuardianInboxActivity::class.java).putExtra(SECTION, section.name))
        }
    }
}


/** The held-card copy accepts only protection metadata. */
@Composable
internal fun GuardianCooldownCopy(availableAfter: Long?, potentiallyUpsetting: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("Message protected", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(if (potentiallyUpsetting) "Potentially upsetting content is cooling down."
            else "Message preview is cooling down.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (availableAfter != null) {
            val deadline = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(availableAfter))
            Text("Preview available after $deadline", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuardianConversationCard(
    row: GuardianInboxRow, preview: String?, busy: Boolean,
    onReview: () -> Unit, onLabel: (GuardianAssessment?) -> Unit, onSkip: () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = guardianCardColors()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            val timestamp = DateFormat.getDateTimeInstance().format(Date(row.arrivedAt))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Incoming message", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                Text(timestamp, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            }
            if (row.section == GuardianInboxSection.COOLING) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.Lock, null, tint = guardianCaution, modifier = Modifier.size(20.dp))
                    GuardianCooldownCopy(row.availableAfter, row.assessment == GuardianAssessment.UPSETTING)
                }
                return@Column
            }
            Text(row.originalAssessment?.let { "Original Guardian assessment · ${it.label}" }
                ?: "Assessment pending", color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.assessment?.takeIf { it != row.originalAssessment }?.let {
                Text("Guardian reassessment · ${it.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (row.reviewed) "Reviewed" else "Review pending", color = MaterialTheme.colorScheme.onSurfaceVariant)
            row.ownerLabel?.let {
                val label = if (it == GuardianAssessment.LOW_RISK) "Not upsetting" else "Upsetting"
                Text("Your training label · $label · Saved for future local assessment", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (preview == null) {
                val patterns = row.patterns
                when {
                    patterns == null -> Text("Pre-read pattern assessment is unavailable for this capture.")
                    patterns.isEmpty() -> Text("No supported pattern cues detected. Context may change the interpretation.")
                    else -> {
                        Text("Possible patterns · " + patterns.joinToString { it.label }, color = guardianCaution)
                        Text("Local wording cues suggest these patterns. Context may change the interpretation.")
                    }
                }
                Text("Preview hidden until you review it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onReview, enabled = !busy) { Text("Review message") }
            } else {
                Text(preview, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                val patterns = remember(preview) { recogniseNovaBrainPatterns(preview) }
                if (patterns.isNotEmpty()) {
                    Text("Possible patterns · " + patterns.joinToString { it.label }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                var proposedLabel by remember(row.id, preview, row.ownerLabel) {
                    mutableStateOf<GuardianAssessment?>(null)
                }
                val view = androidx.compose.ui.platform.LocalView.current
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = (proposedLabel ?: row.ownerLabel) == GuardianAssessment.LOW_RISK, enabled = !busy,
                        onClick = {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            proposedLabel = GuardianAssessment.LOW_RISK
                        }, label = { Text("Not Upsetting") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = androidx.compose.ui.graphics.Color(0xFF136345),
                            selectedLabelColor = androidx.compose.ui.graphics.Color.White,
                        ))
                    FilterChip(selected = (proposedLabel ?: row.ownerLabel) == GuardianAssessment.UPSETTING, enabled = !busy,
                        onClick = {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            proposedLabel = GuardianAssessment.UPSETTING
                        }, label = { Text("Upsetting") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = androidx.compose.ui.graphics.Color(0xFF962C42),
                            selectedLabelColor = androidx.compose.ui.graphics.Color.White,
                        ))
                }
                if (row.ownerLabel != null) {
                    TextButton(onClick = onSkip, enabled = !busy) { Text("Conceal") }
                }
                proposedLabel?.let { label ->
                    Text("Save this label as an encrypted local learning example.")
                    Button(onClick = { onLabel(label); proposedLabel = null }, enabled = !busy) {
                        Text("Save learning example")
                    }
                    TextButton(onClick = { proposedLabel = null }, enabled = !busy) { Text("Cancel label") }
                }
                TextButton(onClick = { if (row.ownerLabel != null) onLabel(null) else onSkip() }, enabled = !busy) {
                    Text(if (row.ownerLabel == null) "Conceal" else "Remove learning example")
                }
            }
        }
    }
}
