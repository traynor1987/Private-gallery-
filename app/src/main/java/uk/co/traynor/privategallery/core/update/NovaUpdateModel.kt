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
import kotlinx.coroutines.flow.collect
import java.io.File
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE
import uk.co.traynor.privategallery.home2.openNovaUpdatePartial
import uk.co.traynor.privategallery.home2.discardNovaUpdatePartial
import uk.co.traynor.privategallery.home2.restoreVerifiedNovaApk
import uk.co.traynor.privategallery.home2.discardNovaReadyCandidate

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
    private val recoveryKey = "update-transfer-interrupted"
    private val cancelKey = "update-transfer-discard-pending"
    private val readyKey = "update-final-candidate"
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
    init {
        NovaUpdateTransfer.attach(context)?.let { snapshot ->
            if (state.phase != UpdatePhase.INSTALLATION_REQUESTED && state.phase != UpdatePhase.UP_TO_DATE) {
                state = snapshot.state
                apk = snapshot.file
            }
        }
        viewModelScope.launch {
            NovaUpdateTransfer.snapshots.collect { snapshot ->
                if (snapshot != null && state.phase != UpdatePhase.INSTALLATION_REQUESTED) {
                    state = snapshot.state
                    apk = snapshot.file
                }
            }
        }
    }
    private fun installed() = context.packageManager.getPackageInfo(context.packageName,0)
    fun refreshInstalled() {
        val target=preferences.getLong("update-install-target",0)
        val actual=installed()
        if(UpdateInstallPolicy.confirmedInstalled(target,actual.longVersionCode)) {
            NovaUpdateWelcomeStore(context).recordConfirmed(target, actual.longVersionCode)
            NovaUpdateTransfer.forgetSnapshot()
            NovaUpdateTransfer.cancelNotification(context)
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
        if (archiveBusy || state.busy || NovaUpdateTransfer.isActive(context)) return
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
        if(state.busy || archiveBusy || NovaUpdateTransfer.isActive(context))return
        NovaUpdateTransfer.forgetSnapshot()
        NovaUpdateTransfer.cancelNotification(context)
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
        if(state.busy || archiveBusy || NovaUpdateTransfer.isActive(context))return
        if(context.packageName!=NOVA_PACKAGE) {
            state=state.copy(phase=UpdatePhase.FAILED,message="Production updates require installed NovaOS.")
            return
        }
        if(preferences.getBoolean(cancelKey,false)) { check(); return }
        if(state.phase==UpdatePhase.READY && apk?.isFile==true) {onReady();return}
        if(candidateHint()!=null) {check();return}
        val release=state.release ?: run { check(); return }
        if(!NovaUpdateTransfer.notificationsAvailable(context)) {
            state=state.copy(phase=UpdatePhase.FAILED,
                message="Enable NovaOS update notifications in Android settings before starting a background download.")
            return
        }
        val wifi=UpdateDownloadPolicy.wifiOnly(context)
        // No download is admitted until the direct user action resolves the exact
        // verified identity. Android rejects scheduling if the owner is no longer visible.
        state=state.copy(phase=UpdatePhase.CHECKING,message="Preparing background download…",bytesPerSecond=null)
        NovaUpdateTransfer.forgetSnapshot()
        job=viewModelScope.launch {
            try {
                val identity=withContext(Dispatchers.IO) {
                    checkNotNull(releases.verifiedIdentity(release)).also {
                        check(it.versionCode > installed().longVersionCode)
                    }
                }
                if(!NovaUpdateTransfer.schedule(context,release,identity,wifi)) {
                    state=state.copy(phase=UpdatePhase.FAILED,
                        message="Android could not start the background download. Keep NovaOS open and retry.")
                } else {
                    state=checkNotNull(NovaUpdateTransfer.snapshots.value).state
                }
            } catch(failure: CancellationException) { throw failure }
            catch(_: Exception) {
                state=state.copy(phase=UpdatePhase.FAILED,message="Could not verify the update identity. Check for updates again.")
            }
        }
    }

    fun pause() {
        if(state.phase!=UpdatePhase.DOWNLOADING)return
        if(!NovaUpdateTransfer.requestStop(context,false))
            state=state.copy(message="Could not save pause request. Retry safely.")
    }

    override fun onCleared() {
        // Only activity-scoped checks are cancelled; UIDT work is Android-owned.
        job?.cancel()
        super.onCleared()
    }
    fun cancel() {
        if(state.phase==UpdatePhase.INSTALLATION_REQUESTED || state.phase==UpdatePhase.CANCELLING ||
            state.phase==UpdatePhase.CHECKING || archiveBusy)return
        if(NovaUpdateTransfer.isActive(context)) {
            if(!NovaUpdateTransfer.requestStop(context,true))
                state=state.copy(message="Could not save cancellation request. Retry safely.")
            return
        }
        if(!preferences.edit().putBoolean(cancelKey,true).remove(recoveryKey).commit()) {
            state=state.copy(message="Could not save cancellation request. Retry safely.")
            return
        }
        NovaUpdateTransfer.forgetSnapshot()
        NovaUpdateTransfer.cancelNotification(context)
        apk=null
        state=state.copy(phase=UpdatePhase.CANCELLING,message="Discarding download…",bytesPerSecond=null)
        job=viewModelScope.launch {
            try {
                discardSavedTransfer()
                state=state.copy(phase=UpdatePhase.CANCELLED,message="Download cancelled",bytes=0,bytesPerSecond=null)
            } catch(failure: CancellationException) { throw failure }
            catch(_: Exception) {
                state=state.copy(phase=UpdatePhase.FAILED,message="Could not discard the download. Check again.")
            }
        }
    }
    fun permissionResult(granted: Boolean) {
        permissionPending = false
        if(!granted && state.phase==UpdatePhase.READY)
            state=state.copy(message="Allow installs from NovaOS to continue. Your installed version is unchanged.")
    }
    fun requestInstall(launch: (Intent) -> Unit, permission: (Intent) -> Unit) {
        if(state.phase!=UpdatePhase.READY || permissionPending || NovaUpdateTransfer.isActive(context))return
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
            NovaUpdateTransfer.forgetSnapshot()
            NovaUpdateTransfer.cancelNotification(context)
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

