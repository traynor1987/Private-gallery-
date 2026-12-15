package uk.co.traynor.privategallery.core.messaging

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal enum class NativeMmsDirection(val segment: String, val mode: String) {
    SEND("send", "r"), DOWNLOAD("download", "w"),
}

/**
 * Carrier-only, descriptor-based PDU staging. No private MMS content is written to app storage.
 * Each narrowly granted URI lives in memory and can be opened once, in its assigned direction.
 */
internal object NativeMmsStaging {
    private val entries = mutableMapOf<Uri, Lease>()
    private val guard = Any()
    private val expiry = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    private val transfers = Executors.newFixedThreadPool(2)

    fun send(context: Context, payload: ByteArray, allowed: () -> Boolean): Lease =
        create(context, NativeMmsDirection.SEND, payload.size, payload, allowed)

    fun download(context: Context, maxBytes: Int, allowed: () -> Boolean): Lease =
        create(context, NativeMmsDirection.DOWNLOAD, maxBytes, null, allowed)

    private fun create(
        context: Context,
        direction: NativeMmsDirection,
        maximum: Int,
        payload: ByteArray?,
        allowed: () -> Boolean,
    ): Lease = synchronized(guard) {
        require(maximum in 1..MAX_NATIVE_MMS_PDU_BYTES)
        check(entries.size < 2 && allowed()) { "Native MMS staging is unavailable." }
        val uri = Uri.Builder().scheme("content").authority("${context.packageName}.native-mms")
            .appendPath(direction.segment).appendPath(UUID.randomUUID().toString()).build()
        Lease(uri, direction, maximum, payload, allowed).also { lease ->
            entries[uri] = lease
            lease.expiryTask = expiry.schedule({ lease.close() }, LEASE_MINUTES, TimeUnit.MINUTES)
        }
    }

    fun open(uri: Uri, mode: String): ParcelFileDescriptor {
        val lease = synchronized(guard) { entries[uri] } ?: throw FileNotFoundException("MMS lease unavailable")
        return lease.open(mode)
    }

    internal class Lease internal constructor(
        val uri: Uri,
        private val direction: NativeMmsDirection,
        private val maximum: Int,
        private val outgoing: ByteArray?,
        private val allowed: () -> Boolean,
    ) : AutoCloseable {
        private val expiresAt = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(LEASE_MINUTES)
        private val open = AtomicBoolean(true)
        private val claimed = AtomicBoolean()
        private val downloadReady = CompletableFuture<Unit>()
        private val dataLock = Any()
        private var downloaded: ByteArray? = null
        private var localEnd: ParcelFileDescriptor? = null
        internal var expiryTask: ScheduledFuture<*>? = null

        private fun permitted(): Boolean = allowed() && SystemClock.elapsedRealtime() < expiresAt && open.get()

        fun open(mode: String): ParcelFileDescriptor {
            val correctMode = mode == direction.mode || (direction == NativeMmsDirection.DOWNLOAD && mode == "wt")
            if (!correctMode || !permitted() || !claimed.compareAndSet(false, true)) {
                throw FileNotFoundException("MMS lease unavailable")
            }
            val (reader, writer) = ParcelFileDescriptor.createReliablePipe()
            val incoming = direction == NativeMmsDirection.DOWNLOAD
            val worker = if (incoming) reader else writer
            synchronized(dataLock) {
                if (!open.get()) {
                    reader.close()
                    writer.close()
                    throw FileNotFoundException("MMS lease unavailable")
                }
                localEnd = worker
            }
            transfers.execute {
                try {
                    if (incoming) collect(worker) else stream(worker)
                } catch (failure: Exception) {
                    downloadReady.completeExceptionally(failure)
                    runCatching { worker.closeWithError("MMS transfer interrupted") }
                    close()
                } finally {
                    synchronized(dataLock) { localEnd = null }
                }
            }
            return if (incoming) writer else reader
        }

        private fun stream(descriptor: ParcelFileDescriptor) {
            val source = checkNotNull(outgoing)
            val output = ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
            try {
                for (index in source.indices step CHUNK_BYTES) {
                    val end = minOf(source.size, index + CHUNK_BYTES)
                    val chunk = synchronized(dataLock) {
                        check(permitted())
                        source.copyOfRange(index, end)
                    }
                    try {
                        check(permitted())
                        output.write(chunk)
                    } finally {
                        chunk.fill(0)
                    }
                }
            } catch (failure: Exception) {
                runCatching { descriptor.closeWithError("MMS transfer interrupted") }
                throw failure
            } finally {
                output.close()
            }
            close()
        }

        private fun collect(descriptor: ParcelFileDescriptor) {
            val buffer = ByteArray(maximum + 1)
            try {
                val length = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                    var count = 0
                    while (count < buffer.size) {
                        check(permitted())
                        val read = input.read(buffer, count, minOf(CHUNK_BYTES, buffer.size - count))
                        if (read < 0) break
                        check(read > 0)
                        count += read
                    }
                    descriptor.checkError()
                    count
                }
                require(length in 1..maximum)
                synchronized(dataLock) {
                    check(permitted())
                    downloaded = buffer.copyOf(length)
                    downloadReady.complete(Unit)
                }
            } finally {
                buffer.fill(0)
            }
        }

        /** The caller may consume a successful result off the main thread exactly once, then wipe it. */
        fun takeDownload(): ByteArray {
            check(direction == NativeMmsDirection.DOWNLOAD && permitted())
            downloadReady.get(5, TimeUnit.SECONDS)
            val data = synchronized(dataLock) {
                check(permitted())
                checkNotNull(downloaded).also { downloaded = null }
            }
            close()
            if (!allowed()) {
                data.fill(0)
                error("MMS download authority changed.")
            }
            return data
        }

        override fun close() {
            if (!open.compareAndSet(true, false)) return
            synchronized(guard) {
                entries.remove(uri)
                expiryTask?.cancel(false)
                expiryTask = null
            }
            synchronized(dataLock) {
                outgoing?.fill(0)
                downloaded?.fill(0)
                downloaded = null
                localEnd?.let { runCatching { it.closeWithError("MMS lease closed") } }
                localEnd = null
                downloadReady.cancel(false)
            }
        }
    }

    private const val CHUNK_BYTES = 16_384
    private const val LEASE_MINUTES = 3L
}

/** Registration is disabled while the product has no durable inbound default-role pipeline. */
class NativeMmsPduProvider : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = NativeMmsStaging.open(uri, mode)
    override fun getType(uri: Uri): String = "application/vnd.wap.mms-message"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
