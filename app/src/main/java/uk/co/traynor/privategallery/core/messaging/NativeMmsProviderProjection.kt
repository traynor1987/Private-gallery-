package uk.co.traynor.privategallery.core.messaging

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Telephony.BaseMmsColumns as MmsColumns
import android.provider.Telephony.Mms
import android.provider.Telephony.Threads

internal enum class NativeMmsProjectionBox(val value: Int) {
    DRAFT(MmsColumns.MESSAGE_BOX_DRAFTS), INBOX(MmsColumns.MESSAGE_BOX_INBOX),
}

internal sealed interface NativeMmsProjection {
    data object Held : NativeMmsProjection
    class Published(val receipt: NativeMmsProjectionReceipt) : NativeMmsProjection
}

/** A verified provider publication is the only source of a carrier response candidate. */
internal class NativeMmsProjectionReceipt internal constructor(
    val providerRowId: Long,
    val subscriptionId: Int,
    private val stagedKey: String,
    private val noticeTransactionId: String,
    private val noticeLocation: String,
    private val retrieveTransactionId: String?,
    private val reviewedRetrieval: Boolean,
) {
    fun matchesNotice(key: String, notice: NativeMmsNotice): Boolean = key == stagedKey &&
        notice.transactionId == noticeTransactionId && notice.contentLocation.toASCIIString() == noticeLocation

    fun prepareCarrierResponse(): ByteArray? =
        if (reviewedRetrieval) retrieveTransactionId?.let(::encodeNativeMmsDeferredAcknowledgement)
        else encodeNativeMmsRetrievedResponse(noticeTransactionId)
    override fun toString() = "NativeMmsProjectionReceipt(redacted)"
}

/** Backend operations are deliberately separate so draft and publication recovery can be tested. */
internal interface NativeMmsProjectionProvider {
    fun findInbox(plan: NativeMmsProjectionPlan): List<Long>
    fun findDraft(plan: NativeMmsProjectionPlan): List<Long>
    fun sameBody(rowId: Long, plan: NativeMmsProjectionPlan, box: NativeMmsProjectionBox): Boolean
    fun createDraft(plan: NativeMmsProjectionPlan): Long
    fun deleteOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean
    fun populateDraft(rowId: Long, plan: NativeMmsProjectionPlan)
    fun publishOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean
}

private val projectionLock = Any()

internal fun projectNativeMms(
    plan: NativeMmsProjectionPlan,
    provider: NativeMmsProjectionProvider,
    canPublish: () -> Boolean,
): NativeMmsProjection = synchronized(projectionLock) {
    fun verified(rowId: Long): NativeMmsProjection {
        if (!provider.sameBody(rowId, plan, NativeMmsProjectionBox.INBOX) || !canPublish()) return NativeMmsProjection.Held
        return NativeMmsProjection.Published(NativeMmsProjectionReceipt(rowId, plan.subscriptionId,
            plan.stagedKey, plan.noticeTransactionId, plan.noticeLocation, plan.retrieveTransactionId, plan.reviewedRetrieval))
    }

    check(canPublish())
    val alreadyPublished = provider.findInbox(plan)
    if (alreadyPublished.isNotEmpty()) {
        return@synchronized alreadyPublished.singleOrNull()?.let(::verified) ?: NativeMmsProjection.Held
    }

    val drafts = provider.findDraft(plan)
    if (drafts.size > 1) return@synchronized NativeMmsProjection.Held
    var row = drafts.singleOrNull()
    if (row != null && !provider.sameBody(row, plan, NativeMmsProjectionBox.DRAFT)) {
        if (!provider.deleteOwnedDraft(row, plan)) return@synchronized NativeMmsProjection.Held
        row = null
    }
    if (row == null) {
        row = provider.createDraft(plan)
        provider.populateDraft(row, plan)
    }

    if (!provider.sameBody(row, plan, NativeMmsProjectionBox.DRAFT)) return@synchronized NativeMmsProjection.Held
    // A platform persisted row may have appeared while the carrier service was completing.
    if (provider.findInbox(plan).isNotEmpty()) return@synchronized NativeMmsProjection.Held
    check(canPublish())
    if (!provider.publishOwnedDraft(row, plan)) return@synchronized NativeMmsProjection.Held
    verified(row)
}

/** Runs off the main thread, with explicit permission to expose this one staged MMS to Android. */
internal class NativeMmsProviderProjection(context: Context, private val journal: NativeMmsInboxJournal) {
    private val app = context.applicationContext
    private val role = NativeSms(app)

    fun project(stagedKey: String, account: NativeMmsProjectionAccount,
                stillApproved: () -> Boolean): NativeMmsProjection {
        fun allowed(): Boolean = role.hasRole() &&
            app.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
            app.checkSelfPermission(Manifest.permission.RECEIVE_MMS) == PackageManager.PERMISSION_GRANTED &&
            role.activeSims().any { it.subscriptionId == account.subscriptionId } &&
            subscriptionAddressMatches(account) && stillApproved()
        if (!runCatching(::allowed).getOrDefault(false)) return NativeMmsProjection.Held
        return runCatching {
            val source = journal.readForProjection(stagedKey, account.subscriptionId, ::allowed)
                ?: return@runCatching NativeMmsProjection.Held
            source.use {
                val plan = planNativeMmsProjection(source, account) ?: return@use NativeMmsProjection.Held
                check(allowed())
                projectNativeMms(plan, AndroidNativeMmsProjectionProvider(app, ::allowed), ::allowed)
            }
        }.getOrDefault(NativeMmsProjection.Held)
    }

    private fun subscriptionAddressMatches(account: NativeMmsProjectionAccount): Boolean {
        val expected = account.ownLine ?: return true
        return role.ownLine(account.subscriptionId)?.let(::carrierAddress) == expected
    }
}

private class AndroidNativeMmsProjectionProvider(
    private val context: Context,
    private val allowed: () -> Boolean,
) : NativeMmsProjectionProvider {
    private val resolver: ContentResolver = context.contentResolver
    private var resolvedThreadId: Long? = null

    override fun findInbox(plan: NativeMmsProjectionPlan): List<Long> =
        selectIds(Mms.Inbox.CONTENT_URI, "${MmsColumns.SUBSCRIPTION_ID} = ? AND ${MmsColumns.MESSAGE_ID} = ?",
            arrayOf(plan.subscriptionId.toString(), plan.messageId))

    override fun findDraft(plan: NativeMmsProjectionPlan): List<Long> =
        selectIds(Mms.Draft.CONTENT_URI, draftSelection, draftArguments(plan))

    private fun selectIds(uri: Uri, selection: String, args: Array<String>): List<Long> {
        check(allowed())
        return checkNotNull(resolver.query(uri, arrayOf(Mms._ID), selection, args, null)).use { rows ->
            buildList<Long> {
                while (size < 2 && rows.moveToNext()) add(rows.getLong(0))
            }
        }
    }

    override fun createDraft(plan: NativeMmsProjectionPlan): Long {
        val thread = threadId(plan)
        check(allowed())
        val created = checkNotNull(resolver.insert(Mms.Draft.CONTENT_URI, ContentValues().apply {
            put(MmsColumns.MESSAGE_BOX, MmsColumns.MESSAGE_BOX_DRAFTS)
            put(MmsColumns.SUBSCRIPTION_ID, plan.subscriptionId)
            put(MmsColumns.THREAD_ID, thread)
            put(MmsColumns.DATE, plan.dateSeconds)
            put(MmsColumns.MESSAGE_TYPE, 0x84)
            put(MmsColumns.MESSAGE_ID, plan.messageId)
            put(MmsColumns.TRANSACTION_ID, plan.marker)
            put(MmsColumns.CONTENT_TYPE, plan.mediaType)
            put(MmsColumns.MESSAGE_SIZE, plan.pdu.size)
            put(MmsColumns.TEXT_ONLY, if (plan.parts.all { it.contentType == "text/plain" }) 1 else 0)
            plan.subject?.let { put(MmsColumns.SUBJECT, it); put(MmsColumns.SUBJECT_CHARSET, UTF8_CHARSET) }
        }))
        val row = requireUriId(created, setOf(listOf("drafts"), emptyList()))
        check(isOwnedDraft(row, plan))
        return row
    }

    override fun deleteOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
        check(allowed())
        return resolver.delete(messageUri(rowId), draftSelection, draftArguments(plan)) == 1
    }

    override fun populateDraft(rowId: Long, plan: NativeMmsProjectionPlan) {
        check(isOwnedDraft(rowId, plan))
        for (address in plan.addresses) {
            check(allowed())
            checkNotNull(resolver.insert(Mms.Addr.getAddrUriForMessage(rowId.toString()), ContentValues().apply {
                put(Mms.Addr.TYPE, address.role)
                put(Mms.Addr.ADDRESS, address.address)
                put(Mms.Addr.CHARSET, UTF8_CHARSET)
            }))
        }
        for (part in plan.parts) {
            check(allowed())
            val inserted = checkNotNull(resolver.insert(Mms.Part.getPartUriForMessage(rowId.toString()), ContentValues().apply {
                put(Mms.Part.SEQ, part.sequence)
                put(Mms.Part.CONTENT_TYPE, part.contentType)
                put(Mms.Part.NAME, part.name)
                put(Mms.Part.CONTENT_LOCATION, part.location)
                part.contentId?.let { put(Mms.Part.CONTENT_ID, it) }
                part.text?.let { put(Mms.Part.TEXT, it); put(Mms.Part.CHARSET, UTF8_CHARSET) }
            }))
            val partId = requireUriId(inserted, setOf(listOf("part")))
            if (part.text == null) {
                check(allowed())
                val opened = checkNotNull(resolver.openFileDescriptor(partUri(partId), "wt"))
                ParcelFileDescriptor.AutoCloseOutputStream(opened).use {
                    it.write(plan.pdu, part.bodyOffset, part.bodyLength)
                    it.fd.sync()
                }
            }
        }
    }

    override fun publishOwnedDraft(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
        check(allowed())
        return resolver.update(messageUri(rowId), ContentValues().apply {
            put(MmsColumns.MESSAGE_BOX, MmsColumns.MESSAGE_BOX_INBOX)
            put(MmsColumns.TRANSACTION_ID, plan.carrierTransactionId)
            put(MmsColumns.READ, 0)
            put(MmsColumns.SEEN, 0)
        }, draftSelection, draftArguments(plan)) == 1
    }

    override fun sameBody(rowId: Long, plan: NativeMmsProjectionPlan, box: NativeMmsProjectionBox): Boolean {
        val thread = threadId(plan)
        check(allowed())
        val exactHeader = checkNotNull(resolver.query(messageUri(rowId), arrayOf(
            MmsColumns.CREATOR, MmsColumns.SUBSCRIPTION_ID, MmsColumns.THREAD_ID, MmsColumns.MESSAGE_BOX,
            MmsColumns.MESSAGE_ID, MmsColumns.TRANSACTION_ID, MmsColumns.DATE, MmsColumns.MESSAGE_TYPE,
            MmsColumns.CONTENT_TYPE, MmsColumns.SUBJECT, MmsColumns.MESSAGE_SIZE,
        ), null, null, null)).use { row ->
            row.moveToFirst() && row.getString(0) == context.packageName && row.getInt(1) == plan.subscriptionId &&
                row.getLong(2) == thread && row.getInt(3) == box.value && row.getString(4) == plan.messageId &&
                row.getString(5) == (if (box == NativeMmsProjectionBox.DRAFT) plan.marker else plan.carrierTransactionId) &&
                row.getLong(6) == plan.dateSeconds && row.getInt(7) == 0x84 && row.getString(8) == plan.mediaType &&
                row.optionalText(9) == plan.subject && row.getInt(10) == plan.pdu.size && !row.moveToNext()
        }
        return exactHeader && sameAddresses(rowId, plan) && sameParts(rowId, plan) && allowed()
    }

    private fun sameAddresses(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
        check(allowed())
        return checkNotNull(resolver.query(Mms.Addr.getAddrUriForMessage(rowId.toString()),
            arrayOf(Mms.Addr.ADDRESS, Mms.Addr.TYPE, Mms.Addr.CHARSET), null, null, null)).use { rows ->
            val remaining = plan.addresses.toMutableList()
            while (rows.moveToNext()) {
                val value = rows.getString(0) ?: return@use false
                if (rows.getInt(2) != UTF8_CHARSET || !remaining.remove(NativeMmsProviderAddress(rows.getInt(1), value))) {
                    return@use false
                }
            }
            remaining.isEmpty()
        }
    }

    private fun sameParts(rowId: Long, plan: NativeMmsProjectionPlan): Boolean {
        check(allowed())
        val columns = arrayOf(Mms.Part._ID, Mms.Part.SEQ, Mms.Part.CONTENT_TYPE, Mms.Part.NAME,
            Mms.Part.CONTENT_ID, Mms.Part.CONTENT_LOCATION, Mms.Part.TEXT, Mms.Part.CHARSET)
        return checkNotNull(resolver.query(Mms.Part.getPartUriForMessage(rowId.toString()), columns,
            null, null, "${Mms.Part.SEQ} ASC")).use { rows ->
            for (part in plan.parts) {
                if (!rows.moveToNext() || rows.getInt(1) != part.sequence || rows.getString(2) != part.contentType ||
                    rows.getString(3) != part.name || rows.optionalText(4) != part.contentId ||
                    rows.getString(5) != part.location) return@use false
                val text = rows.optionalText(6)
                if (part.text == null) {
                    if (!text.isNullOrEmpty() || !sameBytes(rows.getLong(0), part, plan.pdu)) return@use false
                } else if (text != part.text || rows.getInt(7) != UTF8_CHARSET) return@use false
            }
            !rows.moveToNext()
        }
    }

    private fun sameBytes(partId: Long, part: NativeMmsProviderPart, expected: ByteArray): Boolean {
        check(allowed())
        val bytes = resolver.openInputStream(partUri(partId))?.use { it.readNBytes(part.bodyLength + 1) } ?: return false
        return try {
            bytes.size == part.bodyLength && bytes.indices.all { bytes[it] == expected[part.bodyOffset + it] }
        } finally {
            bytes.fill(0)
        }
    }

    private fun isOwnedDraft(row: Long, plan: NativeMmsProjectionPlan): Boolean =
        selectIds(messageUri(row), draftSelection, draftArguments(plan)).singleOrNull() == row

    private fun threadId(plan: NativeMmsProjectionPlan): Long = resolvedThreadId ?: run {
        check(allowed())
        Threads.getOrCreateThreadId(context, plan.participants).also { resolvedThreadId = it }
    }

    private fun draftArguments(plan: NativeMmsProjectionPlan) = arrayOf(plan.marker, context.packageName,
        plan.subscriptionId.toString(), MmsColumns.MESSAGE_BOX_DRAFTS.toString(), plan.messageId)

    private fun messageUri(row: Long): Uri = ContentUris.withAppendedId(Mms.CONTENT_URI, row.also { require(it > 0) })
    private fun partUri(row: Long): Uri = ContentUris.withAppendedId(Mms.Part.CONTENT_URI, row.also { require(it > 0) })

    private fun Cursor.optionalText(column: Int): String? = if (isNull(column)) null else getString(column)

    private fun requireUriId(uri: Uri, allowedPrefixes: Set<List<String>>): Long {
        require(uri.scheme == "content" && uri.authority == Mms.CONTENT_URI.authority &&
            uri.pathSegments.dropLast(1) in allowedPrefixes && uri.query == null && uri.fragment == null)
        return ContentUris.parseId(uri).also { require(it > 0) }
    }

    private companion object {
        const val UTF8_CHARSET = 106
        val draftSelection = "${MmsColumns.TRANSACTION_ID} = ? AND ${MmsColumns.CREATOR} = ? AND " +
            "${MmsColumns.SUBSCRIPTION_ID} = ? AND ${MmsColumns.MESSAGE_BOX} = ? AND ${MmsColumns.MESSAGE_ID} = ?"
    }
}
