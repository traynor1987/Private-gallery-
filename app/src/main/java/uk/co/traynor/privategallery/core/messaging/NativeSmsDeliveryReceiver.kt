package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony.Sms.Intents
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Android default-role delivery entry. The component is enabled only for the Android role chooser. */
class NativeSmsDeliveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action != Intents.SMS_DELIVER_ACTION || !protectedAndCurrent(app)) return
        setResultCode(Intents.RESULT_SMS_GENERIC_ERROR)
        if (!hasBoundedParts(intent)) return
        val receivedAt = System.currentTimeMillis()
        val delivery = Intent(intent)
        val pending = goAsync()
        try {
            worker.execute {
                try {
                    val inserted = NativeSms(app).persistDelivery(delivery, receivedAt) { protectedAndCurrent(app) }
                    if (inserted != null) {
                        pending.resultCode = Activity.RESULT_OK
                        notifyNativeMessage(app)
                    }
                } catch (_: Exception) {
                    // Return the failure result when the Android inbox could not retain the delivery.
                } finally { pending.finish() }
            }
        } catch (_: RejectedExecutionException) {
            pending.finish()
        }
    }

    @Suppress("DEPRECATION") // Android broadcasts the multipart byte arrays as the legacy "pdus" extra.
    private fun hasBoundedParts(intent: Intent): Boolean = runCatching {
        val parts = intent.extras?.get("pdus") as? Array<*> ?: return@runCatching false
        parts.size in 1..255 && parts.all { it is ByteArray && it.size in 1..1_024 }
    }.getOrDefault(false)

    private fun protectedAndCurrent(app: Context): Boolean {
        if (!NativeSms(app).hasRole() ||
            app.checkSelfPermission(Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) return false
        val info = try {
            app.packageManager.getReceiverInfo(ComponentName(app, NativeSmsDeliveryReceiver::class.java),
                PackageManager.ComponentInfoFlags.of(0))
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        return info.enabled && info.exported && info.permission == Manifest.permission.BROADCAST_SMS
    }

    private companion object {
        val worker = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(4))
    }
}
