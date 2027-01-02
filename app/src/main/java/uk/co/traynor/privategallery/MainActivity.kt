package uk.co.traynor.privategallery

import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.LocalWorkspaceNavigation
import uk.co.traynor.privategallery.home2.PrivateWorkspaceAppearance
import uk.co.traynor.privategallery.home2.PrivateWorkspaceLayout
import uk.co.traynor.privategallery.home2.PrivateWorkspaceTheme
import uk.co.traynor.privategallery.home2.WorkspaceNavigation
import uk.co.traynor.privategallery.home2.WorkspaceTab
import uk.co.traynor.privategallery.home2.WorkspacePremiumAction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope

import uk.co.traynor.privategallery.intelligence.IntelligenceDestination
import uk.co.traynor.privategallery.intelligence.IntelligenceConversation
import uk.co.traynor.privategallery.intelligence.IntelligenceScreen
import uk.co.traynor.privategallery.intelligence.IntelligenceTab
import uk.co.traynor.privategallery.intelligence.IntelligenceWorkspace
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.launcher.GuardianHomeOptions
import uk.co.traynor.privategallery.launcher.GuardianInboxActivity
import uk.co.traynor.privategallery.launcher.coreApp
import uk.co.traynor.privategallery.launcher.openIntelligenceEvidence
import uk.co.traynor.privategallery.launcher.openIntelligenceGuardian

import androidx.compose.ui.platform.testTag

import uk.co.traynor.privategallery.ui.playerActivity
import uk.co.traynor.privategallery.ui.captureDeviceUnlocked
import android.os.Bundle
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.view.WindowManager
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import uk.co.traynor.privategallery.ui.MediaHeader
import uk.co.traynor.privategallery.ui.GalleryMenuSheet
import uk.co.traynor.privategallery.ui.SheetAction
import uk.co.traynor.privategallery.ui.SheetSection
import uk.co.traynor.privategallery.ui.GalleryChoiceRow
import uk.co.traynor.privategallery.ui.GalleryLoadingState
import uk.co.traynor.privategallery.ui.BrowserConnectionPresentation
import androidx.compose.foundation.selection.selectableGroup
import uk.co.traynor.privategallery.ui.ThumbnailDensity
import uk.co.traynor.privategallery.ui.ThumbnailSizeChoices
import androidx.compose.material3.Button
import uk.co.traynor.privategallery.ui.GalleryAlertDialog as AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import uk.co.traynor.privategallery.ui.VaultBrowseControls
import uk.co.traynor.privategallery.ui.MediaSortChoices
import uk.co.traynor.privategallery.core.ui.MediaKindFilter
import uk.co.traynor.privategallery.core.ui.MediaSort
import uk.co.traynor.privategallery.core.ui.VaultBrowsePolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.material3.OutlinedButton
import java.io.File
import java.text.DateFormat
import java.util.Date
import uk.co.traynor.privategallery.core.vault.AndroidVaultRepository
import uk.co.traynor.privategallery.core.vault.ImportResult
import uk.co.traynor.privategallery.core.vault.VaultItem
import uk.co.traynor.privategallery.core.vault.VaultItemState
import uk.co.traynor.privategallery.core.vault.VaultCollection
import uk.co.traynor.privategallery.core.vault.ImageEditState
import uk.co.traynor.privategallery.core.vault.NormalizedCrop
import uk.co.traynor.privategallery.core.ui.VaultSummary
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.core.ui.ThemePreference
import uk.co.traynor.privategallery.core.update.GithubReleaseUpdateService
import uk.co.traynor.privategallery.core.update.UpdateCheck
import uk.co.traynor.privategallery.core.update.ReleaseMetadata
import uk.co.traynor.privategallery.core.update.UpdateInstallPolicy
import uk.co.traynor.privategallery.core.crypto.InvalidPinException
import uk.co.traynor.privategallery.core.security.AutoLockTimeout
import uk.co.traynor.privategallery.core.security.AutoLockPreference
import uk.co.traynor.privategallery.core.security.LockSession
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.security.BiometricVaultKeyStore
import uk.co.traynor.privategallery.core.security.RecoveryVaultKeyStore
import uk.co.traynor.privategallery.core.security.RecoverySetupState
import uk.co.traynor.privategallery.core.security.RecoveryKeySetupPolicy
import uk.co.traynor.privategallery.core.security.RecoverySetupInput
import uk.co.traynor.privategallery.core.security.RecoverySetupTransfer
import uk.co.traynor.privategallery.ui.RecoverySetupClipboard
import uk.co.traynor.privategallery.core.crypto.InvalidRecoveryKeyException
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.core.security.BiometricPromptPolicy
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme
import uk.co.traynor.privategallery.ui.BrowserDiagnosticsSettings
import uk.co.traynor.privategallery.ui.BrowserV2ProductionDestination
import uk.co.traynor.privategallery.ui.FullscreenMediaViewer
import uk.co.traynor.privategallery.ui.ViewerMediaEntry
import uk.co.traynor.privategallery.ui.GalleryCard
import uk.co.traynor.privategallery.ui.GalleryEmptyState
import uk.co.traynor.privategallery.ui.GalleryFeedback
import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactSection
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import uk.co.traynor.privategallery.ui.NovaSegments
import uk.co.traynor.privategallery.ui.NovaSegment
import uk.co.traynor.privategallery.ui.GalleryCardHeading
import uk.co.traynor.privategallery.ui.GalleryPageTitle
import uk.co.traynor.privategallery.ui.GallerySectionLabel
import uk.co.traynor.privategallery.ui.GalleryTokens
import uk.co.traynor.privategallery.ui.BrowserHome
import uk.co.traynor.privategallery.ui.BrowserCallbackBindings
import uk.co.traynor.privategallery.ui.VaultImageEdits
import uk.co.traynor.privategallery.core.ui.SettingsCategory
import uk.co.traynor.privategallery.core.ui.SettingsSections
import uk.co.traynor.privategallery.core.ui.SettingsLayoutPolicy
import uk.co.traynor.privategallery.core.ui.MediaViewerSource
import uk.co.traynor.privategallery.core.ui.AppNavigationDestination
import uk.co.traynor.privategallery.core.ui.AppNavigationPolicy
import uk.co.traynor.privategallery.core.ui.VaultPreviewPolicy
import uk.co.traynor.privategallery.core.ui.ProtectedMediaTilePolicy
import uk.co.traynor.privategallery.core.gallery.DeviceGalleryPolicy
import uk.co.traynor.privategallery.core.gallery.DeviceGalleryRepository
import uk.co.traynor.privategallery.core.gallery.DeviceAlbum
import uk.co.traynor.privategallery.core.gallery.DeviceMediaItem
import uk.co.traynor.privategallery.core.gallery.DeviceMediaKind
import uk.co.traynor.privategallery.core.browser.BrowserNavigationPolicy
import uk.co.traynor.privategallery.core.browser.BrowserDiagnosticsPolicy
import uk.co.traynor.privategallery.core.browser.BrowserWebViewLifecycleEvent
import uk.co.traynor.privategallery.core.browser.BrowserWebViewLifecyclePolicy
import uk.co.traynor.privategallery.core.browser.BrowserBookmark
import uk.co.traynor.privategallery.core.browser.EncryptedBookmarkStore
import uk.co.traynor.privategallery.core.browser.BrowserSearchEngine
import uk.co.traynor.privategallery.core.vault.VaultImportCoordinator
import uk.co.traynor.privategallery.core.vpn.BrowserVpnController
import uk.co.traynor.privategallery.core.browser.v2.BrowserV2Session
import uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog
import uk.co.traynor.privategallery.core.sanctuary.SanctuarySession
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryWhatsApp
import uk.co.traynor.privategallery.core.browser.v2.BrowserV2FatalCrashCapture
import uk.co.traynor.privategallery.core.browser.v2.BrowserVpnGate
import uk.co.traynor.privategallery.core.browser.v2.NoopBrowserV2Listener
import uk.co.traynor.privategallery.core.vpn.VpnProfileRepository
import uk.co.traynor.privategallery.core.vpn.VpnProfileSummary
import uk.co.traynor.privategallery.core.vpn.OwnedVpnTunnelRegistry
import uk.co.traynor.privategallery.core.vpn.OfficialWireGuardBackend
import uk.co.traynor.privategallery.core.vpn.VpnConnectionState
import uk.co.traynor.privategallery.core.vpn.WireGuardVpnEngine

/** Supplies a transient decrypted buffer to Android's frame extractor without creating a file. */
private class ByteArrayMediaDataSource(private val bytes: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= bytes.size) return -1
        val count = minOf(size, bytes.size - position.toInt())
        bytes.copyInto(buffer, destinationOffset = offset, startIndex = position.toInt(), endIndex = position.toInt() + count)
        return count
    }

    override fun getSize(): Long = bytes.size.toLong()

    override fun close() = Unit
}

internal const val ACTION_OPEN_PRIVATE_WORKSPACE = "uk.co.traynor.privategallery.action.OPEN_PRIVATE_WORKSPACE"

internal const val ACTION_OPEN_PRIMARY_GALLERY = "uk.co.traynor.privategallery.action.OPEN_PRIMARY_GALLERY"
private const val ACTION_OPEN_INTELLIGENCE = "uk.co.traynor.privategallery.action.OPEN_INTELLIGENCE"
private const val ACTION_OPEN_NOVA_UPDATES = "uk.co.traynor.privategallery.action.OPEN_NOVA_UPDATES"
private const val STATE_LAUNCHER_ENTRY = "launcher.workspace.entry"
private const val STATE_CORE_APP_ENTRY = "launcher.workspace.coreApp"
private const val ACTION_CORE_APP_PREFIX = "uk.co.traynor.privategallery.action.CORE_APP."
internal const val ACTION_OPEN_TASK_REMINDER_DRAFT = "uk.co.traynor.privategallery.action.OPEN_TASK_REMINDER_DRAFT"

private fun coreAppForAction(action: String?): NovaCoreApp? =
    if (action == ACTION_OPEN_TASK_REMINDER_DRAFT) NovaCoreApp.TASKS
    else NovaCoreApp.entries.firstOrNull { action == ACTION_CORE_APP_PREFIX + it.name }

internal fun privateCoreAppEntryIntent(context: android.content.Context, app: NovaCoreApp): Intent =
    privateWorkspaceEntryIntent(context).setAction(ACTION_CORE_APP_PREFIX + app.name)
/** Only a route marker. No title, message content, date, time, or authority crosses the entry. */
internal fun privateTaskReminderDraftIntent(context: android.content.Context): Intent =
    privateWorkspaceEntryIntent(context).setAction(ACTION_OPEN_TASK_REMINDER_DRAFT)
internal fun privateIntelligenceEntryIntent(
    context: android.content.Context,
    tab: IntelligenceTab = IntelligenceTab.BRIEFING,
): Intent = privateWorkspaceEntryIntent(context).setAction(
    if (tab == IntelligenceTab.BRIEFING) ACTION_OPEN_INTELLIGENCE else "$ACTION_OPEN_INTELLIGENCE.${tab.name}",
)

internal fun intelligenceTabForLauncherAction(action: String?): IntelligenceTab? = when (action) {
    ACTION_OPEN_INTELLIGENCE -> IntelligenceTab.BRIEFING
    "$ACTION_OPEN_INTELLIGENCE.ASK_NOVA" -> IntelligenceTab.ASK_NOVA
    "$ACTION_OPEN_INTELLIGENCE.INSIGHTS" -> IntelligenceTab.INSIGHTS
    else -> null
}
internal fun privateNovaUpdatesIntent(context: android.content.Context): Intent =
    privateWorkspaceEntryIntent(context).setAction(ACTION_OPEN_NOVA_UPDATES)

private const val STATE_STANDALONE_VAULT_CHROME = "launcher.workspace.standaloneVaultChrome"

internal fun privateWorkspaceEntryIntent(context: android.content.Context, primaryGallery: Boolean = false): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(if (primaryGallery) ACTION_OPEN_PRIMARY_GALLERY else ACTION_OPEN_PRIVATE_WORKSPACE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

// Only the UI thread mutates this set. Weak ownership does not retain a destroyed workspace.
private val workspaceActivities = java.util.Collections.newSetFromMap(
    java.util.WeakHashMap<MainActivity, Boolean>()
)

class MainActivity : FragmentActivity() {
    private class ExternalTicket(val original:String,val hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?, val recoveryId:String=java.util.UUID.randomUUID().toString()) {
        var file by mutableStateOf<java.io.File?>(null)
        var result by mutableStateOf<android.net.Uri?>(null)
        var exportDestination by mutableStateOf<android.net.Uri?>(null)
        var saved by mutableStateOf(false)
        var importedId=""
        var savedResult by mutableStateOf<android.net.Uri?>(null)
        var working by mutableStateOf(false)
        var status by mutableStateOf("")
        var epoch by mutableStateOf(0)
        var resumePending by mutableStateOf(false)
        var returnReceived by mutableStateOf(false)
        var returnAuthority:(()->Boolean)?=null
        // Explicit user entry/return only; navigating into a gallery cannot surface an old receipt.
        var presentationRequested by mutableStateOf(false)
        var fallback by mutableStateOf(false)
        var editors by mutableStateOf<List<uk.co.traynor.privategallery.core.media.ExternalEditorIntents.EditorTarget>>(emptyList())
    }
    private fun externalRecoveryStore(hidden:Boolean)=uk.co.traynor.privategallery.core.media.ExternalEditRecoveryStore(noBackupFilesDir,if(hidden)"hidden" else "primary")
    private fun <T> externalRecoveryKey(hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?, block:(ByteArray)->T):T {
        return if(hidden!=null){check(retained.hidden.selected&&retained.hidden.session===hidden);hidden.beginOperation().use {op ->check(hidden.isCurrent(op));block(op.key()).also {check(hidden.isCurrent(op))}}}
        else {check(session.isUnlocked&&!retained.hidden.selected);val key=checkNotNull(sessionKey).copyOf();try {block(key)}finally{key.fill(0)}}
    }
    private fun persistExternalReceipt(ticket:ExternalTicket,export:android.net.Uri?=ticket.exportDestination) {
        externalRecoveryKey(ticket.hidden) {key ->externalRecoveryStore(ticket.hidden!=null).write(ticket.recoveryId,ticket.original,export?.toString() ?: "",(ticket.savedResult ?: ticket.result)?.toString() ?: "",ticket.saved,ticket.importedId,key)}
    }
    private fun externalEditingContext():Boolean {
        val hidden=retained.hidden.selected
        val destination=if(hidden)retained.hidden.destination else route
        return uk.co.traynor.privategallery.core.ui.EditingContextPolicy.allowed(destination.name,
            displayPrivateHome(),evidenceOwner!=null||vaultCamera!=null) &&
            (!hidden||retained.hidden.visible) && route in setOf(Route.GALLERY,Route.VAULT,Route.FAVOURITE)
    }
    private fun recoverExternalReceipt() = recoverExternalReceiptFor(null)

    /** A scoped gallery menu may recover a retained editing handoff, never an implicit prompt. */
    internal fun canOpenExternalEditRecovery(hiddenVault:Boolean):Boolean {
        if(hideContent||!activityResumed||!externalEditingContext()||retained.hidden.selected!=hiddenVault)return false
        return if(hiddenVault)retained.hidden.session.isUnlocked else session.isUnlocked&&sessionKey!=null
    }
    internal fun openExternalEditRecovery(hiddenVault:Boolean):Boolean {
        if(!canOpenExternalEditRecovery(hiddenVault))return false
        val old=externalTicket
        if(old!=null) {
            if((old.hidden!=null)!=hiddenVault)return false
            openExternalEdit(old.original,old.hidden)
        } else recoverExternalReceipt()
        return externalTicket?.let {externalCurrent(it)&&it.presentationRequested}==true
    }
    private fun recoverExternalReceiptFor(original:String?) {
        if(externalTicket!=null||hideContent||!activityResumed||!externalEditingContext())return
        val hidden=if(retained.hidden.selected)retained.hidden.session else null
        if(hidden!=null&&!hidden.isUnlocked || hidden==null&&(!session.isUnlocked||sessionKey==null))return
        val store=externalRecoveryStore(hidden!=null)
        val found=store.ids().asSequence().mapNotNull {id ->
            runCatching {externalRecoveryKey(hidden) {store.read(id,it)}}.getOrNull()?.takeIf {original==null||it.original==original}?.let {id to it}
        }.firstOrNull() ?: return
        val (id,r)=found
        val ticket=ExternalTicket(r.original,hidden,id)
        ticket.exportDestination=r.exportUri.takeIf {it.isNotEmpty()}?.let(android.net.Uri::parse)
            ticket.savedResult=r.resultUri.takeIf {it.isNotEmpty()}?.let(android.net.Uri::parse)
        ticket.saved=r.saved;ticket.importedId=r.importedId;ticket.epoch=previewConcealmentEpoch
        runCatching {
            val prefix="external-edit:v1|$id|"
            val completion=externalRecoveryKey(hidden) {key ->
                if(hidden!=null) {
                    val repo=uk.co.traynor.privategallery.core.hidden.HiddenRepository(applicationContext,hidden)
                    repo.items().singleOrNull {it.sourceUri?.startsWith(prefix)==true}?.also {repo.verify(it.id)}?.let {copy ->copy to repo.recentlyDeleted().any {it.id==r.original}}
                } else {
                    val repo=AndroidVaultRepository(applicationContext,key)
                    repo.items().singleOrNull {it.sourceUri?.startsWith(prefix)==true}?.also {repo.verifyTransferDestination(it){!session.isUnlocked}}?.let {copy ->copy to repo.recentlyDeleted().any {it.id==r.original}}
                }
            }
            if(completion!=null){ticket.saved=true;ticket.importedId=completion.first.id}
            ticket.status=if(completion!=null)"Recovered verified encrypted edit. Original ${if(completion.second)"is in Recently Deleted" else "is retained"}. No additional import or replacement was performed. Public copies still need cleanup."
                else "Recovered editing receipt. Select the edited photo again to import. Public copies may remain, including editor caches and cloud copies."
        }.onFailure {ticket.status="Recovery receipt retained. Encrypted import verification is unavailable; inspect this vault before retrying. Known public copies still need cleanup."}
        ticket.presentationRequested=true;externalTicket=ticket
    }
    private var externalEditorOwner:ExternalTicket?=null
    private var externalPickerOwner:ExternalTicket?=null
    private var externalExportOwner:ExternalTicket?=null
    private var externalDeleteOwner:ExternalTicket?=null
    private var externalTicket by mutableStateOf<ExternalTicket?>(null)
    private val externalEditorLauncher=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {result ->
        val owner=externalEditorOwner;externalEditorOwner=null
        externalTicket?.takeIf {it===owner}?.let {ticket ->
            externalReturnReceived(ticket)
            val returned=if(result.resultCode==android.app.Activity.RESULT_OK)result.data?.data?.takeIf {it.scheme=="content"} else null
            returned?.let {ticket.result=it;if(externalCurrent(ticket))runCatching {persistExternalReceipt(ticket)}}
            if(returned==null && ticket.exportDestination==null)ticket.fallback=true
            ticket.status=when {
                returned!=null -> "An editor result was selected. Preview it before saving to this vault."
                ticket.exportDestination!=null -> "No edited result was returned. If you saved in Gallery, choose Import edited result."
                else -> "No edited result was returned. Import a photo you saved, or export a public copy to Gallery and edit it there."
            }
        }
    }
    private val externalResultPicker=registerForActivityResult(ActivityResultContracts.PickVisualMedia()) {uri ->val owner=externalPickerOwner;externalPickerOwner=null;externalTicket?.takeIf {it===owner}?.let {externalReturnReceived(it);if(uri?.scheme=="content"){it.result=uri;if(externalCurrent(it))runCatching {persistExternalReceipt(it)}}}}
    private val externalExportPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) {uri ->val owner=externalExportOwner;externalExportOwner=null;externalTicket?.takeIf {it===owner}?.let {externalReturnReceived(it);if(uri?.scheme=="content")it.exportDestination=uri}}
    private val externalDeleteLauncher=registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val owner=externalDeleteOwner;externalDeleteOwner=null
        externalTicket?.takeIf {it===owner}?.let {ticket ->
            if(activityResumed&&!hideContent&&ticket.returnAuthority?.invoke()==true&&externalEditingContext()){
                ticket.status=if(knownExternalUris(ticket).all {externalCopyAbsent(it)})"Known public copies are no longer accessible. Samsung caches/cloud copies are not covered." else "Public cleanup was not confirmed. Check Samsung Gallery and delete remaining copies manually."
            }else ticket.status="Android returned from public cleanup. Check the selected public copies manually."
            externalReturnReceived(ticket)
        }
    }
    private fun externalCopyAbsent(uri:android.net.Uri):Boolean=runCatching {contentResolver.query(uri,arrayOf(android.provider.MediaStore.MediaColumns._ID),null,null,null)?.use {!it.moveToFirst()} ?: false}.getOrDefault(false)
    private fun knownExternalUris(ticket:ExternalTicket)=listOfNotNull(ticket.savedResult,ticket.result,ticket.exportDestination).distinct().filter {it.authority!=packageName+".fileprovider"}
    private fun externalCurrent(ticket:ExternalTicket):Boolean {
        if(externalTicket!==ticket || hideContent || !activityResumed || !externalEditingContext() || ticket.epoch!=previewConcealmentEpoch)return false
        return if(ticket.hidden!=null)retained.hidden.selected && retained.hidden.session===ticket.hidden && ticket.hidden.isUnlocked
        else !retained.hidden.selected && session.isUnlocked && sessionKey!=null
    }
    private fun externalAuthority(ticket:ExternalTicket):()->Boolean {
        check(externalCurrent(ticket)) {"Unlock the originating vault"}
        val hidden=ticket.hidden
        val requestEpoch=previewConcealmentEpoch
        if(hidden==null){val owner=capturePrimaryEditorAuthority();return {previewConcealmentEpoch==requestEpoch&&externalCurrent(ticket)&&owner()}}
        val authority=hidden.authority()
        return {previewConcealmentEpoch==requestEpoch&&externalCurrent(ticket)&&runCatching {hidden.beginOperation(authority).use {hidden.isCurrent(it)}}.getOrDefault(false)}
    }
    internal fun openExternalEdit(id:String,hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?=null) {
        if(!externalEditingContext()||hideContent||!activityResumed)return
        val ownerCurrent=if(hidden!=null)retained.hidden.selected&&retained.hidden.session===hidden&&hidden.isUnlocked
            else !retained.hidden.selected&&session.isUnlocked&&sessionKey!=null
        if(!ownerCurrent)return
        val old=externalTicket
        if(old!=null && (old.original!=id||old.hidden!==hidden))clearExternalEdit()
        if(externalTicket==null)recoverExternalReceiptFor(id)
        val ticket=externalTicket ?: ExternalTicket(id,hidden)
        cancelExternalReturn(ticket);ticket.epoch=previewConcealmentEpoch;ticket.presentationRequested=true
        externalTicket=ticket
        if(!externalCurrent(ticket))externalTicket=null
    }
    private enum class ExternalReturnContract { EDITOR, PICKER, EXPORT, DELETE }
    private fun externalReturnOutstanding()=externalEditorOwner!=null||externalPickerOwner!=null||externalExportOwner!=null||externalDeleteOwner!=null
    /** A launch is not a return. Capture the actual authentication lifetime, not only vault kind.
     * A previous contract owns its slot until its callback; explicit reopening never frees it. */
    private fun beginExternalReturn(ticket:ExternalTicket) {
        check(externalCurrent(ticket)&&!externalReturnOutstanding())
        val hidden=ticket.hidden
        ticket.returnAuthority=if(hidden!=null){
            val authentication=hidden.authentication()
            val current:()->Boolean={retained.hidden.selected&&retained.hidden.session===hidden&&hidden.isAuthenticationCurrent(authentication)}
            current
        }else{
            val authentication=session.captureAuthenticationEpoch()
            val identity=checkNotNull(sessionKey)
            val current:()->Boolean={ !retained.hidden.selected&&sessionKey===identity&&session.isAuthenticationCurrent(authentication) }
            current
        }
        ticket.returnReceived=false;ticket.resumePending=true;ticket.presentationRequested=false
    }
    private fun launchExternalReturn(ticket:ExternalTicket,contract:ExternalReturnContract,launch:()->Unit,onFailure:()->Unit) {
        if(!externalCurrent(ticket))return
        if(externalReturnOutstanding()){ticket.status="An earlier external request is still outstanding. Return from it before starting another.";return}
        var assigned=false
        fun setOwner(owner:ExternalTicket?) {when(contract){
            ExternalReturnContract.EDITOR->externalEditorOwner=owner
            ExternalReturnContract.PICKER->externalPickerOwner=owner
            ExternalReturnContract.EXPORT->externalExportOwner=owner
            ExternalReturnContract.DELETE->externalDeleteOwner=owner
        }}
        runCatching {
            persistExternalReceipt(ticket);beginExternalReturn(ticket);setOwner(ticket);assigned=true;launch()
        }.onFailure {if(assigned)setOwner(null);failExternalReturn(ticket);onFailure()}
    }
    private fun cancelExternalReturn(ticket:ExternalTicket) {
        ticket.returnAuthority=null;ticket.returnReceived=false;ticket.resumePending=false
    }
    private fun failExternalReturn(ticket:ExternalTicket) {
        cancelExternalReturn(ticket);ticket.presentationRequested=externalCurrent(ticket)
    }
    private fun externalReturnReceived(ticket:ExternalTicket) {
        if(externalTicket===ticket&&ticket.resumePending)ticket.returnReceived=true
    }
    /** Only a matched ActivityResult in the same still-authenticated media context can renew UI.
     * Old IO keeps its immutable epoch; new authentication needs an explicit recovery action. */
    private fun resumeExternalPresentation(ticket:ExternalTicket):Boolean {
        if(externalTicket!==ticket||!ticket.resumePending||!activityResumed)return false
        if(hideContent||!externalEditingContext()||ticket.returnAuthority?.invoke()!=true){
            cancelExternalReturn(ticket);ticket.presentationRequested=false;return false
        }
        if(!ticket.returnReceived)return false
        cancelExternalReturn(ticket)
        ticket.epoch=previewConcealmentEpoch;ticket.presentationRequested=true;runCatching {persistExternalReceipt(ticket)};return true
    }
    private fun clearExternalEdit() {
        val ticket=externalTicket ?: return
        externalTicket=null;cancelExternalReturn(ticket)
        ticket.file?.let {file ->runCatching {val uri=androidx.core.content.FileProvider.getUriForFile(this,"$packageName.fileprovider",file);revokeUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);file.delete()}}
        ticket.file=null
    }
    private fun prepareExternalEdit(ticket:ExternalTicket,afterPrepared:(()->Unit)?=null) {
        if(ticket.working||!externalCurrent(ticket))return
        val allowed=externalAuthority(ticket);val primary=if(ticket.hidden==null)sessionKey?.copyOf() else null
        ticket.working=true
        lifecycleScope.launch(Dispatchers.IO) {
            var made:java.io.File?=null
            try {
            val result=try {runCatching {
                check(allowed())
                val source=if(ticket.hidden!=null){val r=uk.co.traynor.privategallery.core.hidden.HiddenRepository(applicationContext,ticket.hidden);val item=r.items().single {it.id==ticket.original};uk.co.traynor.privategallery.core.vault.VaultEgressPolicy.requireAllowed(item,uk.co.traynor.privategallery.core.vault.VaultEgress.SHARE);r.readForEditing(item.id){!allowed()}}
                    else {val r=AndroidVaultRepository(applicationContext,checkNotNull(primary));val item=r.items().single {it.id==ticket.original};uk.co.traynor.privategallery.core.vault.VaultEgressPolicy.requireAllowed(item,uk.co.traynor.privategallery.core.vault.VaultEgress.SHARE);r.readForEditing(item){!allowed()}}
                try {
                    val clean=uk.co.traynor.privategallery.core.editor.PhotoRenderer.sanitize(source)
                    try {check(allowed());made=uk.co.traynor.privategallery.core.media.ExternalEditLease.create(java.io.File(cacheDir,"external-edit"),clean,System.currentTimeMillis())}finally{clean.fill(0)}
                }finally{source.fill(0)}
                check(allowed())
                checkNotNull(made)
            }}finally{primary?.fill(0)}
            withContext(Dispatchers.Main) {
                ticket.working=false
                if(allowed()&&result.isSuccess){ticket.file=result.getOrThrow();made=null;ticket.status="Open Samsung Gallery or import your edited photo.";uk.co.traynor.privategallery.core.media.ShareCleanupJob.schedule(this@MainActivity);afterPrepared?.invoke()}
                else {ticket.status="Handoff unavailable or authentication expired. Original retained."}
            }
            } finally {made?.delete()}
        }.invokeOnCompletion {primary?.fill(0)}
    }
    private fun launchExternalEditor(ticket:ExternalTicket,chosen:android.content.ComponentName?=null) {
        if(!externalCurrent(ticket))return
        val file=ticket.file ?: return
        if(!uk.co.traynor.privategallery.core.media.ExternalEditLease.allowed(file,System.currentTimeMillis())){
            file.delete();ticket.file=null;prepareExternalEdit(ticket){launchExternalEditor(ticket)};return
        }
        val uri=androidx.core.content.FileProvider.getUriForFile(this,"$packageName.fileprovider",file)
        val editors=runCatching {uk.co.traynor.privategallery.core.media.ExternalEditorIntents.discoverEditors(this,uri)}.getOrDefault(emptyList())
        if(editors.isEmpty()){ticket.editors=emptyList();ticket.fallback=true;ticket.status="No compatible photo editor is available for this private copy. Export a copy to Gallery, edit it there, then import it here.";return}
        if(chosen==null && editors.size>1){ticket.editors=editors;ticket.status="Choose a compatible photo editor. Samsung Gallery is listed first when available.";return}
        val selected=editors.singleOrNull {it.component==chosen} ?: if(chosen==null)editors.single() else null
        if(selected==null){ticket.editors=editors;ticket.status="That editor is no longer available. Choose an available editor.";return}
        ticket.editors=emptyList()
        val target=uk.co.traynor.privategallery.core.media.ExternalEditorIntents.editorFor(uri,selected.component)
        launchExternalReturn(ticket,ExternalReturnContract.EDITOR,{externalEditorLauncher.launch(target)}) {
            ticket.fallback=true;ticket.status="The selected editor could not open this private copy. Export a copy to Gallery instead."
        }
    }
    private fun launchSamsungEditor(ticket:ExternalTicket) {
        if(!externalCurrent(ticket))return
        val file=ticket.file
        if(file==null || !uk.co.traynor.privategallery.core.media.ExternalEditLease.allowed(file,System.currentTimeMillis())) {
            file?.delete();ticket.file=null
            prepareExternalEdit(ticket){launchSamsungEditor(ticket)}
            return
        }
        val uri=androidx.core.content.FileProvider.getUriForFile(this,"$packageName.fileprovider",file)
        val target=uk.co.traynor.privategallery.core.media.ExternalEditorIntents.samsungTarget(
            uk.co.traynor.privategallery.core.media.ExternalEditorIntents.discoverEditors(this,uri))
        if(target==null) {
            ticket.fallback=true
            ticket.status="Samsung cannot edit this private copy directly. Export a temporary Gallery copy below, edit and save it, then import the edited result."
            return
        }
        launchExternalEditor(ticket,target.component)
    }
    private fun supportsSamsungEditing():Boolean {
        val probe=android.net.Uri.parse("content://$packageName.fileprovider/external-edit/capability.png")
        return runCatching {
            val intents=uk.co.traynor.privategallery.core.media.ExternalEditorIntents
            intents.samsungTarget(intents.discoverEditors(this,probe))!=null ||
                intents.samsungGallery(probe).resolveActivity(packageManager)!=null
        }.getOrDefault(false)
    }
    private fun supportsPhotoEditing():Boolean {
        val probe=android.net.Uri.parse("content://$packageName.fileprovider/external-edit/capability.png")
        return runCatching {uk.co.traynor.privategallery.core.media.ExternalEditorIntents.discoverEditors(this,probe).isNotEmpty()}.getOrDefault(false)
    }
    private fun openExternalGallery(ticket:ExternalTicket) {
        if(!externalCurrent(ticket))return
        val uri=ticket.exportDestination ?: return
        val target=uk.co.traynor.privategallery.core.media.ExternalEditorIntents.samsungGallery(uri)
        if(target.resolveActivity(packageManager)==null){ticket.status="Open Samsung Gallery, edit the exported copy, then import it here.";return}
        launchExternalReturn(ticket,ExternalReturnContract.EDITOR,{externalEditorLauncher.launch(target)}) {
            ticket.status="Open Samsung Gallery, edit the exported copy, then import it here."
        }
    }
    private fun exportExternalGallery(ticket:ExternalTicket) {
        if(ticket.working||!externalCurrent(ticket))return
        if(ticket.exportDestination!=null){openExternalGallery(ticket);return}
        val file=ticket.file
        if(file==null||!uk.co.traynor.privategallery.core.media.ExternalEditLease.allowed(file,System.currentTimeMillis())){
            file?.delete();ticket.file=null;prepareExternalEdit(ticket){exportExternalGallery(ticket)};return
        }
        val allowed=externalAuthority(ticket)
        val hiddenOperation=try {ticket.hidden?.beginOperation()}catch(_:Exception){ticket.status="Unlock this vault before exporting.";return}
        val publish:((()->Unit)->Unit)={commit ->
            if(hiddenOperation!=null)checkNotNull(ticket.hidden).commit(hiddenOperation){check(allowed());commit()}
            else synchronized(phoneTransferGate){check(allowed());commit()}
        }
        ticket.working=true
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {uk.co.traynor.privategallery.core.media.ExternalPhotoExport.toGallery(applicationContext,file,allowed,publish) {uri ->persistExternalReceipt(ticket,uri)}}}finally{hiddenOperation?.close()}
            withContext(Dispatchers.Main) {
                ticket.working=false
                result.onSuccess {ticket.exportDestination=it;ticket.status="Copy saved to phone Gallery. Edit and save it there, then import the edited photo here."}
                    .onFailure {ticket.status="Export stopped. Your encrypted original is retained."}
                if(allowed()&&result.isSuccess)openExternalGallery(ticket)
            }
        }.invokeOnCompletion {hiddenOperation?.close()}
    }
    private fun writeExternalExport(ticket:ExternalTicket) {
        if(ticket.working||!externalCurrent(ticket))return
        val file=ticket.file ?: return;val uri=ticket.exportDestination ?: return;val allowed=externalAuthority(ticket)
        ticket.working=true
        lifecycleScope.launch(Dispatchers.IO) {
            val result=runCatching {check(allowed()&&uk.co.traynor.privategallery.core.media.ExternalEditLease.allowed(file,System.currentTimeMillis()));file.inputStream().use {input ->checkNotNull(contentResolver.openOutputStream(uri,"wt")).use {output ->val buffer=ByteArray(64*1024);try {while(true){check(allowed());val n=input.read(buffer);if(n<0)break;output.write(buffer,0,n)}}finally{buffer.fill(0)}}}}
            withContext(Dispatchers.Main){ticket.working=false;ticket.status=if(result.isSuccess)"Export written. Edit and save it in Samsung Gallery, return to this vault and select the edited result. Public copy remains until you authorise cleanup." else "Export interrupted. Check the selected public location for a partial copy; original retained."}
        }
    }
    private fun previewExternalResult(ticket:ExternalTicket,done:(Result<Pair<ByteArray,Bitmap>>)->Unit) {
        if(!externalCurrent(ticket)){done(Result.failure(IllegalStateException("Unlock originating vault")));return}
        val allowed=externalAuthority(ticket);val uri=ticket.result ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            var output:ByteArray?=null;var image:Bitmap?=null
            try {
            val result=runCatching {
                val data=checkNotNull(contentResolver.openInputStream(uri)).use {input ->val stream=java.io.ByteArrayOutputStream();val buffer=ByteArray(64*1024);try {while(true){check(allowed());val n=input.read(buffer);if(n<0)break;check(stream.size().toLong()+n<=uk.co.traynor.privategallery.core.editor.PhotoRenderer.MAX_SOURCE_BYTES);stream.write(buffer,0,n)};stream.toByteArray()}finally{buffer.fill(0);stream.reset()}}
                try {output=uk.co.traynor.privategallery.core.editor.PhotoRenderer.sanitize(data)}finally{data.fill(0)}
                image=uk.co.traynor.privategallery.core.editor.PhotoRenderer.render(checkNotNull(output),uk.co.traynor.privategallery.core.editor.PhotoEdit(),true)
                check(allowed());checkNotNull(output) to checkNotNull(image)
            }
            withContext(Dispatchers.Main){if(allowed()&&result.isSuccess){done(result);output=null;image=null}else done(Result.failure(IllegalStateException("Result unavailable or session ended")))}
            } finally {output?.fill(0);image?.recycle()}
        }
    }
    private fun saveExternalResult(ticket:ExternalTicket,bytes:ByteArray,replace:Boolean,done:(Result<Unit>)->Unit) {
        if(ticket.working||ticket.saved||!externalCurrent(ticket)){bytes.fill(0);done(Result.failure(IllegalStateException("Unlock originating vault")));return}
        val resultUri=ticket.result
        val authority=externalAuthority(ticket)
        val allowed={authority()&&ticket.result==resultUri}
        val key=if(ticket.hidden==null)sessionKey?.copyOf() else null
        // Receipt exists before the atomic encrypted index publishes its recovery marker.
        try {persistExternalReceipt(ticket)}catch(_:Exception){key?.fill(0);bytes.fill(0);done(Result.failure(IllegalStateException("Recovery receipt unavailable")));return}
        ticket.working=true
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {
                check(allowed())
                val imported=if(ticket.hidden!=null) {
                    uk.co.traynor.privategallery.core.media.ExternalEditImport.hidden(applicationContext,ticket.hidden,ticket.original,bytes,replace,allowed,"external-edit:v1|${ticket.recoveryId}|$replace")
                } else {
                    uk.co.traynor.privategallery.core.media.ExternalEditImport.primary(applicationContext,checkNotNull(key),ticket.original,bytes,replace,allowed,{commit ->synchronized(phoneTransferGate){check(allowed());commit()}},"external-edit:v1|${ticket.recoveryId}|$replace")
                }
                check(allowed());ticket.importedId=imported.id
            }}finally{key?.fill(0);bytes.fill(0)}
            withContext(Dispatchers.Main){ticket.working=false;if(allowed()&&result.isSuccess){ticket.saved=true;ticket.savedResult=resultUri;val receiptUpdated=runCatching {persistExternalReceipt(ticket)}.isSuccess;cameraRevision++;ticket.file?.let {file ->runCatching {revokeUriPermission(androidx.core.content.FileProvider.getUriForFile(this@MainActivity,"$packageName.fileprovider",file),android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)};ticket.status=if(file.delete()||!file.exists())"App-owned temporary file removed. Public copies still require cleanup." else "Temporary cleanup pending; the lease will expire.";ticket.file=null};if(!receiptUpdated)ticket.status="Encrypted save succeeded; recovery receipt update failed. Recovery will verify the encrypted import marker before offering another import.";done(Result.success(Unit))}else done(Result.failure(IllegalStateException("Save interrupted; inspect verified copies before retrying")))}
        }.invokeOnCompletion {key?.fill(0);bytes.fill(0)}
    }
    private fun cleanupExternalPublic(ticket:ExternalTicket) {
        if(!externalCurrent(ticket))return
        val uris=knownExternalUris(ticket)
        val media=uris.filter {it.authority==android.provider.MediaStore.AUTHORITY}
        if(media.isNotEmpty())launchExternalReturn(ticket,ExternalReturnContract.DELETE,{
            externalDeleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(android.provider.MediaStore.createDeleteRequest(contentResolver,media).intentSender).build())
        }) {ticket.status="Android could not request deletion. Remove public copies manually in Samsung Gallery."}
        if(uris.any {it !in media})ticket.status="Some selected copies are document-provider URIs. Delete those manually in their chosen location. Samsung caches/cloud copies are not covered."
        if(uris.isEmpty())ticket.status="No public URI is known. Check Samsung Gallery for copies it created; caches/cloud copies cannot be inspected here."
    }
    @Composable private fun ExternalEditingHost() {
        val mediaContext=externalEditingContext()
        if(!mediaContext) {
            // Keep the durable receipt and existing handoff lease, but never reopen the dialog merely
            // because the owner later browses media. An actual external Activity return is distinct.
            SideEffect {if(activityResumed)externalTicket?.let{cancelExternalReturn(it);it.presentationRequested=false}}
            return
        }
        val ticket=externalTicket ?: return
        // A fresh authenticated return may reopen the UI, never an old operation or another vault.
        if(ticket.resumePending&&activityResumed&&!hideContent) {
            val unlocked=if(ticket.hidden!=null)retained.hidden.selected&&retained.hidden.session===ticket.hidden&&ticket.hidden.isUnlocked else !retained.hidden.selected&&session.isUnlocked&&sessionKey!=null
            LaunchedEffect(ticket,unlocked,ticket.returnReceived,previewConcealmentEpoch){resumeExternalPresentation(ticket)}
        }
        if(!ticket.presentationRequested||!externalCurrent(ticket))return
        uk.co.traynor.privategallery.ui.ExternalEditingDialog(if(ticket.hidden==null)"Nova Space" else "Hidden Space",ticket.file!=null,ticket.result,ticket.saved,ticket.status,ticket.exportDestination!=null,
            prepare={prepareExternalEdit(ticket){launchExternalEditor(ticket)}},launch={launchExternalEditor(ticket)},export={launchExternalReturn(ticket,ExternalReturnContract.EXPORT,{externalExportPicker.launch("edited-copy.png")}){ticket.status="Could not open export picker. Unlock this vault and retry."}},writeExport={writeExternalExport(ticket)},
            pick={launchExternalReturn(ticket,ExternalReturnContract.PICKER,{externalResultPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}){ticket.status="Could not retain recovery receipt. Unlock this vault and retry."}},preview={previewExternalResult(ticket,it)},save={bytes,replace,done ->saveExternalResult(ticket,bytes,replace,done)},cleanupPublic={cleanupExternalPublic(ticket)},close={clearExternalEdit()},exportGallery={exportExternalGallery(ticket)},fallback=ticket.fallback,working=ticket.working,editors=ticket.editors,chooseEditor={launchExternalEditor(ticket,it)},dismissEditors={ticket.editors=emptyList()},launchSamsung=if(supportsSamsungEditing())({launchSamsungEditor(ticket)})else null,compatibleEditorAvailable=supportsPhotoEditing(),acknowledgeReceipt={runCatching {check(externalCurrent(ticket));externalRecoveryStore(ticket.hidden!=null).acknowledge(ticket.recoveryId);clearExternalEdit()}.onFailure {ticket.status="Recovery receipt retained. Unlock this vault and retry."}})
    }

    private var vaultCamera by mutableStateOf<uk.co.traynor.privategallery.core.camera.VaultCameraController?>(null)
    internal var cameraVolumeAction: (() -> Unit)? = null
    internal var cameraRevision by mutableStateOf(0)
        private set
    private val cameraRecoveryOwners=mutableSetOf<String>()
    private val cameraRecoveryAgain=mutableSetOf<String>()
    private fun captureAccess(hidden: uk.co.traynor.privategallery.core.hidden.HiddenSession?): uk.co.traynor.privategallery.core.camera.VaultCaptureAccess? {
        if (hideContent || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return null
        if (hidden != null) { if (!retained.hidden.selected || hidden !== retained.hidden.session || !hidden.isUnlocked) return null }
        else if (!session.isUnlocked || sessionKey == null || retained.hidden.selected) return null
        val primaryIdentity = sessionKey
        return uk.co.traynor.privategallery.core.camera.VaultCaptureAccess(applicationContext, hidden,
            primaryKey = { sessionKey?.copyOf() }, authorized = {
                !hideContent && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                if (hidden != null) retained.hidden.selected && hidden.isUnlocked else !retained.hidden.selected && session.isUnlocked && sessionKey != null && sessionKey === primaryIdentity
            })
    }
    internal fun openVaultCamera(hidden: uk.co.traynor.privategallery.core.hidden.HiddenSession? = null,review:Boolean=false) {
        if(vaultCamera!=null)return
        val access=captureAccess(hidden) ?: return
        vaultCamera=uk.co.traynor.privategallery.core.camera.VaultCameraController(applicationContext,access,::lock,startInSettings=review)
    }
    internal fun recoverVaultCamera(hidden: uk.co.traynor.privategallery.core.hidden.HiddenSession? = null) {
        if(vaultCamera!=null)return
        val access=captureAccess(hidden) ?: return
        if(!cameraRecoveryOwners.add(access.domain)){access.revoke();cameraRecoveryAgain.add(access.domain);return}
        lifecycleScope.launch {
            try {
                val saved=withContext(Dispatchers.IO){
                    var count=0
                    for(id in access.journal.entries()) {
                        if(!access.allowed())break
                        runCatching {access.recover(id).use {ticket->
                            if(ticket.hash==null)access.journal.seal(ticket,false,0)
                            else if(ticket.plain.exists())access.journal.seal(ticket,ticket.complete,ticket.duration)
                            if(ticket.complete){access.import(ticket);count++}
                        }}
                    }
                    count
                }
                if(saved>0&&access.allowed())cameraRevision++
            } finally {
                access.revoke();cameraRecoveryOwners.remove(access.domain)
                if(cameraRecoveryAgain.remove(access.domain))recoverVaultCamera(if(retained.hidden.selected)retained.hidden.session else null)
            }
        }
    }
    private fun closeVaultCamera() { cameraVolumeAction = null; vaultCamera?.revoke(); vaultCamera = null; cameraRevision++ }
    private fun exitVaultCamera() {
        closeVaultCamera()
        recoverVaultCamera(if(retained.hidden.selected)retained.hidden.session else null)
        finishHomeFeature(uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.CAMERA)
    }
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && cameraVolumeAction != null) {
            if (event.repeatCount == 0) cameraVolumeAction?.invoke()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN && cameraVolumeAction != null) return true
        return super.onKeyUp(keyCode, event)
    }
    private var privacyCover: android.view.View? = null
    private var novaBlackScreenController:uk.co.traynor.privategallery.ui.NovaBlackScreenController?=null
    internal val novaBlackScreenActive:Boolean get()=novaBlackScreenController?.active==true
    internal fun dismissNovaBlackScreen(){novaBlackScreenController?.dismiss()}
    internal fun refreshNovaBlackScreenAuthority(){novaBlackScreenController?.refreshAuthority()}
    internal fun requestNovaBlackScreen(current:()->Boolean):Boolean {
        if(!activityResumed || !current())return false
        val controller=novaBlackScreenController ?: uk.co.traynor.privategallery.ui.NovaBlackScreenController(this,onRevoked={
            coverSensitiveContent();lockNovaSpace()
        }).also{novaBlackScreenController=it}
        return controller.request(current)
    }
    /** Presentation permission reuses the original Primary auth/app/tab/document and renderer. */
    internal fun captureNovaBlackScreenAuthority(tabId:String,app:uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App,
                                                view:android.webkit.WebView?):()->Boolean {
        val owner=sessionKey
        val authentication=session.captureAuthenticationEpoch()
        val presentation=browserPresentationGeneration
        val document=browserV2Session.permissionDocumentRevision()
        return {
            owner!=null && sessionKey===owner && session.isAuthenticationCurrent(authentication) &&
                browserPresentationGeneration==presentation && primarySessionRetainedForNova() &&
                !primaryBrowserCoveredByNovaHome() && route==Route.BROWSER && app.appStyle() && view!=null &&
                browserV2Session.mediaNetworkingAllowed() && browserV2Session.tabs.activeTab.id==tabId &&
                browserV2Session.privateApp(tabId)==app && browserV2Session.activeWebViewOrNull()===view &&
                browserV2Session.permissionDocumentRevision()==document && browserV2Session.pageFailure(tabId)==null &&
                browserV2Session.tabs.activeTab.failure==null && !browserV2Session.tabs.activeTab.loading
        }
    }

    private var activityResumed by mutableStateOf(false)
    private var leavingForeground = false
    private var activityResumeRevision by mutableIntStateOf(0)
    private var panicCoverPending by mutableStateOf(false)
    private var panicUncoverScheduled = false
    private var previousAccessibility: Int? = null
    internal var privacyWindowRevision by mutableIntStateOf(0)
        private set
    private var focusCheckScheduled=false
    private var seenOwnedWindowFocus=false
    private var authenticationFocusLost=false
    private var resumeFocusHandoffUntil=0L
    private var permissionWindowGeneration=0L
    private val permissionWindows=mutableSetOf<Long>()
    private var protectedPageGeneration=0L
    private val protectedPages=mutableSetOf<Long>()
    internal fun beginProtectedPage():Long {
        val token=++protectedPageGeneration;protectedPages.add(token);applyScreenPrivacy();return token
    }
    internal fun endProtectedPage(token:Long) {
        if (token !in protectedPages || isDestroyed || isChangingConfigurations || isFinishing) return
        val decor = window.decorView
        // Secret pixels can still be in the previous frame when Compose disposes the page.
        decor.viewTreeObserver.registerFrameCommitCallback {
            if (protectedPages.remove(token) && !isDestroyed && !isChangingConfigurations && !isFinishing) {
                applyScreenPrivacy()
            }
        }
        decor.invalidate()
    }

    internal fun beginPermissionWindow():Long {
        val token=++permissionWindowGeneration
        permissionWindows.add(token)
        if(!privacyWindows.protect())lock()
        return token
    }
    internal fun endPermissionWindow(token:Long) {
        if(!permissionWindows.remove(token))return
        if(permissionWindows.isEmpty()) {
            resumeFocusHandoffUntil=android.os.SystemClock.uptimeMillis()+1500
            schedulePrivacyFocusCheck()
        }
    }
    private val privacyWindows=uk.co.traynor.privategallery.ui.PrivacyWindowTracker(this) {focused ->
        if (focused) {
            authenticationFocusLost = false
            leavingForeground = false
        } else protectOnWindowFocusLoss()
        schedulePrivacyFocusCheck()
    }
    private fun protectOnWindowFocusLoss() {
        sensitivePlaybackStops.toList().forEach { it() }
        if(privacyWindows.supportsOwnedFocus && !privacyWindows.protect()) lock()
    }
    private fun authenticationWindowClosed() {
        authenticationFocusLost=false
        resumeFocusHandoffUntil=android.os.SystemClock.uptimeMillis()+1500
        schedulePrivacyFocusCheck()
    }
    private fun schedulePrivacyFocusCheck(delayMillis:Long=0) {
        if(focusCheckScheduled || isDestroyed)return
        focusCheckScheduled=true
        val check=Runnable {
            focusCheckScheduled=false
            if(isDestroyed)return@Runnable
            privacyWindows.refresh()
            val focused=privacyWindows.hasFocus()
            if(BuildConfig.DEBUG)android.util.Log.d("PGPrivacyWindow","resumed=$activityResumed ${privacyWindows.diagnosticFocus()}")
            if(focused) {
                seenOwnedWindowFocus=true
                resumeFocusHandoffUntil=0
                privacyWindows.focusAcquired()
            }
            privacyWindowRevision++
            if(!activityResumed)return@Runnable
            if(focused)applyScreenPrivacy()
            else if(privacyWindows.supportsOwnedFocus && seenOwnedWindowFocus) {
                if(activeBiometricPrompt!=null || sensitivePrompt!=null)authenticationFocusLost=true
                if(authenticationFocusLost || permissionWindows.isNotEmpty())return@Runnable
                val handoff=maxOf(privacyWindows.pendingFocusHandoffMillis(),resumeFocusHandoffUntil-android.os.SystemClock.uptimeMillis())
                if(handoff>0) {schedulePrivacyFocusCheck(minOf(32,handoff));return@Runnable}
                coverSensitiveContent()
            }
        }
        if(delayMillis>0)window.decorView.postDelayed(check,delayMillis)
        else window.decorView.postOnAnimation(check)
    }
    internal val sensitivePlaybackStops = mutableSetOf<() -> Unit>()
    private var panicPreferencesRevision by mutableIntStateOf(0)
    internal fun privacySettingsChanged() { panicPreferencesRevision++ }
    internal fun sensitivePlaybackAllowed(): Boolean = activityResumed && !privacyCoverVisible() && window.decorView.hasWindowFocus()
    internal fun privacyCoverVisible(): Boolean = privacyCover?.visibility == android.view.View.VISIBLE
    internal val previewConcealmentEpoch: Int get() = retained.previewConcealmentEpoch
    internal var deviceThumbnailRevision by mutableIntStateOf(0); private set
    private fun retireDeviceThumbnails() { deviceGallery.clearThumbnailCache(); deviceThumbnailRevision++ }
    private fun coverSensitiveContent() {
        dismissNovaBlackScreen()
        if (!privacyCoverVisible()) { retained.previewConcealmentEpoch++; retireDeviceThumbnails() }
        if(!privacyWindows.protect()) lock()
        privacyWindows.coverSecondaryWindows()
        if(previousAccessibility==null)previousAccessibility=window.decorView.importantForAccessibility
        window.decorView.importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (privacyCover == null) {
            privacyCover = android.view.View(this).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                isClickable = true
            }
            (window.decorView as android.view.ViewGroup).addView(privacyCover,android.view.ViewGroup.LayoutParams(-1,-1))
        }
        privacyCover?.visibility = android.view.View.VISIBLE
        privacyCover?.bringToFront()
        sensitivePlaybackStops.toList().forEach { it() }
    }
    private fun uncoverAuthorisedContent() {
        if (panicCoverPending || !activityResumed || !privacyWindows.hasFocus()) return
        previousAccessibility?.let {window.decorView.importantForAccessibility=it};previousAccessibility=null
        privacyWindows.uncoverSecondaryWindows()
        privacyCover?.visibility = android.view.View.GONE
        retireDeviceThumbnails()
        applyScreenPrivacy()
    }
    /** A dialog taking focus is still our foreground UI; Recents is not an owned window. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        recoverySetupWindowFocused = hasFocus
        if(hasFocus) {
            recoveryClipboard.retryClear()
            leavingForeground = false
            seenOwnedWindowFocus=true;authenticationFocusLost=false
            resumeFocusHandoffUntil=0;privacyWindows.focusAcquired()
            if(activityResumed)applyScreenPrivacy()
        }
        else protectOnWindowFocusLoss()
        schedulePrivacyFocusCheck()
    }
    override fun onUserLeaveHint() {
        // Permission/floating activities also raise this hint. Secure snapshots immediately;
        // only actual invisibility (onStop) conceals/releases the viewer.
        leavingForeground = true
        if(!privacyWindows.protect()) lock()
        super.onUserLeaveHint()
    }
    override fun onResume() {
        super.onResume()
        if(!BuildConfig.NOVAOS_TEST_EDITION)novaUpdater.refreshInstalled()
        if (!BuildConfig.NOVAOS_TEST_EDITION && installAfterUpdatePermission) requestUpdateInstall()
        activityResumed = true
        retireDeviceThumbnails()
        if (route == Route.GALLERY && !(retained.hidden.selected && retained.primaryGallery)) {
            mediaAccessAvailable = hasDeviceMediaAccess()
        }
        leavingForeground = false
        activityResumeRevision++
        retryPendingNovaPrivateApp()
        applyPendingHiddenDownloads()
        externalTicket?.let {resumeExternalPresentation(it)}
        resumeFocusHandoffUntil=android.os.SystemClock.uptimeMillis()+1500
        if(!privacyCoverVisible()) applyScreenPrivacy()
        schedulePrivacyFocusCheck()
    }
    /** Called after safe foreground composition commits, never just because focus returned. */
    internal fun privacyCompositionCommitted(epoch: Int, focusRevision: Int = privacyWindowRevision) {
        if (!activityResumed || epoch != previewConcealmentEpoch || focusRevision != privacyWindowRevision || !privacyWindows.hasFocus()) return
        if (!privacyCoverVisible()) { applyScreenPrivacy(); return }
        if (panicCoverPending && route != Route.LOCK && route != Route.SETUP) return
        if (panicUncoverScheduled) return
        panicUncoverScheduled = true
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object:android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw():Boolean {
                if(decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                panicUncoverScheduled = false
                if (activityResumed && epoch == previewConcealmentEpoch && privacyWindows.hasFocus() &&
                    (!panicCoverPending || route == Route.LOCK || route == Route.SETUP)) {
                    panicCoverPending = false
                    uncoverAuthorisedContent()
                }
                return true
            }
        })
        decor.invalidate()
    }
    internal fun panicExit() {
        runCatching { uk.co.traynor.privategallery.core.photointelligence.PhotoWholeGalleryTask.pause(applicationContext) }
        retained.recoverySetupTransfer.clear()
        if (coreAppForAction(launcherEntry) != null) launcherEntry = null
        pendingCoreApp = null
        novaFilesPickerTicket.clear()
        panicCoverPending=true
        coverSensitiveContent()
        lock()
        clearExternalEdit()
        retained.hidden.leave()
        retained.afterAuthentication = Route.VAULT
        retained.route = if(keys.isConfigured) Route.LOCK else Route.SETUP
        route = retained.route
        automaticBiometricPromptAttempted = true
        deviceGallery.clearThumbnailCache()
        // The cover is removed only by a pre-draw registered after the neutral composition commits.
    }
    private val panicTouchGate = uk.co.traynor.privategallery.core.ui.PanicTouchGate()
    internal fun dispatchOwnedPanicTouch(event:android.view.MotionEvent,downstream:(android.view.MotionEvent)->Boolean):Boolean {
        val settings = uk.co.traynor.privategallery.ui.PrivacyShieldPreferences(this)
        val exploring = (getSystemService(ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true
        val dispatch = panicTouchGate.dispatch(event.actionMasked,event.pointerCount,settings.enabled && settings.shortcut,exploring)
        if (dispatch == 2) return true
        if (dispatch == 1) {
            val cancel = android.view.MotionEvent.obtain(event)
            cancel.action = android.view.MotionEvent.ACTION_CANCEL
            try {downstream(cancel)} finally {cancel.recycle()}
            panicExit()
            return true
        }
        return downstream(event)
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean = dispatchOwnedPanicTouch(event) {super.dispatchTouchEvent(it)}
    private class OwnedPanicWindow(val original:android.view.Window.Callback,val callback:android.view.Window.Callback,var references:Int=1)
    private val ownedPanicWindows=java.util.IdentityHashMap<android.view.Window,OwnedPanicWindow>()
    /** One callback per actual app-owned Dialog window, even when nested content binds it twice. */
    internal fun bindOwnedPanicWindow(window:android.view.Window):AutoCloseable {
        check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper())
        if(window===this.window)return AutoCloseable {}
        val binding=ownedPanicWindows[window]?.also {it.references++} ?: run {
            val original=window.callback?:return AutoCloseable {}
            val callback=object:android.view.Window.Callback by original {
                override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean = dispatchOwnedPanicTouch(event,original::dispatchTouchEvent)
            }
            OwnedPanicWindow(original,callback).also {ownedPanicWindows[window]=it;window.callback=callback}
        }
        var closed=false
        return AutoCloseable {
            if(!closed) {
                closed=true;binding.references--
                if(binding.references==0 && ownedPanicWindows[window]===binding) {
                    ownedPanicWindows.remove(window)
                    if(window.callback===binding.callback)window.callback=binding.original
                }
            }
        }
    }
    override fun onPause() {
        recoveryClipboard.clear()
        dismissNovaBlackScreen()
        activityResumed = false
        retireDeviceThumbnails()
        browserV2Session.pauseForBackground()
        // Secure even during pause-only Recents/permission transitions; keep owned UI visible.
        if(!privacyWindows.protect()) lock()
        sensitivePlaybackStops.toList().forEach { it() }
        if (vaultCamera?.entered == true) lock()
        super.onPause()
    }

    internal fun hiddenBrowserTheme():AppTheme=hiddenAppTheme
    internal fun hiddenBrowserCaptureAllowed():Boolean = screenPrivacy.isAllowed &&
        retained.hidden.selected && retained.hidden.authenticated && retained.hidden.session.isUnlocked
    internal var hiddenBrowserOwner: uk.co.traynor.privategallery.core.browser.hidden.HiddenBrowserRuntime? = null
    private var hiddenTorPermissionPending:Pair<uk.co.traynor.privategallery.core.browser.hidden.HiddenBrowserRuntime,kotlinx.coroutines.CompletableDeferred<Boolean>>?=null
    private val hiddenTorPermissionLauncher=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {result ->
        val pending=hiddenTorPermissionPending;hiddenTorPermissionPending=null
        pending?.second?.complete(result.resultCode==RESULT_OK && hiddenBrowserOwner===pending.first &&
            retained.hidden.selected && retained.hidden.session.isUnlocked && route==Route.BROWSER &&
            pending.first.mode==uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.TOR_ONLY)
    }
    internal suspend fun ensureHiddenTorIsolationPermission(owner:uk.co.traynor.privategallery.core.browser.hidden.HiddenBrowserRuntime):Boolean {
        if(!hiddenHomeNetworkingAvailable)return false
        if(hiddenBrowserOwner!==owner || !retained.hidden.selected || !retained.hidden.session.isUnlocked || route!=Route.BROWSER)return false
        val intent=android.net.VpnService.prepare(this) ?: return true
        if(hiddenTorPermissionPending!=null)return false
        val pending=kotlinx.coroutines.CompletableDeferred<Boolean>();hiddenTorPermissionPending=owner to pending
        try {hiddenTorPermissionLauncher.launch(intent)} catch(_:Exception){hiddenTorPermissionPending=null;return false}
        return pending.await() // A cancelled old Runtime never gains authority from a later result.
    }
    internal fun cancelHiddenTorPermission(owner:uk.co.traynor.privategallery.core.browser.hidden.HiddenBrowserRuntime) {
        // Retain the pending-launch marker until Android delivers its result; retire only work.
        hiddenTorPermissionPending?.takeIf {it.first===owner}?.second?.complete(false)
    }
    internal fun hiddenBrowserPanic(owner:HiddenVpnPresentationAuthority) {
        if(session.captureAuthenticationEpoch()==owner.primaryEpoch && retained.hidden.session.isAuthenticationCurrent(owner.hidden))panicExit()
    }
    internal fun hiddenWireGuardReleased(): Boolean = !wireGuardEngine.ownsTunnel && wireGuardEngine.state == VpnConnectionState.DISCONNECTED
    internal fun hiddenOwnedVpnNetwork(): android.net.Network? {
        if (android.os.Build.VERSION.SDK_INT < 30 || !wireGuardEngine.ownsTunnel || wireGuardEngine.state != VpnConnectionState.CONNECTED) return null
        val manager = getSystemService(android.net.ConnectivityManager::class.java)
        return manager.allNetworks.singleOrNull { network ->
            manager.getNetworkCapabilities(network)?.let { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) && it.ownerUid == android.os.Process.myUid() } == true
        }
    }
    internal fun prepareHiddenBrowserTransport(mode: uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode) {
        if(!hiddenHomeNetworkingAvailable)return
        if (!retained.hidden.selected || !retained.hidden.session.isUnlocked || route != Route.BROWSER) return
        browserVpnDisconnectJob?.cancel()
        browserV2Session.destroyAll()
        browserWebView?.apply { stopLoading(); destroy() }; browserWebView = null
        if (mode == uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.TOR_ONLY) {
            browserVpnController.onLock(); return
        }
        if (mode != uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.VPN_ONLY) return
        val owner = hiddenBrowserOwner ?: return
        val key = sessionKey?.copyOf() ?: run {
            // Primary may expire while Android shows VPN permission. Its already selected
            // in-memory WireGuard configuration survives controller lock; no vault key is reused.
            if (browserVpnController.hasSelectedProfile) requestBrowserVpnPermissionOrConnect()
            else if (hiddenOwnedVpnNetwork() == null) owner.connectionPreparationFailed()
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val profile = uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnProfileLoader.load(File(filesDir,"vpn-profiles"),key)
            withContext(Dispatchers.Main) {
                if (hiddenBrowserOwner === owner && owner.mode == mode && retained.hidden.selected && retained.hidden.session.isUnlocked && route == Route.BROWSER) {
                    if (profile == null) owner.connectionPreparationFailed()
                    else { browserVpnController.select(profile); requestBrowserVpnPermissionOrConnect() }
                }
            }
        }
    }

    private val browserUploadFiles = mutableListOf<File>()
    @Volatile private var browserUploadGeneration = 0L

    private fun clearBrowserUploadCopies() {
        browserUploadGeneration++
        browserUploadFiles.forEach { it.delete() }
        browserUploadFiles.clear()
        File(cacheDir, "browser-upload").listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun prepareBrowserUpload(items: List<VaultItem>, onComplete: (Result<List<Uri>>) -> Unit) {
        if (hideContent) { onComplete(Result.failure(IllegalStateException("Unavailable"))); return }
        val key = sessionKey?.copyOf() ?: run { onComplete(Result.failure(IllegalStateException("Vault locked"))); return }
        val generation = browserUploadGeneration
        lifecycleScope.launch(Dispatchers.IO) {
            val files = mutableListOf<File>()
            val result = runCatching {
                require(items.size in 1..4) { "Select up to four items" }
                require(items.sumOf { it.plaintextSize } <= 256L * 1024 * 1024) { "Upload selection exceeds size limit" }
                val directory = File(cacheDir, "browser-upload").apply { mkdirs() }
                val repository = AndroidVaultRepository(applicationContext, key)
                items.map { item ->
                    if (hideContent || generation != browserUploadGeneration || !session.isUnlocked) throw java.io.IOException("Upload cancelled")
                    val folder = File(directory, java.util.UUID.randomUUID().toString()).apply { mkdirs() }
                    val file = File(folder, uk.co.traynor.privategallery.core.browser.v2.BrowserUploadPolicy.safeName(item.mimeType))
                    files += file
                    repository.prepareBrowserUpload(item, file) { hideContent || generation != browserUploadGeneration || !session.isUnlocked }
                    FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                }
            }
            key.fill(0)
            runOnUiThread {
                if (hideContent || generation != browserUploadGeneration || !session.isUnlocked || result.isFailure) {
                    files.forEach { it.delete(); it.parentFile?.delete() }
                    onComplete(Result.failure(result.exceptionOrNull() ?: java.io.IOException("Upload cancelled")))
                } else {
                    browserUploadFiles.addAll(files)
                    onComplete(result)
                    lifecycleScope.launch {
                        delay(5 * 60 * 1000L)
                        if (generation == browserUploadGeneration) clearBrowserUploadCopies()
                    }
                }
            }
        }
    }
    private val screenOffReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) { coverSensitiveContent(); lock() }
        }
    }
    private val previewCacheLock = Any()
    private val previewPublicationGate = Any()
    private val previewMemory = object : android.util.LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap, newValue: Bitmap?) {
            if (evicted) previewKeys.remove(key.substringBefore(":"), key)
        }
    }
    private val previewJobs = mutableSetOf<Job>()
    private val previewKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val previewEpochs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun invalidatePreview(id: String) = synchronized(previewPublicationGate) {
        previewEpochs.compute(id) {_,old ->(old ?: 0L)+1L}
        previewKeys.remove(id)?.let {previewMemory.remove(it)}?.let {if(it.isMutable && !it.isRecycled)it.eraseColor(android.graphics.Color.TRANSPARENT)}
        Unit
    }
    private val previewDisk by lazy { uk.co.traynor.privategallery.core.media.EncryptedPreviewCache(File(filesDir, "vault/previews")) }
    private val deviceGallery by lazy { DeviceGalleryRepository(applicationContext) }
    private lateinit var keys: PinVaultKeyStore
    private lateinit var biometrics: BiometricVaultKeyStore
    private lateinit var recoveryKeys: RecoveryVaultKeyStore
    private lateinit var appSettings: android.content.SharedPreferences
    private val retained by lazy { androidx.lifecycle.ViewModelProvider(this)[ProtectedSessionState::class.java] }
    private val session get() = retained.session
    private var route by mutableStateOf(Route.LOCK)
    private var biometricEnabled by mutableStateOf(false)
    private var biometricAvailable by mutableStateOf(false)
    private var autoLockTimeout by mutableStateOf(AutoLockTimeout.IMMEDIATELY)
    private var appTheme by mutableStateOf(AppTheme.SYSTEM)
    private var hiddenAppTheme by mutableStateOf(AppTheme.SYSTEM)
    private var homeThemeAccess:uk.co.traynor.privategallery.core.evidence.EvidenceAccess?=null
    private var homeThemeData:uk.co.traynor.privategallery.home2.PreviewData?=null
    private fun nativeThemeUsesHidden():Boolean = retained.hidden.selected &&
        (homeVisible || !(route==Route.GALLERY && retained.primaryGallery && !retained.hidden.visible))
    internal fun usesIndependentAppearance(): Boolean = nativeThemeUsesHidden()
    private fun selectedNativeTheme():AppTheme = if(nativeThemeUsesHidden())hiddenAppTheme else appTheme
    private val screenPrivacy by lazy { ScreenPrivacyPreference(this) }
    private var allowScreenshots by mutableStateOf(false)
    private var screenshotPreferenceObservation: AutoCloseable? = null
    private var hideContent by mutableStateOf(false)
    @Volatile private var hideGate = false
    internal val contentIsConcealed: Boolean get() = hideGate
    private var browserPresentationGeneration = 0L
    private var secretDiscovered by mutableStateOf(false)
    private var sensitivePrompt: BiometricPrompt? = null
        set(value) {
            val completed=field!=null && value==null
            field=value
            if(completed)authenticationWindowClosed()
        }
    private var sensitiveGeneration = 0L
    private var primaryCopyAccess: uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess? = null
    private fun createPrimaryCopy(hidden: uk.co.traynor.privategallery.core.hidden.HiddenSession): uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess? {
        primaryCopyAccess?.close()
        if (!session.isUnlocked || sessionKey == null || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return null
        return runCatching { uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess(applicationContext, hidden) }.getOrNull()?.also { primaryCopyAccess = it }
    }
    private var updateStatus by mutableStateOf("Not checked")
    private var updateLastChecked by mutableStateOf("Never")
    private var availableUpdate by mutableStateOf<ReleaseMetadata?>(null)
    private var browserSearchEngine by mutableStateOf(BrowserSearchEngine.GOOGLE)
    private var clearBrowserDataOnLock by mutableStateOf(false)
    private var browserSaveHistory by mutableStateOf(false)
    private var browserAutoConnectVpn by mutableStateOf(false)
    private var browserRequireVpn by mutableStateOf(false)
    private var browserVpnPreparing by mutableStateOf(false)
    private var browserVpnPermissionRequired by mutableStateOf(false)
    private var browserVpnState by mutableStateOf(VpnConnectionState.UNCONFIGURED)
    private var vpnProfileStatus by mutableStateOf("")
    private var vpnProfiles by mutableStateOf<List<VpnProfileSummary>>(emptyList())
    private var browserWebView: WebView? = null

    private fun activeSanctuaryForBrowser(): SanctuarySession? {
        val store = SanctuaryStore.get(applicationContext)
        return store.current.value?.takeIf { store.remainingMillis(it) > 0L }
    }

    private fun sanctuaryBrowserDestinationRestricted(url: String): Boolean =
        activeSanctuaryForBrowser()?.allowsWhatsAppDestinations == false && SanctuaryWhatsApp.isRelatedUrl(url)

    private fun sanctuaryBrowserAppRestricted(app: PrivateAppCatalog.App): Boolean =
        activeSanctuaryForBrowser()?.allowsNovaApp("web:${app.id()}", app.startUrl()) == false
    /** V2 owns its tab WebViews independently of Compose and of the legacy single-view field. */
    private val browserV2Session by lazy {
        BrowserV2Session(
            // WebView needs an Activity context for platform UI (fullscreen, picker and grants).
            // The session, rather than Compose, remains its owner for this Activity lifetime.
            appContext = this@MainActivity,
            vpnGate = BrowserVpnGate { !privateAppProfileClearPending() && browserVpnController.browserNetworkingAllowed(browserRequireVpn) },
            rendererAllowed = {!privateAppProfileClearPending()},
            contentBlocker = uk.co.traynor.privategallery.core.browser.v2.BrowserContentBlocker { enabled ->
                appSettings.edit().putBoolean("browser-content-blocking", enabled).apply()
            },
            listener = NoopBrowserV2Listener,
            onMetadataChanged = ::saveBrowserSessionMetadata,
            destinationRestricted = ::sanctuaryBrowserDestinationRestricted,
            privateAppRestricted = ::sanctuaryBrowserAppRestricted,
        )
    }
    private var browserBookmarks by mutableStateOf<List<BrowserBookmark>>(emptyList())
    private var browserFullscreenExit: (() -> Unit)? = null
    private var mediaAccessAvailable by mutableStateOf(false)
    private var backupExportUri by mutableStateOf<Uri?>(null)
    private var backupRestoreUri by mutableStateOf<Uri?>(null)
    private var backupStatus by mutableStateOf("")
    private var sessionKey: ByteArray?
        get() = retained.key
        set(value) { retained.key = value }
    /** Held only while the user is being shown the newly-created offline secret. */
    private var pendingRecoveryKey: CharArray? = null
    private var recoverySetupWindowFocused by mutableStateOf(false)
    private val recoveryClipboard by lazy {
        RecoverySetupClipboard(checkNotNull(getSystemService(android.content.ClipboardManager::class.java)))
    }
    internal val recoverySetupDocument get() = retained.recoverySetupTransfer.document

    internal fun canUseRecoverySetup(): Boolean =
        route == Route.RECOVERY_KEY_SETUP && activityResumed && recoverySetupWindowFocused &&
            window.decorView.hasWindowFocus() &&
            !hideContent && !retained.hidden.selected && session.isUnlocked && pendingRecoveryKey != null

    internal fun copyPendingRecoveryKey() {
        check(canUseRecoverySetup())
        recoveryClipboard.copy(checkNotNull(pendingRecoveryKey).concatToString())
    }

    internal fun pastePendingRecoveryKey(): String? {
        check(canUseRecoverySetup())
        return recoveryClipboard.paste()
    }

    internal fun pickRecoverySetupDocument(operation: RecoverySetupTransfer.Operation) {
        check(canUseRecoverySetup())
        val transfer = retained.recoverySetupTransfer
        transfer.start(operation)
        try {
            when (operation) {
                RecoverySetupTransfer.Operation.SAVE -> recoveryKeySaveLauncher.launch(RecoverySetupInput.FILE_NAME)
                RecoverySetupTransfer.Operation.IMPORT -> recoveryKeyImportLauncher.launch(arrayOf("text/plain", "application/octet-stream"))
            }
        } catch (failure: Exception) {
            transfer.returned(operation, null)
            throw failure
        }
    }

    /** Only a currently authenticated, foreground setup can use the temporary picker grant. */
    internal suspend fun useRecoverySetupDocument(document: RecoverySetupTransfer.Document): String? {
        check(canUseRecoverySetup() && recoverySetupDocument === document)
        val transfer = retained.recoverySetupTransfer
        val bytes = if (document.operation == RecoverySetupTransfer.Operation.SAVE) {
            val key = checkNotNull(pendingRecoveryKey)
            ByteArray(key.size) { key[it].code.toByte() }
        } else null
        try {
            val imported = withContext(Dispatchers.IO) {
                if (bytes != null) {
                    checkNotNull(contentResolver.openOutputStream(document.uri, "wt")).use { target ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        target.write(bytes)
                    }
                    null
                } else {
                    checkNotNull(contentResolver.openInputStream(document.uri)).use { source ->
                        requireNotNull(RecoverySetupInput.read(source))
                    }
                }
            }
            check(canUseRecoverySetup())
            return imported
        } finally {
            bytes?.fill(0)
            transfer.take(document)
        }
    }
    private var pendingSourceDeletion: List<Uri> = emptyList()
    private var phoneMoveBusy = false
    private var phoneMoveStatus by mutableStateOf("")
    private var phoneMoveStatusGeneration by mutableStateOf(-1L)
    private var phoneMoveStatusHidden by mutableStateOf(false)

    private fun phoneTransferStatusCurrent(generation:Long,hidden:Boolean):Boolean {
        val activeHidden=retained.hidden.selected
        val authenticated=if(activeHidden)retained.hidden.authenticated&&retained.hidden.session.isUnlocked
            else session.isUnlocked&&sessionKey!=null
        return uk.co.traynor.privategallery.core.vault.PhoneTransferStatusPolicy.current(
            generation,phoneTransferGeneration,hidden,activeHidden,authenticated,
            route==Route.GALLERY,retained.hidden.visible,activeHidden&&retained.primaryGallery)
    }
    private fun publishPhoneMoveStatus(generation:Long,hidden:Boolean,message:String) {
        if(!phoneTransferStatusCurrent(generation,hidden))return
        phoneMoveStatusGeneration=generation;phoneMoveStatusHidden=hidden;phoneMoveStatus=message
    }
    private fun currentPhoneMoveStatus():String =
        if(!hideContent&&phoneTransferStatusCurrent(phoneMoveStatusGeneration,phoneMoveStatusHidden))phoneMoveStatus else ""
    internal fun phoneGalleryTransferFeedback(message: String) {
        if(activityResumed&&!hideContent)publishPhoneMoveStatus(phoneTransferGeneration,retained.hidden.selected,message)
    }
    private var pendingVerifiedPhoneCopies=0
    private val phoneTransferGate=Any()
    @Volatile private var phoneTransferGeneration=0L
    private fun revokePhoneTransfers() {
        synchronized(phoneTransferGate) {phoneTransferGeneration++}
        retireDeviceThumbnails()
        phoneMoveStatus="";phoneMoveStatusGeneration=-1L
    }
    /** Completion is retained only for the platform deletion confirmation round-trip. */
    private var pendingSourceDeletionCompletion: ((String) -> Unit)? = null
    private val wireGuardEngine by lazy { WireGuardVpnEngine(OfficialWireGuardBackend(applicationContext)) }
    private val browserVpnController by lazy { BrowserVpnController(wireGuardEngine) }
    private var browserVpnDisconnectJob: Job? = null
    private var automaticBiometricPromptAttempted: Boolean
        get() = retained.automaticBiometricPromptAttempted
        set(value) { retained.automaticBiometricPromptAttempted = value }
    private val generationJobs = mutableSetOf<Job>()
    private val biometricAttempts = uk.co.traynor.privategallery.core.security.BiometricUnlockAttemptState()
    internal var novaCredentialsRequested by mutableStateOf(false)
        private set
    internal fun requestNovaCredentials() {
        if(route!=Route.LOCK || session.isUnlocked)return
        novaCredentialsRequested=true
        automaticBiometricPromptAttempted=false
        triggerAutomaticBiometricPromptIfNeeded()
    }
    internal fun cancelNovaCredentials() {
        pendingCoreApp = null
        if (coreAppForAction(launcherEntry) != null ||
            uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation.identifies(launcherEntry)) {
            launcherEntry = null
            retireWorkspaceForLauncherEntry()
            finish()
            return
        }
        closeNovaCredentials()
    }

    internal fun closeNovaCredentials() {
        novaCredentialsRequested = false
        if (launcherEntry == ACTION_OPEN_PRIMARY_GALLERY && !session.isUnlocked) {
            lock()
            finish()
        }
    }
    private var activeBiometricPrompt: BiometricPrompt? = null
        set(value) {
            val completed=field!=null && value==null
            field=value
            if(completed)authenticationWindowClosed()
        }
    private fun newBiometricPrompt(purpose: BiometricPurpose): BiometricPrompt {
        activeBiometricPrompt?.cancelAuthentication()
        val attempt = biometricAttempts.begin()
        return BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!biometricAttempts.isCurrent(attempt)) return
                biometricAttempts.cancel(attempt)
                activeBiometricPrompt = null
                if(isFinishing||isDestroyed||!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))return
                val cipher = result.cryptoObject?.cipher ?: return
                runCatching {
                    when (purpose) {
                        BiometricPurpose.UNLOCK -> {
                            val unwrapped = biometrics.unwrapAuthenticated(cipher)
                            if (!(retained.hidden.session.isUnlocked && (!retained.hidden.selected || retained.primaryGallery))) retained.hidden.leave()
                            sessionKey?.fill(0)
                            sessionKey = unwrapped
                            session.unlock()
                            reconcileAfterUnlock()
                            finishPrimaryAuthenticationRoute()
                        }
                        BiometricPurpose.ENROLL -> {
                            val key = checkNotNull(sessionKey)
                            biometrics.saveAuthenticated(cipher, key)
                            biometricEnabled = true
                        }
                    }
                }.onFailure { android.util.Log.w("PGAuth", "Biometric ${purpose.name.lowercase()} failed: ${it.javaClass.simpleName}") }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (!biometricAttempts.isCurrent(attempt)) return
                biometricAttempts.cancel(attempt)
                activeBiometricPrompt = null
                if (purpose == BiometricPurpose.UNLOCK && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    closeNovaCredentials()
                }
            }
        }).also { activeBiometricPrompt = it }
    }
    private val sourceDeletionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result -> finishPhoneSourceDeletion(result.resultCode) }

    private fun finishPhoneSourceDeletion(resultCode: Int) {
        val pending = pendingSourceDeletion
        val completion = pendingSourceDeletionCompletion
        val verified = pendingVerifiedPhoneCopies
        pendingVerifiedPhoneCopies=0
        pendingSourceDeletion = emptyList()
        pendingSourceDeletionCompletion = null
        phoneMoveBusy = false
        // No surviving presentation token: never reveal an interrupted selection's status in another space.
        if(pending.isEmpty())return
        lifecycleScope.launch(Dispatchers.IO) {
            val removed = pending.count { resultCode == RESULT_OK && sourceNoLongerExists(it.toString()) }
            withContext(Dispatchers.Main) {
                completion?.invoke("$verified verified copies; $removed originals removed. Remaining originals were retained.")
            }
        }
    }

    private val mediaPermissionContract=uk.co.traynor.privategallery.ui.PrivacyPermissionContract(this)
    private val mediaPermissionLauncher = registerForActivityResult(
        mediaPermissionContract,
    ) {
        mediaAccessAvailable = hasDeviceMediaAccess()
    }
    private val backupExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        backupExportUri = uri
    }
    private val backupRestoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        backupRestoreUri = uri
    }
    private val recoveryKeySaveLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        retained.recoverySetupTransfer.returned(RecoverySetupTransfer.Operation.SAVE, uri)
    }
    private val recoveryKeyImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        retained.recoverySetupTransfer.returned(RecoverySetupTransfer.Operation.IMPORT, uri)
    }
    private var hiddenVpnPermissionMode: uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode? = null
    private var vpnPermissionWasHidden = false
    // Exact metadata-only app intent whose existing Android VPN consent Activity is active.
    private var primaryAppVpnConsentOwner:PendingNovaPrivateApp?=null
    private val vpnPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        primaryAppVpnConsentOwner=null
        val expectedMode = hiddenVpnPermissionMode
        val wasHidden = vpnPermissionWasHidden
        hiddenVpnPermissionMode = null; vpnPermissionWasHidden = false
        if (wasHidden && (expectedMode != uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.VPN_ONLY ||
            !retained.hidden.selected || !retained.hidden.session.isUnlocked || route != Route.BROWSER ||
            getSharedPreferences("hidden-browser-v16", MODE_PRIVATE).getString("mode", null) != "VPN_ONLY")) return@registerForActivityResult
        if (!wasHidden && retained.hidden.selected) return@registerForActivityResult
        browserVpnPermissionRequired = result.resultCode != RESULT_OK
        if (result.resultCode == RESULT_OK) {
            // Backgrounding retired the old runtime. Its foreground replacement prepares this
            // same transport again; only a current authenticated VPN owner may connect here.
            if (!wasHidden || hiddenBrowserOwner?.mode == expectedMode) connectBrowserVpn()
        } else {
            browserVpnState = VpnConnectionState.FAILED
            if(wasHidden)hiddenBrowserOwner?.connectionPermissionDenied()
        }
    }
    private var pendingVpnImportAuthority: (() -> Boolean)? = null
    private val vpnProfileDocumentLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val current = pendingVpnImportAuthority.also { pendingVpnImportAuthority = null } ?: return@registerForActivityResult
        if (uri == null || !current() || BuildConfig.NOVAOS_TEST_EDITION) return@registerForActivityResult
        val key = sessionKey?.copyOf() ?: return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val result = try {
                runCatching {
                    check(current())
                    val text = contentResolver.openInputStream(uri)?.use { uk.co.traynor.privategallery.core.vpn.readBoundedVpnConfiguration(it) }
                        ?: error("Unable to read selected profile")
                    val repository = VpnProfileRepository(File(filesDir, "vpn-profiles"), key)
                    val name=uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                        ?.filter{!it.isISOControl()}?.take(128)?.takeIf{it.isNotBlank()} ?: "WireGuard profile"
                    repository.importAndSelectValidated(name, text, packageName, current)
                }
            } finally { key.fill(0) }
            withContext(Dispatchers.Main) {
                if (!current()) return@withContext
                val outcome=result.getOrNull()
                if (outcome is uk.co.traynor.privategallery.core.vpn.VpnProfileImportResult.Accepted) {
                    // Retire the previous browser runtime only after the encrypted selection commits.
                    browserWebView?.stopLoading()
                    browserVpnController.onLock()
                    browserVpnController.select(outcome.profile)
                    browserVpnState=browserVpnController.state
                    vpnProfileStatus="WireGuard profile imported and selected. Connect to verify the peer."
                } else vpnProfileStatus="Profile not imported. Previous profile retained."
                refreshVpnProfiles()
            }
        }
    }

    private val novaFilesPickerTicket get() = retained.novaFilesPickerTicket
    private val novaFilesFolderPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        novaFilesPickerTicket.accept(it)
    }
    private var launcherEntry by mutableStateOf<String?>(null)
    private var pendingCoreApp by mutableStateOf<NovaCoreApp?>(null)
    private var pendingNovaPrimary by mutableStateOf<uk.co.traynor.privategallery.novaos2.NovaPrimaryContent?>(null)
    private var standalonePrimaryVaultChrome by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        enterPrivateWorkspaceFromLauncher(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_LAUNCHER_ENTRY, launcherEntry?.takeUnless(uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation::identifies))
        outState.putString(STATE_CORE_APP_ENTRY, pendingCoreApp?.name)
        outState.putBoolean(STATE_STANDALONE_VAULT_CHROME, standalonePrimaryVaultChrome)
    }

    private fun enterPrivateWorkspaceFromLauncher(request: Intent) {
        val action = request.action
        val coreApp = coreAppForAction(action)
        val novaPrimary = uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation.identifies(action)
        if (coreApp == null && action != ACTION_OPEN_PRIVATE_WORKSPACE &&
            action != ACTION_OPEN_PRIMARY_GALLERY && intelligenceTabForLauncherAction(action) == null &&
            action != ACTION_OPEN_NOVA_UPDATES && !novaPrimary) return
        // Consume the one-shot request. Only the caller's explicit destination is supported.
        setIntent(Intent(this, MainActivity::class.java))
        if (request.data != null || request.extras?.isEmpty == false || request.clipData != null ||
            request.selector != null || !request.categories.isNullOrEmpty()
        ) {
            retireWorkspaceForLauncherEntry()
            finish()
            return
        }
        val primaryContent = if (novaPrimary) {
            uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation.take(action) ?: return
        } else null
        // A new Android task must not reuse authentication from any existing workspace owner.
        for (owner in workspaceActivities.toList()) owner.retireWorkspaceForLauncherEntry()
        launcherEntry = action
        pendingCoreApp = coreApp
        pendingNovaPrimary = primaryContent
        standalonePrimaryVaultChrome = action == ACTION_OPEN_PRIMARY_GALLERY
        if (route == Route.LOCK) requestNovaCredentials()
    }

    private fun retireWorkspaceForLauncherEntry() {
        pendingCoreApp = null
        pendingNovaPrimary = null
        standalonePrimaryVaultChrome = false
        if (session.isUnlocked || sessionKey != null || retained.hidden.session.isUnlocked || retained.hidden.selected) {
            panicCoverPending = true
            coverSensitiveContent()
            lock()
            clearExternalEdit()
        }
        retained.route = if (keys.isConfigured) Route.LOCK else Route.SETUP
        route = retained.route
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        uk.co.traynor.privategallery.core.evidence.EvidenceStagingCleanup.cleanOnce(applicationContext)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setRecentsScreenshotEnabled(false)
        // Recreated external workflows must obtain fresh vault authentication; no old result owner survives.
        if(savedInstanceState!=null && (externalRecoveryStore(false).ids().isNotEmpty()||externalRecoveryStore(true).ids().isNotEmpty())) {
            retained.key?.fill(0);retained.key=null;retained.session.lock();retained.hidden.leave();retained.route=Route.LOCK
        }
        clearBrowserUploadCopies()
        File(cacheDir, "browser-video").deleteRecursively()
        File(cacheDir, "hidden-download-validation").deleteRecursively() // interrupted plaintext exports only
        ContextCompat.registerReceiver(this, screenOffReceiver, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        uk.co.traynor.privategallery.core.editor.AiProviderRegistry.initialize(applicationContext)
        if (BuildConfig.ACCEPTANCE_BROWSER_DIAGNOSTICS) {
            BrowserV2FatalCrashCapture.install(applicationContext)
        }
        keys = PinVaultKeyStore(this)
        biometrics = BiometricVaultKeyStore(this)
        recoveryKeys = RecoveryVaultKeyStore(this)
        biometricAvailable = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        appSettings = getSharedPreferences("private-gallery-settings", MODE_PRIVATE)
        if(!appSettings.contains("home-existing-install"))check(appSettings.edit().putBoolean("home-existing-install",keys.isConfigured).commit())
        // A configured forget-on-lock policy also covers process death before a pending marker reached disk.
        if(privateAppProfileClearPending() || appSettings.getBoolean("browser-clear-data-on-lock",false)) {
            privateAppProfileClearBarrier.begin()
            resumePrivateAppProfileClear()
        }
        autoLockTimeout = AutoLockPreference.decode(appSettings.getString("auto-lock-timeout", null))
        appTheme = ThemePreference.decode(appSettings.getString("app-theme", null))
        allowScreenshots = screenPrivacy.isAllowed
        screenshotPreferenceObservation = screenPrivacy.observe {
            allowScreenshots = screenPrivacy.isAllowed
            if (!allowScreenshots) applyScreenPrivacy()
        }
        hideContent = uk.co.traynor.privategallery.core.security.HideContentPolicy.decode(
            appSettings.contains("hide-content"), runCatching { appSettings.getString("hide-content", null) }.getOrNull())
        hideGate = hideContent
        secretDiscovered = appSettings.getBoolean("secret-discovered", false)
        updateLastChecked = appSettings.getString("update-last-checked", null) ?: "Never"
        browserSearchEngine = BrowserSearchEngine.decode(appSettings.getString("browser-search-engine", null))
        clearBrowserDataOnLock = appSettings.getBoolean("browser-clear-data-on-lock", false)
        browserSaveHistory = appSettings.getBoolean("browser-save-history", false)
        browserV2Session.contentBlocker.enabled = appSettings.getBoolean("browser-content-blocking", true)
        lifecycleScope.launch {
            val store = SanctuaryStore.get(applicationContext)
            store.current.collectLatest { session ->
                browserV2Session.enforceDestinationPolicy()
                if (session != null) {
                    delay(store.remainingMillis(session))
                    browserV2Session.enforceDestinationPolicy()
                }
            }
        }
        browserAutoConnectVpn = appSettings.getBoolean("browser-vpn-auto-connect", false)
        browserRequireVpn = appSettings.getBoolean("browser-vpn-required", false)
        wireGuardEngine.onStateChanged = { state ->
            runOnUiThread {
                onVpnStateObserved(state)
                browserWebView?.let { view ->
                    BrowserCallbackBindings.recordAcceptance(view, "VPN_STATE", mapOf("state" to state.name.lowercase()))
                    BrowserCallbackBindings.recordAcceptance(view, if (state == VpnConnectionState.CONNECTED) "VPN_GATE_OPEN" else "VPN_GATE_CLOSED")
                }
                if (browserRequireVpn && state != VpnConnectionState.CONNECTED) {
                    stopBrowserLoadingFor(BrowserWebViewLifecycleEvent.VPN_NOT_CONNECTED)
                }
            }
        }
        OwnedVpnTunnelRegistry.attach(wireGuardEngine)
        mediaAccessAvailable = hasDeviceMediaAccess()
        applyScreenPrivacy()
        session.setTimeout(autoLockTimeout)
        biometricEnabled = biometrics.isEnabled
        // A saved one-shot flag can survive process death while the old biometric prompt cannot.
        // Every new locked Activity gets one prompt; cancellation still leaves the PIN screen.
        if(savedInstanceState==null) automaticBiometricPromptAttempted = false
        if(retained.hidden.selected && !retained.hidden.session.isUnlocked)retained.hidden.leave()
        route = if ((session.isUnlocked && sessionKey != null) || (retained.hidden.selected && retained.hidden.session.isUnlocked)) retained.route else if (keys.isConfigured) Route.LOCK else Route.SETUP
        if (route == Route.RECOVERY_KEY_SETUP && pendingRecoveryKey == null) {
            sessionKey?.fill(0)
            sessionKey = null
            session.lock()
            route = Route.LOCK
        }
        workspaceActivities.add(this)
        launcherEntry = savedInstanceState?.getString(STATE_LAUNCHER_ENTRY)
            ?.takeIf { it == ACTION_OPEN_PRIVATE_WORKSPACE || it == ACTION_OPEN_PRIMARY_GALLERY || intelligenceTabForLauncherAction(it) != null || it == ACTION_OPEN_NOVA_UPDATES || coreAppForAction(it) != null }
        pendingCoreApp = coreAppForAction(launcherEntry)?.takeIf {
            savedInstanceState?.getString(STATE_CORE_APP_ENTRY) == it.name
        }
        standalonePrimaryVaultChrome = launcherEntry == ACTION_OPEN_PRIMARY_GALLERY &&
            savedInstanceState?.getBoolean(STATE_STANDALONE_VAULT_CHROME) == true
        enterPrivateWorkspaceFromLauncher(intent)
        setContent {
            PrivateGalleryTheme(selectedNativeTheme(), useSystemAppearanceMode = !nativeThemeUsesHidden()) {
                val browserUnderHome=primaryBrowserCoveredByNovaHome()
                val retainedBrowserCover=if(browserUnderHome) Modifier.graphicsLayer(alpha=0f).focusProperties {canFocus=false}.pointerInput(Unit) {
                    awaitPointerEventScope {while(true)awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach {it.consume()}}
                } else Modifier
                if(!displayPrivateHome() || browserUnderHome) WorkspaceNativeSurface(!browserUnderHome &&
                    route in setOf(Route.GALLERY, Route.VAULT, Route.FAVOURITE, Route.BROWSER, Route.SETTINGS) &&
                    evidenceOwner == null && vaultCamera == null) {
                    Box(Modifier.fillMaxSize().then(if(browserUnderHome || evidenceOwner!=null || vaultCamera!=null)Modifier.clearAndSetSemantics{}else Modifier).then(retainedBrowserCover)) {PrivateGalleryApp(route, ::createPin, ::unlock, ::changePin, ::recoverWithOfflineKey, ::finishRecoveryKeySetup, { route = Route.RECOVER }, { route = Route.LOCK }, ::lock, ::importSelected, ::moveSelected, ::loadItems, ::loadCollections, ::loadFavouriteCollection, ::createCollection, ::addItemsToCollection, ::removeItemsFromCollection, ::renameCollection, ::deleteCollection, ::loadCollectionItems, ::readForViewing, ::loadPreview, ::loadImageEdit, ::applyImageCrop, ::undoImageCrop, ::resetImageCrop, ::restore, ::delete, biometricEnabled, ::unlockWithBiometrics, ::enrollBiometrics, ::finishSetup, autoLockTimeout, selectedNativeTheme(), allowScreenshots, updateStatus, updateLastChecked, availableUpdate != null, mediaAccessAvailable, ::requestDeviceMediaAccess, ::deviceMediaPages, { deviceGallery.albums() }, ::loadDeviceThumbnail, ::openSettings, { openNonBrowser(Route.GALLERY); mediaAccessAvailable = hasDeviceMediaAccess() }, { openNonBrowser(Route.VAULT) }, { openNonBrowser(Route.FAVOURITE) }, ::openBrowser, ::applyAutoLockTimeout, ::applyTheme, ::applyAllowScreenshots, ::applyBrowserSearchEngine, ::applyClearBrowserDataOnLock, ::clearBrowserData, browserSearchEngine, clearBrowserDataOnLock, browserSaveHistory, ::applyBrowserSaveHistory, browserWebView, { view -> browserWebView = view }, { exit -> browserFullscreenExit = exit }, ::checkForUpdates, ::downloadUpdate, recoveryKeys.isConfigured, pendingRecoveryKey?.concatToString(), ::importBrowserSource, browserRequireVpn, browserVpnState == VpnConnectionState.CONNECTED, ::importWireGuardProfile, vpnProfileStatus, browserVpnState, browserAutoConnectVpn, ::applyBrowserAutoConnectVpn, ::applyBrowserRequireVpn, ::setFavouriteCollection, vpnProfiles, ::selectVpnProfile, ::removeVpnProfile, browserBookmarks, ::addBrowserBookmark, ::removeBrowserBookmark, browserV2Session, ::loadBrowserHistory, ::clearBrowserHistory, ::recordBrowserHistory, browserVpnPreparing, browserVpnPermissionRequired, ::requestBrowserVpnPermissionOrConnect, { item, bytes, cancelled, completed -> saveEditedCopy(item, bytes, cancelled, completed) }, ::readForEditing, { item, bytes, cancelled, completed -> saveEditedCopy(item, bytes, cancelled, completed, true) }, onReadVideoForViewing = ::readVideoForViewing, onOpenVideoSession = ::openVideoSession, onSaveAiCopy = { item, bytes, provenance, cancelled, completed -> saveEditedCopy(item, bytes, cancelled, completed, aiProvenance = provenance) }, onPrepareBrowserUpload = ::prepareBrowserUpload, onClearBrowserUpload = ::clearBrowserUploadCopies, hideContent = hideContent, secretDiscovered = secretDiscovered, onHideContentChanged = ::applyHideContent, onSecretDiscoveryChanged = ::applySecretDiscovery, onAuthenticateSensitive = ::authenticateSensitive, onCancelSensitiveAuthentication = ::cancelSensitiveAuthentication, onVerifySecretPin = ::verifySecretPin, onGenerateImage = ::generateVaultImage, onChooseBackupExport = { backupExportLauncher.launch("private-gallery-vault.pgvault") }, backupExportUri = backupExportUri, onCancelBackupExport = { backupExportUri = null }, onExportBackup = ::exportEncryptedBackup, backupStatus = backupStatus, onChooseBackupRestore = { backupRestoreLauncher.launch(arrayOf("application/octet-stream", "application/zip", "*/*")) }, backupRestoreUri = backupRestoreUri, onCancelBackupRestore = { backupRestoreUri = null }, onRestoreBackup = ::restoreEncryptedBackup, onLoadRecentlyDeleted = ::loadRecentlyDeleted, onMoveItemsToRecentlyDeleted = ::moveItemsToRecentlyDeleted, onChangeRecentlyDeleted = ::changeRecentlyDeleted, onRestoreSelectedVaultCopies = ::restoreSelectedVaultCopies, onLeaveHidden = ::leaveHiddenToDestination, hiddenState = retained.hidden, primaryAuthority = {session.isUnlocked && sessionKey != null}, onReturnToPrimary = ::returnToPrimaryVault, createPrimaryCopy = ::createPrimaryCopy, primaryGallerySelected = retained.primaryGallery, onGallerySourceSelected = ::selectGallerySource, onTransferToHidden = ::transferPrimaryToHidden, phoneMoveStatus = currentPhoneMoveStatus(), onCancelGalleryAuthentication = ::cancelGalleryAuthentication, onCapturePrimaryEditorAuthority = ::capturePrimaryEditorAuthority, onInvalidatePrimaryPresentation = ::invalidatePrimaryBrowserPresentation, onDirectHiddenUnlock = if (launcherEntry == null) ::unlockHiddenDirect else null)}
                }
                privateAppAuthentication?.let { uk.co.traynor.privategallery.ui.PrivateAppAuthentication(it) }
                HomePresentation()
                novaBackupOwner?.let { owner -> androidx.compose.runtime.key(owner) {uk.co.traynor.privategallery.home2.BackupHost(owner,activityResumed,onClose={if(novaBackupOwner===owner)novaBackupOwner=null},onSettingsRestored=::lockNovaSpace)} }
                novaWallpaperRequest?.let { request -> androidx.compose.runtime.key(request) {
                    uk.co.traynor.privategallery.home2.WallpaperEditorHost(request.owner,activityResumed,request.sourceId) {
                        if(novaWallpaperRequest===request)novaWallpaperRequest=null
                    }
                } }
                evidenceOwner?.let { owner -> androidx.compose.runtime.key(owner) {
                    WorkspaceNativeSurface(true, WorkspaceTab.APPS) {
                        uk.co.traynor.privategallery.ui.EvidenceLockerHost(owner,activityResumed) {
                            if(evidenceOwner===owner){closeEvidenceLocker();finishHomeFeature(uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.EVIDENCE_LOCKER)}
                        }
                    }
                } }
                ExternalEditingHost()
                vaultCamera?.let { camera -> uk.co.traynor.privategallery.ui.VaultCameraScreen(camera, onStopAndLock=::lock, onExit=::exitVaultCamera) }
                // Observe all policy inputs during composition; hand off only after it commits.
                val foregroundEpoch = previewConcealmentEpoch
                val foregroundFocus = privacyWindowRevision
                val resumed = activityResumed
                val neutralPanicReady = !panicCoverPending || route==Route.LOCK || route==Route.SETUP
                val captureAllowed = currentScreenshotPreference()
                androidx.compose.runtime.SideEffect {
                    applyScreenPrivacy(captureAllowed)
                    if(resumed && neutralPanicReady) privacyCompositionCommitted(foregroundEpoch,foregroundFocus)
                }
                val privacyPrefs = remember(panicPreferencesRevision) { uk.co.traynor.privategallery.ui.PrivacyShieldPreferences(this) }
                if (privacyPrefs.enabled && privacyPrefs.quickLock && (session.isUnlocked || retained.hidden.session.isUnlocked)) {
                    Box(Modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.BottomEnd) {
                        androidx.compose.material3.FilledTonalIconButton(onClick=::panicExit,modifier=Modifier.padding(end=16.dp,bottom=100.dp)) {
                            Icon(Icons.Default.Lock,"Quick Lock")
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                uk.co.traynor.privategallery.core.camera.CaptureCompletionEvents.revision.collect {
                    cameraRevision++
                    recoverVaultCamera(if(retained.hidden.selected)retained.hidden.session else null)
                }
            }
        }
        window.decorView.post(::triggerAutomaticBiometricPromptIfNeeded)
    }

    private var mainPresentationStarted=false
    private var mainPresentationStartedAt=0L
    private var stoppedPrivacyDelivered=false
    private val hiddenReturnHandler=android.os.Handler(android.os.Looper.getMainLooper())
    private var hiddenReturnDeadline:Runnable?=null
    private var pendingHiddenReturn:Pair<HiddenVpnPresentationAuthority,Long>?=null
    internal class HiddenVpnPresentationAuthority internal constructor(
        internal val primaryEpoch:Long,
        internal val hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession.Authentication,
        internal val generation:Long,
    ) {internal val delivered=java.util.concurrent.atomic.AtomicBoolean();internal val downloadsDelivered=java.util.concurrent.atomic.AtomicBoolean()}
    private var hiddenPresentationGeneration=0L
    private var pendingHiddenDownloads:HiddenVpnPresentationAuthority?=null
    /** A child return requests navigation only; it carries no media, URL or authentication. */
    internal fun requestHiddenBrowserDownloads(owner:HiddenVpnPresentationAuthority) {
        if(isDestroyed || owner.generation!=hiddenPresentationGeneration || !retained.hidden.selected || retained.hidden.destination!=Route.BROWSER ||
            !retained.hidden.session.isAuthenticationCurrent(owner.hidden) || !owner.downloadsDelivered.compareAndSet(false,true))return
        pendingHiddenDownloads=owner
        applyPendingHiddenDownloads()
    }
    private fun applyPendingHiddenDownloads() {
        if(!activityResumed)return
        val owner=pendingHiddenDownloads ?: return
        pendingHiddenDownloads=null
        if(isDestroyed || hideContent || route!=Route.BROWSER || owner.generation!=hiddenPresentationGeneration || !retained.hidden.selected || retained.hidden.destination!=Route.BROWSER ||
            !retained.hidden.session.isAuthenticationCurrent(owner.hidden))return
        retained.homeFeatureRoot="hidden-downloads";homeVisible=false
        retained.hidden.select(Route.VAULT)
        openNonBrowser(Route.VAULT)
    }
    internal fun captureHiddenVpnPresentationAuthority():HiddenVpnPresentationAuthority {
        check(hiddenHomeNetworkingAvailable){"Networking is unavailable in Hidden Space."}
        hiddenPresentationGeneration++
        return HiddenVpnPresentationAuthority(session.captureAuthenticationEpoch(),retained.hidden.session.authentication(),hiddenPresentationGeneration)
    }
    internal fun hiddenVpnBrowserPresentationEnded(reason:Int,stoppedAt:Long,owner:HiddenVpnPresentationAuthority) {
        if(isDestroyed || !owner.delivered.compareAndSet(false,true))return
        if(reason==uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnBrowserBroker.RETURN &&
            retained.hidden.selected && retained.hidden.session.isAuthenticationCurrent(owner.hidden)) {
            retained.homeFeatureRoot=null;homeVisible=true;homeRequestRevision++
        }
        val interactive=(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
        val screenOff=!interactive || reason==uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnBrowserBroker.SCREEN_OFF
        if(screenOff) {deliverOwnedHiddenBrowserLoss(owner,stoppedAt,true);return}
        if(mainPresentationStarted) {
            // onStart may already have checked expiry before the child's Binder callback arrived.
            // Assess the original loss now, without putting the active Main back into background.
            if(reason!=uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnBrowserBroker.RETURN ||
                mainPresentationStartedAt-stoppedAt>750)
                deliverOwnedHiddenBrowserLoss(owner,stoppedAt,false)
            return
        }
        if(reason==uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnBrowserBroker.RETURN) {
            hiddenReturnDeadline?.let(hiddenReturnHandler::removeCallbacks)
            pendingHiddenReturn=owner to stoppedAt
            val task=Runnable {hiddenReturnDeadline=null;applyPendingHiddenReturn()}
            hiddenReturnDeadline=task;hiddenReturnHandler.postDelayed(task,750)
        } else deliverOwnedHiddenBrowserLoss(owner,stoppedAt,false)
    }
    // A queued timeout may run after onStart. Keep the original event until foreground
    // admission evaluates it; cancelling a Runnable must never erase its lock deadline.
    internal fun applyPendingHiddenReturn() {
        val pending=pendingHiddenReturn ?: return
        pendingHiddenReturn=null
        if(!isDestroyed && (!mainPresentationStarted || mainPresentationStartedAt-pending.second>750))
            deliverOwnedHiddenBrowserLoss(pending.first,pending.second,false)
    }
    private fun deliverOwnedHiddenBrowserLoss(owner:HiddenVpnPresentationAuthority,stoppedAt:Long,screenOff:Boolean) {
        val now=android.os.SystemClock.elapsedRealtime()
        val at=stoppedAt.coerceIn(0,now)
        val hidden=retained.hidden.session
        val primaryCurrent=session.isAuthenticationCurrent(owner.primaryEpoch)
        val hiddenCurrent=hidden.isAuthenticationCurrent(owner.hidden)
        if(!primaryCurrent && !hiddenCurrent)return
        val primaryExpired:Boolean
        val hiddenExpired:Boolean
        if(mainPresentationStarted) {
            val foregroundAt=mainPresentationStartedAt.coerceIn(at,now)
            primaryExpired=primaryCurrent && session.expireForegroundGap(owner.primaryEpoch,at,foregroundAt,screenOff)
            hiddenExpired=hiddenCurrent && hidden.expireForegroundGap(owner.hidden,uk.co.traynor.privategallery.ui.HiddenPreferences(applicationContext).timeout.milliseconds,at,foregroundAt,screenOff)
        } else {
            cleanupStoppedPresentation()
            if(primaryCurrent)session.onActivityStopped(at,false,!screenOff)
            if(hiddenCurrent) {
                if(screenOff)hidden.lock()
                else hidden.onBackgroundAt(uk.co.traynor.privategallery.ui.HiddenPreferences(applicationContext).timeout.milliseconds,at)
            }
            primaryExpired=primaryCurrent && !session.isUnlocked
            hiddenExpired=hiddenCurrent && !hidden.isUnlocked
        }
        if(hiddenExpired) {
            retained.clearNovaNavigation()
            retained.hidden.authenticated=false;retained.hidden.visible=false
            hiddenBrowserOwner?.close();automaticBiometricPromptAttempted=false
        }
        if(primaryExpired)lockPrimary(revokeHidden=false)
        else if(!mainPresentationStarted && primaryCurrent)scheduleOwnedVpnDisconnect()
    }
    private fun cleanupStoppedPresentation() {
        evidenceOwner?.retirePresentations()
        biometricAttempts.lock();activeBiometricPrompt?.cancelAuthentication();activeBiometricPrompt=null
        revokePhoneTransfers()
        primaryCopyAccess?.close(); primaryCopyAccess = null
        cancelSensitiveAuthentication()
        clearBrowserUploadCopies()
    }
    private fun deliverStoppedPrivacy(stoppedAt:Long,interactive:Boolean) {
        if(stoppedPrivacyDelivered && interactive)return
        stoppedPrivacyDelivered=true
        val hiddenWasAuthenticated=retained.hidden.session.isUnlocked
        cleanupStoppedPresentation()
        hiddenBrowserOwner?.close()
        browserWebView?.let {BrowserCallbackBindings.recordAcceptance(it,"WEBVIEW_LIFECYCLE",mapOf("reason" to "app_background"))}
        retained.route=route
        val at=stoppedAt.coerceIn(0,android.os.SystemClock.elapsedRealtime())
        session.onActivityStopped(at,false,interactive)
        retained.hidden.session.onBackgroundAt(uk.co.traynor.privategallery.ui.HiddenPreferences(applicationContext).timeout.milliseconds,at)
        if(hiddenWasAuthenticated && !retained.hidden.session.isUnlocked)automaticBiometricPromptAttempted=false
        if(!interactive)lockPrimary(revokeHidden=true)
        else if(!session.isUnlocked)lockPrimary(revokeHidden=false)
        else scheduleOwnedVpnDisconnect()
    }
    override fun onStop() {
        if(novaPrivateAppLaunch!=null && novaPrivateAppLaunch!==primaryAppVpnConsentOwner) {
            cancelPendingNovaPrivateApp()
            // Background cancellation must resume at safe Home, never at an unrelated browser tab.
            homeVisible=true;homeRequestRevision++
        }
        // Retain only feature navigation across Fold/rotation recreation. Authentication
        // remains in the retained session and is checked again by onCreate.
        if (isChangingConfigurations) retained.route = when (route) {
            Route.GALLERY, Route.VAULT, Route.FAVOURITE, Route.BROWSER, Route.SETTINGS -> route
            else -> if (keys.isConfigured) Route.LOCK else Route.SETUP
        }
        trashExpiryTimer?.cancel();trashExpiryTimer=null
        // Browser UI may be detached during an in-app native destination. Activity Stop still owns media suspension.
        browserV2Session.pauseForBackground()
        mainPresentationStarted=false
        coverSensitiveContent()
        cleanupStoppedPresentation()
        super.onStop()
        val interactive=(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
        if(hiddenBrowserOwner?.interactiveActivityActive==true && interactive)return
        if(isChangingConfigurations && interactive)return
        deliverStoppedPrivacy(android.os.SystemClock.elapsedRealtime(),interactive)
    }

    override fun onStart() {
        mainPresentationStarted=true;mainPresentationStartedAt=android.os.SystemClock.elapsedRealtime();stoppedPrivacyDelivered=false
        applyPendingHiddenReturn()
        hiddenReturnDeadline?.let(hiddenReturnHandler::removeCallbacks);hiddenReturnDeadline=null
        uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnStorageCleanup.cleanAsync(applicationContext)
        runCatching {uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnStorageCleanup.schedule(applicationContext)}
        uk.co.traynor.privategallery.ui.cleanupShareCopies(this)
        uk.co.traynor.privategallery.core.media.ExternalEditLease.cleanup(java.io.File(cacheDir,"external-edit"),System.currentTimeMillis())
        super.onStart()
        lifecycleScope.launch(Dispatchers.IO){runCatching {uk.co.traynor.privategallery.core.media.ExternalPhotoExport.reconcile(applicationContext)}}
        uk.co.traynor.privategallery.core.vault.RecentlyDeletedExpiryJob.register(this)
        trashExpiryTimer?.cancel()
        trashExpiryTimer=lifecycleScope.launch {
            while(true){kotlinx.coroutines.delay(60_000);reconcileTrashExpiry()}
        }
        browserWebView?.let { BrowserCallbackBindings.recordAcceptance(it, "WEBVIEW_LIFECYCLE", mapOf("reason" to "app_foreground")) }
        // Binder may have recorded child loss before its Main-thread callback could run.
        // Apply that deadline while the privacy cover is still in place.
        hiddenBrowserOwner?.deliverPendingPresentationLoss()
        retained.hidden.session.onForeground()
        val wasUnlocked = session.isUnlocked
        session.onForegrounded(android.os.SystemClock.elapsedRealtime())
        if (retained.hidden.selected && !retained.hidden.session.isUnlocked) {
            automaticBiometricPromptAttempted = false
            retained.hidden.leave()
            retained.afterAuthentication = Route.VAULT
            lockPrimary(revokeHidden = false)
        }
        if (!session.isUnlocked && keys.isConfigured && !retained.hidden.session.isUnlocked) {
            if (wasUnlocked) automaticBiometricPromptAttempted = false
            if (launcherEntry != null && route == Route.LOCK && sessionKey == null) {
                if (!novaCredentialsRequested) requestNovaCredentials()
                else triggerAutomaticBiometricPromptIfNeeded()
            } else {
                lockPrimary(revokeHidden = false)
                triggerAutomaticBiometricPromptIfNeeded()
            }
        } else if (route == Route.BROWSER && !retained.hidden.selected) {
            // Returning to the still-visible Browser is a Browser re-entry: retain a valid owned
            // tunnel during the grace period and cancel the pending teardown.
            browserVpnDisconnectJob?.cancel()
            browserVpnState = browserVpnController.enterBrowser(
                browserAutoConnectVpn && !browserVpnPermissionRequired &&
                    browserVpnController.state !in setOf(VpnConnectionState.CONNECTING, VpnConnectionState.RECONNECTING),
                browserRequireVpn,
                System.currentTimeMillis(),
            )
        }
    }

    override fun onDestroy() {
        workspaceActivities.remove(this)
        screenshotPreferenceObservation?.close()
        screenshotPreferenceObservation = null
        novaBlackScreenController?.close();novaBlackScreenController=null
        novaWallpaperRequest?.owner?.close();novaWallpaperRequest=null
        ownedPanicWindows.entries.toList().forEach {(window,binding)->if(window.callback===binding.callback)window.callback=binding.original}
        ownedPanicWindows.clear()
        closeEvidenceLocker()
        pendingHiddenReturn=null
        pendingHiddenDownloads=null
        hiddenReturnDeadline?.let(hiddenReturnHandler::removeCallbacks);hiddenReturnDeadline=null
        mediaPermissionContract.close()
        retireDeviceThumbnails()
        privacyWindows.close()
        biometricAttempts.lock();activeBiometricPrompt?.cancelAuthentication();activeBiometricPrompt=null
        closeVaultCamera()
        hiddenBrowserOwner?.close()
        primaryCopyAccess?.close(); primaryCopyAccess = null
        unregisterReceiver(screenOffReceiver)
        previewJobs.toList().forEach { it.cancel() }
        previewMemory.snapshot().values.forEach { if (it.isMutable && !it.isRecycled) it.eraseColor(android.graphics.Color.TRANSPARENT) }
        previewMemory.evictAll()
        previewKeys.clear()
        browserWebView?.let { BrowserCallbackBindings.recordAcceptance(it, "WEBVIEW_DESTROY_REQUESTED", mapOf("reason" to "explicit_cleanup")) }
        if (isFinishing && !isChangingConfigurations) {
            browserVpnDisconnectJob?.cancel()
            browserVpnController.onTaskRemoved()?.let { browserVpnState = it }
        }
        browserWebView?.apply {
            stopLoading()
            destroy()
        }
        browserWebView?.let { BrowserCallbackBindings.recordAcceptance(it, "WEBVIEW_DESTROYED", mapOf("reason" to "explicit_cleanup")) }
        browserWebView = null
        browserV2Session.destroyAll()
        pendingRecoveryKey?.fill('\u0000')
        pendingRecoveryKey = null
        if (!isChangingConfigurations) { retained.hidden.leave(); sessionKey?.fill(0); sessionKey = null; session.lock() }
        super.onDestroy()
    }

    private fun createPin(pin: CharArray): Result<Unit> = runCatching {
        sessionKey?.fill(0)
        sessionKey = keys.create(pin)
        session.unlock()
        val recoveryReady = prepareRecoveryKeyIfNeeded()
        reconcileAfterUnlock()
        route = if (recoveryReady) Route.RECOVERY_KEY_SETUP else if (biometricAvailable) Route.BIOMETRIC_SETUP else Route.VAULT
    }

    private fun exportEncryptedBackup(recoveryKey: CharArray) {
        val uri = backupExportUri ?: run { recoveryKey.fill('\u0000'); return }
        backupExportUri = null
        val allowed = capturePrimaryEditorAuthority()
        val key = sessionKey?.copyOf() ?: run { recoveryKey.fill('\u0000'); backupStatus = "Unlock Vault before exporting."; return }
        if (!allowed()) { key.fill(0); recoveryKey.fill('\u0000'); return }
        backupStatus = "Verifying and exporting encrypted Vault…"
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val exportJob = coroutineContext[Job]
                val result = runCatching {
                    check(allowed())
                    val envelope = recoveryKeys.exportEnvelope()
                    checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { output ->
                        AndroidVaultRepository(applicationContext, key,
                            { commit -> synchronized(phoneTransferGate) { check(allowed()); commit() } },
                            allowed).exportBackup(recoveryKey, envelope, output, progress = { done, total ->
                            check(allowed()) { "Vault locked during export" }
                            runOnUiThread { if (allowed()) backupStatus = "Exporting encrypted Vault · $done/$total files" }
                        }, cancelled = { !allowed() || exportJob?.isActive != true })
                    }
                }
                runOnUiThread {
                    if (allowed()) backupStatus = if (result.isSuccess)
                        "Encrypted Vault backup saved. Keep your offline recovery key separately."
                    else "Backup did not finish. Delete the incomplete document and try again."
                }
            } finally { key.fill(0); recoveryKey.fill('\u0000') }
        }.invokeOnCompletion { key.fill(0); recoveryKey.fill('\u0000') }
    }

    private fun restoreEncryptedBackup(recoveryKey: CharArray, pin: CharArray, completed: (Boolean) -> Unit) {
        val uri = backupRestoreUri ?: run { recoveryKey.fill('\u0000'); pin.fill('\u0000'); completed(false); return }
        val generation = phoneTransferGeneration
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                check(route == Route.SETUP && !keys.isConfigured && phoneTransferGeneration == generation)
                checkNotNull(contentResolver.openInputStream(uri)) { "Cannot open backup" }.use { input ->
                    AndroidVaultRepository.restoreBackup(applicationContext, input, recoveryKey, pin, keys, recoveryKeys)
                }
            }
            recoveryKey.fill('\u0000'); pin.fill('\u0000')
            runOnUiThread {
                result.onSuccess { restored ->
                    if (route != Route.SETUP || phoneTransferGeneration != generation) {
                        restored.fill(0)
                        return@onSuccess
                    }
                    sessionKey?.fill(0)
                    sessionKey = restored
                    session.unlock()
                    route = Route.VAULT
                    backupRestoreUri = null
                    completed(true)
                }.onFailure { completed(false) }
            }
        }
    }

    private fun unlock(pin: CharArray): Result<Unit> = runCatching {
        val key = keys.unlock(pin)
        // Explicit fresh Primary-source auth keeps only the already-authorized Hidden transfer scope.
        if (!(retained.hidden.session.isUnlocked && (!retained.hidden.selected || retained.primaryGallery))) retained.hidden.leave()
        sessionKey?.fill(0)
        sessionKey = key
        session.unlock()
        reconcileAfterUnlock()
        finishPrimaryAuthenticationRoute()
    }

    private fun finishPrimaryAuthenticationRoute() {
        if (intelligenceTabForLauncherAction(launcherEntry) != null || pendingNovaPrimary != null) {
            retained.hidden.leave()
            retained.primaryGallery = false
            retained.afterAuthentication = Route.VAULT
            homeVisible = true
        }
        if (launcherEntry == ACTION_OPEN_PRIMARY_GALLERY || launcherEntry == ACTION_OPEN_NOVA_UPDATES) {
            retained.hidden.leave()
            retained.primaryGallery = false
            retained.afterAuthentication = if (launcherEntry == ACTION_OPEN_NOVA_UPDATES) Route.SETTINGS else Route.VAULT
            homePrimaryAuthentication = session.captureAuthenticationEpoch()
            homeVisible = false
        }
        route = if (prepareRecoveryKeyIfNeeded()) Route.RECOVERY_KEY_SETUP else retained.afterAuthentication
    }

    /** Explicit discreet entry checks only Hidden's independent credential; never provisions it. */
    private fun unlockHiddenDirect(pin: CharArray): Result<Unit> = runCatching {
        check(BuildConfig.HIDDEN_ENABLED && route == Route.LOCK && launcherEntry == null)
        val hidden = retained.hidden
        val store = uk.co.traynor.privategallery.core.hidden.HiddenCredentialStore(applicationContext)
        check(store.isConfigured)
        val attempt = hidden.session.beginAuthentication()
        try {
            val key = store.unlock(pin)
            check(hidden.session.complete(attempt, key))
            // Revoke Primary, pending biometric results, renderers and operations before presentation.
            hidden.select(Route.VAULT)
            lockPrimary(revokeHidden = false)
            retained.primaryGallery = false
            retained.afterAuthentication = Route.VAULT
            hidden.authenticated = true
            route = Route.VAULT
        } catch (failure: Exception) {
            hidden.session.rejectAuthentication(attempt)
            throw failure
        }
    }.also { pin.fill('\u0000') }

    private fun recoverWithOfflineKey(recoveryKey: CharArray, newPin: CharArray): Result<Unit> = runCatching {
        require(newPin.size >= 6) { "PIN must be at least six digits" }
        val recovered = recoveryKeys.unlock(recoveryKey)
        try {
            keys.replacePinForRecoveredVault(newPin, recovered)
            biometrics.disable()
            biometricEnabled = false
            sessionKey?.fill(0)
            sessionKey = recovered.copyOf()
            session.unlock()
            reconcileAfterUnlock()
            route = Route.VAULT
        } finally {
            recovered.fill(0)
        }
    }

    private fun changePin(currentPin: CharArray, newPin: CharArray): Result<Unit> = runCatching {
        require(newPin.size >= 6) { "PIN must be at least six digits" }
        keys.changePin(currentPin, newPin)
    }

    private fun lock() = lockPrimary(revokeHidden = true)

    private fun lockPrimary(revokeHidden: Boolean) {
        homeCustomisationRequested = false
        privacyWindows.protect()
        pendingNovaPrimary = null
        if (uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation.identifies(launcherEntry)) {
            launcherEntry = ACTION_OPEN_PRIVATE_WORKSPACE
        }
        dismissNovaBlackScreen()
        cancelPendingNovaPrivateApp()
        novaRecentsRequested=0
        novaCredentialsRequested=false
        if(revokeHidden || !retained.hidden.selected) {homeVisible=false;retained.homeFeatureRoot=null}
        retained.clearNovaNavigation()
        if(revokeHidden || evidenceOwner?.owner==uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.PRIMARY)closeEvidenceLocker()
        privateAppAuthentication?.done?.invoke(false)
        privateAppAuthentication=null
        val authenticatedEntry=sessionKey!=null || session.isUnlocked || (revokeHidden && retained.hidden.session.isUnlocked)
        val closingCamera=vaultCamera!=null
        closeVaultCamera()
        hiddenBrowserOwner?.close()
        revokePhoneTransfers()
        primaryCopyAccess?.close(); primaryCopyAccess = null
        if (revokeHidden) retained.hidden.leave()
        browserPresentationGeneration++
        generationJobs.toList().forEach { it.cancel() }
        biometricAttempts.lock()
        activeBiometricPrompt?.cancelAuthentication()
        activeBiometricPrompt = null
        cancelSensitiveAuthentication()
        clearBrowserUploadCopies()
        File(cacheDir, "browser-video").deleteRecursively()
        File(cacheDir, "hidden-download-validation").deleteRecursively()
        browserFullscreenExit?.invoke()
        browserFullscreenExit = null
        stopBrowserLoadingFor(BrowserWebViewLifecycleEvent.LOCKED)
        browserWebView?.let { BrowserCallbackBindings.recordAcceptance(it, "WEBVIEW_LIFECYCLE", mapOf("reason" to "lock")) }
        browserVpnDisconnectJob?.cancel()
        browserVpnController.onLock()
        browserVpnState = browserVpnController.state
        // Lock ends active renderer lifetime; only non-content tab metadata remains in memory.
        browserV2Session.destroyAll()
        if (BrowserNavigationPolicy.clearDataOnLock(clearBrowserDataOnLock) && !privateAppProfileClearPending()) {
            if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA)) {
                // Normal clear-on-lock uses the same durable completion gate as an explicit profile reset.
                val pendingPersisted=appSettings.edit().putBoolean("private-app-profile-clear-pending",true).commit()
                if(!pendingPersisted) {
                    // Lock must finish even on storage failure. Startup also retries from the durable clear-on-lock preference.
                    privateAppProfileClearBarrier.begin()
                    android.util.Log.w("PrivateGalleryBrowser","Profile clear marker unavailable; browser remains gated")
                }
                browserWebView?.destroy();browserWebView=null
                clearBrowserHistory {}
                resumePrivateAppProfileClear()
            } else clearBrowserData()
        }
        session.lock()
        previewJobs.toList().forEach { it.cancel() }
        previewMemory.snapshot().values.forEach { if (it.isMutable && !it.isRecycled) it.eraseColor(android.graphics.Color.TRANSPARENT) }
        previewMemory.evictAll()
        previewKeys.clear()
        sessionKey?.fill(0)
        sessionKey = null
        pendingRecoveryKey?.fill('\u0000')
        pendingRecoveryKey = null
        automaticBiometricPromptAttempted = BiometricPromptPolicy.attemptedAfterLock(automaticBiometricPromptAttempted,authenticatedEntry || closingCamera)
        if (::keys.isInitialized && (keys.isConfigured || closingCamera) && !(retained.hidden.selected && retained.hidden.session.isUnlocked)) {
            if (revokeHidden || !retained.hidden.session.isUnlocked) retained.hidden.leave()
            retained.afterAuthentication = Route.VAULT
            route = if(keys.isConfigured) Route.LOCK else Route.SETUP
        }
    }

    private var trashExpiryTimer:Job?=null
    internal fun reconcileTrashExpiry(recover:Boolean=false,done:()->Unit={}) {
        if(isFinishing || isDestroyed || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || hideContent){done();return}
        val owner=sessionKey
        val generation=phoneTransferGeneration
        val primaryKey=owner?.takeIf {session.isUnlocked}?.copyOf()
        val hidden=retained.hidden.session
        val hiddenRepo=if(hidden.isUnlocked)runCatching {uk.co.traynor.privategallery.core.hidden.HiddenRepository(applicationContext,hidden)}.getOrNull() else null
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if(primaryKey!=null)runCatching {synchronized(previewCacheLock){val repo=AndroidVaultRepository(applicationContext,primaryKey,{commit ->synchronized(phoneTransferGate){
                    check(sessionKey===owner && session.isUnlocked && !hideContent && phoneTransferGeneration==generation)
                    commit()
                }},{sessionKey===owner && session.isUnlocked && !hideContent && phoneTransferGeneration==generation})
                    expirePrimaryTrash(repo,recover)
                }}
                if(!hideContent)runCatching {if(recover)hiddenRepo?.reconcile() else hiddenRepo?.deleteExpiredRecentlyDeleted()}
            } finally {primaryKey?.fill(0);runOnUiThread {done()}}
        }.invokeOnCompletion {primaryKey?.fill(0)}
    }

    /** Cleans interrupted ciphertext and never attempts to delete a source item. */
    private fun reconcileAfterUnlock() {
        reconcileTrashExpiry(recover=true) {if(!hideContent)restoreBrowserPresentation()}
    }

    private fun saveBrowserSessionMetadata(snapshot: uk.co.traynor.privategallery.core.browser.v2.BrowserSessionSnapshot) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                uk.co.traynor.privategallery.core.browser.v2.EncryptedBrowserSessionStore(File(filesDir, "browser-session"), key).save(snapshot)
            } catch (failure: Exception) {
                // Restore metadata is best-effort. Keep the in-memory Browser session alive and
                // surface only a privacy-safe failure category in acceptance diagnostics.
                runOnUiThread {
                    browserV2Session.recordAcceptanceUiEvent(
                        "BROWSER_SESSION_SAVE_FAILED",
                        mapOf("type" to failure.javaClass.simpleName.take(80)),
                    )
                }
            }
            finally { key.fill(0) }
        }
    }

    private fun addBrowserBookmark(title: String, url: String, onComplete: (String) -> Unit) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { EncryptedBookmarkStore(File(filesDir, "browser-bookmarks"), key).add(title, url) }
            val bookmarks = runCatching { EncryptedBookmarkStore(File(filesDir, "browser-bookmarks"), key).list() }.getOrDefault(emptyList())
            key.fill(0)
            runOnUiThread { browserBookmarks = bookmarks; onComplete(if (result.isSuccess) "Bookmark saved." else "This page cannot be bookmarked.") }
        }
    }

    private fun removeBrowserBookmark(id: String) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { EncryptedBookmarkStore(File(filesDir, "browser-bookmarks"), key).remove(id) }
            val bookmarks = runCatching { EncryptedBookmarkStore(File(filesDir, "browser-bookmarks"), key).list() }.getOrDefault(emptyList())
            key.fill(0)
            runOnUiThread { browserBookmarks = bookmarks }
        }
    }

    internal fun privateAppConnectionLabel():String = when {
        browserVpnState==VpnConnectionState.CONNECTED -> "Nova Space · VPN connected"
        browserRequireVpn -> "Nova Space · VPN required"
        else -> "Nova Space · VPN not required"
    }

    private var privateAppAuthentication by mutableStateOf<uk.co.traynor.privategallery.ui.PrivateAppAuthenticationRequest?>(null)
    private val privateAppPinAttemptAt=java.util.concurrent.atomic.AtomicLong(-1L)
    private fun requestPrivateAppAuthentication(current:()->Boolean,completed:(Boolean)->Unit) {
        check(current())
        privateAppAuthentication?.done?.invoke(false)
        val tab=browserV2Session.tabs.activeTab.id
        val document=browserV2Session.permissionDocumentRevision()
        val requestCurrent={current() && browserV2Session.tabs.activeTab.id==tab && browserV2Session.permissionDocumentRevision()==document && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
        lateinit var request:uk.co.traynor.privategallery.ui.PrivateAppAuthenticationRequest
        request=uk.co.traynor.privategallery.ui.PrivateAppAuthenticationRequest(false,requestCurrent,
            {pin ->
                try {
                    val now=android.os.SystemClock.elapsedRealtime();val previous=privateAppPinAttemptAt.get()
                    current() && (previous<0 || now-previous>=1_000) && privateAppPinAttemptAt.compareAndSet(previous,now) && verifySecretPin(pin) && current()
                } finally {pin.fill('\u0000')}
            },{accepted ->
                if(privateAppAuthentication===request) {
                    privateAppAuthentication=null
                    val valid=accepted && requestCurrent()
                    if(!valid) {cancelPendingNovaPrivateApp();returnPrivateHome()}
                    completed(valid)
                }
            })
        privateAppAuthentication=request
    }
    private var privateAppProfileClearRevision by mutableIntStateOf(0)
    private fun privateAppProfileClearPending():Boolean {
        privateAppProfileClearRevision // Completion invalidates Compose's blocked browser surface.
        return privateAppProfileClearBarrier.pending() || appSettings.getBoolean("private-app-profile-clear-pending",false)
    }
    internal fun privateAppProfileClearStatus():String? {
        if(!privateAppProfileClearPending())return null
        return if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))
            "Shared browser data is being cleared. Browsing stays blocked until clearing finishes. If this persists, close and reopen NovaOS to retry."
        else "Browsing is blocked because shared profile clearing is required. Update Android System WebView, then reopen NovaOS to complete clearing."
    }
    private fun resumePrivateAppProfileClear() {
        if(!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))return
        val ticket=privateAppProfileClearBarrier.begin()
        // Includes all default-profile cookies, caches and site storage. No new renderer is permitted until completion.
        runCatching {androidx.webkit.WebStorageCompat.deleteBrowsingData(WebStorage.getInstance()) {
            runCatching {privateAppProfileClearBarrier.complete(ticket) {
                check(appSettings.edit().putBoolean("private-app-profile-clear-pending",false).commit())
            }}
            privateAppProfileClearRevision++
        }} // Failure deliberately retains the persisted barrier; next process/start retries.
    }
    private fun clearPrivateAppsSharedProfile() {
        check(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))
        check(appSettings.edit().putBoolean("private-app-profile-clear-pending",true).commit())
        clearBrowserUploadCopies()
        browserV2Session.clearWebData()
        browserV2Session.destroyAll()
        browserV2Session.restoreMetadata(uk.co.traynor.privategallery.core.browser.v2.BrowserSessionSnapshot(emptyList(),null))
        browserWebView?.destroy();browserWebView=null
        lock()
        resumePrivateAppProfileClear()
    }

    internal val hiddenHomeNetworkingAvailable: Boolean
        get() = !BuildConfig.NOVAOS_TEST_EDITION &&
            (uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnActivationGate.INTERACTIVE_VERIFIED ||
                uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnActivationGate.TOR_NATIVE_VERIFIED)
    private var homeVisible:Boolean
        get()=retained.homeVisible
        set(value){retained.homeVisible=value}
    private var homeRequestRevision by mutableIntStateOf(0)
    private data class WorkspaceChrome(
        val appearance: PrivateWorkspaceAppearance,
        val tab: WorkspaceTab,
        val primary: Long?,
        val hidden: uk.co.traynor.privategallery.core.hidden.HiddenSession.Authentication?,
    )
    private var workspaceChrome by mutableStateOf<WorkspaceChrome?>(null)
    private var workspaceBrowserFullscreen by mutableStateOf(false)
    internal var settingsStartInAppearance by mutableStateOf(false)
        private set

    private fun currentWorkspaceChrome(): WorkspaceChrome? = workspaceChrome?.takeIf {
        !hideContent &&
            if (retained.hidden.selected) {
                retained.hidden.authenticated && retained.hidden.session.isAuthenticationCurrent(it.hidden)
            } else {
                sessionKey != null && it.primary?.let(session::isAuthenticationCurrent) == true
            }
    }

    internal fun modernWorkspaceChrome(): PrivateWorkspaceAppearance? = currentWorkspaceChrome()?.appearance
        ?.takeIf { it.layout == PrivateWorkspaceLayout.MODERN && !standalonePrimaryVaultChrome }

    private fun setWorkspaceChrome(appearance: PrivateWorkspaceAppearance, tab: WorkspaceTab, hidden: Boolean) {
        workspaceChrome = WorkspaceChrome(appearance, tab,
            if (hidden) null else session.captureAuthenticationEpoch(),
            if (hidden) homeHiddenAuthentication else null)
    }

    private fun workspaceGalleryTabSelected(): Boolean = route in setOf(Route.GALLERY, Route.FAVOURITE) ||
        (route == Route.VAULT && retained.homeFeatureRoot in setOf(null, "VAULT", "COLLECTIONS", "RECENTLY_DELETED"))

    internal fun selectModernWorkspaceTab(tab: WorkspaceTab) {
        if (!activityResumed) return
        val state = currentWorkspaceChrome() ?: return
        if (modernWorkspaceChrome() == null) return
        if (tab == WorkspaceTab.LOCK) {
            // A transfer presentation owns both authorities. Lock them together.
            if (retained.hidden.selected && retained.primaryGallery) lock() else lockNovaSpace()
            return
        }
        if (!workspaceRouteAllowed(tab.route)) return
        if (vaultCamera != null) closeVaultCamera()
        if (tab == WorkspaceTab.GALLERY) {
            if (!workspaceGalleryTabSelected()) {
                closeEvidenceLocker()
                closeVaultCamera()
                launchHome2App("vault")
            }
        } else {
            workspaceChrome = state.copy(tab = tab)
            returnPrivateHome()
        }
    }

    private fun workspaceRouteAllowed(destination: String): Boolean {
        if (retained.hidden.selected || activeSanctuaryForBrowser()?.allowsNovaApp(destination) != false) return true
        homeNotice("Outside the current Sanctuary allowlist")
        return false
    }

    @Composable
    private fun WorkspaceNativeSurface(
        allowed: Boolean,
        activeTab: WorkspaceTab? = null,
        content: @Composable () -> Unit,
    ) {
        val modern = if (allowed) modernWorkspaceChrome() else null
        val tab = activeTab ?: if (workspaceGalleryTabSelected()) WorkspaceTab.GALLERY
            else currentWorkspaceChrome()?.tab ?: WorkspaceTab.SPACE
        val fullscreen = route == Route.BROWSER && workspaceBrowserFullscreen
        CompositionLocalProvider(LocalWorkspaceNavigation provides (modern != null)) {
            PrivateWorkspaceTheme(modern) {
                val insets = if (modern == null) Modifier else Modifier.navigationBarsPadding().imePadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                Column(Modifier.fillMaxSize().then(insets)) {
                    Box(Modifier.weight(1f)) { content() }
                    if (modern != null && !fullscreen) WorkspaceNavigation(tab, activityResumed, ::selectModernWorkspaceTab)
                }
            }
        }
    }

    @Composable
    internal fun WorkspaceGallerySourceButton() {
        if (modernWorkspaceChrome() == null || route !in setOf(Route.GALLERY, Route.VAULT, Route.FAVOURITE)) return
        val hidden = retained.hidden.selected
        var open by remember(hidden, route, retained.primaryGallery) { mutableStateOf(false) }
        IconButton(onClick = { open = true }) { Icon(Icons.Default.PermMedia, "Gallery sources") }
        if (open) GalleryMenuSheet("Gallery sources", onDismiss = { open = false }) {
            val sources = listOf(
                Triple("vault", if (hidden) "Hidden Gallery" else "Private Gallery", "Browse encrypted photos and videos"),
                Triple("photos", "Device Gallery", "Select, copy or move device media"),
            ) + if (hidden) listOf(
                Triple("workspace-primary-gallery", "Nova Gallery", "Authenticate to transfer from Nova Space"),
            ) else emptyList()
            sources.forEach { (destination, title, detail) ->
                WorkspacePremiumAction(title, detail, if (destination == "photos") Icons.Default.PermMedia
                    else Icons.Default.PhotoLibrary, enabled = true) {
                    open = false
                    if (modernWorkspaceChrome() != null && workspaceRouteAllowed(destination)) launchHome2App(destination)
                }
            }
        }
    }

    @Composable
    internal fun WorkspaceAppearanceSettings() {
        if (hideContent || route != Route.SETTINGS) return
        val hidden = retained.hidden.selected
        val identity = if (hidden) homeHiddenAuthentication else session.captureAuthenticationEpoch()
        val access = remember(hidden, identity, activityResumed) { homeAccess() } ?: return
        val space = remember(access) { SpaceContext(this, access) }
        DisposableEffect(space) { onDispose { space.close(); access.close() } }
        val preference = remember(space) { uk.co.traynor.privategallery.home2.PrivateWorkspacePreference(space) }
        var saved by remember(space) { mutableStateOf<PrivateWorkspaceAppearance?>(null) }
        var favourite by remember(space) { mutableStateOf<uk.co.traynor.privategallery.home2.HiddenFavouritePhotoState?>(null) }
        var busy by remember(space) { mutableStateOf(false) }
        var failed by remember(space) { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val favouritePreference = remember(space) {
            if (hidden) uk.co.traynor.privategallery.home2.HiddenFavouritePhotoPreference(space) else null
        }
        LaunchedEffect(space) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { preference.read() to favouritePreference?.read() }
            }
            withContext(Dispatchers.Main.immediate) {
                space.publishIfCurrent {
                    loaded.onSuccess { (appearance, photo) ->
                        saved = appearance
                        favourite = photo
                    }.onFailure { failed = true }
                }
            }
        }
        if (saved == null) {
            if (failed) Text("Workspace appearance could not be loaded.", color = MaterialTheme.colorScheme.error)
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            return
        }
        PrivateWorkspaceTheme(checkNotNull(saved)) {
            uk.co.traynor.privategallery.home2.WorkspaceAppearanceOptions(checkNotNull(saved), busy, failed) { next ->
                if (busy || next == saved || !space.current() || !activityResumed) return@WorkspaceAppearanceOptions
                busy = true
                failed = false
                scope.launch {
                    val success = withContext(Dispatchers.IO) { runCatching { preference.save(next) }.getOrDefault(false) }
                    withContext(Dispatchers.Main.immediate) {
                        space.publishIfCurrent {
                            if (success) {
                                saved = next
                                setWorkspaceChrome(next, currentWorkspaceChrome()?.tab ?: WorkspaceTab.SPACE, hidden)
                            } else failed = true
                            busy = false
                        }
                    }
                }
            }
            if (favouritePreference != null) {
                val current = favourite
                Text("Favourite Photo", style = MaterialTheme.typography.titleMedium)
                WorkspacePremiumAction(if (current?.photoId == null) "Choose favourite photo" else "Replace favourite photo",
                    "Select a photo from Hidden Gallery.", Icons.Default.FavoriteBorder, !busy) {
                    if (space.current()) launchHome2App(uk.co.traynor.privategallery.home2.HiddenFavouritePhotoAction.CHOOSE.route)
                }
                if (current?.photoId != null || current?.visible == true) {
                    fun changeFavourite(change: () -> Boolean) {
                        if (busy || !space.current() || !activityResumed) return
                        busy = true
                        scope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                runCatching { if (change()) favouritePreference.read() else null }.getOrNull()
                            }
                            withContext(Dispatchers.Main.immediate) {
                                space.publishIfCurrent {
                                    if (updated == null) failed = true else favourite = updated
                                    busy = false
                                }
                            }
                        }
                    }
                    WorkspacePremiumAction(if (current.visible) "Hide shortcut" else "Show shortcut",
                        "Control whether Favourite Photo appears on your dashboard.", Icons.Default.Visibility, !busy) {
                        changeFavourite { favouritePreference.show(!current.visible) }
                    }
                    if (current.photoId != null) WorkspacePremiumAction("Remove shortcut", "Remove the shortcut from the dashboard.",
                        Icons.Default.HeartBroken, !busy) { changeFavourite(favouritePreference::remove) }
                }
            }
        }
    }

    internal fun updateWorkspaceBrowserFullscreen(fullscreen: Boolean) {
        workspaceBrowserFullscreen = fullscreen
    }

    private var novaPrimaryBrowserClosed by mutableStateOf(false)
    private var homeCustomisationRequested by mutableStateOf(false)
    private var homePrimaryAuthentication:Long?
        get()=retained.homePrimaryAuthentication
        set(value){retained.homePrimaryAuthentication=value}
    private var homeHiddenAuthentication:uk.co.traynor.privategallery.core.hidden.HiddenSession.Authentication?
        get()=retained.homeHiddenAuthentication
        set(value){retained.homeHiddenAuthentication=value}
    internal val homeVaultMode:String
        get()=when(retained.homeFeatureRoot){"COLLECTIONS"->"COLLECTIONS";"RECENTLY_DELETED"->"TRASH";else->"MEDIA"}
    internal val primaryDownloadsOpen: Boolean
        get() = !retained.hidden.selected && retained.homeFeatureRoot == "primary-downloads"
    internal val hiddenMediaScope: uk.co.traynor.privategallery.ui.HiddenMediaScope
        get() = when (retained.homeFeatureRoot) {
            "hidden-files" -> uk.co.traynor.privategallery.ui.HiddenMediaScope.FILES
            "hidden-downloads" -> uk.co.traynor.privategallery.ui.HiddenMediaScope.DOWNLOADS
            else -> uk.co.traynor.privategallery.ui.HiddenMediaScope.GALLERY
        }
    internal var homePrivateAppsRequested by mutableStateOf(false)
    /** Presentation-only launch intent: no renderer or networking authority is granted here. */
    private class PendingNovaPrivateApp(val app:uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App,
        val current:()->Boolean,val authenticated:Boolean)
    private var novaPrivateAppLaunch by mutableStateOf<PendingNovaPrivateApp?>(null)
    internal fun pendingNovaPrivateApp():uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App? =
        novaPrivateAppLaunch?.takeIf { !homeVisible }?.app
    internal fun cancelPendingNovaPrivateApp() {novaPrivateAppLaunch=null;primaryAppVpnConsentOwner=null}
    /** Admission metadata survives only the explicit OS consent handoff, never old operation leases. */
    private fun pendingNovaAppAuthority():()->Boolean {
        val identity=sessionKey;val authentication=session.captureAuthenticationEpoch()
        val presentation=browserPresentationGeneration
        return {identity!=null && sessionKey===identity && session.isAuthenticationCurrent(authentication) &&
            !hideContent && !retained.hidden.selected && !privateAppProfileClearPending() &&
            browserPresentationGeneration==presentation && route==Route.BROWSER &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)}
    }
    private fun queueNovaPrivateApp(app:uk.co.traynor.privategallery.core.privateapps.PrivateAppCatalog.App,current:()->Boolean) {
        check(current())
        if (sanctuaryBrowserAppRestricted(app)) {
            cancelPendingNovaPrivateApp()
            returnPrivateHome()
            homeNotice("This app is restricted by Sanctuary.")
            return
        }
        novaPrivateAppLaunch=PendingNovaPrivateApp(app,pendingNovaAppAuthority(),true)
        retryPendingNovaPrivateApp()
    }
    internal fun retryPendingNovaPrivateApp() {
        val pending=novaPrivateAppLaunch?:return
        if(!activityResumed)return // Android consent may own the foreground; never revive an operation here.
        if(!pending.current()) {cancelPendingNovaPrivateApp();returnPrivateHome();return}
        if (sanctuaryBrowserAppRestricted(pending.app)) {
            cancelPendingNovaPrivateApp()
            returnPrivateHome()
            homeNotice("This app is restricted by Sanctuary.")
            return
        }
        if(!pending.authenticated || !browserV2Session.mediaNetworkingAllowed())return
        if(!uk.co.traynor.privategallery.ui.BrowserBetaAcknowledgement(this).accepted())return
        val latest=runCatching {privateAppsController()?.load()?.apps?.singleOrNull {it.id()==pending.app.id()}}.getOrNull()
        if(latest!=pending.app || !pending.current()) {cancelPendingNovaPrivateApp();returnPrivateHome();return}
        // Existing authenticated session API still owns UUID reuse, transport gate and renderer.
        // Keep the app-owned presentation until the tab binding has completed synchronously.
        runCatching {browserV2Session.openRetainedPrivateApp(pending.app)}
            .onSuccess {if(novaPrivateAppLaunch===pending)cancelPendingNovaPrivateApp()}
    }

    private var novaRecentsRequested by mutableStateOf(0)
    internal fun openNovaRecents() {
        if(hideContent || !activityResumed)return
        if(if(retained.hidden.selected)!retained.hidden.authenticated || !retained.hidden.session.isUnlocked else !session.isUnlocked || sessionKey==null)return
        returnPrivateHome()
        if(homeVisible)novaRecentsRequested++
    }
    internal fun openDashboardLauncherSettings(target: uk.co.traynor.privategallery.launcher.SettingsDashboardTarget) {
        if (BuildConfig.NOVAOS_TEST_EDITION || retained.hidden.selected || !captureNovaPinningAuthority()()) return
        val shortcut = uk.co.traynor.privategallery.launcher.SettingsDashboardShortcut
        shortcut.request(target)
        runCatching {
            startActivity(Intent(this, uk.co.traynor.privategallery.launcher.NovaLauncherActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }.onFailure { shortcut.clear() }
    }
    internal fun openHomePreferences() {homeCustomisationRequested=true;returnPrivateHome()}
    internal fun returnPrivateHome() {
        dismissNovaBlackScreen()
        if(!activityResumed)return
        cancelPendingNovaPrivateApp()
        val hidden=retained.hidden.selected
        if(if(hidden)!retained.hidden.session.isUnlocked else !session.isUnlocked||sessionKey==null)return
        standalonePrimaryVaultChrome = false
        if(uk.co.traynor.privategallery.core.home.NovaNavigation.rootDestination(hideContent)=="GALLERY") {
            closeEvidenceLocker();closeVaultCamera();retained.clearNovaNavigation();retained.homeFeatureRoot=null;homeVisible=false
            if(route==Route.GALLERY)moveTaskToBack(true)else openNonBrowser(Route.GALLERY)
            return
        }
        if(hidden)homeHiddenAuthentication=retained.hidden.session.authentication()else homePrimaryAuthentication=session.captureAuthenticationEpoch()
        if(vaultCamera!=null){exitVaultCamera();if(homeVisible)return}
        retained.clearNovaNavigation()
        closeEvidenceLocker();retained.homeFeatureRoot=null
        if(route!=Route.VAULT && !(route==Route.BROWSER && primarySessionRetainedForNova()))openNonBrowser(Route.VAULT)
        homeRequestRevision++;homeVisible=true
    }
    internal fun finishHomeFeature(item:uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut) {
        if(retained.homeFeatureRoot!=item.name)return
        retained.homeFeatureRoot=null
        if(activityResumed)returnPrivateHome()else {homeVisible=true;homeRequestRevision++}
    }
    private fun homeAccess():uk.co.traynor.privategallery.core.evidence.EvidenceAccess? {
        if(hideContent||!activityResumed)return null
        val hidden=retained.hidden.selected
        return runCatching {
            if(hidden) {
                val owner=retained.hidden.session
                val auth=owner.authentication()
                uk.co.traynor.privategallery.core.evidence.EvidenceAccess.hidden(applicationContext,owner) {
                    !hideContent&&retained.hidden.selected&&owner.isAuthenticationCurrent(auth)
                }
            }else {
                val identity=checkNotNull(sessionKey);val auth=session.captureAuthenticationEpoch()
                uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(applicationContext,identity,{sessionKey},
                    {!hideContent&&!retained.hidden.selected&&session.isAuthenticationCurrent(auth)},
                    {checkNotNull(sessionKey).copyOf()},phoneTransferGate)
            }
        }.getOrNull()
    }
    private var novaBackupOwner by mutableStateOf<uk.co.traynor.privategallery.core.home2.WallpaperOwner?>(null)
    internal fun canCreatePreUpdateBackup(): Boolean =
        route==Route.SETTINGS && !hideContent && activityResumed && !retained.hidden.selected &&
            session.isUnlocked && sessionKey!=null

    internal fun openNovaBackupFromSettings() {
        if(route!=Route.SETTINGS||hideContent||!activityResumed)return
        val hidden=retained.hidden.selected
        val owner=wallpaperOwner(if(hidden)retained.hidden.session else null){route==Route.SETTINGS&&retained.hidden.selected==hidden}?:return
        novaBackupOwner?.close();novaBackupOwner=owner
    }
    private class NovaWallpaperRequest(val owner:uk.co.traynor.privategallery.core.home2.WallpaperOwner,val sourceId:String)
    private var novaWallpaperRequest by mutableStateOf<NovaWallpaperRequest?>(null)
    private fun wallpaperOwner(hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?,presentationCurrent:()->Boolean):uk.co.traynor.privategallery.core.home2.WallpaperOwner? {
        if(hideContent||!activityResumed||!presentationCurrent())return null
        return runCatching {
            if(hidden!=null) {
                val authentication=hidden.authentication()
                val allowed={ !hideContent&&hidden.isAuthenticationCurrent(authentication)&&presentationCurrent() }
                uk.co.traynor.privategallery.core.home2.WallpaperOwner(uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN,allowed,
                    {if(allowed())uk.co.traynor.privategallery.core.evidence.EvidenceAccess.hidden(applicationContext,hidden,allowed)else null})
            }else {
                val identity=checkNotNull(sessionKey);val authentication=session.captureAuthenticationEpoch()
                val allowed={ !hideContent&&sessionKey===identity&&session.isAuthenticationCurrent(authentication)&&presentationCurrent() }
                uk.co.traynor.privategallery.core.home2.WallpaperOwner(uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.PRIMARY,allowed,
                    {if(allowed())uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(applicationContext,identity,{sessionKey},allowed,{checkNotNull(sessionKey).copyOf()},phoneTransferGate)else null})
            }
        }.getOrNull()
    }
    private fun homeWallpaperOwner():uk.co.traynor.privategallery.core.home2.WallpaperOwner? {
        val hidden=retained.hidden.selected;val revision=homeRequestRevision;val originRoute=route
        return wallpaperOwner(if(hidden)retained.hidden.session else null) {
            homeVisible&&homeRequestRevision==revision&&route==originRoute&&retained.hidden.selected==hidden
        }
    }
    internal fun openNovaWallpaper(sourceId:String,hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?=null,current:()->Boolean) {
        val owner=wallpaperOwner(hidden,current)?:return
        novaWallpaperRequest?.owner?.close()
        novaWallpaperRequest=NovaWallpaperRequest(owner,sourceId)
    }
    private fun launchHomeShortcut(item:uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut) {
        val hidden=retained.hidden.selected
        if(!uk.co.traynor.privategallery.core.home.NovaNavigation.available(item,hidden)||hideContent||!activityResumed||(if(hidden)!retained.hidden.session.isUnlocked else !session.isUnlocked||sessionKey==null))return
        standalonePrimaryVaultChrome = false
        retained.clearNovaNavigation()
        homeVisible=false;retained.homeFeatureRoot=item.name
        when(item) {
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.GALLERY -> {
                // Phone media is an explicit app; the existing source selector retains
                // the separate Primary authentication gate for encrypted Primary media.
                selectGallerySource(false)
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.VAULT,
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.FAVOURITES -> {
                val destination=Route.valueOf(uk.co.traynor.privategallery.core.home.NovaNavigation.route(item))
                openNonBrowser(destination);if(hidden)retained.hidden.select(destination)
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.COLLECTIONS,
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.RECENTLY_DELETED -> {
                openNonBrowser(Route.VAULT);if(hidden)retained.hidden.select()
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.TOR_BROWSER,
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.BROWSER,
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.PRIVATE_APPS -> {
                if(hidden)retained.hidden.outside()
                homePrivateAppsRequested=item==uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.PRIVATE_APPS
                openBrowser()
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.SETTINGS -> {
                if(hidden)retained.hidden.outside();openSettings()
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.EVIDENCE_LOCKER -> {
                openNonBrowser(Route.VAULT);openEvidenceLocker(if(hidden)retained.hidden.session else null)
            }
            uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.CAMERA -> {
                openNonBrowser(Route.VAULT);openVaultCamera(if(hidden)retained.hidden.session else null)
            }
        }
    }
    internal val novaHiddenBrowserMode:uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode
        get()=if(retained.homeFeatureRoot=="TOR_BROWSER")uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.TOR_ONLY else uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.VPN_ONLY
    internal fun consumeHomePrivateAppsRequest():Boolean {
        if(!homePrivateAppsRequested || !retained.hidden.selected || !retained.hidden.session.isUnlocked || route!=Route.BROWSER)return false
        homePrivateAppsRequested=false;return true
    }
    private fun novaHiddenNavigationIdentity():uk.co.traynor.privategallery.core.hidden.HiddenSession.Authentication? {
        val hidden=retained.hidden.session
        if(!hidden.isUnlocked)return null
        val existing=retained.novaHiddenNavigationIdentity
        if(hidden.isAuthenticationCurrent(existing))return existing
        return hidden.authentication().also{retained.novaHiddenNavigationIdentity=it}
    }
    internal fun novaCollectionPosition():String? {
        if(retained.hidden.selected) {
            val hidden=retained.hidden.session
            return if(hidden.isUnlocked)retained.novaPosition.restore(novaHiddenNavigationIdentity(),0)else null
        }
        return if(session.isUnlocked)retained.novaPosition.restore(sessionKey,session.captureAuthenticationEpoch())else null
    }
    internal fun rememberNovaCollectionPosition(id:String?) {
        if(retained.hidden.selected) {
            val hidden=retained.hidden.session
            retained.novaPosition.record(novaHiddenNavigationIdentity(),0,id)
        }else retained.novaPosition.record(if(session.isUnlocked)sessionKey else null,session.captureAuthenticationEpoch(),id)
    }
    /** The existing concealed Settings sequence admits the independent Hidden PIN entry. */
    internal fun openHiddenFromSettings(sequence:uk.co.traynor.privategallery.core.hidden.HiddenEntrySequence) {
        dismissNovaBlackScreen()
        // Consume even a rejected dispatch so it cannot be replayed after navigation/authentication.
        val completed=sequence.consumeCompletion()
        if(!completed || !BuildConfig.HIDDEN_ENABLED || !activityResumed || hideContent ||
            route!=Route.SETTINGS || displayPrivateHome() || retained.hidden.selected ||
            !session.isUnlocked || sessionKey==null)return
        invalidatePrimaryBrowserPresentation();homeVisible=false
        retained.hidden.select()
    }
    /** An in-process calculator gesture admits only the existing independent PIN presentation. */
    internal fun openHiddenFromCalculator(context:uk.co.traynor.privategallery.core.home2.SpaceContext,
        gesture:uk.co.traynor.privategallery.core.calculator.CalculatorGesture,current:()->Boolean) {
        val completed=gesture.consume() // Consume even a rejected dispatch; never replay later.
        if(!completed || !BuildConfig.HIDDEN_ENABLED || !current() || !context.current() || context.spaceId!="primary" ||
            !activityResumed || hideContent || retained.hidden.selected || !homeVisible || !displayPrivateHome() ||
            !session.isUnlocked || sessionKey==null || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))return
        if(!uk.co.traynor.privategallery.core.hidden.HiddenCalculatorEntryStore(applicationContext).enabled())return
        if(!current() || !context.current())return
        dismissNovaBlackScreen();invalidatePrimaryBrowserPresentation();homeVisible=false
        retained.hidden.selectLocked() // A retained session can never turn this gesture into an unlock.
    }
    @Composable internal fun HiddenCalculatorEntrySettings() {
        if(!activityResumed || hideContent || route!=Route.SETTINGS || displayPrivateHome() || !retained.hidden.selected ||
            !retained.hidden.authenticated || !retained.hidden.session.isUnlocked)return
        val hidden=retained.hidden.session
        val identity=novaHiddenNavigationIdentity()?:return
        val current=remember(hidden,identity){captureNovaPinningAuthority()}
        uk.co.traynor.privategallery.home2.HiddenCalculatorSettings(this,hidden,identity,current)
    }
    internal fun switchNovaSpace() {
        if(hideContent || !activityResumed || !retained.hidden.selected ||
            !retained.hidden.authenticated || !retained.hidden.session.isUnlocked)return
        returnToPrimaryVault()
        if(session.isUnlocked && sessionKey!=null)returnPrivateHome()
    }
    internal fun lockNovaSpace() {
        val modern = modernWorkspaceChrome() != null
        dismissNovaBlackScreen()
        homeVisible=false;retained.homeFeatureRoot=null
        retained.clearNovaNavigation()
        if(retained.hidden.selected && !modern)retained.hidden.lock()else lock()
    }
    internal fun novaConcealed():Boolean=hideContent
    internal fun showsStandalonePrimaryVaultChrome(selected: Route): Boolean =
        standalonePrimaryVaultChrome && selected == Route.VAULT && !hideContent && !homeVisible &&
            !retained.hidden.selected && session.isUnlocked && sessionKey != null

    internal fun openNovaSettings() {
        if(!activityResumed)return
        if(if(retained.hidden.selected)!retained.hidden.session.isUnlocked else !session.isUnlocked||sessionKey==null)return
        openSettings()
    }
    internal val openedFromNovaUpdates: Boolean get() = launcherEntry == ACTION_OPEN_NOVA_UPDATES
    internal fun novaSpaceLabel():String? = uk.co.traynor.privategallery.core.home.NovaNavigation.ownerLabel(retained.hidden.selected,hideContent)
    internal fun novaApplicationTitle(selected:Route):String = if(hideContent)"NovaOS"else when(selected) {
        Route.GALLERY -> if (modernWorkspaceChrome() == null) "Gallery"
            else if (retained.hidden.selected && retained.primaryGallery) "Nova Gallery" else "Device Gallery"
        Route.FAVOURITE -> "Favourites"
        Route.BROWSER -> "Browser"
        Route.SETTINGS -> "Settings"
        else -> if (primaryDownloadsOpen) "Downloads" else retained.homeFeatureRoot?.let {name ->
            runCatching {uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.valueOf(name)}.getOrNull()
        }?.takeIf {uk.co.traynor.privategallery.core.home.NovaNavigation.route(it)=="VAULT"}?.label ?: "Vault"
    }
    /** A captured Settings action cannot inherit a different Space or a later unlock. */
    internal fun captureNovaPinningAuthority(): () -> Boolean {
        val hidden=retained.hidden.selected
        val owner=sessionKey
        val authentication=session.captureAuthenticationEpoch()
        val hiddenAuthentication=if(hidden)novaHiddenNavigationIdentity()else null
        return {
            activityResumed && !hideContent && route==Route.SETTINGS && !displayPrivateHome() &&
                retained.hidden.selected==hidden && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                if(hidden) retained.hidden.authenticated && retained.hidden.session.isAuthenticationCurrent(hiddenAuthentication)
                else owner!=null && sessionKey===owner && session.isAuthenticationCurrent(authentication)
        }
    }
    @Composable internal fun NovaPinningSettings() {
        if(!activityResumed || hideContent || route!=Route.SETTINGS || displayPrivateHome())return
        val hidden=retained.hidden.selected
        val owner=sessionKey
        val authentication=session.captureAuthenticationEpoch()
        val hiddenAuthentication=if(hidden)novaHiddenNavigationIdentity()else null
        val current=remember(hidden,owner,authentication,hiddenAuthentication){captureNovaPinningAuthority()}
        uk.co.traynor.privategallery.ui.NovaScreenPinningSettings(current,this)
    }
    @Composable internal fun HomeStartupSettings() {
        if(!activityResumed || hideContent)return
        uk.co.traynor.privategallery.ui.GalleryCard {
            Text("Startup Screen",style=MaterialTheme.typography.titleMedium)
            Text("Nova Home",color=MaterialTheme.colorScheme.primary)
            Text("Your private workspace opens at Home. Launch Gallery and every other app from its icon.",style=MaterialTheme.typography.bodySmall)
        }
    }
    private fun novaHomeAdmissionRequired():Boolean =
        if(retained.hidden.selected)!retained.hidden.session.isAuthenticationCurrent(homeHiddenAuthentication)
        else homePrimaryAuthentication!=session.captureAuthenticationEpoch()
    /** Only ordinary authenticated foreground navigation may retain Primary media. */
    internal fun primarySessionRetainedForNova():Boolean = uk.co.traynor.privategallery.core.home2.NovaBrowserRetention.retainPrimary(
        activityResumed,mainPresentationStarted,
        (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive,
        hideContent,retained.hidden.selected,session.isUnlocked && sessionKey!=null,privateAppProfileClearPending())
    internal fun primaryBrowserCoveredByNovaHome():Boolean = !novaPrimaryBrowserClosed && route==Route.BROWSER && displayPrivateHome() && primarySessionRetainedForNova()
    private fun displayPrivateHome():Boolean = !hideContent &&
        route in setOf(Route.GALLERY,Route.VAULT,Route.FAVOURITE,Route.BROWSER,Route.SETTINGS) &&
        (if(retained.hidden.selected)retained.hidden.authenticated&&retained.hidden.session.isUnlocked else session.isUnlocked&&sessionKey!=null) &&
        (homeVisible || novaHomeAdmissionRequired())
    @Composable private fun HomePresentation() {
        val hidden=retained.hidden.selected
        if (hidden) SideEffect { novaFilesPickerTicket.clear() }
        val admitted=!hideContent && route in setOf(Route.GALLERY,Route.VAULT,Route.FAVOURITE,Route.BROWSER,Route.SETTINGS) &&
            if(hidden)retained.hidden.authenticated&&retained.hidden.session.isUnlocked else session.isUnlocked&&sessionKey!=null
        if(!admitted)return
        SideEffect {
            if(novaHomeAdmissionRequired()) {
                retained.clearNovaNavigation();retained.homeFeatureRoot=null;homeVisible=true
                if(hidden)homeHiddenAuthentication=retained.hidden.session.authentication()
                else homePrimaryAuthentication=session.captureAuthenticationEpoch()
            }
        }
        androidx.compose.runtime.key(hidden,if(hidden)retained.hidden.session else sessionKey) {
            HomeScopedPresentation(hidden)
        }
    }
    @Composable private fun HomeScopedPresentation(hidden:Boolean) {
        var admittedAccess by remember {mutableStateOf<uk.co.traynor.privategallery.core.evidence.EvidenceAccess?>(null)}
        DisposableEffect(Unit){onDispose{admittedAccess?.close();admittedAccess=null}}
        // Hidden leases are revoked on Vault disposal and Activity stop. A quick stop
        // and resume can be coalesced by Compose, so observe each resume explicitly.
        val hiddenResumeRevision = if (hidden) activityResumeRevision else 0
        LaunchedEffect(activityResumed, homeVisible, homeRequestRevision, hiddenResumeRevision) {
            if (activityResumed && homeVisible && admittedAccess?.current() != true) {
                admittedAccess?.close()
                homeAccess()?.let { admittedAccess = it }
            }
        }
        val access = admittedAccess
        if (access?.current() != true) {
            if (homeVisible && activityResumed) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    ) {
                        Text("Opening Nova Home")
                        TextButton(onClick = ::lockNovaSpace) { Text("Lock Space") }
                    }
                }
            }
        }
        // Keep the host composed while its access is revoked. Backup and Wallpaper
        // retain picker metadata there and reacquire their own authenticated access.
        if (access == null) return
        val intelligenceTab = intelligenceTabForLauncherAction(launcherEntry)
        if (!hidden && intelligenceTab != null) {
            if (activityResumed && access.current()) PrivateIntelligence(access, intelligenceTab)
            return
        }
        if (!hidden && uk.co.traynor.privategallery.novaos2.NovaPrimaryPresentation.identifies(launcherEntry)) {
            if (access.current()) pendingNovaPrimary?.let { PrivateNovaSystem(access, it) }
            return
        }
        val apps=remember(access){homeNativeApps(access)}
        val standaloneCoreApp = if (hidden) null else coreAppForAction(launcherEntry)
        uk.co.traynor.privategallery.home2.IntegratedHome(access,homeVisible&&activityResumed,
            {id->if(access.current())launchHome2App(id)},::lockNovaSpace,::panicExit,
            if(hidden&&retained.hidden.authenticated&&retained.hidden.session.isUnlocked)({switchNovaSpace()})else null,apps,
            nativeThemeFallback=if(hidden)null else appSettings.getString("app-theme",null),
            onThemeCommitted={stored ->
                if(access.current()) {
                    if(hidden)hiddenAppTheme=ThemePreference.decode(stored)
                    else {appTheme=ThemePreference.decode(stored);appSettings.edit().putString("app-theme",stored).apply()}
                }
            },
            wallpaperOwnerFactory=::homeWallpaperOwner,
            externalRecentsRequest=novaRecentsRequested,onRecentsConsumed={novaRecentsRequested=0},
            activityFilesTicket=if(hidden)null else novaFilesPickerTicket,
            coreAppRequest=if(hidden)null else standaloneCoreApp ?: pendingCoreApp,
            initialReminderDraft=!hidden && launcherEntry == ACTION_OPEN_TASK_REMINDER_DRAFT,
            onCoreAppRequestConsumed={pendingCoreApp=null},
            onCloseStandaloneCoreApp=if(standaloneCoreApp==null)null else ({
                launcherEntry = null
                retireWorkspaceForLauncherEntry()
                finish()
            }),
            activityFilesLaunch=if(hidden)null else { request -> novaFilesFolderPicker.launch(request) },
            initialWorkspaceTab=currentWorkspaceChrome()?.tab?.takeIf { it == WorkspaceTab.APPS } ?: WorkspaceTab.SPACE,
            onWorkspaceChrome={appearance, tab -> if (access.current()) setWorkspaceChrome(appearance, tab, hidden)},
            customiseHome=homeCustomisationRequested,onCustomiseHomeConsumed={homeCustomisationRequested=false},
            verifyNotebookPin=if(hidden)null else { pin ->
                try {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val previous = privateAppPinAttemptAt.get()
                    access.current() && !retained.hidden.selected && activityResumed &&
                        (previous < 0 || now - previous >= 1_000) &&
                        privateAppPinAttemptAt.compareAndSet(previous, now) &&
                        verifySecretPin(pin) && access.current() && !retained.hidden.selected && activityResumed
                } finally { pin.fill('\u0000') }
            },
            onImportPrimaryFile=if(hidden)null else { uri, report ->
                if(access.current() && !retained.hidden.selected && activityResumed) importSelected(listOf(uri), report, filesEntry = true)
                else report("Nova Space is locked.")
            },
            onThemeConnection={data ->
                if(data!=null&&access.current()) {
                    homeThemeAccess=access;homeThemeData=data
                    if(!hidden)appSettings.getString("app-theme-home-pending",null)?.let {pending ->
                        if(data.commitTheme(pending))appSettings.edit().remove("app-theme-home-pending").apply()
                    }
                } else if(homeThemeAccess===access) {homeThemeData=null;homeThemeAccess=null}
            })
    }

    @Composable
    private fun PrivateNovaSystem(
        access: uk.co.traynor.privategallery.core.evidence.EvidenceAccess,
        content: uk.co.traynor.privategallery.novaos2.NovaPrimaryContent,
    ) {
        val sanctuary = uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(applicationContext)
        val sessionState by sanctuary.current.collectAsState()
        val policyRevision by uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.state().collectAsState()
        val allowed = remember(sessionState, policyRevision, activityResumeRevision) {
            intelligencePrivateAllowed(applicationContext)
        }
        val space = remember(access, allowed) {
            if (allowed) runCatching { SpaceContext(this, access) }.getOrNull() else null
        }
        DisposableEffect(space) { onDispose { space?.close() } }
        val close = { retireWorkspaceForLauncherEntry(); finish() }
        androidx.activity.compose.BackHandler(onBack = close)
        uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
        LaunchedEffect(allowed) { if (!allowed) close() }
        if (space != null) {
            content(space, close) {
                access.current() && space.current() && activityResumed && !retained.hidden.selected &&
                    lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && intelligencePrivateAllowed(this)
            }
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Text("This private workspace is unavailable while protection is active.")
                TextButton(onClick = close) { Text("Close") }
            }
        }
    }

    @Composable
    private fun PrivateIntelligence(access: uk.co.traynor.privategallery.core.evidence.EvidenceAccess, tab: IntelligenceTab) {
        val sanctuary = uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(applicationContext)
        val sessionState by sanctuary.current.collectAsState()
        val policyRevision by uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.state().collectAsState()
        val allowed = remember(sessionState, policyRevision, activityResumeRevision) {
            intelligencePrivateAllowed(applicationContext)
        }
        val space = remember(access, allowed) {
            if (allowed) runCatching { SpaceContext(this, access) }.getOrNull() else null
        }
        DisposableEffect(space) { onDispose { space?.close() } }
        val workspace = remember(space) {
            space?.let {
                IntelligenceWorkspace(it) { lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
            }
        }
        IntelligenceScreen(
            active = true, guardianVisible = GuardianHomeOptions.read(this).showPage,
            protectedBySanctuary = !allowed, openPrivate = null, workspace = workspace,
            conversation = remember(access, tab) { IntelligenceConversation(tab) },
            onBack = { retireWorkspaceForLauncherEntry(); finish() },
            openDestination = { destination ->
                if (!access.current() || !activityResumed || !intelligencePrivateAllowed(this)) false
                else when (destination) {
                    IntelligenceDestination.GUARDIAN, IntelligenceDestination.HELD -> openIntelligenceGuardian(destination)
                    IntelligenceDestination.NOTIFICATIONS -> {
                        startActivity(GuardianInboxActivity.safeNotificationsIntent(this)); true
                    }
                    else -> destination.coreApp?.let { app ->
                        pendingCoreApp = app
                        launcherEntry = ACTION_OPEN_PRIVATE_WORKSPACE
                        true
                    } ?: false
                }
            },
            openEvidence = { id -> access.current() && activityResumed && openIntelligenceEvidence(id) },
        )
    }

    private fun homeNotice(message:String) = android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show()
    internal fun openHiddenDownloads() = launchHome2App("hidden-downloads")

    internal fun consumeHiddenFavouritePhotoAction(): uk.co.traynor.privategallery.home2.HiddenFavouritePhotoAction? {
        if (!retained.hidden.selected || !retained.hidden.authenticated || !retained.hidden.session.isUnlocked ||
            hideContent || !activityResumed || route != Route.VAULT || homeVisible) return null
        val action = uk.co.traynor.privategallery.home2.HiddenFavouritePhotoAction.fromRoute(retained.homeFeatureRoot)
            ?: return null
        retained.homeFeatureRoot = "VAULT"
        return action
    }

    private fun launchHome2App(id:String) {
        if (id == "workspace-primary-gallery") {
            if (!retained.hidden.selected || !retained.hidden.authenticated || hideContent || !activityResumed ||
                !retained.hidden.session.isAuthenticationCurrent(homeHiddenAuthentication)) return
            if (route == Route.GALLERY && retained.primaryGallery && session.isUnlocked && sessionKey != null) return
            closeEvidenceLocker();closeVaultCamera()
            homeVisible = false
            retained.homeFeatureRoot = "GALLERY"
            lockPrimary(revokeHidden = false)
            selectGallerySource(primary = true)
            return
        }
        if (id == "workspace-appearance") {
            if (hideContent || !activityResumed || currentWorkspaceChrome() == null) return
            launchHomeShortcut(uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.SETTINGS)
            settingsStartInAppearance = true
            return
        }
        if (uk.co.traynor.privategallery.home2.HiddenFavouritePhotoAction.fromRoute(id) != null) {
            if (!retained.hidden.selected || !retained.hidden.authenticated ||
                !retained.hidden.session.isAuthenticationCurrent(homeHiddenAuthentication) ||
                hideContent || !activityResumed) return
            val fromHome = homeVisible && displayPrivateHome()
            val fromAppearance = route == Route.SETTINGS && !homeVisible &&
                id == uk.co.traynor.privategallery.home2.HiddenFavouritePhotoAction.CHOOSE.route
            if (!fromHome && !fromAppearance) return
            retained.clearNovaNavigation()
            retained.homeFeatureRoot = id
            homeVisible = false
            openNonBrowser(Route.VAULT)
            retained.hidden.select(Route.VAULT)
            return
        }
        if (id == "downloads" && !retained.hidden.selected) {
            if (hideContent || !activityResumed || !session.isUnlocked || sessionKey == null) return
            standalonePrimaryVaultChrome = false
            retained.clearNovaNavigation()
            retained.homeFeatureRoot = "primary-downloads"
            homeVisible = false
            openNonBrowser(Route.VAULT)
            return
        }
        if (id == "hidden-files" || id == "hidden-downloads" || id == "downloads") {
            if (!retained.hidden.selected || !retained.hidden.authenticated ||
                !retained.hidden.session.isUnlocked || hideContent || !activityResumed) return
            retained.clearNovaNavigation()
            homeVisible = false
            retained.homeFeatureRoot = if (id == "downloads") "hidden-downloads" else id
            openNonBrowser(Route.VAULT)
            retained.hidden.select(Route.VAULT)
            return
        }
        if(id=="close-browser") {
            if(!primarySessionRetainedForNova())return
            novaPrimaryBrowserClosed=true
            browserFullscreenExit?.invoke();browserFullscreenExit=null
            browserV2Session.destroyAll()
            browserWebView?.apply {stopLoading();destroy()};browserWebView=null
            scheduleOwnedVpnDisconnect()
            return
        }
        val item=when(id) {
            // Device Gallery is the phone-media route in both spaces. The existing
            // selection path revokes the old scoped presentation and keeps the
            // independent Hidden transfer authority; only "vault" selects encrypted media.
            "gallery","photos" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.GALLERY
            "vault","editor","ai-edit" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.VAULT
            "camera" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.CAMERA
            "evidence" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.EVIDENCE_LOCKER
            "collections" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.COLLECTIONS
            "trash" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.RECENTLY_DELETED
            "favourites","favorites" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.FAVOURITES
            "native-settings","settings" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.SETTINGS
            "private-apps" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.PRIVATE_APPS
            "hidden-tor" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.TOR_BROWSER
            "browser-v1","browser" -> uk.co.traynor.privategallery.core.home.HomeLayout.Shortcut.BROWSER
            else -> {homeNotice("This app is unavailable.");return}
        }
        launchHomeShortcut(item)
        if(id in setOf("browser-v1","browser") && route==Route.BROWSER && primarySessionRetainedForNova()) {
            // Browser has its own ordinary tab; selecting its icon must not reopen an app-mode tab.
            val ordinary=browserV2Session.tabs.activeTab.takeIf {browserV2Session.privateApp(it.id)==null}
                ?: browserV2Session.tabs.tabs.firstOrNull {browserV2Session.privateApp(it.id)==null}
            if(browserV2Session.mediaNetworkingAllowed()) {
                if(ordinary!=null)browserV2Session.selectFromNovaHome(ordinary.id) else browserV2Session.newTabFromNovaHome()
            } else {
                if(ordinary!=null)browserV2Session.select(ordinary.id) else browserV2Session.newTab()
            }
        }
        if(id=="editor")homeNotice("Choose a photo, then tap Edit.")
        if(id=="ai-edit")homeNotice("Choose a photo, tap Edit, then AI Edit.")
    }

    private fun homeNativeApps(access:uk.co.traynor.privategallery.core.evidence.EvidenceAccess):uk.co.traynor.privategallery.core.home2.NativeAppsBridge? {
        if(retained.hidden.selected)return null
        val identity=sessionKey?:return null
        val authentication=session.captureAuthenticationEpoch()
        val current={access.current() && !privateAppProfileClearPending() && !hideContent && !retained.hidden.selected &&
            sessionKey===identity && session.isAuthenticationCurrent(authentication) && activityResumed}
        val store=uk.co.traynor.privategallery.core.privateapps.PrimaryPrivateAppAccess(File(filesDir,"private-apps"),identity,{sessionKey},current,{checkNotNull(sessionKey).copyOf()},phoneTransferGate)
        fun enterBrowser() {
            check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper());check(current())
            homeVisible=false;retained.homeFeatureRoot="PRIVATE_APPS";retained.clearNovaNavigation()
            openBrowser()
        }
        return uk.co.traynor.privategallery.core.home2.NativeAppBridge(store,current,
            launch@{id->
                val intended=store.read().apps.single {it.id()==id}
                if (sanctuaryBrowserAppRestricted(intended)) {
                    homeNotice("This app is restricted by Sanctuary.")
                    return@launch
                }
                enterBrowser()
                val controller=privateAppsController()
                if(controller!=null) {
                    // Reserve the intended presentation before any optional PIN or VPN readiness UI.
                    novaPrivateAppLaunch=PendingNovaPrivateApp(intended,controller::isCurrent,false)
                    runCatching {controller.launch(id)}.onFailure {
                        cancelPendingNovaPrivateApp();returnPrivateHome();homeNotice("This saved app could not open.")
                    }
                } else {cancelPendingNovaPrivateApp();returnPrivateHome()}
            },{id->
                check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper());check(current())
                browserV2Session.removePrivateApp(id)
            }, openUrl@{url->
                if (sanctuaryBrowserDestinationRestricted(url)) {
                    homeNotice("This website is restricted by Sanctuary.")
                    return@openUrl
                }
                enterBrowser()
                if(browserV2Session.mediaNetworkingAllowed())browserV2Session.newTab(url)
                else homeNotice("Connect Browser before opening this result.")
            })
    }

    private var evidenceOwner by mutableStateOf<uk.co.traynor.privategallery.core.evidence.EvidenceOwnerSession?>(null)
    private fun closeEvidenceLocker() {evidenceOwner?.close();evidenceOwner=null}
    /** Origin is explicit. A picker ticket retains authentication identity, never an old operation. */
    internal fun openEvidenceLocker(hidden:uk.co.traynor.privategallery.core.hidden.HiddenSession?=null) {
        check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper())
        if(!activityResumed||hideContent||route !in setOf(Route.VAULT,Route.FAVOURITE))return
        if(hidden==null && (retained.hidden.selected||!session.isUnlocked||sessionKey==null))return
        if(hidden!=null && (!retained.hidden.selected||retained.hidden.session!==hidden||!hidden.isUnlocked))return
        val primaryAuthentication=session.captureAuthenticationEpoch()
        val hiddenAuthentication=hidden?.authentication()
        val authenticationCurrent={ !hideContent && route in setOf(Route.VAULT,Route.FAVOURITE) &&
            if(hidden==null)!retained.hidden.selected&&session.isAuthenticationCurrent(primaryAuthentication)&&sessionKey!=null
            else retained.hidden.selected&&retained.hidden.session===hidden&&hidden.isAuthenticationCurrent(checkNotNull(hiddenAuthentication)) }
        closeEvidenceLocker()
        lateinit var owner:uk.co.traynor.privategallery.core.evidence.EvidenceOwnerSession
        owner=uk.co.traynor.privategallery.core.evidence.EvidenceOwnerSession(
            if(hidden==null)uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.PRIMARY else uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN,
            authenticationCurrent,
            accessFactory=factory@{
                val admitted={evidenceOwner===owner&&owner.sameAuthentication()&&activityResumed&&lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
                if(!admitted())return@factory null
                if(hidden!=null)uk.co.traynor.privategallery.core.evidence.EvidenceAccess.hidden(applicationContext,hidden,admitted)
                else {
                    val identity=sessionKey?:return@factory null
                    val epoch=phoneTransferGeneration
                    uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(applicationContext,identity,{sessionKey},
                        {admitted()&&phoneTransferGeneration==epoch},{checkNotNull(sessionKey).copyOf()},phoneTransferGate)
                }
            },
            routeFactory={access->if(access.owner==uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN)
                object:uk.co.traynor.privategallery.core.evidence.EvidenceRouteConnection {
                    override suspend fun connect(mode:String):uk.co.traynor.privategallery.core.evidence.EvidenceRoute =
                        error("Networking is unavailable in Hidden Space. Offline evidence tools remain available.")
                    override fun close() {}
                }
            else uk.co.traynor.privategallery.core.evidence.EvidenceRouteCoordinator(applicationContext,access,
                ::hiddenOwnedVpnNetwork,::hiddenWireGuardReleased,{prepareEvidenceVpn(access)},
                {access.checkCurrent();check(access.owner==uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN);browserVpnDisconnectJob?.cancel();browserV2Session.destroyAll();browserWebView?.apply{stopLoading();destroy()};browserWebView=null;browserVpnController.onLock()},
                {browserRequireVpn})},
            primarySystemAllowed={!browserRequireVpn},
            ciphertextStaging=File(noBackupFilesDir,"evidence179-ciphertext-staging/"+java.util.UUID.randomUUID()),
            lockOriginating={closeEvidenceLocker();if(hidden==null)lockPrimary(revokeHidden=false)else retained.hidden.lock()},
            panic={panicExit()},hide={applyHideContent(true)},
        )
        evidenceOwner=owner
    }
    private suspend fun prepareEvidenceVpn(access:uk.co.traynor.privategallery.core.evidence.EvidenceAccess) {
        check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper());access.checkCurrent()
        check(access.owner!=uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN){"Networking is unavailable in Hidden Space."}
        check(android.net.VpnService.prepare(this)==null){"Android VPN permission is required"}
        browserVpnDisconnectJob?.cancel()
        if(hiddenOwnedVpnNetwork()!=null)return
        if(!browserVpnController.hasSelectedProfile) {
            check(session.isUnlocked){"Unlock Nova Space to load the existing encrypted VPN profile first"}
            val authentication=session.captureAuthenticationEpoch();val identity=checkNotNull(sessionKey)
            val key=identity.copyOf()
            val profile=try{withContext(Dispatchers.IO){uk.co.traynor.privategallery.core.browser.hidden.HiddenVpnProfileLoader.load(File(filesDir,"vpn-profiles"),key)}}finally{key.fill(0)}
            access.checkCurrent();check(session.isAuthenticationCurrent(authentication)&&sessionKey===identity)
            browserVpnController.select(checkNotNull(profile){"Configure the existing WireGuard profile before VPN analysis"})
        }
        access.checkCurrent()
        browserVpnState=browserVpnController.enterBrowser(true,true,System.currentTimeMillis())
    }

    /** Creates no new browser or network path. A stale handle can never inherit another unlock. */
    internal fun privateAppsController():uk.co.traynor.privategallery.core.privateapps.PrivateAppsController? {
        check(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())
        val identity=sessionKey ?: return null
        val epoch=phoneTransferGeneration
        val presentation=browserPresentationGeneration
        val authentication=session.captureAuthenticationEpoch()
        val current={ !privateAppProfileClearPending() && !hideContent && !retained.hidden.selected && session.isAuthenticationCurrent(authentication) && sessionKey===identity &&
            phoneTransferGeneration==epoch && browserPresentationGeneration==presentation && route==Route.BROWSER &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }
        if(!current())return null
        val store=uk.co.traynor.privategallery.core.privateapps.PrimaryPrivateAppAccess(
            File(filesDir,"private-apps"),identity,{sessionKey},current,{checkNotNull(sessionKey).copyOf()},phoneTransferGate)
        return uk.co.traynor.privategallery.core.privateapps.PrivateAppsController(store.owner(),current,
            {action,bytes,id ->uk.co.traynor.privategallery.core.privateapps.PrivateAppCommands.execute(store,action,bytes,id)},
            {url ->check(current());check(browserV2Session.mediaNetworkingAllowed());browserV2Session.newTab(url);Unit},
            {url ->
                check(current());check(browserV2Session.mediaNetworkingAllowed())
                val network=checkNotNull(hiddenOwnedVpnNetwork()) {"Owned VPN required for metadata"}
                val allowed={current() && browserV2Session.mediaNetworkingAllowed() && hiddenOwnedVpnNetwork()==network}
                uk.co.traynor.privategallery.core.privateapps.PrivateAppMetadataTransport.discover(url,false,
                    uk.co.traynor.privategallery.core.privateapps.PrivateAppMetadataTransport.vpn(this@MainActivity,network,allowed),allowed)
            }, onLaunchApp={app ->
                check(current());queueNovaPrivateApp(app,current)
            }, authenticate={completed ->requestPrivateAppAuthentication(current,completed)},
            keepSignedIn=if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))({!clearBrowserDataOnLock})else null,
            changeKeepSignedIn=if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))({keep ->check(current());applyClearBrowserDataOnLock(!keep)})else null,
            clearProfile=if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DELETE_BROWSING_DATA))({check(current());clearPrivateAppsSharedProfile()})else null)
    }

    private fun loadBrowserHistory(onLoaded: (List<uk.co.traynor.privategallery.core.browser.v2.BrowserHistoryEntry>) -> Unit) {
        if (hideContent) { onLoaded(emptyList()); return }
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val values = runCatching { uk.co.traynor.privategallery.core.browser.v2.EncryptedBrowserHistoryStore(File(filesDir, "browser-history"), key).list() }.getOrDefault(emptyList())
            key.fill(0)
            runOnUiThread { onLoaded(if (hideContent) emptyList() else values) }
        }
    }

    private fun clearBrowserHistory(onComplete: () -> Unit) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { uk.co.traynor.privategallery.core.browser.v2.EncryptedBrowserHistoryStore(File(filesDir, "browser-history"), key).clear() }
            key.fill(0)
            runOnUiThread { onComplete() }
        }
    }

    /** Hidden presentation/work has already been revoked; authentication may remain valid. Primary authority is checked here, not by a UI route flag. */
    private fun leaveHiddenToDestination(destination: AppNavigationDestination) {
        val hiddenAuthorized = retained.hidden.selected && retained.hidden.session.isUnlocked
        if (!hiddenAuthorized && (!session.isUnlocked || sessionKey == null)) return
        when (destination) {
            AppNavigationDestination.GALLERY -> { openNonBrowser(Route.GALLERY); mediaAccessAvailable = hasDeviceMediaAccess() }
            AppNavigationDestination.BROWSER -> openBrowser()
            AppNavigationDestination.SETTINGS -> openSettings()
            else -> Unit // Vault/Favourite never hand off Hidden data to Primary.
        }
    }

    /** Explicit destination uses only independent Primary authority; Hidden keeps its own timeout. */
    private fun returnToPrimaryVault() = authenticatePrimaryDestination(Route.VAULT)

    private fun authenticatePrimaryDestination(destination: Route) {
        require(destination == Route.VAULT || destination == Route.GALLERY)
        retained.hidden.outside()
        retained.hidden.selected = false
        retained.primaryGallery = false
        if (session.isUnlocked && sessionKey != null) {
            openNonBrowser(destination)
            return
        }
        lockPrimary(revokeHidden = false)
        retained.afterAuthentication = destination
        route = if (keys.isConfigured) Route.LOCK else Route.SETUP
    }

    private fun cancelGalleryAuthentication() {
        if(!retained.hidden.selected) return
        biometricAttempts.lock()
        activeBiometricPrompt?.cancelAuthentication()
        activeBiometricPrompt=null
        retained.primaryGallery=false
        retained.afterAuthentication=Route.VAULT
        retained.hidden.select()
        route=Route.GALLERY
    }

    private fun selectGallerySource(primary: Boolean) {
        revokePhoneTransfers()
        primaryCopyAccess?.close();primaryCopyAccess=null
        retained.primaryGallery = primary
        if (!primary) mediaAccessAvailable = hasDeviceMediaAccess()
        if (!primary && retained.hidden.selected && retained.hidden.session.isUnlocked) {
            retained.hidden.outside()
            openNonBrowser(Route.GALLERY)
            return
        }
        if (primary && retained.hidden.selected) retained.hidden.outside()
        if (!session.isUnlocked || sessionKey == null) {
            lockPrimary(revokeHidden = false)
            retained.afterAuthentication = Route.GALLERY
            route = if (keys.isConfigured) Route.LOCK else Route.SETUP
        } else openNonBrowser(Route.GALLERY)
    }

    private fun openSettings() {
        settingsStartInAppearance = false
        revokePhoneTransfers()
        primaryCopyAccess?.close();primaryCopyAccess=null
        vpnProfileStatus = wireGuardEngine.diagnosticSummary()
        leaveBrowserIfOpen()
        route = Route.SETTINGS
        if (!retained.hidden.selected) refreshVpnProfiles()
    }

    private fun openNonBrowser(destination: Route) {
        dismissNovaBlackScreen()
        revokePhoneTransfers()
        primaryCopyAccess?.close();primaryCopyAccess=null
        leaveBrowserIfOpen()
        route = destination
    }

    private fun leaveBrowserIfOpen() {
        hiddenBrowserOwner?.close()
        if (route != Route.BROWSER) return
        if(primarySessionRetainedForNova()) {
            browserVpnDisconnectJob?.cancel()
            return
        }
        // Leaving only starts the owned-tunnel grace period. Cancelling the existing WebView
        // load here left modern single-page apps with their shell/background but no application
        // state when Browser was reopened during that grace period.
        stopBrowserLoadingFor(BrowserWebViewLifecycleEvent.LEAVE_BROWSER)
        browserWebView?.let { BrowserCallbackBindings.recordAcceptance(it, "WEBVIEW_LIFECYCLE", mapOf("reason" to "browser_destination_leave")) }
        scheduleOwnedVpnDisconnect()
    }

    private fun stopBrowserLoadingFor(event: BrowserWebViewLifecycleEvent) {
        val webView = browserWebView ?: return
        if (!BrowserWebViewLifecyclePolicy.shouldStopLoading(event)) return
        if (event == BrowserWebViewLifecycleEvent.VPN_NOT_CONNECTED) {
            BrowserCallbackBindings.recordDiagnostic(
                webView,
                BrowserDiagnosticsPolicy.vpnGateStopLoading(browserVpnState.name),
            )
            BrowserCallbackBindings.recordAcceptance(webView, "REQUEST_BLOCKED_BY_VPN_GATE", mapOf("state" to browserVpnState.name.lowercase()), true)
        }
        webView.stopLoading()
    }

    private fun scheduleOwnedVpnDisconnect() {
        browserVpnController.onAppBackgrounded(System.currentTimeMillis())
        browserVpnState = browserVpnController.state
        browserVpnDisconnectJob?.cancel()
        browserVpnDisconnectJob = lifecycleScope.launch {
            delay(30_000)
            browserVpnController.tick(System.currentTimeMillis())?.let { onVpnStateObserved(it) }
        }
    }

    private fun onVpnStateObserved(state: VpnConnectionState) {
        browserVpnState = browserVpnController.onEngineState(state)
        vpnProfileStatus = wireGuardEngine.diagnosticSummary()
        browserV2Session.enforceNetworkPolicy()
        retryPendingNovaPrivateApp()
        if (wireGuardEngine.ownsTunnel) {
            // The service is a task-removal hook only; background-start restrictions must never
            // affect the confirmed tunnel or Browser's fail-closed state.
            runCatching { startService(Intent(this, VpnOwnershipService::class.java)) }
        } else {
            stopService(Intent(this, VpnOwnershipService::class.java))
        }
    }

    private fun refreshVpnProfiles() {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val summaries = runCatching { VpnProfileRepository(File(filesDir, "vpn-profiles"), key).summaries() }.getOrDefault(emptyList())
            key.fill(0)
            runOnUiThread { vpnProfiles = summaries }
        }
    }

    private fun selectVpnProfile(profileId: String) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val profile = runCatching {
                VpnProfileRepository(File(filesDir, "vpn-profiles"), key).also { it.select(profileId) }.snapshot().profiles.single { it.id == profileId }
            }.getOrNull()
            key.fill(0)
            runOnUiThread {
                if (profile == null) {
                    vpnProfileStatus = "Unable to select WireGuard profile."
                    return@runOnUiThread
                }
                browserWebView?.stopLoading()
                browserVpnController.onLock()
                browserVpnController.select(profile)
                browserVpnState = browserVpnController.state
                vpnProfileStatus = "WireGuard profile selected."
                refreshVpnProfiles()
            }
        }
    }

    private fun removeVpnProfile(profileId: String) {
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { VpnProfileRepository(File(filesDir, "vpn-profiles"), key).remove(profileId) }
            key.fill(0)
            runOnUiThread {
                vpnProfileStatus = if (result.isSuccess) "WireGuard profile removed." else "Select another profile before removing the active profile."
                refreshVpnProfiles()
            }
        }
    }

    private fun invalidatePrimaryBrowserPresentation() {
        cancelPendingNovaPrivateApp()
        novaRecentsRequested=0
        revokePhoneTransfers()
        browserPresentationGeneration++
        clearBrowserUploadCopies()
        browserVpnDisconnectJob?.cancel()
        browserV2Session.destroyAll()
        browserWebView?.apply {stopLoading();destroy()};browserWebView=null
    }

    private fun openBrowser() {
        if (retained.hidden.selected) {
            if (!hiddenHomeNetworkingAvailable || !retained.hidden.authenticated ||
                !retained.hidden.session.isUnlocked || hideContent || !activityResumed) return
            invalidatePrimaryBrowserPresentation()
            retained.hidden.outside()
            retained.hidden.destination = Route.BROWSER
            route = Route.BROWSER
            return
        }
        novaPrimaryBrowserClosed=false
        revokePhoneTransfers()
        primaryCopyAccess?.close();primaryCopyAccess=null
        browserVpnPreparing = browserRequireVpn
        browserVpnPermissionRequired = false
        route = Route.BROWSER
        browserVpnDisconnectJob?.cancel()
        val ownerKey = sessionKey ?: return
        // Explicit authenticated foreground entry may follow a detached-browser Android pause.
        // Existing resumeForeground still enforces the unchanged VPN/renderer gate.
        if(primarySessionRetainedForNova())browserV2Session.resumeForeground()
        val ownerGeneration = browserPresentationGeneration
        val key = ownerKey.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val profile = runCatching {
                VpnProfileRepository(File(filesDir, "vpn-profiles"), key).snapshot().let { snapshot ->
                    snapshot.profiles.singleOrNull { it.id == snapshot.activeProfileId }
                }
            }.getOrNull()
            key.fill(0)
            runOnUiThread {
                if(retained.hidden.selected || route != Route.BROWSER || sessionKey !== ownerKey ||
                    !session.isUnlocked || browserPresentationGeneration != ownerGeneration ||
                    !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@runOnUiThread
                browserVpnController.select(profile)
                browserVpnState = browserVpnController.enterBrowser(false, browserRequireVpn, System.currentTimeMillis())
                browserVpnPreparing = false
                if (browserRequireVpn && browserAutoConnectVpn && profile != null) requestBrowserVpnPermissionOrConnect()
            }
        }
    }

    private fun requestBrowserVpnPermissionOrConnect() {
        if(BuildConfig.NOVAOS_TEST_EDITION)return
        if(retained.hidden.selected && !hiddenHomeNetworkingAvailable)return
        if(vpnPermissionWasHidden)return // A foreground replacement waits for the existing OS request.
        if (browserVpnController.state in setOf(VpnConnectionState.CONNECTING, VpnConnectionState.RECONNECTING)) return
        val permissionIntent = VpnService.prepare(this)
        browserVpnPermissionRequired = permissionIntent != null
        if (permissionIntent != null) {
            // Android owns this confirmation. NovaOS never stops another app's VPN itself.
            vpnPermissionWasHidden = retained.hidden.selected
            hiddenVpnPermissionMode = if (vpnPermissionWasHidden) hiddenBrowserOwner?.mode else null
            primaryAppVpnConsentOwner=novaPrivateAppLaunch?.takeIf{!vpnPermissionWasHidden && it.authenticated && it.current()}
            try {vpnPermissionLauncher.launch(permissionIntent)}catch(failure:Exception){primaryAppVpnConsentOwner=null;throw failure}
        } else connectBrowserVpn()
    }

    private fun importWireGuardProfile() {
        if(BuildConfig.NOVAOS_TEST_EDITION||retained.hidden.selected||hideContent||!session.isUnlocked)return
        val identity=sessionKey ?: return
        val epoch=session.captureAuthenticationEpoch()
        val current={sessionKey===identity&&session.isAuthenticationCurrent(epoch)&&!retained.hidden.selected&&!hideContent}
        if(!current())return
        pendingVpnImportAuthority=current
        try{vpnProfileDocumentLauncher.launch(arrayOf("application/octet-stream", "text/plain", "application/wireguard"))}
        catch(_:Exception){pendingVpnImportAuthority=null;vpnProfileStatus="Unable to open the file picker."}
    }

    internal fun openIPVanishSetup():Boolean {
        if(BuildConfig.NOVAOS_TEST_EDITION||retained.hidden.selected||hideContent||!session.isUnlocked||sessionKey==null||route!=Route.SETTINGS)return false
        // Explicit external account portal, never a special direct-network WebView or VPN exemption.
        return runCatching {
            val view=Intent(Intent.ACTION_VIEW,Uri.parse(uk.co.traynor.privategallery.core.vpn.IPVANISH_ACCOUNT_URL)).addCategory(Intent.CATEGORY_BROWSABLE)
            startActivity(Intent.createChooser(view,"Open official IPVanish account"))
        }.isSuccess
    }

    private fun connectBrowserVpn() {
        if(BuildConfig.NOVAOS_TEST_EDITION)return
        if(retained.hidden.selected && !hiddenHomeNetworkingAvailable)return
        if (retained.hidden.selected && (hiddenBrowserOwner?.mode != uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy.Mode.VPN_ONLY || !retained.hidden.session.isUnlocked || route != Route.BROWSER)) return
        browserVpnPermissionRequired = false
        if (browserVpnController.state in setOf(VpnConnectionState.CONNECTING, VpnConnectionState.RECONNECTING)) return
        // Explicit permission/retry action connects even when automatic connection is disabled.
        browserVpnState = browserVpnController.enterBrowser(true, retained.hidden.selected || browserRequireVpn, System.currentTimeMillis())
    }

    private fun finishSetup() {
        route = retained.afterAuthentication
    }

    private fun finishRecoveryKeySetup(confirmation: CharArray): Result<Unit> = runCatching {
        check(canUseRecoverySetup())
        val owner = checkNotNull(sessionKey) { "Unlock Nova Space first" }
        val epoch = session.captureAuthenticationEpoch()
        recoveryKeys.confirm(confirmation, owner) { commit ->
            synchronized(phoneTransferGate) {
                check(sessionKey === owner && session.isAuthenticationCurrent(epoch) && !hideContent) {
                    "Recovery confirmation interrupted"
                }
                commit()
            }
        }
        pendingRecoveryKey?.fill('\u0000')
        pendingRecoveryKey = null
        retained.recoverySetupTransfer.clear()
        recoveryClipboard.clear()
        route = if (biometricAvailable) Route.BIOMETRIC_SETUP else retained.afterAuthentication
    }.also { confirmation.fill('\u0000') }

    /** Pending setup restarts only after legitimate Primary authentication. */
    private fun prepareRecoveryKeyIfNeeded(): Boolean {
        if (!RecoveryKeySetupPolicy.shouldShowAfterUnlock(recoveryKeys.setupState)) return false
        val owner = checkNotNull(sessionKey)
        val epoch = session.captureAuthenticationEpoch()
        pendingRecoveryKey?.fill('\u0000')
        val commit: ((() -> Unit) -> Unit) = { action ->
            synchronized(phoneTransferGate) {
                check(sessionKey === owner && session.isAuthenticationCurrent(epoch) && !hideContent)
                action()
            }
        }
        val transfer = retained.recoverySetupTransfer
        pendingRecoveryKey = recoveryKeys.pendingIdentity?.let { transfer.revealKey(it, owner) }
            ?: run {
                val generated = if (recoveryKeys.setupState == RecoverySetupState.PENDING_CONFIRMATION) {
                    recoveryKeys.restartPending(owner, commit)
                } else {
                    recoveryKeys.create(owner, commit)
                }
                try {
                    transfer.rememberKey(checkNotNull(recoveryKeys.pendingIdentity), generated, owner)
                    generated
                } catch (failure: Throwable) {
                    generated.fill('\u0000')
                    throw failure
                }
            }
        return true
    }

    private fun applyAutoLockTimeout(timeout: AutoLockTimeout) {
        autoLockTimeout = timeout
        session.setTimeout(timeout)
        appSettings.edit().putString("auto-lock-timeout", AutoLockPreference.encode(timeout)).apply()
    }

    private fun applyTheme(theme: AppTheme) {
        val stored=ThemePreference.encode(theme)
        val access=homeThemeAccess
        if(access!=null&&access.current()&&
            (access.owner==uk.co.traynor.privategallery.core.evidence.EvidenceCatalog.Owner.HIDDEN)==nativeThemeUsesHidden()) {
            homeThemeData?.setTheme(stored)
        } else if(!nativeThemeUsesHidden()) {
            // Concealed/native settings can precede admission to the encrypted Home model.
            if(appSettings.edit().putString("app-theme",stored).putString("app-theme-home-pending",stored).commit())appTheme=theme
        }
    }

    private fun applyBrowserSearchEngine(engine: BrowserSearchEngine) {
        browserSearchEngine = engine
        appSettings.edit().putString("browser-search-engine", engine.name).apply()
    }

    private fun applyClearBrowserDataOnLock(enabled: Boolean) {
        // Publish the setting only after durable acknowledgement so restart preserves the requested retention policy.
        if(appSettings.edit().putBoolean("browser-clear-data-on-lock", enabled).commit())clearBrowserDataOnLock=enabled
    }

    private fun applyBrowserSaveHistory(enabled: Boolean) {
        browserSaveHistory = enabled
        appSettings.edit().putBoolean("browser-save-history", enabled).apply()
    }

    private fun recordBrowserHistory(title: String, url: String) {
        if (!browserSaveHistory) return
        val key = sessionKey?.copyOf() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val saved = uk.co.traynor.privategallery.core.browser.v2.recordBrowserHistoryVisit(
                    uk.co.traynor.privategallery.core.browser.v2.EncryptedBrowserHistoryStore(File(filesDir, "browser-history"), key), title, url)
                if (!saved) android.util.Log.w("PrivateGalleryBrowser", "Browser history write failed (nonfatal)")
            } finally { key.fill(0) }
        }
    }

    private fun applyBrowserAutoConnectVpn(enabled: Boolean) {
        browserAutoConnectVpn = enabled
        appSettings.edit().putBoolean("browser-vpn-auto-connect", enabled).apply()
    }

    private fun applyBrowserRequireVpn(enabled: Boolean) {
        browserRequireVpn = enabled
        browserV2Session.enforceNetworkPolicy()
        appSettings.edit().putBoolean("browser-vpn-required", enabled).apply()
    }

    /** Clears only WebView-managed browsing state; it never touches encrypted Vault storage. */
    private fun clearBrowserData() {
        browserV2Session.clearWebData()
        // Bookmarks are intentionally separate encrypted user data and remain untouched.
        clearBrowserHistory {}
        browserWebView?.apply {
            stopLoading()
            clearHistory()
            clearCache(true)
            clearFormData()
        }
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }

    // System Back is owned by the Compose destination handlers, including browser
    // history/fullscreen. A legacy Activity override bypasses gesture dispatch.

    private fun hasDeviceMediaAccess(): Boolean {
        val images = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        } else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val videos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else images
        val selected = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        return DeviceGalleryPolicy.canBrowse(images, videos, selected)
    }

    private fun requestDeviceMediaAccess() {
        val permissions = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        mediaPermissionContract.launch(mediaPermissionLauncher,permissions)
    }

    internal fun clearDisposablePrimaryPreviews(done:(Result<Long>)->Unit) {
        val identity=sessionKey ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val result=runCatching {check(session.isUnlocked&&sessionKey===identity);synchronized(previewCacheLock){previewDisk.clearDisposable()}}
            withContext(Dispatchers.Main){if(sessionKey===identity&&session.isUnlocked&&!hideContent){previewMemory.evictAll();deviceGallery.clearThumbnailCache();done(result)}}
        }
    }

    internal fun primaryStorageSummary(done:(Result<uk.co.traynor.privategallery.core.media.VaultStorageSummary>)->Unit) {
        val identity=sessionKey ?: return
        val key=identity.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {check(session.isUnlocked && sessionKey===identity);AndroidVaultRepository(applicationContext,key).storageSummary()}} finally {key.fill(0)}
            withContext(Dispatchers.Main){if(sessionKey===identity && session.isUnlocked && !hideContent)done(result)}
        }
    }

    internal fun primaryMediaDetails(id:String,done:(Result<VaultItem>)->Unit) {
        val identity=sessionKey ?: return
        val key=identity.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {check(session.isUnlocked && sessionKey===identity);AndroidVaultRepository(applicationContext,key).items().first {it.id==id}}} finally {key.fill(0)}
            withContext(Dispatchers.Main){if(sessionKey===identity && session.isUnlocked && !hideContent)done(result)}
        }
    }
    internal fun adjustPrimaryMediaDate(id:String,time:Long?,zone:String?,done:(Result<Unit>)->Unit) {
        val identity=sessionKey ?: return
        val key=identity.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {
                check(session.isUnlocked && sessionKey===identity && !hideContent)
                AndroidVaultRepository(applicationContext,key).adjustMediaDate(id,time,zone) {publish->
                    kotlinx.coroutines.runBlocking(Dispatchers.Main.immediate) {
                        check(session.isUnlocked && sessionKey===identity && !hideContent);publish()
                    }
                }
            }} finally {key.fill(0)}
            withContext(Dispatchers.Main){if(sessionKey===identity && session.isUnlocked && !hideContent)done(result)}
        }
    }

    internal fun loadPrimaryMediaSort(done:(MediaSort)->Unit) {
        val identity=sessionKey
        val key=identity?.copyOf()
        if(key==null||!session.isUnlocked){done(MediaSort.NEWEST);return}
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try{runCatching { MediaSort.decode(AndroidVaultRepository(applicationContext,key).presentationSort()) }.getOrDefault(MediaSort.NEWEST)}finally{key.fill(0)}
            withContext(Dispatchers.Main){if(sessionKey===identity&&session.isUnlocked)done(result)}
        }
    }
    internal fun savePrimaryMediaSort(value:MediaSort) {
        val identity=sessionKey ?: return
        val key=identity.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            try{runCatching { if(sessionKey===identity&&session.isUnlocked)AndroidVaultRepository(applicationContext,key).presentationSort(value.name) }}finally{key.fill(0)}
        }
    }

    private fun deviceMediaPages(albumId: String?): Flow<PagingData<DeviceMediaItem>> =
        if (hideContent) kotlinx.coroutines.flow.flowOf(PagingData.empty()) else deviceGallery.pagedItems(albumId,MediaSort.decode(getSharedPreferences("private-gallery-media-ui",MODE_PRIVATE).getString("phone-sort",null)))

    private fun hasDeviceThumbnailAccess(kind: DeviceMediaKind):Boolean {
        val permission=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU) {
            if(kind==DeviceMediaKind.VIDEO) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_MEDIA_IMAGES
        } else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this,permission)==PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT>=Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
             ContextCompat.checkSelfPermission(this,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)==PackageManager.PERMISSION_GRANTED)
    }

    private fun loadDeviceThumbnail(item: DeviceMediaItem, onLoaded: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) {
        val selectedHidden=retained.hidden.selected
        val hidden=retained.hidden.session
        val hiddenAuth=if(selectedHidden)runCatching {hidden.authentication()}.getOrNull() else null
        val primaryOwner=sessionKey
        val generation=phoneTransferGeneration
        val concealment=previewConcealmentEpoch
        val cacheEpoch=deviceGallery.captureThumbnailEpoch()
        fun current():Boolean {
            if(hideContent||!activityResumed||privacyCoverVisible()||route!=Route.GALLERY||retained.primaryGallery||
                retained.hidden.visible||retained.hidden.selected!=selectedHidden||
                phoneTransferGeneration!=generation||previewConcealmentEpoch!=concealment||
                !deviceGallery.isThumbnailEpochCurrent(cacheEpoch)||!hasDeviceThumbnailAccess(item.kind))return false
            return if(selectedHidden)hiddenAuth!=null&&retained.hidden.authenticated&&
                retained.hidden.session===hidden&&hidden.isAuthenticationCurrent(hiddenAuth)
            else primaryOwner!=null&&sessionKey===primaryOwner&&session.isUnlocked
        }
        if(!current()){onLoaded(null);return}
        lifecycleScope.launch(Dispatchers.IO) {
            val thumbnail = deviceGallery.thumbnail(item,360,cacheEpoch)?.asImageBitmap()
            runOnUiThread { onLoaded(if(current())thumbnail else null) }
        }
    }

    private fun applyHideContent(hidden: Boolean) {
        dismissNovaBlackScreen()
        if (hidden == hideContent) return
        cancelPendingNovaPrivateApp()
        novaRecentsRequested=0
        if (hidden) { closeEvidenceLocker();hideGate = true; hideContent = true }
        check(appSettings.edit().putString("hide-content", hidden.toString()).commit()) { "Unable to save privacy setting" }
        if (!hidden) { hideContent = false; hideGate = false }
        browserPresentationGeneration++
        if (hidden) {
            retireDeviceThumbnails()
            clearExternalEdit()
            generationJobs.toList().forEach { it.cancel() }
            clearBrowserUploadCopies()
            browserFullscreenExit?.invoke()
            browserFullscreenExit = null
            browserV2Session.destroyAll()
            previewJobs.toList().forEach { it.cancel() }
            previewMemory.snapshot().values.forEach { if (it.isMutable && !it.isRecycled) it.eraseColor(android.graphics.Color.TRANSPARENT) }
            previewMemory.evictAll()
            previewKeys.clear()
            browserBookmarks = emptyList()
        }
        browserV2Session.recordAcceptanceUiEvent(if (hidden) "HIDE_CONTENT_ENABLED" else "HIDE_CONTENT_REVEALED")
        if (!hidden) restoreBrowserPresentation()
    }

    /** Reveal rereads Browser presentation only; it does not reconcile or modify Vault storage. */
    private fun restoreBrowserPresentation() {
        val owner = sessionKey ?: return
        val key = owner.copyOf()
        val generation = ++browserPresentationGeneration
        val before = browserV2Session.metadataSnapshot()
        lifecycleScope.launch(Dispatchers.IO) {
            val bookmarks = runCatching { EncryptedBookmarkStore(File(filesDir, "browser-bookmarks"), key).list() }.getOrDefault(emptyList())
            val browserSession = runCatching { uk.co.traynor.privategallery.core.browser.v2.EncryptedBrowserSessionStore(File(filesDir, "browser-session"), key).load() }.getOrNull()
            key.fill(0)
            runOnUiThread {
                // Ordinary metadata omits app bindings; an app launched during disk IO owns its live session.
                if (!hideContent && !retained.hidden.selected && session.isUnlocked && sessionKey === owner && generation == browserPresentationGeneration &&
                    !browserV2Session.hasPrivateAppTabs() && browserV2Session.metadataSnapshot() == before) {
                    browserBookmarks = bookmarks
                    browserSession?.let(browserV2Session::restoreMetadata)
                }
            }
        }
    }

    private fun applySecretDiscovery(discovered: Boolean) {
        if (appSettings.edit().putBoolean("secret-discovered", discovered).commit()) secretDiscovered = discovered
    }

    private fun verifySecretPin(pin: CharArray): Boolean = try {
        val candidate = keys.unlock(pin)
        try { session.isUnlocked && sessionKey?.let { java.security.MessageDigest.isEqual(candidate, it) } == true }
        finally { candidate.fill(0) }
    } catch (_: Exception) { false } finally { pin.fill('\u0000') }

    private fun authenticateSensitive(completed: (Boolean) -> Unit) {
        if (!session.isUnlocked || sessionKey == null || !biometricEnabled) { completed(false); return }
        cancelSensitiveAuthentication()
        val generation = ++sensitiveGeneration
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (generation != sensitiveGeneration) return
                val candidate = runCatching { result.cryptoObject?.cipher?.let(biometrics::unwrapAuthenticated) }.getOrNull()
                val valid = candidate?.let { session.isUnlocked && sessionKey?.let { owner -> java.security.MessageDigest.isEqual(it, owner) } == true } == true
                candidate?.fill(0)
                sensitivePrompt = null
                completed(valid)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (generation != sensitiveGeneration) return
                sensitivePrompt = null
                completed(false)
            }
        })
        sensitivePrompt = prompt
        runCatching {
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder().setTitle("Confirm owner identity")
                    .setSubtitle("Authenticate to change protected settings")
                    .setNegativeButtonText("Use PIN").build(),
                BiometricPrompt.CryptoObject(biometrics.newDecryptCipher()),
            )
        }.onFailure { if (generation == sensitiveGeneration) { sensitivePrompt = null; completed(false) } }
    }

    private fun cancelSensitiveAuthentication() {
        sensitiveGeneration++
        sensitivePrompt?.cancelAuthentication()
        sensitivePrompt = null
    }

    private fun applyAllowScreenshots(allowed: Boolean) {
        if (route != Route.SETTINGS || retained.hidden.selected || !session.isUnlocked || sessionKey == null ||
            !activityResumed || !captureDeviceUnlocked()) return
        if (!screenPrivacy.setAllowed(allowed)) {
            android.widget.Toast.makeText(this, "The screen capture setting could not be saved.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun currentScreenshotPreference(): Boolean {
        if (!allowScreenshots || route !in setOf(Route.GALLERY, Route.VAULT, Route.FAVOURITE, Route.BROWSER, Route.SETTINGS)) return false
        if (nativeThemeUsesHidden()) {
            return !homeVisible && retained.hidden.authenticated && retained.hidden.session.isUnlocked
        }
        return session.isUnlocked && sessionKey != null
    }

    private fun applyScreenPrivacy(allowed: Boolean = currentScreenshotPreference()) {
        if (allowed && currentScreenshotPreference() && activityResumed && !leavingForeground && captureDeviceUnlocked() &&
            !privacyCoverVisible() && privacyWindows.hasFocus() && permissionWindows.isEmpty() && protectedPages.isEmpty()) {
            if(!privacyWindows.restore(true)) {lock();return}
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            if(!privacyWindows.protect()) {lock();return}
        }
    }

    internal val novaUpdater by lazy { androidx.lifecycle.ViewModelProvider(this)[uk.co.traynor.privategallery.core.update.NovaUpdateModel::class.java] }
    private val updateInstaller = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        novaUpdater.installResult(result.resultCode)
    }
    private var installAfterUpdatePermission = false
    private val updatePermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val granted = packageManager.canRequestPackageInstalls()
        novaUpdater.permissionResult(granted)
        installAfterUpdatePermission = granted
        if (granted) requestUpdateInstall()
    }
    private fun checkForUpdates() { if(!BuildConfig.NOVAOS_TEST_EDITION)novaUpdater.check() }
    private fun downloadUpdate() { if(!BuildConfig.NOVAOS_TEST_EDITION)novaUpdater.download { requestUpdateInstall() } }
    private fun requestUpdateInstall() {
        if(BuildConfig.NOVAOS_TEST_EDITION || isDestroyed || isFinishing || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))return
        installAfterUpdatePermission = false
        novaUpdater.requestInstall({ updateInstaller.launch(it) }, { updatePermission.launch(it) })
    }

    private fun importSelected(uris: List<Uri>, onComplete: (String) -> Unit) =
        importSelected(uris, onComplete, filesEntry = false)

    private fun importSelected(uris: List<Uri>, onComplete: (String) -> Unit, filesEntry: Boolean) {
        if(hideContent || (filesEntry && retained.hidden.selected)) return
        val owner=sessionKey ?: return
        val key=owner.copyOf()
        val generation=phoneTransferGeneration
        val selectedHidden=retained.hidden.selected
        val current={ phoneTransferGeneration==generation && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && !hideGate && sessionKey===owner && session.isUnlocked && retained.hidden.selected==selectedHidden }
        lifecycleScope.launch(Dispatchers.IO) {
            var copied=0
            try {
                val transfer=uk.co.traynor.privategallery.core.vault.PhoneVaultTransfer(applicationContext,key,null,publish={commit -> synchronized(phoneTransferGate) {check(current());commit()}},authorized=current)
                uris.distinct().forEach { uri ->
                    if(current()) runCatching {
                        if(filesEntry) transfer.copy(uri, uk.co.traynor.privategallery.core.backup.PortableArchive.MAX_ITEM,
                            { mime -> uk.co.traynor.privategallery.home2.acceptsPrimaryVaultFile(mime) })
                        else transfer.copy(uri)
                    }.onSuccess { copied++ }
                }
                withContext(Dispatchers.Main) {if(current())onComplete("$copied of ${uris.distinct().size} verified copies. Originals retained.")}
            } finally {key.fill(0)}
        }
    }

    /** Captured before showing confirmation; cannot inherit another unlock, Vault or browser route. */
    internal fun captureBrowserScreenshotAuthority(): () -> Boolean {
        val owner=sessionKey
        val generation=phoneTransferGeneration
        val presentation=browserPresentationGeneration
        val authentication=session.captureAuthenticationEpoch()
        return { owner!=null && sessionKey===owner && phoneTransferGeneration==generation &&
            browserPresentationGeneration==presentation && session.isAuthenticationCurrent(authentication) &&
            !hideContent && !retained.hidden.selected && route==Route.BROWSER && currentScreenshotPreference() &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            (!browserRequireVpn || browserVpnState==VpnConnectionState.CONNECTED) }
    }

    private fun importBrowserSource(source: uk.co.traynor.privategallery.core.vault.VaultImportSource, onComplete: (String) -> Unit) {
        importBrowserSourceResult(source) {result ->onComplete(when(result.getOrNull()) {
            is ImportResult.Imported -> "Saved to Vault."
            is ImportResult.Duplicate -> "Already in Vault."
            else -> "Unable to save to Vault."
        })}
    }

    internal fun privateAppExitToGallery() {
        if(privateAppsController()?.isCurrent()==true)openNonBrowser(Route.VAULT)
    }
    internal fun privateAppLockVault() {
        if(privateAppsController()?.isCurrent()==true)lock()
    }

    internal fun privateAppScreenshotReview(source:uk.co.traynor.privategallery.core.vault.VaultImportSource,
                                            documentCurrent:()->Boolean):uk.co.traynor.privategallery.ui.PrivateAppScreenshotRequest {
        val authority=captureBrowserScreenshotAuthority()
        val owner=sessionKey
        val saved=java.util.concurrent.atomic.AtomicReference<String?>(null)
        val current={authority() && documentCurrent()}
        return uk.co.traynor.privategallery.ui.PrivateAppScreenshotRequest(source,"Nova Space",current,
            save={input,done ->
                if(!current()){input.onConsumed();done(Result.failure(IllegalStateException("Screenshot cancelled")))}
                else importBrowserSourceResult(input.copy(createDistinctCopy=true)) {result ->
                    val item=when(val imported=result.getOrNull()) {
                        is ImportResult.Imported -> imported.item
                        is ImportResult.Duplicate -> imported.existing
                        else -> null
                    }
                    if(current() && item!=null){saved.set(item.id);done(Result.success(item.id))}
                    else done(Result.failure(IllegalStateException("Screenshot unavailable")))
                }
            },read={id ->
                check(current() && owner!=null && id==saved.get())
                val key=checkNotNull(owner).copyOf()
                try {
                    val repo=AndroidVaultRepository(applicationContext,key,authorized=current)
                    val item=repo.items().single {it.id==id}
                    require(item.vaultOnly && item.mimeType=="image/png" && item.state==uk.co.traynor.privategallery.core.vault.VaultItemState.COMPLETE &&
                        item.plaintextSize in 45..uk.co.traynor.privategallery.core.browser.v2.BrowserScreenshotPolicy.MAX_PNG_BYTES.toLong())
                    val bytes=repo.readForViewing(item,cancelled={!current()})
                    if(!current()){bytes.fill(0);error("Screenshot authority expired")}
                    bytes
                } finally {key.fill(0)}
            })
    }

    private fun importBrowserSourceResult(source: uk.co.traynor.privategallery.core.vault.VaultImportSource, onComplete: (Result<ImportResult>) -> Unit) {
        val consumed=java.util.concurrent.atomic.AtomicBoolean(false)
        val consume={if(consumed.compareAndSet(false,true))source.onConsumed()}
        val owner=sessionKey
        val generation=phoneTransferGeneration
        val authentication=session.captureAuthenticationEpoch()
        val current={owner!=null && sessionKey===owner && phoneTransferGeneration==generation &&
            session.isAuthenticationCurrent(authentication) && !hideContent && !retained.hidden.selected &&
            route==Route.BROWSER && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            (!browserRequireVpn || browserVpnState==VpnConnectionState.CONNECTED) && !source.isCancelled()}
        if(!current()) {consume();onComplete(Result.failure(IllegalStateException("Vault save cancelled")));return}
        val key=owner!!.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {
                val publish:((() -> Unit) -> Unit)={commit ->synchronized(phoneTransferGate){check(current());commit()}}
                VaultImportCoordinator(AndroidVaultRepository(applicationContext,key,publish=publish,authorized=current)).acquire(
                    source.copy(onConsumed=consume,isCancelled={!current()},publishIfAllowed={commit ->publish {source.publishIfAllowed(commit)}}))
            }} finally {key.fill(0);consume()}
            runOnUiThread {
                if(current())onComplete(result)
            }
        }.invokeOnCompletion {key.fill(0);consume()}
    }

    private fun loadItems(onLoaded: (List<VaultItem>) -> Unit) {
        if (hideContent) { onLoaded(emptyList()); return }
        val owner = sessionKey ?: run { onLoaded(emptyList()); return }
        val generation = phoneTransferGeneration
        fun authorized() = session.isUnlocked && sessionKey === owner && !hideContent &&
            phoneTransferGeneration == generation && !retained.hidden.visible &&
            (!retained.hidden.selected || (route == Route.GALLERY && retained.primaryGallery))
        if (!authorized()) { onLoaded(emptyList()); return }
        val key = owner.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val items = try { runCatching { AndroidVaultRepository(applicationContext, key).items() }.getOrDefault(emptyList()) }
                finally { key.fill(0) }
            runOnUiThread {
                onLoaded(if (authorized()) items else emptyList())
            }
        }.invokeOnCompletion { key.fill(0) }
    }

    /** Reuse the existing Primary lease authority for Vault work and final UI publication. */
    private fun <T> primaryVaultTask(
        action: (AndroidVaultRepository) -> T,
        completed: (Result<T>) -> Unit,
    ) {
        val identity = sessionKey ?: return
        val epoch = session.captureAuthenticationEpoch()
        val presentation = capturePrimaryEditorAuthority()
        val access = runCatching {
            uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(
                applicationContext, identity, { sessionKey },
                { session.isAuthenticationCurrent(epoch) && presentation() },
                { checkNotNull(sessionKey).copyOf() }, phoneTransferGate,
            )
        }.getOrNull() ?: return
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        access.leases.acquire().use { lease ->
                            check(access.current() && lease.current()) { "Vault operation interrupted" }
                            val repository = AndroidVaultRepository(applicationContext, lease.key(),
                                { commit -> lease.commit { check(access.current()); commit() } },
                                { access.current() && lease.current() })
                            action(repository).also { check(access.current() && lease.current()) }
                        }
                    }
                }
                access.publishIfCurrent { completed(result) }
            } finally { access.close() }
        }.invokeOnCompletion { access.close() }
    }

    private fun loadCollections(onLoaded: (List<VaultCollection>) -> Unit) {
        if (hideContent) { onLoaded(emptyList()); return }
        primaryVaultTask({ it.collections() }) { onLoaded(it.getOrDefault(emptyList())) }
    }

    private fun loadFavouriteCollection(onLoaded: (VaultCollection?) -> Unit) {
        if (hideContent) { onLoaded(null); return }
        primaryVaultTask({ it.migrateLegacyFavourite() }) { onLoaded(it.getOrNull()) }
    }

    private fun setFavouriteCollection(collectionId: String, onComplete: (String) -> Unit) {
        primaryVaultTask({ it.setFavouriteCollection(collectionId) }) {
            onComplete(if (it.isSuccess) "Favourite collection updated." else "Unable to update favourite collection.")
        }
    }

    internal fun updatePrimaryCollectionPresentation(id: String, cover: String?, pin: Boolean?, done: (String) -> Unit) {
        primaryVaultTask({ repository ->
            if (pin != null) repository.pinCollection(id, pin) else repository.setCollectionCover(id, cover)
        }) {
            done(if (it.isSuccess) "Collection updated." else "Collection change failed; media retained.")
        }
    }

    private fun createCollection(name: String, onComplete: (Result<VaultCollection>) -> Unit) {
        primaryVaultTask({ it.createCollection(name) }, onComplete)
    }

    private fun addItemsToCollection(collectionId: String, itemIds: List<String>, onComplete: (String) -> Unit) {
        primaryVaultTask({ it.addItemsToCollection(collectionId, itemIds) }) {
            onComplete(if (it.isSuccess) "Added to collection." else "Unable to update collection.")
        }
    }

    private fun renameCollection(collectionId: String, name: String, onComplete: (String) -> Unit) {
        primaryVaultTask({ it.renameCollection(collectionId, name) }) {
            onComplete(if (it.isSuccess) "Collection renamed." else "Unable to rename collection.")
        }
    }

    private fun deleteCollection(collectionId: String, onComplete: (String) -> Unit) {
        primaryVaultTask({ it.deleteCollection(collectionId) }) {
            onComplete(if (it.isSuccess) "Collection deleted. Vault media was retained." else "Unable to delete collection.")
        }
    }

    private fun removeItemsFromCollection(collectionId: String, itemIds: List<String>, onComplete: (String) -> Unit) {
        primaryVaultTask({ repository -> itemIds.forEach { repository.removeItemFromCollection(collectionId, it) } }) {
            onComplete(if (it.isSuccess) "Removed from collection. Vault media was retained." else "Unable to update collection.")
        }
    }

    private fun loadCollectionItems(collectionId: String, onLoaded: (List<VaultItem>) -> Unit) {
        if (hideContent) { onLoaded(emptyList()); return }
        primaryVaultTask({ it.itemsInCollection(collectionId) }) { onLoaded(it.getOrDefault(emptyList())) }
    }

    private fun moveSelected(uris: List<Uri>, onComplete: (String) -> Unit) =
        transferDeviceMedia(uris, true, { _, _ -> }, onComplete)

    @Composable internal fun PhotoIntelligenceEntry(modifier: Modifier = Modifier){
        if(!retained.hidden.selected || retained.primaryGallery || !retained.hidden.authenticated ||
            !retained.hidden.session.isUnlocked || hideContent || !activityResumed || route!=Route.GALLERY)return
        // Only expose when the explicit model packaging stage supplied the files.
        // Exact bytes and hashes are checked again before opening native inference.
        val provisioned=remember {
            runCatching { assets.list("photointelligence")?.toSet()?.containsAll(
                setOf("semantic-uint8.onnx","sensitive.onnx","tokenizer.json"))==true }.getOrDefault(false)
        }
        if(!provisioned)return
        var review by remember { mutableStateOf<(() -> Boolean)?>(null) }
        TextButton(modifier = modifier, onClick={
            val hidden=retained.hidden.session
            val auth=hidden.authentication()
            val generation=phoneTransferGeneration
            val captured={
                phoneTransferGeneration==generation && route==Route.GALLERY && activityResumed &&
                    !hideGate && retained.hidden.selected && !retained.primaryGallery &&
                    !retained.hidden.visible && retained.hidden.authenticated &&
                    retained.hidden.session===hidden && hidden.isAuthenticationCurrent(auth)
            }
            if(captured())review=captured
        }){Text("Offline Photo Intelligence", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)}
        review?.let { current->
            uk.co.traynor.privategallery.core.photointelligence.PhotoDeviceReviewHost(
                authorityCurrent=current,
                onTransfer={uris,revision,primaryGrant,sizes,progress,done->
                    if(!current())done("Photo review expired. Originals retained.")
                    else transferDeviceMediaChecked(uris,true,progress,done,current,revision,primaryGrant,sizes)
                },authorizePrimary=if(!keys.isConfigured)null else ({pin,reviewConsent->
                    try {
                        // Independent credential; never install the key in Primary session state.
                        val now=android.os.SystemClock.elapsedRealtime()
                        val previous=privateAppPinAttemptAt.get()
                        check(current()&&reviewConsent()&&(previous<0||now-previous>=1_000)&&privateAppPinAttemptAt.compareAndSet(previous,now))
                        val key=keys.unlock(pin)
                        try {
                            check(current()&&reviewConsent())
                            uk.co.traynor.privategallery.core.photointelligence.PhotoPrimaryDestinationGrant(
                                key,android.os.SystemClock::elapsedRealtime,{current()&&reviewConsent()})
                        }finally{key.fill(0)}
                    }catch(_:Exception){null}finally{pin.fill('\u0000')}
                }),onClose={review=null})
        }
    }
    private data class VaultPhotoEntry(
        val source:uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSource,
        val hiddenCurrent:()->Boolean,
        val primaryCurrent:()->Boolean,
        val close:()->Unit,
        val move:(suspend (List<uk.co.traynor.privategallery.core.photointelligence.PhotoReviewPolicy.Item>,()->Boolean,(Int,Int)->Unit)->String)?=null,
        val indexAccess:(()->uk.co.traynor.privategallery.core.evidence.EvidenceAccess?)?=null,
    )

    /** Vault review is available solely inside the already authenticated
     * Hidden workspace. Primary entry additionally requires its exact independent
     * current key identity; no fallback from Hidden auth to Primary. */
    @Composable internal fun VaultPhotoIntelligenceEntry(primary:Boolean, modifier: Modifier = Modifier){
        if(!retained.hidden.selected || retained.primaryGallery!=primary || !retained.hidden.authenticated ||
            retained.hidden.visible || !retained.hidden.session.isUnlocked || hideContent || !activityResumed ||
            route!=Route.GALLERY || (primary && (!session.isUnlocked || sessionKey==null)))return
        val provisioned=remember {
            runCatching { assets.list("photointelligence")?.toSet()?.containsAll(
                setOf("semantic-uint8.onnx","sensitive.onnx","tokenizer.json"))==true }.getOrDefault(false)
        }
        if(!provisioned)return
        var entry by remember { mutableStateOf<VaultPhotoEntry?>(null) }
        TextButton(modifier = modifier, onClick={
            if(entry==null)runCatching {
                val hidden=retained.hidden.session
                val auth=hidden.authority()
                val generation=phoneTransferGeneration
                val hiddenCurrent={
                    route==Route.GALLERY && phoneTransferGeneration==generation && activityResumed && !hideGate &&
                        retained.hidden.selected && retained.primaryGallery==primary && !retained.hidden.visible &&
                        retained.hidden.authenticated && retained.hidden.session===hidden && hidden.isAuthorityCurrent(auth)
                }
                check(hiddenCurrent())
                if(primary){
                    val owner=checkNotNull(sessionKey)
                    val primaryCurrent={hiddenCurrent()&&sessionKey===owner&&session.isUnlocked}
                    check(primaryCurrent())
                    val access=uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess(applicationContext,hidden)
                    try{
                        access.authorize(owner)
                        check(primaryCurrent()&&access.isPhotoReviewAuthorized())
                        val source=uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSource.primary(access,hiddenCurrent,primaryCurrent)
                        // A separate exact Primary EvidenceAccess is minted only when the
                        // protected owner explicitly chooses qualified encrypted indexing.
                        val primaryAuthentication=session.captureAuthenticationEpoch()
                        val indexAllowed={primaryCurrent()&&session.isAuthenticationCurrent(primaryAuthentication)&&access.isPhotoReviewAuthorized()}
                        val indexFactory={
                            if(indexAllowed())uk.co.traynor.privategallery.core.evidence.EvidenceAccess.primary(
                                applicationContext,owner,{sessionKey},indexAllowed,{checkNotNull(sessionKey).copyOf()},phoneTransferGate)
                            else null
                        }
                        entry=VaultPhotoEntry(source,hiddenCurrent,primaryCurrent,access::close,indexAccess=indexFactory,move={items,cancelled,progress->
                            if(primaryHiddenTransferBusy||!primaryCurrent()||cancelled())"Transfer unavailable. Originals retained."
                            else {
                                primaryHiddenTransferBusy=true
                                try {
                                    val result=withContext(Dispatchers.IO){
                                        access.transferReviewedPhotos(items,{cancelled()||!primaryCurrent()}){done,total->
                                            runOnUiThread{if(primaryCurrent()&&!cancelled())progress(done,total)}
                                        }
                                    }
                                    "${result.verified}/${result.total} verified Hidden copies; ${result.moved} Nova Space originals moved to Recently Deleted; ${result.failed} failed. Remaining originals retained."
                                } finally {primaryHiddenTransferBusy=false}
                            }
                        })
                    }catch(failure:Throwable){access.close();throw failure}
                }else{
                    val repository=uk.co.traynor.privategallery.core.hidden.HiddenRepository(applicationContext,hidden)
                    val source=uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSource.hidden(repository,hiddenCurrent)
                    val indexFactory={
                        if(hiddenCurrent())uk.co.traynor.privategallery.core.evidence.EvidenceAccess.hidden(applicationContext,hidden,hiddenCurrent)
                        else null
                    }
                    entry=VaultPhotoEntry(source,hiddenCurrent,{false},{},indexAccess=indexFactory)
                }
            }
        }){Text(if(primary)"Review Nova Vault photos" else "Review Hidden Vault photos", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)}
        entry?.let{current->
            DisposableEffect(current){onDispose{current.close()}}
            uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReviewHost(
                current.source,current.hiddenCurrent,current.primaryCurrent,onClose={entry=null;current.close()},onMove=current.move,indexAccess=current.indexAccess)
        }
    }

    internal fun transferDeviceMedia(
        uris: List<Uri>,
        move: Boolean,
        onProgress: (Int, Int) -> Unit,
        onComplete: (String) -> Unit,
    ) = transferDeviceMediaChecked(uris,move,onProgress,onComplete,null,null)

    private fun transferDeviceMediaChecked(
        uris: List<Uri>,
        move: Boolean,
        onProgress: (Int, Int) -> Unit,
        onComplete: (String) -> Unit,
        reviewAuthority: (() -> Boolean)?,
        sourceCurrent: ((Uri) -> Boolean)?,
        primaryGrant: uk.co.traynor.privategallery.core.photointelligence.PhotoPrimaryDestinationGrant? = null,
        reviewedSizes: Map<Uri,Long>? = null,
    ) {
        if(primaryGrant!=null && (sourceCurrent==null || !primaryGrant.unclaimed() ||
            reviewedSizes==null || reviewedSizes.keys!=uris.toSet() ||
            reviewedSizes.values.any{!uk.co.traynor.privategallery.core.photointelligence.ReviewedPhotoInputStream.validSize(it)})){
            onComplete("Nova Space destination unavailable. Originals retained.");return
        }
        if(sourceCurrent!=null && (reviewAuthority?.invoke()!=true || !retained.hidden.selected ||
            !retained.hidden.authenticated || retained.primaryGallery || !move)){
            onComplete("Photo review unavailable. Originals retained.");return
        }
        if (hideContent || phoneMoveBusy || route != Route.GALLERY ||
            (retained.hidden.selected && (!retained.hidden.authenticated || retained.primaryGallery))) {
            onComplete("Gallery transfer unavailable or already in progress.")
            return
        }
        val owner = sessionKey
        val generation=phoneTransferGeneration
        val hiddenSelected = retained.hidden.selected
        if(!hiddenSelected && owner==null) {onComplete("Unlock Nova Space first. Originals retained.");return}
        val hidden = retained.hidden.session
        val operation = if (hiddenSelected) runCatching { hidden.beginOperation() }.getOrNull() else null
        if (hiddenSelected && operation == null) { onComplete("Unlock Hidden first. Originals retained."); return }
        // Keep the authenticated Hidden presentation and its operation scope
        // while routing the write to the independently authorized Primary key.
        val targetHidden=hiddenSelected&&primaryGrant==null
        val key=if(primaryGrant!=null)runCatching{primaryGrant.claim()}.getOrElse {
            operation?.close();onComplete("Nova Space destination unavailable. Originals retained.");return
        } else if(hiddenSelected)null else checkNotNull(owner).copyOf()
        val current = { (primaryGrant?.current()!=false) && (reviewAuthority?.invoke()!=false) && phoneTransferGeneration==generation && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && !hideGate && (hiddenSelected || (sessionKey === owner && session.isUnlocked)) &&
            route==Route.GALLERY && !(retained.hidden.selected && retained.primaryGallery) && !retained.hidden.visible && retained.hidden.selected == hiddenSelected && (!hiddenSelected || hidden.isCurrent(operation)) }
        phoneMoveBusy = true
        lifecycleScope.launch(Dispatchers.IO) {
            val sources = mutableListOf<Uri>()
            var verified = 0
            try {
                var guardedUri:Uri?=null
                fun sourceApproved(uri:Uri)=sourceCurrent?.invoke(uri)!=false
                val transfer=uk.co.traynor.privategallery.core.vault.PhoneVaultTransfer(applicationContext,key,if(targetHidden)hidden else null, publish={commit -> synchronized(phoneTransferGate) {
                    check(current())
                    guardedUri?.let {check(sourceApproved(it))}
                    commit()
                }}, authorized=current)
                val selected = uris.distinct()
                for ((index, uri) in selected.withIndex()) {
                    if (!current()) break
                    try {
                        guardedUri=if(sourceCurrent!=null)uri else null
                        check(sourceApproved(uri))
                        val item=if(primaryGrant!=null)transfer.copyReviewedPhoto(uri,checkNotNull(reviewedSizes?.get(uri))){sourceApproved(uri)}
                            else transfer.copy(uri)
                        verified++
                        if (move && sourceApproved(uri)) transfer.deletionSource(uri,item)?.let { deletion->
                            if(sourceApproved(deletion))sources+=deletion
                        }
                    } catch (_: Exception) { /* A failed item never authorizes source deletion. */ }
                    finally{guardedUri=null}
                    runOnUiThread { if (current()) onProgress(index + 1, selected.size) }
                }
                // The same reviewed revision must still exist immediately before Android's
                // native delete request. A changed item stays copy-only.
                if(sourceCurrent!=null)sources.removeAll { !runCatching{sourceApproved(it)}.getOrDefault(false) }
                withContext(Dispatchers.Main) {
                    if (current() && sources.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        try {
                            val request=MediaStore.createDeleteRequest(contentResolver,sources)
                            check(current())
                            pendingSourceDeletion=sources.toList()
                            pendingVerifiedPhoneCopies=verified
                            pendingSourceDeletionCompletion={ message ->
                                if(sessionKey===owner&&phoneTransferStatusCurrent(generation,hiddenSelected)) {
                                    publishPhoneMoveStatus(generation,hiddenSelected,message);onComplete(message)
                                }
                            }
                            sourceDeletionLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        } catch (_: Exception) {
                            pendingSourceDeletion=emptyList();pendingSourceDeletionCompletion=null;phoneMoveBusy=false
                            onComplete("$verified verified copies. Originals retained; deletion unavailable.")
                        }
                    } else {
                        phoneMoveBusy=false
                        if(current()) onComplete("$verified verified copies. Originals retained.")
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    if(current()) {
                        val message="$verified verified copies. Move interrupted; originals retained."
                        publishPhoneMoveStatus(generation,hiddenSelected,message);onComplete(message)
                    }
                }
            } finally { key?.fill(0);operation?.close();if(pendingSourceDeletion.isEmpty())phoneMoveBusy=false }
        }.invokeOnCompletion {
            // A cancelled lifecycle coroutine might never enter its finally body.
            key?.fill(0);operation?.close()
        }
    }

    @Volatile private var primaryHiddenTransferBusy = false

    private fun transferPrimaryToHidden(ids: List<String>, move: Boolean, cancelled: () -> Boolean,
                                        progress: (Int, Int) -> Unit, done: (String) -> Unit) {
        val owner=sessionKey
        if(owner == null || route!=Route.GALLERY || !retained.primaryGallery || !retained.hidden.selected || hideContent) {
            done("Transfer unavailable. Originals retained."); return
        }
        if(primaryHiddenTransferBusy) { done("A transfer is already in progress."); return }
        val access=runCatching {createPrimaryCopy(retained.hidden.session)?.also {it.authorize(owner)}}.getOrNull()
            ?: run {done("Unlock both vaults first. Originals retained.");return}
        primaryHiddenTransferBusy = true
        val interrupted = { cancelled() || sessionKey !== owner || !session.isUnlocked || hideContent || !access.isActive() }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val result=runCatching {access.transfer(ids,move,interrupted) { completed,total ->
                    runOnUiThread { progress(completed,total) }
                }}
                withContext(Dispatchers.Main) {
                    done(result.fold({
                        val remaining=it.total-it.verified-it.failed
                        "${if(it.interrupted) "Transfer interrupted" else if(it.failed > 0 || (move && it.moved < it.verified)) "Transfer partially complete" else "Transfer complete"}: ${it.verified}/${it.total} verified Hidden copies; ${it.moved} Nova Space originals moved to Recently Deleted; ${it.verified-it.moved} copied with originals retained; ${it.failed} failed; $remaining unprocessed. Failed and unprocessed originals retained."
                    }, {"Transfer interrupted. Verified copies retained; remaining originals retained."}))
                }
            } finally { access.close();primaryHiddenTransferBusy=false }
        }
    }

    private fun sourceNoLongerExists(raw: String): Boolean = runCatching {
        contentResolver.query(android.net.Uri.parse(raw), arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            .use { cursor -> cursor != null && !cursor.moveToFirst() }
    }.getOrDefault(false)

    private fun restore(item: VaultItem, removeAfter: Boolean, onComplete: (String) -> Unit) {
        if (hideContent) { onComplete("Unavailable."); return }
        val owner = sessionKey ?: return
        val key = owner.copyOf()
        val cancelled = { hideGate || sessionKey !== owner || !session.isUnlocked }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (cancelled()) throw java.io.IOException("Restore cancelled")
                val repository = AndroidVaultRepository(applicationContext, key)
                val publish: ((() -> Unit) -> Unit) = { commit ->
                    if (cancelled()) throw java.io.IOException("Restore cancelled")
                    commit()
                    if (cancelled()) throw java.io.IOException("Restore cancelled")
                }
                if (removeAfter) repository.restoreAndRemove(item, cancelled, publish) else repository.restore(item, cancelled, publish)
                runOnUiThread { onComplete(if (cancelled()) "Restore interrupted. Vault copy retained." else if (removeAfter) "Restored to Gallery and removed from Vault." else "Restored to Gallery. Vault copy retained.") }
            } catch (_: Throwable) {
                runOnUiThread { onComplete("Restore failed. The Vault copy was retained.") }
            } finally { key.fill(0) }
        }
    }

    private fun readForViewing(item: VaultItem, onComplete: (Result<ByteArray>) -> Unit) =
        readVideoForViewing(item, { false }, {}, onComplete)

    private fun readVideoForViewing(item: VaultItem, cancelled: () -> Boolean, progress: (Int) -> Unit, onComplete: (Result<ByteArray>) -> Unit) {
        if (hideContent) { onComplete(Result.failure(IllegalStateException("Unavailable"))); return }
        val owner = sessionKey ?: run { onComplete(Result.failure(IllegalStateException("Vault locked"))); return }
        val key = owner.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val task = coroutineContext[Job]!!
            val result = runCatching { AndroidVaultRepository(applicationContext, key).readVideoForViewing(item,
                { hideContent || cancelled() || sessionKey !== owner || !task.isActive },
                { percent -> runOnUiThread { if (!hideContent && sessionKey === owner && !cancelled()) progress(percent) } },
            ) }
            key.fill(0)
            runOnUiThread {
                if (!hideContent && sessionKey === owner && !cancelled()) onComplete(result)
                else result.getOrNull()?.fill(0)
            }
        }.invokeOnCompletion { key.fill(0) }
    }

    private fun openVideoSession(item: VaultItem, cancelled: () -> Boolean,
                                 onComplete: (Result<uk.co.traynor.privategallery.core.vault.VaultVideoSession>) -> Unit) {
        val owner = sessionKey ?: run { onComplete(Result.failure(IllegalStateException("Vault locked"))); return }
        val key = owner.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val task = coroutineContext[Job]!!
            val allowed = { !hideContent && session.isUnlocked && sessionKey === owner }
            val interrupted = { !allowed() || cancelled() || !task.isActive }
            val result = runCatching { AndroidVaultRepository(applicationContext, key).openVideoSession(item, allowed, interrupted) }
            key.fill(0)
            runOnUiThread {
                if (allowed() && !cancelled()) onComplete(result) else result.getOrNull()?.close()
            }
        }.invokeOnCompletion { key.fill(0) }
    }

    /** Generates a bounded preview in memory only after the vault has been unlocked. */
    private fun loadPreview(item: VaultItem, onComplete: (Result<Bitmap>) -> Unit) = loadProtectedPreview(item,false,onComplete)
    internal fun loadTrashPreview(item: VaultItem, onComplete: (Result<Bitmap>) -> Unit) = loadProtectedPreview(item,true,onComplete)
    private fun loadProtectedPreview(item: VaultItem, trashed:Boolean, onComplete: (Result<Bitmap>) -> Unit) {
        val generation=phoneTransferGeneration
        fun presentationAllowed() = !retained.hidden.visible && (!retained.hidden.selected || (route==Route.GALLERY && retained.primaryGallery)) && phoneTransferGeneration==generation
        if (hideContent || !session.isUnlocked || !presentationAllowed()) { onComplete(Result.failure(IllegalStateException("Unavailable"))); return }
        val owner = sessionKey ?: run { onComplete(Result.failure(IllegalStateException("Unavailable"))); return }
        val key = owner.copyOf()
        val epoch = previewEpochs[item.id] ?: 0L
        var loadedCacheKey: String? = null
        val job = lifecycleScope.launch(Dispatchers.IO) {
            val task = coroutineContext[Job]!!
            val owned = mutableListOf<Bitmap>()
            fun own(bitmap: Bitmap): Bitmap = bitmap.also { owned.add(it) }
            fun checkActive() { check(!hideContent && session.isUnlocked && presentationAllowed() && sessionKey === owner && task.isActive) { "Preview cancelled" } }
            val result = runCatching { synchronized(previewCacheLock) {
                check(VaultPreviewPolicy.shouldGenerate(item.mimeType, item.plaintextSize)) { "Preview is not available for this item" }
                val repository = AndroidVaultRepository(applicationContext, key)
                checkActive()
                val recorded=(if(trashed)repository.recentlyDeleted() else repository.items()).singleOrNull {it.id==item.id && it.state==(if(trashed)VaultItemState.TRASHED else VaultItemState.COMPLETE)}
                    ?: error("Media unavailable in this view")
                check(java.security.MessageDigest.isEqual(recorded.plaintextSha256,item.plaintextSha256))
                if(uk.co.traynor.privategallery.core.vault.VaultDocumentPolicy.isDocument(recorded.mimeType)) {
                    checkActive()
                    return@synchronized own(uk.co.traynor.privategallery.core.vault.VaultDocumentPreview.tile(recorded.mimeType))
                }
                val revision = item.plaintextSha256.joinToString("") { "%02x".format(it) } + ":" + repository.imageEdit(item.id)?.crop.toString()
                val cacheKey = item.id + ":" + revision
                loadedCacheKey = cacheKey
                previewMemory.get(cacheKey)?.let { return@synchronized it }
                previewDisk.get(item.id, revision, key)?.let { encoded ->
                    try { BitmapFactory.decodeByteArray(encoded, 0, encoded.size, BitmapFactory.Options().apply { inMutable = true })?.let { bitmap ->
                        own(bitmap)
                        checkActive()
                        return@synchronized bitmap
                    } } finally { encoded.fill(0) }
                }
                val bytes = repository.readForEditingPreview(item,allowTrashed=trashed) { hideContent || sessionKey !== owner || !task.isActive }
                val bitmap =
                try {
                    if (item.mimeType.startsWith("video/")) {
                        MediaMetadataRetriever().let { retriever ->
                            try {
                                retriever.setDataSource(ByteArrayMediaDataSource(bytes))
                                own(checkNotNull(if (Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 420, 420)
                                else {
                                    val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toLongOrNull() ?: 0
                                    val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toLongOrNull() ?: 0
                                    check(width * height in 1..4_000_000L) { "Video preview exceeds safe decode size" }
                                    retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                }) {
                                    "Unable to decode protected video preview"
                                })
                            } finally {
                                retriever.release()
                            }
                        }
                    } else {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                        var sample = 1
                        while (sample * 2 <= largest / 420) sample *= 2
                        val decoded = own(checkNotNull(
                            BitmapFactory.decodeByteArray(
                                bytes,
                                0,
                                bytes.size,
                                BitmapFactory.Options().apply { inSampleSize = sample; inMutable = true },
                            ),
                        ) { "Unable to decode protected preview" })
                        own(VaultImageEdits.crop(own(VaultImageEdits.visuallyOrient(bytes, decoded)), repository.imageEdit(item.id)?.crop))
                    }
                } finally {
                    bytes.fill(0)
                }
                checkActive()
                val largest = maxOf(bitmap.width, bitmap.height)
                val scaled = if (largest <= 512) bitmap else own(Bitmap.createScaledBitmap(bitmap,
                    (bitmap.width * 512L / largest).toInt().coerceAtLeast(1),
                    (bitmap.height * 512L / largest).toInt().coerceAtLeast(1), true))
                val bounded = if (scaled.isMutable) scaled else own(scaled.copy(Bitmap.Config.ARGB_8888, true))
                val encoded = java.io.ByteArrayOutputStream().use { out -> bounded.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
                try { checkActive(); previewDisk.put(item.id, revision, encoded, key) } finally { encoded.fill(0) }
                bounded
            } }
            key.fill(0)
            val delivered = result.getOrNull()
            owned.filter { it !== delivered }.distinct().forEach { if (!it.isRecycled) it.recycle() }
            runOnUiThread { synchronized(previewPublicationGate) {
                if (!hideContent && session.isUnlocked && presentationAllowed() && sessionKey === owner && !task.isCancelled && (previewEpochs[item.id] ?: 0L) == epoch) {
                    result.getOrNull()?.let { bitmap -> loadedCacheKey?.let { cacheKey -> previewKeys[item.id] = cacheKey; previewMemory.put(cacheKey, bitmap) } }
                    onComplete(result)
                } else {
                    if (delivered != null && delivered in owned && !delivered.isRecycled) delivered.recycle()
                    onComplete(Result.failure(IllegalStateException("Preview authority ended")))
                }
            } }
        }
        previewJobs.add(job)
        job.invokeOnCompletion { key.fill(0); runOnUiThread { previewJobs.remove(job) } }
    }

    private fun loadImageEdit(item: VaultItem, onLoaded: (ImageEditState?) -> Unit) {
        primaryVaultTask({ it.imageEdit(item.id) }) { onLoaded(it.getOrNull()) }
    }

    private fun applyImageCrop(item: VaultItem, crop: NormalizedCrop, onComplete: (Result<ImageEditState>) -> Unit) {
        primaryVaultTask({ repository -> synchronized(previewCacheLock) { repository.applyImageCrop(item.id, crop) } }) {
            if (it.isSuccess) invalidatePreview(item.id)
            onComplete(it)
        }
    }

    private fun undoImageCrop(item: VaultItem, onComplete: (Result<ImageEditState?>) -> Unit) {
        primaryVaultTask({ repository -> synchronized(previewCacheLock) { repository.undoImageCrop(item.id) } }) {
            if (it.isSuccess) invalidatePreview(item.id)
            onComplete(it)
        }
    }

    private fun resetImageCrop(item: VaultItem, onComplete: (Result<Unit>) -> Unit) {
        primaryVaultTask({ repository -> synchronized(previewCacheLock) { repository.resetImageCrop(item.id) } }) {
            if (it.isSuccess) invalidatePreview(item.id)
            onComplete(it.map { })
        }
    }

    private fun capturePrimaryEditorAuthority():()->Boolean {
        val owner=sessionKey
        val generation=phoneTransferGeneration
        val ownerRoute=route
        val selectedHidden=retained.hidden.selected
        return {owner!=null && sessionKey===owner && session.isUnlocked && !hideContent &&
            phoneTransferGeneration==generation && route==ownerRoute && retained.hidden.selected==selectedHidden &&
            !retained.hidden.visible && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
    }

    private fun readForEditing(item: VaultItem, cancelled: () -> Boolean, completed: (Result<ByteArray>) -> Unit) {
        if (hideContent) { completed(Result.failure(IllegalStateException("Unavailable"))); return }
        if (!item.mimeType.startsWith("image/") || item.plaintextSize > uk.co.traynor.privategallery.core.editor.PhotoRenderer.MAX_SOURCE_BYTES) {
            completed(Result.failure(IllegalArgumentException("Image too large"))); return
        }
        val ownerSession = sessionKey
        val key = ownerSession?.copyOf()
        if (key == null) { completed(Result.failure(IllegalStateException("Vault locked"))); return }
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { AndroidVaultRepository(applicationContext, key).readForEditing(item) { hideContent || cancelled() || sessionKey !== ownerSession } }
            key.fill(0)
            runOnUiThread {
                if (hideContent || cancelled() || sessionKey !== ownerSession) { result.getOrNull()?.fill(0); completed(Result.failure(IllegalStateException("Editing cancelled"))) }
                else completed(result)
            }
        }.invokeOnCompletion { key.fill(0) }
    }

    private fun saveEditedCopy(item: VaultItem, bytes: ByteArray, cancelled: () -> Boolean, completed: (Result<VaultItem>) -> Unit, remoteAi: Boolean = false, aiProvenance: uk.co.traynor.privategallery.core.editor.AiEditProvenance? = null) {
        if (hideContent) { bytes.fill(0); completed(Result.failure(IllegalStateException("Unavailable"))); return }
        val current=capturePrimaryEditorAuthority()
        val key = sessionKey?.copyOf()
        if (key == null) { bytes.fill(0); completed(Result.failure(IllegalStateException("Vault locked"))); return }
        val ownerSession = sessionKey
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                check(current() && !cancelled()) {"Editing cancelled"}
                val repository = AndroidVaultRepository(applicationContext, key)
                repository.importAiEditedCopy(item.id, bytes, aiProvenance ?: if (remoteAi) uk.co.traynor.privategallery.core.editor.AiEditProvenance(uk.co.traynor.privategallery.core.editor.AiProcessing.CLOUD, "replicate-seedream", "seedream-4.5") else null,
                    uk.co.traynor.privategallery.core.editor.AiConsentStore(applicationContext).keepEditsInVault(), publishIfAllowed={commit -> synchronized(phoneTransferGate) {check(current() && !cancelled());commit()}}) {
                    !current() || cancelled() || sessionKey !== ownerSession
                }
            }
            key.fill(0); bytes.fill(0)
            runOnUiThread { completed(if(current() && !cancelled()) result else Result.failure(IllegalStateException("Editing cancelled"))) }
        }.invokeOnCompletion { key.fill(0); bytes.fill(0) }
    }

    private fun generateVaultImage(request: uk.co.traynor.privategallery.core.editor.GenerationRequest,
        onStage: (String) -> Unit, completed: (Result<VaultItem>) -> Unit): () -> Unit {
        val current=capturePrimaryEditorAuthority()
        val ownerSession = sessionKey
        val key = ownerSession?.copyOf()
        if (key == null || !current()) {
            key?.fill(0)
            completed(Result.failure(IllegalStateException("Unlock Vault to create an image.")))
            return {}
        }
        val job = lifecycleScope.launch(Dispatchers.IO) {
            val activeJob = kotlinx.coroutines.currentCoroutineContext()[Job]
            var token: ByteArray? = null
            var remote: ByteArray? = null
            var sanitized: ByteArray? = null
            try {
                val consent = uk.co.traynor.privategallery.core.editor.AiConsentStore(applicationContext)
                check(consent.hasConsent(uk.co.traynor.privategallery.core.editor.ReplicateSeedreamProvider.ID)) {
                    "Confirm Replicate remote processing first."
                }
                token = uk.co.traynor.privategallery.core.editor.AiCredentialStore(applicationContext)
                    .read(uk.co.traynor.privategallery.core.editor.ReplicateSeedreamProvider.ID)
                    ?: error("Set up Replicate in AI editing settings.")
                val templates = uk.co.traynor.privategallery.core.editor.PromptEnhancementStore(applicationContext)
                val effectivePrompt = templates.effective(request.prompt, uk.co.traynor.privategallery.core.editor.PromptKind.CREATE,
                    request.model.modelId, request.enhancePrompt)
                val references = if (request.referenceItemIds.isEmpty()) emptyList() else {
                    val repo = AndroidVaultRepository(applicationContext, key)
                    val byId = repo.items().associateBy { it.id }
                    request.referenceItemIds.map { id ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        check(current() && sessionKey === ownerSession) { "Generation cancelled." }
                        val item = byId[id] ?: error("Reference image unavailable.")
                        check(item.mimeType.startsWith("image/") && item.plaintextSize <= uk.co.traynor.privategallery.core.editor.PhotoRenderer.MAX_SOURCE_BYTES)
                        val plain = repo.readForEditing(item) { !current() || sessionKey !== ownerSession || activeJob?.isActive != true }
                        try {
                            val prepared = uk.co.traynor.privategallery.core.editor.ReplicateImagePreparation.prepare(plain)
                            try { "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(prepared) }
                            finally { prepared.fill(0) }
                        } finally { plain.fill(0) }
                    }
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                check(current()) { "Generation cancelled." }
                remote = uk.co.traynor.privategallery.core.editor.ReplicateImageGenerationApi(
                    uk.co.traynor.privategallery.core.editor.PrivateAiHttpTransport()).generate(token!!, request.copy(prompt = effectivePrompt, references = references, referenceItemIds = emptyList())) { stage ->
                    runOnUiThread { if (current() && sessionKey === ownerSession) onStage(stage) }
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                check(current() && sessionKey === ownerSession) { "Generation cancelled." }
                sanitized = uk.co.traynor.privategallery.core.editor.PhotoRenderer.sanitize(remote!!)
                remote?.fill(0); remote = null
                runOnUiThread { if (current() && sessionKey === ownerSession) onStage("Encrypting…") }
                val item = AndroidVaultRepository(applicationContext, key).importAiGeneratedImage(sanitized!!,
                    request.model.modelId, consent.keepEditsInVault(), publishIfAllowed={commit -> synchronized(phoneTransferGate) {check(current() && activeJob?.isActive==true);commit()}}) {
                    !current() || sessionKey !== ownerSession || !session.isUnlocked || activeJob?.isActive != true
                }
                runOnUiThread { if (current() && sessionKey === ownerSession) completed(Result.success(item)) }
            } catch (failure: kotlinx.coroutines.CancellationException) {
                runOnUiThread { if (sessionKey === ownerSession && current()) completed(Result.failure(IllegalStateException("Generation cancelled."))) }
            } catch (failure: Exception) {
                runOnUiThread { if (sessionKey === ownerSession && current()) completed(Result.failure(failure)) }
            } finally {
                token?.fill(0); remote?.fill(0); sanitized?.fill(0); key.fill(0)
                runOnUiThread { activeJob?.let(generationJobs::remove) }
            }
        }
        generationJobs.add(job)
        return { job.cancel() }
    }

    private fun delete(item: VaultItem, onComplete: (String) -> Unit) {
        moveItemsToRecentlyDeleted(listOf(item.id), onComplete)
    }

    private fun restoreSelectedVaultCopies(ids: List<String>, onComplete: (String) -> Unit) {
        val owner = sessionKey ?: run { onComplete("Vault locked."); return }
        val key = owner.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val repository = AndroidVaultRepository(applicationContext, key)
            var restored = 0
            ids.distinct().forEach { id ->
                if (hideContent || sessionKey !== owner) return@forEach
                if (runCatching {
                    val item = repository.requireEgress(id, uk.co.traynor.privategallery.core.vault.VaultEgress.RESTORE)
                    repository.restore(item, cancelled = { hideContent || sessionKey !== owner })
                }.isSuccess) restored++
            }
            key.fill(0)
            runOnUiThread { onComplete("$restored/${ids.distinct().size} copies restored to Gallery. Vault originals retained.") }
        }
    }

    private fun <T> primaryTrashOperation(block:(AndroidVaultRepository)->T,done:(Result<T>)->Unit) {
        val owner=sessionKey ?: run {done(Result.failure(IllegalStateException("Vault locked")));return}
        val generation=phoneTransferGeneration
        fun allowed()=sessionKey===owner && session.isUnlocked && !hideContent && phoneTransferGeneration==generation &&
            !retained.hidden.visible && (!retained.hidden.selected || (route==Route.GALLERY && retained.primaryGallery))
        if(!allowed()){done(Result.failure(IllegalStateException("Vault unavailable")));return}
        val key=owner.copyOf()
        lifecycleScope.launch(Dispatchers.IO) {
            val result=try {runCatching {
                check(allowed())
                block(AndroidVaultRepository(applicationContext,key,{commit ->synchronized(phoneTransferGate){check(allowed());commit()}},::allowed))
            }}finally{key.fill(0)}
            runOnUiThread {if(allowed())done(result)}
        }.invokeOnCompletion {key.fill(0)}
    }
    private fun expirePrimaryTrash(repo:AndroidVaultRepository,recover:Boolean=false) = synchronized(previewCacheLock) {
        val cutoff=System.currentTimeMillis()
        var candidates=emptyList<String>()
        val revoke:(List<String>)->Unit={ids ->candidates=ids;ids.forEach(::invalidatePreview)}
        try {if(recover)repo.reconcileAt(cutoff,revoke) else repo.expireRecentlyDeleted(cutoff,revoke)}
        finally {
            val remaining=runCatching {repo.recentlyDeleted().mapTo(hashSetOf()){it.id}}.getOrNull()
            if(remaining!=null && candidates.any {it !in remaining})runOnUiThread {cameraRevision++}
        }
    }
    internal fun loadTrashRetention(done:(Int)->Unit) = primaryTrashOperation({it.retentionDays()}) {it.onSuccess(done)}
    internal fun saveTrashRetention(days:Int,done:(String)->Unit) = primaryTrashOperation({it.retentionDays(days);expirePrimaryTrash(it)}) {
        done(if(it.isSuccess)"Retention updated for Nova Space." else "Unable to update retention.")
    }
    private fun loadRecentlyDeleted(onLoaded: (List<VaultItem>) -> Unit) = primaryTrashOperation({expirePrimaryTrash(it);it.recentlyDeleted()}) {
        onLoaded(it.getOrDefault(emptyList()))
    }
    private fun moveItemsToRecentlyDeleted(ids: List<String>, onComplete: (String) -> Unit) = primaryTrashOperation({repo ->
        var moved=0
        synchronized(previewCacheLock){ids.distinct().forEach {id ->if(runCatching {repo.moveToRecentlyDeleted(id)}.isSuccess)moved++}}
        moved
    }) {result ->ids.forEach(::invalidatePreview);onComplete(result.fold({"$it/${ids.distinct().size} moved to encrypted Recently Deleted."},{"Unable to move items."}))}
    internal fun changeTrashItems(items:List<VaultItem>,permanently:Boolean,done:(String)->Unit) = primaryTrashOperation({repo ->
        var changed=0
        synchronized(previewCacheLock){items.distinctBy{it.id}.forEach {item ->
            if(runCatching {
                if(permanently){val actual=repo.recentlyDeleted().single {it.id==item.id};repo.deleteFromVault(actual)}
                else repo.restoreRecentlyDeleted(item.id)
            }.isSuccess)changed++
        }}
        changed
    }) {result ->items.forEach {invalidatePreview(it.id)};done(result.fold({"$it/${items.distinctBy{it.id}.size} items ${if(permanently)"permanently deleted" else "restored to Nova Space"}."},{"Update failed; retained records were not discarded."}))}
    private fun changeRecentlyDeleted(item:VaultItem,permanently:Boolean,onComplete:(String)->Unit) = changeTrashItems(listOf(item),permanently,onComplete)

    private fun unlockWithBiometrics() {
        if (!biometrics.isEnabled) return
        runCatching {
            val cipher = biometrics.newDecryptCipher()
            val prompt = newBiometricPrompt(BiometricPurpose.UNLOCK)
            prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("NovaOS")
                .setSubtitle("Unlock your Vault")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Use PIN")
                .build(),
            BiometricPrompt.CryptoObject(cipher),
        ) }.onFailure { biometricAttempts.lock(); activeBiometricPrompt = null;
            android.util.Log.w("PGAuth", "Biometric prompt unavailable: ${it.javaClass.simpleName}") }
    }

    private fun enrollBiometrics() {
        if (sessionKey == null) return
        val cipher = biometrics.newEncryptCipher()
        val prompt = newBiometricPrompt(BiometricPurpose.ENROLL)
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Enable biometric unlock")
                .setSubtitle("Use biometrics to unlock NovaOS")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Cancel")
                .build(),
            BiometricPrompt.CryptoObject(cipher),
        )
    }

    internal fun beginPasscodeEntry() {
        automaticBiometricPromptAttempted=true
        biometricAttempts.lock()
        activeBiometricPrompt?.cancelAuthentication()
        activeBiometricPrompt=null
    }

    private fun triggerAutomaticBiometricPromptIfNeeded() {
        if(!novaCredentialsRequested)return
        if (!::keys.isInitialized || !BiometricPromptPolicy.shouldAutoPrompt(
                isLocked = !session.isUnlocked && route == Route.LOCK,
                biometricEnabled = biometricEnabled,
                alreadyPromptedForLockEntry = automaticBiometricPromptAttempted,
            )
        ) return
        automaticBiometricPromptAttempted = true
        val automaticIntent=biometricAttempts.begin()
        window.decorView.post {
            if (biometricAttempts.isCurrent(automaticIntent) && !isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && route == Route.LOCK && !session.isUnlocked) unlockWithBiometrics()
        }
    }

}

internal enum class Route { SETUP, RECOVERY_KEY_SETUP, BIOMETRIC_SETUP, LOCK, RECOVER, GALLERY, VAULT, FAVOURITE, BROWSER, SETTINGS }
private enum class BiometricPurpose { UNLOCK, ENROLL }

private fun AppNavigationDestination.matches(route: Route): Boolean = when (this) {
    AppNavigationDestination.GALLERY -> route == Route.GALLERY
    AppNavigationDestination.VAULT -> route == Route.VAULT
    AppNavigationDestination.FAVOURITE -> route == Route.FAVOURITE
    AppNavigationDestination.BROWSER -> route == Route.BROWSER
    AppNavigationDestination.SETTINGS -> route == Route.SETTINGS
}

private sealed interface ViewerRequest {
    data class Gallery(val entries: List<ViewerMediaEntry>, val initialIndex: Int) : ViewerRequest
    data class Vault(val entries: List<ViewerMediaEntry>, val items: Map<String, VaultItem>, val initialIndex: Int, val current: () -> Boolean) : ViewerRequest
}

@Composable
private fun PrivateGalleryApp(
    route: Route,
    onCreatePin: (CharArray) -> Result<Unit>,
    onUnlock: (CharArray) -> Result<Unit>,
    onChangePin: (CharArray, CharArray) -> Result<Unit>,
    onRecoverWithOfflineKey: (CharArray, CharArray) -> Result<Unit>,
    onFinishRecoveryKeySetup: (CharArray) -> Result<Unit>,
    onOpenRecovery: () -> Unit,
    onCloseRecovery: () -> Unit,
    onLock: () -> Unit,
    onImport: (List<android.net.Uri>, (String) -> Unit) -> Unit,
    onMove: (List<android.net.Uri>, (String) -> Unit) -> Unit,
    onLoadItems: ((List<VaultItem>) -> Unit) -> Unit,
    onLoadCollections: ((List<VaultCollection>) -> Unit) -> Unit,
    onLoadFavouriteCollection: ((VaultCollection?) -> Unit) -> Unit,
    onCreateCollection: (String, (Result<VaultCollection>) -> Unit) -> Unit,
    onAddItemsToCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onRemoveItemsFromCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onRenameCollection: (String, String, (String) -> Unit) -> Unit,
    onDeleteCollection: (String, (String) -> Unit) -> Unit,
    onLoadCollectionItems: (String, (List<VaultItem>) -> Unit) -> Unit,
    onReadForViewing: (VaultItem, (Result<ByteArray>) -> Unit) -> Unit,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    onLoadImageEdit: (VaultItem, (ImageEditState?) -> Unit) -> Unit,
    onApplyImageCrop: (VaultItem, NormalizedCrop, (Result<ImageEditState>) -> Unit) -> Unit,
    onUndoImageCrop: (VaultItem, (Result<ImageEditState?>) -> Unit) -> Unit,
    onResetImageCrop: (VaultItem, (Result<Unit>) -> Unit) -> Unit,
    onRestore: (VaultItem, Boolean, (String) -> Unit) -> Unit,
    onDelete: (VaultItem, (String) -> Unit) -> Unit,
    biometricEnabled: Boolean,
    onBiometricUnlock: () -> Unit,
    onEnrollBiometrics: () -> Unit,
    onFinishSetup: () -> Unit,
    autoLockTimeout: AutoLockTimeout,
    appTheme: AppTheme,
    allowScreenshots: Boolean,
    updateStatus: String,
    updateLastChecked: String,
    updateAvailable: Boolean,
    deviceMediaAccessAvailable: Boolean,
    onRequestDeviceMediaAccess: () -> Unit,
    onDeviceMediaPages: (String?) -> Flow<PagingData<DeviceMediaItem>>,
    onLoadDeviceAlbums: suspend () -> List<DeviceAlbum>,
    onLoadDeviceThumbnail: (DeviceMediaItem, (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenFavourite: () -> Unit,
    onOpenBrowser: () -> Unit,
    onAutoLockTimeoutChanged: (AutoLockTimeout) -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onAllowScreenshotsChanged: (Boolean) -> Unit,
    onBrowserSearchEngineChanged: (BrowserSearchEngine) -> Unit,
    onClearBrowserDataOnLockChanged: (Boolean) -> Unit,
    onClearBrowserData: () -> Unit,
    browserSearchEngine: BrowserSearchEngine,
    clearBrowserDataOnLock: Boolean,
    browserSaveHistory: Boolean,
    onBrowserSaveHistoryChanged: (Boolean) -> Unit,
    existingBrowserWebView: WebView?,
    onBrowserWebViewReady: (WebView) -> Unit,
    onBrowserFullscreenExitChanged: ((() -> Unit)?) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    recoveryKeyConfigured: Boolean,
    recoveryKeyForSetup: String?,
    onSaveBrowserSource: (uk.co.traynor.privategallery.core.vault.VaultImportSource, (String) -> Unit) -> Unit,
    requireVpnForBrowsing: Boolean,
    vpnConnected: Boolean,
    onImportWireGuardProfile: () -> Unit,
    vpnProfileStatus: String,
    vpnConnectionState: VpnConnectionState,
    browserAutoConnectVpn: Boolean,
    onBrowserAutoConnectVpnChanged: (Boolean) -> Unit,
    onBrowserRequireVpnChanged: (Boolean) -> Unit,
    onSetFavouriteCollection: (String, (String) -> Unit) -> Unit,
    vpnProfiles: List<VpnProfileSummary>,
    onSelectVpnProfile: (String) -> Unit,
    onRemoveVpnProfile: (String) -> Unit,
    bookmarks: List<BrowserBookmark>,
    onAddBookmark: (String, String, (String) -> Unit) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    browserV2Session: BrowserV2Session,
    onLoadBrowserHistory: ((List<uk.co.traynor.privategallery.core.browser.v2.BrowserHistoryEntry>) -> Unit) -> Unit,
    onClearBrowserHistory: (() -> Unit) -> Unit,
    onRecordBrowserHistory: (String, String) -> Unit,
    vpnPreparing: Boolean,
    vpnPermissionRequired: Boolean,
    onConnectBrowserVpn: () -> Unit,
    onSaveEditedCopy: (VaultItem, ByteArray, () -> Boolean, (Result<VaultItem>) -> Unit) -> Unit,
    onReadForEditing: (VaultItem, () -> Boolean, (Result<ByteArray>) -> Unit) -> Unit,
    onSaveRemoteCopy: (VaultItem, ByteArray, () -> Boolean, (Result<VaultItem>) -> Unit) -> Unit,
    onReadVideoForViewing: (VaultItem, () -> Boolean, (Int) -> Unit, (Result<ByteArray>) -> Unit) -> Unit,
    onOpenVideoSession: (VaultItem, () -> Boolean, (Result<uk.co.traynor.privategallery.core.vault.VaultVideoSession>) -> Unit) -> Unit,
    onSaveAiCopy: (VaultItem, ByteArray, uk.co.traynor.privategallery.core.editor.AiEditProvenance, () -> Boolean, (Result<VaultItem>) -> Unit) -> Unit,
    onPrepareBrowserUpload: (List<VaultItem>, (Result<List<Uri>>) -> Unit) -> Unit,
    onClearBrowserUpload: () -> Unit,
    hideContent: Boolean,
    secretDiscovered: Boolean,
    onHideContentChanged: (Boolean) -> Unit,
    onSecretDiscoveryChanged: (Boolean) -> Unit,
    onAuthenticateSensitive: ((Boolean) -> Unit) -> Unit,
    onCancelSensitiveAuthentication: () -> Unit,
    onVerifySecretPin: (CharArray) -> Boolean,
    onGenerateImage: (uk.co.traynor.privategallery.core.editor.GenerationRequest, (String) -> Unit, (Result<VaultItem>) -> Unit) -> (() -> Unit) = { _, _, _ -> {} },
    onChooseBackupExport: () -> Unit,
    backupExportUri: Uri?,
    onCancelBackupExport: () -> Unit,
    onExportBackup: (CharArray) -> Unit,
    backupStatus: String,
    onChooseBackupRestore: () -> Unit,
    backupRestoreUri: Uri?,
    onCancelBackupRestore: () -> Unit,
    onRestoreBackup: (CharArray, CharArray, (Boolean) -> Unit) -> Unit,
    onLoadRecentlyDeleted: ((List<VaultItem>) -> Unit) -> Unit,
    onMoveItemsToRecentlyDeleted: (List<String>, (String) -> Unit) -> Unit,
    onChangeRecentlyDeleted: (VaultItem, Boolean, (String) -> Unit) -> Unit,
    onRestoreSelectedVaultCopies: (List<String>, (String) -> Unit) -> Unit,
    onLeaveHidden: (AppNavigationDestination) -> Unit,
    hiddenState: uk.co.traynor.privategallery.ui.HiddenVaultState,
    primaryAuthority: () -> Boolean,
    onReturnToPrimary: () -> Unit,
    createPrimaryCopy: ((uk.co.traynor.privategallery.core.hidden.HiddenSession) -> uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess?)? = null,
    primaryGallerySelected: Boolean = false,
    onGallerySourceSelected: (Boolean) -> Unit = {},
    phoneMoveStatus: String = "",
    onCancelGalleryAuthentication: () -> Unit = {},
    onCapturePrimaryEditorAuthority: () -> (() -> Boolean) = {{true}},
    onInvalidatePrimaryPresentation: () -> Unit = {},
    onDirectHiddenUnlock: ((CharArray) -> Result<Unit>)? = null,
    onTransferToHidden: (List<String>, Boolean, () -> Boolean, (Int, Int) -> Unit, (String)->Unit)->Unit = { _,_,_,_,done -> done("Unavailable") },
) {
    // Acceptance aids are opt-in for this app composition and never saved to preferences.
    val metadataActivity=androidx.activity.compose.LocalActivity.current as? MainActivity
    val hiddenContext = LocalContext.current.applicationContext
    val hiddenPolicy = remember(hiddenContext) { uk.co.traynor.privategallery.ui.HiddenPreferences(hiddenContext) }
    var hiddenTimeout by remember { mutableStateOf(hiddenPolicy.timeout) }
    val primaryAvailable = route in setOf(Route.GALLERY, Route.VAULT, Route.FAVOURITE, Route.BROWSER, Route.SETTINGS)
    val mediaDestination = uk.co.traynor.privategallery.core.ui.EditingContextPolicy.allowed(route.name,false,false)

    val primaryPresentation = primaryAuthority() && (!hiddenState.selected || (route == Route.GALLERY && primaryGallerySelected && !hiddenState.visible))
    val openScopedVault: () -> Unit = { if(hiddenState.selected && !hideContent) {hiddenState.select(Route.VAULT)} else onOpenVault() }
    val openScopedFavourite: () -> Unit = { if(hiddenState.selected && !hideContent) {hiddenState.select(Route.FAVOURITE)} else onOpenFavourite() }
    val hiddenImportScope = rememberCoroutineScope()
    val importToSelectedVault: (List<Uri>,(String)->Unit)->Unit = { uris,done ->
        if(!hiddenState.selected) onImport(uris,done)
        else {
            // Capture the authenticated epoch before queuing any IO. Never fall back to Primary.
            val repository=runCatching {check(hiddenState.authenticated && hiddenState.session.isUnlocked);uk.co.traynor.privategallery.core.hidden.HiddenRepository(hiddenContext,hiddenState.session)}.getOrNull()
            if(repository==null) done("Unlock Hidden Space before importing. Originals were retained.")
            else hiddenImportScope.launch(Dispatchers.IO) {
                var imported=0
                uris.forEach {uri ->try {val item=repository.import(uri);repository.verify(item.id);imported++}catch(_:Exception){}}
                withContext(Dispatchers.Main) {
                    if(hiddenState.selected && hiddenState.authenticated && hiddenState.session.isUnlocked) done("Imported $imported of ${uris.size} into Hidden. Originals were retained.")
                    else done("Import ended. Original files were retained.")
                }
            }
        }
    }
    var browserStaticContentHost by remember { mutableStateOf(false) }
    var browserLayoutColours by remember { mutableStateOf(false) }
    var viewerRequest by remember { mutableStateOf<ViewerRequest?>(null) }
    var cropRevision by remember { mutableStateOf(0) }
    var collectionTarget by remember { mutableStateOf<String?>(null) }
    var viewerCollections by remember { mutableStateOf<List<VaultCollection>>(emptyList()) }
    var favouriteLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(route, hideContent, hiddenState.selected, primaryGallerySelected, hiddenState.visible) {
        if (hideContent || !primaryPresentation || !mediaDestination) {
            viewerRequest = null
            collectionTarget = null
            viewerCollections = emptyList()
            favouriteLabel = null
            return@LaunchedEffect
        }
        if (route == Route.LOCK || route == Route.SETUP || route == Route.RECOVERY_KEY_SETUP || route == Route.BIOMETRIC_SETUP || route == Route.RECOVER) viewerRequest = null
        if (!hiddenState.selected && (route == Route.GALLERY || route == Route.VAULT || route == Route.FAVOURITE || route == Route.BROWSER || route == Route.SETTINGS)) {
            onLoadFavouriteCollection { favouriteLabel = it?.name }
        }
    }
    Box(Modifier.fillMaxSize()) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    // Do not compose Primary/device content behind an active Hidden entry or scoped view.
    if (!hideContent && hiddenState.selected && hiddenState.visible && primaryAvailable && BuildConfig.HIDDEN_ENABLED) {
        Box(Modifier.fillMaxSize())
    } else when (route) {
    Route.SETUP -> PinSetup(onCreatePin, onChooseBackupRestore, backupRestoreUri, onCancelBackupRestore, onRestoreBackup)
    Route.RECOVERY_KEY_SETUP -> RecoveryKeySetup(checkNotNull(recoveryKeyForSetup), onFinishRecoveryKeySetup)
    Route.BIOMETRIC_SETUP -> BiometricSetup(onEnrollBiometrics, onFinishSetup)
    Route.LOCK -> {
        val host=androidx.activity.compose.LocalActivity.current as? MainActivity
        if(host?.novaCredentialsRequested!=true)uk.co.traynor.privategallery.home2.NovaLockEntry{host?.requestNovaCredentials()}
        else {
            androidx.activity.compose.BackHandler{host.cancelNovaCredentials()}
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {PinUnlock({pin->onUnlock(pin).also{if(it.isFailure)host.closeNovaCredentials()}}, biometricEnabled, onBiometricUnlock, onForgotPin = onOpenRecovery, onDirectHiddenUnlock = onDirectHiddenUnlock?.let{hidden->{pin->hidden(pin).also{if(it.isFailure)host.closeNovaCredentials()}}})}
            }
        }
    }
    Route.RECOVER -> RecoveryKeyUnlock(onRecoverWithOfflineKey, onCancel = onCloseRecovery)
    Route.GALLERY, Route.VAULT, Route.FAVOURITE, Route.BROWSER, Route.SETTINGS -> Box(Modifier.fillMaxSize()) {
    // Register the destination fallback before child handlers: viewer, settings,
    // WebView history and fullscreen consume Back first, including system gestures.
    androidx.activity.compose.BackHandler(viewerRequest == null && metadataActivity?.primaryBrowserCoveredByNovaHome()!=true) { metadataActivity?.returnPrivateHome() }
    if(!hideContent && hiddenState.selected && route in setOf(Route.VAULT,Route.FAVOURITE)) {
        LaunchedEffect(route){hiddenState.select(route)}
    } else ProtectedAppShell(route, if (hideContent || hiddenState.selected) null else favouriteLabel, hideNavigation = route == Route.BROWSER && !hideContent, onNavigate = { destination ->
        viewerRequest=null;collectionTarget=null;viewerCollections=emptyList()
        when (destination) {
            AppNavigationDestination.GALLERY -> onOpenGallery()
            AppNavigationDestination.VAULT -> openScopedVault()
            AppNavigationDestination.FAVOURITE -> openScopedFavourite()
            AppNavigationDestination.BROWSER -> onOpenBrowser()
            AppNavigationDestination.SETTINGS -> onOpenSettings()
        }
    }) { contentPadding ->
        if (hideContent && route != Route.SETTINGS) {
            val title = when (route) { Route.GALLERY -> "Gallery"; Route.VAULT -> "Vault"; Route.FAVOURITE -> "Favourite"; else -> "Browser" }
            val empty = when (route) { Route.GALLERY -> "No photos"; Route.VAULT -> "Your Vault is empty"; Route.FAVOURITE -> "No favourites"; else -> "No recent pages" }
            Column(Modifier.fillMaxSize().padding(contentPadding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                GalleryPageTitle(title, empty)
            }
        } else when (route) {
            Route.GALLERY -> Column(Modifier.fillMaxSize().padding(contentPadding)) {
                if((!hiddenState.selected || !primaryGallerySelected) && phoneMoveStatus.isNotBlank()) Text(phoneMoveStatus,Modifier.padding(12.dp))
                if(hiddenState.selected&&!primaryGallerySelected){
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        metadataActivity?.PhotoIntelligenceEntry(Modifier.weight(1f))
                        metadataActivity?.VaultPhotoIntelligenceEntry(false, Modifier.weight(1f))
                    }
                }
                if(hiddenState.selected&&primaryGallerySelected&&primaryPresentation)
                    metadataActivity?.VaultPhotoIntelligenceEntry(true)
                if (hiddenState.selected && !LocalWorkspaceNavigation.current) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilterChip(selected = !primaryGallerySelected, onClick = { viewerRequest = null; onGallerySourceSelected(false) }, label = { Text("Phone Gallery") })
                    FilterChip(selected = primaryGallerySelected, onClick = { viewerRequest = null; onGallerySourceSelected(true) }, label = { Text("Nova Space") })
                }
                if (hiddenState.selected && primaryGallerySelected) {
                    if (primaryPresentation) {
                        VaultHome(onLock, onImport, onLoadItems, onLoadCollections, onCreateCollection, onAddItemsToCollection, onRemoveItemsFromCollection, onRenameCollection, onDeleteCollection, onLoadCollectionItems, onLoadPreview, cropRevision, biometricEnabled, onEnrollBiometrics, onSetFavouriteCollection, onFavouriteStateChanged = { onLoadFavouriteCollection { favouriteLabel = it?.name } }, onOpenViewer = { entries, items, index -> viewerRequest = ViewerRequest.Vault(entries, items, index, onCapturePrimaryEditorAuthority()) }, modifier = Modifier.weight(1f), onGenerateImage = onGenerateImage, onLoadRecentlyDeleted = onLoadRecentlyDeleted, onMoveItemsToRecentlyDeleted = onMoveItemsToRecentlyDeleted, onChangeRecentlyDeleted = onChangeRecentlyDeleted, onRestoreSelectedVaultCopies = onRestoreSelectedVaultCopies, onTransferToHidden = if(hiddenState.selected && hiddenState.session.isUnlocked) onTransferToHidden else null)
                    } else Text("Unlock Nova Space to browse encrypted media.", Modifier.padding(24.dp))
                } else GalleryHome(deviceMediaAccessAvailable, onRequestDeviceMediaAccess, onDeviceMediaPages, onLoadDeviceAlbums, onLoadDeviceThumbnail,
                    importToSelectedVault,
                    onMove,
                    onOpenViewer = { entries, index -> viewerRequest = ViewerRequest.Gallery(entries, index) },
                    modifier = Modifier.weight(1f), hiddenDestination = hiddenState.selected, allowMove = true,
                    onTransfer = metadataActivity?.let { it::transferDeviceMedia })
            }
            Route.VAULT -> VaultHome(onLock, onImport, onLoadItems, onLoadCollections, onCreateCollection, onAddItemsToCollection, onRemoveItemsFromCollection, onRenameCollection, onDeleteCollection, onLoadCollectionItems, onLoadPreview, cropRevision, biometricEnabled, onEnrollBiometrics, onSetFavouriteCollection, onFavouriteStateChanged = { onLoadFavouriteCollection { favouriteLabel = it?.name } }, onOpenViewer = { entries, items, index -> viewerRequest = ViewerRequest.Vault(entries, items, index, onCapturePrimaryEditorAuthority()) }, modifier = Modifier.padding(contentPadding), onGenerateImage = onGenerateImage, onLoadRecentlyDeleted = onLoadRecentlyDeleted, onMoveItemsToRecentlyDeleted = onMoveItemsToRecentlyDeleted, onChangeRecentlyDeleted = onChangeRecentlyDeleted, onRestoreSelectedVaultCopies = onRestoreSelectedVaultCopies, onLoadFavouriteIds = { done -> onLoadFavouriteCollection { collection -> if(collection == null) done(emptySet()) else onLoadCollectionItems(collection.id) { items -> done(items.mapTo(mutableSetOf()) { it.id }) } } })
            Route.FAVOURITE -> FavouriteHome(onLoadFavouriteCollection, onLoadItems, onLoadCollectionItems, onAddItemsToCollection, onRemoveItemsFromCollection, onLoadPreview, cropRevision, onOpenVault, onOpenViewer = { entries, items, index -> viewerRequest = ViewerRequest.Vault(entries, items, index, onCapturePrimaryEditorAuthority()) }, modifier = Modifier.padding(contentPadding))
            Route.BROWSER -> if (hiddenState.selected) {
                if (hiddenState.authenticated && hiddenState.session.isUnlocked &&
                    metadataActivity?.hiddenHomeNetworkingAvailable == true) {
                    uk.co.traynor.privategallery.ui.HiddenBrowserHome(
                        hiddenState.session,
                        onGallery = { metadataActivity.returnPrivateHome() },
                        onVault = { metadataActivity.openHiddenDownloads() },
                        onFavourite = { metadataActivity.returnPrivateHome() },
                        onSettings = { metadataActivity.returnPrivateHome() },
                        modifier = Modifier.padding(contentPadding),
                    )
                }
            } else BrowserV2ProductionDestination(
                session = browserV2Session,
                connectionPresentation = BrowserConnectionPresentation.from(requireVpnForBrowsing, vpnConnectionState, vpnPermissionRequired, vpnPreparing),
                onConnectVpn = onConnectBrowserVpn,
                onFullscreenChanged = { metadataActivity?.updateWorkspaceBrowserFullscreen(it) },
                onOpenGallery = onOpenGallery,
                onOpenVault = openScopedVault,
                onOpenFavourite = openScopedFavourite,
                favouriteLabel = if(hiddenState.selected) "Favourite" else favouriteLabel ?: "Favourite",
                staticContentHost = BuildConfig.ACCEPTANCE_BROWSER_DIAGNOSTICS && browserStaticContentHost,
                acceptanceProbeEnabled = BuildConfig.ACCEPTANCE_BROWSER_DIAGNOSTICS && browserLayoutColours,
                searchEngine = browserSearchEngine,
                onOpenBrowserSettings = onOpenSettings,
                browserSettings = {
                    uk.co.traynor.privategallery.ui.BrowserSettingsContent(
                        browserSearchEngine, onBrowserSearchEngineChanged, browserSaveHistory, onBrowserSaveHistoryChanged,
                        requireVpnForBrowsing, onBrowserRequireVpnChanged, browserAutoConnectVpn, onBrowserAutoConnectVpnChanged,
                        clearBrowserDataOnLock, onClearBrowserDataOnLockChanged, onClearBrowserData, browserV2Session.contentBlocker,
                    )
                },
                onSaveToVault = { source,done -> if(hiddenState.selected) {source.onConsumed();done("Open Hidden Space and use Add media. Browser import to Nova Space is unavailable while Hidden is selected.")} else onSaveBrowserSource(source,done) },
                onLoadVaultItems = { done -> if(hiddenState.selected) done(emptyList()) else onLoadItems(done) },
                onLoadVaultPreview = { item,done -> if(hiddenState.selected) done(Result.failure(IllegalStateException("Hidden content is not exposed in Browser"))) else onLoadPreview(item,done) },
                onPrepareVaultUpload = { request,done -> if(hiddenState.selected) done(Result.failure(IllegalStateException("Vault upload is unavailable while Hidden is selected"))) else onPrepareBrowserUpload(request,done) },
                onClearVaultUpload = onClearBrowserUpload,
                onHistoryVisited = onRecordBrowserHistory,
                saveHistory = browserSaveHistory,
                onSaveHistoryChanged = onBrowserSaveHistoryChanged,
                bookmarks = bookmarks,
                onAddBookmark = onAddBookmark,
                onRemoveBookmark = onRemoveBookmark,
                onLoadHistory = onLoadBrowserHistory,
                onClearHistory = onClearBrowserHistory,
                modifier = Modifier.padding(contentPadding).consumeWindowInsets(contentPadding),
            )
            Route.SETTINGS -> SettingsHome(autoLockTimeout, appTheme, allowScreenshots, updateStatus, updateLastChecked, updateAvailable, biometricEnabled, recoveryKeyConfigured, browserSearchEngine, clearBrowserDataOnLock, onAutoLockTimeoutChanged, onThemeChanged, onAllowScreenshotsChanged, onBrowserSearchEngineChanged, onClearBrowserDataOnLockChanged, onClearBrowserData, onCheckForUpdates, onDownloadUpdate, onChangePin, onLock, browserAutoConnectVpn, requireVpnForBrowsing, onBrowserAutoConnectVpnChanged, onBrowserRequireVpnChanged, onImportWireGuardProfile, vpnProfileStatus, vpnConnectionState, vpnProfiles, onSelectVpnProfile, onRemoveVpnProfile, modifier = Modifier.padding(contentPadding), browserSaveHistory = browserSaveHistory, onBrowserSaveHistoryChanged = onBrowserSaveHistoryChanged, browserStaticContentHost = browserStaticContentHost, onBrowserStaticContentHostChanged = { browserStaticContentHost = it }, browserLayoutColours = browserLayoutColours, onBrowserLayoutColoursChanged = { browserLayoutColours = it }, contentBlocker = browserV2Session.contentBlocker, hideContent = hideContent, secretDiscovered = secretDiscovered, onHideContentChanged = onHideContentChanged, onSecretDiscoveryChanged = onSecretDiscoveryChanged, onAuthenticateSensitive = onAuthenticateSensitive, onCancelSensitiveAuthentication = onCancelSensitiveAuthentication, onVerifySecretPin = onVerifySecretPin, onOpenNovaBackup = {metadataActivity?.openNovaBackupFromSettings()}, onChooseBackupExport = onChooseBackupExport, backupExportUri = backupExportUri, onCancelBackupExport = onCancelBackupExport, onExportBackup = onExportBackup, backupStatus = backupStatus, onOpenHidden = {sequence -> metadataActivity?.openHiddenFromSettings(sequence)},
                storagePanel = ({ androidx.compose.runtime.key(hiddenState.selected,hiddenState.authenticated,hideContent) {uk.co.traynor.privategallery.ui.VaultStoragePanel(
                    clearCache=if(hiddenState.selected)null else ({done->metadataActivity?.clearDisposablePrimaryPreviews(done)}),
                    reviewCaptures={metadataActivity?.openVaultCamera(if(hiddenState.selected)hiddenState.session else null,review=true)},
                    load={done->
                    val originHidden=hiddenState.selected
                    val requestEpoch=metadataActivity?.previewConcealmentEpoch
                    fun visible()=!hideContent && metadataActivity?.contentIsConcealed!=true &&
                        hiddenState.selected==originHidden && metadataActivity?.previewConcealmentEpoch==requestEpoch
                    if(!visible())done(Result.failure(IllegalStateException("Content concealed")))
                    else if(originHidden) {
                        val currentSession=hiddenState.session
                        val authority=runCatching {currentSession.authority()}.getOrNull()
                        if(authority!=null)hiddenImportScope.launch {
                            val result=withContext(Dispatchers.IO){runCatching {
                                check(visible())
                                currentSession.beginOperation(authority).use {uk.co.traynor.privategallery.core.hidden.HiddenRepository(hiddenContext,currentSession).storageSummary()}
                            }}
                            if(visible()&&hiddenState.selected&&currentSession.isUnlocked&&runCatching {currentSession.beginOperation(authority).use {currentSession.isCurrent(it)}}.getOrDefault(false))done(result)
                        } else done(Result.failure(IllegalStateException("Hidden locked")))
                    } else metadataActivity?.primaryStorageSummary {result->if(visible())done(result)}
                }) } }),
                showCaptureSettings = !hiddenState.selected,
                onReturnToPrimarySettings = if (hiddenState.selected) onReturnToPrimary else null,
                hiddenBrowserSettings = if(hiddenState.selected && hiddenState.authenticated && hiddenState.session.isUnlocked) ({ uk.co.traynor.privategallery.ui.HiddenBrowserPreferences() }) else null,
                allowHiddenDiagnostics = hiddenState.selected && hiddenState.authenticated && hiddenState.session.isUnlocked,
                hiddenSettings = if(hiddenState.selected && hiddenState.authenticated) ({
                    HiddenPolicySettings(hiddenTimeout,onTimeoutChanged={ value ->
                        if(hiddenState.session.isUnlocked) { hiddenPolicy.timeout=value;hiddenTimeout=value }
                    },onUsePrimary=onReturnToPrimary)
                    metadataActivity?.HiddenCalculatorEntrySettings()
                }) else null)
            else -> Unit
        }
    }
    if (!hideContent && primaryPresentation && mediaDestination) collectionTarget?.let { itemId ->
        GalleryMenuSheet("Add to collection", { collectionTarget = null }) {
            if (viewerCollections.isEmpty()) Text("Create a collection in Vault first.", Modifier.padding(24.dp))
            viewerCollections.forEach { collection ->
                SheetAction(collection.name, Icons.Default.Folder) { onAddItemsToCollection(collection.id, listOf(itemId)) { }; collectionTarget = null }
            }
        }
    }
    if (!hideContent && mediaDestination) viewerRequest?.let { request ->
        when (request) {
            is ViewerRequest.Gallery -> FullscreenMediaViewer(
                entries = request.entries,
                source = MediaViewerSource.GALLERY,
                initialIndex = request.initialIndex,
                onClose = { viewerRequest = null },
                onCopyToVault = { entry -> entry.uri?.let { uri ->
                    if (metadataActivity?.modernWorkspaceChrome() != null) {
                        viewerRequest = null
                        metadataActivity.transferDeviceMedia(listOf(uri), false, { _, _ -> }) {
                            metadataActivity.phoneGalleryTransferFeedback(it)
                        }
                    } else importToSelectedVault(listOf(uri)) {}
                } },
                copyToVaultLabel = if(hiddenState.selected) "Copy to Hidden" else "Copy to Vault",
                onMoveToVault = { entry -> entry.uri?.let { uri ->
                    viewerRequest = null
                    onMove(listOf(uri)) { if (metadataActivity?.modernWorkspaceChrome() != null) metadataActivity.phoneGalleryTransferFeedback(it) }
                } },
                moveToVaultLabel = if(hiddenState.selected) "Move to Hidden" else "Move to Vault",
            )
            is ViewerRequest.Vault -> if (primaryPresentation) FullscreenMediaViewer(
                entries = request.entries,
                source = MediaViewerSource.VAULT,
                initialIndex = request.initialIndex,
                onClose = { viewerRequest = null },
                onReopen = {
                    if(primaryAuthority() && primaryPresentation && viewerRequest === request) {
                        val renewed=onCapturePrimaryEditorAuthority()
                        if(renewed()) {viewerRequest=request.copy(current=renewed);true} else false
                    } else false
                },
                onLoadFavouriteState = {id,done -> onLoadFavouriteCollection {collection ->
                    if(request.current() && primaryPresentation && viewerRequest === request) {
                        if(collection==null) done(null) else onLoadCollectionItems(collection.id) {items ->
                            if(request.current() && viewerRequest === request) done(items.any {it.id==id})
                        }
                    }
                }},
                onToggleFavourite = {id,done -> onLoadFavouriteCollection {collection ->
                    if(request.current() && primaryPresentation && viewerRequest === request) {
                        if(collection==null) done(null) else onLoadCollectionItems(collection.id) {items ->
                            if(request.current() && viewerRequest === request) {
                                val completed:(String)->Unit = { onLoadCollectionItems(collection.id) {updated ->
                                    if(request.current() && viewerRequest === request) {done(updated.any {it.id==id});cropRevision++}
                                }}
                                if(items.any {it.id==id}) onRemoveItemsFromCollection(collection.id,listOf(id),completed)
                                else onAddItemsToCollection(collection.id,listOf(id),completed)
                            }
                        }
                    }
                }},
                onLoadMediaDetails = {id,done->metadataActivity?.primaryMediaDetails(id,done)},
                onAdjustMediaDate = {id,time,zone,done->metadataActivity?.adjustPrimaryMediaDate(id,time,zone,done)},
                onLoadProtectedBytes = { id, loaded -> request.items[id]?.let { onReadForViewing(it, loaded) } ?: loaded(Result.failure(IllegalStateException("Missing Vault item"))) },
                onLoadVideoBytes = { id, cancelled, progress, loaded -> request.items[id]?.let { onReadVideoForViewing(it, cancelled, progress, loaded) } ?: loaded(Result.failure(IllegalStateException("Missing Vault item"))) },
                onLoadVideoSession = { id, cancelled, loaded -> request.items[id]?.let { onOpenVideoSession(it, cancelled, loaded) } ?: loaded(Result.failure(IllegalStateException("Missing Vault item"))) },
                onLoadImageEdit = { id, loaded -> request.items[id]?.let { onLoadImageEdit(it, loaded) } ?: loaded(null) },
                onApplyImageCrop = { id, crop, completed -> request.items[id]?.let { onApplyImageCrop(it, crop, completed) } ?: completed(Result.failure(IllegalStateException("Missing Vault item"))) },
                onUndoImageCrop = { id, completed -> request.items[id]?.let { onUndoImageCrop(it, completed) } ?: completed(Result.failure(IllegalStateException("Missing Vault item"))) },
                onResetImageCrop = { id, completed -> request.items[id]?.let { onResetImageCrop(it, completed) } ?: completed(Result.failure(IllegalStateException("Missing Vault item"))) },
                onCropChanged = { cropRevision++ },
                onExternalEdit = {id ->if(request.current()&&primaryPresentation&&viewerRequest===request)metadataActivity?.openExternalEdit(id)},
                onSetNovaWallpaper = {id ->if(request.current()&&primaryPresentation&&viewerRequest===request)metadataActivity?.openNovaWallpaper(id,current={request.current()&&primaryPresentation&&viewerRequest===request})},
                onLoadEditorBytes = { id, cancelled, loaded -> request.items[id]?.let { onReadForEditing(it, {cancelled() || !request.current() || viewerRequest !== request}, loaded) } ?: loaded(Result.failure(IllegalStateException("Missing item"))) },
                onAddToCollection = { entry -> onLoadCollections { if (primaryAuthority() && primaryPresentation && viewerRequest === request) { viewerCollections = it; collectionTarget = entry.id } } },
                onSaveEditedCopy = { id, bytes, cancelled, completed ->
                    val original = request.items[id]
                    if (original == null) completed(Result.failure(IllegalStateException("Missing item")))
                    else onSaveEditedCopy(original, bytes, {cancelled() || !request.current() || viewerRequest !== request}) { result ->
                        completed(result.map { Unit })
                        result.onSuccess { copy ->
                            if (cancelled() || !request.current() || viewerRequest !== request) return@onSuccess
                            cropRevision++
                            viewerRequest = ViewerRequest.Vault(listOf(ViewerMediaEntry(copy.id, copy.mimeType)), mapOf(copy.id to copy), 0, request.current)
                        }
                    }
                },
                onSaveRemoteCopy = { id, bytes, cancelled, completed ->
                    val original = request.items[id]
                    if (original == null) completed(Result.failure(IllegalStateException("Missing item")))
                    else onSaveRemoteCopy(original, bytes, {cancelled() || !request.current() || viewerRequest !== request}) { result ->
                        completed(result.map { Unit })
                        result.onSuccess { copy ->
                            if (cancelled() || !request.current() || viewerRequest !== request) return@onSuccess
                            cropRevision++
                            viewerRequest = ViewerRequest.Vault(listOf(ViewerMediaEntry(copy.id, copy.mimeType)), mapOf(copy.id to copy), 0, request.current)
                        }
                    }
                },
                onSaveAiCopy = { id, bytes, provenance, cancelled, completed ->
                    val original = request.items[id]
                    if (original == null) completed(Result.failure(IllegalStateException("Missing item")))
                    else onSaveAiCopy(original, bytes, provenance, {cancelled() || !request.current() || viewerRequest !== request}) { result ->
                        completed(result.map { Unit })
                        result.onSuccess { copy ->
                            if (cancelled() || !request.current() || viewerRequest !== request) return@onSuccess
                            cropRevision++
                            viewerRequest = ViewerRequest.Vault(listOf(ViewerMediaEntry(copy.id, copy.mimeType)), mapOf(copy.id to copy), 0, request.current)
                        }
                    }
                },
                restrictedIds = request.items.values.filter { it.vaultOnly }.mapTo(mutableSetOf()) { it.id },
                onRestore = { entry -> request.items[entry.id]?.let { onRestore(it, false) {} } },
                onRestoreAndRemove = { entry -> request.items[entry.id]?.let { item -> onRestore(item, true) { cropRevision++; viewerRequest = null } } },
                onDeleteFromVault = { entry -> request.items[entry.id]?.let { item -> onDelete(item) { cropRevision++; viewerRequest = null } } },
            )
        }
    }
    }
    }
}
    if (!hideContent && hiddenState.selected && BuildConfig.HIDDEN_ENABLED) uk.co.traynor.privategallery.ui.HiddenVaultDialog(
        primaryAvailable = primaryAvailable, onDismiss = onReturnToPrimary, onReturnToPrimary = onReturnToPrimary, createPrimaryCopy = createPrimaryCopy,
        onBrowseDeviceGallery = { onGallerySourceSelected(false); hiddenState.outside(); onLeaveHidden(AppNavigationDestination.GALLERY) },
        externalSession = hiddenState.session, showEntry = hiddenState.visible,
        initialDestination = hiddenState.destination, mediaScope = metadataActivity?.hiddenMediaScope ?: uk.co.traynor.privategallery.ui.HiddenMediaScope.GALLERY, onScopedDestinationChanged = {hiddenState.destination=it},
        onAuthenticationChanged = { hiddenState.authenticated = it },
        onNavigateOutside = { destination -> hiddenState.outside(); onLeaveHidden(destination) },
    )
    }
}

@Composable
internal fun ProtectedAppShell(
    selected: Route,
    favouriteLabel: String?,
    onNavigate: (AppNavigationDestination) -> Unit,
    hideNavigation: Boolean = selected == Route.BROWSER,
    destinations: List<AppNavigationDestination> = AppNavigationPolicy.destinations,
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    val activity=androidx.activity.compose.LocalActivity.current as? MainActivity
    val security=uk.co.traynor.privategallery.ui.novaSecurityActions()
    val modern=LocalWorkspaceNavigation.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if(selected!=Route.BROWSER || activity?.novaConcealed()==true)Column(Modifier.statusBarsPadding()) {
                uk.co.traynor.privategallery.ui.status.NovaSystemStatus(enabled=security!=null && activity?.novaConcealed()!=true)
                uk.co.traynor.privategallery.ui.NovaAppHeader(
                    title=activity?.novaApplicationTitle(selected) ?: when(selected){
                        Route.GALLERY->"Gallery";Route.FAVOURITE->"Favourites";Route.BROWSER->"Browser";Route.SETTINGS->"Settings";else->"Vault"},
                    space=security?.space,
                    onHome=security?.home,
                    onLock=security?.lock,
                    onPanic=security?.panic,
                    actions={
                        if(activity?.novaConcealed()==true) IconButton(onClick=activity::openNovaSettings){Icon(Icons.Default.Settings,"Open Settings")}
                        else if (modern) activity?.WorkspaceGallerySourceButton()
                    },
                )
            }
        },
        bottomBar = {
            if(!modern && !hideNavigation && activity?.showsStandalonePrimaryVaultChrome(selected)!=true &&
                security!=null)uk.co.traynor.privategallery.ui.NovaNavigationRow(
                onRecents={activity?.openNovaRecents() ?: security.home()},onHome=security.home,
                onBack={activity?.onBackPressedDispatcher?.onBackPressed()},
                modifier=Modifier.navigationBarsPadding().imePadding(),
            )
        },
        content = content,
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun GalleryHome(
    deviceMediaAccessAvailable: Boolean,
    onRequestDeviceMediaAccess: () -> Unit,
    onDeviceMediaPages: (String?) -> Flow<PagingData<DeviceMediaItem>>,
    onLoadDeviceAlbums: suspend () -> List<DeviceAlbum>,
    onLoadDeviceThumbnail: (DeviceMediaItem, (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) -> Unit,
    onImport: (List<android.net.Uri>, (String) -> Unit) -> Unit,
    onMove: (List<android.net.Uri>, (String) -> Unit) -> Unit,
    onOpenViewer: (List<ViewerMediaEntry>, Int) -> Unit,
    modifier: Modifier = Modifier,
    hiddenDestination: Boolean = false,
    allowMove: Boolean = true,
    onBrowsePrimary: (() -> Unit)? = null,
    onTransfer: ((List<android.net.Uri>, Boolean, (Int, Int) -> Unit, (String) -> Unit) -> Unit)? = null,
) {
    val sortContext=androidx.compose.ui.platform.LocalContext.current
    val sortPreferences=remember {sortContext.getSharedPreferences("private-gallery-media-ui",android.content.Context.MODE_PRIVATE)}
    var gallerySort by remember {mutableStateOf(MediaSort.decode(sortPreferences.getString("phone-sort",null)))}

    // A Device Gallery selection is an intent for exactly one current destination.
    var status by remember(hiddenDestination) { mutableStateOf("") }
    var selected by remember(hiddenDestination) { mutableStateOf<Set<Uri>>(emptySet()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val transferLease=remember(hiddenDestination,lifecycle) { uk.co.traynor.privategallery.core.gallery.GalleryTransferUiLease() }
    var transferBusy by remember(hiddenDestination,lifecycle) { mutableStateOf(false) }
    var galleryOverflowExpanded by remember(hiddenDestination) { mutableStateOf(false) }
    var selectionMode by remember(hiddenDestination) { mutableStateOf(false) }
    var density by rememberSaveable { mutableStateOf(ThumbnailDensity.COMPACT) }
    var albumId by rememberSaveable { mutableStateOf<String?>(null) }
    var albums by remember { mutableStateOf<List<DeviceAlbum>>(emptyList()) }
    var progress by remember(hiddenDestination,lifecycle) { mutableStateOf<Pair<Int, Int>?>(null) }
    var pickerDestination by remember(hiddenDestination) { mutableStateOf<Boolean?>(null) }
    DisposableEffect(lifecycle,transferLease) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                transferLease.retire()
                if(transferBusy)status="Transfer status may have changed while Gallery was away. Check the vault and originals before retrying."
                transferBusy=false;progress=null;selected=emptySet();selectionMode=false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { transferLease.close(); lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(deviceMediaAccessAvailable) {
        if(!deviceMediaAccessAvailable){selected=emptySet();selectionMode=false}
    }
    fun transfer(uris: List<Uri>, move: Boolean, done: (String) -> Unit) {
        val exact = uris.distinct()
        if(exact.isEmpty())return
        val token=transferLease.begin()
        if(token==0L)return
        transferBusy=true;progress=null
        val finish:(String)->Unit={ result ->
            if(transferLease.complete(token)){transferBusy=false;progress=null;done(result)}
        }
        try {
            if (onTransfer == null) {
                if (move) onMove(exact, finish) else onImport(exact, finish)
            } else {
                onTransfer(exact, move, { completed,total ->
                    if(transferLease.current(token)&&total==exact.size&&completed in 0..total)progress=completed to total
                }, finish)
            }
        } catch(_:Exception) {finish("Unable to finish the transfer request. Check the vault and originals before retrying.")}
    }
    androidx.activity.compose.BackHandler((selectionMode || albumId!=null)&&!transferBusy) {
        if(selectionMode){selectionMode=false;selected=emptySet()}else albumId=null
    }
    var albumRefresh by remember { mutableStateOf(0) }
    LaunchedEffect(deviceMediaAccessAvailable, albumRefresh) {
        albums = if (deviceMediaAccessAvailable) runCatching { onLoadDeviceAlbums() }.getOrDefault(emptyList()) else emptyList()
    }
    val deviceMediaFlow = remember(deviceMediaAccessAvailable, albumId,gallerySort) {
        if (deviceMediaAccessAvailable) onDeviceMediaPages(albumId) else flowOf(PagingData.empty())
    }
    val deviceMedia = deviceMediaFlow.collectAsLazyPagingItems()
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED_MEDIA),
    ) { uris ->
        val target=pickerDestination;pickerDestination=null
        // A result after destination disposal/switch is stale, not permission for a new vault.
        if (target==hiddenDestination && uris.isNotEmpty() && !transferBusy) {
            status = "Encrypting selected media…"
            transfer(uris, false) { status = it }
        }
    }
    fun chooseDeviceMedia() {
        if(transferBusy||pickerDestination!=null)return
        pickerDestination=hiddenDestination
        try {picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))}
        catch(_:Exception){pickerDestination=null;status="Unable to open Photo Picker. Originals retained."}
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("device-gallery")
            .padding(horizontal = GalleryTokens.MediaGap, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MediaHeader(
            "Gallery", if (selectionMode) "${selected.size} selected" else if (deviceMedia.itemCount > 0) "${deviceMedia.itemCount} loaded · On this device" else "On this device",
            onMenu = { galleryOverflowExpanded = true },
            sort=gallerySort,onSort={gallerySort=it;sortPreferences.edit().putString("phone-sort",it.name).apply()},
            showTitle=sortContext !is MainActivity,
        )
        if(transferBusy&&progress==null)LinearProgressIndicator(Modifier.fillMaxWidth().testTag("device-gallery-transfer-progress"))
        progress?.let { (completed, total) ->
            Text("$completed of $total items processed", style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { completed.toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().testTag("device-gallery-transfer-progress"))
        }
        onBrowsePrimary?.let { browse ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Device Gallery · Copy to Hidden", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = browse) { Text("Nova Space") }
            }
        }
        if (deviceMediaAccessAvailable && albums.isNotEmpty()) {
            DeviceAlbumSelector(albums,albumId,enabled=!transferBusy) { chosen ->
                albumId=chosen;selected=emptySet();selectionMode=false
            }
        }
        if (galleryOverflowExpanded) GalleryMenuSheet("Gallery", onDismiss = { galleryOverflowExpanded = false }) {
            SheetSection("Media")
            SheetAction("Select items", Icons.Default.CheckCircle, enabled = deviceMedia.itemCount > 0 && !transferBusy) {
                selectionMode = true; galleryOverflowExpanded = false
            }
            SheetAction("Refresh", Icons.Default.Refresh, enabled=!transferBusy) { selected=emptySet();selectionMode=false;deviceMedia.refresh(); albumRefresh++; galleryOverflowExpanded = false }
            SheetAction("Add with Photo Picker", Icons.Default.AddPhotoAlternate, enabled=!transferBusy&&pickerDestination==null) {
                galleryOverflowExpanded = false
                chooseDeviceMedia()
            }
            SheetSection("View")
            ThumbnailSizeChoices(density) { density = it }
        }
        if (!deviceMediaAccessAvailable) {
            GalleryCard {
                GalleryCardHeading("Show your device media")
                Text("Allow NovaOS to show your device photos and videos. This does not let the app silently delete originals.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRequestDeviceMediaAccess, modifier = Modifier.fillMaxWidth()) { Text("Allow Gallery access") }
                androidx.compose.material3.OutlinedButton(
                    onClick = ::chooseDeviceMedia, enabled=!transferBusy&&pickerDestination==null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Select with Android Photo Picker") }
            }
        } else {
            if (selectionMode || selected.isNotEmpty()) {
                Surface(shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(GalleryTokens.RowPaddingHorizontal, GalleryTokens.RowPaddingVertical), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${selected.size} selected",style = MaterialTheme.typography.titleMedium)
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled=!transferBusy,onClick = { selected = (0 until deviceMedia.itemCount).mapNotNull { deviceMedia.peek(it)?.uri }.toSet() }) { Text("Select loaded") }
                            TextButton(enabled=!transferBusy,onClick = { selected = emptySet() }) { Text("Deselect all") }
                            TextButton(enabled=!transferBusy,onClick = { selected = emptySet(); selectionMode = false }) { Text("Cancel") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = selected.isNotEmpty() && !transferBusy,
                                onClick = {
                                    status = "Encrypting selected media…"
                                    transfer(selected.toList(), false) { result ->
                                        status = result
                                        selected = emptySet(); selectionMode = false
                                        deviceMedia.refresh()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(if(hiddenDestination) "Copy to Hidden" else "Copy to Vault") }
                            if (allowMove) androidx.compose.material3.OutlinedButton(
                                enabled = selected.isNotEmpty() && !transferBusy,
                                onClick = {
                                    status = "Encrypting and verifying…"
                                    transfer(selected.toList(), true) { result ->
                                        status = result
                                        selected = emptySet(); selectionMode = false
                                        deviceMedia.refresh()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(if(hiddenDestination) "Move to Hidden" else "Move to Vault") }
                        }
                    }
                }
            }
            when {
                deviceMedia.loadState.refresh is androidx.paging.LoadState.Loading && deviceMedia.itemCount == 0 -> GalleryLoadingState("Loading device media…")
                deviceMedia.loadState.refresh is androidx.paging.LoadState.Error && deviceMedia.itemCount == 0 -> GalleryCard {
                    Text("Unable to read device media. Try again or review Gallery access.", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { deviceMedia.retry() }) { Text("Retry") }
                    androidx.compose.material3.OutlinedButton(onClick = onRequestDeviceMediaAccess) { Text("Review Gallery access") }
                }
                deviceMedia.itemCount == 0 -> GalleryCard {
                    Text(if (albumId == null) "No accessible media" else "No media in this album", style = MaterialTheme.typography.titleMedium)
                    Text(if (albumId == null) "Photos and videos you allow NovaOS to access will appear here."
                        else "Choose another album or refresh Gallery access.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = density.minSize.dp),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(GalleryTokens.MediaGap),
                    verticalArrangement = Arrangement.spacedBy(GalleryTokens.MediaGap),
                ) {
                    items(deviceMedia.itemCount, key = deviceMedia.itemKey { it.uri.toString() }) { index ->
                        deviceMedia[index]?.let { item ->
                            DeviceMediaTile(
                                item = item,
                                selected = item.uri in selected,
                                enabled = !transferBusy,
                                onLoadThumbnail = onLoadDeviceThumbnail,
                                onClick = {
                                if (!selectionMode && selected.isEmpty()) {
                                    val entries = deviceMedia.itemSnapshotList.items.map { loaded ->
                                        ViewerMediaEntry(loaded.id.toString(), loaded.mimeType, loaded.uri)
                                    }
                                    val index = entries.indexOfFirst { it.uri == item.uri }
                                    if (index >= 0) onOpenViewer(entries, index)
                                }
                                else selected = if(item.uri in selected)selected-item.uri else selected+item.uri
                                },
                                onLongClick = { selectionMode = true; selected = if(item.uri in selected)selected-item.uri else selected+item.uri },
                            )
                        }
                    }
                }
            }
        }
        if (status.isNotBlank()) Text(
            status,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DeviceMediaTile(
    item: DeviceMediaItem,
    selected: Boolean,
    onLoadThumbnail: (DeviceMediaItem, (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    enabled:Boolean=true,
) {
    val thumbnailRevision=(androidx.activity.compose.LocalActivity.current as? MainActivity)?.deviceThumbnailRevision ?: 0
    var thumbnail by remember(item.uri,item.takenAtMillis,item.sizeBytes,thumbnailRevision) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    DisposableEffect(item.uri,item.takenAtMillis,item.sizeBytes,thumbnailRevision) {
        var alive=true
        onLoadThumbnail(item) { if(alive)thumbnail=it }
        onDispose { alive=false;thumbnail=null }
    }
    Card(
        modifier = Modifier.semantics { contentDescription = item.displayName; this.selected = selected }.combinedClickable(enabled=enabled,onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select media"),
        shape = GalleryTokens.ThumbnailShape,
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = androidx.compose.ui.Alignment.Center) {
            thumbnail?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: Text(if (item.kind == DeviceMediaKind.VIDEO) "Video" else "Photo", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.kind == DeviceMediaKind.VIDEO) {
                Surface(modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(4.dp), color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f), shape = RoundedCornerShape(4.dp)) {
                    Text("▶ ${formatDuration(item.durationMillis)}", modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White)
                }
            }
            if (selected) Surface(
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(4.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
            ) { Text("✓", modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

private fun formatDuration(durationMillis: Long): String {
    val totalSeconds = (durationMillis / 1000).toInt()
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun PinSetup(onCreatePin: (CharArray) -> Result<Unit>, onChooseBackupRestore: () -> Unit,
                     backupRestoreUri: Uri?, onCancelBackupRestore: () -> Unit,
                     onRestoreBackup: (CharArray, CharArray, (Boolean) -> Unit) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    PinPage(
        title = "Set up NovaOS",
        detail = "Selected media is encrypted in this device's private storage. If you lose your PIN and biometric access is unavailable, the Vault may be unrecoverable.",
        pin = pin,
        onPinChange = { pin = it },
        confirmation = confirmation,
        onConfirmationChange = { confirmation = it },
        action = "Create PIN",
        message = message,
    ) {
        if (pin.length < 6 || pin != confirmation) {
            message = "Use and confirm a PIN of at least six digits."
        } else {
            onCreatePin(pin.toCharArray()).onSuccess {
                pin = ""
                confirmation = ""
            }.onFailure { message = "Unable to create the vault." }
        }
    }
    if (backupRestoreUri == null) {
        // A fresh installation can restore ciphertext before generating a new device-local PIN.
        Box(Modifier.fillMaxSize().padding(bottom = 12.dp), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            TextButton(onClick = onChooseBackupRestore) { Text("Restore encrypted Vault backup") }
        }
    } else {
        RestoreEncryptedVaultDialog(backupRestoreUri,onCancelBackupRestore,onRestoreBackup)
    }
}

@Composable
private fun BiometricSetup(onEnrollBiometrics: () -> Unit, onFinish: () -> Unit) {
    LockSurface {
        GalleryPageTitle("One more option", "Use biometrics?")
        Text("Use your device biometrics to unlock NovaOS more quickly. Your PIN remains available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onEnrollBiometrics, modifier = Modifier.fillMaxWidth()) { Text("Enable biometric unlock") }
        androidx.compose.material3.OutlinedButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Finish") }
    }
}

@Composable
internal fun PinUnlock(onUnlock: (CharArray) -> Result<Unit>, biometricEnabled: Boolean, onBiometricUnlock: () -> Unit, onForgotPin: () -> Unit, onDirectHiddenUnlock: ((CharArray) -> Result<Unit>)? = null) {
    var directHidden by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var entryGeneration by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val activity=androidx.activity.compose.LocalActivity.current as? MainActivity
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    DisposableEffect(owner) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){entryGeneration++;directHidden=false;pin="";message=null;busy=false}
        }
        owner.lifecycle.addObserver(observer)
        onDispose {pin="";directHidden=false;owner.lifecycle.removeObserver(observer)}
    }
    uk.co.traynor.privategallery.ui.PasscodeKeypad(pin=pin,onPinChange={value->
        activity?.beginPasscodeEntry();pin=value
    },onSubmit={
        if(!busy&&pin.isNotEmpty()) {
            busy=true;activity?.beginPasscodeEntry()
            val input=pin.toCharArray();pin=""
            val generation=entryGeneration
            val authenticate=if(directHidden)onDirectHiddenUnlock ?: onUnlock else onUnlock
            scope.launch {
                kotlinx.coroutines.yield()
                try {if(generation==entryGeneration&&owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) authenticate(input).onSuccess {message=null}.onFailure {message="Unable to unlock. Check your PIN."}}
                finally {input.fill('\u0000');busy=false}
            }
        }
    },enabled=!busy,message=message,onDiscreetEntry=if(onDirectHiddenUnlock==null)null else ({
        activity?.beginPasscodeEntry();directHidden=true;pin="";message=null
    }),secondary={
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick={activity?.beginPasscodeEntry();onForgotPin()}){Text("Forgot PIN?")}
            if(biometricEnabled&&!directHidden)TextButton(onClick={pin="";onBiometricUnlock()}){Text("Use fingerprint")}
        }
    })
}

@Composable
private fun RecoveryKeySetup(recoveryKey: String, onFinish: (CharArray) -> Result<Unit>) {
    uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
    val host = androidx.activity.compose.LocalActivity.current as? MainActivity
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var acknowledged by remember(recoveryKey) { mutableStateOf(false) }
    var confirmation by remember(recoveryKey) { mutableStateOf("") }
    var revealed by remember(recoveryKey) { mutableStateOf(true) }
    var status by remember(recoveryKey) { mutableStateOf<String?>(null) }
    var error by remember(recoveryKey) { mutableStateOf<String?>(null) }
    val document = host?.recoverySetupDocument
    val active = host?.canUseRecoverySetup() == true

    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                revealed = false
                confirmation = ""
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(host, document, active) {
        if (host != null && document != null && active) {
            try {
                val imported = host.useRecoverySetupDocument(document)
                if (imported != null) confirmation = imported
                error = null
                status = if (imported == null) "Recovery key file saved." else "Recovery key loaded into the confirmation field."
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = null
                error = if (document.operation == RecoverySetupTransfer.Operation.SAVE) {
                    "Could not save the recovery key file. Try another location."
                } else {
                    "Could not read a recovery key from this file."
                }
            }
        }
    }

    fun pick(operation: RecoverySetupTransfer.Operation) {
        error = null
        status = null
        runCatching { checkNotNull(host).pickRecoverySetupDocument(operation) }
            .onFailure { error = "Could not open the Android document picker." }
    }

    LockSurface {
        GalleryPageTitle("Keep this offline", "Recovery key")
        Text("This key can restore access if you forget your PIN.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (revealed) {
            Surface(shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Text(recoveryKey, modifier = Modifier.padding(GalleryTokens.RowPaddingHorizontal, GalleryTokens.RowPaddingVertical),
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        TextButton(onClick = { revealed = !revealed }) {
            Text(if (revealed) "Hide Recovery Key" else "Reveal Recovery Key")
        }
        OutlinedButton(onClick = {
            error = null
            runCatching { checkNotNull(host).copyPendingRecoveryKey() }
                .onSuccess { status = "Recovery key copied. Paste it into the confirmation field." }
                .onFailure { error = "Could not copy the recovery key." }
        }) { Text("Copy Recovery Key") }
        OutlinedButton(onClick = { pick(RecoverySetupTransfer.Operation.SAVE) }) { Text("Save Recovery Key File") }
        Text("The file contains your recovery key in plain text. Store it securely in a trusted location and keep it private.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = confirmation,
            onValueChange = { confirmation = it.take(RecoverySetupInput.MAX_LENGTH); error = null },
            label = { Text("Confirm recovery key") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedButton(onClick = {
            error = null
            val pasted = runCatching { host?.pastePendingRecoveryKey() }.getOrNull()
            if (pasted == null) error = "Copy a valid recovery key first."
            else { confirmation = pasted; status = "Recovery key pasted." }
        }) { Text("Paste Recovery Key") }
        OutlinedButton(onClick = { pick(RecoverySetupTransfer.Operation.IMPORT) }) { Text("Import Recovery Key File") }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it })
            Text("I have stored this recovery key securely.")
        }
        status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = {
            val key = RecoverySetupInput.parse(confirmation)
            if (key == null) error = "Enter the recovery key shown above or import your recovery key file."
            else if (onFinish(key.toCharArray()).isSuccess) confirmation = ""
            else error = "Recovery key could not be confirmed. Check the saved key and try again."
        }, enabled = acknowledged && confirmation.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Continue") }
    }
}

@Composable
private fun RecoveryKeyUnlock(onRecover: (CharArray, CharArray) -> Result<Unit>, onCancel: () -> Unit) {
    uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
    var recoveryKey by remember { mutableStateOf("") }
    var replacementPin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    LockSurface {
        GalleryPageTitle("Restore access", "Recovery key")
        Text("Enter your offline recovery key and choose a new PIN. Your encrypted media will not be changed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(recoveryKey, { recoveryKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Recovery key") }, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(replacementPin, { replacementPin = it.filter(Char::isDigit) }, modifier = Modifier.fillMaxWidth(), label = { Text("New PIN") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(confirmation, { confirmation = it.filter(Char::isDigit) }, modifier = Modifier.fillMaxWidth(), label = { Text("Confirm new PIN") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = {
            if (replacementPin.length < 6 || replacementPin != confirmation) {
                error = "Use and confirm a PIN of at least six digits."
            } else {
                onRecover(recoveryKey.toCharArray(), replacementPin.toCharArray()).onSuccess {
                    recoveryKey = ""; replacementPin = ""; confirmation = ""
                }.onFailure {
                    recoveryKey = ""
                    error = if (it is InvalidRecoveryKeyException) "Recovery key is incorrect." else "Unable to restore access."
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Restore access") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Back to unlock") }
    }
}

@Composable
internal fun PinPage(
    title: String,
    detail: String,
    pin: String,
    onPinChange: (String) -> Unit,
    action: String,
    message: String?,
    confirmation: String? = null,
    onConfirmationChange: ((String) -> Unit)? = null,
    secondaryAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    actionEnabled: Boolean = enabled,
    pinLabel: String = "PIN",
    confirmationLabel: String = "Confirm PIN",
    titleModifier: Modifier = Modifier,
    onAction: () -> Unit,
) {
    uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
    LockSurface {
        GalleryPageTitle(if (action == "Unlock") "Protected on this device" else "Welcome", title, titleModifier)
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = pin,
            onValueChange = { onPinChange(it.filter(Char::isDigit)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(pinLabel) },
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
        )
        if (confirmation != null && onConfirmationChange != null) {
            OutlinedTextField(
                value = confirmation,
                onValueChange = { onConfirmationChange(it.filter(Char::isDigit)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(confirmationLabel) },
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = onAction, enabled = actionEnabled, modifier = Modifier.fillMaxWidth()) { Text(action) }
        secondaryAction?.let { actionContent ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) { actionContent() }
        }
    }
}

@Composable
private fun LockSurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GalleryTokens.PageHorizontal, vertical = 32.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        GalleryCard(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(GalleryTokens.ContentGap)) { content() }
        }
    }
}

/** Build84 has no pending-install marker; opening About must check the actual release. */
@Composable
internal fun RefreshUpdatesOnAboutEntry(
    isAbout: Boolean,
    updater: uk.co.traynor.privategallery.core.update.NovaUpdateModel?,
) {
    LaunchedEffect(isAbout, updater) {
        if (isAbout && updater?.state?.phase == uk.co.traynor.privategallery.core.update.UpdatePhase.IDLE)
            updater.check()
    }
}

@Composable
internal fun SettingsHome(
    autoLockTimeout: AutoLockTimeout,
    appTheme: AppTheme,
    allowScreenshots: Boolean,
    updateStatus: String,
    updateLastChecked: String,
    updateAvailable: Boolean,
    biometricEnabled: Boolean,
    recoveryKeyConfigured: Boolean,
    browserSearchEngine: BrowserSearchEngine,
    clearBrowserDataOnLock: Boolean,
    onAutoLockTimeoutChanged: (AutoLockTimeout) -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onAllowScreenshotsChanged: (Boolean) -> Unit,
    onBrowserSearchEngineChanged: (BrowserSearchEngine) -> Unit,
    onClearBrowserDataOnLockChanged: (Boolean) -> Unit,
    onClearBrowserData: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onChangePin: (CharArray, CharArray) -> Result<Unit>,
    onLock: () -> Unit,
    browserAutoConnectVpn: Boolean,
    browserRequireVpn: Boolean,
    onBrowserAutoConnectVpnChanged: (Boolean) -> Unit,
    onBrowserRequireVpnChanged: (Boolean) -> Unit,
    onImportWireGuardProfile: () -> Unit,
    vpnProfileStatus: String,
    vpnConnectionState: VpnConnectionState,
    vpnProfiles: List<VpnProfileSummary>,
    onSelectVpnProfile: (String) -> Unit,
    onRemoveVpnProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    browserSaveHistory: Boolean = false,
    onBrowserSaveHistoryChanged: (Boolean) -> Unit = {},
    browserStaticContentHost: Boolean = false,
    onBrowserStaticContentHostChanged: (Boolean) -> Unit = {},
    browserLayoutColours: Boolean = false,
    onBrowserLayoutColoursChanged: (Boolean) -> Unit = {},
    contentBlocker: uk.co.traynor.privategallery.core.browser.v2.BrowserContentBlocker? = null,
    hideContent: Boolean = false,
    secretDiscovered: Boolean = false,
    onHideContentChanged: (Boolean) -> Unit = {},
    onSecretDiscoveryChanged: (Boolean) -> Unit = {},
    onAuthenticateSensitive: ((Boolean) -> Unit) -> Unit = { it(false) },
    onCancelSensitiveAuthentication: () -> Unit = {},
    onVerifySecretPin: (CharArray) -> Boolean = { it.fill('\u0000'); false },
    onOpenNovaBackup: () -> Unit = {},
    onChooseBackupExport: () -> Unit = {},
    backupExportUri: Uri? = null,
    onCancelBackupExport: () -> Unit = {},
    onExportBackup: (CharArray) -> Unit = { it.fill('\u0000') },
    backupStatus: String = "",
    onOpenHidden: ((uk.co.traynor.privategallery.core.hidden.HiddenEntrySequence) -> Unit)? = null,
    hiddenSettings: (@Composable () -> Unit)? = null,
    hiddenBrowserSettings: (@Composable () -> Unit)? = null,
    allowHiddenDiagnostics: Boolean = false,
    storagePanel: (@Composable () -> Unit)? = null,
    showCaptureSettings: Boolean = true,
    onReturnToPrimarySettings: (() -> Unit)? = null,
) {
    val updateOwner = LocalContext.current.playerActivity() as? MainActivity
    val liveUpdater = updateOwner?.takeUnless { BuildConfig.NOVAOS_TEST_EDITION }?.novaUpdater
    val liveUpdate = liveUpdater?.state
    val appContext = LocalContext.current.applicationContext
    val aiConfiguration = remember(appContext) { uk.co.traynor.privategallery.core.editor.AiProviderRegistry.initialize(appContext) }
    val aiStatus by aiConfiguration.status.collectAsState()
    val versionPresentation = uk.co.traynor.privategallery.core.ui.InAppVersionPresentation(hideContent,BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE)
    val showHiddenSettings = !hideContent && hiddenBrowserSettings != null
    var category by remember(updateOwner?.openedFromNovaUpdates, updateOwner?.settingsStartInAppearance) {
        mutableStateOf(when {
            updateOwner?.settingsStartInAppearance == true -> SettingsCategory.APPEARANCE
            !showHiddenSettings && updateOwner?.openedFromNovaUpdates == true -> SettingsCategory.ABOUT
            else -> null
        })
    }
    RefreshUpdatesOnAboutEntry(category == SettingsCategory.ABOUT, liveUpdater)
    val diagnosticsGate = remember { uk.co.traynor.privategallery.core.browser.hidden.OwnerDiagnosticsGate(android.os.SystemClock::elapsedRealtime) }
    var diagnosticsAuthenticated by remember { mutableStateOf(false) }
    var secretOpen by remember { mutableStateOf(false) }
    var authAction by remember { mutableStateOf<Pair<String, String>?>(null) }
    var discovery by remember { mutableStateOf(uk.co.traynor.privategallery.core.security.SecretDiscoveryState()) }
    var hiddenOpen by remember { mutableStateOf(false) }
    val hiddenEntry = remember { uk.co.traynor.privategallery.core.hidden.HiddenEntrySequence(android.os.SystemClock::elapsedRealtime) }
    var aboutComponentId by remember { mutableStateOf<String?>(null) }
    var hiddenPickerActive by remember { mutableStateOf(false) }
    if (hiddenOpen && BuildConfig.HIDDEN_ENABLED) uk.co.traynor.privategallery.ui.HiddenVaultDialog(
        onPickerActive = { hiddenPickerActive = it }, onDismiss = { hiddenOpen = false },
    )

    var settingsQuery by remember { mutableStateOf("") }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                settingsQuery = ""
                aboutComponentId = null
                if (!hiddenPickerActive) hiddenOpen = false
                hiddenEntry.reset()
                diagnosticsGate.reset()
                diagnosticsAuthenticated = false
                if (category == SettingsCategory.DEBUG) category = null
                secretOpen = false
                authAction = null
                onCancelSensitiveAuthentication()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { hiddenEntry.reset(); lifecycleOwner.lifecycle.removeObserver(observer); onCancelSensitiveAuthentication() }
    }
    fun resetAboutNavigation() { discovery = discovery.reset(); hiddenEntry.reset(); diagnosticsGate.reset() }
    fun leaveAboutComponent() { resetAboutNavigation(); aboutComponentId = null }
    androidx.activity.compose.BackHandler(category != null || secretOpen) {
        if (secretOpen) secretOpen = false
        else if (aboutComponentId != null) leaveAboutComponent()
        else category = null
    }
    LaunchedEffect(category, secretDiscovered) {
        if (category != SettingsCategory.SECURITY || !secretDiscovered) secretOpen = false
        if (category != SettingsCategory.ABOUT) { aboutComponentId = null; resetAboutNavigation() }
        if (category != SettingsCategory.DEBUG) diagnosticsAuthenticated = false
    }
    LaunchedEffect(hideContent, showHiddenSettings) { if (hideContent || showHiddenSettings) leaveAboutComponent() }
    var changingPin by remember { mutableStateOf(false) }
    var showingLicences by remember { mutableStateOf(false) }
    val onInstalledTap: () -> Unit = {
        discovery = discovery.tapInstalled()
        if (hiddenEntry.tap(false) && BuildConfig.HIDDEN_ENABLED) { if (onOpenHidden != null) onOpenHidden(hiddenEntry) else if(hiddenEntry.consumeCompletion()) hiddenOpen = true }
        if (discovery.discovered && !secretDiscovered) onSecretDiscoveryChanged(true)
    }
    val onAboutVersionTap: () -> Unit = {
        discovery = discovery.tapVersion()
        hiddenEntry.tap(true)
        if (diagnosticsGate.tap()) authAction = java.util.UUID.randomUUID().toString() to "diagnostics"
    }
    val settingsModifier = if (SettingsLayoutPolicy.isVerticallyScrollable) {
        modifier.verticalScroll(androidx.compose.runtime.key(category, aboutComponentId) { rememberScrollState() })
    } else {
        modifier
    }
    Column(
        modifier = settingsModifier
            .fillMaxSize()
            .padding(horizontal = GalleryTokens.PageHorizontal, vertical = GalleryTokens.PageVertical)
            .widthIn(max = 840.dp),
        verticalArrangement = Arrangement.spacedBy(GalleryTokens.ContentGap),
    ) {
        if (category == null) {
            if (!LocalWorkspaceNavigation.current) GalleryPageTitle(if(hideContent)versionPresentation.header() else "NovaOS", "Settings")
            fun titleFor(destination: SettingsCategory) =
                if (destination == SettingsCategory.BROWSER && showHiddenSettings) "Hidden Browser" else destination.title
            fun summaryFor(destination: SettingsCategory): String = when (destination) {
                SettingsCategory.SECURITY -> "Panic Exit, PIN, biometrics and auto-lock"
                SettingsCategory.BROWSER -> if (showHiddenSettings) "Connection mode and private browsing data" else "${browserSearchEngine.label} · History ${if (browserSaveHistory) "on" else "off"}"
                SettingsCategory.VPN -> if (showHiddenSettings) "Connection settings for this space"
                    else uk.co.traynor.privategallery.core.vpn.VpnProfilePresentation.from(vpnProfiles, vpnConnectionState).let { "${it.selectedProfileName} · ${it.connectionLabel}" }
                SettingsCategory.AI -> if (showHiddenSettings) destination.summary
                    else uk.co.traynor.privategallery.core.editor.AiProviderRegistry.choice.label
                SettingsCategory.ABOUT -> versionPresentation.installed()
                else -> destination.summary
            }
            if (!hideContent && !showHiddenSettings) {
                fun destination(item: SettingsCategory, icon: androidx.compose.ui.graphics.vector.ImageVector, terms: String = "") =
                    uk.co.traynor.privategallery.ui.NovaSettingsDestination(titleFor(item), summaryFor(item), icon,
                        "space-settings-${item.name.lowercase()}", terms, open = { category = item })
                val companion = uk.co.traynor.privategallery.ui.NovaSettingsDestination("Nova Companion", "Floating assistant settings",
                    Icons.Default.AutoAwesome, "space-settings-companion", "AI chat voice always on floating popup",
                    enabled = updateOwner != null && !BuildConfig.NOVAOS_TEST_EDITION,
                    open = { updateOwner?.openDashboardLauncherSettings(uk.co.traynor.privategallery.launcher.SettingsDashboardTarget.COMPANION) })
                val notifications = uk.co.traynor.privategallery.ui.NovaSettingsDestination("Notifications", "Notification access and compatibility",
                    Icons.Default.Notifications, "space-settings-notifications", "notification listener permissions SMS WhatsApp Messenger badges",
                    enabled = updateOwner != null && !BuildConfig.NOVAOS_TEST_EDITION,
                    open = { updateOwner?.openDashboardLauncherSettings(uk.co.traynor.privategallery.launcher.SettingsDashboardTarget.NOTIFICATIONS) })
                val appearance = destination(SettingsCategory.APPEARANCE, Icons.Default.Palette, "wallpaper themes Home display layout widgets dock")
                val backup = uk.co.traynor.privategallery.ui.NovaSettingsDestination("Nova Backup", "Portable backup and recovery",
                    Icons.Default.Backup, "space-settings-backup", "restore encrypted export import", open = onOpenNovaBackup)
                uk.co.traynor.privategallery.ui.NovaPremiumSettingsHub(
                    query = settingsQuery, onQuery = { settingsQuery = it.take(120) },
                    version = versionPresentation.installed(), status = liveUpdate?.message ?: updateStatus,
                    onAbout = { category = SettingsCategory.ABOUT },
                    quick = listOf(companion, destination(SettingsCategory.SECURITY, Icons.Default.Shield, "PIN recovery biometrics auto lock security screenshot panic"),
                        appearance.copy(title = "Home & Display", tag = "space-settings-home-display"), notifications),
                    groups = listOf(
                        "Apps & permissions" to listOf(destination(SettingsCategory.GALLERY, Icons.Default.PhotoLibrary, "storage camera gallery media permissions"),
                            destination(SettingsCategory.BROWSER, Icons.Default.Language, "browser downloads tracking search history"),
                            destination(SettingsCategory.VPN, Icons.Default.VpnKey, "connection WireGuard IPVanish")),
                        "AI & intelligence" to listOf(destination(SettingsCategory.NOVA_BRAIN, Icons.Default.Psychology, "provider nova brain cloud teacher guardian"),
                            destination(SettingsCategory.AI, Icons.Default.AutoAwesome, "image editing AI provider")),
                        "Home & display" to listOf(appearance),
                        "Backup & recovery" to listOf(backup),
                        "System" to listOf(destination(SettingsCategory.ABOUT, Icons.Default.Info, "version update installed licences older packages components").copy(subtitle = "System information and update packages")),
                    ),
                )
            } else {
            OutlinedTextField(settingsQuery, { settingsQuery = it.take(120) },
                modifier = Modifier.fillMaxWidth().testTag("space-settings-search"),
                singleLine = true, label = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, shape = GalleryTokens.HeroShape,
                trailingIcon = if (settingsQuery.isBlank()) null else ({
                    IconButton(onClick = { settingsQuery = "" }) { Icon(Icons.Default.Close, "Clear search") }
                }),
            )
            // Only the already visible ordinary categories participate. No Secret,
            // diagnostics, hidden-entry or protected-route shortcut is indexed.
            val groups = listOf(
                "Space & privacy" to listOf(SettingsCategory.SECURITY, SettingsCategory.GALLERY, SettingsCategory.APPEARANCE),
                "Connectivity & intelligence" to listOf(SettingsCategory.BROWSER, SettingsCategory.VPN, SettingsCategory.NOVA_BRAIN, SettingsCategory.AI),
                "Updates" to listOf(SettingsCategory.ABOUT),
            ).map { (label, entries) ->
                label to entries.filter { destination ->
                    destination in SettingsCategory.ordinary && (settingsQuery.isBlank() ||
                        titleFor(destination).contains(settingsQuery.trim(), ignoreCase = true) ||
                        summaryFor(destination).contains(settingsQuery.trim(), ignoreCase = true))
                }
            }.filter { it.second.isNotEmpty() }
            val section: @Composable (Pair<String, List<SettingsCategory>>) -> Unit = { (label, entries) ->
                NovaCompactSection(label) {
                    entries.forEachIndexed { index, destination ->
                        if (index > 0) NovaCompactDivider()
                        NovaCompactRow(titleFor(destination), summaryFor(destination),
                            icon = when (destination) {
                                SettingsCategory.SECURITY -> Icons.Default.Shield
                                SettingsCategory.GALLERY -> Icons.Default.PhotoLibrary
                                SettingsCategory.BROWSER -> Icons.Default.Language
                                SettingsCategory.VPN -> Icons.Default.VpnKey
                                SettingsCategory.NOVA_BRAIN -> Icons.Default.Psychology
                                SettingsCategory.AI -> Icons.Default.AutoAwesome
                                SettingsCategory.APPEARANCE -> Icons.Default.Palette
                                SettingsCategory.ABOUT -> Icons.Default.Info
                                SettingsCategory.DEBUG -> Icons.Default.BugReport
                            },
                            modifier = Modifier.testTag("space-settings-${destination.name.lowercase()}"),
                            onClick = { category = destination })
                    }
                }
            }
            if (groups.isEmpty()) Text("No settings match your search.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp && groups.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        groups.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { group -> Column(Modifier.weight(1f)) { section(group) } }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { groups.forEach { section(it) } }
            }
            }
        } else if (secretOpen) {
            NovaCompactCard {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconButton(onClick = { secretOpen = false }) { Icon(Icons.Default.ArrowBack, "Back to Security") }
                    Text("Secret", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
            }
        } else if (category == SettingsCategory.ABOUT && !hideContent && !showHiddenSettings) {
            val componentTitle = uk.co.traynor.privategallery.core.ui.NovaBundledComponents.entries
                .firstOrNull { it.id == aboutComponentId }?.title
            uk.co.traynor.privategallery.ui.NovaUpdatesAboutHeader(
                title = if (componentTitle != null) "Component information" else category!!.title,
                backLabel = if (componentTitle != null) "Back to Updates & About" else "Back to Settings",
                onBack = { if (aboutComponentId != null) leaveAboutComponent() else category = null },
            )
        } else {
            NovaCompactCard {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconButton(onClick = { category = null }) { Icon(Icons.Default.ArrowBack, "Back to Settings") }
                    Text(category!!.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        if (category == SettingsCategory.GALLERY && !hideContent) storagePanel?.invoke()
        if (category == SettingsCategory.GALLERY) SettingsSection("Gallery & Vault") {
            Text("Thumbnail size", style = MaterialTheme.typography.titleMedium)
            Text("Open the Gallery or Vault menu to choose thumbnail size for that grid. Vault search, sort and media filters remain in the Vault menu.")
            Text("Collections", style = MaterialTheme.typography.titleMedium)
            Text("Manage collections and choose your Favourite from Vault. Originals are retained when saving an edited copy.")
        }
        if (category == SettingsCategory.GALLERY) SettingsSection("Camera preferences") {
            Text("Open Camera from either vault menu to choose photo or video, microphone audio, quality and vibration before capturing.", style = MaterialTheme.typography.bodyMedium)
            Text("Audio preferences are protected separately in each vault. Black-Screen Camera keeps the capture surface black.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (category == SettingsCategory.SECURITY && !secretOpen && !hideContent) {
            (LocalContext.current.playerActivity() as? MainActivity)?.NovaPinningSettings()
        }
        if (category == SettingsCategory.SECURITY && !secretOpen) SettingsSection("Panic Exit") {
            val shieldActivity = LocalContext.current.playerActivity() as? MainActivity
            uk.co.traynor.privategallery.ui.PrivacyShieldSettings { shieldActivity?.privacySettingsChanged() }

        }
        if (category == SettingsCategory.SECURITY && !secretOpen && secretDiscovered) SettingsSection("Protected settings") {
            androidx.compose.material3.Surface(onClick = { authAction = java.util.UUID.randomUUID().toString() to "enter" }, shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("Secret", style = MaterialTheme.typography.titleMedium); Text("Protected settings", style = MaterialTheme.typography.bodySmall) }
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
        if (category == SettingsCategory.SECURITY && !secretOpen && showHiddenSettings) SettingsSection("Hidden vault security") {
            WorkspacePremiumAction("Nova Backup · portable backup and restore", "Open the encrypted backup tools for this space.",
                Icons.Default.Backup, enabled = true, onClick = onOpenNovaBackup)
            Text("Nova Space PIN, biometric and recovery key settings are managed in Nova Space.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (category == SettingsCategory.SECURITY && !secretOpen && !showHiddenSettings) SettingsSection(SettingsSections.SECURITY) {
            androidx.compose.material3.OutlinedButton(onClick = { changingPin = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Change PIN")
            }
            Text("Biometric unlock", style = MaterialTheme.typography.titleMedium)
            Text(
                if (biometricEnabled) "Enabled on this device" else "Enable it from the Vault after unlocking.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Recovery key", style = MaterialTheme.typography.titleMedium)
            Text(
                if (recoveryKeyConfigured) "Configured offline. It is never stored as plaintext in NovaOS." else "Not configured. Set up a recovery key before relying on this Vault.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.material3.OutlinedButton(onClick = onOpenNovaBackup, enabled = !hideContent, modifier = Modifier.fillMaxWidth()) {Text("Nova Backup · portable backup and restore")}
            androidx.compose.material3.OutlinedButton(onClick = onChooseBackupExport,
                enabled = recoveryKeyConfigured && !hideContent, modifier = Modifier.fillMaxWidth()) {
                Text("Export encrypted Vault backup")
            }
            Text("Verify your offline recovery key before export. Keep it separately from the backup file.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (backupStatus.isNotBlank()) Text(backupStatus, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Auto-lock", style = MaterialTheme.typography.titleMedium)
            Text("Lock protected content after NovaOS leaves the foreground.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.selectableGroup()) {
                AutoLockTimeout.entries.forEach { timeout ->
                    GalleryChoiceRow(timeout.label, timeout == autoLockTimeout) { onAutoLockTimeoutChanged(timeout) }
                }
            }
        }
        if (category == SettingsCategory.SECURITY && !secretOpen && !hideContent) hiddenSettings?.invoke()
        if (category == SettingsCategory.SECURITY && !secretOpen) SettingsSection(SettingsSections.PRIVACY) {
            Text("Secure-screen protection", style = MaterialTheme.typography.titleMedium)
            Text("Protected screens are excluded from screenshots and Recents previews where Android supports it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Backup protection", style = MaterialTheme.typography.titleMedium)
            Text("NovaOS data is excluded from Android backup.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (category == SettingsCategory.DEBUG && diagnosticsAuthenticated) SettingsSection(SettingsSections.DEBUG) {
            if (allowHiddenDiagnostics && (BuildConfig.DEBUG || BuildConfig.ACCEPTANCE_BROWSER_DIAGNOSTICS)) {
                Text("Vault video diagnostics", style = MaterialTheme.typography.titleMedium)
                Text(uk.co.traynor.privategallery.ui.VaultPlaybackDiagnostics.summary(), style = MaterialTheme.typography.bodySmall)
            }
            BrowserDiagnosticsSettings(
                staticContentHost = browserStaticContentHost,
                onStaticContentHostChanged = onBrowserStaticContentHostChanged,
                layoutColours = browserLayoutColours,
                onLayoutColoursChanged = onBrowserLayoutColoursChanged,
            )
        }
        if (category == SettingsCategory.SECURITY && secretOpen && secretDiscovered) SettingsSection("Privacy presentation") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide content", style = MaterialTheme.typography.titleMedium)
                    Text("Temporarily make NovaOS appear empty. Your encrypted content remains safely stored.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(modifier = Modifier.testTag("privacy-hide-content"), checked = hideContent, onCheckedChange = {
                    if (it) onHideContentChanged(true) else authAction = java.util.UUID.randomUUID().toString() to "reveal"
                })
            }
        }
        if (category == SettingsCategory.SECURITY && !secretOpen && showCaptureSettings) SettingsSection("Screen capture") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Allow screenshots", style = MaterialTheme.typography.titleMedium)
                    Text("Applies across NovaOS. Screenshots and recordings can expose sensitive photos, messages and browsing outside the app. NovaOS protects PINs, recovery keys, credentials, Recents previews and background content. Android and protected content can also restrict capture.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(
                    modifier = Modifier.testTag("privacy-allow-screenshots"),
                    checked = allowScreenshots,
                    onCheckedChange = { enabled ->
                        authAction = java.util.UUID.randomUUID().toString() to
                            if (enabled) "enable-screenshots" else "disable-screenshots"
                    },
                )
            }
        }
        if (category == SettingsCategory.SECURITY && secretOpen && secretDiscovered) SettingsSection("Secret settings") {
            androidx.compose.material3.OutlinedButton(onClick = {
                onSecretDiscoveryChanged(false)
                secretOpen = false
                discovery = uk.co.traynor.privategallery.core.security.SecretDiscoveryState()
            }, modifier = Modifier.fillMaxWidth()) { Text("Hide Secret settings again") }
        }
        if (category == SettingsCategory.APPEARANCE) SettingsSection("Workspace & Home") {
            val homeActivity=LocalContext.current.playerActivity() as? MainActivity
            homeActivity?.WorkspaceAppearanceSettings()
            homeActivity?.HomeStartupSettings()
            WorkspacePremiumAction("Home layout tools", "Manage pages, widgets, wallpaper and shortcuts.",
                Icons.Default.DashboardCustomize, homeActivity != null) { homeActivity?.openHomePreferences() }

            if (homeActivity?.usesIndependentAppearance() == true) {
                Text("Hidden system colour mode", style = MaterialTheme.typography.titleMedium)
                uk.co.traynor.privategallery.home2.WorkspaceToneChoices(
                    uk.co.traynor.privategallery.home2.PrivateWorkspaceTone.valueOf(appTheme.name), true, "hidden-system-tone",
                ) { tone -> onThemeChanged(AppTheme.valueOf(tone.name)) }
            } else {
                uk.co.traynor.privategallery.ui.NovaAppearanceSettings(premiumToneCards = homeActivity != null)
            }
        }
        if (category == SettingsCategory.VPN && showHiddenSettings) SettingsSection("Hidden connection") {
            hiddenBrowserSettings?.invoke()
        }
        if (category == SettingsCategory.VPN && !showHiddenSettings) SettingsSection("VPN") {
            Text("WireGuard VPN", style = MaterialTheme.typography.titleMedium)
            Text("When VPN is required, browsing stays paused until your selected VPN is connected. This protects the in-app Browser, not other apps.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            NovaCompactRow("Auto-connect for Browser", "Connect the selected private WireGuard profile when Browser opens.", Icons.Default.VpnKey,
                trailing = { androidx.compose.material3.Switch(checked = browserAutoConnectVpn, onCheckedChange = onBrowserAutoConnectVpnChanged) })
            NovaCompactRow("Require VPN for browsing", "Wait for a secure VPN connection before browsing or downloading.", Icons.Default.Shield,
                trailing = { androidx.compose.material3.Switch(checked = browserRequireVpn, onCheckedChange = onBrowserRequireVpnChanged) })
            if(updateOwner!=null&&!BuildConfig.NOVAOS_TEST_EDITION){
                uk.co.traynor.privategallery.core.vpn.IPVanishSetupCard(updateOwner::openIPVanishSetup,onImportWireGuardProfile)
            }else androidx.compose.material3.OutlinedButton(onClick = onImportWireGuardProfile, modifier = Modifier.fillMaxWidth()) { Text("Import WireGuard profile") }
            val vpnPresentation = uk.co.traynor.privategallery.core.vpn.VpnProfilePresentation.from(vpnProfiles, vpnConnectionState)
            Text("Selected profile", style = MaterialTheme.typography.titleMedium)
            Text(vpnPresentation.selectedProfileName, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Connection", style = MaterialTheme.typography.titleMedium)
            Text(vpnPresentation.connectionLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (vpnProfileStatus.isNotBlank()) Text(vpnProfileStatus, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Imported profiles", style = MaterialTheme.typography.titleMedium)
            if (vpnProfiles.isEmpty()) {
                Text("No WireGuard profiles imported.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                vpnProfiles.forEach { profile ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(if (profile.active) "WireGuard · Active" else "WireGuard", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!profile.active) {
                            androidx.compose.material3.TextButton(onClick = { onSelectVpnProfile(profile.id) }) { Text("Use") }
                            androidx.compose.material3.TextButton(onClick = { onRemoveVpnProfile(profile.id) }) { Text("Remove") }
                        }
                    }
                }
                if (vpnProfiles.size == 1 && vpnProfiles.single().active) {
                    Text("Import and select another profile before removing the active profile.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (category == SettingsCategory.BROWSER && showHiddenSettings) hiddenBrowserSettings?.invoke()
        if (category == SettingsCategory.BROWSER && !showHiddenSettings) uk.co.traynor.privategallery.ui.BrowserSettingsContent(
            browserSearchEngine, onBrowserSearchEngineChanged, browserSaveHistory, onBrowserSaveHistoryChanged,
            browserRequireVpn, onBrowserRequireVpnChanged, browserAutoConnectVpn, onBrowserAutoConnectVpnChanged,
            clearBrowserDataOnLock, onClearBrowserDataOnLockChanged, onClearBrowserData, contentBlocker,
        )
        if (showHiddenSettings && category in setOf(SettingsCategory.NOVA_BRAIN, SettingsCategory.AI)) {
            WorkspacePremiumAction("Open Nova Space", "Manage these settings with Nova Space authentication.",
                Icons.Default.Lock, enabled = onReturnToPrimarySettings != null) { onReturnToPrimarySettings?.invoke() }
        }
        if (category == SettingsCategory.NOVA_BRAIN && !showHiddenSettings) {
            uk.co.traynor.privategallery.launcher.NovaBrainConnectionSettings()
            uk.co.traynor.privategallery.launcher.CloudTeacherSettings()
            if (!hideContent && !hiddenOpen) uk.co.traynor.privategallery.intelligence.OwnerPreviewSettings()
        }
        if (category == SettingsCategory.AI && !showHiddenSettings) {
            uk.co.traynor.privategallery.ui.AiEditingSettings()
        }
        if (category == SettingsCategory.ABOUT && !hideContent && !showHiddenSettings) {
            val archiveContent: (@Composable () -> Unit)? = if (liveUpdater != null) ({
                uk.co.traynor.privategallery.core.update.UpdateArchiveSettings(liveUpdater,
                    onOpen = ::resetAboutNavigation,
                    trigger = { enabled, open ->
                        uk.co.traynor.privategallery.ui.NovaUpdatesActionRow("Review older update packages",
                            Icons.Default.Backup, enabled = enabled, onClick = open)
                    })
            }) else null
            val progressContent: (@Composable () -> Unit)? = if (liveUpdate != null) ({
                uk.co.traynor.privategallery.core.update.NovaUpdateDownloadInterface(
                    liveUpdate, onCancel = { liveUpdater?.cancel() }, onRetry = { resetAboutNavigation(); onDownloadUpdate() },
                    onOpen = ::resetAboutNavigation, onPause = { liveUpdater?.pause() })
            }) else null
            uk.co.traynor.privategallery.ui.NovaUpdatesAboutHub(
                installedVersion = BuildConfig.VERSION_NAME,
                installedBuild = BuildConfig.VERSION_CODE.toLong(),
                state = liveUpdate, updateStatus = updateStatus,
                lastChecked = liveUpdater?.lastChecked ?: updateLastChecked,
                testEdition = BuildConfig.NOVAOS_TEST_EDITION, updateAvailable = updateAvailable,
                canBackup = updateOwner?.canCreatePreUpdateBackup() == true,
                selectedId = aboutComponentId,
                onInstalled = onInstalledTap, onVersion = onAboutVersionTap,
                onCheck = { resetAboutNavigation(); onCheckForUpdates() },
                onDownload = { resetAboutNavigation(); onDownloadUpdate() },
                onBackup = { resetAboutNavigation(); onOpenNovaBackup() },
                onComponent = { resetAboutNavigation(); aboutComponentId = it },
                onLicences = { resetAboutNavigation(); showingLicences = true },
                archive = archiveContent, downloadProgress = progressContent,
                discoveryNotice = discovery.discovered && secretDiscovered,
            )
        }
        if (category == SettingsCategory.ABOUT && (hideContent || showHiddenSettings)) SettingsSection(SettingsSections.UPDATES) {
            androidx.compose.material3.Surface(onClick = onInstalledTap, shape = GalleryTokens.RowShape, modifier = Modifier.testTag("settings-installed-version"),
                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Installed", style = MaterialTheme.typography.titleMedium)
                    Text(versionPresentation.installed(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (discovery.discovered && secretDiscovered) Text("Protected settings unlocked")
            Text("Latest", style = MaterialTheme.typography.titleMedium)
            Text(versionPresentation.updateStatus(liveUpdate?.message ?: updateStatus), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if(BuildConfig.NOVAOS_TEST_EDITION)Text("Test Edition updates are installed separately.")
            else {
                Text("Last checked", style = MaterialTheme.typography.titleMedium)
                Text(liveUpdater?.lastChecked ?: updateLastChecked, color = MaterialTheme.colorScheme.onSurfaceVariant)
                liveUpdate?.release?.let { release ->
                    Text("NovaOS ${release.version.raw} · Build ${release.versionCode ?: "—"}")
                    release.apkSizeBytes?.let { Text("Download size: ${uk.co.traynor.privategallery.core.update.updateMegabytes(it)} MB") }
                }
                liveUpdate?.release?.notes?.takeIf { it.isNotBlank() && !hideContent }?.let { Text(it) }
                liveUpdate?.let { value ->
                    uk.co.traynor.privategallery.core.update.NovaUpdateDownloadInterface(
                        value, onCancel={liveUpdater?.cancel()}, onRetry=onDownloadUpdate, onPause={liveUpdater?.pause()},
                    )
                }
                liveUpdater?.let { uk.co.traynor.privategallery.core.update.UpdateArchiveSettings(it) }
                if(updateOwner?.canCreatePreUpdateBackup()==true && liveUpdate?.release!=null &&
                    liveUpdate.phase!=uk.co.traynor.privategallery.core.update.UpdatePhase.UP_TO_DATE) {
                    androidx.compose.material3.OutlinedButton(onClick=onOpenNovaBackup,enabled=!liveUpdate.busy,
                        modifier=Modifier.fillMaxWidth()) { Text("Create backup before updating") }
                }
                androidx.compose.material3.OutlinedButton(onClick = { discovery = discovery.reset(); hiddenEntry.reset(); onCheckForUpdates() }, enabled=liveUpdate?.busy!=true, modifier = Modifier.fillMaxWidth()) { Text("Check for updates") }
                if (liveUpdate?.release != null && !liveUpdate.busy && liveUpdate.phase != uk.co.traynor.privategallery.core.update.UpdatePhase.UP_TO_DATE) {
                    Button(onClick = { discovery = discovery.reset(); hiddenEntry.reset(); onDownloadUpdate() }, modifier = Modifier.fillMaxWidth()) { Text(if(liveUpdate.phase==uk.co.traynor.privategallery.core.update.UpdatePhase.READY) "Install update" else if(liveUpdate.phase==uk.co.traynor.privategallery.core.update.UpdatePhase.PAUSED) "Resume download" else if(liveUpdate.phase==uk.co.traynor.privategallery.core.update.UpdatePhase.FAILED) "Retry download" else "Download update") }
                } else if (liveUpdate==null && updateAvailable) Button(onClick=onDownloadUpdate,modifier=Modifier.fillMaxWidth()){Text("Download & Install")}
            }
        }
        if (category == SettingsCategory.ABOUT && (hideContent || showHiddenSettings)) SettingsSection(SettingsSections.ABOUT) {
            androidx.compose.material3.Surface(onClick = onAboutVersionTap, shape = GalleryTokens.RowShape, modifier = Modifier.testTag("settings-about-version"),
                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Text(versionPresentation.about(), Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.titleMedium)
            }
            Text(versionPresentation.description(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.OutlinedButton(onClick = { discovery = discovery.reset(); hiddenEntry.reset(); showingLicences = true }, modifier = Modifier.fillMaxWidth()) { Text("Third-party licences") }
        }
        if (!LocalWorkspaceNavigation.current) {
            Button(onClick = { discovery = discovery.reset(); hiddenEntry.reset(); onLock() },
                modifier = Modifier.fillMaxWidth()) { Text("Lock") }
        }
    }
    authAction?.let { requested ->
        SecretAuthenticationDialog(
            requestId = requested.first,
            biometricEnabled = biometricEnabled,
            explanation = if (requested.second == "enable-screenshots")
                "Allow capture across NovaOS? Screenshots and recordings can expose sensitive content outside the app."
                else if (requested.second == "disable-screenshots") "Turn off screenshots across NovaOS?" else null,
            onBiometric = { finished -> onAuthenticateSensitive { valid -> if (authAction == requested) finished(valid) } },
            onVerifyPin = onVerifySecretPin,
            onDone = { authenticated ->
                if (authAction == requested) {
                    onCancelSensitiveAuthentication()
                    authAction = null
                    if (authenticated) when (requested.second) {
                        "diagnostics" -> if (category == SettingsCategory.ABOUT) { diagnosticsAuthenticated = true; category = SettingsCategory.DEBUG }
                        "enter" -> if (secretDiscovered) secretOpen = true
                        "reveal" -> if (secretOpen && hideContent) onHideContentChanged(false)
                        "enable-screenshots", "disable-screenshots" -> {
                            val enabled = requested.second == "enable-screenshots"
                            if (category == SettingsCategory.SECURITY && !secretOpen && showCaptureSettings && allowScreenshots != enabled) {
                                onAllowScreenshotsChanged(enabled)
                            }
                        }
                    }
                }
            },
        )
    }
    if (changingPin) ChangePinDialog(onChangePin) { changingPin = false }
    if (backupExportUri != null && category == SettingsCategory.SECURITY) {
        VerifyRecoveryExportDialog(backupExportUri,onExportBackup,onCancelBackupExport)
    }
    if (showingLicences) {
        val notices = remember {
            runCatching {
                appContext.assets.open("third_party_notices.txt").bufferedReader().use { it.readText() }
            }.getOrElse { "Third-party notices are unavailable in this installation." }
        }
        ThirdPartyLicencesDialog(notices) {showingLicences=false}
    }
}

@Composable
internal fun SecretAuthenticationDialog(
    requestId: String,
    biometricEnabled: Boolean,
    onBiometric: ((Boolean) -> Unit) -> Unit,
    onVerifyPin: (CharArray) -> Boolean,
    onDone: (Boolean) -> Unit,
    explanation: String? = null,
) {
    uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(requestId) {
        if (biometricEnabled && explanation == null) onBiometric { valid -> if (valid) onDone(true) }
    }
    AlertDialog(scrollBody = false,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { onDone(false) },
        title = { Text("Confirm owner identity") },
        text = {
            Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                explanation?.let { Text(it) }
                Text("Use your NovaOS PIN${if (biometricEnabled) " or biometrics" else ""}.")
                if (biometricEnabled && explanation != null) {
                    TextButton(onClick = { onBiometric { valid -> if (valid) onDone(true) } }) { Text("Use biometrics") }
                }
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit) }, label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (error) Text("Authentication failed.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = {
            val accepted = onVerifyPin(pin.toCharArray())
            pin = ""
            if (accepted) onDone(true) else error = true
        }) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Cancel") } },
    )
}

@Composable
internal fun ChangePinDialog(onChangePin: (CharArray, CharArray) -> Result<Unit>, onDismiss: () -> Unit) {
    uk.co.traynor.privategallery.ui.CredentialCaptureProtection()
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(scrollBody = false,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = onDismiss,
        title = { Text("Change PIN") },
        text = {
            Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This updates protection around the Vault key; media files are not re-encrypted.")
                OutlinedTextField(current, { current = it.filter(Char::isDigit) }, label = { Text("Current PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                OutlinedTextField(replacement, { replacement = it.filter(Char::isDigit) }, label = { Text("New PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                OutlinedTextField(confirm, { confirm = it.filter(Char::isDigit) }, label = { Text("Confirm new PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (replacement != confirm || replacement.length < 6) {
                    error = "Use and confirm a PIN of at least six digits."
                } else {
                    onChangePin(current.toCharArray(), replacement.toCharArray()).onSuccess { onDismiss() }
                        .onFailure { error = if (it is InvalidPinException) "Current PIN is incorrect." else "Unable to change PIN." }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    NovaCompactSection(title) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

private val AutoLockTimeout.label: String
    get() = when (this) {
        AutoLockTimeout.IMMEDIATELY -> "Immediately"
        AutoLockTimeout.SECONDS_30 -> "After 30 seconds"
        AutoLockTimeout.MINUTE_1 -> "After 1 minute"
        AutoLockTimeout.MINUTES_5 -> "After 5 minutes"
    }

private val AppTheme.label: String
    get() = when (this) {
        AppTheme.SYSTEM -> "System"
        AppTheme.LIGHT -> "Light"
        AppTheme.DARK -> "Dark"
    }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun VaultHome(
    onLock: () -> Unit,
    onImport: (List<android.net.Uri>, (String) -> Unit) -> Unit,
    onLoadItems: ((List<VaultItem>) -> Unit) -> Unit,
    onLoadCollections: ((List<VaultCollection>) -> Unit) -> Unit,
    onCreateCollection: (String, (Result<VaultCollection>) -> Unit) -> Unit,
    onAddItemsToCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onRemoveItemsFromCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onRenameCollection: (String, String, (String) -> Unit) -> Unit,
    onDeleteCollection: (String, (String) -> Unit) -> Unit,
    onLoadCollectionItems: (String, (List<VaultItem>) -> Unit) -> Unit,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    cropRevision: Int,
    biometricEnabled: Boolean,
    onEnrollBiometrics: () -> Unit,
    onSetFavouriteCollection: (String, (String) -> Unit) -> Unit,
    onFavouriteStateChanged: () -> Unit,
    onOpenViewer: (List<ViewerMediaEntry>, Map<String, VaultItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
    onGenerateImage: (uk.co.traynor.privategallery.core.editor.GenerationRequest, (String) -> Unit, (Result<VaultItem>) -> Unit) -> (() -> Unit) = { _, _, _ -> {} },
    onLoadRecentlyDeleted: ((List<VaultItem>) -> Unit) -> Unit = { it(emptyList()) },
    onMoveItemsToRecentlyDeleted: (List<String>, (String) -> Unit) -> Unit = { _, done -> done("Unavailable.") },
    onChangeRecentlyDeleted: (VaultItem, Boolean, (String) -> Unit) -> Unit = { _, _, done -> done("Unavailable.") },
    onRestoreSelectedVaultCopies: (List<String>, (String) -> Unit) -> Unit = { _, done -> done("Unavailable.") },
    vaultTitle: String = "Vault",
    allowGeneration: Boolean = true,
    editingVaultLabel: String = "Nova Space",
    allowBiometrics: Boolean = true,
    allowRestore: Boolean = true,
    onRequestImport: (() -> Unit)? = null,
    statusLabel: String? = null,
    onReturnToPrimary: (() -> Unit)? = null,
    onCopyFromPrimary: (() -> Unit)? = null,
    onTransferToHidden: ((List<String>, Boolean, () -> Boolean, (Int, Int) -> Unit, (String)->Unit)->Unit)? = null,
    onRestoreFromHidden: ((List<String>)->Unit)? = null,
    onCamera: (() -> Unit)? = null,
    onRecoverCamera: (() -> Unit)? = null,
    onLoadSort: (((MediaSort)->Unit)->Unit)? = null,
    onSaveSort: ((MediaSort)->Unit)? = null,
    onLoadFavouriteIds: (((Set<String>) -> Unit) -> Unit) = { it(emptySet()) },
    onSetCollectionCover: ((String,String?,(String)->Unit)->Unit)? = null,
    onPinCollection: ((String,Boolean,(String)->Unit)->Unit)? = null,
    onLoadTrashPreview: ((VaultItem,(Result<Bitmap>)->Unit)->Unit)? = null,
    onLoadTrashRetention: (((Int)->Unit)->Unit)? = null,
    onSaveTrashRetention: ((Int,(String)->Unit)->Unit)? = null,
    onChangeTrashItems: ((List<VaultItem>,Boolean,(String)->Unit)->Unit)? = null,
    onOpenEvidence: (() -> Unit)? = null,
    importLabel: String? = "Add media",
    emptyDescription: String = "Photos and videos you add here are stored privately and encrypted on this device.",
) {
    val cameraActivity = androidx.activity.compose.LocalActivity.current as? MainActivity
    val cameraAction = onCamera ?: { cameraActivity?.openVaultCamera() }
    val downloadsOnly = cameraActivity?.primaryDownloadsOpen == true
    fun scopedItems(items: List<VaultItem>): List<VaultItem> = if (downloadsOnly) {
        items.filter { it.sourceUri == uk.co.traynor.privategallery.ui.PRIMARY_BROWSER_DOWNLOAD_SOURCE }
    } else items
    var pendingHiddenMove by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }
    var transferCompleted by remember { mutableStateOf(0) }
    var transferTotal by remember { mutableStateOf(0) }
    var transferStopping by remember { mutableStateOf(false) }
    val transferCancelled = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { transferCancelled.set(true) } }
    var transferring by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var vaultItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var collections by remember { mutableStateOf<List<VaultCollection>>(emptyList()) }
    var menuOpen by remember { mutableStateOf(false) }
    var creatingImage by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var density by rememberSaveable { mutableStateOf(ThumbnailDensity.COMPACT) }
    var query by remember(editingVaultLabel) { mutableStateOf("") }
    var searchExpanded by remember(editingVaultLabel) { mutableStateOf(false) }
    var kind by remember { mutableStateOf(MediaKindFilter.ALL) }
    var sort by remember(editingVaultLabel) { mutableStateOf(MediaSort.NEWEST) }
    var sortReady by remember(editingVaultLabel) {mutableStateOf(false)}
    LaunchedEffect(editingVaultLabel) {
        val done:(MediaSort)->Unit={sort=it;sortReady=true}
        if(onLoadSort!=null)onLoadSort(done) else if(cameraActivity!=null)cameraActivity.loadPrimaryMediaSort(done) else done(MediaSort.NEWEST)
    }
    fun chooseSort(value:MediaSort){sort=value;if(onSaveSort!=null)onSaveSort(value) else cameraActivity?.savePrimaryMediaSort(value)}
    var filterFavouriteIds by remember(editingVaultLabel) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(cropRevision, kind, vaultItems) { onLoadFavouriteIds { filterFavouriteIds = it } }
    val displayedItems = remember(vaultItems, query, kind, sort, filterFavouriteIds) { VaultBrowsePolicy.apply(vaultItems, query, kind, sort, filterFavouriteIds) }
    var refreshRevision by remember { mutableStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var contentMode by remember { mutableStateOf(runCatching {VaultContentMode.valueOf(cameraActivity?.homeVaultMode ?: "MEDIA")}.getOrDefault(VaultContentMode.MEDIA)) }
    LaunchedEffect(cameraActivity?.homeVaultMode) { contentMode=runCatching {VaultContentMode.valueOf(cameraActivity?.homeVaultMode ?: "MEDIA")}.getOrDefault(VaultContentMode.MEDIA) }
    var recentlyDeleted by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var confirmingBulkTrash by remember { mutableStateOf(false) }
    var confirmingBulkRestore by remember { mutableStateOf(false) }
    var permanentlyDelete by remember { mutableStateOf<VaultItem?>(null) }
    var selectedItemIds by remember(editingVaultLabel) { mutableStateOf<Set<String>>(emptySet()) }
    var selectionRuleOpen by remember(editingVaultLabel) { mutableStateOf(false) }
    var creatingCollection by remember { mutableStateOf(false) }
    var collectionPickerFor by remember { mutableStateOf<List<String>?>(null) }
    var managingCollection by remember { mutableStateOf<VaultCollection?>(null) }
    var choosingCover by remember(editingVaultLabel) { mutableStateOf<VaultCollection?>(null) }
    var coverItems by remember(editingVaultLabel) { mutableStateOf<List<VaultItem>>(emptyList()) }
    val restoredCollectionId=remember(editingVaultLabel){if (downloadsOnly) null else cameraActivity?.novaCollectionPosition()}
    var restoringPosition by remember(editingVaultLabel){mutableStateOf(restoredCollectionId!=null)}
    var collectionsLoaded by remember{mutableStateOf(false)}
    var openCollection by remember { mutableStateOf<VaultCollection?>(null) }
    LaunchedEffect(collectionsLoaded,collections) {
        if(restoringPosition && collectionsLoaded){openCollection=collections.firstOrNull{it.id==restoredCollectionId};restoringPosition=false}
    }
    SideEffect{if(!downloadsOnly && !restoringPosition)cameraActivity?.rememberNovaCollectionPosition(openCollection?.id)}
    var openCollectionItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    androidx.activity.compose.BackHandler(openCollection!=null || selectionMode) {
        if(selectionMode){selectionMode=false;selectedItemIds=emptySet()}else {openCollection=null;openCollectionItems=emptyList()}
    }
    LaunchedEffect(displayedItems) {
        selectedItemIds = selectedItemIds.intersect(displayedItems.mapTo(mutableSetOf()) { it.id })
    }
    if (selectionRuleOpen) uk.co.traynor.privategallery.ui.MediaSelectionDialog(
        displayedItems, "$editingVaultLabel · current filtered results",
        onDismiss = { selectionRuleOpen = false },
        onSelect = { selectedItemIds = it; selectionMode = true; selectionRuleOpen = false },
    )
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED_MEDIA),
    ) { uris ->
        if (uris.isNotEmpty()) {
            status = "Importing selected media…"
            onImport(uris) {
                status = it
                onLoadItems { updated -> vaultItems = scopedItems(updated); loaded = true; refreshRevision++ }
            }
        }
    }
    val requestImport = onRequestImport ?: { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    fun refresh() {
        refreshRevision++
        onLoadItems { items -> vaultItems = scopedItems(items); loaded = true }
        onLoadCollections { collections = it;collectionsLoaded=true }
        onLoadRecentlyDeleted { recentlyDeleted = it }
    }
    LaunchedEffect(Unit) { (onRecoverCamera ?: {cameraActivity?.recoverVaultCamera()}).invoke() }
    LaunchedEffect(cropRevision,cameraActivity?.cameraRevision) { refresh() }
    LaunchedEffect(openCollection?.id, cropRevision, refreshRevision,sort) {
        openCollection?.let { collection -> onLoadCollectionItems(collection.id) { openCollectionItems = VaultBrowsePolicy.apply(it,sort=sort) } }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = GalleryTokens.MediaGap, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MediaHeader(
            title = openCollection?.name ?: if (contentMode == VaultContentMode.TRASH) "Recently Deleted" else vaultTitle,
            subtitle = (statusLabel?.let { "$it · " } ?: "") + if (contentMode == VaultContentMode.TRASH) "${recentlyDeleted.size} encrypted items" else if (openCollection == null) VaultSummary.from(vaultItems).let { "${it.photos} photos · ${it.videos} videos" } else "${openCollectionItems.size} items",
            onAdd = if(downloadsOnly) null else { { requestImport() } },
            onBack = when { contentMode == VaultContentMode.TRASH && cameraActivity?.homeVaultMode=="TRASH" -> ({ cameraActivity.returnPrivateHome() }); contentMode == VaultContentMode.TRASH -> ({ contentMode = VaultContentMode.MEDIA }); openCollection != null -> ({ openCollection = null }); else -> null },
            onLock = if(cameraActivity==null)onLock else null,
            showTitle = openCollection!=null || cameraActivity==null,
            sort=if(sortReady&&contentMode!=VaultContentMode.TRASH&&(openCollection!=null||contentMode==VaultContentMode.MEDIA))sort else null,
            onSort=::chooseSort,
            onSearch = if (openCollection == null && contentMode == VaultContentMode.MEDIA && vaultItems.isNotEmpty()) ({ searchExpanded = !searchExpanded }) else null,
            searchActive = query.isNotBlank(),
            onMenu = if(downloadsOnly) null else { { menuOpen = true } },
            onGenerate = if (!downloadsOnly && allowGeneration && openCollection == null) ({ creatingImage = true }) else null,
        )
        if (menuOpen) GalleryMenuSheet(vaultTitle, onDismiss = { menuOpen = false }) {
            SheetSection("Add and organise")
            SheetAction("Evidence Locker", Icons.Default.Folder) {menuOpen=false;(onOpenEvidence ?: {cameraActivity?.openEvidenceLocker()}).invoke()}
            SheetAction("Camera", Icons.Default.PhotoCamera) { menuOpen = false; cameraAction() }
            val hiddenRecovery=editingVaultLabel=="Hidden Space"
            if(cameraActivity?.canOpenExternalEditRecovery(hiddenRecovery)==true) {
                SheetAction("Recover external edit",Icons.Default.Restore) {
                    menuOpen=false
                    if(!cameraActivity.openExternalEditRecovery(hiddenRecovery))status="No pending external edit in this vault."
                }
            }
            onReturnToPrimary?.let { action -> SheetAction("Return to Nova Space", Icons.Default.Lock) { menuOpen = false; action() } }
            onCopyFromPrimary?.let { action -> SheetAction("Copy from Nova Space", Icons.Default.PhotoLibrary) { menuOpen = false; action() } }
            importLabel?.let { label -> SheetAction(label, Icons.Default.AddPhotoAlternate) { menuOpen = false; requestImport() } }
            if (allowGeneration) SheetAction("Create image", Icons.Default.AutoAwesome) { menuOpen = false; creatingImage = true }
            if (openCollection == null && contentMode == VaultContentMode.MEDIA) SheetAction("Select items", Icons.Default.CheckCircle, enabled = vaultItems.isNotEmpty()) {
                selectionMode = true; menuOpen = false
            }
            SheetAction("New collection", Icons.Default.CreateNewFolder) { creatingCollection = true; menuOpen = false }
            SheetAction("Recently Deleted", Icons.Default.DeleteOutline) {
                openCollection = null; contentMode = VaultContentMode.TRASH; selectedItemIds = emptySet(); selectionMode = false
                onLoadRecentlyDeleted { recentlyDeleted = it }; menuOpen = false
            }
            SheetAction("Refresh", Icons.Default.Refresh) { refresh(); menuOpen = false }
            if (openCollection == null && contentMode == VaultContentMode.MEDIA) MediaSortChoices(sort,::chooseSort)
            SheetSection("View")
            ThumbnailSizeChoices(density) { density = it }
            SheetSection("Security")
            if (allowBiometrics && !biometricEnabled) SheetAction("Enable biometric unlock", Icons.Default.Fingerprint) { menuOpen = false; onEnrollBiometrics() }
            SheetAction("Lock Vault", Icons.Default.Lock) { menuOpen = false; onLock() }
        }
        if (!downloadsOnly && openCollection == null && contentMode != VaultContentMode.TRASH && cameraActivity?.homeVaultMode!="COLLECTIONS") {
            NovaSegments(if (contentMode == VaultContentMode.MEDIA) "Media" else "Collections",
                listOf(
                    NovaSegment("Media", Icons.Default.PhotoLibrary, { contentMode = VaultContentMode.MEDIA }),
                    NovaSegment("Collections", Icons.Default.FolderSpecial, { contentMode = VaultContentMode.COLLECTIONS; selectedItemIds = emptySet(); selectionMode = false }),
                ), modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (openCollection == null && contentMode == VaultContentMode.MEDIA && vaultItems.isNotEmpty()) {
            VaultBrowseControls(query, { query = it; selectedItemIds = emptySet(); selectionMode = false }, kind, { kind = it; selectedItemIds = emptySet(); selectionMode = false }, expanded = searchExpanded, onCollapse = { searchExpanded = false })
        }
        when {
            !loaded -> GalleryLoadingState("Loading Vault…")
            contentMode == VaultContentMode.TRASH -> {
                uk.co.traynor.privategallery.ui.RecentlyDeletedPanel(recentlyDeleted,cropRevision+refreshRevision,
                    preview=onLoadTrashPreview ?: {item,done ->cameraActivity?.loadTrashPreview(item,done);Unit},
                    loadRetention=onLoadTrashRetention ?: {done ->cameraActivity?.loadTrashRetention(done);Unit},
                    saveRetention=onSaveTrashRetention ?: {days,done ->cameraActivity?.saveTrashRetention(days,done);Unit},
                    change=onChangeTrashItems ?: {items,delete,done ->cameraActivity?.changeTrashItems(items,delete,done);Unit},
                    refresh={refresh()},modifier=Modifier.weight(1f))
            }
            openCollection != null -> CollectionMediaGrid(
                openCollectionItems,
                onLoadPreview,
                onOpenViewer,
                cropRevision,
                Modifier.weight(1f),
                thumbnailMinSize = density.minSize,
                onRemove = { ids -> onRemoveItemsFromCollection(checkNotNull(openCollection).id, ids) { result ->
                    status = result
                    onLoadCollectionItems(checkNotNull(openCollection).id) { openCollectionItems = VaultBrowsePolicy.apply(it,sort=sort) }
                } },
            )
            contentMode == VaultContentMode.COLLECTIONS -> CollectionsGrid(
                collections = collections,
                onLoadCollectionItems = onLoadCollectionItems,
                onLoadPreview = onLoadPreview,
                cropRevision = cropRevision + refreshRevision,
                modifier = Modifier.weight(1f),
                onCreate = { creatingCollection = true },
                onOpen = { openCollection = it },
                onManage = { managingCollection = it },
            )
            vaultItems.isNotEmpty() && displayedItems.isEmpty() -> GalleryCard {
                Text("No matching media", style = MaterialTheme.typography.titleMedium)
                Text("Try another filename or show all media.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { query = ""; kind = MediaKindFilter.ALL }) { Text("Clear filters") }
            }
            displayedItems.isNotEmpty() -> {
                if (selectionMode || selectedItemIds.isNotEmpty()) {
                    Surface(shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(GalleryTokens.RowPaddingHorizontal, GalleryTokens.RowPaddingVertical), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${selectedItemIds.size} selected · $editingVaultLabel · filtered results", style = MaterialTheme.typography.titleMedium)
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { selectedItemIds = displayedItems.map { it.id }.toSet() }) { Text("Select all results (${displayedItems.size})") }
                            TextButton(onClick = { selectedItemIds = emptySet() }) { Text("Deselect all") }
                            TextButton(onClick = { selectionRuleOpen = true }) { Text("Date / size…") }
                            onTransferToHidden?.let {
                                TextButton(enabled=selectedItemIds.isNotEmpty() && !transferring,onClick={pendingHiddenMove=selectedItemIds.toList() to false}) {Text("Copy to Hidden")}
                                TextButton(enabled=selectedItemIds.isNotEmpty() && !transferring,onClick={pendingHiddenMove=selectedItemIds.toList() to true}) {Text("Move to Hidden")}
                            }
                            onRestoreFromHidden?.let { restore ->
                                TextButton(enabled=selectedItemIds.isNotEmpty(),onClick={restore(selectedItemIds.toList())}) {Text("Restore to…")}
                            }
                            TextButton(enabled = selectedItemIds.isNotEmpty(), onClick = { collectionPickerFor = selectedItemIds.toList() }) { Text("Add to collection") }
                            if (allowRestore) TextButton(enabled = selectedItemIds.isNotEmpty(), onClick = { confirmingBulkRestore = true }) { Text("Restore copies") }
                            TextButton(enabled = selectedItemIds.isNotEmpty(), onClick = { confirmingBulkTrash = true }) { Text("Delete") }
                            TextButton(onClick = { selectedItemIds = emptySet(); selectionMode = false }) { Text("Cancel") }
                            }
                        }
                    }
                }
                VaultMediaGrid(displayedItems, onLoadPreview, cropRevision, selectedItemIds, onSelection = { id -> selectionMode = true; selectedItemIds = selectedItemIds.toggle(id) }, onOpenViewer = onOpenViewer, modifier = Modifier.weight(1f), selectionMode = selectionMode, thumbnailMinSize = density.minSize, onDragSelection = { selectionMode = true; selectedItemIds = it })
            }
            else -> if (downloadsOnly) GalleryEmptyState(
                "No downloads yet", "New browser downloads are stored in your encrypted Nova Vault.", Icons.Default.Download
            ) else GalleryEmptyState("Your vault is empty",
                emptyDescription, Icons.Default.Lock, actionLabel = importLabel, onAction = requestImport)
        }
        if (status.isNotBlank()) GalleryFeedback(status)
        pendingHiddenMove?.let { (ids, move) ->
            ConfirmHiddenTransferDialog(ids.size,move,transferring,onDismiss={pendingHiddenMove=null},onConfirm={
                    pendingHiddenMove=null;transferring=true;transferCompleted=0;transferTotal=ids.size;transferStopping=false;transferCancelled.set(false)
                    onTransferToHidden?.invoke(ids,move,{transferCancelled.get()},{completed,total -> transferCompleted=completed;transferTotal=total}) {
                        status=it;transferring=false;selectedItemIds=emptySet();selectionMode=false;refresh()
                    }
                })
        }
        if (transferring) HiddenTransferProgressDialog(transferCompleted,transferTotal,transferStopping) {
            transferStopping=true;transferCancelled.set(true)
        }
        if (confirmingBulkTrash) VaultActionConfirmationDialog(VaultActionKind.RECENTLY_DELETED,selectedItemIds.size,
            onDismiss={confirmingBulkTrash=false},onConfirm={
                confirmingBulkTrash = false
                onMoveItemsToRecentlyDeleted(selectedItemIds.toList()) {
                    status = it; selectedItemIds = emptySet(); selectionMode = false; refresh()
                }
            })
        if (confirmingBulkRestore) VaultActionConfirmationDialog(VaultActionKind.RESTORE_GALLERY,selectedItemIds.size,
            onDismiss={confirmingBulkRestore=false},onConfirm={
                confirmingBulkRestore = false
                onRestoreSelectedVaultCopies(selectedItemIds.toList()) {
                    status = it; selectedItemIds = emptySet(); selectionMode = false; refresh()
                }
            })
        permanentlyDelete?.let { item -> VaultActionConfirmationDialog(VaultActionKind.PERMANENT_DELETE,1,
            onDismiss={permanentlyDelete=null},onConfirm={
                permanentlyDelete = null
                onChangeRecentlyDeleted(item, true) { status = it; refresh() }
            }) }
    }
    if (creatingCollection) NewCollectionDialog(
        onCreate = { name -> onCreateCollection(name) { result -> result.onSuccess { collections = collections + it; creatingCollection = false }.onFailure { status = "Unable to create collection." } } },
        onDismiss = { creatingCollection = false },
    )
    if (creatingImage) uk.co.traynor.privategallery.ui.CreateImageSheet(onGenerateImage,
        onSaved = { item ->
            creatingImage = false
            refresh()
            onOpenViewer(listOf(ViewerMediaEntry(item.id, item.mimeType)), mapOf(item.id to item), 0)
        }, onDismiss = { creatingImage = false }, vaultImages = vaultItems, onLoadPreview = onLoadPreview, vaultLabel = editingVaultLabel)
    collectionPickerFor?.let { ids -> CollectionPickerDialog(collections, onChoose = { collection ->
        onAddItemsToCollection(collection.id, ids) { status = it; selectedItemIds = emptySet(); selectionMode = false; collectionPickerFor = null; refresh() }
    }, onDismiss = { collectionPickerFor = null }) }
    managingCollection?.let { collection -> CollectionManagerDialog(
        collection = collection,
        onRename = { name -> onRenameCollection(collection.id, name) { status = it; managingCollection = null; refresh(); onFavouriteStateChanged() } },
        onDelete = { onDeleteCollection(collection.id) { status = it; managingCollection = null; refresh(); onFavouriteStateChanged() } },
        onSetFavourite = { onSetFavouriteCollection(collection.id) { status = it; managingCollection = null; refresh(); onFavouriteStateChanged() } },
        onDismiss = { managingCollection = null },
        onCover = {managingCollection=null;coverItems=emptyList();choosingCover=collection;onLoadCollectionItems(collection.id){coverItems=it}},
        onPin = {val done:(String)->Unit={status=it;managingCollection=null;refresh()};if(onPinCollection!=null)onPinCollection(collection.id,!collection.isPinned,done) else cameraActivity?.updatePrimaryCollectionPresentation(collection.id,null,!collection.isPinned,done)},
    ) }
    choosingCover?.let {collection ->
        fun saveCover(id:String?) {val done:(String)->Unit={status=it;choosingCover=null;refresh()};if(onSetCollectionCover!=null)onSetCollectionCover(collection.id,id,done) else cameraActivity?.updatePrimaryCollectionPresentation(collection.id,id,null,done)}
        CollectionCoverDialog(coverItems,collection.coverVaultItemId,::saveCover) {choosingCover=null}
    }
}

private enum class VaultContentMode { MEDIA, COLLECTIONS, TRASH }

private fun Set<String>.toggle(id: String): Set<String> = if (id in this) this - id else this + id

@Composable
private fun CompactVaultHeader(title: String, itemSummary: String, onAdd: () -> Unit, onBack: (() -> Unit)?) {
    MediaHeader(title, itemSummary, onAdd = onAdd, onBack = onBack)
}

@Composable
internal fun VaultMediaGrid(
    items: List<VaultItem>,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    cropRevision: Int,
    selectedIds: Set<String>,
    onSelection: (String) -> Unit,
    onOpenViewer: (List<ViewerMediaEntry>, Map<String, VaultItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    thumbnailMinSize: Int = ThumbnailDensity.COMPACT.minSize,
    onDragSelection: ((Set<String>) -> Unit)? = null,
) {
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val latestSelected by rememberUpdatedState(selectedIds)
    val latestDrag by rememberUpdatedState(onDragSelection)
    val orderedIds = items.map { it.id }
    // A stationary parent long-press must not become a child tap on release.
    // Consume its UP in Initial before child tap handling; semantic/keyboard clicks stay independent.
    var parentOwnsLongPress by remember { mutableStateOf(false) }
    val ownershipModifier = if(onDragSelection == null) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while(true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if(event.changes.any { it.pressed && !it.previousPressed }) parentOwnsLongPress = false
                if(parentOwnsLongPress) event.changes.filter { !it.pressed && it.previousPressed }.forEach { it.consume() }
            }
        }
    }
    val dragModifier = if(onDragSelection == null) Modifier else Modifier.pointerInput(orderedIds) {
        var anchor = -1
        var position = androidx.compose.ui.geometry.Offset.Zero
        var base = emptySet<String>()
        fun hit(point: androidx.compose.ui.geometry.Offset): Int = gridState.layoutInfo.visibleItemsInfo.firstOrNull { cell ->
            point.x >= cell.offset.x && point.x < cell.offset.x + cell.size.width && point.y >= cell.offset.y && point.y < cell.offset.y + cell.size.height
        }?.index ?: -1
        detectDragGesturesAfterLongPress(
            onDragStart = { point -> anchor = hit(point); parentOwnsLongPress = anchor >= 0; position = point; base = latestSelected; if(anchor >= 0) latestDrag?.invoke(base + orderedIds[anchor]) },
            onDrag = { change, _ -> position = change.position; val current = hit(position); if(anchor >= 0 && current >= 0) { change.consume(); latestDrag?.invoke(base + uk.co.traynor.privategallery.core.ui.MediaSelection.drag(orderedIds,anchor,current)) } },
            onDragEnd = { anchor = -1 }, onDragCancel = { anchor = -1 },
        )
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = thumbnailMinSize.dp),
        modifier = modifier.then(ownershipModifier).then(dragModifier),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(GalleryTokens.MediaGap),
        verticalArrangement = Arrangement.spacedBy(GalleryTokens.MediaGap),
    ) {
        items(items, key = { it.id }) { item ->
            VaultMediaTile(item, onLoadPreview, cropRevision, selected = item.id in selectedIds, onClick = {
                if (!selectionMode && selectedIds.isEmpty()) {
                    val entries = items.map { protected -> ViewerMediaEntry(protected.id, protected.mimeType) }
                    onOpenViewer(entries, items.associateBy { it.id }, entries.indexOfFirst { it.id == item.id })
                } else onSelection(item.id)
            }, onLongClick = if(onDragSelection==null) ({onSelection(item.id)}) else null,
                onSemanticLongClick = if(onDragSelection!=null) ({onSelection(item.id)}) else null)
        }
    }
}

@Composable
private fun CollectionMediaGrid(
    items: List<VaultItem>,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    onOpenViewer: (List<ViewerMediaEntry>, Map<String, VaultItem>, Int) -> Unit,
    cropRevision: Int,
    modifier: Modifier = Modifier,
    onRemove: ((List<String>) -> Unit)? = null,
    thumbnailMinSize: Int = ThumbnailDensity.COMPACT.minSize,
) {
    if (items.isEmpty()) {
        GalleryEmptyState("No media in this collection", "Add encrypted Vault media to this collection.", Icons.Default.PhotoLibrary)
    } else {
        var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
        LaunchedEffect(items) { selectedIds = selectedIds.intersect(items.mapTo(mutableSetOf()) { it.id }) }
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selectedIds.isNotEmpty() && onRemove != null) {
                Surface(shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.padding(GalleryTokens.RowPaddingHorizontal, GalleryTokens.RowPaddingVertical), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${selectedIds.size} selected", modifier = Modifier.weight(1f))
                        TextButton(onClick = { selectedIds = items.mapTo(linkedSetOf()) { it.id } }) { Text("All in collection") }
                        TextButton(onClick = { onRemove(selectedIds.toList()); selectedIds = emptySet() }) { Text("Remove") }
                        TextButton(onClick = { selectedIds = emptySet() }) { Text("Cancel") }
                    }
                }
            }
            VaultMediaGrid(items, onLoadPreview, cropRevision, selectedIds, { selectedIds = selectedIds.toggle(it) }, onOpenViewer, Modifier.weight(1f), thumbnailMinSize = thumbnailMinSize, onDragSelection = { selectedIds = it })
        }
    }
}

@Composable
private fun CollectionsGrid(
    collections: List<VaultCollection>,
    onLoadCollectionItems: (String, (List<VaultItem>) -> Unit) -> Unit,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    cropRevision: Int,
    onCreate: () -> Unit,
    onOpen: (VaultCollection) -> Unit,
    onManage: (VaultCollection) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (collections.isEmpty()) {
        GalleryEmptyState("No collections yet", "Keep related photos and videos together.", Icons.Default.PhotoAlbum,
            actionLabel = "New collection", onAction = onCreate)
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(152.dp),
            modifier = modifier,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(collections, key = { it.id }) { collection ->
                var members by remember(collection.id) { mutableStateOf<List<VaultItem>?>(null) }
                LaunchedEffect(collection.id, cropRevision) { onLoadCollectionItems(collection.id) { members = it } }
                val cover = members?.firstOrNull { it.id == collection.coverVaultItemId } ?: members?.firstOrNull()
                Surface(shape = GalleryTokens.CardShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(6.dp)) {
                    if (cover != null) VaultMediaTile(cover, onLoadPreview, cropRevision, onClick = { onOpen(collection) }, onLongClick = { onManage(collection) })
                    else Card(onClick = { onOpen(collection) }, shape = RoundedCornerShape(8.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Icon(Icons.Default.PhotoAlbum, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(collection.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(members?.let { "${it.size} ${if (it.size == 1) "item" else "items"}" } ?: "Loading…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onManage(collection) }) { Icon(Icons.Default.MoreVert, "Manage ${collection.name}") }
                    }
                }
                }
            }
        }
    }
}

@Composable
internal fun NewCollectionDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New collection") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Collection name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (name.trim().isNotEmpty()) onCreate(name) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CollectionManagerDialog(collection: VaultCollection, onRename: (String) -> Unit, onDelete: () -> Unit, onSetFavourite: () -> Unit, onDismiss: () -> Unit, onCover:()->Unit={}, onPin:()->Unit={}) {
    var name by remember(collection.id) { mutableStateOf(collection.name) }
    var confirmingDelete by remember { mutableStateOf(false) }
    AlertDialog(scrollBody = false,
        onDismissRequest = onDismiss,
        title = { Text("Manage collection") },
        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            Text("Deleting this collection removes organisation only. Vault media is retained.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (confirmingDelete) Text("Delete ${collection.name}? Vault media will not be deleted.", color = MaterialTheme.colorScheme.error)
            else {
                TextButton(onClick=onSetFavourite,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Set favourite")}
                TextButton(onClick=onCover,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Change cover")}
                TextButton(onClick=onPin,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(collection.isPinned)"Unpin collection" else "Pin collection")}
                TextButton(onClick={confirmingDelete=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Delete")}
            }
        } },
        confirmButton = { if (confirmingDelete) TextButton(onClick = onDelete) { Text("Delete collection") } else TextButton(onClick = { if (name.trim().isNotEmpty()) onRename(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick=onDismiss){Text("Cancel")} },
    )
}

@Composable
internal fun CollectionPickerDialog(collections: List<VaultCollection>, onChoose: (VaultCollection) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(scrollBody = false,
        onDismissRequest = onDismiss,
        title = { Text("Add to collection") },
        text = { androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (collections.isEmpty()) item { Text("Create a collection first.") }
            items(collections.size, key = { collections[it].id }) { index ->
                val collection = collections[index]
                androidx.compose.material3.OutlinedButton(onClick = { onChoose(collection) }, modifier = Modifier.fillMaxWidth()) {
                    Text(collection.name, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
internal fun FavouriteHome(
    onLoadFavouriteCollection: ((VaultCollection?) -> Unit) -> Unit,
    onLoadItems: ((List<VaultItem>) -> Unit) -> Unit,
    onLoadCollectionItems: (String, (List<VaultItem>) -> Unit) -> Unit,
    onAddItemsToCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onRemoveItemsFromCollection: (String, List<String>, (String) -> Unit) -> Unit,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    cropRevision: Int,
    onOpenVault: () -> Unit,
    onOpenViewer: (List<ViewerMediaEntry>, Map<String, VaultItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var collection by remember { mutableStateOf<VaultCollection?>(null) }
    var allItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var collectionItems by remember { mutableStateOf<List<VaultItem>>(emptyList()) }
    var addingItems by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(cropRevision) { onLoadFavouriteCollection { collection = it; onLoadItems { allItems = it } } }
    LaunchedEffect(collection?.id, cropRevision) { collection?.let { onLoadCollectionItems(it.id) { collectionItems = it } } }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = GalleryTokens.MediaGap, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactVaultHeader(collection?.name ?: "Favourite", "${collectionItems.size} ${if (collectionItems.size == 1) "item" else "items"}", onAdd = { addingItems = true }, onBack = null)
        if (collection == null) GalleryCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No favourite collection selected.")
                Text("Choose one of your Collections from Vault. Open its menu and choose Set favourite.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.OutlinedButton(onClick = onOpenVault) { Text("Open Vault") }
            }
        }
        else CollectionMediaGrid(collectionItems, onLoadPreview, onOpenViewer, cropRevision, Modifier.weight(1f), onRemove = { ids ->
            onRemoveItemsFromCollection(collection!!.id, ids) { result ->
                status = result
                onLoadCollectionItems(collection!!.id) { collectionItems = it }
            }
        })
        if (status.isNotBlank()) Surface(shape = GalleryTokens.RowShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) { Text(status, Modifier.padding(GalleryTokens.RowPaddingHorizontal, GalleryTokens.RowPaddingVertical)) }
    }
    if (addingItems && collection != null) ExistingVaultItemsDialog(
        items = allItems,
        onAdd = { ids -> onAddItemsToCollection(collection!!.id, ids) { result ->
            status = result
            addingItems = false
            onLoadCollectionItems(collection!!.id) { collectionItems = it }
        } },
        onDismiss = { addingItems = false },
    )
}

@Composable
internal fun ExistingVaultItemsDialog(items: List<VaultItem>, onAdd: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    AlertDialog(scrollBody = false,
        onDismissRequest = onDismiss,
        title = { Text("Add Vault media") },
        text = { androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (items.isEmpty()) item { Text("No Vault media available.") }
            items(items.size, key = { items[it].id }) { index ->
                val item = items[index]
                androidx.compose.material3.OutlinedButton(onClick = { selected = selected.toggle(item.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (item.id in selected) "✓ ${item.displayName}" else item.displayName, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        } },
        confirmButton = { TextButton(enabled = selected.isNotEmpty(), onClick = { onAdd(selected.toList()) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultMediaTile(
    item: VaultItem,
    onLoadPreview: (VaultItem, (Result<Bitmap>) -> Unit) -> Unit,
    cropRevision: Int,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = {},
    onSemanticLongClick: (() -> Unit)? = null,
) {
    val sensitive = uk.co.traynor.privategallery.ui.LocalSensitivePreviews.current
    val previewAlive = remember(item.id, cropRevision) { java.util.concurrent.atomic.AtomicBoolean(true) }
    var preview by remember(item.id, cropRevision) { mutableStateOf<Bitmap?>(null) }
    var previewLoading by remember(item.id, cropRevision) { mutableStateOf(VaultPreviewPolicy.shouldGenerate(item.mimeType, item.plaintextSize)) }
    var previewFailed by remember(item.id, cropRevision) { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(previewAlive) { onDispose { previewAlive.set(false) } }
    androidx.compose.runtime.DisposableEffect(preview) {
        val owned = preview
        onDispose { if (sensitive) owned?.recycle() }
    }
    LaunchedEffect(item.id, cropRevision) {
        if (VaultPreviewPolicy.shouldGenerate(item.mimeType, item.plaintextSize)) {
            onLoadPreview(item) { result ->
                val candidate = result.getOrNull()
                if (!previewAlive.get()) { if (sensitive) candidate?.recycle() }
                else { preview = candidate; previewFailed = result.isFailure || candidate == null; previewLoading = false }
            }
        }
    }
    Card(
        modifier = Modifier.semantics { contentDescription = item.displayName; this.selected = selected; if(onSemanticLongClick!=null)this.onLongClick(label="Select media") {onSemanticLongClick();true} }.combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select media"),
        shape = GalleryTokens.ThumbnailShape,
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            preview?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } ?: Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (previewLoading) CircularProgressIndicator(Modifier.size(22.dp).semantics { contentDescription = "Loading preview" }, strokeWidth = 2.dp)
                else Icon(if (previewFailed) Icons.Default.BrokenImage else if (item.mimeType.startsWith("video/")) Icons.Default.Videocam else Icons.Default.Image,
                    contentDescription = if (previewFailed) "Preview unavailable" else if (item.mimeType.startsWith("video/")) "Video" else "Photo",
                    modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ProtectedMediaTilePolicy.showVideoIndicator(item.mimeType)) {
                Surface(
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(4.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                ) {
                    Icon(Icons.Default.PlayArrow, "Video", Modifier.padding(3.dp).size(16.dp), tint = androidx.compose.ui.graphics.Color.White)
                }
            }
            if (selected) Surface(
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(4.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
            ) { Text("✓", modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

private const val MAX_PICKED_MEDIA = 50

@Composable
internal fun HiddenPolicySettings(timeout:AutoLockTimeout,onTimeoutChanged:(AutoLockTimeout)->Unit,onUsePrimary:()->Unit) {
    SettingsSection("Hidden Space — independent settings") {
        Text("Hidden auto-lock",style=MaterialTheme.typography.titleMedium)
        Text("Applies after the app leaves the foreground, not while using it or switching tabs. Manual Nova Space lock and screen-off still lock Hidden immediately. Nova Space may require its own PIN before Hidden can be shown.")
        Column(Modifier.selectableGroup()) {AutoLockTimeout.entries.forEach {value ->
            GalleryChoiceRow(value.label,value==timeout) {onTimeoutChanged(value)}
        }}
        Text("Locks Hidden immediately and requires fresh Nova Space PIN or authorized biometric authentication before showing Nova Space media.")
        OutlinedButton(onClick=onUsePrimary,modifier=Modifier.fillMaxWidth()) {Text("Return to Nova Space")}
    }
}

/** Actual application modal components; extracted without moving their storage/auth callbacks. */
@Composable
internal fun DeviceAlbumSelector(albums:List<uk.co.traynor.privategallery.core.gallery.DeviceAlbum>,selectedId:String?,enabled:Boolean=true,onChoose:(String?)->Unit) {
    var open by remember {mutableStateOf(false)}
    Box {
        OutlinedButton(onClick={open=true},enabled=enabled, modifier=Modifier.fillMaxWidth().padding(horizontal=4.dp), shape=GalleryTokens.RowShape) {
            Text("Album: ${albums.firstOrNull {it.id==selectedId}?.name ?: "All media"}", Modifier.weight(1f), textAlign=androidx.compose.ui.text.style.TextAlign.Start)
            Icon(Icons.Default.ArrowDropDown,null)
        }
        androidx.compose.material3.DropdownMenu(expanded=open&&enabled,onDismissRequest={open=false}) {
            androidx.compose.material3.DropdownMenuItem(text={Text("All media")},onClick={open=false;onChoose(null)},
                leadingIcon={androidx.compose.material3.RadioButton(selectedId==null,null)})
            albums.forEach {album ->
                androidx.compose.material3.DropdownMenuItem(text={Text(album.name)},onClick={open=false;onChoose(album.id)},
                    leadingIcon={androidx.compose.material3.RadioButton(selectedId==album.id,null)})
            }
        }
    }
}

@Composable
internal fun RestoreEncryptedVaultDialog(requestId:Uri,onDismiss:()->Unit,onRestore:(CharArray,CharArray,(Boolean)->Unit)->Unit) {
    var recovery by remember(requestId){mutableStateOf("")}
    var pin by remember(requestId){mutableStateOf("")}
    var confirm by remember(requestId){mutableStateOf("")}
    var restoring by remember(requestId){mutableStateOf(false)}
    var error by remember(requestId){mutableStateOf("")}
    AlertDialog(scrollBody=false,properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),onDismissRequest={if(!restoring)onDismiss()},title={Text("Restore encrypted Vault")},
        text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Enter the offline recovery key saved with this Vault. Choose a new PIN for this device.")
            OutlinedTextField(recovery,{recovery=it},label={Text("Recovery key")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            OutlinedTextField(pin,{pin=it.filter(Char::isDigit)},label={Text("New PIN")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
            OutlinedTextField(confirm,{confirm=it.filter(Char::isDigit)},label={Text("Confirm PIN")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }},confirmButton={TextButton(enabled=!restoring,onClick={
            if(pin.length<6 || pin!=confirm || recovery.isBlank())error="Enter your recovery key and confirm a PIN of at least six digits."
            else {
                restoring=true
                onRestore(recovery.toCharArray(),pin.toCharArray()) {success ->
                    restoring=false
                    if(!success)error="Unable to authenticate this backup. Check the key and archive."
                }
                recovery="";pin="";confirm=""
            }
        }){Text(if(restoring)"Restoring…" else "Restore Vault")}},dismissButton={TextButton(enabled=!restoring,onClick=onDismiss){Text("Cancel")}})
}

@Composable
internal fun VerifyRecoveryExportDialog(requestId:Uri,onExport:(CharArray)->Unit,onDismiss:()->Unit) {
    var recovery by remember(requestId){mutableStateOf("")}
    var error by remember(requestId){mutableStateOf("")}
    AlertDialog(scrollBody=false,properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),onDismissRequest=onDismiss,title={Text("Verify recovery key")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Only encrypted Vault media and metadata will be saved. Your PIN, Browser and AI settings are excluded.")
            OutlinedTextField(recovery,{recovery=it},label={Text("Offline recovery key")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }},confirmButton={TextButton(onClick={if(recovery.isBlank())error="Enter the recovery key." else {onExport(recovery.toCharArray());recovery=""}}){Text("Export")}},
        dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@Composable
internal fun ThirdPartyLicencesDialog(notices:String,onDismiss:()->Unit) {
    AlertDialog(scrollBody=false,onDismissRequest=onDismiss,title={Text("Third-party licences")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){Text(notices)}},
        confirmButton={TextButton(onClick=onDismiss,modifier=Modifier.heightIn(min=48.dp)){Text("Close")}})
}

@Composable
internal fun ConfirmHiddenTransferDialog(count:Int,move:Boolean,busy:Boolean,onDismiss:()->Unit,onConfirm:()->Unit) {
    val action=if(move)"Move" else "Copy"
    AlertDialog(onDismissRequest=onDismiss,title={Text("$action $count selected items?")},
        text={Text("Source: Nova Space\nDestination: Hidden Space\nSelected: $count\n\n"+
            if(move)"Each Hidden copy is verified before its Nova Space original enters Recently Deleted under the Nova Space retention setting. Failed transfers retain their originals."
            else "Each Hidden copy is verified. Nova Space originals are retained.")},
        confirmButton={TextButton(enabled=!busy,onClick=onConfirm){Text("$action to Hidden")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@Composable
internal fun HiddenTransferProgressDialog(completed:Int,total:Int,stopping:Boolean,onCancel:()->Unit) {
    AlertDialog(scrollBody=false,onDismissRequest={},title={Text("Transferring to Hidden")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Nova Space → Hidden Space")
            Text("$completed / $total processed · verified and failed totals follow")
            androidx.compose.material3.LinearProgressIndicator(progress={if(total==0)0f else completed.toFloat()/total},modifier=Modifier.fillMaxWidth())
            Text(if(stopping)"Stopping after the current copy is safely verified…" else "Keep the app open. Cancel safely stops after the current copy; originals for unfinished items are retained.")
        }},confirmButton={TextButton(enabled=!stopping,onClick=onCancel){Text("Cancel transfer")}})
}

internal enum class VaultActionKind {RECENTLY_DELETED,RESTORE_GALLERY,PERMANENT_DELETE}
@Composable
internal fun VaultActionConfirmationDialog(kind:VaultActionKind,count:Int,onDismiss:()->Unit,onConfirm:()->Unit) {
    val title=when(kind){VaultActionKind.RECENTLY_DELETED->"Move $count items to Recently Deleted?";VaultActionKind.RESTORE_GALLERY->"Restore $count copies to Gallery?";VaultActionKind.PERMANENT_DELETE->"Delete permanently?"}
    val detail=when(kind){VaultActionKind.RECENTLY_DELETED->"Encrypted copies remain recoverable under this vault’s retention setting. Existing collection membership is restored with them.";VaultActionKind.RESTORE_GALLERY->"Every copy is verified before publication. Restricted AI items stay in the Vault; Vault originals are retained.";VaultActionKind.PERMANENT_DELETE->"This permanently removes the encrypted copy. It cannot be undone."}
    val action=when(kind){VaultActionKind.RECENTLY_DELETED->"Move to Recently Deleted";VaultActionKind.RESTORE_GALLERY->"Restore copies";VaultActionKind.PERMANENT_DELETE->"Delete now"}
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={Text(detail)},
        confirmButton={TextButton(onClick=onConfirm){Text(action)}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

@Composable
internal fun CollectionCoverDialog(items:List<VaultItem>,selectedId:String?,onChoose:(String?)->Unit,onDismiss:()->Unit) {
    AlertDialog(scrollBody=false,onDismissRequest=onDismiss,title={Text("Choose collection cover")},
        text={androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=360.dp).selectableGroup()) {
            item {GalleryChoiceRow("Use automatic cover",selectedId==null){onChoose(null)}}
            items(items.size,key={items[it].id}) {index ->val media=items[index];GalleryChoiceRow(media.displayName,selectedId==media.id){onChoose(media.id)}}
        }},confirmButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}

// Process-scoped to reject an obsolete Activity's deletion completion after recreation.
private val privateAppProfileClearBarrier=uk.co.traynor.privategallery.core.privateapps.PrivateAppClearBarrier()
