package uk.co.traynor.privategallery.core.browser.hidden

import android.app.ActivityManager
import android.content.ComponentName
import android.net.ConnectivityManager
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.torproject.jni.TorService
import uk.co.traynor.privategallery.BuildConfig
import java.io.File
import java.io.FileDescriptor
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/** Supplemental ARM64 assertions for the frozen release candidate on a disposable API 37 emulator. */
class Arm64TorSecurityTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private external fun nativeDeadlines(path: String): Int

    private fun guard() {
        assertTrue(BuildConfig.DEBUG && Process.is64Bit())
        assertEquals(37, Build.VERSION.SDK_INT)
        assertEquals("uk.co.traynor.privategallery.hiddenprototype", context.packageName)
    }

    @Test fun absoluteDeadlineClosesLateDescriptors() {
        guard()
        val app = instrumentation.context.applicationInfo
        val library = "libnova99deadline.so"
        val extracted = File(app.nativeLibraryDir, library)
        System.load(if (extracted.isFile) extracted.path else app.sourceDir + "!/lib/arm64-v8a/" + library)
        val endpoint = File(context.cacheDir, "arm64-deadline.sock")
        assertFalse(endpoint.exists())
        assertEquals(0, nativeDeadlines(endpoint.path))
        assertFalse(endpoint.exists())
        instrumentation.sendStatus(2, Bundle().apply { putString("arm64Deadline", "wait-closed,late-connect-closed,on-time-blocking-cloexec") })
    }

    private fun awaitCondition(message: String, seconds: Int, ready: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + seconds * 1000L
        while (!ready()) {
            assertTrue(message, SystemClock.elapsedRealtime() < deadline)
            SystemClock.sleep(75)
        }
    }

    private fun checkControl(torPid: Int) {
        val path = File(context.getDir("TorService", 0), "data/ControlSocket")
        val stat = Os.lstat(path.path)
        assertTrue(OsConstants.S_ISSOCK(stat.st_mode))
        assertEquals(Process.myUid(), stat.st_uid)
        LocalSocket().use { socket ->
            socket.connect(LocalSocketAddress(path.path, LocalSocketAddress.Namespace.FILESYSTEM))
            socket.soTimeout = 5000
            assertEquals(torPid, socket.peerCredentials.pid)
            assertEquals(Process.myUid(), socket.peerCredentials.uid)
            socket.outputStream.write("GETINFO version\r\n".toByteArray(Charsets.US_ASCII))
            socket.outputStream.flush()
            assertEquals("514", socket.inputStream.bufferedReader(Charsets.US_ASCII).readLine()?.take(3))
        }
        val connect = TorService::class.java.getDeclaredMethod("prepareFileDescriptor", String::class.java)
        connect.isAccessible = true
        val fd = connect.invoke(null, path.path) as FileDescriptor
        try {
            assertEquals(0, Os.fcntlInt(fd, OsConstants.F_GETFL, 0) and OsConstants.O_NONBLOCK)
            assertTrue(Os.fcntlInt(fd, OsConstants.F_GETFD, 0) and OsConstants.FD_CLOEXEC != 0)
            ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(fd)).bufferedReader(Charsets.US_ASCII).use { input ->
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(fd)).use { output ->
                    fun command(value: String) {
                        output.write((value + "\r\n").toByteArray(Charsets.US_ASCII))
                        output.flush()
                    }
                    command("AUTHENTICATE")
                    assertEquals("250 OK", input.readLine())
                    command("GETINFO status/circuit-established")
                    assertEquals("250-status/circuit-established=1", input.readLine())
                    assertEquals("250 OK", input.readLine())
                }
            }
        } finally { Os.close(fd) }
    }

    @Test(timeout = 240_000) fun authenticatedPrivateControlAndOwnedSink() {
        guard()
        assertNull(VpnService.prepare(context))
        val service = context.packageManager.getServiceInfo(ComponentName(context, HiddenTorService::class.java), 0)
        assertFalse(service.exported)
        assertEquals(context.packageName + ":hidden_tor", service.processName)
        val allowed = AtomicBoolean(true)
        val isolation = HiddenTorIsolationConnection(context, allowed::get) { allowed.set(false) }
        var tor: HiddenTorConnection? = null
        val proof = JSONObject()
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { isolation.start() }
                val (network, config) = isolation.awaitFixtureRoute(allowed::get)
                val capabilities = checkNotNull(context.getSystemService(ConnectivityManager::class.java).getNetworkCapabilities(network))
                assertTrue(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
                assertEquals(Process.myUid(), capabilities.ownerUid)
                val connection = HiddenTorConnection(context, config)
                tor = connection
                scenario.onActivity { connection.start() }
                awaitCondition("Isolated Tor must establish a real circuit with exclusively Unix SOCKS listeners", 150) { connection.unixReady() }
                assertEquals(0, connection.port())
                val torProcess = context.getSystemService(ActivityManager::class.java).runningAppProcesses.single {
                    it.processName == service.processName && it.uid == Process.myUid()
                }
                assertNotEquals(Process.myPid(), torProcess.pid)
                checkControl(torProcess.pid)

                val before = isolation.dropCounters()
                val probe = byteArrayOf(1)
                for (address in listOf("203.0.113.10", "2001:db8::10")) {
                    DatagramSocket().use { socket ->
                        network.bindSocket(socket)
                        socket.soTimeout = 350
                        socket.send(DatagramPacket(probe, probe.size, InetAddress.getByName(address), 3478))
                        assertThrows(SocketTimeoutException::class.java) { socket.receive(DatagramPacket(ByteArray(64), 64)) }
                    }
                }
                awaitCondition("Owned TUN must discard both address families and both UDP probes", 5) {
                    val after = isolation.dropCounters()
                    after.first > before.first && after.second > before.second && after.third >= before.third + 2
                }
                val after = isolation.dropCounters()
                assertTrue(allowed.get() && connection.unixReady() && isolation.network() == network)
                proof.put("app_pid", Process.myPid()).put("tor_peer_pid", torProcess.pid)
                    .put("unauthenticated_code", 514).put("authenticated_code", 250)
                    .put("circuit_established", true).put("unix_socks_only", true)
                    .put("ipv4_drops", after.first - before.first).put("ipv6_drops", after.second - before.second)
                    .put("udp_drops", after.third - before.third)
            }
        } finally {
            allowed.set(false)
            instrumentation.runOnMainSync { tor?.close(); isolation.close() }
            awaitCondition("Retired Tor process and sink", 25) {
                HiddenTorIsolationService.released() && !HiddenTorIsolationService.hasTorProcess(context)
            }
        }
        proof.put("retired", true)
        instrumentation.sendStatus(2, Bundle().apply { putString("arm64Control", proof.toString()) })
    }
}
