package uk.co.traynor.privategallery.core.companion

import java.util.UUID

/** A bounded, data-free intent marker for the exact opted-in launcher chat.
 * No question text, local answer, message identifier, consent or cloud grant.
 */
internal object CompanionLocalRefreshCodec {
    fun encode(threadId: String, intent: CompanionLocalIntent): ByteArray {
        require(UUID.fromString(threadId).toString() == threadId)
        return "1:$threadId:${intent.name}".encodeToByteArray()
    }

    fun decode(bytes: ByteArray, expectedThreadId: String): CompanionLocalIntent? {
        if (bytes.size !in 1..100) return null
        return runCatching {
            require(UUID.fromString(expectedThreadId).toString() == expectedThreadId)
            val parts = bytes.decodeToString(throwOnInvalidSequence = true).split(':')
            require(parts.size == 3 && parts[0] == "1" && parts[1] == expectedThreadId)
            CompanionLocalIntent.entries.singleOrNull { it.name == parts[2] }
        }.getOrNull()
    }
}
