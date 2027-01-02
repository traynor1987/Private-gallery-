package uk.co.traynor.privategallery.core.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.PersistableBundle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.traynor.privategallery.home2.NOVA_CERTIFICATE
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE
import uk.co.traynor.privategallery.home2.NovaStoreRelease
import uk.co.traynor.privategallery.home2.discardNovaReadyCandidate
import uk.co.traynor.privategallery.home2.discardNovaUpdatePartial
import uk.co.traynor.privategallery.home2.downloadVerifiedNovaApk
import uk.co.traynor.privategallery.home2.restoreVerifiedNovaApk
import uk.co.traynor.privategallery.home2.signers
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicReference
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A dedicated UIDT job owns the APK writer, not the activity or its ViewModel.
 * Main-thread admission and terminal publication are serialized. The existing
 * private resumable-slot lock is a second guard against duplicate writers.
 */
internal object NovaUpdateTransfer {
    const val JOB_ID = 0x4e555044
    const val NOTIFICATION_ID = 0x4e55504e
    const val CHANNEL = "nova-software-update"
    const val TICKET = "update-uidt-ticket"
    private const val FINGERPRINT = "update-uidt-fingerprint"
    private const val SIZE = "update-uidt-size"
    private const val WIFI = "update-uidt-wifi"
    const val RECOVERY = "update-transfer-interrupted"
    const val CANCEL = "update-transfer-discard-pending"
    const val CANDIDATE = "update-final-candidate"
    private fun prefs(context: Context) = context.getSharedPreferences("private-gallery-settings", 0)
    private fun scheduler(context: Context) = context.getSystemService(JobScheduler::class.java)
    private val mutable = MutableStateFlow<Snapshot?>(null)
    val snapshots = mutable.asStateFlow()
    data class Snapshot(val state: NovaUpdateState, val file: File? = null)
    private class Session(val ticket: String, val service: NovaUpdateTransferJob? = null) {
        val stop = AtomicBoolean()
        val discard = AtomicBoolean()
        var systemStopped = false
        val connection = AtomicReference<HttpURLConnection?>(null)
    }
    private var session: Session? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private fun signalStop(work: Session) {
        work.stop.set(true)
        // Disconnect off the main thread. The copy loop also checks authority after
        // a blocking read and before writing, even if a platform socket takes time to close.
        work.connection.get()?.let { open ->
            scope.launch(Dispatchers.IO) { try { open.disconnect() } catch (_: Exception) {} }
        }
    }
    fun fingerprint(identity: NovaStoreRelease, size: Long): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
            listOf(identity.packageName, identity.versionName, identity.versionCode.toString(), identity.certificate,
                identity.sha256, identity.url, size.toString()).joinToString("\u0000").toByteArray(Charsets.UTF_8)))

    private fun channel(context: Context): NotificationManager {
        val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "NovaOS software updates", NotificationManager.IMPORTANCE_LOW))
        return manager
    }
    fun notificationsAvailable(context: Context): Boolean = try {
        val manager = channel(context)
        manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    } catch (_: Exception) { false }

    private fun publish(state: NovaUpdateState, file: File? = null) { mutable.value = Snapshot(state,file) }
    private fun clearTicket(context: Context) = prefs(context).edit().remove(TICKET).remove(FINGERPRINT)
        .remove(SIZE).remove(WIFI).commit()

    /** Reconnect UI to actual scheduled work. A stale admission bit alone is not activity. */
    fun attach(context: Context): Snapshot? {
        if (session != null) return mutable.value
        val ticket = prefs(context).getString(TICKET,null)
        if (ticket != null) {
            val job = scheduler(context)?.getPendingJob(JOB_ID)
            if (UpdateJobAdmission.currentJob(ticket,job?.extras?.getString(TICKET),prefs(context).getBoolean(CANCEL,false))) {
                if (mutable.value?.state?.busy != true)
                    publish(NovaUpdateState(UpdatePhase.DOWNLOADING,"Waiting for Android to resume the background download"))
            } else {
                clearTicket(context)
                mutable.value = null
            }
        }
        return mutable.value
    }

    /** Only called after a direct, visible owner action and trusted identity resolution. */
    fun schedule(context: Context, release: ReleaseMetadata, identity: NovaStoreRelease, wifi: Boolean): Boolean {
        val preferences = prefs(context)
        if (!UpdateJobAdmission.canSchedule(context.packageName==NOVA_PACKAGE,session!=null,
                preferences.getString(TICKET,null)!=null,scheduler(context)?.getPendingJob(JOB_ID)!=null,
                preferences.getBoolean(CANCEL,false),notificationsAvailable(context))) return false
        val size = release.apkSizeBytes?.takeIf { it in 1..256L*1024*1024 } ?: return false
        val ticket = UUID.randomUUID().toString()
        if (!preferences.edit().putString(TICKET,ticket).putString(FINGERPRINT,fingerprint(identity,size))
                .putLong(SIZE,size).putBoolean(WIFI,wifi).putBoolean(RECOVERY,true).commit()) return false
        val scheduled = try {
            val info = jobInfo(context,ticket,size,wifi)
            scheduler(context)?.schedule(info)==JobScheduler.RESULT_SUCCESS
        } catch (_: RuntimeException) { false }
        if (!scheduled) { clearTicket(context); return false }
        cancelNotification(context)
        publish(NovaUpdateState(UpdatePhase.DOWNLOADING,
            if (wifi) "Waiting for verified Wi-Fi…" else "Connecting in background…", release,total=size))
        return true
    }

    internal fun jobInfo(context: Context, ticket: String, size: Long, wifi: Boolean): JobInfo {
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .apply { if (wifi) {
                addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            } }.build()
        return JobInfo.Builder(JOB_ID, ComponentName(context,NovaUpdateTransferJob::class.java))
            .setUserInitiated(true).setRequiredNetwork(request).setEstimatedNetworkBytes(size,0)
            .setExtras(PersistableBundle().apply { putString(TICKET,ticket) }).build()
    }

    private fun networkAllowed(context: Context, network: Network?, wifi: Boolean): Boolean {
        val caps = network?.let { context.getSystemService(ConnectivityManager::class.java)?.getNetworkCapabilities(it) } ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (!wifi || (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)))
    }
    private fun candidate(context: Context) = prefs(context).getString(CANDIDATE,null)
        ?.takeIf { UpdateReadyCandidate.isCandidateName(it) }
    private fun clearSaved(context: Context) {
        discardNovaUpdatePartial(context)
        candidate(context)?.let { discardNovaReadyCandidate(context,it) }
        check(prefs(context).edit().remove(CANCEL).remove(CANDIDATE).remove(RECOVERY).commit())
    }
    fun cancelNotification(context: Context) {
        try { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) } catch (_: Exception) {}
    }

    /** UI pause/cancel persists the stop intention before any writer is signalled. */
    fun requestStop(context: Context, discard: Boolean): Boolean {
        val preferences = prefs(context)
        val current = session
        if (current == null && preferences.getString(TICKET,null)==null) return false
        val edit = preferences.edit().remove(TICKET).remove(FINGERPRINT).remove(SIZE).remove(WIFI)
        if (discard) edit.putBoolean(CANCEL,true).remove(RECOVERY)
        if (!edit.commit()) return false
        val previous = mutable.value?.state ?: NovaUpdateState()
        publish(previous.copy(phase=if(discard) UpdatePhase.CANCELLING else UpdatePhase.PAUSING,
            message=if(discard) "Discarding download…" else "Pausing download…",bytesPerSecond=null))
        if (current != null) {
            current.discard.set(discard)
            signalStop(current)
        } else {
            scheduler(context)?.cancel(JOB_ID)
            // Keep a main-thread admission guard while queued work is discarded.
            val stopping = Session("stopping")
            session = stopping
            scope.launch {
                val final = try {
                    if (discard) withContext(Dispatchers.IO) { clearSaved(context) }
                    previous.copy(phase=if(discard) UpdatePhase.CANCELLED else UpdatePhase.PAUSED,
                        message=if(discard) "Download cancelled" else "Download paused. Resume after checking for updates.",
                        bytes=0,bytesPerSecond=null)
                } catch (_: Exception) {
                    previous.copy(phase=UpdatePhase.FAILED,message="Could not discard download. Check again.",bytes=0,bytesPerSecond=null)
                }
                cancelNotification(context)
                session=null
                publish(final)
            }
        }
        return true
    }

    fun isActive(context: Context): Boolean = session!=null || prefs(context).getString(TICKET,null)!=null
    fun forgetSnapshot() { if(session==null) mutable.value=null }

    fun start(service: NovaUpdateTransferJob, params: JobParameters): Boolean {
        val context = service.applicationContext
        val preferences = prefs(context)
        val ticket = params.extras.getString(TICKET) ?: return false
        if (params.jobId!=JOB_ID || !UpdateJobAdmission.canStart(context.packageName==NOVA_PACKAGE,
                params.isUserInitiatedJob,session!=null,preferences.getString(TICKET,null),ticket,
                preferences.getBoolean(CANCEL,false))) return false
        val expectedFingerprint = preferences.getString(FINGERPRINT,null) ?: return false
        val size = preferences.getLong(SIZE,-1)
        val wifi = preferences.getBoolean(WIFI,false)
        val network = params.network
        val work = Session(ticket,service)
        session = work
        val old = mutable.value?.state ?: NovaUpdateState()
        publish(old.copy(phase=UpdatePhase.DOWNLOADING,message="Connecting in background…",total=size))
        try {
            service.show(params, mutable.value!!.state, false)
        } catch (_: Exception) {
            clearTicket(context)
            session=null
            publish(old.copy(phase=UpdatePhase.FAILED,message="Android could not show the update notification. Retry safely."))
            return false
        }
        var retained = 0L
        var resolved: ReleaseMetadata? = old.release
        fun stopped() = work.stop.get() || !networkAllowed(context,network,wifi)
        fun report(next: NovaUpdateState) {
            scope.launch {
                if(session===work && !work.stop.get()) {
                    publish(next)
                    try { service.show(params,next,false) } catch (_: Exception) { signalStop(work) }
                }
            }
        }
        scope.launch {
            val result = try {
                val file = withContext(Dispatchers.IO) {
                    check(notificationsAvailable(context))
                    check(!stopped())
                    val installed = context.packageManager.getPackageInfo(context.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
                    check(installed.signers()==listOf(NOVA_CERTIFICATE))
                    val releases = GithubReleaseUpdateService()
                    val release = (releases.check(installed.versionName ?: "0",installed.longVersionCode) as? UpdateCheck.Available)?.release
                        ?: error("Current update unavailable")
                    val identity = checkNotNull(releases.verifiedIdentity(release))
                    check(identity.versionCode>installed.longVersionCode && release.apkSizeBytes==size &&
                        fingerprint(identity,size)==expectedFingerprint) { "Release changed; check again" }
                    resolved=release
                    check(!stopped())
                    val existing = candidate(context)
                    val restored = existing?.let {
                        try { restoreVerifiedNovaApk(context,identity,it,size,::stopped) }
                        catch (_: Exception) {
                            if(stopped()) throw java.io.InterruptedIOException("Verification stopped")
                            discardNovaReadyCandidate(context,it)
                            check(preferences.edit().remove(CANDIDATE).commit())
                            null
                        }
                    }
                    restored ?: run {
                        val meter = UpdateTransferMeter()
                        downloadVerifiedNovaApk(context,identity,expectedSize=size,downloadNetwork=checkNotNull(network),
                            resumePartial=true,discardPartial=work.discard::get,cancelled=::stopped,
                            onConnectionChanged={ open ->
                                work.connection.set(open)
                                if(open!=null && stopped()) {
                                    open.disconnect()
                                    throw java.io.InterruptedIOException("Download stopped")
                                }
                            },
                            onRetainedPrefix={ retained=it },
                            onWillPromote={ candidate ->
                                check(!stopped())
                                check(preferences.edit().putString(CANDIDATE,candidate.name).commit())
                            },
                            onTransferStart={ prefix ->
                                meter.reset(prefix)
                                report(NovaUpdateState(UpdatePhase.DOWNLOADING,"Downloading in background…",release,prefix,size))
                            },
                            onProgress={ bytes,total ->
                                meter.sample(bytes,total)?.let { sample ->
                                    report(NovaUpdateState(UpdatePhase.DOWNLOADING,"Downloading in background…",release,bytes,total,sample.bytesPerSecond))
                                }
                            },
                            onVerifying={ report(NovaUpdateState(UpdatePhase.VERIFYING,"Verifying package, signature and integrity…",release,size,size)) })
                    }
                }
                check(candidate(context)==file.name)
                if(work.stop.get()) null else Snapshot(NovaUpdateState(UpdatePhase.READY,
                    "Ready to install",resolved,file.length(),file.length()),file)
            } catch (_: Exception) { null }
            // No new writer is admitted until all I/O and cancellation cleanup have unwound.
            val discardRequested=work.discard.get() || preferences.getBoolean(CANCEL,false)
            val terminal = if (discardRequested) {
                try {
                    withContext(Dispatchers.IO) { clearSaved(context) }
                    Snapshot(NovaUpdateState(UpdatePhase.CANCELLED,"Download cancelled",resolved))
                } catch (_: Exception) {
                    Snapshot(NovaUpdateState(UpdatePhase.FAILED,"Could not discard download. Check again.",resolved))
                }
            } else if(result!=null && !work.stop.get()) {
                preferences.edit().remove(RECOVERY).commit()
                result
            } else {
                Snapshot(NovaUpdateState(if(work.stop.get()) UpdatePhase.PAUSED else UpdatePhase.FAILED,
                    if(work.stop.get()) "Download paused or interrupted. Check again to revalidate saved bytes."
                    else "Download interrupted or release changed. Check again and retry safely.",
                    resolved,retained,size))
            }
            clearTicket(context)
            if (!work.systemStopped) {
                try { service.show(params,terminal.state,terminal.state.phase==UpdatePhase.READY) } catch (_: Exception) {}
                service.jobFinished(params,false)
            }
            session=null
            publish(terminal.state,terminal.file)
        }
        return true
    }

    /** OS stop (including task manager/network loss) does not authorize an autonomous retry. */
    fun stopped(service: NovaUpdateTransferJob, params: JobParameters): Boolean {
        val work=session ?: return false
        if(params.extras.getString(TICKET)!=work.ticket) return false
        work.systemStopped=true
        signalStop(work)
        clearTicket(service.applicationContext)
        val previous=mutable.value?.state ?: NovaUpdateState()
        if(previous.phase!=UpdatePhase.CANCELLING)
            publish(previous.copy(phase=UpdatePhase.PAUSING,message="Android interrupted the transfer…",bytesPerSecond=null))
        return false
    }

    /** Defensive unbind/destruction path; a dead service cannot own further I/O. */
    fun destroyed(service: NovaUpdateTransferJob) {
        val work=session ?: return
        if(work.service!==service || work.systemStopped) return
        work.systemStopped=true
        signalStop(work)
        clearTicket(service.applicationContext)
        val previous=mutable.value?.state ?: NovaUpdateState()
        if(previous.phase!=UpdatePhase.CANCELLING)
            publish(previous.copy(phase=UpdatePhase.PAUSING,message="Android ended background execution…",bytesPerSecond=null))
    }

    fun notification(context: Context, state: NovaUpdateState, terminal: Boolean): Notification {
        val builder = Notification.Builder(context,CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("NovaOS software update").setContentText(
                if(terminal) "Download verified. Open NovaOS to continue."
                else when(state.phase) {
                    UpdatePhase.VERIFYING -> "Verifying software update"
                    UpdatePhase.PAUSING -> "Pausing update"
                    UpdatePhase.CANCELLING -> "Cancelling update"
                    else -> "Downloading software update"
                })
            .setOnlyAlertOnce(true).setOngoing(!terminal).setVisibility(Notification.VISIBILITY_PRIVATE)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
            builder.setContentIntent(PendingIntent.getActivity(context,NOTIFICATION_ID,intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        if(!terminal) {
            val progress = state.progress
            builder.setProgress(100,if(progress==null) 0 else (progress*100).toInt(),progress==null || state.phase==UpdatePhase.VERIFYING)
        }
        return builder.build()
    }
}

class NovaUpdateTransferJob : JobService() {
    override fun onStartJob(params: JobParameters) = NovaUpdateTransfer.start(this,params)
    override fun onStopJob(params: JobParameters) = NovaUpdateTransfer.stopped(this,params)
    override fun onDestroy() {
        NovaUpdateTransfer.destroyed(this)
        super.onDestroy()
    }
    internal fun show(params: JobParameters, state: NovaUpdateState, terminal: Boolean) {
        setNotification(params,NovaUpdateTransfer.NOTIFICATION_ID,
            NovaUpdateTransfer.notification(this,state,terminal),
            if(terminal) JOB_END_NOTIFICATION_POLICY_DETACH else JOB_END_NOTIFICATION_POLICY_REMOVE)
    }
}
