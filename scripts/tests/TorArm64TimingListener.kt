package uk.co.traynor.privategallery

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Bundle
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileDescriptor
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.runner.Description
import org.junit.runner.notification.RunListener
import org.torproject.jni.TorService

/** Disposable timing measurements for the cold and subsequent calls on the same ARM64 VM. */
class TorArm64TimingListener : RunListener() {
    override fun testStarted(description: Description) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "ta")
        val path = directory.resolve("s")
        val outcomes = JSONArray()
        val method = TorService::class.java.getDeclaredMethod("prepareFileDescriptor", String::class.java)
            .apply { isAccessible = true }
        Class.forName(TorService::class.java.name, true, TorService::class.java.classLoader)
        try {
            LocalSocket().use { server ->
                server.bind(LocalSocketAddress(path.toString(), LocalSocketAddress.Namespace.FILESYSTEM))
                val inode = Os.lstat(path.toString())
                check(OsConstants.S_ISSOCK(inode.st_mode) && inode.st_uid == android.os.Process.myUid())
                repeat(4) {
                    val start = SystemClock.elapsedRealtimeNanos()
                    try {
                        val fd = method.invoke(null, path.toString()) as FileDescriptor
                        Os.close(fd)
                        error("Native connector accepted a bound socket without a listener")
                    } catch (wrapped: InvocationTargetException) {
                        val elapsed = SystemClock.elapsedRealtimeNanos() - start
                        val cause = wrapped.targetException
                        check(cause is IOException)
                        val errno = when (cause.message?.substringAfterLast(" open: ")) {
                            Os.strerror(OsConstants.ECONNREFUSED) -> "ECONNREFUSED"
                            Os.strerror(OsConstants.ETIMEDOUT) -> "ETIMEDOUT"
                            else -> "OTHER"
                        }
                        outcomes.put(JSONObject().put("errno", errno).put("elapsed_ns", elapsed))
                    }
                }
                check(Os.lstat(path.toString()).st_ino == inode.st_ino)
            }
        } finally {
            instrumentation.sendStatus(2, Bundle().apply { putString("torArm64Timing", outcomes.toString()) })
            Files.deleteIfExists(path)
            Files.delete(directory)
        }
    }
}
