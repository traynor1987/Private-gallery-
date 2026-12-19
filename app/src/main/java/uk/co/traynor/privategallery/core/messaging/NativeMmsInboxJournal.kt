package uk.co.traynor.privategallery.core.messaging

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.StandardOpenOption.CREATE
import java.security.DigestOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class NativeMmsInboxKeyset(val identity: SecretKey, val archive: SecretKey)

internal enum class NativeMmsStageStatus { STORED, DUPLICATE, CONFLICT_HELD, UNSUPPORTED_HELD }

internal data class NativeMmsPendingRecord(val key: String, val status: NativeMmsStageStatus)

internal class NativeMmsProjectionSource(
    val key: String,
    val subscriptionId: Int,
    val noticeTransactionId: String,
    val pdu: ByteArray,
    val noticeLocation: String,
) : AutoCloseable {
    override fun close() = pdu.fill(0)
    override fun toString() = "NativeMmsProjectionSource(redacted)"
}

internal sealed interface NativeMmsIntake {
    data class Staged(val key: String, val status: NativeMmsStageStatus,
                      val retainedStatus: NativeMmsStageStatus = status) : NativeMmsIntake
    data class CarrierRejected(val status: Int) : NativeMmsIntake
    data class PlatformRejected(val resultCode: Int) : NativeMmsIntake
    data object Invalid : NativeMmsIntake
}

/**
 * Process-recoverable protected intake for a completed Android carrier download. The exact PDU
 * remains encrypted until a later authenticated provider projection can commit it. Header
 * filenames and locations are untrusted display metadata, never filesystem destinations.
 */
internal class NativeMmsInboxJournal(
    private val root: File,
    private val keys: (create: Boolean) -> NativeMmsInboxKeyset,
) {
    constructor(context: Context) : this(
        File(context.applicationContext.noBackupFilesDir, "carrier-mms-inbox-v1"),
        { create -> mmsDeviceKeys("nova-native-mms", create) },
    )

    fun retain(
        subscriptionId: Int,
        notice: NativeMmsNotice,
        pdu: ByteArray,
        canRetain: () -> Boolean,
    ): NativeMmsIntake {
        require(subscriptionId in 0 until Int.MAX_VALUE)
        if (pdu.size !in 3..MAX_NATIVE_MMS_PDU_BYTES || pdu[0] != 0x8c.toByte() || pdu[1] != 0x84.toByte()) {
            return NativeMmsIntake.Invalid
        }
        val retrieval = decodeNativeMmsRetrieve(pdu, MAX_NATIVE_MMS_PDU_BYTES)
        if (retrieval is NativeMmsRetrieve.CarrierFailure) return NativeMmsIntake.CarrierRejected(retrieval.status)
        val message = retrieval as? NativeMmsRetrieve.Message
        val fingerprint = bodyFingerprint(message, pdu)
        return locked(create = true, canRetain) {
            val material = keys(entries().isEmpty())
            val route = nativeMmsIdentity(material.identity) {
                writeUTF("carrier-mms-message-v1")
                writeInt(subscriptionId)
                writeUTF(notice.contentLocation.scheme.lowercase(Locale.ROOT))
                writeUTF(notice.contentLocation.host.lowercase(Locale.ROOT))
                writeInt(carrierPort(notice))
                if (message == null) {
                    writeUTF(notice.transactionId)
                    writeUTF(notice.contentLocation.toASCIIString())
                    write(fingerprint)
                } else {
                    writeUTF(message.messageId)
                    writeRecipients(message.recipients)
                }
            }
            val first = recordFile(route)
            val existing = first.isFile
            val firstMatch = if (existing) matchingStatus(first, route, material.archive, fingerprint, subscriptionId) else null
            if (firstMatch != null) {
                check(canRetain())
                NativeMmsIntake.Staged(route, NativeMmsStageStatus.DUPLICATE, firstMatch)
            } else {
                val key = if (existing) nativeMmsIdentity(material.identity) {
                    writeUTF("carrier-mms-conflict-v1")
                    writeUTF(route)
                    write(fingerprint)
                } else route
                val target = recordFile(key)
                if (existing && target.isFile) {
                    val retained = checkNotNull(matchingStatus(target, key, material.archive, fingerprint, subscriptionId))
                    check(canRetain())
                    NativeMmsIntake.Staged(key, NativeMmsStageStatus.DUPLICATE, retained)
                } else {
                    val result = when {
                        message == null -> NativeMmsStageStatus.UNSUPPORTED_HELD
                        existing -> NativeMmsStageStatus.CONFLICT_HELD
                        else -> NativeMmsStageStatus.STORED
                    }
                    val record = pack(subscriptionId, notice, result, fingerprint, pdu)
                    try {
                        store(target, key, material.archive, record, canRetain)
                    } finally {
                        record.fill(0)
                    }
                    NativeMmsIntake.Staged(key, result)
                }
            }
        }
    }

    fun pending(subscriptionId: Int, canRead: () -> Boolean): List<NativeMmsPendingRecord> {
        require(subscriptionId in 0 until Int.MAX_VALUE)
        check(canRead())
        if (!root.isDirectory) return emptyList()
        return locked(create = false, canRead) {
            val files = entries().sortedBy { it.name }
            if (files.isEmpty()) return@locked emptyList()
            val archiveKey = keys(false).archive
            val result = files.mapNotNull { file ->
                check(canRead())
                val key = file.nameWithoutExtension
                val data = decrypt(file, key, archiveKey)
                try {
                    unpack(data).takeIf { it.subId == subscriptionId }?.let { NativeMmsPendingRecord(key, it.status) }
                } finally {
                    data.fill(0)
                }
            }
            check(canRead())
            result
        }
    }

    fun retainedForClaim(claim: NativeMmsNoticeClaim, canRead: () -> Boolean): NativeMmsIntake.Staged? {
        check(canRead())
        if (!root.isDirectory) return null
        return locked(create = false, canRead) {
            val files = entries()
            if (files.isEmpty()) return@locked null
            val archiveKey = keys(false).archive
            val matched = files.mapNotNull { file ->
                check(canRead())
                val key = file.nameWithoutExtension
                val record = decrypt(file, key, archiveKey)
                try {
                    val snapshot = unpack(record)
                    if (snapshot.subId == claim.subscriptionId && snapshot.noticeTransaction == claim.notice.transactionId &&
                        snapshot.noticeLocation == claim.notice.contentLocation.toASCIIString()) {
                        NativeMmsIntake.Staged(key, NativeMmsStageStatus.DUPLICATE, snapshot.status)
                    } else null
                } finally {
                    record.fill(0)
                }
            }
            check(canRead())
            matched.singleOrNull()
        }
    }

    /** Callers own and must wipe the returned PDU. Information from another SIM is unavailable. */
    fun read(stagedKey: String, subscriptionId: Int, canRead: () -> Boolean): ByteArray? {
        require(subscriptionId in 0 until Int.MAX_VALUE)
        val file = recordFile(stagedKey)
        check(canRead())
        if (!root.isDirectory) return null
        return locked(create = false, canRead) {
            if (!file.isFile) null else {
                val record = decrypt(file, stagedKey, keys(false).archive)
                try {
                    val snapshot = unpack(record)
                    if (snapshot.subId != subscriptionId) null else {
                        check(canRead())
                        record.copyOfRange(snapshot.pduStart, record.size).also { data ->
                            if (!canRead()) {
                                data.fill(0)
                                error("MMS access changed.")
                            }
                        }
                    }
                } finally {
                    record.fill(0)
                }
            }
        }
    }

    fun readForProjection(stagedKey: String, subscriptionId: Int, canRead: () -> Boolean): NativeMmsProjectionSource? {
        require(subscriptionId in 0 until Int.MAX_VALUE)
        val file = recordFile(stagedKey)
        check(canRead())
        if (!root.isDirectory) return null
        return locked(create = false, canRead) {
            if (!file.isFile) return@locked null
            val record = decrypt(file, stagedKey, keys(false).archive)
            try {
                val snapshot = unpack(record)
                if (snapshot.subId != subscriptionId || snapshot.status != NativeMmsStageStatus.STORED) return@locked null
                check(canRead())
                NativeMmsProjectionSource(stagedKey, subscriptionId, snapshot.noticeTransaction,
                    record.copyOfRange(snapshot.pduStart, record.size), snapshot.noticeLocation).also {
                    if (!canRead()) {
                        it.close()
                        error("MMS projection authority changed.")
                    }
                }
            } finally {
                record.fill(0)
            }
        }
    }

    private fun matchingStatus(file: File, key: String, cipherKey: SecretKey, fingerprint: ByteArray,
                               subId: Int): NativeMmsStageStatus? {
        val data = decrypt(file, key, cipherKey)
        try {
            val stored = unpack(data)
            check(stored.subId == subId)
            return stored.status.takeIf { MessageDigest.isEqual(stored.fingerprint, fingerprint) }
        } finally {
            data.fill(0)
        }
    }

    private fun store(file: File, key: String, cipherKey: SecretKey, record: ByteArray, canRetain: () -> Boolean) {
        val present = entries()
        check(present.size < MAX_MESSAGES && present.sumOf(File::length) + record.size + SEALED_OVERHEAD <= MAX_DISK_BYTES) {
            "MMS intake is full."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, cipherKey)
        check(cipher.iv.size == IV_LENGTH)
        cipher.updateAAD(key.encodeToByteArray())
        val encrypted = cipher.doFinal(record)
        val temporary = File(root, "$key.pending")
        Files.createFile(temporary.toPath())
        try {
            FileOutputStream(temporary).use { output ->
                output.write(cipher.iv)
                output.write(encrypted)
                output.fd.sync()
            }
            check(canRetain() && !file.exists())
            Files.move(temporary.toPath(), file.toPath(), ATOMIC_MOVE)
            syncDirectory(root)
            val verified = decrypt(file, key, cipherKey)
            try {
                check(MessageDigest.isEqual(record, verified))
            } finally {
                verified.fill(0)
            }
            check(canRetain())
        } finally {
            temporary.delete()
            encrypted.fill(0)
        }
    }

    private fun decrypt(file: File, key: String, cipherKey: SecretKey): ByteArray {
        check(!Files.isSymbolicLink(file.toPath()))
        val sealed = file.inputStream().use { it.readNBytes(MAX_RECORD_BYTES + SEALED_OVERHEAD + 1) }
        try {
            require(sealed.size in (SEALED_OVERHEAD + 1)..(MAX_RECORD_BYTES + SEALED_OVERHEAD))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, cipherKey, GCMParameterSpec(128, sealed, 0, IV_LENGTH))
            cipher.updateAAD(key.encodeToByteArray())
            return cipher.doFinal(sealed, IV_LENGTH, sealed.size - IV_LENGTH)
        } finally {
            sealed.fill(0)
        }
    }

    private fun entries(): List<File> = checkNotNull(root.listFiles())
        .filter { RECORD_NAME.matches(it.name) }

    private fun recordFile(key: String): File {
        require(KEY_NAME.matches(key))
        return File(root, "$key.enc")
    }

    private fun <T> locked(create: Boolean, canAccess: () -> Boolean, body: () -> T): T = synchronized(PROCESS_LOCK) {
        check(canAccess())
        if (create && !root.exists()) {
            check(root.mkdir())
            syncDirectory(checkNotNull(root.parentFile))
        }
        check(root.isDirectory && !Files.isSymbolicLink(root.toPath()))
        FileChannel.open(File(root, "inbox.lock").toPath(), CREATE, WRITE).use { channel ->
            channel.lock().use {
                check(canAccess())
                recoverUncommittedFiles(canAccess)
                body()
            }
        }
    }

    private fun recoverUncommittedFiles(canAccess: () -> Boolean) {
        val unfinished = checkNotNull(root.listFiles()).filter { it.name.matches(TEMPORARY_NAME) }
        if (unfinished.isEmpty()) return
        val archiveKey = keys(false).archive
        for (pending in unfinished) {
            check(canAccess() && !Files.isSymbolicLink(pending.toPath()))
            val key = pending.nameWithoutExtension
            val recovery = try {
                decrypt(pending, key, archiveKey)
            } catch (_: AEADBadTagException) {
                null // An interrupted encrypted write never reached the durable boundary.
            } catch (_: IllegalArgumentException) {
                null
            }
            try {
                if (recovery != null) {
                    unpack(recovery)
                    check(canAccess())
                    val target = recordFile(key)
                    if (!target.exists()) {
                        Files.move(pending.toPath(), target.toPath(), ATOMIC_MOVE)
                        continue
                    }
                    val committed = decrypt(target, key, archiveKey)
                    try {
                        check(MessageDigest.isEqual(recovery, committed))
                    } finally {
                        committed.fill(0)
                    }
                }
                check(Files.deleteIfExists(pending.toPath()))
            } finally {
                recovery?.fill(0)
            }
        }
        syncDirectory(root)
    }

    companion object {
        private const val MAX_MESSAGES = 32
        private const val MAX_DISK_BYTES = 33_554_432L
        private const val MAX_RECORD_BYTES = MAX_NATIVE_MMS_PDU_BYTES + 4_096
        private const val IV_LENGTH = 12
        private const val SEALED_OVERHEAD = IV_LENGTH + 16
        private val KEY_NAME = Regex("[a-f0-9]{64}")
        private val RECORD_NAME = Regex("[a-f0-9]{64}\\.enc")
        private val TEMPORARY_NAME = Regex("[a-f0-9]{64}\\.pending")
        private val PROCESS_LOCK = Any()

        private fun syncDirectory(directory: File) =
            FileChannel.open(directory.toPath(), READ).use { it.force(true) }
    }
}

private class NativeMmsPackedRecord(
    val subId: Int,
    val status: NativeMmsStageStatus,
    val noticeTransaction: String,
    val noticeLocation: String,
    val fingerprint: ByteArray,
    val pduStart: Int,
)

private fun carrierPort(notice: NativeMmsNotice): Int =
    notice.contentLocation.port.takeIf { it >= 0 } ?: if (notice.contentLocation.scheme.equals("https", true)) 443 else 80

private fun pack(subId: Int, notice: NativeMmsNotice, status: NativeMmsStageStatus,
                 fingerprint: ByteArray, pdu: ByteArray): ByteArray {
    val transaction = notice.transactionId.encodeToByteArray()
    val location = notice.contentLocation.toASCIIString().encodeToByteArray()
    require(transaction.size in 1..120 && location.size in 1..2_048 && fingerprint.size == 32)
    return ByteBuffer.allocate(4 * 6 + 8 * 2 + transaction.size + location.size + fingerprint.size + pdu.size)
        .putInt(1).putInt(subId).putInt(status.ordinal).putInt(transaction.size).put(transaction)
        .putInt(location.size).put(location)
        .putLong(notice.messageBytes).putLong(notice.availableSeconds).put(fingerprint)
        .putInt(pdu.size).put(pdu).array()
}

private fun unpack(data: ByteArray): NativeMmsPackedRecord {
    val buffer = ByteBuffer.wrap(data)
    require(buffer.int == 1)
    val subId = buffer.int.also { require(it in 0 until Int.MAX_VALUE) }
    val status = NativeMmsStageStatus.entries[buffer.int].also { require(it != NativeMmsStageStatus.DUPLICATE) }
    fun sourceField(maximum: Int): String {
        val length = buffer.int
        require(length in 1..maximum && length <= buffer.remaining())
        val bytes = ByteArray(length)
        return try {
            buffer.get(bytes)
            bytes.decodeToString(throwOnInvalidSequence = true)
        } finally {
            bytes.fill(0)
        }
    }
    val transaction = sourceField(120)
    val location = sourceField(2_048)
    require(buffer.long > 0 && buffer.long > 0)
    val fingerprint = ByteArray(32).also(buffer::get)
    val pduSize = buffer.int
    require(pduSize in 3..MAX_NATIVE_MMS_PDU_BYTES && pduSize == buffer.remaining())
    return NativeMmsPackedRecord(subId, status, transaction, location, fingerprint, buffer.position())
}

private fun bodyFingerprint(message: NativeMmsRetrieve.Message?, pdu: ByteArray): ByteArray {
    if (message == null) return digest { write(pdu) }
    // The carrier can use a new transaction ID for a deferred delivery. Compare the actual
    // content and participant roles so a retry cannot replace a distinct message or attachment.
    return digest {
        writeUTF(message.messageId)
        writeLong(message.carrierDateSeconds)
        writeRecipients(message.recipients)
        writeUTF(message.subject.orEmpty())
        writeUTF(message.mediaType)
        writeUTF(message.rootPart.orEmpty())
        writeInt(message.parts.size)
        message.parts.forEach { part ->
            writeUTF(part.mediaType)
            writeInt(part.charset ?: -1)
            writeUTF(part.name.orEmpty())
            writeUTF(part.contentId.orEmpty())
            writeUTF(part.contentLocation.orEmpty())
            writeUTF(part.transferEncoding.orEmpty())
            writeInt(part.bodyLength)
            write(pdu, part.bodyOffset, part.bodyLength)
        }
    }
}

private fun DataOutputStream.writeRecipients(recipients: NativeMmsRecipients) {
    writeUTF(recipients.from.orEmpty())
    for (role in listOf(recipients.to, recipients.cc, recipients.bcc)) {
        writeInt(role.size)
        role.sorted().forEach(::writeUTF)
    }
}

private fun digest(block: DataOutputStream.() -> Unit): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    DataOutputStream(DigestOutputStream(OutputStream.nullOutputStream(), hash)).use(block)
    return hash.digest()
}

internal fun nativeMmsIdentity(key: SecretKey, block: DataOutputStream.() -> Unit): String {
    val mac = Mac.getInstance("HmacSHA256").apply { init(key) }
    return mac.doFinal(digest(block)).joinToString("") { "%02x".format(it) }
}

internal fun mmsDeviceKeys(prefix: String, create: Boolean, requireUnlocked: Boolean = true): NativeMmsInboxKeyset {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    fun key(alias: String, algorithm: String, params: KeyGenParameterSpec): SecretKey {
        val saved = store.getKey(alias, null) as? SecretKey
        if (saved != null) return saved
        check(create)
        return KeyGenerator.getInstance(algorithm, "AndroidKeyStore").run {
            init(params)
            generateKey()
        }
    }
    val id = "$prefix-id-v1"
    val archive = "$prefix-body-v1"
    return NativeMmsInboxKeyset(
        key(id, KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            KeyGenParameterSpec.Builder(id, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256).setDigests(KeyProperties.DIGEST_SHA256).setUnlockedDeviceRequired(requireUnlocked).build()),
        key(archive, KeyProperties.KEY_ALGORITHM_AES,
            KeyGenParameterSpec.Builder(archive, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setUnlockedDeviceRequired(requireUnlocked).build()),
    )
}
