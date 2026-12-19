package uk.co.traynor.privategallery.core.messaging

import java.io.ByteArrayOutputStream
import java.net.URI

private const val CONTENT_LOCATION = 0x83
private const val CONTENT_TYPE = 0x84
private const val DELIVERY_REPORT = 0x86
private const val EXPIRY = 0x88
private const val FROM = 0x89
private const val MESSAGE_CLASS = 0x8a
private const val MESSAGE_TYPE = 0x8c
private const val MMS_VERSION = 0x8d
private const val MESSAGE_SIZE = 0x8e
private const val SUBJECT = 0x96
private const val TO = 0x97
private const val TRANSACTION_ID = 0x98
private const val SEND_REQUEST = 0x80
private const val NOTIFICATION_INDICATION = 0x82
private const val NOTIFICATION_RESPONSE = 0x83
private const val ACKNOWLEDGE_INDICATION = 0x85
private const val STATUS = 0x95
private const val STATUS_RETRIEVED = 0x81
private const val REPORT_ALLOWED = 0x91
private const val REPORT_NO = 0x81
private const val VERSION_1_2 = 0x92
private const val INSERT_ADDRESS_TOKEN = 0x81
private const val RELATIVE_EXPIRY_TOKEN = 0x81
private const val MULTIPART_MIXED = 0xa3
private const val WSP_CONTENT_LOCATION = 0x8e
private const val WSP_CHARSET = 0x81
private const val UTF_8 = 0xea
private const val LENGTH_QUOTE = 0x1f
internal const val MAX_NATIVE_MMS_PDU_BYTES = 4_194_304

private val phoneNumber = Regex("\\+?[0-9]{1,20}")
internal val nativeMmsTransactionToken = Regex("[A-Za-z0-9._~+-]{1,120}")

/** Immediate retrieval response contains only the carrier transaction identifier and status. */
internal fun encodeNativeMmsRetrievedResponse(transactionId: String): ByteArray = ByteArrayOutputStream().apply {
    require(nativeMmsTransactionToken.matches(transactionId))
    write(MESSAGE_TYPE); write(NOTIFICATION_RESPONSE)
    write(TRANSACTION_ID); textString(transactionId)
    write(MMS_VERSION); write(VERSION_1_2)
    write(STATUS); write(STATUS_RETRIEVED)
    write(REPORT_ALLOWED); write(REPORT_NO)
}.toByteArray()

/** Deferred retrieval acknowledges the Retrieve.conf transaction, with reports declined. */
internal fun encodeNativeMmsDeferredAcknowledgement(transactionId: String): ByteArray =
    ByteArrayOutputStream().apply {
        require(nativeMmsTransactionToken.matches(transactionId))
        write(MESSAGE_TYPE); write(ACKNOWLEDGE_INDICATION)
        write(TRANSACTION_ID); textString(transactionId)
        write(MMS_VERSION); write(VERSION_1_2)
        write(REPORT_ALLOWED); write(REPORT_NO)
    }.toByteArray()

internal enum class NativeMmsImageType(val mimeType: String, val extension: String) {
    JPEG("image/jpeg", "jpg"), PNG("image/png", "png"), GIF("image/gif", "gif");

    fun matches(bytes: ByteArray): Boolean {
        val header = when (this) {
            JPEG -> byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())
            PNG -> byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
            GIF -> "GIF8".encodeToByteArray()
        }
        return bytes.size >= header.size && header.indices.all { bytes[it] == header[it] }
    }
}

internal class NativeMmsImage(val type: NativeMmsImageType, val bytes: ByteArray)

/** Writes a bounded OMA M-Send.req for an explicitly reviewed phone-number draft. */
internal fun encodeNativeMmsSendRequest(
    transactionId: String,
    recipients: List<String>,
    text: String,
    images: List<NativeMmsImage>,
    maximumPduBytes: Int,
): ByteArray {
    require(nativeMmsTransactionToken.matches(transactionId))
    require(recipients.size in 1..8 && recipients.all(phoneNumber::matches))
    require(recipients.distinct().size == recipients.size)
    require(images.size <= 8 && maximumPduBytes in 1..MAX_NATIVE_MMS_PDU_BYTES)
    require(text.length <= 4_096 && (text.isNotBlank() || images.isNotEmpty()))
    require(images.all { it.type.matches(it.bytes) })
    val textBytes = text.takeIf(String::isNotBlank)?.encodeToByteArray(throwOnInvalidSequence = true)
    try {
        val payloadBytes = images.sumOf { it.bytes.size.toLong() } + (textBytes?.size ?: 0)
        require(payloadBytes < maximumPduBytes) { "This MMS exceeds the selected carrier’s size limit." }
        val headers = ByteArrayOutputStream().apply {
            write(MESSAGE_TYPE); write(SEND_REQUEST)
            write(TRANSACTION_ID); textString(transactionId)
            write(MMS_VERSION); write(VERSION_1_2)
            write(FROM); write(1); write(INSERT_ADDRESS_TOKEN)
            recipients.forEach { recipient ->
                write(TO)
                textString("$recipient/TYPE=PLMN")
            }
            write(CONTENT_TYPE); write(MULTIPART_MIXED)
            uintvar(images.size + if (textBytes == null) 0 else 1)
        }.toByteArray()
        val parts = buildList {
            if (textBytes != null) add(MmsEncodedPart.create("text/plain", "message.txt", textBytes, utf8 = true))
            images.forEachIndexed { index, image ->
                add(MmsEncodedPart.create(image.type.mimeType, "image-${index + 1}.${image.type.extension}", image.bytes))
            }
        }
        val totalBytes = headers.size.toLong() + parts.sumOf { it.headers.size.toLong() + it.data.size }
        require(totalBytes <= maximumPduBytes) { "This MMS exceeds the selected carrier’s size limit." }
        val result = ByteArray(totalBytes.toInt())
        headers.copyInto(result)
        var offset = headers.size
        for (part in parts) {
            part.headers.copyInto(result, offset)
            offset += part.headers.size
            part.data.copyInto(result, offset)
            offset += part.data.size
        }
        return result
    } finally {
        textBytes?.fill(0)
    }
}

private class MmsEncodedPart(val headers: ByteArray, val data: ByteArray) {
    companion object {
        fun create(mime: String, filename: String, data: ByteArray, utf8: Boolean = false): MmsEncodedPart {
            val content = ByteArrayOutputStream().apply {
                val media = ByteArrayOutputStream().apply {
                    textString(mime)
                    if (utf8) { write(WSP_CHARSET); write(UTF_8) }
                }
                valueLength(media.size())
                media.writeTo(this)
                write(WSP_CONTENT_LOCATION)
                textString(filename)
            }
            val header = ByteArrayOutputStream().apply {
                uintvar(content.size())
                uintvar(data.size)
                content.writeTo(this)
            }
            return MmsEncodedPart(header.toByteArray(), data)
        }
    }
}

private fun ByteArrayOutputStream.textString(value: String) {
    require(value.all { it.code in 32..126 })
    write(value.encodeToByteArray())
    write(0)
}

private fun ByteArrayOutputStream.valueLength(length: Int) {
    if (length < LENGTH_QUOTE) write(length) else {
        write(LENGTH_QUOTE)
        uintvar(length)
    }
}

private fun ByteArrayOutputStream.uintvar(value: Int) {
    require(value >= 0)
    var shift = 28
    while (shift > 0 && value ushr shift == 0) shift -= 7
    while (shift > 0) {
        write((value ushr shift and 0x7f) or 0x80)
        shift -= 7
    }
    write(value and 0x7f)
}

internal class NativeMmsNotice private constructor(
    val transactionId: String,
    val contentLocation: URI,
    val messageBytes: Long,
    val availableSeconds: Long,
) {
    override fun toString() = "NativeMmsNotice(redacted)"

    fun isCurrent(receivedElapsedMillis: Long, nowElapsedMillis: Long): Boolean =
        receivedElapsedMillis in 0..nowElapsedMillis &&
            (nowElapsedMillis - receivedElapsedMillis) / 1_000 < availableSeconds

    companion object {
        /**
         * Recognises the common carrier notification headers only. A rejected PDU gives no
         * download authority. This parser never opens URLs or treats carrier data as HTML.
         */
        fun parse(data: ByteArray): NativeMmsNotice? {
            if (data.size !in 10..8_192) return null
            return runCatching {
                val reader = MmsPduReader(data)
                require(reader.octet() == MESSAGE_TYPE && reader.octet() == NOTIFICATION_INDICATION)
                require(reader.octet() == TRANSACTION_ID)
                val transaction = reader.ascii(120).also { require(nativeMmsTransactionToken.matches(it)) }
                require(reader.octet() == MMS_VERSION && reader.octet() in 0x90..0x93)
                var location: URI? = null
                var size: Long? = null
                var expiry: Long? = null
                val seen = mutableSetOf<Int>()
                while (!reader.finished) {
                    val header = reader.octet()
                    require(seen.add(header))
                    when (header) {
                        CONTENT_LOCATION -> location = URI(reader.ascii(2_048)).also {
                            require(it.scheme.equals("http", true) || it.scheme.equals("https", true))
                            require(!it.host.isNullOrBlank() && it.rawUserInfo == null && it.rawFragment == null)
                            require(it.port == -1 || it.port in 1..65535)
                        }
                        MESSAGE_SIZE -> size = reader.positiveLong()
                        EXPIRY -> {
                            val fieldEnd = reader.endOfValue()
                            require(reader.octet() == RELATIVE_EXPIRY_TOKEN)
                            expiry = reader.positiveLong()
                            require(reader.position == fieldEnd)
                        }
                        FROM -> reader.skipValue()
                        SUBJECT -> if (reader.peek() <= LENGTH_QUOTE) reader.skipValue() else reader.skipText(1_024)
                        MESSAGE_CLASS -> if (reader.peek() in 0x80..0x83) reader.octet() else reader.ascii(32)
                        DELIVERY_REPORT -> require(reader.octet() in 0x80..0x81)
                        else -> error("Unsupported MMS notification header.")
                    }
                }
                require(MESSAGE_CLASS in seen)
                NativeMmsNotice(transaction, requireNotNull(location), requireNotNull(size), requireNotNull(expiry))
            }.getOrNull()
        }
    }
}

internal class MmsPduReader(
    private val data: ByteArray,
    offset: Int = 0,
    private val limit: Int = data.size,
) {
    init {
        require(offset in 0..limit && limit <= data.size)
    }
    var position = offset
        private set
    val finished: Boolean get() = position == limit
    val remaining: Int get() = limit - position

    fun peek(): Int {
        require(position < limit)
        return data[position].toInt() and 0xff
    }

    fun octet(): Int = peek().also { position++ }

    fun ascii(maximum: Int): String {
        val start = position
        skipText(maximum)
        return data.copyOfRange(start, position - 1).also { value ->
            require(value.isNotEmpty() && value.all { it.toInt() in 32..126 })
        }.decodeToString()
    }

    fun text(maximum: Int, charset: java.nio.charset.Charset = Charsets.UTF_8): String {
        if (peek() == 0x7f) octet()
        val start = position
        skipText(maximum)
        val bytes = data.copyOfRange(start, position - 1)
        return try {
            charset.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } finally {
            bytes.fill(0)
        }
    }

    fun skipText(maximum: Int) {
        val start = position
        while (octet() != 0) require(position - start <= maximum)
    }

    fun positiveLong(): Long {
        val size = octet()
        // WSP permits a longer unsigned integer. A download cannot use unrepresentable lengths.
        require(size in 1..8)
        var result = 0L
        repeat(size) {
            val next = octet()
            require(result <= (Long.MAX_VALUE - next) / 256L)
            result = result * 256 + next
        }
        return result.also { require(it > 0) }
    }

    fun endOfValue(): Int {
        val first = octet()
        val length = if (first == LENGTH_QUOTE) uintvar() else first.also { require(it < LENGTH_QUOTE) }
        require(length <= remaining)
        return position + length
    }

    fun skipValue() { position = endOfValue() }

    fun section(length: Int): MmsPduReader {
        val start = skipBytes(length)
        return MmsPduReader(data, start, position)
    }

    fun skipBytes(length: Int): Int {
        require(length in 0..remaining)
        val start = position
        position += length
        return start
    }

    fun uintvar(): Int {
        var value = 0
        repeat(5) {
            val next = octet()
            require(value <= Int.MAX_VALUE ushr 7)
            value = (value shl 7) or (next and 0x7f)
            if (next < 0x80) return value
        }
        error("Invalid MMS value length.")
    }
}
