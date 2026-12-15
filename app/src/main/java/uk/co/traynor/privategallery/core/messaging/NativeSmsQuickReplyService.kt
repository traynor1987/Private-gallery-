package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.telephony.TelephonyManager
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.launcher.GuardianInboxActivity

/** A quick-reply request opens authenticated review. It never imports the system-provided draft. */
class NativeSmsQuickReplyService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE &&
                NativeMessagingRole(this).snapshot().holdsRole &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                showReviewNotification()
            }
        } finally {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun showReviewNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Message review",
            NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, GuardianInboxActivity.whatsUpIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_whats_up_notice)
            .setContentTitle("Review a reply in What’s Up")
            .setContentText("Unlock What’s Up to compose and review your message.")
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTICE, notification)
    }

    private companion object {
        const val CHANNEL = "native_sms_quick_reply"
        const val NOTICE = 0x105_01
    }
}
