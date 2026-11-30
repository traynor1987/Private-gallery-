package uk.co.traynor.privategallery.core.browser.hidden

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import org.torproject.jni.TorService

/** Bound-only Tor in a killable private process. No Activity, credentials or browser data here. */
class HiddenTorService : TorService() {
    companion object {
        const val DESCRIPTOR = "uk.co.traynor.privategallery.HiddenTor"
        const val STATUS = IBinder.FIRST_CALL_TRANSACTION
        const val STOP = STATUS + 1
        const val RENEW = STATUS + 2
        const val BOOTSTRAP = STATUS + 3
        const val UNIX_READY = STATUS + 4
        const val CONTROL_REFUSED = STATUS + 5
    }
    @Volatile private var startupControlRefused = false
    private var initialized=false
    private var isolated=false
    private var isolatedSocketPath:String?=null
    private var owner:IBinder?=null
    private val ownerDeath=IBinder.DeathRecipient {Process.killProcess(Process.myPid())}
    // Native initialization must wait until onBind supplies the authenticated route configuration.
    override fun onCreate() {}
    private fun initialize(intent:Intent) {
        check(!initialized);initialized=true
        val extras=intent.extras
        isolated=extras?.getBoolean("isolated",false)==true
        var config="SocksPort 127.0.0.1:auto\nHTTPTunnelPort 0\nSafeSocks 1\nSafeLogging 1\nClientOnly 1\nAvoidDiskWrites 1\nLog err stdout\n"
        if(isolated) {
            val parent=checkNotNull(extras?.getBinder("route-owner"));check(parent.isBinderAlive);parent.linkToDeath(ownerDeath,0);owner=parent
            val path=checkNotNull(extras.getString("unix-path"));require(path.toByteArray().size<104 && !path.contains('\n') && !path.contains(' '))
            val dir=java.io.File(path).parentFile!!;require(dir.canonicalFile==dir.absoluteFile && dir.isDirectory && dir.absolutePath.startsWith(java.io.File(applicationInfo.dataDir,"ts").canonicalPath+"/"))
            val port=extras.getInt("relay-port");require(port in 1..65535)
            val user=checkNotNull(extras.getString("relay-user"));val password=checkNotNull(extras.getString("relay-password"))
            require(user.matches(Regex("[a-zA-Z0-9-]{1,64}")) && password.matches(Regex("[a-zA-Z0-9-]{16,128}")))
            isolatedSocketPath=path
            config="SocksPort unix:$path\nHTTPTunnelPort 0\nSafeSocks 1\nSafeLogging 1\nClientOnly 1\nAvoidDiskWrites 1\nLog err stdout\nSocks5Proxy 127.0.0.1:$port\nSocks5ProxyUsername $user\nSocks5ProxyPassword $password\n"
        }
        val torrc=getTorrc(this)
        // The preceding dedicated process can be killed before libtor unlinks its
        // control socket. Remove only that transient socket before Tor starts watching it.
        val directory=java.io.File(torrc.parentFile!!.canonicalFile,"data")
        check(directory.canonicalFile==directory)
        val control=java.io.File(directory,"ControlSocket")
        try {
            check(android.system.OsConstants.S_ISSOCK(android.system.Os.lstat(control.path).st_mode))
            check(control.delete()) {"Stale Tor control socket could not be removed"}
        } catch(error:android.system.ErrnoException) {
            if(error.errno!=android.system.OsConstants.ENOENT)throw error
        }
        if (isolated) {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: android.content.Context, event: Intent) {
                    if (event.`package` == packageName &&
                        event.getStringExtra(TorService.EXTRA_SERVICE_PACKAGE_NAME) == packageName &&
                        event.getStringExtra(Intent.EXTRA_TEXT) == control.path + " open: Connection refused" &&
                        torControlConnection == null) startupControlRefused = true
                }
            }
            registerReceiver(receiver, android.content.IntentFilter(TorService.ACTION_ERROR),
                android.content.Context.RECEIVER_NOT_EXPORTED)
        }
        torrc.writeText(config)
        super.onCreate()
    }
    /** tor-android0.4.9.14 parses this virtual GETINFO as a TCP port during startup.
     * Its private parser cannot represent Unix listeners. Hide only that metadata from its
     * numeric bookkeeping; actual Tor configuration and raw readiness remain unchanged. */
    override fun getInfo(key:String):String? = if(isolated && key=="net/listeners/socks")"" else super.getInfo(key)
    private fun rawSocksListeners():String=super.getInfo("net/listeners/socks").orEmpty()
    private val ownerBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) { reply?.writeString(DESCRIPTOR); return true }
            if (Binder.getCallingUid() != Process.myUid()) throw SecurityException("Private service")
            data.enforceInterface(DESCRIPTOR)
            when (code) {
                STATUS -> {
                    val ready = getInfo("status/circuit-established") == "1"
                    reply?.writeNoException(); reply?.writeInt(if (ready && !isolated) socksPort else 0)
                }
                UNIX_READY -> {reply?.writeNoException();reply?.writeInt(if(isolated && getInfo("status/circuit-established")=="1" && rawSocksListeners().let {listeners ->listeners.contains(checkNotNull(isolatedSocketPath)) && listeners.trim().split(' ').all {it.trim('"').startsWith("unix:")}})1 else 0)}
                CONTROL_REFUSED -> {
                    reply?.writeNoException()
                    reply?.writeInt(if (isolated && startupControlRefused && torControlConnection == null) 1 else 0)
                }
                BOOTSTRAP -> {
                    val progress = Regex("PROGRESS=([0-9]{1,3})").find(getInfo("status/bootstrap-phase").orEmpty())
                        ?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0,100) ?: 0
                    reply?.writeNoException(); reply?.writeInt(progress)
                }
                RENEW -> {
                    torControlConnection?.signal("NEWNYM")
                    reply?.writeNoException()
                }
                STOP -> { Process.killProcess(Process.myPid()) }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }
    override fun onBind(intent: Intent): IBinder {if(!initialized)initialize(intent);return ownerBinder}
    override fun onUnbind(intent: Intent): Boolean { Process.killProcess(Process.myPid()); return false }
    override fun onDestroy() { Process.killProcess(Process.myPid()) }
}
