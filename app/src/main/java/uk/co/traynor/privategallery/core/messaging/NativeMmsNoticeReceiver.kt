package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony.Sms.Intents
import android.telephony.SubscriptionManager
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal fun mmsNoticeClock(context: Context) = NativeMmsNoticeClock(
    SystemClock.elapsedRealtime(),
    System.currentTimeMillis(),
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1),
)

internal fun mmsNoticeSubscription(platformValue: Any?, legacyValue: Any?): Int =
    nativeSmsDeliveredSubscription(platformValue, legacyValue) ?: UNKNOWN_MMS_SUBSCRIPTION

/**
 * Stages only MMS notifications from the Android carrier broadcast. Product registration remains
 * absent until every mandatory default-role receiver and provider round trip is ready.
 */
class NativeMmsNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action != Intents.WAP_PUSH_DELIVER_ACTION || intent.type != MMS_MIME || !protectedAndCurrent(app)) return
        setResultCode(Intents.RESULT_SMS_GENERIC_ERROR)
        val subscription = runCatching { subscriptionOf(intent) }.getOrDefault(UNKNOWN_MMS_SUBSCRIPTION)
        val received = runCatching { mmsNoticeClock(app) }.getOrNull() ?: return
        val bytes = runCatching { intent.getByteArrayExtra("data") }.getOrNull()
            ?.takeIf { it.size in 2..8_192 }?.copyOf() ?: return
        val pending = goAsync()
        try {
            worker.execute {
                try {
                    val result = NativeMmsNoticeJournal(app).capture(subscription, bytes, received) { protectedAndCurrent(app) }
                    if (result != NativeMmsNoticeCapture.DIFFERENT_PDU) pending.resultCode = Activity.RESULT_OK
                } catch (_: Exception) {
                    // The carrier broadcast remains unsuccessful if protected storage cannot commit it.
                } finally {
                    bytes.fill(0)
                    pending.finish()
                }
            }
        } catch (_: RejectedExecutionException) {
            bytes.fill(0)
            pending.finish()
        }
    }

    private fun protectedAndCurrent(context: Context): Boolean {
        if (!NativeSms(context).hasRole() ||
            context.checkSelfPermission(Manifest.permission.RECEIVE_MMS) != PackageManager.PERMISSION_GRANTED) return false
        val info = try {
            context.packageManager.getReceiverInfo(ComponentName(context, NativeMmsNoticeReceiver::class.java),
                PackageManager.ComponentInfoFlags.of(0))
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        return info.enabled && info.exported && info.permission == Manifest.permission.BROADCAST_WAP_PUSH
    }

    @Suppress("DEPRECATION") // WAP delivery uses subscription extras of either Integer or Long.
    private fun subscriptionOf(intent: Intent): Int {
        val extras = intent.extras ?: return UNKNOWN_MMS_SUBSCRIPTION
        return mmsNoticeSubscription(extras.get(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX), extras.get("subscription"))
    }

    private companion object {
        const val MMS_MIME = "application/vnd.wap.mms-message"
        val worker = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(4))
    }
}
