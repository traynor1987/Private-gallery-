package uk.co.traynor.privategallery

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileDescriptor
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.torproject.jni.TorService

/** The real packaged JNI entry point on private disposable sockets. No protocol data is served. */
class TorConnectorCandidateTest {
    private val method = TorService::class.java.getDeclaredMethod("prepareFileDescriptor", String::class.java)
        .apply { isAccessible = true }

    private fun connect(path: String): FileDescriptor {
        try {
            return method.invoke(null, path) as FileDescriptor
        } catch (wrapped: InvocationTargetException) {
            throw wrapped.targetException
        }
    }

    @Test(timeout = 5000) fun realNativeConnectorRejectsPersistentRefusalAndRecoversAfterListen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "tc")
        val endpoint = directory.resolve("s")
        try {
            LocalSocket().use { server ->
                val address = LocalSocketAddress(endpoint.toString(), LocalSocketAddress.Namespace.FILESYSTEM)
                server.bind(address)
                val bound = Os.lstat(endpoint.toString())
                assertTrue(OsConstants.S_ISSOCK(bound.st_mode))
                assertEquals(Process.myUid(), bound.st_uid)
                val refusalSamples = mutableListOf<Long>()
                for (attempt in 1..3) {
                    val start = SystemClock.elapsedRealtime()
                    val failure = assertThrows(IOException::class.java) { connect(endpoint.toString()) }
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val reason = failure.message.orEmpty()
                    // The reviewed connector returns ETIMEDOUT when translated ARM64 attempts
                    // consume the 150 ms budget before the final ECONNREFUSED return.
                    assertTrue(failure.toString(),
                        reason.endsWith(Os.strerror(OsConstants.ECONNREFUSED)) ||
                            reason.endsWith(Os.strerror(OsConstants.ETIMEDOUT)))
                    refusalSamples += elapsed
                    // ARM translation can deschedule this Java thread after the native
                    // deadline's final check. Keep the same bound, but resample that
                    // observation before treating a post-JNI scheduling pause as a hang.
                    if (elapsed <= 1500) break
                }
                val elapsed = refusalSamples.minOrNull()!!
                assertTrue("Persistent refusal samples ${refusalSamples.joinToString()}ms", elapsed in 95..1500)

                val connectorStarted = CountDownLatch(1)
                val recoveryStart = SystemClock.elapsedRealtime()
                val listenTask = FutureTask {
                    assertTrue("Connector did not start", connectorStarted.await(1, TimeUnit.SECONDS))
                    // The same inode has already produced a bounded persistent refusal above.
                    // Schedule listen inside the protected 150 ms retry budget instead of racing
                    // Java stack and /proc polling against the translated native 10 ms sleeps.
                    SystemClock.sleep(30)
                    Os.listen(server.fileDescriptor, 1)
                }
                val task = FutureTask {
                    connectorStarted.countDown()
                    connect(endpoint.toString())
                }
                val listener = Thread(listenTask, "candidate-control-listen").apply {
                    priority = Thread.MAX_PRIORITY
                }
                val worker = Thread(task, "candidate-control-connect")
                listener.start()
                worker.start()
                try {
                    val fd = task.get(1, TimeUnit.SECONDS)
                    listenTask.get(1, TimeUnit.SECONDS)
                    val recoveryElapsed = SystemClock.elapsedRealtime() - recoveryStart
                    assertTrue("Retry recovery took ${recoveryElapsed}ms", recoveryElapsed in 20..1000)
                    assertEquals(bound.st_ino, Os.lstat(endpoint.toString()).st_ino)
                    try {
                        // A byte sent to this FD must reach this exact filesystem listener.
                        assertEquals(0, Os.fcntlInt(fd, OsConstants.F_GETFL, 0) and OsConstants.O_NONBLOCK)
                        val peer = Os.accept(server.fileDescriptor, null)
                        try {
                            assertEquals(1, Os.write(fd, byteArrayOf(0x37), 0, 1))
                            val bytes = ByteArray(1)
                            assertEquals(1, Os.read(peer, bytes, 0, 1))
                            assertEquals(0x37, bytes.single().toInt())
                        } finally {
                            Os.close(peer)
                        }
                    } finally {
                        Os.close(fd)
                    }
                    android.util.Log.i("TorConnectorCandidate", "Persistent refusal ${refusalSamples.joinToString()}ms; scheduled same-inode listen accepted in ${recoveryElapsed}ms")
                } finally {
                    listener.join(1000)
                    worker.join(1000)
                    assertFalse("Listener scheduler did not exit", listener.isAlive)
                    assertFalse("Native connector did not exit", worker.isAlive)
                }
            }
        } finally {
            Files.deleteIfExists(endpoint)
            Files.delete(directory)
        }
    }
}
