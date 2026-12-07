package uk.co.traynor.privategallery.upgrade

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest

/** Reports the installed debug APK pair after each populated upgrade test passes. */
internal object Build100InstalledApkWitness {
    private const val APP_PACKAGE = "uk.co.traynor.privategallery.hiddenprototype"
    private const val TEST_PACKAGE = "$APP_PACKAGE.test"

    fun recordIfRequested(phase: String) {
        if (InstrumentationRegistry.getArguments().getString("build100InstalledApkWitness") != "true") return

        val (role, code, name) = when (phase) {
            "hidden-seed", "launcher-seed" -> Triple("baseline", 99L, "2.0.0")
            "hidden-verify", "hidden-restart", "launcher-restart" -> Triple("candidate", 100L, "2.1.0")
            else -> error("Unexpected populated upgrade phase: $phase")
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val installed = target.packageManager.getPackageInfo(APP_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
        check(installed.packageName == APP_PACKAGE && installed.longVersionCode == code && installed.versionName == name) {
            "Unexpected installed app version for $phase"
        }
        val appDigest = digestBaseApk(target, APP_PACKAGE)
        val testDigest = digestBaseApk(instrumentation.context, TEST_PACKAGE)
        instrumentation.sendStatus(2, Bundle().apply {
            putString("upgradePhase", "$phase:$role:${installed.longVersionCode}:$appDigest:$testDigest")
        })
    }

    private fun digestBaseApk(context: Context, expectedPackage: String): String {
        val app = context.applicationInfo
        check(context.packageName == expectedPackage && app.packageName == expectedPackage) {
            "Unexpected installed package for $expectedPackage"
        }
        check(app.splitSourceDirs.isNullOrEmpty()) { "Expected one base APK for $expectedPackage" }
        val base = File(app.sourceDir)
        check(base.name == "base.apk" && base.isFile && base.length() > 0) {
            "Missing installed base APK for $expectedPackage"
        }
        val digest = MessageDigest.getInstance("SHA-256")
        base.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
