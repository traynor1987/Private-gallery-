package uk.co.traynor.privategallery

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.file.Files
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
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

                val tid = AtomicInteger()
                val recoveryStart = SystemClock.elapsedRealtime()
                val task = FutureTask {
                    tid.set(Process.myTid())
                    connect(endpoint.toString())
                }
                val worker = Thread(task, "candidate-control-connect")
                worker.start()
                try {
                    // Wait for the kernel sleep inside the real JNI call before enabling listen.
                    // For this bound, never-listening socket, connect returns ECONNREFUSED.
                    // The only sleep in the reviewed native loop is its post-refusal poll.
                    var observed = false
                    while (!task.isDone && SystemClock.elapsedRealtime() - recoveryStart < 2500) {
                        val id = tid.get()
                        if (id != 0 && worker.stackTrace.any {
                            it.className == TorService::class.java.name && it.methodName == method.name && it.isNativeMethod
                        }) {
                            val stat = File("/proc/self/task/$id/stat").readText()
                            if (stat.substringAfterLast(") ").first() == 'S') {
                                observed = true
                                break
                            }
                        }
                        Thread.yield()
                    }
                    assertTrue("Native connector must sleep after an actual local refusal", observed)
                    Os.listen(server.fileDescriptor, 1)
                    assertEquals(bound.st_ino, Os.lstat(endpoint.toString()).st_ino)
                    val fd = task.get(1, TimeUnit.SECONDS)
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
                    android.util.Log.i("TorConnectorCandidate", "Persistent refusal ${refusalSamples.joinToString()}ms; JNI retry sleep observed; same inode accepted")
                } finally {
                    worker.join(1000)
                    assertFalse("Native connector did not exit", worker.isAlive)
                }
            }
        } finally {
            Files.deleteIfExists(endpoint)
            Files.delete(directory)
        }
    }
}
