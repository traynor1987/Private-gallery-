package uk.co.traynor.privategallery.core.messaging

import java.nio.charset.Charset
import java.util.Locale

internal class NativeMmsRecipients(
    val from: String?,
    val to: List<String>,
    val cc: List<String>,
    val bcc: List<String>,
) {
    override fun toString() = "NativeMmsRecipients(redacted)"
}

internal class NativeMmsRetrievedPart(
    val mediaType: String,
    val charset: Int?,
    val name: String?,
    val contentId: String?,
    val contentLocation: String?,
    val transferEncoding: String?,
    val bodyOffset: Int,
    val bodyLength: Int,
) {
    override fun toString() = "NativeMmsRetrievedPart(length=$bodyLength)"
}

internal sealed interface NativeMmsRetrieve {
    class Message(
        val transactionId: String?,
        val messageId: String,
        val carrierDateSeconds: Long,
        val recipients: NativeMmsRecipients,
        val subject: String?,
        val mediaType: String,
        val rootPart: String?,
        val parts: List<NativeMmsRetrievedPart>,
    ) : NativeMmsRetrieve {
        override fun toString() = "NativeMmsRetrieve.Message(parts=${parts.size})"
    }

    data class CarrierFailure(val status: Int) : NativeMmsRetrieve
}

/** Reads a bounded MMS Retrieve.conf without decoding, opening, or copying binary parts. */
internal fun decodeNativeMmsRetrieve(data: ByteArray, maximumPduBytes: Int): NativeMmsRetrieve? {
    if (maximumPduBytes !in 1..MAX_NATIVE_MMS_PDU_BYTES || data.isEmpty() || data.size > maximumPduBytes) return null
    return runCatching { MmsPduReader(data).retrieve() }.getOrNull()
}

private fun MmsPduReader.retrieve(): NativeMmsRetrieve {
    require(octet() == 0x8c && octet() == 0x84) // X-Mms-Message-Type: M-Retrieve.conf
    val transaction = if (peek() == 0x98) {
        octet()
        identifier(120).also { require(nativeMmsTransactionToken.matches(it)) }
    } else null
    require(octet() == 0x8d && octet() in 0x90..0x93)
    val seen = mutableSetOf<Int>()
    val to = mutableListOf<String>()
    val cc = mutableListOf<String>()
    val bcc = mutableListOf<String>()
    var from: String? = null
    var subject: String? = null
    var messageId: String? = null
    var date: Long? = null
    var status = 0x80
    while (!finished) {
        val header = octet()
        require(header in RECIPIENT_FIELDS || seen.add(header))
        when (header) {
            0x81 -> bcc.addAddress(encodedText(320))
            0x82 -> cc.addAddress(encodedText(320))
            0x84 -> {
                require(status == 0x80)
                val type = contentType()
                require(type.mimeType in MULTIPART_TYPES)
                val parts = parts()
                require(finished)
                return NativeMmsRetrieve.Message(transaction, requireNotNull(messageId), requireNotNull(date),
                    NativeMmsRecipients(from, to.toList(), cc.toList(), bcc.toList()), subject, type.mimeType,
                    type.root, parts)
            }
            0x85 -> date = positiveLong()
            0x86, 0x90 -> require(octet() in 0x80..0x81) // Delivery and read reports
            0x89 -> {
                val value = valueSection()
                require(value.octet() == 0x80) // Explicit address, never the send-side insert-address token
                from = address(value.encodedText(320))
                require(value.finished)
            }
            0x8a -> if (peek() in 0x80..0x83) octet() else ascii(32)
            0x8b -> messageId = identifier(255)
            0x8f -> require(octet() in 0x80..0x82) // Priority
            0x96 -> subject = encodedText(1_024)
            0x97 -> to.addAddress(encodedText(320))
            0x99 -> status = octet().also { require(it == 0x80 || it in 0xc0..0xff) }
            0x9a -> encodedText(1_024) // Optional carrier status text, never shown or logged
            else -> error("Unsupported MMS retrieval header.")
        }
        require(to.size + cc.size + bcc.size <= 32 && position <= MAX_HEADERS_BYTES)
    }
    require(status != 0x80 && date != null)
    return NativeMmsRetrieve.CarrierFailure(status)
}

private fun MutableList<String>.addAddress(value: String) {
    val validated = address(value)
    if (validated !in this) add(validated)
}

private fun address(value: String): String {
    require(value.isNotBlank() && value != "insert-address-token" && value.none(Char::isISOControl))
    return value
}

private fun MmsPduReader.identifier(maximum: Int): String = ascii(maximum).also { id ->
    require(id.none(Char::isWhitespace))
}

private fun MmsPduReader.valueSection(): MmsPduReader {
    val end = endOfValue()
    require(end - position <= MAX_HEADERS_BYTES)
    return section(end - position)
}

private fun MmsPduReader.encodedText(maximum: Int): String {
    if (peek() == 0) { octet(); return "" }
    if (peek() > 31) return text(maximum)
    val field = valueSection()
    val charset = field.integer()
    val value = field.text(maximum, when (charset) {
        3 -> Charsets.US_ASCII
        4 -> Charsets.ISO_8859_1
        106 -> Charsets.UTF_8
        else -> error("Unsupported MMS text character set.")
    })
    require(field.finished)
    return value
}

private fun MmsPduReader.integer(): Int =
    if (peek() >= 0x80) octet() and 0x7f else positiveLong().also { require(it <= Int.MAX_VALUE) }.toInt()

private class MmsMedia(
    val mimeType: String,
    val charset: Int? = null,
    val name: String? = null,
    val root: String? = null,
)

private fun MmsPduReader.mediaType(): String {
    if (peek() >= 0x80) return WSP_TYPES[octet() and 0x7f] ?: "application/octet-stream"
    return ascii(120).lowercase(Locale.ROOT).also { require(MIME_VALUE.matches(it)) }
}

private fun MmsPduReader.contentType(): MmsMedia {
    if (peek() > 31) return MmsMedia(mediaType())
    val fields = valueSection()
    val mime = fields.mediaType()
    var charset: Int? = null
    var name: String? = null
    var root: String? = null
    while (!fields.finished) {
        when (fields.octet()) {
            0x81 -> charset = fields.integer()
            0x85, 0x97 -> name = fields.text(255) // Deprecated and current Name parameters
            0x89, 0x83 -> fields.mediaType()
            0x8a, 0x99 -> root = fields.text(255)
            0x8b, 0x9a -> fields.skipText(255)
            else -> error("Unsupported MMS MIME parameter.")
        }
    }
    return MmsMedia(mime, charset, name, root)
}

private fun MmsPduReader.parts(): List<NativeMmsRetrievedPart> {
    val count = uintvar()
    require(count in 1..32)
    return List(count) {
        val headLength = uintvar()
        val bodyLength = uintvar()
        require(headLength in 1..MAX_HEADERS_BYTES && bodyLength > 0)
        val headers = section(headLength)
        val type = headers.contentType()
        var name = type.name
        var id: String? = null
        var location: String? = null
        var encoding: String? = null
        while (!headers.finished) {
            when (headers.peek()) {
                0x8e -> { headers.octet(); location = headers.text(512) }
                0xc0 -> { headers.octet(); id = headers.text(255).removePrefix("\"") }
                0xc8 -> { headers.octet(); encoding = headers.ascii(32) }
                0xae, 0xc5 -> {
                    headers.octet()
                    val disposition = headers.valueSection()
                    if (disposition.peek() >= 0x80) disposition.octet() else disposition.skipText(32)
                    while (!disposition.finished) when (disposition.octet()) {
                        0x86, 0x98 -> name = disposition.text(255)
                        else -> error("Unsupported MMS part disposition.")
                    }
                }
                in 0x21..0x7e -> {
                    val extension = headers.ascii(80)
                    require(extension.equals("Content-Transfer-Encoding", ignoreCase = true))
                    encoding = headers.ascii(32)
                }
                else -> error("Unsupported MMS part header.")
            }
        }
        val offset = skipBytes(bodyLength)
        NativeMmsRetrievedPart(type.mimeType, type.charset, name, id, location, encoding, offset, bodyLength)
    }
}

private const val MAX_HEADERS_BYTES = 8_192
private val RECIPIENT_FIELDS = setOf(0x81, 0x82, 0x97)
private val MULTIPART_TYPES = setOf("application/vnd.wap.multipart.mixed",
    "application/vnd.wap.multipart.related", "application/vnd.wap.multipart.alternative")
private val MIME_VALUE = Regex("[a-z0-9.+-]{1,40}/[a-z0-9.+-]{1,80}")
private val WSP_TYPES = mapOf(
    0x02 to "text/html",
    0x03 to "text/plain",
    0x07 to "text/x-vcard",
    0x1d to "image/gif",
    0x1e to "image/jpeg",
    0x1f to "image/tiff",
    0x20 to "image/png",
    0x23 to "application/vnd.wap.multipart.mixed",
    0x26 to "application/vnd.wap.multipart.alternative",
    0x33 to "application/vnd.wap.multipart.related",
)
