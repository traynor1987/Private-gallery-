package uk.co.traynor.privategallery.core.messaging

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class NativeMmsNoticeClock(val elapsedMillis: Long, val wallMillis: Long, val bootCount: Int) {
    init {
        require(elapsedMillis >= 0 && wallMillis >= 0 && bootCount >= -1)
    }

    fun stillAvailable(received: NativeMmsNoticeClock, availableSeconds: Long): Boolean {
        if (bootCount >= 0 && bootCount == received.bootCount) {
            return elapsedMillis >= received.elapsedMillis &&
                (elapsedMillis - received.elapsedMillis) / 1_000 < availableSeconds
        }
        return wallMillis >= received.wallMillis && (wallMillis - received.wallMillis) / 1_000 < availableSeconds
    }
}

internal enum class NativeMmsNoticeState(val code: Int) {
    READY(1), CLAIMED(2), IN_FLIGHT(3), RETAINED(4), HELD(5),
    RESPONSE_IN_FLIGHT(6), RESPONSE_CONFIRMED(7), RESPONSE_REJECTED(8),
}

internal enum class NativeMmsNoticeCapture { RETAINED, DUPLICATE, UNSUPPORTED_HELD, DIFFERENT_PDU }
internal const val UNKNOWN_MMS_SUBSCRIPTION = -1

internal data class NativeMmsPendingNotice(val key: String, val state: NativeMmsNoticeState,
    val attempts: Int, val activeWindow: Boolean, val retainedKey: String?,
)

internal class NativeMmsNoticeClaim internal constructor(
    val key: String,
    val subscriptionId: Int,
    internal val attempt: String,
    val received: NativeMmsNoticeClock,
    val notice: NativeMmsNotice,
) {
    override fun toString() = "NativeMmsNoticeClaim(redacted)"
}

/**
 * Protected notice intake and compare-and-set claims. Receiving, reopening or seeing a repeated
 * notice never starts a transfer. A dispatch recorded before the Android call remains unresolved
 * across process death until an authenticated receipt or separate reconciliation exists.
 */
internal class NativeMmsNoticeJournal(
    private val folder: File,
    private val keyset: (create: Boolean) -> NativeMmsInboxKeyset,
) {
    // Credential-encrypted app storage stays mounted after first unlock, including during a
    // later screen lock. The receiver can persist a notice then; UI reads still require approval.
    constructor(context: Context) : this(File(context.applicationContext.noBackupFilesDir, "carrier-mms-notices-v1"),
        { create -> mmsDeviceKeys("nova-native-mms-notice", create, requireUnlocked = false) })

    fun capture(subscriptionId: Int, pdu: ByteArray, received: NativeMmsNoticeClock,
                canCapture: () -> Boolean): NativeMmsNoticeCapture {
        require(subscriptionId in UNKNOWN_MMS_SUBSCRIPTION until Int.MAX_VALUE)
        check(canCapture())
        if (pdu.size !in 2..MAX_PUSH_BYTES || pdu[0] != 0x8c.toByte() || pdu[1] != 0x82.toByte()) {
            return NativeMmsNoticeCapture.DIFFERENT_PDU
        }
        val parsed = if (subscriptionId == UNKNOWN_MMS_SUBSCRIPTION) null else NativeMmsNotice.parse(pdu)
        return withState(canCapture) { state, keys ->
            val key = nativeMmsIdentity(keys.identity) {
                writeUTF("carrier-notice-v1")
                writeInt(subscriptionId)
                if (parsed == null) write(pdu) else {
                    writeUTF(parsed.transactionId)
                    writeUTF(parsed.contentLocation.toASCIIString())
                }
            }
            if (key in state.notices) return@withState NativeMmsNoticeCapture.DUPLICATE
            check(state.notices.size < MAX_NOTICES) { "The protected MMS notice journal is full." }
            state.notices[key] = NoticeRecord(subscriptionId, received, pdu.copyOf(),
                if (parsed == null) NativeMmsNoticeState.HELD else NativeMmsNoticeState.READY)
            save(state, keys.archive, canCapture)
            if (parsed == null) NativeMmsNoticeCapture.UNSUPPORTED_HELD else NativeMmsNoticeCapture.RETAINED
        }
    }

    fun pending(subscriptionId: Int, now: NativeMmsNoticeClock, canRead: () -> Boolean): List<NativeMmsPendingNotice> {
        require(subscriptionId in UNKNOWN_MMS_SUBSCRIPTION until Int.MAX_VALUE)
        check(canRead())
        if (!folder.isDirectory) return emptyList()
        return withState(canRead) { state, _ ->
            state.notices.mapNotNull { (key, row) ->
                if (row.subscriptionId != subscriptionId) return@mapNotNull null
                val available = row.pdu.takeIf { subscriptionId != UNKNOWN_MMS_SUBSCRIPTION }
                    ?.let { NativeMmsNotice.parse(it) }?.let { now.stillAvailable(row.received, it.availableSeconds) }
                    ?: false
                NativeMmsPendingNotice(key, row.state, row.attempts, available, row.retainedKey)
            }
        }
    }

    fun approveDownload(key: String, subscriptionId: Int, now: NativeMmsNoticeClock,
                        explicitlyApproved: () -> Boolean): NativeMmsNoticeClaim? {
        require(KEY.matches(key) && subscriptionId in 0 until Int.MAX_VALUE)
        check(explicitlyApproved())
        if (!folder.isDirectory) return null
        return withState(explicitlyApproved) { state, keys ->
            val row = state.notices[key] ?: return@withState null
            if (row.subscriptionId != subscriptionId ||
                row.state !in setOf(NativeMmsNoticeState.READY, NativeMmsNoticeState.CLAIMED)) return@withState null
            val notice = NativeMmsNotice.parse(row.pdu) ?: return@withState null
            if (!now.stillAvailable(row.received, notice.availableSeconds)) return@withState null
            if (row.state == NativeMmsNoticeState.CLAIMED) {
                return@withState NativeMmsNoticeClaim(key, subscriptionId, checkNotNull(row.attempt), row.received, notice)
            }
            val claim = NativeMmsNoticeClaim(key, subscriptionId, UUID.randomUUID().toString(), row.received, notice)
            state.notices[key] = row.copy(state = NativeMmsNoticeState.CLAIMED, attempt = claim.attempt)
            save(state, keys.archive, explicitlyApproved)
            claim
        }
    }

    fun markDispatch(claim: NativeMmsNoticeClaim, now: NativeMmsNoticeClock, canDispatch: () -> Boolean): Boolean {
        if (!now.stillAvailable(claim.received, claim.notice.availableSeconds)) return false
        return updateClaim(claim, NativeMmsNoticeState.CLAIMED, canDispatch) { row ->
            row.copy(state = NativeMmsNoticeState.IN_FLIGHT, attempts = Math.addExact(row.attempts, 1))
        }
    }

    fun abandonBeforeDispatch(claim: NativeMmsNoticeClaim, canAccess: () -> Boolean): Boolean =
        updateClaim(claim, NativeMmsNoticeState.CLAIMED, canAccess) { row ->
            row.copy(state = NativeMmsNoticeState.READY, attempt = null)
        }

    fun recordResult(claim: NativeMmsNoticeClaim, result: NativeMmsIntake, canAccess: () -> Boolean): Boolean {
        if (result !is NativeMmsIntake.Staged && result !is NativeMmsIntake.CarrierRejected) return false
        return updateClaim(claim, NativeMmsNoticeState.IN_FLIGHT, canAccess) { row ->
            when (result) {
                is NativeMmsIntake.Staged -> {
                    val usable = result.retainedStatus == NativeMmsStageStatus.STORED
                    row.copy(state = if (usable) NativeMmsNoticeState.RETAINED else NativeMmsNoticeState.HELD,
                        attempt = null, retainedKey = result.key)
                }
                is NativeMmsIntake.CarrierRejected -> row.copy(
                    state = if (result.status in 0xc0..0xdf) NativeMmsNoticeState.READY else NativeMmsNoticeState.HELD,
                    attempt = null,
                )
            }
        }
    }

    /** Recovers an existing commit after process loss without contacting the carrier again. */
    fun reconcileStoredResult(key: String, subscriptionId: Int, inbox: NativeMmsInboxJournal,
                              canAccess: () -> Boolean): Boolean {
        require(KEY.matches(key) && subscriptionId in 0 until Int.MAX_VALUE)
        check(canAccess())
        if (!folder.isDirectory) return false
        val claim = withState(canAccess) { state, _ ->
            val row = state.notices[key] ?: return@withState null
            if (row.subscriptionId != subscriptionId || row.state != NativeMmsNoticeState.IN_FLIGHT) return@withState null
            val notice = NativeMmsNotice.parse(row.pdu) ?: return@withState null
            NativeMmsNoticeClaim(key, subscriptionId, checkNotNull(row.attempt), row.received, notice)
        } ?: return false
        val retained = inbox.retainedForClaim(claim, canAccess) ?: return false
        return recordResult(claim, retained, canAccess)
    }

    /** The same stored notice, SIM and verified Inbox receipt must authorize the response. */
    fun responseNotice(
        key: String, retainedKey: String, receipt: NativeMmsProjectionReceipt, now: NativeMmsNoticeClock,
        canAccess: () -> Boolean,
    ): NativeMmsNotice? = withState(canAccess) { state, _ ->
        state.notices[key]?.let { eligibleResponse(it, retainedKey, receipt, now) }
    }

    /** Persist intent before handing a PDU to Android. A timeout or death must not resend it. */
    fun markResponseDispatch(
        key: String, retainedKey: String, receipt: NativeMmsProjectionReceipt, now: NativeMmsNoticeClock,
        canDispatch: () -> Boolean,
    ): Boolean = withState(canDispatch) { state, keys ->
        val row = state.notices[key] ?: return@withState false
        if (eligibleResponse(row, retainedKey, receipt, now) == null) return@withState false
        state.notices[key] = row.copy(state = NativeMmsNoticeState.RESPONSE_IN_FLIGHT)
        save(state, keys.archive, canDispatch)
        true
    }

    fun recordResponse(
        key: String, retainedKey: String, receipt: NativeMmsProjectionReceipt, confirmed: Boolean,
        canAccess: () -> Boolean,
    ): Boolean = withState(canAccess) { state, keys ->
        val row = state.notices[key] ?: return@withState false
        if (row.state != NativeMmsNoticeState.RESPONSE_IN_FLIGHT || row.retainedKey != retainedKey ||
            row.subscriptionId != receipt.subscriptionId ||
            NativeMmsNotice.parse(row.pdu)?.let { receipt.matchesNotice(retainedKey, it) } != true) return@withState false
        val next = if (confirmed) NativeMmsNoticeState.RESPONSE_CONFIRMED else NativeMmsNoticeState.RESPONSE_REJECTED
        state.notices[key] = row.copy(state = next)
        save(state, keys.archive, canAccess)
        true
    }

    private fun eligibleResponse(
        row: NoticeRecord, retainedKey: String, receipt: NativeMmsProjectionReceipt, now: NativeMmsNoticeClock,
    ): NativeMmsNotice? {
        if (row.state != NativeMmsNoticeState.RETAINED || row.subscriptionId != receipt.subscriptionId ||
            row.retainedKey != retainedKey) return null
        return NativeMmsNotice.parse(row.pdu)?.takeIf {
            now.stillAvailable(row.received, it.availableSeconds) && receipt.matchesNotice(retainedKey, it)
        }
    }

    private fun updateClaim(claim: NativeMmsNoticeClaim, expected: NativeMmsNoticeState,
                            canAccess: () -> Boolean, update: (NoticeRecord) -> NoticeRecord): Boolean {
        check(canAccess())
        if (!folder.isDirectory) return false
        return withState(canAccess) { state, keys ->
            val old = state.notices[claim.key] ?: return@withState false
            if (old.subscriptionId != claim.subscriptionId || old.attempt != claim.attempt || old.state != expected) {
                return@withState false
            }
            state.notices[claim.key] = update(old)
            save(state, keys.archive, canAccess)
            true
        }
    }

    private fun <T> withState(canAccess: () -> Boolean, body: (NoticeState, NativeMmsInboxKeyset) -> T): T =
        synchronized(PROCESS_LOCK) {
            check(canAccess())
            if (!folder.exists()) {
                check(folder.mkdir())
                sync(checkNotNull(folder.parentFile))
            }
            check(folder.isDirectory && !Files.isSymbolicLink(folder.toPath()))
            FileChannel.open(File(folder, "ledger.lock").toPath(), CREATE, WRITE).use { channel ->
                channel.lock().use {
                    check(canAccess())
                    val keys = keyset(!archive.exists() && !staged.exists())
                    val state = recover(keys.archive, canAccess)
                    try {
                        val result = body(state, keys)
                        check(canAccess())
                        result
                    } finally {
                        state.wipe()
                    }
                }
            }
        }

    private fun recover(key: SecretKey, canAccess: () -> Boolean): NoticeState {
        if (!staged.exists()) return if (archive.exists()) open(archive, key) else NoticeState()
        val committed = if (archive.exists()) open(archive, key) else NoticeState()
        val uncommitted = try {
            open(staged, key)
        } catch (_: AEADBadTagException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (failure: Exception) {
            committed.wipe()
            throw failure
        }
        try {
            check(canAccess())
            if (uncommitted != null && uncommitted.version == committed.version + 1) {
                Files.move(staged.toPath(), archive.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                sync(folder)
                committed.wipe()
                return uncommitted
            }
            check(uncommitted == null) { "MMS notice recovery found an unexpected revision." }
            check(Files.deleteIfExists(staged.toPath()))
            sync(folder)
            return committed
        } catch (failure: Exception) {
            committed.wipe()
            uncommitted?.wipe()
            throw failure
        }
    }

    private fun save(state: NoticeState, key: SecretKey, canSave: () -> Boolean) {
        state.version = Math.addExact(state.version, 1L)
        val bytes = state.encode()
        try {
            check(bytes.size <= MAX_LEDGER_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key)
                updateAAD(DOMAIN)
            }
            check(cipher.iv.size == IV_BYTES)
            val sealed = cipher.doFinal(bytes)
            try {
                Files.createFile(staged.toPath())
                try {
                    FileOutputStream(staged).use {
                        it.write(cipher.iv)
                        it.write(sealed)
                        it.fd.sync()
                    }
                    check(canSave())
                    Files.move(staged.toPath(), archive.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                    sync(folder)
                    val committed = open(archive, key)
                    try {
                        check(committed.version == state.version)
                    } finally {
                        committed.wipe()
                    }
                } finally {
                    Files.deleteIfExists(staged.toPath())
                }
            } finally {
                sealed.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun open(file: File, key: SecretKey): NoticeState {
        check(!Files.isSymbolicLink(file.toPath()))
        val sealed = file.inputStream().use { it.readNBytes(MAX_LEDGER_BYTES + SEALED_OVERHEAD + 1) }
        try {
            require(sealed.size in (SEALED_OVERHEAD + 1)..(MAX_LEDGER_BYTES + SEALED_OVERHEAD))
            val data = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, IV_BYTES))
                updateAAD(DOMAIN)
            }.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
            try {
                return NoticeState.decode(data)
            } finally {
                data.fill(0)
            }
        } finally {
            sealed.fill(0)
        }
    }

    private val archive = File(folder, "notices.enc")
    private val staged = File(folder, "notices.pending")

    private companion object {
        val PROCESS_LOCK = Any()
        val DOMAIN = "nova-carrier-mms-notices-v1".encodeToByteArray()
        const val IV_BYTES = 12
        const val SEALED_OVERHEAD = IV_BYTES + 16
        fun sync(file: File) = FileChannel.open(file.toPath(), READ).use { it.force(true) }
    }
}

private const val MAX_NOTICES = 128
private const val MAX_PUSH_BYTES = 8_192
private const val MAX_LEDGER_BYTES = 1_150_000
private val KEY = Regex("[a-f0-9]{64}")

private data class NoticeRecord(
    val subscriptionId: Int,
    val received: NativeMmsNoticeClock,
    val pdu: ByteArray,
    val state: NativeMmsNoticeState,
    val attempts: Int = 0,
    val attempt: String? = null,
    val retainedKey: String? = null,
)

private class NoticeState(var version: Long = 0, val notices: MutableMap<String, NoticeRecord> = linkedMapOf()) {
    fun wipe() { notices.values.forEach { it.pdu.fill(0) } }

    fun encode(): ByteArray {
        val buffer = object : ByteArrayOutputStream() {
            override fun close() { buf.fill(0) }
        }
        return buffer.use {
            val output = DataOutputStream(buffer)
            output.writeLong(version)
            output.writeInt(notices.size)
            notices.forEach { (key, record) ->
                output.writeUTF(key)
                output.writeInt(record.subscriptionId)
                output.writeLong(record.received.elapsedMillis)
                output.writeLong(record.received.wallMillis)
                output.writeInt(record.received.bootCount)
                output.writeByte(record.state.code)
                output.writeInt(record.attempts)
                output.writeUTF(record.attempt.orEmpty())
                output.writeUTF(record.retainedKey.orEmpty())
                output.writeInt(record.pdu.size)
                output.write(record.pdu)
            }
            buffer.toByteArray()
        }
    }

    companion object {
        fun decode(data: ByteArray): NoticeState = DataInputStream(ByteArrayInputStream(data)).use { input ->
            val version = input.readLong().also { require(it > 0) }
            val count = input.readInt().also { require(it in 0..MAX_NOTICES) }
            val state = NoticeState(version)
            try {
                repeat(count) {
                    val key = input.readUTF().also { require(KEY.matches(it) && it !in state.notices) }
                    val sub = input.readInt().also { require(it in UNKNOWN_MMS_SUBSCRIPTION until Int.MAX_VALUE) }
                    val clock = NativeMmsNoticeClock(input.readLong(), input.readLong(), input.readInt())
                    val statusCode = input.readUnsignedByte()
                    val status = NativeMmsNoticeState.entries.first { it.code == statusCode }
                    val attempts = input.readInt().also { require(it >= 0) }
                    val attempt = input.readUTF().takeIf(String::isNotEmpty)?.also { require(UUID.fromString(it).toString() == it) }
                    val retained = input.readUTF().takeIf(String::isNotEmpty)?.also { require(KEY.matches(it)) }
                    require((attempt != null) == (status == NativeMmsNoticeState.CLAIMED || status == NativeMmsNoticeState.IN_FLIGHT))
                    val length = input.readInt().also { require(it in 2..MAX_PUSH_BYTES) }
                    val raw = input.readNBytes(length)
                    if (raw.size != length) {
                        raw.fill(0)
                        error("Incomplete protected MMS notice.")
                    }
                    state.notices[key] = NoticeRecord(sub, clock, raw, status, attempts, attempt, retained)
                }
                require(input.read() < 0)
                state
            } catch (failure: Exception) {
                state.wipe()
                throw failure
            }
        }
    }
}
