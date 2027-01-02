package uk.co.traynor.privategallery.core.update

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.File
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE
import uk.co.traynor.privategallery.home2.downloadVerifiedNovaApk
import uk.co.traynor.privategallery.home2.openNovaUpdatePartial
import uk.co.traynor.privategallery.home2.discardNovaUpdatePartial
import uk.co.traynor.privategallery.home2.restoreVerifiedNovaApk
import uk.co.traynor.privategallery.home2.discardNovaReadyCandidate
import java.util.concurrent.atomic.AtomicBoolean

/** Existing Updates & About flow; no Vault access or additional update channel. */
class NovaUpdateModel internal constructor(app: Application, private val releases: GithubReleaseUpdateService) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, GithubReleaseUpdateService())
    private val context = app.applicationContext
    private val preferences = context.getSharedPreferences("private-gallery-settings", 0)
    private val archiveCache = UpdateArchiveCache(context)
    var state by mutableStateOf(NovaUpdateState()); private set
    var lastChecked by mutableStateOf(preferences.getString("update-last-checked", "Never") ?: "Never"); private set
    internal var archiveReview by mutableStateOf<UpdateArchiveReview?>(null); private set
    internal var archiveCleanupMessage by mutableStateOf<String?>(null); private set
    internal var archiveBusy by mutableStateOf(false); private set
    private var job: Job? = null
    private var apk: File? = null
    private var permissionPending = false
    @Volatile private var generation = 0L
    private var discardTransfer: AtomicBoolean? = null
    private var stopTransfer: AtomicBoolean? = null
    private val recoveryKey = "update-transfer-interrupted"
    private val cancelKey = "update-transfer-discard-pending"
    private val readyKey = "update-final-candidate"
    private fun rememberTransfer() = preferences.edit().putBoolean(recoveryKey, true).commit()
    private fun rememberCandidate(file: File) = preferences.edit().putString(readyKey,file.name).commit()
    private fun candidateHint() = preferences.getString(readyKey,null)?.takeIf { UpdateReadyCandidate.isCandidateName(it) }
    private fun forgetTransfer() = preferences.edit().remove(recoveryKey).remove(cancelKey).remove(readyKey).commit()
    private suspend fun discardSavedTransfer() {
        val candidate = candidateHint()
        withContext(Dispatchers.IO) {
            discardNovaUpdatePartial(context)
            candidate?.let { discardNovaReadyCandidate(context,it) }
        }
        check(forgetTransfer())
    }
    init {
        if (preferences.getLong("update-install-target",0)>0) {
            state=NovaUpdateState(UpdatePhase.INSTALLATION_REQUESTED,"Checking Android installation result")
            refreshInstalled()
            if(state.phase==UpdatePhase.INSTALLATION_REQUESTED)
                state=NovaUpdateState(UpdatePhase.CANCELLED,"Installation cancelled or not completed. Check for updates to retry.")
        } else if (preferences.getBoolean(cancelKey, false)) {
            state = NovaUpdateState(message = "Previous cancellation interrupted. Check for updates to finish discarding safely.")
        } else if (candidateHint() != null) {
            state = NovaUpdateState(message = "A downloaded update may be cached. Check for updates to reverify it.")
        } else if (preferences.getBoolean(recoveryKey, false)) {
            state = NovaUpdateState(message = "Previous download interrupted. Check for updates to resume safely.")
        }
    }
    private fun installed() = context.packageManager.getPackageInfo(context.packageName,0)
    fun refreshInstalled() {
        val target=preferences.getLong("update-install-target",0)
        val actual=installed()
        if(UpdateInstallPolicy.confirmedInstalled(target,actual.longVersionCode)) {
            NovaUpdateWelcomeStore(context).recordConfirmed(target, actual.longVersionCode)
            apk = null
            preferences.edit().remove(readyKey).commit()
            state = NovaUpdateState(UpdatePhase.UP_TO_DATE, "${actual.versionName} · Up to date")
            if (preferences.getString("update-install-archive", null) == null) {
                preferences.edit().remove("update-install-target").commit()
            } else {
                reviewArchives()
            }
        }
    }

    internal fun reviewArchives() = reviewArchives(null)

    internal fun removeArchives(selected: Set<UpdateArchive>) {
        if (selected.isNotEmpty()) reviewArchives { archiveCache.remove(selected) }
    }

    private fun reviewArchives(clean: (() -> UpdateArchiveCleanup)?) {
        if (archiveBusy || state.busy) return
        archiveBusy = true
        archiveReview = null
        archiveCleanupMessage = null
        viewModelScope.launch {
            try {
                val target = preferences.getLong("update-install-target", 0)
                val completed = preferences.getString("update-install-archive", null)
                val (installedCleanup, requestedCleanup, review) = withContext(Dispatchers.IO) {
                    val confirmed = completed?.let { archiveCache.removeCompletedDownload(it, target) }
                    Triple(confirmed, clean?.invoke(), archiveCache.review())
                }
                if (installedCleanup != null && preferences.getLong("update-install-target", 0) == target &&
                    preferences.getString("update-install-archive", null) == completed) {
                    preferences.edit().remove("update-install-target").remove("update-install-archive").commit()
                }
                archiveReview = review
                val removed = listOfNotNull(installedCleanup, requestedCleanup)
                if (removed.isNotEmpty()) {
                    val count = removed.sumOf { it.removedCount }
                    val bytes = removed.sumOf { it.reclaimedBytes }
                    archiveCleanupMessage = "Removed $count update packages · ${updateMegabytes(bytes)} MB recovered"
                }
            } catch (_: java.io.IOException) {
                archiveCleanupMessage = "Update storage could not be reviewed."
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                archiveCleanupMessage = "Android could not verify the installed NovaOS package."
            } finally {
                archiveBusy = false
            }
        }
    }
    fun check() {
        if(state.busy || archiveBusy)return
        apk?.takeIf { it.name != candidateHint() }?.delete()
        apk=null
        state=NovaUpdateState(UpdatePhase.CHECKING,"Checking…")
        job=viewModelScope.launch {
            if (preferences.getBoolean(cancelKey,false)) {
                try {
                    discardSavedTransfer()
                } catch(failure: CancellationException) { throw failure }
                catch(_: Exception) {
                    state=NovaUpdateState(UpdatePhase.FAILED,"Could not discard the earlier download. Check again to retry cancellation.")
                    return@launch
                }
            }
            val actual=installed()
            val result=withContext(Dispatchers.IO) { releases.check(actual.versionName ?: "0",actual.longVersionCode) }
            state=when(result) {
                is UpdateCheck.Available -> {
                    val release = result.release
                    val candidate = candidateHint()
                    if (candidate != null && context.packageName == NOVA_PACKAGE) {
                        state=NovaUpdateState(UpdatePhase.CHECKING,
                            "Revalidating cached update against the current release…",release)
                        val active=currentCoroutineContext()[Job]!!
                        val identity=try {
                            withContext(Dispatchers.IO) {
                                checkNotNull(releases.verifiedIdentity(release)).also {
                                    check(it.versionCode>installed().longVersionCode)
                                }
                            }
                        } catch (failure: CancellationException) { throw failure }
                        catch (_: Exception) {
                            state=NovaUpdateState(UpdatePhase.FAILED,
                                "Cached update could not be tied to the current release. Check again.",release)
                            return@launch
                        }
                        val recovered=try {
                            withContext(Dispatchers.IO) {
                                restoreVerifiedNovaApk(context,identity,candidate,release.apkSizeBytes) { !active.isActive }
                            }
                        } catch (failure: CancellationException) { throw failure }
                        catch (_: Exception) { null }
                        if (recovered != null) {
                            apk=recovered
                            val bytes=recovered.length()
                            state=NovaUpdateState(UpdatePhase.READY,"Ready to install · cached package reverified",
                                release,bytes=bytes,total=bytes)
                            lastChecked=java.text.DateFormat.getDateTimeInstance().format(java.util.Date())
                            preferences.edit().putString("update-last-checked",lastChecked).commit()
                            return@launch
                        }
                        // A bad, missing or superseded candidate must not resurrect READY.
                        // Explicitly retire this dedicated cache candidate before new download.
                        try {
                            withContext(Dispatchers.IO) { discardNovaReadyCandidate(context,candidate) }
                            check(preferences.edit().remove(readyKey).commit())
                        } catch (failure: CancellationException) { throw failure }
                        catch (_: Exception) {
                            state=NovaUpdateState(UpdatePhase.FAILED,
                                "Cached package was not verified and could not be retired. Check again.",release)
                            return@launch
                        }
                    }
                    // A persisted hint is not release or verification authority. Rebind to
                    // today's verified release before exposing any bytes from private storage.
                    val retained = if (context.packageName == NOVA_PACKAGE && preferences.getBoolean(recoveryKey, false)) {
                        withContext(Dispatchers.IO) {
                            try {
                                val size = checkNotNull(release.apkSizeBytes)
                                val identity = checkNotNull(releases.verifiedIdentity(release))
                                check(identity.versionCode > installed().longVersionCode)
                                openNovaUpdatePartial(context, identity, size)?.use { it.offset() } ?: 0L
                            } catch (failure: CancellationException) { throw failure }
                            catch (_: Exception) { 0L }
                        }
                    } else 0L
                    if (retained > 0) NovaUpdateState(UpdatePhase.PAUSED,"Previous download recovered. Resume to revalidate and continue.",release,
                        bytes=retained,total=release.apkSizeBytes ?: -1)
                    else NovaUpdateState(UpdatePhase.AVAILABLE,"${release.version.raw} · Build ${release.versionCode} available",release)
                }
                is UpdateCheck.UpToDate -> {
                    // Do not retain a readiness hint for an already-installed version.
                    // Leave archive cleanup to the established original-signer policy.
                    preferences.edit().remove(readyKey).commit()
                    NovaUpdateState(UpdatePhase.UP_TO_DATE,"${actual.versionName} · Up to date",result.release)
                }
                is UpdateCheck.Failed -> NovaUpdateState(UpdatePhase.FAILED,result.reason.userMessage)
            }
            if(result !is UpdateCheck.Failed) {
                lastChecked=java.text.DateFormat.getDateTimeInstance().format(java.util.Date())
                preferences.edit().putString("update-last-checked",lastChecked).commit()
            }
        }
    }
    fun download(onReady: () -> Unit) {
        if(state.busy || archiveBusy)return
        if(context.packageName!=NOVA_PACKAGE) {state=state.copy(phase=UpdatePhase.FAILED,message="Production updates require installed NovaOS.");return}
        if(preferences.getBoolean(cancelKey,false)) { check(); return }
        if(state.phase==UpdatePhase.READY && apk?.isFile==true) {onReady();return}
        if(candidateHint()!=null) {check();return}
        val release=state.release ?: return
        val wifiOnly = UpdateDownloadPolicy.wifiOnly(context)
        val downloadNetwork = if (wifiOnly) UpdateDownloadPolicy.wifiNetwork(context) else null
        if (wifiOnly && downloadNetwork == null) {
            state = state.copy(phase = UpdatePhase.FAILED, message = "Connect to Wi-Fi to download the update, or turn off Wi-Fi-only downloads.")
            return
        }
        if (!rememberTransfer()) {
            state = state.copy(phase=UpdatePhase.FAILED,message="Could not save transfer recovery state. Retry safely.")
            return
        }
        val ticket=++generation
        val discard = AtomicBoolean(false)
        val stop = AtomicBoolean(false)
        discardTransfer = discard
        stopTransfer = stop
        var retained = 0L
        state=NovaUpdateState(UpdatePhase.DOWNLOADING,"Connecting…",release,total=release.apkSizeBytes ?: -1)
        job=viewModelScope.launch {
            try {
                val active=currentCoroutineContext()[Job]!!
                val file=withContext(Dispatchers.IO) {
                    val identity=checkNotNull(releases.verifiedIdentity(release))
                    check(identity.versionCode>installed().longVersionCode)
                    val meter=UpdateTransferMeter()
                    downloadVerifiedNovaApk(context,identity,expectedSize=release.apkSizeBytes,downloadNetwork=downloadNetwork,
                        resumePartial=true,discardPartial=discard::get,onRetainedPrefix={ retained=it },
                        onWillPromote={ candidate -> check(rememberCandidate(candidate)) },onTransferStart={ prefix ->
                            meter.reset(prefix)
                            viewModelScope.launch { if(generation==ticket && state.phase==UpdatePhase.DOWNLOADING)
                                state=state.copy(message="Downloading…",bytes=prefix,bytesPerSecond=null) }
                        },onProgress={ bytes,total ->
                        val sample=meter.sample(bytes,total)
                        if(sample!=null)viewModelScope.launch { if(generation==ticket && state.phase==UpdatePhase.DOWNLOADING)state=state.copy(bytes=bytes,total=total,bytesPerSecond=sample.bytesPerSecond) }
                    },cancelled={ stop.get() || !active.isActive || generation!=ticket },onVerifying={
                        viewModelScope.launch { if(generation==ticket && state.phase==UpdatePhase.DOWNLOADING)state=state.copy(phase=UpdatePhase.VERIFYING,message="Verifying package, signature and integrity…") }
                    }).also {
                        if(!active.isActive || generation!=ticket) {
                            if(discard.get() || candidateHint()!=it.name) it.delete()
                            throw CancellationException()
                        }
                    }
                }
                if(ticket!=generation){
                    if(discard.get() || candidateHint()!=file.name) file.delete()
                    return@launch
                }
                if(stop.get()) { file.delete(); finishStopped(discard.get(), retained); return@launch }
                // The candidate basename was committed before atomic promotion.
                // Restoration never trusts the hint without full revalidation.
                if(candidateHint()!=file.name) {
                    file.delete()
                    state=state.copy(phase=UpdatePhase.FAILED,message="Could not save verified update recovery. Retry safely.")
                    return@launch
                }
                preferences.edit().remove(recoveryKey).commit()
                apk=file
                state=state.copy(phase=UpdatePhase.READY,message="Ready to install",
                    bytes=file.length(),total=file.length(),bytesPerSecond=null)
            } catch(failure:CancellationException) { throw failure }
            catch(failure:Exception) {
                if(generation==ticket && stop.get()) finishStopped(discard.get(), retained)
                else if(generation==ticket)state=state.copy(phase=UpdatePhase.FAILED,bytes=retained,bytesPerSecond=null,message=when {
                    failure.message?.contains("storage",true)==true -> "Insufficient storage. Free space and retry."
                    wifiOnly && UpdateDownloadPolicy.wifiNetwork(context) == null -> "Wi-Fi connection lost. Reconnect and retry safely."
                    failure is java.io.IOException -> "Connection interrupted. Reconnect and retry safely."
                    else -> "Download or verification failed. Retry safely."
                })
            } finally {
                if(generation==ticket) { stopTransfer=null; discardTransfer=null }
            }
        }
    }

    private suspend fun finishStopped(discard: Boolean, retained: Long) {
        if(discard) {
            // Even a cancellation delivered before the HTTP transfer was opened must
            // retire any older paused slot. The writer has unwound before this runs.
            try {
                discardSavedTransfer()
                state=state.copy(phase=UpdatePhase.CANCELLED,message="Download cancelled",bytes=0,bytesPerSecond=null)
            } catch(failure: CancellationException) { throw failure }
            catch(_: Exception) {
                state=state.copy(phase=UpdatePhase.FAILED,message="Could not discard the partial download. Retry cancellation safely.",bytes=0,bytesPerSecond=null)
            }
        } else {
            // A stop racing final promotion can leave a hint to a deleted file;
            // retire it before resuming so the paused prefix remains recoverable.
            preferences.edit().remove(readyKey).commit()
            state=state.copy(phase=UpdatePhase.PAUSED,bytes=retained,bytesPerSecond=null,
                message=if(retained>0) "Download paused. Saved bytes will be revalidated on resume."
                    else "Download paused. Resume will validate any saved bytes or restart safely.")
        }
    }

    fun pause() {
        if(state.phase!=UpdatePhase.DOWNLOADING)return
        val stop = stopTransfer ?: return
        stop.set(true)
        state=state.copy(phase=UpdatePhase.PAUSING,message="Pausing download…",bytesPerSecond=null)
    }

    override fun onCleared() {
        ++generation;job?.cancel()
        if(state.phase!=UpdatePhase.INSTALLATION_REQUESTED)apk?.takeIf { it.name != candidateHint() }?.delete()
        super.onCleared()
    }
    fun cancel() {
        if(state.phase==UpdatePhase.INSTALLATION_REQUESTED || state.phase==UpdatePhase.CANCELLING ||
            state.phase==UpdatePhase.CHECKING || archiveBusy)return
        if (!preferences.edit().putBoolean(cancelKey,true).remove(recoveryKey).commit()) {
            // A failed intent write must not be presented as durable cancellation;
            // leave the current transfer unchanged and let the owner retry.
            state=state.copy(message="Could not save cancellation request. Retry safely.")
            return
        }
        discardTransfer?.set(true)
        val stop = stopTransfer
        state=state.copy(phase=UpdatePhase.CANCELLING,message="Discarding download…",bytesPerSecond=null)
        if(stop != null) {
            stop.set(true)
            // Wait for worker to finish/sync/release the lock; do not expose a
            // retry or claim cancellation while the writer is still running.
            return
        }
        apk?.takeIf { it.name != candidateHint() }?.delete();apk=null
        job=viewModelScope.launch { finishStopped(true,0L) }
    }
    fun permissionResult(granted: Boolean) {
        permissionPending = false
        if(!granted && state.phase==UpdatePhase.READY)
            state=state.copy(message="Allow installs from NovaOS to continue. Your installed version is unchanged.")
    }
    fun requestInstall(launch: (Intent) -> Unit, permission: (Intent) -> Unit) {
        if(state.phase!=UpdatePhase.READY || permissionPending)return
        if(!context.packageManager.canRequestPackageInstalls()) {
            permissionPending = true
            try { permission(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${context.packageName}"))) }
            catch(_:Exception) { permissionPending=false;state=state.copy(message="Android install permission settings are unavailable. Retry safely.") }
            return
        }
        val file=apk?.takeIf { it.isFile } ?: run {state=state.copy(phase=UpdatePhase.FAILED,message="Update file unavailable. Download again.");return}
        try {
            val release=checkNotNull(state.release)
            check(checkNotNull(release.versionCode)>installed().longVersionCode)
            val intent=Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(context,"${context.packageName}.fileprovider",file),"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,true)
            // Start the supported intent directly; package-visibility query results are not authority.
            check(preferences.edit()
                .remove(recoveryKey)
                .putLong("update-install-target",release.versionCode!!)
                .putString("update-install-archive", file.name)
                .commit())
            state=state.copy(phase=UpdatePhase.INSTALLATION_REQUESTED,message="Installation requested · confirm in Android")
            launch(intent)
        } catch(_:Exception) {state=state.copy(phase=UpdatePhase.FAILED,message="Android installer could not be opened. Retry installation.")}
    }
    fun installResult(resultCode:Int) {
        refreshInstalled()
        if(state.phase==UpdatePhase.UP_TO_DATE)return
        state=state.copy(phase=if(resultCode==android.app.Activity.RESULT_CANCELED)UpdatePhase.CANCELLED else UpdatePhase.FAILED,
            message=if(resultCode==android.app.Activity.RESULT_CANCELED)"Installation cancelled · your existing NovaOS is unchanged" else "Android did not install the update. Retry safely.")
    }
}
