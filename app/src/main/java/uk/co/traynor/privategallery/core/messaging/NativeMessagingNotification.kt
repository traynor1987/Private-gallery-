package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.UserManager
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE
import uk.co.traynor.privategallery.launcher.GuardianInboxActivity

private const val CHANNEL = "nova-native-messaging"
private const val INCOMING = 106_042

/** A single content-free reminder after durable carrier intake. */
@SuppressLint("MissingPermission")
internal fun notifyNativeMessage(app: Context) {
    if (app.packageName != NOVA_PACKAGE ||
        app.getSystemService(UserManager::class.java)?.isUserUnlocked != true ||
        app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    runCatching {
        if (SanctuaryStore.get(app).refresh() != null || !NativeSms(app).hasRole()) return
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Native messages",
            NotificationManager.IMPORTANCE_LOW).apply {
            description = "Private reminders for incoming Android messages"
            lockscreenVisibility = Notification.VISIBILITY_SECRET
            setShowBadge(false)
        })
        val view = GuardianInboxActivity.whatsUpIntent(app)
        val pending = PendingIntent.getActivity(app, INCOMING, view, PendingIntent.FLAG_IMMUTABLE)
        manager.notify(INCOMING, Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_whats_up_notice)
            .setContentTitle("New native message")
            .setContentText("Open What’s Up to review")
            .setContentIntent(pending)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build())
    }
}

internal fun clearNativeMessageReminder(app: Context) {
    if (app.packageName == NOVA_PACKAGE) runCatching {
        app.getSystemService(NotificationManager::class.java)?.cancel(INCOMING)
    }
}
