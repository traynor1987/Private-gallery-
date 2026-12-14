package uk.co.traynor.privategallery.core.messaging

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** A fresh, app-only receipt completes one foreground, explicitly reviewed carrier submission. */
internal suspend fun sendNativeMmsAndWaitForReceipt(
    context: Context,
    subscriptionId: Int,
    recipient: String,
    text: String,
    images: List<NativeMmsImage>,
    stillApproved: () -> Boolean,
): Int? = withContext(Dispatchers.IO) {
    withNativeMmsReceipt(context) { receipt, result ->
        NativeMmsCarrier(context).sendReviewed(subscriptionId, listOf(recipient), text, images, receipt, stillApproved).use {
            withTimeoutOrNull(45_000L) { result.await() }
        }
    }
}

internal suspend fun reviewNativeMmsNotice(
    context: Context,
    subscriptionId: Int,
    notice: NativeMmsPendingNotice,
    stillApproved: () -> Boolean,
): String? = withContext(Dispatchers.IO) {
    val journal = NativeMmsInboxJournal(context)
    val notices = NativeMmsNoticeJournal(context)
    val key = notice.retainedKey ?: run {
        val claim = notices.approveDownload(notice.key, subscriptionId, mmsNoticeClock(context), stillApproved)
            ?: return@withContext "This carrier notice is no longer available to retrieve."
        val result = withNativeMmsReceipt(context) { receipt, callback ->
            NativeMmsCarrier(context).requestCarrierDownload(claim, notices, receipt, stillApproved).use { download ->
                val code = withTimeoutOrNull(45_000L) { callback.await() } ?: return@use null
                download.retainResult(code, journal)
            }
        }
        (result as? NativeMmsIntake.Staged)?.key
            ?: return@withContext "Android did not confirm retrieval. Check the notice state and carrier service."
    }
    val manager = context.getSystemService(android.telephony.SubscriptionManager::class.java)
    val ownLine = runCatching { manager?.getPhoneNumber(subscriptionId) }.getOrNull()
    val projected = NativeMmsProviderProjection(context, journal)
        .project(key, NativeMmsProjectionAccount(subscriptionId, ownLine), stillApproved)
    if (projected is NativeMmsProjection.Published) null
    else "The MMS is retained in protected storage. Android inbox publication is pending verification."
}

private suspend fun <T> withNativeMmsReceipt(
    context: Context,
    transfer: suspend (PendingIntent, CompletableDeferred<Int>) -> T,
): T {
    val app = context.applicationContext
    val action = "${app.packageName}.MMS_RECEIPT.${UUID.randomUUID()}"
    val result = CompletableDeferred<Int>()
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == action) result.complete(resultCode)
        }
    }
    ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
    val receipt = PendingIntent.getBroadcast(app, 0, Intent(action).setPackage(app.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
    return try {
        transfer(receipt, result)
    } finally {
        receipt.cancel()
        app.unregisterReceiver(receiver)
    }
}

internal fun nativeMmsSendFailure(result: Int?): String? = when (result) {
    Activity.RESULT_OK -> null
    null -> "Android did not confirm the MMS outcome. Check your carrier before sending again."
    else -> "Android reported that the MMS could not be sent. Check carrier service before retrying."
}
