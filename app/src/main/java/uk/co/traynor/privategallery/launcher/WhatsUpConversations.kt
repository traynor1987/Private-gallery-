package uk.co.traynor.privategallery.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.os.UserManager
import android.provider.ContactsContract
import java.security.MessageDigest
import java.util.HexFormat
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_MESSENGER_ACCOUNT
import uk.co.traynor.privategallery.core.guardian.GUARDIAN_WHATSAPP
import uk.co.traynor.privategallery.core.guardian.GuardianAssessment
import uk.co.traynor.privategallery.core.guardian.GuardianAssessmentReason
import uk.co.traynor.privategallery.core.guardian.GuardianConversationKey
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.GuardianTrustedContactKey
import uk.co.traynor.privategallery.core.guardian.guardianStablePersonId
import uk.co.traynor.privategallery.core.guardian.mayShowWhatsUpBody
import uk.co.traynor.privategallery.core.guardian.mayOpenInWhatsUpThread

internal data class WhatsUpConversationKey(
    val thread: GuardianConversationKey?,
    val captureAccount: String?,
    val isolatedId: String? = null,
    val group: Boolean? = null,
)

/** Reader-only projection. Unlike a notification preview, it may use a verified
 * AI result for an otherwise unflagged, low-context capture. Never a trust override. */
internal enum class WhatsUpPreviewState(val label: String) {
    BODY("Message preview"), ANALYSING("Analysing…"), UNASSESSED("Analysis not available"),
    CAUTION("Potentially upsetting · review"), HARMFUL("Potentially harmful · review"),
    PROTECTED("Protected message"), COOLING("Cooling down · protected"),
    CONCEALED("Preview concealed"), UNAVAILABLE("Preview unavailable"),
}
internal data class WhatsUpListPreview(val state: WhatsUpPreviewState, val text: String? = null,
    val verifiedNeutral: Boolean = false) {
    override fun toString() = "WhatsUpListPreview(${state.name}, redacted)"
}

internal fun GuardianInboxRow.mayShowVerifiedListPreview(): Boolean =
    mayShowWhatsUpBody() || (captureAccount != null && partialCapture == false &&
        assessment == GuardianAssessment.UNCERTAIN && assessmentReason == GuardianAssessmentReason.INSUFFICIENT_CONTEXT &&
        mayOpenInWhatsUpThread())

internal fun GuardianInboxRow.listPreviewFallback(): WhatsUpPreviewState = when {
    section == GuardianInboxSection.COOLING || remainingMillis > 0 -> WhatsUpPreviewState.COOLING
    section == GuardianInboxSection.PROTECTED || whatsUpHeld ||
        ownerLabel == GuardianAssessment.UPSETTING || originalAssessment == GuardianAssessment.UPSETTING ||
        assessment == GuardianAssessment.UPSETTING || assessmentReason == GuardianAssessmentReason.CONCERNING_CUE ||
        patterns.orEmpty().isNotEmpty() && !mayShowWhatsUpBody() -> WhatsUpPreviewState.PROTECTED
    section == GuardianInboxSection.PENDING -> WhatsUpPreviewState.ANALYSING
    mayShowWhatsUpBody() -> WhatsUpPreviewState.UNAVAILABLE
    else -> WhatsUpPreviewState.UNASSESSED
}

internal data class WhatsUpConversationEntry(
    val key: WhatsUpConversationKey,
    val messages: List<GuardianInboxRow>,
    val sourceIds: Set<String>,
    val newestId: String,
    val arrivedAt: Long,
    val messageAt: Long,
    val title: String,
    val status: String,
    val count: Int,
    val preview: String?,
    val unreadCount: Int,
    val avatarInitials: String?,
    val avatarPhone: String?,
    val trustKeys: Set<GuardianTrustedContactKey>,
    val previewState: WhatsUpPreviewState = if (preview != null) WhatsUpPreviewState.BODY else WhatsUpPreviewState.UNAVAILABLE,
) {
    val thread get() = key.thread
    val captureAccount get() = key.captureAccount
    val stableId = key.isolatedId?.let { "capture:$it" } ?: run {
        val fields = listOf(thread?.app, thread?.profile?.toString(), thread?.conversation, key.captureAccount, key.group?.toString())
        val identity = fields.joinToString("") { if (it == null) "-" else "${it.length}:$it" }
        "conversation:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()))
    }
}

internal fun WhatsUpConversationEntry.isConcealed(concealment: Map<String, Set<String>>): Boolean =
    stableId in concealment || concealment.values.any { ids -> ids.any(sourceIds::contains) }

/** Trust is resolved against the verified aliases of this account only.
 * Legacy captures without account provenance can still be opened explicitly. */
internal fun WhatsUpConversationEntry.openedIds(
    trusted: Set<GuardianTrustedContactKey>, explicit: Set<String>,
): Set<String> {
    val trustedThread = trustKeys.any(trusted::contains)
    return messages.filter { row ->
        row.id in explicit || (trustedThread && row.captureAccount == captureAccount &&
            row.conversation?.profile == thread?.profile && row.conversation?.app == thread?.app &&
            row.whatsUpIdentity?.group != true &&
            (captureAccount != GUARDIAN_MESSENGER_ACCOUNT || messengerDirectId(row) == thread?.conversation))
    }.mapTo(hashSetOf()) { it.id }
}

/**
 * This ID set is only for the owner's explicit on-device reassess action. Unlike openedIds,
 * it can ask the local classifier to review an account-less historical WhatsApp record when an
 * exact previously trusted stable person key, app and profile match a currently verified thread.
 * It does NOT grant trust, reveal content, confer account provenance, or authorize notifications.
 * A shortcut-only, ambiguous account, group, owner-labelled, held or concerning row stays excluded.
 */
internal fun WhatsUpConversationEntry.localReassessmentIds(trusted: Set<GuardianTrustedContactKey>): Set<String> {
    val verified = trustKeys.intersect(trusted)
    if (verified.isEmpty()) return emptySet()
    val alreadyEligible = openedIds(trusted, emptySet())
    if (captureAccount !in whatsUpAccounts || key.group != false || thread?.app != GUARDIAN_WHATSAPP) {
        return alreadyEligible
    }
    return alreadyEligible + messages.asSequence().filter { row ->
        row.captureAccount == null && verified.any { it.account == captureAccount && it.thread == row.conversation } &&
            row.whatsUpIdentity?.let { identity ->
                !identity.group && row.conversation?.conversation?.let(identity.directAliases::contains) == true &&
                    verified.map { it.thread.conversation }.containsAll(identity.directAliases)
            } != false &&
            row.section !in setOf(GuardianInboxSection.COOLING, GuardianInboxSection.PROTECTED) &&
            row.remainingMillis == 0L && !row.whatsUpHeld && row.ownerLabel == null &&
            row.partialCapture != true && row.assessment != GuardianAssessment.UPSETTING &&
            row.originalAssessment != GuardianAssessment.UPSETTING &&
            row.assessmentReason != GuardianAssessmentReason.CONCERNING_CUE && row.patterns.orEmpty().isEmpty()
    }.map { it.id }.toSet()
}

private val whatsUpAccounts = setOf("MAIN_WHATSAPP", "DUAL_MESSENGER")
private val whatsUpMessageOrder = compareBy<GuardianInboxRow>({ it.time }, { it.arrivedAt }, { it.id })
private val whatsUpEntryOrder = compareByDescending<WhatsUpConversationEntry> { it.messageAt }
    .thenByDescending { it.arrivedAt }.thenBy { it.newestId }
private val whatsUpPhone = Regex("""\+[1-9][0-9]{6,14}""")
private val whatsUpSpaces = Regex("""\s+""")

internal fun whatsUpConversationEntries(
    rows: List<GuardianInboxRow>, showSenders: Boolean,
    safePreviews: Map<String, String> = emptyMap(), readIds: Set<String> = emptySet(),
    listPreviews: Map<String, WhatsUpListPreview> = emptyMap(),
): List<WhatsUpConversationEntry> {
    val unique = rows.distinctBy { it.id }
    val accountsByProfile = unique.filter { it.conversation?.app == GUARDIAN_WHATSAPP && it.captureAccount in whatsUpAccounts }
        .groupBy { it.conversation?.profile }
        .mapValues { (_, captures) -> captures.mapNotNull { it.captureAccount }.distinct().singleOrNull() }
    fun account(row: GuardianInboxRow): String? =
        row.captureAccount ?: row.conversation?.takeIf { it.app == GUARDIAN_WHATSAPP }?.let { accountsByProfile[it.profile] }

    return unique.groupBy { row ->
        val thread = row.conversation
        Triple(thread?.app, thread?.profile, account(row))
    }.flatMap { (scope, captures) ->
        val aliases = WhatsUpAliases(captures.takeIf { scope.first == GUARDIAN_WHATSAPP }.orEmpty())
        val conversations = if (scope.first == GUARDIAN_MESSENGER && scope.third == GUARDIAN_MESSENGER_ACCOUNT) {
            messengerConversations(captures)
        } else captures.groupBy { row -> aliases.key(row, scope.third) }
        conversations.map { (key, messages) ->
            whatsUpEntry(key, messages, aliases, showSenders, safePreviews, readIds, listPreviews)
        }
    }.sortedWith(whatsUpEntryOrder)
}

/** Session-only immutable projection cache. Alias resolution may merge/split threads
 * within one app/profile, so that whole identity partition is recomputed on a
 * change. Other partitions and unchanged conversation objects keep their identity.
 * No bodies beyond the already admitted list previews; discard on reader lock. */
internal class WhatsUpConversationMemo {
    private data class Scope(val app: String?, val profile: Long?)
    private data class Part(val rows: List<GuardianInboxRow>, val showSenders: Boolean,
        val readIds: Set<String>, val previews: Map<String, WhatsUpListPreview>,
        val entries: List<WhatsUpConversationEntry>)
    private var parts: Map<Scope, Part> = emptyMap()

    fun clear() { parts = emptyMap() }

    fun update(rows: List<GuardianInboxRow>, showSenders: Boolean, readIds: Set<String>,
        previews: Map<String, WhatsUpListPreview>): List<WhatsUpConversationEntry> {
        val grouped = rows.distinctBy { it.id }.groupBy { Scope(it.conversation?.app, it.conversation?.profile) }
        parts = grouped.mapValues { (scope, members) ->
            val ids = members.mapTo(hashSetOf()) { it.id }
            val localReadIds = readIds.intersect(ids)
            val localPreviews = previews.filterKeys(ids::contains)
            val previous = parts[scope]
            if (previous != null && previous.rows == members && previous.showSenders == showSenders &&
                previous.readIds == localReadIds && previous.previews == localPreviews) previous
            else {
                val old = previous?.entries.orEmpty().associateBy { it.stableId }
                val next = whatsUpConversationEntries(members, showSenders,
                    readIds = localReadIds, listPreviews = localPreviews).map { entry ->
                    old[entry.stableId]?.takeIf { it == entry } ?: entry
                }
                Part(members, showSenders, localReadIds, localPreviews, next)
            }
        }
        return parts.values.flatMap { it.entries }.sortedWith(whatsUpEntryOrder)
    }
}

/** A Messenger shortcut alone conveys a conversation, never a trusted caller or account. */
private fun messengerDirectId(row: GuardianInboxRow): String? {
    val shortcut = row.conversation?.conversation?.takeIf { it.startsWith("shortcut:") } ?: return null
    val person = row.whatsUpIdentity?.takeUnless { it.group }?.directAliases
        ?.singleOrNull { it.startsWith("person-key:") } ?: return null
    if (!person.guardianStablePersonId()) return null
    val encoded = "${shortcut.length}:$shortcut${person.length}:$person".toByteArray()
    return "messenger-direct:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded))
}

private fun messengerConversations(rows: List<GuardianInboxRow>): Map<WhatsUpConversationKey, List<GuardianInboxRow>> {
    val directIds = rows.associate { it.id to messengerDirectId(it) }
    val shortcuts = rows.groupBy { it.conversation }.mapValues { (_, captures) ->
        captures.any { it.whatsUpIdentity?.group == true } to captures.mapNotNull { directIds[it.id] }.toSet()
    }
    return rows.groupBy { row ->
        val origin = row.conversation
        val (groupSeen, directs) = shortcuts.getValue(origin)
        val direct = directIds[row.id] ?: directs.singleOrNull().takeIf { row.whatsUpIdentity == null }
        when {
            origin == null -> WhatsUpConversationKey(null, GUARDIAN_MESSENGER_ACCOUNT, isolatedId = row.id)
            row.whatsUpIdentity?.group == true -> WhatsUpConversationKey(origin, GUARDIAN_MESSENGER_ACCOUNT, group = true)
            groupSeen && row.whatsUpIdentity == null && directs.isEmpty() ->
                WhatsUpConversationKey(origin, GUARDIAN_MESSENGER_ACCOUNT, group = true)
            groupSeen -> WhatsUpConversationKey(null, GUARDIAN_MESSENGER_ACCOUNT, isolatedId = row.id)
            direct != null -> WhatsUpConversationKey(origin.copy(conversation = direct), GUARDIAN_MESSENGER_ACCOUNT, group = false)
            else -> WhatsUpConversationKey(origin, GUARDIAN_MESSENGER_ACCOUNT, group = row.whatsUpIdentity?.group)
        }
    }
}

/** Pair two Android Person identifiers only after seeing both on one unambiguous direct capture. */
private class WhatsUpAliases(rows: List<GuardianInboxRow>) {
    private data class ShortcutSightings(val groupSeen: Boolean, val directs: Set<String>)

    private val directByUri: Map<String, String>
    private val uriByDirect: Map<String, String>
    private val conflictingAliases: Set<String>
    private val shortcuts: Map<String, ShortcutSightings>

    init {
        val pairs = rows.mapNotNull { row ->
            val identities = directWitness(row) ?: return@mapNotNull null
            val key = identities.singleOrNull { it.startsWith("person-key:") } ?: return@mapNotNull null
            val uri = identities.singleOrNull { it.startsWith("person-uri:") } ?: return@mapNotNull null
            uri to key
        }.distinct()
        val keysByUri = pairs.groupBy({ it.first }, { it.second })
        val urisByKey = pairs.groupBy({ it.second }, { it.first })
        directByUri = keysByUri.mapNotNull { (uri, keys) ->
            val key = keys.singleOrNull()?.takeIf { urisByKey[it]?.singleOrNull() == uri } ?: return@mapNotNull null
            uri to key
        }.toMap()
        uriByDirect = directByUri.entries.associate { (uri, direct) -> direct to uri }
        conflictingAliases = pairs.filter { (uri, key) -> directByUri[uri] != key }
            .flatMap { (uri, key) -> listOf(uri, key) }.toSet()
        shortcuts = rows.filter { it.conversation?.conversation?.startsWith("shortcut:") == true }
            .groupBy { checkNotNull(it.conversation).conversation }
            .mapValues { (_, captures) ->
                ShortcutSightings(captures.any { it.whatsUpIdentity?.group == true }, captures.mapNotNull(::observedDirect).toSet())
            }
    }

    fun key(row: GuardianInboxRow, account: String?): WhatsUpConversationKey {
        val thread = row.conversation
            ?.takeIf { it.app.isNotBlank() && it.profile >= 0 && it.conversation.isNotBlank() &&
                (!it.conversation.startsWith("notification:") || observedDirect(row) != null) }
            ?: return WhatsUpConversationKey(null, account, isolatedId = row.id)
        val id = thread.conversation
        if (id.guardianStablePersonId() && row.whatsUpIdentity?.group != true) {
            return WhatsUpConversationKey(thread.copy(conversation = canonical(id)), account, group = false)
        }
        val sightings = shortcuts[id]
        if (row.whatsUpIdentity?.group == true) return WhatsUpConversationKey(thread, account, group = true)
        if (sightings?.groupSeen == true) {
            return if (row.whatsUpIdentity == null && sightings.directs.isEmpty()) WhatsUpConversationKey(thread, account, group = true)
                else WhatsUpConversationKey(null, account, isolatedId = row.id)
        }
        val direct = observedDirect(row) ?: sightings?.directs?.singleOrNull()
            ?.takeIf { row.whatsUpIdentity == null }
        if (direct != null) return WhatsUpConversationKey(thread.copy(conversation = direct), account, group = false)
        if (sightings?.directs?.isNotEmpty() == true || row.whatsUpIdentity?.group == false) {
            return WhatsUpConversationKey(null, account, isolatedId = row.id)
        }
        return WhatsUpConversationKey(thread, account)
    }

    fun phone(key: WhatsUpConversationKey): String? {
        val id = key.thread?.takeIf { key.group == false && it.app == GUARDIAN_WHATSAPP }?.conversation ?: return null
        val uri = uriByDirect[id] ?: id
        return uri.removePrefix("person-uri:tel:").takeIf { uri.startsWith("person-uri:tel:") && whatsUpPhone.matches(it) }
    }

    fun trustKeys(key: WhatsUpConversationKey, captures: List<GuardianInboxRow>): Set<GuardianTrustedContactKey> {
        if (key.captureAccount == GUARDIAN_MESSENGER_ACCOUNT) {
            val thread = key.thread ?: return emptySet()
            return if (key.group == false && captures.any { messengerDirectId(it) == thread.conversation })
                setOf(GuardianTrustedContactKey(thread, GUARDIAN_MESSENGER_ACCOUNT)) else emptySet()
        }
        val account = key.captureAccount?.takeIf { it in whatsUpAccounts } ?: return emptySet()
        val thread = key.thread?.takeIf { key.group == false && it.app == GUARDIAN_WHATSAPP &&
            it.conversation.guardianStablePersonId() && it.conversation !in conflictingAliases } ?: return emptySet()
        val id = thread.conversation
        if (captures.none { it.captureAccount == account && observedDirect(it) == id }) return emptySet()
        return listOfNotNull(id, uriByDirect[id]).mapTo(linkedSetOf()) {
            GuardianTrustedContactKey(thread.copy(conversation = it), account)
        }
    }

    private fun canonical(id: String): String = directByUri[id] ?: id

    private fun observedDirect(row: GuardianInboxRow): String? =
        directWitness(row)?.map(::canonical)?.distinct()?.singleOrNull()

    private fun directWitness(row: GuardianInboxRow): Set<String>? {
        val id = row.conversation?.takeIf { it.app == GUARDIAN_WHATSAPP }?.conversation ?: return null
        val witness = row.whatsUpIdentity?.takeIf { !it.group } ?: return null
        return witness.directAliases.takeIf {
            it.isNotEmpty() && it.size <= 2 && it.all(String::guardianStablePersonId) &&
                (id.startsWith("shortcut:") || id in it ||
                    (id.startsWith("notification:") && row.captureAccount in whatsUpAccounts))
        }
    }
}

// Presentation only. A notification title, with or without its count, is never a join key.
private val whatsUpSummaryCount = Regex("""(?i)\s+\(\s*[0-9]{1,6}\s+(?:new\s+)?messages?\s*\)$""")

private fun whatsUpEntry(
    key: WhatsUpConversationKey, captures: List<GuardianInboxRow>, aliases: WhatsUpAliases,
    showSenders: Boolean, safePreviews: Map<String, String>, readIds: Set<String>,
    listPreviews: Map<String, WhatsUpListPreview>,
): WhatsUpConversationEntry {
    val byRepost = captures.groupBy { message ->
        message.whatsUpRepost?.takeIf { key.group == false } ?: message.id
    }
    val messages = byRepost.values.flatMap { copies ->
        // One record per original Android identity provides a unique alias match. Keep ambiguous matches separate.
        if (copies.map { it.conversation }.distinct().size == copies.size) listOf(copies) else copies.map(::listOf)
    }.map { copies ->
        val message = copies.maxWith(compareBy<GuardianInboxRow>(::whatsUpProtection)
            .thenBy { it.remainingMillis }
            // Prefer original account evidence among equally protected copies.
            // The representative still brings its own assessment and consent state.
            .thenBy { key.captureAccount != null && it.captureAccount == key.captureAccount }
            .then(whatsUpMessageOrder))
        message.copy(whatsUpRead = copies.any { it.whatsUpRead || it.id in readIds })
    }.sortedWith(whatsUpMessageOrder)
    val newest = messages.last()
    val name = if (showSenders) messages.asReversed().firstNotNullOfOrNull {
        (if (key.group == true) it.whatsUpIdentity?.groupName else it.senderName)
            ?.trim()?.replace(whatsUpSummaryCount, "")?.takeIf(String::isNotBlank)
    } else null
    val initials = name?.split(whatsUpSpaces)?.take(2)?.mapNotNull { word ->
        word.codePoints().findFirst().takeIf { it.isPresent }?.asInt?.let(Character::toUpperCase)
            ?.let { String(Character.toChars(it)) }
    }?.joinToString("")?.takeIf(String::isNotBlank)
    val status = when (newest.section) {
        GuardianInboxSection.COOLING -> "Cooling down · content hidden"
        GuardianInboxSection.PENDING -> "Awaiting analysis · content hidden"
        GuardianInboxSection.PROTECTED -> "Protected · content hidden"
        GuardianInboxSection.READY -> "Ready for review"
        GuardianInboxSection.HISTORY -> "Archived capture"
    }
    val projected = listPreviews[newest.id]
    val fallback = newest.listPreviewFallback()
    val protected = fallback in setOf(WhatsUpPreviewState.PROTECTED, WhatsUpPreviewState.COOLING)
    val text = (if (projected != null) projected.text?.takeIf {
        projected.state == WhatsUpPreviewState.BODY && !protected &&
            (newest.mayShowWhatsUpBody() || projected.verifiedNeutral && newest.mayShowVerifiedListPreview())
    } else safePreviews[newest.id]?.takeIf { newest.mayShowWhatsUpBody() })
        ?.replace(whatsUpSpaces, " ")?.trim()?.takeIf(String::isNotEmpty)
    return WhatsUpConversationEntry(
        key = key, messages = messages, sourceIds = captures.mapTo(linkedSetOf()) { it.id },
        newestId = newest.id, arrivedAt = newest.arrivedAt, messageAt = newest.time,
        title = name ?: if (key.group == true) "Captured group" else "Captured conversation",
        status = status, count = messages.size,
        preview = text,
        previewState = if (text != null) WhatsUpPreviewState.BODY else if (protected) fallback
            else projected?.state?.takeUnless { it == WhatsUpPreviewState.BODY } ?: fallback,
        unreadCount = messages.count { !it.whatsUpRead },
        avatarInitials = initials, avatarPhone = aliases.phone(key).takeIf { showSenders },
        trustKeys = aliases.trustKeys(key, captures),
    )
}

private fun whatsUpProtection(row: GuardianInboxRow) = when {
    row.section == GuardianInboxSection.COOLING -> 4
    row.section == GuardianInboxSection.PROTECTED || row.whatsUpHeld -> 3
    row.section == GuardianInboxSection.PENDING -> 2
    !row.mayShowWhatsUpBody() -> 1
    else -> 0
}

/** Called off the UI thread after authorization. Contacts permission is optional. */
internal fun whatsUpContactPicture(context: Context, entry: WhatsUpConversationEntry): Bitmap? {
    val phone = entry.avatarPhone?.takeIf(whatsUpPhone::matches) ?: return null
    val thread = entry.thread?.takeIf { it.app == GUARDIAN_WHATSAPP } ?: return null
    if (entry.key.captureAccount !in setOf(null, "MAIN_WHATSAPP") ||
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null

    return runCatching {
        val profile = context.getSystemService(UserManager::class.java)?.getSerialNumberForUser(Process.myUserHandle())
        if (thread.profile != profile) return@runCatching null
        val resolver = context.contentResolver
        val lookup = ContactsContract.PhoneLookup.CONTENT_FILTER_URI.buildUpon().appendPath(phone).build()
        val columns = arrayOf(ContactsContract.PhoneLookup.CONTACT_ID, ContactsContract.PhoneLookup.NORMALIZED_NUMBER)
        val ids = resolver.query(lookup, columns, null, null, null)?.use { cursor ->
            buildSet {
                while (cursor.moveToNext()) if (cursor.getString(1) == phone) add(cursor.getLong(0))
            }
        }
        val id = ids?.singleOrNull()?.takeIf { it > 0L } ?: return@runCatching null
        val contact = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)
        val bytes = ContactsContract.Contacts.openContactPhotoInputStream(resolver, contact)
            ?.use { it.readNBytes(256 * 1024 + 1) }?.takeIf { it.size <= 256 * 1024 } ?: return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return@runCatching null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 256) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()
}
