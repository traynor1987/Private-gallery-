package uk.co.traynor.privategallery.core.messaging

import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

internal class NativeMmsProjectionAccount(val subscriptionId: Int, verifiedOwnLine: String?) {
    init { require(subscriptionId in 0 until Int.MAX_VALUE) }
    internal val ownLine = verifiedOwnLine?.let { requireNotNull(carrierAddress(it)) }
    override fun toString() = "NativeMmsProjectionAccount(redacted)"
}

internal data class NativeMmsProviderAddress(val role: Int, val address: String) {
    override fun toString() = "NativeMmsProviderAddress(role=$role)"
}

internal data class NativeMmsProviderPart(
    val sequence: Int,
    val contentType: String,
    val name: String,
    val contentId: String?,
    val location: String,
    val text: String?,
    val bodyOffset: Int,
    val bodyLength: Int,
) {
    override fun toString() = "NativeMmsProviderPart(sequence=$sequence, length=$bodyLength)"
}

internal class NativeMmsProjectionPlan(
    val subscriptionId: Int,
    val marker: String,
    val messageId: String,
    val carrierTransactionId: String,
    val retrieveTransactionId: String?,
    val reviewedRetrieval: Boolean,
    val stagedKey: String,
    val noticeTransactionId: String,
    val noticeLocation: String,
    val dateSeconds: Long,
    val mediaType: String,
    val subject: String?,
    val participants: Set<String>,
    val addresses: List<NativeMmsProviderAddress>,
    val parts: List<NativeMmsProviderPart>,
    val pdu: ByteArray,
) {
    override fun toString() = "NativeMmsProjectionPlan(redacted)"
}

/** Plans exactly one enrolled SIM's provider transaction, without writing or rendering any data. */
internal fun planNativeMmsProjection(
    source: NativeMmsProjectionSource,
    account: NativeMmsProjectionAccount,
    reviewedRetrieval: Boolean = true,
): NativeMmsProjectionPlan? {
    if (source.subscriptionId != account.subscriptionId || !STAGED_KEY.matches(source.key)) return null
    val message = decodeNativeMmsRetrieve(source.pdu, MAX_NATIVE_MMS_PDU_BYTES) as? NativeMmsRetrieve.Message ?: return null
    return runCatching {
        val sender = requireNotNull(message.recipients.from?.let(::carrierAddress))
        val to = message.recipients.to.map { requireNotNull(carrierAddress(it)) }.distinct()
        val cc = message.recipients.cc.map { requireNotNull(carrierAddress(it)) }.distinct()
        val bcc = message.recipients.bcc.map { requireNotNull(carrierAddress(it)) }.distinct()
        val visible = (to + cc).toSet()
        val own = account.ownLine
        // For a group, verify the local recipient instead of guessing from unrelated or addressless data.
        val participants = if (visible.size > 1 || cc.isNotEmpty() || bcc.isNotEmpty()) {
            require(own != null && (own in visible || own in bcc))
            (visible + sender) - own
        } else {
            require(visible.isEmpty() || own == null || own in visible)
            setOf(sender)
        }
        require(participants.isNotEmpty())
        val addresses = listOf(NativeMmsProviderAddress(0x89, sender)) +
            to.map { NativeMmsProviderAddress(0x97, it) } + cc.map { NativeMmsProviderAddress(0x82, it) } +
            bcc.map { NativeMmsProviderAddress(0x81, it) }
        val parts = message.parts.mapIndexed { index, part ->
            require(part.transferEncoding?.lowercase(Locale.ROOT) in DIRECT_ENCODINGS)
            val type = if (part.mediaType == "image/jpg") "image/jpeg" else part.mediaType
            val extension = requireNotNull(PROJECTABLE_MIME_TYPES[type])
            val name = part.name?.let { it.takeIf(SAFE_NAME::matches) } ?: "attachment-${index + 1}.$extension"
            val location = part.contentLocation?.also { require(SAFE_NAME.matches(it)) } ?: name
            val id = part.contentId?.also { require(CONTENT_ID.matches(it) && it.startsWith('<') == it.endsWith('>')) }
            val text = if (type == "application/smil" || type == "text/plain") {
                require(part.bodyLength <= MAX_TEXT_PART)
                decodedPart(source.pdu, part)
            } else null
            NativeMmsProviderPart(index, type, name, id, location, text, part.bodyOffset, part.bodyLength)
        }
        require(parts.map { it.location }.distinct().size == parts.size)
        val contentIds = parts.mapNotNull { it.contentId?.trim('<', '>') }
        require(contentIds.distinct().size == contentIds.size)
        message.rootPart?.let { root ->
            require(root.trim('<', '>') in contentIds || parts.any { it.location == root })
        }
        val smil = parts.filter { it.contentType == "application/smil" }
        require(smil.size <= 1)
        smil.singleOrNull()?.let {
            validateSmil(checkNotNull(it.text), parts.map { part -> part.location }.toSet(), contentIds.toSet())
        }
        val carrierTransaction = message.transactionId ?: source.noticeTransactionId
        NativeMmsProjectionPlan(account.subscriptionId, "nova-mms-${source.key}", message.messageId, carrierTransaction,
            message.transactionId, reviewedRetrieval, source.key, source.noticeTransactionId, source.noticeLocation, message.carrierDateSeconds, message.mediaType,
            message.subject, participants, addresses, parts,
            source.pdu)
    }.getOrNull()
}

internal fun carrierAddress(value: String): String? {
    val original = value.removeSuffix("/TYPE=PLMN")
    val number = original.filterNot { it in " ()-" }
    if (PHONE.matches(number)) return number
    if (!EMAIL.matches(original)) return null
    return original.substringBeforeLast('@') + "@" + original.substringAfterLast('@').lowercase(Locale.ROOT)
}

private fun decodedPart(pdu: ByteArray, part: NativeMmsRetrievedPart): String {
    val charset = when (part.charset) {
        null, 106 -> Charsets.UTF_8
        3 -> Charsets.US_ASCII
        4 -> Charsets.ISO_8859_1
        else -> error("Unsupported MMS text character set.")
    }
    return charset.newDecoder().decode(ByteBuffer.wrap(pdu, part.bodyOffset, part.bodyLength)).toString()
}

private fun validateSmil(xml: String, locations: Set<String>, ids: Set<String>) {
    val parser = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isXIncludeAware = false
        isExpandEntityReferences = false
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().apply {
        setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External MMS media is unavailable.") }
        setErrorHandler(object : org.xml.sax.helpers.DefaultHandler() {
            override fun error(error: org.xml.sax.SAXParseException) { throw error }
            override fun fatalError(error: org.xml.sax.SAXParseException) { throw error }
        })
    }
    val document = parser.parse(InputSource(StringReader(xml)))
    require(document.documentElement.localName == "smil" && document.getElementsByTagName("*").length <= 64)
    val elements = document.getElementsByTagName("*")
    for (index in 0 until elements.length) {
        val element = elements.item(index)
        require(element.localName in STATIC_SMIL_ELEMENTS)
        val attributes = element.attributes
        for (attributeIndex in 0 until attributes.length) {
            val attribute = attributes.item(attributeIndex)
            val name = attribute.localName
            val value = attribute.nodeValue
            if (attribute.namespaceURI == XMLConstants.XMLNS_ATTRIBUTE_NS_URI) continue
            require(attribute.namespaceURI == null && name in STATIC_SMIL_ATTRIBUTES)
            if (name == "src") require(if (value.startsWith("cid:")) value.removePrefix("cid:") in ids else value in locations)
            else require(!value.contains("url(", true) && !value.contains("://"))
        }
    }
}

private const val MAX_TEXT_PART = 65_536
private val STAGED_KEY = Regex("[a-f0-9]{64}")
private val SAFE_NAME = Regex("[a-zA-Z0-9][a-zA-Z0-9._ -]{0,95}")
private val CONTENT_ID = Regex("<?[a-zA-Z0-9][a-zA-Z0-9._@+-]{0,95}>?")
private val PHONE = Regex("\\+?[0-9]{3,20}")
private val EMAIL = Regex("[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9.-]{1,160}\\.[a-zA-Z]{2,20}")
private val DIRECT_ENCODINGS = setOf(null, "binary", "7bit", "8bit")
private val PROJECTABLE_MIME_TYPES = mapOf("text/plain" to "txt", "application/smil" to "smil",
    "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp",
    "audio/amr" to "amr", "audio/mpeg" to "mp3", "audio/aac" to "aac", "video/3gpp" to "3gp", "video/mp4" to "mp4")
private val STATIC_SMIL_ELEMENTS = setOf("smil", "head", "layout", "root-layout", "region", "body", "par", "text",
    "img", "audio", "video", "ref", "seq")
private val STATIC_SMIL_ATTRIBUTES = setOf("id", "src", "dur", "begin", "end", "region", "fit", "height", "width",
    "top", "left", "bottom", "right", "background-color", "backgroundColor", "z-index")
