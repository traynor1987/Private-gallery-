package uk.co.traynor.privategallery.core.messaging

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.telephony.SmsMessage
import java.util.UUID
import java.util.concurrent.Executors

internal enum class SmsReceiptState(val code: Char) { WAITING('0'), ACCEPTED('1'), FAILED('2') }

internal data class SmsReceiptProgress(val sent: String, val delivered: String) {
    fun record(part: Int, delivery: Boolean, state: SmsReceiptState): SmsReceiptProgress {
        val values = if (delivery) delivered else sent
        if (part !in values.indices || values[part] != SmsReceiptState.WAITING.code) return this
        val next = values.replaceRange(part, part + 1, state.code.toString())
        return if (delivery) copy(delivered = next) else copy(sent = next)
    }

    val submission: SmsReceiptState
        get() = when {
            SmsReceiptState.FAILED.code in sent -> SmsReceiptState.FAILED
            sent.all { it == SmsReceiptState.ACCEPTED.code } -> SmsReceiptState.ACCEPTED
            else -> SmsReceiptState.WAITING
        }
    val delivery: SmsReceiptState
        get() = when {
            submission == SmsReceiptState.FAILED || SmsReceiptState.FAILED.code in delivered -> SmsReceiptState.FAILED
            submission == SmsReceiptState.ACCEPTED && delivered.all { it == SmsReceiptState.ACCEPTED.code } ->
                SmsReceiptState.ACCEPTED
            else -> SmsReceiptState.WAITING
        }
}

internal fun smsCarrierState(format: String, status: Int): SmsReceiptState? = when (format) {
    "3gpp" -> when (status) {
        0 -> SmsReceiptState.ACCEPTED // TP-ST: short message received by recipient.
        in 64..127 -> SmsReceiptState.FAILED // Permanent errors or retries exhausted.
        else -> null
    }
    "3gpp2" -> when ((status ushr 24) and 3) {
        0 -> SmsReceiptState.ACCEPTED
        3 -> SmsReceiptState.FAILED
        else -> null
    }
    else -> null
}

internal data class SmsReceiptRow(
    val token: String,
    val rowId: Long,
    val queuedAtMillis: Long,
    val subscriptionId: Int,
    val progress: SmsReceiptProgress,
)

internal class NativeSmsReceipts(private val app: Context) {
    private class Database(context: Context) : SQLiteOpenHelper(context, "native_sms_receipts.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE receipts (
                token TEXT PRIMARY KEY, row_id INTEGER NOT NULL, queued_at INTEGER NOT NULL,
                subscription INTEGER NOT NULL, sent TEXT NOT NULL, delivered TEXT NOT NULL,
                needs_projection INTEGER NOT NULL
            )""")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("Unsupported SMS receipt schema")
        }
    }

    fun callbacks(submission: NativeSmsSubmission, queuedAtMillis: Long, subscriptionId: Int): List<SmsPartIntents> =
        synchronized(lock) {
            require(submission.partCount in 1..32)
            val token = UUID.randomUUID().toString()
            val waiting = SmsReceiptState.WAITING.code.toString().repeat(submission.partCount)
            val intents = List(submission.partCount) { part ->
                SmsPartIntents(callback(token, part, delivery = false), callback(token, part, delivery = true))
            }
            Database(app).use { helper ->
                val db = helper.writableDatabase
                val cutoff = System.currentTimeMillis() - RECEIPT_LIFETIME_MILLIS
                db.delete("receipts", "queued_at < ?", arrayOf(cutoff.toString()))
                val count = db.rawQuery("SELECT count(*) FROM receipts", null).use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getInt(0)
                }
                check(count < MAX_RECEIPTS) { "SMS receipt storage is full." }
                db.insertOrThrow("receipts", null, ContentValues().apply {
                    put("token", token)
                    put("row_id", submission.rowId)
                    put("queued_at", queuedAtMillis)
                    put("subscription", subscriptionId)
                    put("sent", waiting)
                    put("delivered", waiting)
                    put("needs_projection", 0)
                })
            }
            intents
        }

    private fun callback(token: String, part: Int, delivery: Boolean): PendingIntent {
        val kind = if (delivery) "delivery" else "sent"
        val intent = Intent(app, NativeSmsReceiptReceiver::class.java).setData(Uri.Builder()
            .scheme(SCHEME).authority(kind).appendPath(token).appendPath(part.toString()).build())
        val flags = if (delivery) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
        return PendingIntent.getBroadcast(app, 0, intent, flags)
    }

    fun receive(intent: Intent, result: Int) = synchronized(lock) {
        val data = intent.data ?: return@synchronized
        val kind = data.authority
        if (data.scheme != SCHEME || kind !in setOf("sent", "delivery") || data.pathSegments.size != 2) return@synchronized
        val token = data.pathSegments[0]
        val part = data.pathSegments[1].toIntOrNull() ?: return@synchronized
        val delivery = kind == "delivery"
        val state = if (delivery) deliveryStatus(intent, result) ?: return@synchronized
            else if (result == Activity.RESULT_OK) SmsReceiptState.ACCEPTED else SmsReceiptState.FAILED
        Database(app).use { helper ->
            val db = helper.writableDatabase
            val row = rows(db, "token = ?", arrayOf(token)).singleOrNull() ?: return@synchronized
            if (row.queuedAtMillis < System.currentTimeMillis() - RECEIPT_LIFETIME_MILLIS) return@synchronized
            val progress = row.progress.record(part, delivery, state)
            if (progress != row.progress) {
                db.update("receipts", ContentValues().apply {
                    put("sent", progress.sent)
                    put("delivered", progress.delivered)
                    put("needs_projection", 1)
                }, "token = ?", arrayOf(token))
            }
            project(db, "token = ? AND needs_projection = 1", arrayOf(token))
        }
    }

    fun reconcile() = synchronized(lock) {
        Database(app).use { helper ->
            project(helper.writableDatabase, "needs_projection = 1", null)
        }
    }

    private fun project(db: SQLiteDatabase, selection: String, args: Array<String>?) {
        val sms = NativeSms(app)
        if (!sms.hasRole()) return
        for (row in rows(db, selection, args)) {
            if (sms.projectReceipts(row)) {
                val token = arrayOf(row.token)
                if (row.progress.submission != SmsReceiptState.WAITING &&
                    row.progress.delivery != SmsReceiptState.WAITING) {
                    db.delete("receipts", "token = ?", token)
                } else {
                    db.update("receipts", ContentValues().apply { put("needs_projection", 0) },
                        "token = ?", token)
                }
            }
        }
    }

    private fun rows(db: SQLiteDatabase, selection: String, args: Array<String>?): List<SmsReceiptRow> =
        db.query("receipts", arrayOf("token", "row_id", "queued_at", "subscription", "sent", "delivered"),
            selection, args, null, null, "queued_at DESC", MAX_RECEIPTS.toString()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(SmsReceiptRow(cursor.getString(0), cursor.getLong(1),
                    cursor.getLong(2), cursor.getInt(3), SmsReceiptProgress(cursor.getString(4), cursor.getString(5))))
            }
        }

    private fun deliveryStatus(intent: Intent, result: Int): SmsReceiptState? {
        if (result != Activity.RESULT_OK) return null
        val format = intent.getStringExtra("format")?.takeIf { it == "3gpp" || it == "3gpp2" } ?: return null
        val pdu = intent.getByteArrayExtra("pdu")?.takeIf { it.size in 1..512 } ?: return null
        return runCatching {
            val message = SmsMessage.createFromPdu(pdu, format)?.takeIf { it.isStatusReportMessage }
                ?: return@runCatching null
            smsCarrierState(format, message.status)
        }.getOrNull()
    }

    private companion object {
        const val SCHEME = "nova-native-sms-receipt"
        const val MAX_RECEIPTS = 2_000
        const val RECEIPT_LIFETIME_MILLIS = 30 * 24 * 60 * 60 * 1_000L
        val lock = Any()
    }
}

/** Explicit capability callbacks only. This receiver does not qualify the app for ROLE_SMS. */
internal class NativeSmsReceiptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = resultCode
        val pending = goAsync()
        receiverWorker.execute {
            try {
                runCatching { NativeSmsReceipts(context.applicationContext).receive(intent, result) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val receiverWorker = Executors.newSingleThreadExecutor()
    }
}
