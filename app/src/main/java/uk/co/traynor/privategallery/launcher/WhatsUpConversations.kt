package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.core.guardian.GuardianConversationKey
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

/** Guardian supplies metadata only; this projection neither loads nor holds a message body. */
internal data class WhatsUpConversationEntry(
    val thread: GuardianConversationKey?,
    val newestId: String,
    val arrivedAt: Long,
    val title: String,
    val status: String,
    val count: Int,
)

internal fun whatsUpConversationEntries(
    rows: List<GuardianInboxRow>, showSenders: Boolean,
): List<WhatsUpConversationEntry> {
    fun entry(thread: GuardianConversationKey?, messages: List<GuardianInboxRow>): WhatsUpConversationEntry {
        val newest = messages.maxBy { it.arrivedAt }
        val status = when (newest.section) {
            GuardianInboxSection.COOLING -> "Cooling down · content hidden"
            GuardianInboxSection.PENDING -> "Awaiting analysis · content hidden"
            GuardianInboxSection.PROTECTED -> "Protected · content hidden"
            GuardianInboxSection.READY -> "Ready for review"
            GuardianInboxSection.HISTORY -> "Archived capture"
        }
        return WhatsUpConversationEntry(thread, newest.id, newest.arrivedAt,
            newest.senderName?.takeIf { showSenders && it.isNotBlank() } ?: "Captured conversation",
            status, messages.size)
    }
    val grouped = rows.filter { it.conversation != null }.groupBy { checkNotNull(it.conversation) }
    return (grouped.map { (thread, messages) -> entry(thread, messages) } +
        rows.filter { it.conversation == null }.map { entry(null, listOf(it)) })
        .sortedByDescending { it.arrivedAt }
}
