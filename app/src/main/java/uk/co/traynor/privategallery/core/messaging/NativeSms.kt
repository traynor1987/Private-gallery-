package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager

internal data class NativeSmsPart(val sender: String?, val body: String?, val sentAtMillis: Long)

internal data class IncomingNativeSms(
    val sender: String,
    val body: String,
    val sentAtMillis: Long,
    val subscriptionId: Int?,
)

internal fun assembleIncomingSms(parts: List<NativeSmsPart>, subscriptionId: Int?): IncomingNativeSms? {
    val first = parts.firstOrNull() ?: return null
    val sender = first.sender?.takeIf(String::isNotBlank) ?: return null
    if (first.sentAtMillis < 0 || parts.any { it.sender != sender || it.body == null }) return null
    val body = parts.joinToString("") { checkNotNull(it.body) }
    return IncomingNativeSms(sender, body, first.sentAtMillis, subscriptionId)
}

internal fun nativeSmsDeliveredSubscription(platform: Any?, legacy: Any?): Int? {
    fun valid(value: Any?): Int? {
        if (value !is Int && value !is Long) return null
        return (value as Number).toLong().takeIf { it in 0 until Int.MAX_VALUE.toLong() }?.toInt()
    }
    val current = valid(platform)
    val previous = valid(legacy)
    if (platform != null && current == null || legacy != null && previous == null) return null
    if (current != null && previous != null && current != previous) return null
    return current ?: previous
}

/** The SMS sender accepts only explicitly addressed SMS drafts. Assistant questions use a different type. */
internal data class NativeSmsDraft(val recipient: String, val body: String, val subscriptionId: Int) {
    init {
        require(Recipient.matches(recipient)) { "Enter a phone number or SMS short code." }
        require(body.isNotBlank()) { "Enter an SMS message." }
        require(SubscriptionManager.isValidSubscriptionId(subscriptionId)) { "Select an active SIM." }
    }

    companion object {
        private val Recipient = Regex("""\+?[0-9]{1,20}""")
    }
}

internal data class NativeSmsRecord(
    val id: Long,
    val threadId: Long,
    val address: String?,
    val body: String?,
    val timestampMillis: Long,
    val subscriptionId: Int?,
    val type: Int,
    val deliveryStatus: Int,
)

internal data class NativeSmsSim(val subscriptionId: Int, val slotIndex: Int, val label: String)

internal data class NativeSmsHistoryCursor(val timestampMillis: Long, val rowId: Long) {
    init {
        require(timestampMillis >= 0 && rowId >= 0)
    }
}

internal data class NativeSmsHistoryPage(
    val records: List<NativeSmsRecord>,
    val next: NativeSmsHistoryCursor?,
)

internal data class NativeSmsThreadKey(val threadId: Long, val subscriptionId: Int?)

internal data class NativeSmsThreadHead(val key: NativeSmsThreadKey, val latest: NativeSmsHistoryCursor)

internal data class NativeSmsThreadPage(val threads: List<NativeSmsThreadHead>, val next: NativeSmsHistoryCursor?)

/** Discovery advances by provider rows. The same thread can be present on successive pages. */
internal fun smsThreadDiscoveryPage(rows: List<NativeSmsThreadHead>, limit: Int): NativeSmsThreadPage {
    require(limit in 1..500 && rows.size <= limit + 1)
    val scanned = rows.take(limit)
    return NativeSmsThreadPage(scanned.distinctBy { it.key }, scanned.lastOrNull()?.latest?.takeIf { rows.size > limit })
}

internal fun smsHistoryPage(rows: List<NativeSmsRecord>, limit: Int): NativeSmsHistoryPage {
    require(limit in 1..500 && rows.size <= limit + 1)
    val visible = rows.take(limit)
    val next = visible.lastOrNull()?.takeIf { rows.size > limit }?.let {
        NativeSmsHistoryCursor(it.timestampMillis, it.id)
    }
    return NativeSmsHistoryPage(visible, next)
}

internal data class SmsPartIntents(val sent: PendingIntent, val delivered: PendingIntent?)
internal data class NativeSmsSubmission(val rowId: Long, val partCount: Int)

/**
 * Telephony provider adapter for authenticated default messaging.
 * Role qualification and inbound receivers stay outside this adapter.
 */
internal class NativeSms(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    fun hasRole(): Boolean = !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && runCatching {
        app.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING) &&
            app.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true &&
            (app.packageName != uk.co.traynor.privategallery.home2.NOVA_PACKAGE ||
                Telephony.Sms.getDefaultSmsPackage(app) == app.packageName)
    }.getOrDefault(false)

    // Verify both the live role and Android grant before querying subscriptions.
    @SuppressLint("MissingPermission")
    fun activeSims(): List<NativeSmsSim> {
        checkAccess(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = app.getSystemService(SubscriptionManager::class.java)
        val active = try {
            subscriptions?.activeSubscriptionInfoList.orEmpty()
        } catch (_: SecurityException) {
            return emptyList()
        }
        val sims = active.mapNotNull { info ->
            val id = info.subscriptionId.takeIf(SubscriptionManager::isValidSubscriptionId)
                ?: return@mapNotNull null
            val slot = info.simSlotIndex.takeIf { it >= 0 } ?: return@mapNotNull null
            val label = info.displayName?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: "SIM ${slot + 1}"
            NativeSmsSim(id, slot, label)
        }
        checkAccess(Manifest.permission.READ_PHONE_STATE)
        return sims
    }

    /** Android may withhold the line number even from the default SMS app. */
    @SuppressLint("MissingPermission") // The SMS pilot declares the permissions checked below.
    @Suppress("DEPRECATION")
    fun ownLine(subscriptionId: Int): String? {
        if (!hasRole() || app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED ||
            app.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return null
        val subscriptions = app.getSystemService(SubscriptionManager::class.java) ?: return null
        return try {
            subscriptions.getActiveSubscriptionInfo(subscriptionId)?.number?.takeIf(String::isNotBlank)
        } catch (_: SecurityException) {
            null
        }
    }

    /** Discovers native SMS threads without disclosing addresses or message bodies. */
    fun threadHeads(limit: Int = 150, before: NativeSmsHistoryCursor? = null): NativeSmsThreadPage {
        require(limit in 1..500)
        checkAccess(Manifest.permission.READ_SMS)
        val sms = Telephony.Sms.CONTENT_URI
        val thread = Telephony.Sms.THREAD_ID
        val date = Telephony.Sms.DATE
        val id = Telephony.Sms._ID
        val subscription = Telephony.Sms.SUBSCRIPTION_ID
        val valid = "$thread >= 0 AND $date >= 0 AND $id >= 0"
        val selection = if (before == null) valid else "$valid AND ($date < ? OR ($date = ? AND $id < ?))"
        val args = before?.let { arrayOf(it.timestampMillis.toString(), it.timestampMillis.toString(), it.rowId.toString()) }
        val rows = resolver.query(sms, arrayOf(id, thread, date, subscription), selection, args, "$date DESC, $id DESC")
            ?.use { cursor ->
                buildList<NativeSmsThreadHead> {
                    while (size <= limit && cursor.moveToNext()) {
                        val sim = cursor.getInt(3).takeIf { !cursor.isNull(3) && SubscriptionManager.isValidSubscriptionId(it) }
                        add(NativeSmsThreadHead(NativeSmsThreadKey(cursor.getLong(1), sim),
                            NativeSmsHistoryCursor(cursor.getLong(2), cursor.getLong(0))))
                    }
                }
            } ?: error("The Android SMS provider could not return the conversation list.")
        checkAccess(Manifest.permission.READ_SMS)
        return smsThreadDiscoveryPage(rows, limit)
    }

    fun history(threadId: Long, subscriptionId: Int?, limit: Int = 100,
                before: NativeSmsHistoryCursor? = null): NativeSmsHistoryPage {
        require(threadId >= 0 && limit in 1..500)
        require(subscriptionId == null || SubscriptionManager.isValidSubscriptionId(subscriptionId))
        checkAccess(Manifest.permission.READ_SMS)
        NativeSmsReceipts(app).reconcile()
        val projection = arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.SUBSCRIPTION_ID,
            Telephony.Sms.TYPE, Telephony.Sms.STATUS)
        val subscription = Telephony.Sms.SUBSCRIPTION_ID
        val account = if (subscriptionId == null) "($subscription IS NULL OR $subscription < 0)" else "$subscription = ?"
        val thread = "${Telephony.Sms.THREAD_ID} = ? AND $account"
        val older = "(${Telephony.Sms.DATE} < ? OR (${Telephony.Sms.DATE} = ? AND ${Telephony.Sms._ID} < ?))"
        val selection = if (before == null) thread else "$thread AND $older"
        val arguments = buildList {
            add(threadId.toString())
            subscriptionId?.let { add(it.toString()) }
            before?.let {
                add(it.timestampMillis.toString())
                add(it.timestampMillis.toString())
                add(it.rowId.toString())
            }
        }.toTypedArray()
        val records = resolver.query(Telephony.Sms.CONTENT_URI, projection, selection, arguments,
            "${Telephony.Sms.DATE} DESC, ${Telephony.Sms._ID} DESC")?.use { rows ->
            buildList<NativeSmsRecord> {
                while (size <= limit && rows.moveToNext()) {
                    add(NativeSmsRecord(rows.getLong(0), rows.getLong(1), rows.getString(2), rows.getString(3),
                        rows.getLong(4), rows.getInt(5).takeIf { !rows.isNull(5) && SubscriptionManager.isValidSubscriptionId(it) },
                        rows.getInt(6), rows.getInt(7)))
                }
            }
        } ?: error("The Android SMS provider could not return this conversation.")
        checkAccess(Manifest.permission.READ_SMS)
        return smsHistoryPage(records, limit)
    }

    fun persistDelivery(intent: Intent, receivedAtMillis: Long, mayPersist: () -> Boolean = { true }): Uri? {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return null
        require(receivedAtMillis >= 0)
        checkAccess(Manifest.permission.RECEIVE_SMS)
        val subscriptionId = deliveredSubscription(intent)
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty().map { message ->
            NativeSmsPart(message?.displayOriginatingAddress, message?.displayMessageBody,
                message?.timestampMillis ?: -1)
        }
        val message = assembleIncomingSms(parts, subscriptionId) ?: return null
        checkAccess(Manifest.permission.RECEIVE_SMS)
        if (!mayPersist()) return null
        return checkNotNull(resolver.insert(Telephony.Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put(Telephony.Sms.ADDRESS, message.sender)
            put(Telephony.Sms.BODY, message.body)
            put(Telephony.Sms.DATE, receivedAtMillis)
            put(Telephony.Sms.DATE_SENT, message.sentAtMillis)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.SUBSCRIPTION_ID, message.subscriptionId ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        }))
    }

    /** Builds one outbox row and submits SMS on the explicit subscription. */
    fun send(draft: NativeSmsDraft, queuedAtMillis: Long, maySend: () -> Boolean): NativeSmsSubmission {
        require(queuedAtMillis >= 0)
        checkAccess(Manifest.permission.SEND_SMS)
        check(maySend()) { "SMS review is no longer active." }
        checkActiveSubscription(draft.subscriptionId)
        val manager = checkNotNull(app.getSystemService(SmsManager::class.java))
            .createForSubscriptionId(draft.subscriptionId)
        val parts = manager.divideMessage(draft.body)
        check(parts.size in 1..32) { "SMS exceeds the supported part count." }
        check(maySend()) { "SMS review is no longer active." }
        val row = checkNotNull(resolver.insert(Telephony.Sms.Outbox.CONTENT_URI, ContentValues().apply {
            put(Telephony.Sms.ADDRESS, draft.recipient)
            put(Telephony.Sms.BODY, draft.body)
            put(Telephony.Sms.DATE, queuedAtMillis)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.SUBSCRIPTION_ID, draft.subscriptionId)
        }))
        val submission = NativeSmsSubmission(ContentUris.parseId(row), parts.size)
        val callbacks = try {
            NativeSmsReceipts(app).callbacks(submission, queuedAtMillis, draft.subscriptionId).also {
                checkAccess(Manifest.permission.SEND_SMS)
                checkActiveSubscription(draft.subscriptionId)
                check(maySend()) { "SMS review is no longer active." }
            }
        } catch (failure: RuntimeException) {
            runCatching { markUnsubmitted(submission.rowId) }
            throw failure
        }
        // A synchronous transport exception may follow submission. Keep the outbox row
        // visible for reconciliation and leave any retry to the authenticated sender.
        if (parts.size == 1) {
            manager.sendTextMessage(draft.recipient, null, parts.single(), callbacks.single().sent,
                callbacks.single().delivered)
        } else {
            manager.sendMultipartTextMessage(draft.recipient, null, parts, ArrayList(callbacks.map { it.sent }),
                ArrayList(callbacks.map { it.delivered }))
        }
        return submission
    }

    internal fun projectReceipts(row: SmsReceiptRow): Boolean {
        if (app.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED || !hasRole()) {
            return false
        }
        val values = ContentValues().apply {
            when (row.progress.submission) {
                SmsReceiptState.ACCEPTED -> put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                SmsReceiptState.FAILED -> put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
                SmsReceiptState.WAITING -> Unit
            }
            val status = when (row.progress.delivery) {
                SmsReceiptState.ACCEPTED -> Telephony.Sms.STATUS_COMPLETE
                SmsReceiptState.FAILED -> Telephony.Sms.STATUS_FAILED
                SmsReceiptState.WAITING -> Telephony.Sms.STATUS_PENDING
            }
            put(Telephony.Sms.STATUS, status)
        }
        val selection = "${Telephony.Sms.DATE} = ? AND ${Telephony.Sms.SUBSCRIPTION_ID} = ? AND " +
            "${Telephony.Sms.TYPE} IN (?, ?, ?)"
        val args = arrayOf(row.queuedAtMillis.toString(), row.subscriptionId.toString(),
            Telephony.Sms.MESSAGE_TYPE_OUTBOX.toString(), Telephony.Sms.MESSAGE_TYPE_SENT.toString(),
            Telephony.Sms.MESSAGE_TYPE_FAILED.toString())
        return resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, row.rowId), values, selection, args) == 1
    }

    private fun markUnsubmitted(rowId: Long) {
        require(rowId >= 0)
        checkAccess(Manifest.permission.SEND_SMS)
        resolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, rowId), ContentValues().apply {
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_FAILED)
        }, "${Telephony.Sms.TYPE} = ?", arrayOf(Telephony.Sms.MESSAGE_TYPE_OUTBOX.toString()))
    }

    @Suppress("DEPRECATION") // Android vendors may supply either Integer or Long for the legacy extra.
    private fun deliveredSubscription(intent: Intent): Int? {
        val extras = intent.extras ?: return null
        return nativeSmsDeliveredSubscription(extras.get(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX), extras.get("subscription"))
    }

    private fun checkAccess(permission: String) {
        check(hasRole() && app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            "Android SMS access is unavailable."
        }
    }

    private fun checkActiveSubscription(subscriptionId: Int) {
        check(activeSims().any { it.subscriptionId == subscriptionId }) {
            "The selected SIM is no longer available. Review the draft and select an active SIM."
        }
    }
}
