package uk.co.traynor.privategallery

import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import dalvik.system.BaseDexClassLoader
import org.json.JSONObject
import org.junit.runner.Description
import org.junit.runner.notification.RunListener
import org.torproject.jni.TorService
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Registered only for the ARM64 run of the existing JNI refusal/recovery test. */
class TorConnectorArm64Witness : RunListener() {
    override fun testFinished(description: Description) {
        check(description.className == "uk.co.traynor.privategallery.TorConnectorCandidateTest")
        check(description.methodName == "realNativeConnectorRejectsPersistentRefusalAndRecoversAfterListen")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationInfo
        val loader = TorService::class.java.classLoader as BaseDexClassLoader
        val selected = checkNotNull(loader.findLibrary("tor"))
        val entry = "lib/arm64-v8a/libtor.so"
        val bytes = if (selected == "${app.sourceDir}!/$entry") {
            ZipFile(app.sourceDir).use { zip ->
                zip.getInputStream(checkNotNull(zip.getEntry(entry))).use { it.readBytes() }
            }
        } else {
            val directory = File(app.nativeLibraryDir).canonicalFile
            check(File(selected).canonicalFile == File(directory, "libtor.so"))
            File(selected).readBytes()
        }
        // ELF64 little-endian shared object, EM_AARCH64.
        check(bytes.size > 64 && bytes.copyOfRange(0, 6).contentEquals(byteArrayOf(127, 69, 76, 70, 2, 1)))
        check(bytes[16].toInt() == 3 && bytes[17].toInt() == 0)
        check((bytes[18].toInt() and 255) == 183 && bytes[19].toInt() == 0)
        check(Build.VERSION.SDK_INT == 37 && Process.is64Bit())
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val receipt = JSONObject().put("abi", "arm64-v8a").put("elf_machine", 183)
            .put("sdk", Build.VERSION.SDK_INT).put("process_64_bit", Process.is64Bit())
            .put("libtor_sha256", digest).put("classloader", loader.javaClass.name)
            .put("vm", System.getProperty("java.vm.name")).put("vm_version", System.getProperty("java.vm.version"))
        instrumentation.sendStatus(2, Bundle().apply { putString("torArm64Witness", receipt.toString()) })
    }
}
