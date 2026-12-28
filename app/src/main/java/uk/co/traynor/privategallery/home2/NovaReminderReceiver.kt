package uk.co.traynor.privategallery.home2

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.intelligence.IntelligenceBriefings
import uk.co.traynor.privategallery.privateCoreAppEntryIntent

internal object NovaReminders {
    private const val CHANNEL = "nova-core-reminders"
    private const val NOTIFICATION_ID = 81001
    internal const val ALARM = "uk.co.traynor.privategallery.CORE_REMINDER_ALARM"
    private const val KEY = "novaos-core-reminder-local-v1"
    private val lateWindow = Duration.ofHours(12)
    private val lock = Any()
    internal const val PERSISTENT_CHANNEL = "nova-core-persistent-reminders"
    private const val PERSISTENT_NOTIFICATION_ID = 81002

    fun canNotify(context: Context): Boolean =
        !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun canNotifyPersistent(context: Context): Boolean = canNotify(context) &&
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(PERSISTENT_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun syncTasks(space: SpaceContext, tasks: List<NovaTask>) = update(space, NovaCoreApp.TASKS,
        tasks.mapNotNull { task -> taskReminderSchedule(task)?.let { task.id to it } }.toMap())

    fun syncCalendar(space: SpaceContext, events: List<NovaCalendarEvent>) = update(space, NovaCoreApp.CALENDAR,
        events.mapNotNull { event -> calendarReminderSchedule(event)?.let { event.id to it } }.toMap())

    fun update(space: SpaceContext, app: NovaCoreApp, schedules: Map<String, NovaReminderSchedule>) =
        synchronized(lock) {
            check(space.spaceId == "primary" && space.current())
            val context = space.baseContext.applicationContext
            val records = read(context)
            val prefix = "${app.storageId}:"
            val merged = records.filterKeys { !it.startsWith(prefix) }.toMutableMap()
            val now = Instant.now()
            for ((id, schedule) in schedules) {
                require(!schedule.persistentUntilDone || app == NovaCoreApp.TASKS)
                val key = prefix + id
                merged[key] = records[key]?.takeIf { it.schedule == schedule } ?: NovaReminderEntry.initial(schedule, now, ZoneId.systemDefault())
            }
            space.commitAuthorizedWrite {
                if (records != merged) write(context, merged)
                arm(context, merged)
                reconcilePersistent(context, merged)
            }
        }

    fun dispatch(context: Context, shouldNotify: Boolean) = synchronized(lock) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return@synchronized
        val records = read(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val due = records.filterValues { it.isDue(now, zone) }
        if (due.isEmpty()) {
            arm(context, records)
            reconcilePersistent(context, records, shouldNotify)
            return@synchronized
        }
        val updated = records.mapValues { (_, entry) -> entry.afterDispatch(now, zone) }
        write(context, updated)
        arm(context, updated)
        reconcilePersistent(context, updated, shouldNotify)
        val recent = due.values.filterNot { it.schedule.persistentUntilDone }.any { entry ->
            val start = maxOf(entry.cursor, now.minus(lateWindow))
            entry.schedule.nextAfter(start, zone)?.let { it <= now } == true
        }
        if (shouldNotify && recent && canNotify(context)) post(context)
    }

    /** Actual encrypted delivery state, scoped to the currently authenticated Primary task snapshot. */
    fun taskDeliveryStates(space: SpaceContext, tasks: List<NovaTask>): Map<String, CompanionReminderPolicy.DeliveryState> = synchronized(lock) {
        check(space.spaceId == "primary" && space.current())
        val records = read(space.baseContext.applicationContext)
        val states = tasks.filter { it.persistentReminder && !it.completed }.associate { task ->
            val schedule = taskReminderSchedule(task)
            val entry = records["${NovaCoreApp.TASKS.storageId}:${task.id}"]?.takeIf { it.schedule == schedule }
            task.id to CompanionReminderPolicy.deliveryState(entry != null,
                entry?.outstanding == true, entry?.snoozedUntil != null)
        }
        check(space.current())
        states
    }

    /** Confirm exact ID absence/presence for the freshly authenticated Companion
     * receipt. An inaccessible/corrupt index must not be mistaken for absence. */
    internal fun hasTaskDeliveryEntry(space: SpaceContext, taskId: String): Boolean = synchronized(lock) {
        check(space.spaceId == "primary" && space.current())
        val records = read(space.baseContext.applicationContext, strictMissing = true)
        val present = records.containsKey("${NovaCoreApp.TASKS.storageId}:$taskId")
        check(space.current())
        present
    }

    /** Generic explicit navigation only. The existing private entry retires old authority and requires authentication. */
    internal fun persistentReviewIntent(context: Context): Intent = privateCoreAppEntryIntent(context, NovaCoreApp.TASKS)

    /** Explicit authenticated task action; no private contents or task ID in the notification. */
    fun snoozeTask(space: SpaceContext, displayed: NovaTask, minutes: Int): Boolean = synchronized(lock) {
        if (space.spaceId != "primary" || !space.current() || !displayed.persistentReminder ||
            displayed.completed || minutes != 15) return@synchronized false
        val current = NovaTaskLibrary(space).read().tasks.singleOrNull { it.id == displayed.id }
        if (current != displayed) return@synchronized false
        val schedule = taskReminderSchedule(displayed) ?: return@synchronized false
        val context = space.baseContext.applicationContext
        val records = read(context)
        val id = "${NovaCoreApp.TASKS.storageId}:${displayed.id}"
        val entry = records[id]?.takeIf { it.schedule == schedule } ?: return@synchronized false
        val snoozed = entry.snooze(Instant.now(), minutes) ?: return@synchronized false
        val updated = records + (id to snoozed)
        space.commitAuthorizedWrite {
            write(context, updated)
            arm(context, updated)
            reconcilePersistent(context, updated)
        }
        true
    }

    /** Permission changes refresh the existing generic notification only, never advance schedules. */
    fun refreshNotificationPermission(space: SpaceContext) = synchronized(lock) {
        check(space.spaceId == "primary" && space.current())
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return@synchronized
        val context = space.baseContext.applicationContext
        space.commitAuthorizedWrite {
            reconcilePersistent(context, read(context))
        }
    }

    internal fun nextScheduledAt(context: Context, zone: ZoneId): Instant? = synchronized(lock) {
        nextAt(read(context), zone)
    }

    private fun nextAt(records: Map<String, NovaReminderEntry>, zone: ZoneId): Instant? =
        records.values.mapNotNull { it.next(zone) }.minOrNull()

    private fun arm(context: Context, records: Map<String, NovaReminderEntry>) {
        if(uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION)return
        val manager = context.getSystemService(AlarmManager::class.java)
        val next = nextAt(records, ZoneId.systemDefault())
        val flags = PendingIntent.FLAG_IMMUTABLE or if (next == null) PendingIntent.FLAG_NO_CREATE else 0
        val alarm = PendingIntent.getBroadcast(context, 0,
            Intent(context, NovaReminderReceiver::class.java).setAction(ALARM), flags) ?: return
        if (next == null) {
            manager.cancel(alarm)
            alarm.cancel()
        } else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), alarm)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nova task and calendar reminders",
            NotificationManager.IMPORTANCE_DEFAULT))
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("NovaOS reminder")
            .setContentText("Open NovaOS to check your tasks and calendar.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            builder.setContentIntent(PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    // No task ID, title, contents or completion authority crosses the notification.
    // Its generic Review action opens the existing fresh-authenticated Tasks route.
    // The actual task remains in authenticated storage; Android may still permit dismissing
    // ongoing notifications. Reconcile it on task sync and reminder/boot/time events.
    @SuppressLint("MissingPermission")
    private fun reconcilePersistent(context: Context, records: Map<String, NovaReminderEntry>, allowPost: Boolean = true) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val pending = records.any { (id, entry) ->
            id.startsWith("${NovaCoreApp.TASKS.storageId}:") && entry.outstanding
        }
        when (CompanionReminderPolicy.notificationAction(pending, pending && canNotifyPersistent(context), allowPost)) {
            CompanionReminderPolicy.NotificationAction.CANCEL -> {
                manager.cancel(PERSISTENT_NOTIFICATION_ID)
                return
            }
            CompanionReminderPolicy.NotificationAction.NONE -> return
            CompanionReminderPolicy.NotificationAction.POST -> Unit
        }
        manager.createNotificationChannel(NotificationChannel(PERSISTENT_CHANNEL, "Nova persistent task reminders",
            NotificationManager.IMPORTANCE_DEFAULT))
        val builder = Notification.Builder(context, PERSISTENT_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("NovaOS reminder")
            .setContentText("Open Tasks to complete or snooze an unfinished reminder.")
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
        val review = PendingIntent.getActivity(context, PERSISTENT_NOTIFICATION_ID,
            persistentReviewIntent(context), PendingIntent.FLAG_IMMUTABLE)
        builder.setContentIntent(review)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_agenda, "Review in Tasks", review).build())
        manager.notify(PERSISTENT_NOTIFICATION_ID, builder.build())
    }

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "nova-core-reminders"))

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(KEY, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
        ).run {
            init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    private fun read(context: Context, strictMissing: Boolean = false): Map<String, NovaReminderEntry> {
        val index = file(context)
        val bytes = try { index.readFully() } catch (missing: java.io.FileNotFoundException) {
            // For a verification read, an unreadable directory or a remaining
            // AtomicFile incarnation is uncertainty, not proof of no record.
            if (strictMissing && context.noBackupFilesDir.list()?.none {
                    it == "nova-core-reminders" || it == "nova-core-reminders.bak" || it == "nova-core-reminders.new"
                } != true) throw missing
            return emptyMap()
        }
        require(bytes.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        val plaintext = cipher.doFinal(bytes, 12, bytes.size - 12)
        try {
            val records = JSONObject(plaintext.decodeToString())
            return records.keys().asSequence().associateWith { id ->
                val entry = records.getJSONObject(id)
                val skips = entry.getJSONArray("skip")
                NovaReminderEntry(NovaReminderSchedule(
                    LocalDate.parse(entry.getString("date")), LocalTime.parse(entry.getString("time")),
                    entry.optString("zone").takeIf(String::isNotEmpty)?.let(ZoneId::of),
                    NovaEventRepeat.valueOf(entry.getString("repeat")),
                    (0 until skips.length()).map { LocalDate.parse(skips.getString(it)) }.toSet(),
                    entry.getInt("lead"),
                    entry.optBoolean("persistent", false) && id.startsWith("${NovaCoreApp.TASKS.storageId}:"),
                ), Instant.parse(entry.getString("cursor")), entry.optBoolean("pending", false),
                    entry.optString("snoozedUntil").takeIf(String::isNotEmpty)?.let(Instant::parse))
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun write(context: Context, records: Map<String, NovaReminderEntry>) {
        val snapshot = JSONObject()
        for ((id, entry) in records) {
            val schedule = entry.schedule
            snapshot.put(id, JSONObject().put("date", schedule.date.toString()).put("time", schedule.time.toString())
                .put("zone", schedule.zone?.id).put("repeat", schedule.repeat.name).put("lead", schedule.minutesBefore)
                .put("skip", JSONArray(schedule.skippedDates.map(LocalDate::toString))).put("cursor", entry.cursor.toString())
                .apply {
                    if (schedule.persistentUntilDone) put("persistent", true)
                    if (entry.outstanding) put("pending", true)
                    entry.snoozedUntil?.let { put("snoozedUntil", it.toString()) }
                })
        }
        val plaintext = snapshot.toString().encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val bytes = try {
            cipher.init(Cipher.ENCRYPT_MODE, key())
            check(cipher.iv.size == 12)
            cipher.iv + cipher.doFinal(plaintext)
        } finally {
            plaintext.fill(0)
        }
        val index = file(context)
        val output = index.startWrite()
        try {
            output.write(bytes)
            index.finishWrite(output)
        } catch (failure: Exception) {
            index.failWrite(output)
            throw failure
        }
    }
}

class NovaReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
        if (intent.action !in setOf(NovaReminders.ALARM, IntelligenceBriefings.ALARM,
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) return
        val pending = goAsync()
        Thread {
            try {
                if (intent.action != IntelligenceBriefings.ALARM) {
                    runCatching { NovaReminders.dispatch(context, shouldNotify = true) }
                }
                if (intent.action != NovaReminders.ALARM) {
                    runCatching { IntelligenceBriefings.refresh(context) }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
