package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.telephony.SmsManager
import java.util.UUID

internal class NativeMmsCarrierDownload internal constructor(
    private val lease: NativeMmsStaging.Lease,
    private val claim: NativeMmsNoticeClaim,
    private val notices: NativeMmsNoticeJournal,
    private val allowed: () -> Boolean,
) : AutoCloseable {
    fun retainResult(resultCode: Int, journal: NativeMmsInboxJournal): NativeMmsIntake = use {
        if (resultCode != Activity.RESULT_OK) return NativeMmsIntake.PlatformRejected(resultCode)
        val pdu = lease.takeDownload()
        try {
            val result = journal.retain(claim.subscriptionId, claim.notice, pdu, allowed)
            notices.recordResult(claim, result, allowed)
            result
        } finally {
            pdu.fill(0)
        }
    }

    override fun close() = lease.close()
}

/**
 * Android's subscription-specific carrier API. It requires a live default-role and permission
 * check, an explicit current authorization predicate, and the dedicated non-exported stage.
 */
internal class NativeMmsCarrier(context: Context) {
    private val app = context.applicationContext
    private val sms = NativeSms(app)

    fun sendReviewed(
        subscriptionId: Int,
        recipients: List<String>,
        reviewedText: String,
        reviewedImages: List<NativeMmsImage>,
        receipt: PendingIntent,
        stillApproved: () -> Boolean,
    ): NativeMmsStaging.Lease {
        val allowed = { canTransfer(Manifest.permission.SEND_SMS) && stillApproved() }
        val (manager, maximum) = carrier(subscriptionId, receipt, allowed)
        val pdu = encodeNativeMmsSendRequest(UUID.randomUUID().toString(),
            recipients, reviewedText, reviewedImages, maximum)
        val lease = try {
            NativeMmsStaging.send(app, pdu, allowed)
        } catch (failure: Exception) {
            pdu.fill(0)
            throw failure
        }
        return try {
            checkActiveSubscription(subscriptionId)
            check(allowed())
            manager.sendMultimediaMessage(app, lease.uri, null, null, receipt)
            lease
        } catch (failure: Exception) {
            lease.close()
            throw failure
        }
    }

    fun sendVerifiedResponse(
        noticeKey: String,
        retainedKey: String,
        projection: NativeMmsProjectionReceipt,
        notices: NativeMmsNoticeJournal,
        receipt: PendingIntent,
        stillApproved: () -> Boolean,
    ): NativeMmsStaging.Lease? {
        val allowed = {
            canTransfer(Manifest.permission.SEND_SMS) &&
                app.checkSelfPermission(Manifest.permission.RECEIVE_MMS) == PackageManager.PERMISSION_GRANTED &&
                stillApproved()
        }
        val subscriptionId = projection.subscriptionId
        val (manager, maximum) = carrier(subscriptionId, receipt, allowed)
        val notice = notices.responseNotice(noticeKey, retainedKey, projection, mmsNoticeClock(app), allowed)
            ?: return null
        val destination = nativeMmsAcknowledgementDestination(notice,
            manager.carrierConfigValues.getBoolean(SmsManager.MMS_CONFIG_NOTIFY_WAP_MMSC_ENABLED, false))
        val pdu = projection.prepareCarrierResponse() ?: return null
        val lease = try {
            require(pdu.size <= maximum)
            NativeMmsStaging.send(app, pdu, allowed)
        } catch (failure: Exception) {
            pdu.fill(0)
            throw failure
        }
        return try {
            checkActiveSubscription(subscriptionId)
            if (!notices.markResponseDispatch(noticeKey, retainedKey, projection, mmsNoticeClock(app), allowed)) {
                lease.close()
                return null
            }
            check(allowed())
            // Use the chosen SIM's MMSC unless its carrier enables replies to the verified WAP location.
            manager.sendMultimediaMessage(app, lease.uri, destination, null, receipt)
            lease
        } catch (failure: Exception) {
            lease.close()
            throw failure
        }
    }

    fun requestCarrierDownload(
        claim: NativeMmsNoticeClaim,
        notices: NativeMmsNoticeJournal,
        receipt: PendingIntent,
        stillApproved: () -> Boolean,
    ): NativeMmsCarrierDownload {
        val allowed = {
            mmsNoticeClock(app).stillAvailable(claim.received, claim.notice.availableSeconds) &&
                canTransfer(Manifest.permission.RECEIVE_MMS) && stillApproved()
        }
        var staged: NativeMmsStaging.Lease? = null
        return try {
            val (manager, maximum) = carrier(claim.subscriptionId, receipt, allowed)
            require(claim.notice.messageBytes <= maximum) { "This MMS exceeds the selected carrier’s size limit." }
            val lease = NativeMmsStaging.download(app, maximum, allowed).also { staged = it }
            checkActiveSubscription(claim.subscriptionId)
            check(notices.markDispatch(claim, mmsNoticeClock(app), allowed))
            check(allowed())
            manager.downloadMultimediaMessage(app, claim.notice.contentLocation.toASCIIString(), lease.uri, null, receipt)
            NativeMmsCarrierDownload(lease, claim, notices, allowed)
        } catch (failure: Exception) {
            staged?.close()
            // This compare-and-set acts only on claims that never crossed the dispatch boundary.
            runCatching { notices.abandonBeforeDispatch(claim, allowed) }
            throw failure
        }
    }

    private fun carrier(
        subscriptionId: Int,
        receipt: PendingIntent,
        allowed: () -> Boolean,
    ): Pair<SmsManager, Int> {
        val provider = app.packageManager.resolveContentProvider(
            "${app.packageName}.native-mms", PackageManager.ComponentInfoFlags.of(0),
        )
        check(provider?.enabled == true && !provider.exported && provider.grantUriPermissions &&
            provider.packageName == app.packageName && provider.name == NativeMmsPduProvider::class.java.name) {
            "Native carrier MMS is unavailable."
        }
        require(receipt.isBroadcast && receipt.creatorUid == Process.myUid() &&
            receipt.creatorPackage == app.packageName)
        check(allowed())
        checkActiveSubscription(subscriptionId)
        val manager = checkNotNull(app.getSystemService(SmsManager::class.java)).createForSubscriptionId(subscriptionId)
        val carrier = manager.carrierConfigValues
        check(carrier.getBoolean(SmsManager.MMS_CONFIG_MMS_ENABLED, false)) {
            "The selected carrier does not support MMS."
        }
        val maximum = carrier.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, 0)
            .coerceAtMost(MAX_NATIVE_MMS_PDU_BYTES)
        check(maximum > 0) { "The selected carrier’s MMS size limit is unavailable." }
        check(allowed())
        return manager to maximum
    }

    private fun canTransfer(permission: String): Boolean =
        sms.hasRole() && app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun checkActiveSubscription(subscriptionId: Int) {
        check(sms.activeSims().any { it.subscriptionId == subscriptionId }) {
            "The selected SIM is no longer available."
        }
    }
}

internal fun nativeMmsAcknowledgementDestination(notice: NativeMmsNotice, replyToWapLocation: Boolean): String? =
    notice.contentLocation.toASCIIString().takeIf { replyToWapLocation }
