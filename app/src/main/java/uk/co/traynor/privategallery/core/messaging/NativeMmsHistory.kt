package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony.BaseMmsColumns as MmsColumns
import android.provider.Telephony.Mms

internal data class NativeMmsCursor(val dateSeconds: Long, val rowId: Long) {
    init {
        require(dateSeconds >= 0 && rowId >= 0)
    }
}

internal enum class NativeMmsKind(val wireType: Int) {
    SUBMITTED(0x80), WAITING_FOR_DOWNLOAD(0x82), RETRIEVED(0x84),
}

internal data class NativeMmsRecord(
    val key: NativeMmsCursor,
    val messageBox: Int,
    val kind: NativeMmsKind,
    val payloadBytes: Long?,
)

internal data class NativeMmsPage(val records: List<NativeMmsRecord>, val next: NativeMmsCursor?)

internal data class NativeMmsPartPreview(val rowId: Long, val mimeType: String, val text: String?) {
    override fun toString() = "NativeMmsPartPreview(rowId=$rowId, mimeType=$mimeType)"
}

internal data class NativeMmsDetail(
    val subject: String?,
    val participants: List<String>,
    val parts: List<NativeMmsPartPreview>,
) {
    override fun toString() = "NativeMmsDetail(parts=${parts.size})"
}

/** An account filter always applies, including the explicit legacy unknown-SIM bucket. */
internal data class NativeMmsHistoryScope(val threadId: Long, val subscriptionId: Int?) {
    init {
        require(threadId >= 0 && (subscriptionId == null || subscriptionId in 0 until Int.MAX_VALUE))
    }

    fun selection(before: NativeMmsCursor? = null): Pair<String, Array<String>> {
        val sub = MmsColumns.SUBSCRIPTION_ID
        val scope = if (subscriptionId == null) "($sub IS NULL OR $sub < 0 OR $sub = ?)" else "$sub = ?"
        val date = MmsColumns.DATE
        val older = "($date < ? OR ($date = ? AND ${Mms._ID} < ?))"
        val type = MmsColumns.MESSAGE_TYPE
        val supportedTypes = NativeMmsKind.entries.joinToString(",") { it.wireType.toString() }
        val thread = "${MmsColumns.THREAD_ID} = ? AND $scope AND $type IN ($supportedTypes)"
        val args = buildList {
            add(threadId.toString())
            add((subscriptionId ?: Int.MAX_VALUE).toString())
            before?.let {
                add(it.dateSeconds.toString())
                add(it.dateSeconds.toString())
                add(it.rowId.toString())
            }
        }
        return (if (before == null) thread else "$thread AND $older") to args.toTypedArray()
    }
}

internal fun nativeMmsPage(rows: List<NativeMmsRecord>, limit: Int): NativeMmsPage {
    require(limit in 1..100 && rows.size <= limit + 1)
    val visible = rows.take(limit)
    return NativeMmsPage(visible, visible.lastOrNull()?.takeIf { rows.size > limit }?.key)
}

/**
 * Read existing carrier MMS through Android's provider. Binary parts and carrier retrieval URLs
 * stay in the provider. The list exposes metadata only. The caller supplies the authenticated
 * reader predicate for both the list and explicitly selected details.
 */
internal class NativeMmsHistory(context: Context, private val canRead: () -> Boolean) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val smsRole = NativeSms(app)

    fun threadHeads(limit: Int = 150): List<NativeSmsThreadHead> {
        require(limit in 1..500)
        checkAccess()
        val thread = MmsColumns.THREAD_ID
        val date = MmsColumns.DATE
        val supportedTypes = NativeMmsKind.entries.joinToString(",") { it.wireType.toString() }
        val selection = "$thread >= 0 AND $date >= 0 AND $date <= ? AND ${MmsColumns.MESSAGE_TYPE} IN ($supportedTypes)"
        val projection = arrayOf(Mms._ID, thread, date, MmsColumns.SUBSCRIPTION_ID)
        val rows = resolver.query(Mms.CONTENT_URI, projection, selection, arrayOf((Long.MAX_VALUE / 1000L).toString()),
            "$date DESC, ${Mms._ID} DESC")?.use { cursor ->
            buildList<NativeSmsThreadHead> {
                while (size < limit && cursor.moveToNext()) {
                    val account = cursor.getInt(3).takeIf { !cursor.isNull(3) && it in 0 until Int.MAX_VALUE }
                    add(NativeSmsThreadHead(NativeSmsThreadKey(cursor.getLong(1), account),
                        NativeSmsHistoryCursor(cursor.getLong(2) * 1000L, cursor.getLong(0))))
                }
            }.distinctBy { it.key }
        } ?: error("Android could not return the MMS conversation list.")
        checkAccess()
        return rows
    }

    fun history(scope: NativeMmsHistoryScope, limit: Int = 50, before: NativeMmsCursor? = null): NativeMmsPage {
        require(limit in 1..100)
        checkAccess()
        val (selection, args) = scope.selection(before)
        val projection = arrayOf(Mms._ID, MmsColumns.DATE, MmsColumns.MESSAGE_BOX,
            MmsColumns.MESSAGE_TYPE, MmsColumns.MESSAGE_SIZE)
        val rows = resolver.query(Mms.CONTENT_URI, projection, selection, args,
            "${MmsColumns.DATE} DESC, ${Mms._ID} DESC")?.use { cursor ->
            buildList<NativeMmsRecord> {
                while (size <= limit && cursor.moveToNext()) {
                    val type = NativeMmsKind.entries.single { it.wireType == cursor.getInt(3) }
                    val key = NativeMmsCursor(cursor.getLong(1), cursor.getLong(0))
                    val payloadBytes = cursor.getLong(4).takeUnless { cursor.isNull(4) || it < 0 }
                    add(NativeMmsRecord(key, cursor.getInt(2), type, payloadBytes))
                }
            }
        } ?: error("Android could not return this MMS conversation.")
        checkAccess()
        return nativeMmsPage(rows, limit)
    }

    fun detail(scope: NativeMmsHistoryScope, rowId: Long): NativeMmsDetail? {
        require(rowId >= 0)
        checkAccess()
        val (selection, args) = scope.selection()
        val message = ContentUris.withAppendedId(Mms.CONTENT_URI, rowId)
        val messageRow = resolver.query(message, arrayOf(MmsColumns.SUBJECT), selection, args, null)
            ?: error("Android could not find the selected MMS message.")
        val subject = messageRow.use {
            if (!it.moveToFirst()) return null
            it.getString(0)?.take(512)
        }
        checkAccess()
        val addresses = resolver.query(Mms.Addr.getAddrUriForMessage(rowId.toString()),
            arrayOf(Mms.Addr.ADDRESS, Mms.Addr.TYPE), null, null, null)?.use { rows ->
            buildList<String> {
                while (size < MAX_PARTS && rows.moveToNext()) {
                    // Exclude Bcc and return only participant data presented for this exact message.
                    if (rows.getInt(1) !in VISIBLE_ADDRESS_TYPES) continue
                    val address = rows.getString(0)?.take(320)?.takeIf { it != "insert-address-token" }
                    if (!address.isNullOrBlank()) add(address)
                }
            }.distinct()
        } ?: error("Android could not return the participants for this MMS message.")
        checkAccess()
        val parts = resolver.query(Mms.Part.getPartUriForMessage(rowId.toString()),
            arrayOf(Mms.Part._ID, Mms.Part.CONTENT_TYPE, Mms.Part.TEXT),
            null, null, "${Mms.Part.SEQ}, ${Mms.Part._ID}")?.use { rows ->
            buildList<NativeMmsPartPreview> {
                while (size < MAX_PARTS && rows.moveToNext()) {
                    val type = rows.getString(1)?.takeIf(MIME_TYPE::matches) ?: continue
                    if (type.equals("application/smil", ignoreCase = true)) continue
                    val plainText = if (type.equals("text/plain", ignoreCase = true)) {
                        rows.getString(2)?.take(8_192)
                    } else null
                    add(NativeMmsPartPreview(rows.getLong(0), type, plainText))
                }
            }
        } ?: error("Android could not return the parts for this MMS message.")
        checkAccess()
        return NativeMmsDetail(subject, addresses, parts)
    }

    private fun checkAccess() {
        check(canRead() && smsRole.hasRole() &&
            app.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            "The authenticated Android MMS reader is unavailable."
        }
    }

    private companion object {
        const val MAX_PARTS = 32
        val VISIBLE_ADDRESS_TYPES = setOf(0x89, 0x97, 0x82) // From, To, Cc.
        val MIME_TYPE = Regex("[a-zA-Z0-9.+-]{1,40}/[a-zA-Z0-9.+-]{1,80}")
    }
}
