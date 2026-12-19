package uk.co.traynor.privategallery.core.vault

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import uk.co.traynor.privategallery.core.crypto.VaultCipher

data class StoredPayload(
    val id: String,
    val file: File,
    val plaintextSize: Long,
    val plaintextSha256: ByteArray,
    val nonce: ByteArray,
)

/**
 * App-private encrypted payload storage.  Staging files contain ciphertext
 * only; a payload is promoted only after an authenticated decrypt/read-back
 * reproduces the original size and digest.
 */
class EncryptedPayloadStore(
    private val root: File,
    private val cipher: VaultCipher = VaultCipher,
    private val syncOutput: (FileOutputStream) -> Unit = { it.fd.sync() },
) {
    private val payloads = File(root, "payloads")
    private val staging = File(root, "staging")

    // Keep the original JVM signature/default bridge for already-installed instrumentation callers.
    fun writeAndVerify(id: String, source: InputStream, key: ByteArray, chunkedVideo: Boolean = false): StoredPayload =
        writeAndVerify(id,source,key,chunkedVideo){false}

    fun writeAndVerify(id:String,source:InputStream,key:ByteArray,chunkedVideo:Boolean,cancelled:()->Boolean):StoredPayload =
        writeVerifiedPayload(id, source, key, chunkedVideo, replaceUnindexed = false, cancelled = cancelled)

    /** Caller has authenticated the vault index and holds the metadata lock for this exact unindexed ID. */
    internal fun recoverUnindexedEvidence(id: String, source: InputStream, key: ByteArray,
        cancelled: () -> Boolean): StoredPayload =
        writeVerifiedPayload(id, source, key, chunkedVideo = false, replaceUnindexed = true, cancelled = cancelled)

    private fun writeVerifiedPayload(id: String, source: InputStream, key: ByteArray, chunkedVideo: Boolean,
        replaceUnindexed: Boolean, cancelled: () -> Boolean): StoredPayload {
        require(ID_PATTERN.matches(id)) { "Invalid vault item id" }
        require(key.size == 32) { "Vault key must be 256 bits" }
        if (chunkedVideo) return source.use { ChunkedVaultVideoStore.writeAndVerify(id, it, key, root, null, cancelled) }
        payloads.mkdirs()
        staging.mkdirs()
        val temporary = File(staging, "$id.part")
        val destination = File(payloads, "$id.vault")
        check(replaceUnindexed || !destination.exists()) { "Vault payload already exists" }
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        var nonce: ByteArray? = null

        try {
            FileOutputStream(temporary).use { output ->
                CountingDigestInputStream(source, digest).use { input ->
                    // Android AEAD providers may buffer encryption as well as decryption.
                    // Lightweight GCM preserves the V1 ciphertext/tag format with bounded memory.
                    val generatedNonce = ByteArray(12).also(java.security.SecureRandom()::nextBytes)
                    val gcm = org.bouncycastle.crypto.modes.GCMBlockCipher(org.bouncycastle.crypto.engines.AESEngine())
                    gcm.init(true, org.bouncycastle.crypto.params.AEADParameters(
                        org.bouncycastle.crypto.params.KeyParameter(key), 128, generatedNonce, id.encodeToByteArray()))
                    val buffer = ByteArray(64 * 1024)
                    try {
                        val nonClosing = object : java.io.FilterOutputStream(output) {
                            override fun write(b:ByteArray, off:Int, len:Int) = out.write(b,off,len)
                            override fun close() = flush()
                        }
                        org.bouncycastle.crypto.io.CipherOutputStream(nonClosing,gcm).use { encrypted ->
                            while(true) {
                                check(!cancelled()) {"Encryption revoked"}
                                val count=input.read(buffer)
                                check(!cancelled()) {"Encryption revoked"}
                                if(count<0)break
                                check(count>0)
                                encrypted.write(buffer,0,count)
                            }
                        }
                    } finally {buffer.fill(0)}
                    size = input.count
                    nonce = generatedNonce
                }
                syncOutput(output)
            }
            val stored = StoredPayload(id, temporary, size, digest.digest(), checkNotNull(nonce))
            check(verify(stored, key, cancelled)) { "Encrypted payload verification failed" }
            check(!cancelled()) {"Payload promotion revoked"}
            check(temporary.renameTo(destination)) { "Unable to promote verified vault payload" }
            return stored.copy(file = destination)
        } catch (failure: Throwable) {
            temporary.delete()
            throw failure
        }
    }

    fun verify(stored: StoredPayload, key: ByteArray, cancelled:()->Boolean={false}): Boolean {
        if (key.size != 32 || cancelled()) return false
        return try {
        if (ChunkedVaultVideoStore.isChunked(stored.file)) ChunkedVaultVideoStore.open(stored, key).use { it.verifyAll(cancelled) }
        else {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val gcm = org.bouncycastle.crypto.modes.GCMBlockCipher(org.bouncycastle.crypto.engines.AESEngine())
        gcm.init(false, org.bouncycastle.crypto.params.AEADParameters(
            org.bouncycastle.crypto.params.KeyParameter(key), 128, stored.nonce, stored.id.encodeToByteArray()))
        val buffer = ByteArray(64 * 1024)
        try {
            FileInputStream(stored.file).use { encrypted ->
                org.bouncycastle.crypto.io.CipherInputStream(encrypted, gcm, buffer.size).use { plain ->
                    while (true) {
                        check(!cancelled()) {"Verification revoked"}
                        val count = plain.read(buffer)
                        if (count < 0) break // EOF authenticates the complete legacy GCM message.
                        check(count > 0)
                        size += count
                        check(size <= stored.plaintextSize)
                        digest.update(buffer, 0, count)
                    }
                }
            }
        } finally { buffer.fill(0) }
        !cancelled() && size == stored.plaintextSize && digest.digest().contentEquals(stored.plaintextSha256)
        }
    } catch (_: Throwable) {
        false
    }
    }

    /** Re-encrypt a legacy video through a bounded pipe; no plaintext file is ever created. */
    fun migrateLegacyVideo(stored: StoredPayload, key: ByteArray, isCancelled: () -> Boolean): StoredPayload {
        if (ChunkedVaultVideoStore.isChunked(stored.file)) return stored
        val migration = File(root, "video-migration-${stored.id}")
        check(!migration.exists()) { "Interrupted video migration needs reconciliation" }
        val input = java.io.PipedInputStream(64 * 1024)
        val output = java.io.PipedOutputStream(input)
        val producerFailure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val producer = Thread({
            try {
                FileInputStream(stored.file).use { encrypted ->
                    output.use { plain ->
                        cipher.decrypt(encrypted, object : OutputStream() {
                            override fun write(value: Int) { if (isCancelled()) throw java.io.IOException("Video migration cancelled"); plain.write(value) }
                            override fun write(bytes: ByteArray, off: Int, len: Int) {
                                if (isCancelled()) throw java.io.IOException("Video migration cancelled")
                                plain.write(bytes, off, len)
                            }
                        }, key, stored.id.encodeToByteArray(), uk.co.traynor.privategallery.core.crypto.EncryptionHeader(stored.nonce))
                    }
                }
            } catch (failure: Throwable) { producerFailure.set(failure); runCatching { output.close() } }
        }, "Vault-video-migration").apply { start() }
        try {
            val migrated = input.use { ChunkedVaultVideoStore.writeAndVerify(stored.id, it, key, migration, stored.nonce) }
            producer.join()
            producerFailure.get()?.let { throw java.io.IOException("Legacy video authentication failed", it) }
            check(!isCancelled() && migrated.plaintextSize == stored.plaintextSize &&
                MessageDigest.isEqual(migrated.plaintextSha256, stored.plaintextSha256)) { "Video migration verification failed" }
            val retired = File(stored.file.parentFile, "${stored.id}.legacy")
            check(!retired.exists() && stored.file.renameTo(retired)) { "Unable to stage legacy video" }
            try {
                check(migrated.file.renameTo(stored.file)) { "Unable to install chunked video" }
                check(verify(stored, key)) { "Chunked video authentication failed" }
                retired.delete()
            } catch (failure: Throwable) {
                stored.file.delete()
                check(retired.renameTo(stored.file)) { "Unable to restore legacy video" }
                throw failure
            }
            return stored
        } finally {
            runCatching { input.close(); output.close() }
            producer.join()
            migration.deleteRecursively()
        }
    }

    fun reconcileVideoMigrations(indexed: List<VaultItem>, key: ByteArray) {
        val byId = indexed.associateBy { it.id }
        payloads.listFiles()?.filter { it.name.endsWith(".legacy") }?.forEach { old ->
            val id = old.name.removeSuffix(".legacy")
            val current = File(payloads, "$id.vault")
            val item = byId[id]
            val stored = item?.let { StoredPayload(id, current, it.plaintextSize, it.plaintextSha256, it.payloadNonce) }
            if (stored != null && current.exists() && verify(stored, key)) old.delete()
            else {
                current.delete()
                if (item != null) check(old.renameTo(current)) { "Unable to recover legacy video" } else old.delete()
            }
        }
        root.listFiles()?.filter { it.name.startsWith("video-migration-") }?.forEach { it.deleteRecursively() }
    }

    fun decryptToBytes(stored: StoredPayload, key: ByteArray, isCancelled: () -> Boolean = { false }): ByteArray =
        decryptToBoundedBytes(stored, key, Int.MAX_VALUE, isCancelled)

    fun decryptWithProgress(stored: StoredPayload, key: ByteArray, isCancelled: () -> Boolean, onProgress: (Int) -> Unit): ByteArray =
        decryptExactly(stored, key, Int.MAX_VALUE, isCancelled, onProgress)

    /** One exact-size plaintext buffer; never publish it before GCM authentication succeeds. */
    fun decryptToBoundedBytes(stored: StoredPayload, key: ByteArray, maxBytes: Int, isCancelled: () -> Boolean): ByteArray =
        decryptExactly(stored, key, maxBytes, isCancelled) {}

    /** Authentication and digest must complete before this app-private file is handed to a chooser. */
    fun decryptToVerifiedFile(stored: StoredPayload, key: ByteArray, destination: File, maxBytes: Long, isCancelled: () -> Boolean) {
        require(stored.plaintextSize in 0..maxBytes) { "Upload exceeds the size limit" }
        check(!destination.exists()) { "Upload copy already exists" }
        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L
        try {
            FileInputStream(stored.file).use { encrypted ->
                FileOutputStream(destination).use { file ->
                    val sink = object : OutputStream() {
                        override fun write(value: Int) { write(byteArrayOf(value.toByte()), 0, 1) }
                        override fun write(bytes: ByteArray, offset: Int, length: Int) {
                            if (isCancelled()) throw java.io.IOException("Upload cancelled")
                            written += length
                            if (written > maxBytes) throw java.io.IOException("Upload exceeds size limit")
                            digest.update(bytes, offset, length)
                            file.write(bytes, offset, length)
                        }
                    }
                    val input = object : java.io.FilterInputStream(encrypted) {
                        override fun read(): Int { if (isCancelled()) throw java.io.IOException("Upload cancelled"); return `in`.read() }
                        override fun read(b: ByteArray, off: Int, len: Int): Int { if (isCancelled()) throw java.io.IOException("Upload cancelled"); return `in`.read(b, off, len) }
                    }
                    if (ChunkedVaultVideoStore.isChunked(stored.file)) {
                        ChunkedVaultVideoStore.open(stored, key).use { reader ->
                            val buffer = ByteArray(64 * 1024)
                            var position = 0L
                            while (position < reader.size) {
                                val count = reader.readAt(position, buffer, 0, buffer.size)
                                check(count > 0)
                                sink.write(buffer, 0, count)
                                position += count
                            }
                            buffer.fill(0)
                        }
                    } else cipher.decrypt(input, sink, key, stored.id.encodeToByteArray(), uk.co.traynor.privategallery.core.crypto.EncryptionHeader(stored.nonce))
                    file.fd.sync()
                }
            }
            if (isCancelled() || written != stored.plaintextSize || !digest.digest().contentEquals(stored.plaintextSha256))
                throw java.io.IOException("Upload verification failed")
        } catch (failure: Throwable) { destination.delete(); throw failure }
    }

    private fun decryptExactly(stored: StoredPayload, key: ByteArray, maxBytes: Int, isCancelled: () -> Boolean, onProgress: (Int) -> Unit): ByteArray {
        require(stored.plaintextSize in 0..maxBytes.toLong()) { "Media exceeds the in-memory size limit" }
        if (isCancelled()) throw java.io.IOException("Media read cancelled")
        if (ChunkedVaultVideoStore.isChunked(stored.file)) {
            val plain = ByteArray(stored.plaintextSize.toInt())
            try {
                ChunkedVaultVideoStore.open(stored, key).use { reader ->
                    var position = 0
                    while (position < plain.size) {
                        if (isCancelled()) throw java.io.IOException("Media read cancelled")
                        val count = reader.readAt(position.toLong(), plain, position, minOf(64 * 1024, plain.size - position))
                        check(count > 0)
                        position += count
                        onProgress((position.toLong() * 100 / plain.size).toInt())
                    }
                }
                check(MessageDigest.getInstance("SHA-256").digest(plain).contentEquals(stored.plaintextSha256))
                return plain
            } catch (failure: Throwable) { plain.fill(0); throw failure }
        }
        val plain = ByteArray(stored.plaintextSize.toInt())
        var position = 0
        var consumed = 0L
        var reported = -1
        val encryptedSize = stored.file.length().coerceAtLeast(1)
        fun report(value: Int) { if (value != reported) { reported = value; onProgress(value) } }
        try {
            report(0)
            FileInputStream(stored.file).use { encrypted ->
                val sink = object : OutputStream() {
                    override fun write(value: Int) { write(byteArrayOf(value.toByte()), 0, 1) }
                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        if (isCancelled()) throw java.io.IOException("Media read cancelled")
                        if (position.toLong() + length > plain.size) throw java.io.IOException("Invalid media length")
                        buffer.copyInto(plain, position, offset, offset + length); position += length
                    }
                }
                val cancellable = object : java.io.FilterInputStream(encrypted) {
                    private fun checkActive() { if (isCancelled()) throw java.io.IOException("Media read cancelled") }
                    override fun read(): Int {
                        checkActive()
                        return `in`.read().also { if (it >= 0) { consumed++; report((consumed * 100 / encryptedSize).toInt().coerceIn(0, 99)) } }
                    }
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        checkActive()
                        return `in`.read(buffer, offset, length).also { if (it > 0) {
                            consumed += it
                            report((consumed * 100 / encryptedSize).toInt().coerceIn(0, 99))
                        } }
                    }
                }
                cipher.decrypt(cancellable, sink, key, stored.id.encodeToByteArray(), uk.co.traynor.privategallery.core.crypto.EncryptionHeader(stored.nonce))
            }
            if (isCancelled()) throw java.io.IOException("Media read cancelled")
            check(position == plain.size) { "Incomplete media" }
            report(100)
            return plain
        } catch (failure: Throwable) { plain.fill(0); throw failure }
    }

    /** Atomically moves a ciphertext out of its live name before index mutation. */
    fun retireForDeletion(id: String): File {
        require(ID_PATTERN.matches(id)) { "Invalid vault item id" }
        val source = File(payloads, "$id.vault")
        val retired = File(payloads, "$id.deleting")
        check(source.exists()) { "Vault payload is missing" }
        check(!retired.exists()) { "Vault deletion is already in progress" }
        check(source.renameTo(retired)) { "Unable to stage encrypted vault payload for deletion" }
        return retired
    }

    fun restoreRetiredPayload(id: String): Boolean {
        val retired = File(payloads, "$id.deleting")
        if (!retired.exists()) return true
        val source = File(payloads, "$id.vault")
        return !source.exists() && retired.renameTo(source)
    }

    /** Removes only incomplete ciphertext staging files; it never touches sources. */
    fun reconcileInterruptedWrites() {
        staging.listFiles()?.filter { it.isFile && it.name.endsWith(".part") }?.forEach { it.delete() }
    }

    /**
     * A retained index record wins over a staged deletion. If the index was
     * committed without the record, a leftover ciphertext is safe to remove.
     */
    fun reconcileInterruptedDeletes(indexedIds: Set<String>) {
        payloads.listFiles()?.filter { it.isFile && it.name.endsWith(".deleting") }?.forEach { retired ->
            val id = retired.name.removeSuffix(".deleting")
            if (id in indexedIds) restoreRetiredPayload(id) else retired.delete()
        }
    }

    private class CountingDigestInputStream(input: InputStream, digest: MessageDigest) :
        java.security.DigestInputStream(input, digest) {
        var count = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) count++ }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) count += it }
    }

    private class DigestOutputStream(
        private val digest: MessageDigest,
        private val onBytes: (Long) -> Unit,
    ) : OutputStream() {
        override fun write(value: Int) {
            digest.update(value.toByte())
            onBytes(1)
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            digest.update(buffer, offset, length)
            onBytes(length.toLong())
        }
    }

    private companion object {
        val ID_PATTERN = Regex("[A-Za-z0-9-]{1,120}")
    }
}
