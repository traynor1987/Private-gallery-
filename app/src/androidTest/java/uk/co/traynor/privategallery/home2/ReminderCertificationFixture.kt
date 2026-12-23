package uk.co.traynor.privategallery.home2

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import java.io.Closeable
import java.io.File
import uk.co.traynor.privategallery.BuildConfig

/**
 * Test Edition suppresses platform effects. The protected debug certification
 * instead runs the real scheduler on its disposable emulator, never on an
 * owner installation. Keys/index I/O, task authority and explicit Save remain real.
 */
internal class ReminderCertificationFixture(
    private val base: Context,
    private val root: File,
) : Closeable {
    private val disposableDebug = !BuildConfig.NOVAOS_TEST_EDITION
    private val reminderFile = File(base.noBackupFilesDir, "nova-core-reminders")

    init {
        check(root.canonicalFile.parentFile == base.cacheDir.canonicalFile && !root.exists())
        if (disposableDebug) {
            check(BuildConfig.DEBUG &&
                base.packageName == "uk.co.traynor.privategallery.hiddenprototype" &&
                Build.HARDWARE in setOf("ranchu", "goldfish") &&
                InstrumentationRegistry.getArguments()
                    .getString("novaosSecurityDisposableReminderFixture") == "true") {
                "Real scheduler test requires the isolated protected debug emulator fixture"
            }
            // Refuse to overwrite any existing package alarm/index/notification.
            check(!reminderFile.exists() && !File(reminderFile.path + ".bak").exists() &&
                !File(reminderFile.path + ".new").exists())
            check(existingAlarm() == null)
            check(base.getSystemService(NotificationManager::class.java).activeNotifications.none {
                it.id == 81001 || it.id == 81002
            })
        }
    }

    fun context(): Context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir() = File(root, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        // Fixture tasks must not post notifications even if another test granted
        // POST_NOTIFICATIONS to this disposable package.
        override fun checkSelfPermission(permission: String): Int =
            if (disposableDebug && permission == Manifest.permission.POST_NOTIFICATIONS)
                PackageManager.PERMISSION_DENIED
            else super.checkSelfPermission(permission)
    }

    private fun existingAlarm(): PendingIntent? =
        PendingIntent.getBroadcast(base, 0,
            Intent(base, NovaReminderReceiver::class.java).setAction(NovaReminders.ALARM),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)

    override fun close() {
        try {
            if (disposableDebug) {
                // Any alarm remaining after a failed assertion was created by
                // this fixture, since construction checked the exact identity.
                existingAlarm()?.let { alarm ->
                    base.getSystemService(AlarmManager::class.java).cancel(alarm)
                    alarm.cancel()
                }
                check(existingAlarm() == null)
                val notifications = base.getSystemService(NotificationManager::class.java)
                notifications.cancel(81001)
                notifications.cancel(81002)
                check(!reminderFile.exists() && !File(reminderFile.path + ".bak").exists() &&
                    !File(reminderFile.path + ".new").exists())
            }
        } finally {
            check(root.deleteRecursively())
        }
    }
}
