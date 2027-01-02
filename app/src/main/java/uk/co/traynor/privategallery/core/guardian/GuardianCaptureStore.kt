package uk.co.traynor.privategallery.core.guardian

import uk.co.traynor.privategallery.launcher.WhatsUpConversationEntry
import uk.co.traynor.privategallery.launcher.isConcealed
import uk.co.traynor.privategallery.launcher.WhatsUpListPreview
import uk.co.traynor.privategallery.launcher.WhatsUpPreviewState
import uk.co.traynor.privategallery.launcher.mayShowVerifiedListPreview
import uk.co.traynor.privategallery.launcher.listPreviewFallback
import uk.co.traynor.privategallery.launcher.ConversationMessageEvidence
import uk.co.traynor.privategallery.launcher.conversationEvidence

import android.content.Context
import uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
import uk.co.traynor.privategallery.core.companion.CompanionMessageTarget
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.companion.CompanionPracticalOfferPolicy
import uk.co.traynor.privategallery.launcher.ConversationEvidenceKind
import uk.co.traynor.privategallery.launcher.concern
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy
import android.os.SystemClock
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisLedger
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisPolicy
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisReply
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.backup.PortableNovaMessageMemory
import uk.co.traynor.privategallery.core.backup.PortableNovaAdvisory
import uk.co.traynor.privategallery.core.backup.NovaMemoryRestoreResult
import uk.co.traynor.privategallery.core.brain.CloudLesson
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import java.util.UUID
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class GuardianCaptureEntry(val time: Long, val sender: String, val text: String, val displayName: String? = null)

internal data class GuardianCaptureEvent(
    val profileSerial: Long,
    val conversation: String,
    val observedAt: Long,
    val entries: List<GuardianCaptureEntry>,
    val app: String = GUARDIAN_WHATSAPP,
    val sensitivity: GuardianSensitivity = GuardianSensitivity.STANDARD,
    val holdUncertain: Boolean = false,
    val requiresContactConsent: Boolean = false,
    val captureAccount: String? = null,
    val whatsUpIdentity: GuardianWhatsUpIdentity? = null,
    val captureAliases: Set<String> = emptySet(),
)

internal data class GuardianCaptureResult(val added: Int, val retained: Int, val partial: Boolean, val allDurable: Boolean = false, val addedIds: Set<String> = emptySet())

internal data class GuardianCaptureDiagnostics(
    val lastCaptureAt: Long?,
    val decision: String?,
    val lastCloudAt: Long?,
)

internal data class GuardianInboxRow(
    val id: String, val time: Long, val section: GuardianInboxSection, val remainingMillis: Long,
    val assessment: GuardianAssessment? = null,
    val senderName: String? = null,
    val arrivedAt: Long = time,
    val conversation: GuardianConversationKey? = null,
    val availableAfter: Long? = null,
    val ownerLabel: GuardianAssessment? = null,
    val patterns: Set<NovaBrainPattern>? = null,
    val originalAssessment: GuardianAssessment? = assessment,
    val reviewed: Boolean = false,
    val savedForTraining: Boolean = false,
    val cloudState: GuardianCloudState? = null,
    val captureAccount: String? = null,
    val partialCapture: Boolean? = null,
    val learningRevisions: Int = 0,
    val localModelVersion: Int? = null,
    val assessmentReason: GuardianAssessmentReason? = null,
    val whatsUpIdentity: GuardianWhatsUpIdentity? = null,
    val whatsUpRepost: String? = null,
    val whatsUpRead: Boolean = false,
    val whatsUpHeld: Boolean = false,
    val adaptiveDismissedKey: String? = null,
    // Practical hints from the encrypted archive are not safety labels or actionable grants.
    val practicalIntents: Set<CompanionLocalIntentPolicy.Intent> = emptySet(),
    // A distinct local history review, not a Guardian override or cloud response.
    val localHistoryPatterns: Set<NovaBrainPattern>? = null,
    val localHistoryReviewSaved: Boolean = false,
    val localHistoryConcernPoints: Int = 0,
    val localHistoryAssessment: GuardianAssessment? = null,
    val insightFeedback: NovaInsightFeedback? = null,
)

internal enum class NovaInsightFeedback(val label: String) {
    FRIENDLY_BANTER("Friendly banter"), UPSET_ME("It upset me"), INCORRECT("Incorrect")
}

internal fun GuardianInboxRow.noticeKind(): GuardianNoticeKind =
    guardianNoticeKind(assessment, if (assessmentReason != null && assessment != GuardianAssessment.UPSETTING)
        emptySet() else patterns.orEmpty())

/** The export only needs section membership and layout-local list keys. */
internal fun guardianDiagnosticRows(rows: List<GuardianInboxRow>): List<GuardianInboxRow> =
    rows.mapIndexed { index, row -> GuardianInboxRow("preview-$index", 0, row.section, 0) }

internal data class ScopedMessageCandidate(val conversationId: String, val captureId: String) {
    override fun toString() = "ScopedMessageCandidate(redacted)"
}

internal data class ScopedMessageAdvisory(val lesson: CloudLesson, val intents: Set<String>, val restored: Boolean = false) {
    override fun toString() = "ScopedMessageAdvisory(redacted)"
}

internal data class LocalHistoryReviewBatch(val saved: Int, val reused: Int, val unavailable: Int)

internal fun eligibleLocalHistoryReview(row: GuardianInboxRow): Boolean =
    row.captureAccount != null && row.partialCapture == false && row.mayShowWhatsUpBody() &&
        !row.whatsUpHeld && row.remainingMillis == 0L &&
        row.section != GuardianInboxSection.COOLING && row.section != GuardianInboxSection.PROTECTED

/** AI may assess a complete low-context capture before preview visibility is decided.
 * This does not reveal its body, remove a hold, or override Guardian. Explicit new automatic
 * consent can admit unflagged, already openable low-context rows (not actual protected rows).
 * History requires its own separate inclusion consent even for otherwise-hidden unflagged rows. */
internal fun eligibleMessageAdvisoryDisplay(row: GuardianInboxRow): Boolean =
    row.captureAccount != null && row.partialCapture == false && row.mayOpenInWhatsUpThread() &&
        !row.whatsUpHeld && row.remainingMillis == 0L &&
        row.section != GuardianInboxSection.COOLING && row.section != GuardianInboxSection.PROTECTED

internal fun eligibleAutomaticMessageSource(row: GuardianInboxRow, includeUnflaggedLowContext: Boolean): Boolean =
    eligibleLocalHistoryReview(row) || (includeUnflaggedLowContext && eligibleMessageAdvisoryDisplay(row))

internal fun eligibleProtectedHistorySource(row: GuardianInboxRow): Boolean =
    row.captureAccount != null && row.partialCapture == false && !row.whatsUpHeld &&
        row.remainingMillis == 0L && row.section != GuardianInboxSection.COOLING

internal fun eligibleScopedMessageSource(row: GuardianInboxRow, automaticFutureOnly: Boolean,
    includeUnflaggedLowContext: Boolean, ownerHistoryProtected: Boolean): Boolean =
    if (automaticFutureOnly) eligibleAutomaticMessageSource(row, includeUnflaggedLowContext)
    else eligibleLocalHistoryReview(row) || (ownerHistoryProtected && eligibleProtectedHistorySource(row))

/** Explicit local history consent is independent of automatic preview admission.
 * Legacy and protected captures may be analysed on-device without revealing their bodies or
 * changing a hold. Concealment and collection pause remain hard exclusions in the store. */
internal fun eligibleOwnerLocalHistoryReview(row: GuardianInboxRow): Boolean =
    row.conversation != null

/** Exact private target selection over a redacted conversation projection. Titles in
 * that projection are deliberately generic; derive the name only from its already
 * decrypted row metadata for matching, without changing the projection or exposing
 * names, avatars or text to the caller. Match before concealment/source-visibility
 * filtering so an ambiguous concealed duplicate still prevents named selection. */
internal fun companionContextTargetThreads(
    entries: List<WhatsUpConversationEntry>, target: CompanionMessageTarget?,
): List<WhatsUpConversationEntry> {
    if (target == null) return entries
    return target.shortlist(entries, { it.captureAccount }, { entry ->
        if (!target.named()) "" else entry.messages.asReversed().firstNotNullOfOrNull {
            (if (entry.key.group == true) it.whatsUpIdentity?.groupName else it.senderName)
                ?.trim()?.replace(companionTargetSummaryCount, "")?.takeIf(String::isNotBlank)
        }?.takeUnless {
            it.equals("Captured conversation", ignoreCase = true) || it.equals("Captured group", ignoreCase = true)
        }.orEmpty()
    })
}

private val companionTargetSummaryCount = Regex("""(?i)\s+\(\s*[0-9]{1,6}\s+(?:new\s+)?messages?\s*\)$""")

internal enum class HistoryCaptureStatus(val label: String) {
    READY("Ready to submit"), SAVED("Already analysed"), COMPLETED_UNAVAILABLE("Previously completed; saved result unavailable · no repeat charge"), CLAIMED("Previously claimed; outcome unconfirmed"),
    LEGACY_CLOUD("Legacy cloud work; no repeat charge"), OUTSIDE_SCOPE("Outside current cloud consent"),
    CONCEALED("Concealed conversation"), PAUSED("Paused collection"),
    PROTECTED("Protected; additional history consent needed"), HELD("Held or cooling; not submitted"),
    UNKNOWN_ACCOUNT("Missing or unverified account provenance"), PARTIAL("Incomplete or unverified capture"),
    SOURCE_NOT_ALLOWED("Source access or contact retention not permitted"), SENSITIVE("Sensitive or unsupported text, credentials or links"),
    DUPLICATE("Duplicate capture"), UNAVAILABLE("Unavailable capture")
}

internal data class HistoryReviewPlan(val statusById: Map<String, HistoryCaptureStatus>) {
    val pending get() = statusById.filterValues { it == HistoryCaptureStatus.READY }.keys.toList()
    val counts get() = statusById.values.groupingBy { it }.eachCount()
    override fun toString() = "HistoryReviewPlan(redacted)"
}

internal data class OwnerHistoryJournal(
    val scopeId: String, val queue: List<String>, val total: Int,
    val saved: Int = 0, val skipped: Int = 0, val unavailable: Int = 0, val unconfirmed: Int = 0,
    val includesProtected: Boolean = false, val inFlight: Boolean = false,
    val consecutiveUnconfirmed: Int = 0,
) {
    init {
        require(scopeId.isNotBlank() && scopeId.length <= 256)
        require(total in 1..16_384 && queue.size <= total && queue.distinct().size == queue.size &&
            queue.all { it.isNotBlank() && it.length <= 256 })
        require(listOf(saved, skipped, unavailable, unconfirmed, consecutiveUnconfirmed).all { it in 0..total })
        require(saved + skipped + unconfirmed == total - queue.size || saved + skipped + unavailable + unconfirmed == total - queue.size)
        require(!inFlight || queue.isNotEmpty())
    }
    fun encode() = JSONObject().put("scope", scopeId).put("queue", JSONArray(queue)).put("total", total)
        .put("saved", saved).put("skipped", skipped).put("unavailable", unavailable).put("unconfirmed", unconfirmed)
        .put("includesProtected", includesProtected).put("inFlight", inFlight).put("consecutive", consecutiveUnconfirmed)
    override fun toString() = "OwnerHistoryJournal(redacted)"
    companion object {
        fun decode(value: JSONObject): OwnerHistoryJournal {
            val items = value.getJSONArray("queue")
            require(items.length() <= 16_384)
            return OwnerHistoryJournal(value.getString("scope"), List(items.length(), items::getString), value.getInt("total"),
                value.getInt("saved"), value.getInt("skipped"), value.getInt("unavailable"), value.getInt("unconfirmed"),
                value.getBoolean("includesProtected"), value.getBoolean("inFlight"), value.getInt("consecutive"))
        }
    }
}

private fun decodeLocalHistoryPatternArray(array: JSONArray): Set<NovaBrainPattern>? {
    if (array.length() > NovaBrainPattern.entries.size) return null
    val labels = linkedSetOf<NovaBrainPattern>()
    for (index in 0 until array.length()) {
        val name = array.optString(index)
        val pattern = NovaBrainPattern.entries.firstOrNull { it.name == name } ?: return null
        if (!labels.add(pattern)) return null
    }
    return labels
}

private fun decodeLocalHistoryV2(stored: JSONObject): Pair<GuardianAssessment, Set<NovaBrainPattern>>? {
    val review = stored.optJSONObject("localHistoryReviewV2") ?: return null
    val assessment = GuardianAssessment.entries.firstOrNull { it.name == review.optString("assessment") } ?: return null
    val labels = decodeLocalHistoryPatternArray(review.optJSONArray("patterns") ?: return null) ?: return null
    if (assessment != GuardianAssessment.UPSETTING && labels.isNotEmpty()) return null
    return assessment to labels
}

private fun decodeLocalHistoryPatterns(stored: JSONObject): Set<NovaBrainPattern>? =
    decodeLocalHistoryV2(stored)?.second ?: stored.optJSONArray("localHistoryReviewV1")?.let(::decodeLocalHistoryPatternArray)

internal enum class GuardianInboxAction { READY, HOLD, ARCHIVE, RESTORE, DELETE }
internal enum class GuardianAdaptiveActionResult { HELD, ALREADY_PROTECTED, REVIEW_CONTROLS, MAIN_ROWS_PAUSED, REJECTED }

internal fun guardianInboxClock(context: Context) = GuardianInboxClock(
    System.currentTimeMillis(), SystemClock.elapsedRealtime(),
    runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1),
)

/** Private, bounded archive. The capture phase exposes aggregate counts only. */
internal class GuardianCaptureStore private constructor(private val context: Context, private val training: Boolean, private val fixture: Boolean = false, private val contacts: Boolean = false, private val validation: Boolean = false, private val phoneShield: Boolean = false, private val callHistory: Boolean = false, private val personalImpact: Boolean = false, private val peace: Boolean = false, private val whatsUpTrust: Boolean = false, private val whatsUpConceal: Boolean = false, private val messengerTrust: Boolean = false, private val analysisLedger: Boolean = false, private val historyJournal: Boolean = false, private val companionReceipts: Boolean = false) {
    constructor(context: Context) : this(context.applicationContext, false)

    private val destination = File(context.noBackupFilesDir, when { companionReceipts -> "nova-companion-pending-receipts-v1.enc"; historyJournal -> "nova-owner-history-journal-v1.enc"; analysisLedger -> "nova-message-analysis-ledger-v1.enc"; messengerTrust -> "whats-up-messenger-trusted-v1.enc"; whatsUpConceal -> "whats-up-concealed-v1.enc"; whatsUpTrust -> "whats-up-trusted-contacts-v1.enc"; peace -> "nova-keep-my-peace-v1.enc"; personalImpact -> "nova-personal-impact-v1.enc"; callHistory -> "guardian-call-history-v1.enc"; phoneShield -> "guardian-phone-shield-v1.enc"; validation -> "nova-brain-validation-v1.enc"; contacts -> "guardian-contacts-v1.enc"; fixture -> "guardian-fixture-v1.enc"; training -> "guardian-learning-v1.enc"; else -> ARCHIVE_NAME })
    private val alias = when { companionReceipts -> "nova-companion-pending-receipts-v1"; historyJournal -> "nova-owner-history-journal-v1"; analysisLedger -> "nova-message-analysis-ledger-v1"; messengerTrust -> "nova-whats-up-messenger-trusted-v1"; whatsUpConceal -> "nova-whats-up-concealed-v1"; whatsUpTrust -> "nova-whats-up-trusted-contacts-v1"; peace -> "nova-keep-my-peace-v1"; personalImpact -> "nova-personal-impact-v1"; callHistory -> "nova-guardian-call-history-v1"; phoneShield -> "nova-guardian-phone-shield-v1"; validation -> "nova-brain-validation-v1"; contacts -> "nova-guardian-contacts-v1"; fixture -> "nova-guardian-fixture-v1"; training -> "nova-guardian-learning-v1"; else -> KEY_ALIAS }
    private val aad = when {
        companionReceipts -> "NovaOS Companion pending receipts v1".toByteArray(Charsets.UTF_8)
        historyJournal -> "NovaOS owner history review journal v1".toByteArray(Charsets.UTF_8)
        analysisLedger -> "NovaOS automatic message analysis ledger v1".toByteArray(Charsets.UTF_8)
        messengerTrust -> "NovaOS Whats Up Messenger trusted contacts v1".toByteArray(Charsets.UTF_8)
        whatsUpConceal -> "NovaOS Whats Up concealed conversations v1".toByteArray(Charsets.UTF_8)
        whatsUpTrust -> "NovaOS Whats Up trusted contacts v1".toByteArray(Charsets.UTF_8)
        peace -> "NovaOS Keep My Peace v1".toByteArray(Charsets.UTF_8)
        personalImpact -> "NovaOS Personal Impact v1".toByteArray(Charsets.UTF_8)
        callHistory -> "NovaOS Guardian call history v1".toByteArray(Charsets.UTF_8)
        phoneShield -> "NovaOS Guardian phone shield v1".toByteArray(Charsets.UTF_8)
        validation -> "NovaOS Nova Brain validation v1".toByteArray(Charsets.UTF_8)
        contacts -> "NovaOS Guardian contact rules v1".toByteArray(Charsets.UTF_8)
        fixture -> "NovaOS Guardian fixture v1".toByteArray(Charsets.UTF_8)
        training -> "NovaOS Guardian learning v1".toByteArray(Charsets.UTF_8)
        else -> AAD
    }
    private val atomic = AtomicFile(destination)

    private fun phoneShieldArchive() = GuardianCaptureStore(context, training = false, phoneShield = true)

    private fun callHistoryArchive() = GuardianCaptureStore(context, training = false, callHistory = true)

    fun callHistoryEnabled(): Boolean = synchronized(lock) {
        phoneShieldArchive().read().firstOrNull()?.optBoolean("recordCalls") == true
    }

    fun setCallHistoryEnabled(enabled: Boolean) = synchronized(lock) {
        val archive = phoneShieldArchive()
        val rows = archive.read()
        val settings = rows.firstOrNull() ?: JSONObject().put("enabled", false)
        archive.write(listOf(settings.put("recordCalls", enabled)) + rows.drop(1))
    }

    fun recordCallAttempt(activity: GuardianCallActivity) = synchronized(lock) {
        if (!callHistoryEnabled()) return@synchronized
        val archive = callHistoryArchive()
        val rows = archive.retainedCallRows(activity.time)
        val row = JSONObject().put("number", activity.number).put("platform", activity.platform.name)
            .put("time", activity.time).put("mode", activity.mode.name)
        archive.write((listOf(row) + rows).take(100))
    }

    private fun retainedCallRows(now: Long): List<JSONObject> {
        val rows = read()
        val retained = rows.filter { it.getLong("time") in (now - 7L * 86_400_000)..now }
        if (rows.size != retained.size) write(retained)
        return retained
    }

    fun callHistory(): List<GuardianCallActivity> = synchronized(lock) {
        callHistoryArchive().retainedCallRows(System.currentTimeMillis()).map {
            GuardianCallActivity(it.getString("number"), GuardianCallSource.valueOf(it.getString("platform")),
                it.getLong("time"), GuardianCallMode.valueOf(it.getString("mode")))
        }
    }

    fun clearCallHistory() = callHistoryArchive().clear()

    fun phoneShieldSettings(): Pair<Boolean, List<GuardianPhoneRule>> = synchronized(lock) {
        val records = phoneShieldArchive().read()
        val enabled = records.firstOrNull()?.getBoolean("enabled") ?: false
        enabled to records.drop(1).map {
            GuardianPhoneRule(
                it.getString("number"), GuardianCallMode.valueOf(it.getString("mode")),
                GuardianCallMode.valueOf(it.optString("mainWhatsApp", GuardianCallMode.ALLOW.name)),
                GuardianCallMode.valueOf(it.optString("friendsWhatsApp", GuardianCallMode.ALLOW.name)),
            )
        }
    }

    fun phoneShieldSanctuaryModes(): Set<String> = synchronized(lock) {
        val modes = phoneShieldArchive().read().firstOrNull()?.optJSONArray("sanctuaryModes")
            ?: return@synchronized emptySet()
        List(modes.length(), modes::getString).toSet()
    }

    fun savePhoneShieldSanctuaryModes(modes: Set<String>) = synchronized(lock) {
        val archive = phoneShieldArchive()
        val rows = archive.read()
        val settings = rows.firstOrNull() ?: JSONObject().put("enabled", false)
        settings.put("sanctuaryModes", JSONArray(modes.sorted()))
        archive.write(listOf(settings) + rows.drop(1))
    }

    fun savePhoneShieldSettings(enabled: Boolean, rules: List<GuardianPhoneRule>) = synchronized(lock) {
        require(rules.size <= 100 && rules.distinctBy { it.number }.size == rules.size)
        require(rules.all { guardianPhoneNumber(it.number) == it.number })
        val archive = phoneShieldArchive()
        val settings = archive.read().firstOrNull() ?: JSONObject()
        archive.write(listOf(settings.put("enabled", enabled)) + rules.map {
            JSONObject().put("number", it.number).put("mode", it.mode.name)
                .put("mainWhatsApp", it.mainWhatsApp.name).put("friendsWhatsApp", it.friendsWhatsApp.name)
        })
    }

    private fun peaceArchive() = GuardianCaptureStore(context, training = false, peace = true)

    fun keepMyPeace(): PeaceJournal = synchronized(lock) {
        val archive = peaceArchive()
        val original = archive.read()
        val journal = PeaceJournal.decode(original)
        val retained = journal.retained(System.currentTimeMillis())
        if (journal != retained) archive.write(retained.encode())
        retained
    }

    fun updateKeepMyPeace(change: (PeaceJournal) -> PeaceJournal): PeaceJournal = synchronized(lock) {
        val archive = peaceArchive()
        val now = System.currentTimeMillis()
        val next = change(PeaceJournal.decode(archive.read()).retained(now)).retained(now)
        archive.write(next.encode())
        next
    }

    fun clearKeepMyPeace() = peaceArchive().clear()

    private fun impactArchive() = GuardianCaptureStore(context, training = false, personalImpact = true)

    private fun impactSettings(row: JSONObject?) = PersonalImpactSettings(
        row?.optBoolean("collect") == true, row?.optBoolean("learn") == true,
        row?.optInt("days", 30)?.takeIf { it in RETENTION_DAYS } ?: 30,
    )

    private fun cutoff(days: Int, now: Long): Long {
        require(days in RETENTION_DAYS)
        return now - days * GuardianRetention89.DAY
    }

    private fun impactRows(rows: List<JSONObject>, days: Int, now: Long) =
        rows.drop(1).filter { it.getLong("savedAt") >= cutoff(days, now) }

    private fun readImpact(archive: GuardianCaptureStore, now: Long): List<JSONObject> {
        val rows = archive.read()
        val deleted = journalRows().mapTo(hashSetOf()) { it.getString("id") }
        val retained = impactRows(rows, impactSettings(rows.firstOrNull()).days, now)
            .filterNot { it.optString("messageId") in deleted }
        if (retained.size < rows.size - 1) archive.write(listOf(rows.first()) + retained)
        return rows.take(1) + retained
    }

    fun personalImpactSettings(): PersonalImpactSettings = synchronized(lock) {
        impactSettings(impactArchive().read().firstOrNull())
    }

    fun savePersonalImpactSettings(settings: PersonalImpactSettings) = synchronized(lock) {
        require(settings.days in RETENTION_DAYS)
        val archive = impactArchive()
        val now = System.currentTimeMillis()
        val rows = readImpact(archive, now)
        val header = JSONObject().put("collect", settings.collect)
            .put("learn", settings.learn && settings.collect).put("days", settings.days)
        archive.write(listOf(header) + impactRows(rows, settings.days, now))
    }

    private fun impactGroup(key: GuardianConversationKey) =
        fingerprint(JSONArray().put(key.app).put(key.profile).put(key.conversation).toString().toByteArray(Charsets.UTF_8))

    private fun conversationImpactReport(row: JSONObject): ConversationImpactReport? {
        val group = row.optString("group").takeIf(String::isNotBlank) ?: return null
        val capturedAt = row.optLong("capturedAt").takeIf { it > 0 } ?: return null
        return ConversationImpactReport(group, capturedAt, row.getLong("savedAt"), PersonalImpact.decode(row))
    }

    fun impactAdvice(id: String, days: Int, now: GuardianInboxClock): List<String> = synchronized(lock) {
        val source = retainedRows(days, now.wall).firstOrNull {
            it.optString("id") == id && !it.optBoolean("deleted")
        } ?: return@synchronized emptyList()
        val row = inboxRow(source, now, days)
        if (row.remainingMillis > 0 || row.section == GuardianInboxSection.COOLING) return@synchronized emptyList()
        val key = row.conversation ?: return@synchronized emptyList()
        val rows = readImpact(impactArchive(), now.wall)
        personalImpactAdvice(impactSettings(rows.firstOrNull()),
            rows.drop(1).filterNot { it.optString("messageId") == id }.mapNotNull(::conversationImpactReport),
            impactGroup(key), row.arrivedAt)
    }

    fun impactLearningSettings(): Pair<PersonalImpactSettings, List<String>> = synchronized(lock) {
        val rows = readImpact(impactArchive(), System.currentTimeMillis())
        val settings = impactSettings(rows.firstOrNull())
        val included = rows.drop(1).mapNotNull(::conversationImpactReport).map { it.feedback }.filterNot { it.excluded }
        settings to personalImpactSuggestions(settings, summarizePersonalImpact(included))
    }

    fun personalImpactReview(id: String, conversation: GuardianConversationKey, capturedAt: Long): Triple<PersonalImpactSettings, PersonalImpact?, MessageImpact?> =
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val rows = readImpact(impactArchive(), now)
            val settings = impactSettings(rows.firstOrNull())
            val reports = rows.drop(1)
            val existing = reports.firstOrNull { it.optString("messageId") == id }?.let(PersonalImpact::decode)
            val group = impactGroup(conversation)
            val history = reports.asSequence().filter { it.optString("messageId") != id }
                .mapNotNull(::conversationImpactReport).filter { it.conversation == group }.toList()
            val earlier = priorConversationImpact(history, capturedAt, capturedAt)
            Triple(settings, existing, predictPersonalImpact(settings, earlier))
        }

    fun savePersonalImpact(id: String, feedback: PersonalImpact, days: Int, now: GuardianInboxClock): Boolean =
        synchronized(lock) {
            val archive = impactArchive()
            val rows = readImpact(archive, now.wall)
            if (!impactSettings(rows.firstOrNull()).collect || !feedback.hasFeedback()) return@synchronized false
            val original = retainedRows(days, now.wall).firstOrNull {
                it.optString("id") == id && !it.optBoolean("deleted")
            } ?: return@synchronized false
            val row = inboxRow(original, now)
            if (row.conversation == null || row.section == GuardianInboxSection.COOLING) return@synchronized false
            val key = row.conversation
            val group = impactGroup(key)
            val recorded = feedback.encode().put("messageId", id).put("savedAt", now.wall)
                .put("capturedAt", row.arrivedAt).put("group", group)
            archive.write(rows.take(1) + (listOf(recorded) +
                rows.drop(1).filterNot { it.optString("messageId") == id }).take(MAX_EXAMPLES))
            true
        }

    fun evidenceImpactFeedback(id: String): Pair<PersonalImpactSettings, PersonalImpact?> = synchronized(lock) {
        val rows = readImpact(impactArchive(), System.currentTimeMillis())
        impactSettings(rows.firstOrNull()) to rows.drop(1)
            .firstOrNull { it.optString("evidenceId") == id }?.let(PersonalImpact::decode)
    }

    fun saveEvidenceImpact(id: String, feedback: PersonalImpact): Boolean = synchronized(lock) {
        require(id.isNotBlank())
        val archive = impactArchive()
        val now = System.currentTimeMillis()
        val rows = readImpact(archive, now)
        if (!impactSettings(rows.firstOrNull()).collect || !feedback.hasFeedback()) return@synchronized false
        // Evidence records can move between incidents or belong to several. Without a stable
        // conversation identity their reports contribute to descriptive totals only.
        val record = feedback.encode().put("evidenceId", id).put("savedAt", now)
        archive.write(rows.take(1) + (listOf(record) +
            rows.drop(1).filterNot { it.optString("evidenceId") == id }).take(MAX_EXAMPLES))
        true
    }

    fun deleteEvidenceImpact(ids: Set<String>) = synchronized(lock) {
        val archive = impactArchive()
        val rows = readImpact(archive, System.currentTimeMillis())
        val retained = rows.take(1) + rows.drop(1).filterNot { it.optString("evidenceId") in ids }
        if (retained.size != rows.size) archive.write(retained)
    }

    fun deletePersonalImpact(id: String): Boolean = synchronized(lock) {
        val archive = impactArchive()
        val rows = readImpact(archive, System.currentTimeMillis())
        val revised = rows.take(1) + rows.drop(1).filterNot { it.optString("messageId") == id }
        if (rows.size == revised.size) return@synchronized false
        archive.write(revised)
        true
    }

    fun clearPersonalImpact() = impactArchive().clear()

    fun personalImpactLearningStats(): Triple<Boolean, Int, Int> = synchronized(lock) {
        val rows = readImpact(impactArchive(), System.currentTimeMillis())
        val settings = impactSettings(rows.firstOrNull())
        val eligible = rows.drop(1).mapNotNull(::conversationImpactReport)
            .filter { !it.feedback.excluded && it.feedback.impact != null }
        Triple(settings.collect && settings.learn, eligible.size, eligible.map { it.conversation }.distinct().size)
    }

    fun personalImpactReport(): Pair<PersonalImpactSummary, PersonalImpactValidation?> = synchronized(lock) {
        val rows = readImpact(impactArchive(), System.currentTimeMillis())
        val reports = rows.drop(1)
        val examples = reports.mapNotNull(::conversationImpactReport)
        summarizePersonalImpact(reports.map(PersonalImpact::decode)) to
            validateConversationImpact(impactSettings(rows.firstOrNull()), examples)
    }

    private fun validationArchive() = GuardianCaptureStore(context, training = false, validation = true)

    private fun validationModel(examples: List<GuardianExample>, sourceIds: Set<String>): String {
        val entries = examples.map {
            JSONArray().put(it.assessment.name).put(JSONArray(it.features.sorted())).toString()
        }.sorted()
        return fingerprint(JSONArray().put(NOVA_BRAIN_VALIDATION_VERSION).put(JSONArray(entries)).put(JSONArray(sourceIds.sorted())).toString().toByteArray(Charsets.UTF_8))
    }

    fun knowledgeValidation(
        scope: NovaBrainValidationScope = NovaBrainValidationScope.CONVERSATION,
    ): NovaBrainValidation? = synchronized(lock) {
        readKnowledgeValidation(scope)
    }

    private fun readKnowledgeValidation(
        scope: NovaBrainValidationScope, archiveRows: List<JSONObject>? = null,
    ): NovaBrainValidation? {
        val result = validationArchive().read().singleOrNull {
            it.optString("scope", NovaBrainValidationScope.CONVERSATION.name) == scope.name
        } ?: return null
        val rows = archiveRows ?: retainedRows(GuardianCapture.retention(context), System.currentTimeMillis())
        if (result.getString("model") != validationModel(examples(rows), trainingSourceIds(rows))) return null
        val metrics = result.getJSONObject("categoryResults")
        return NovaBrainValidation(
            result.getInt("conversations"), result.getInt("upsetting"), result.getInt("ordinary"),
            result.getDouble("precision"), result.getDouble("recall"), result.getDouble("patternRecall"),
            result.getDouble("calibration"), result.getDouble("coverage"), result.getDouble("improvement"),
            result.getInt("falsePositives"), result.getInt("falseNegatives"), result.getDouble("accuracy"),
            NovaBrainPattern.entries.associateWith { category ->
                val counts = metrics.getJSONArray(category.name)
                NovaBrainCategoryResult(counts.getInt(0), counts.getInt(1), counts.getInt(2))
            },
            result.getLong("validatedAt"),
        )
    }

    private fun trainingSourceIds(rows: List<JSONObject>): Set<String> {
        val conversations = rows.asSequence().filterNot { it.optBoolean("deleted") }
            .filter { ownerLabel(it) != null }.map {
                JSONArray().put(it.optString("app", GUARDIAN_WHATSAPP))
                    .put(it.getLong("profile")).put(it.getString("conversation")).toString()
            }.toSet()
        val evidence = GuardianCaptureStore(context, true).read().flatMap { row ->
            val sources = row.optJSONArray("evidenceSources")
            if (sources == null) emptyList() else List(sources.length(), sources::getString)
        }
        return conversations + evidence
    }

    fun measureKnowledge(
        holdout: List<NovaBrainValidationMessage>,
        scope: NovaBrainValidationScope = NovaBrainValidationScope.CONVERSATION,
    ): NovaBrainValidation? = synchronized(lock) {
        if (holdout.any { (it.evidenceId != null) != (scope == NovaBrainValidationScope.INCIDENT) }) {
            return@synchronized null
        }
        val rows = retainedRows(GuardianCapture.retention(context), System.currentTimeMillis())
        val learned = examples(rows)
        val conversations = trainingSourceIds(rows)
        val result = evaluateNovaBrain(holdout, conversations, emptySet(), learned)
            ?.copy(validatedAtMillis = System.currentTimeMillis()) ?: return@synchronized null
        val metrics = JSONObject()
        result.categoryResults.forEach { (category, counts) ->
            metrics.put(category.name, JSONArray().put(counts.truePositive).put(counts.falsePositive).put(counts.falseNegative))
        }
        val archive = validationArchive()
        val otherScopes = archive.read().filterNot {
            it.optString("scope", NovaBrainValidationScope.CONVERSATION.name) == scope.name
        }
        archive.write(otherScopes + JSONObject()
            .put("scope", scope.name)
            .put("model", validationModel(learned, conversations))
            .put("conversations", result.conversations).put("upsetting", result.upsetting).put("ordinary", result.ordinary)
            .put("precision", result.precision).put("recall", result.recall).put("patternRecall", result.patternRecall)
            .put("calibration", result.calibration).put("coverage", result.confirmedPatternCoverage)
            .put("improvement", result.validatedImprovement)
            .put("falsePositives", result.falsePositives).put("falseNegatives", result.falseNegatives)
            .put("accuracy", result.accuracy).put("categoryResults", metrics)
            .put("validatedAt", result.validatedAtMillis))
        result
    }

    private fun contactArchive() = GuardianCaptureStore(context, training = false, contacts = true)

    fun monitoredContacts(): List<GuardianContact> = synchronized(lock) {
        contactArchive().read().map {
            GuardianContact(GuardianConversationKey(it.getString("app"), it.getLong("profile"), it.getString("conversation")),
                it.getString("name"), it.getBoolean("enabled"), it.getBoolean("retain"),
                GuardianSensitivity.valueOf(it.getString("sensitivity")), it.optBoolean("holdUncertain"), it.optBoolean("quietCollection"),
                GuardianAlertSender.entries.firstOrNull { mode -> mode.name == it.optString("alertSender") },
                guardianSenderDisplayName(it.optString("alertAlias")))
        }
    }

    fun saveContact(key: GuardianConversationKey, contact: GuardianContact?) = synchronized(lock) {
        require(contact == null || contact.key == key && key.profile >= 0 && key.conversation.length in 1..512 &&
            key.app.length in 1..200 && contact.name.length in 1..100 &&
            (contact.alertAlias == null || guardianSenderDisplayName(contact.alertAlias) == contact.alertAlias))
        val retained = monitoredContacts().filterNot { it.key == key } + listOfNotNull(contact)
        require(retained.size <= 100)
        contactArchive().write(retained.map {
            JSONObject().put("app", it.key.app).put("profile", it.key.profile).put("conversation", it.key.conversation)
                .put("name", it.name).put("enabled", it.enabled).put("retain", it.retain).put("sensitivity", it.sensitivity.name).put("holdUncertain", it.holdUncertain)
                .put("quietCollection", it.quietCollection)
                .put("alertSender", it.alertSender?.name).put("alertAlias", it.alertAlias)
        })
    }

    private fun whatsUpTrustArchive(app: String) = GuardianCaptureStore(
        context, training = false, whatsUpTrust = app == GUARDIAN_WHATSAPP, messengerTrust = app == GUARDIAN_MESSENGER,
    )

    private fun trustedContactsFor(app: String): Set<GuardianTrustedContactKey> =
        whatsUpTrustArchive(app).read().mapTo(linkedSetOf()) {
            GuardianTrustedContactKey(GuardianConversationKey(app, it.getLong("profile"),
                it.getString("conversation")), it.getString("account"))
        }

    fun whatsUpTrustedContacts(): Set<GuardianTrustedContactKey> = synchronized(lock) {
        trustedContactsFor(GUARDIAN_WHATSAPP) + trustedContactsFor(GUARDIAN_MESSENGER)
    }

    fun setWhatsUpContactTrusted(matches: Set<GuardianTrustedContactKey>, trusted: Boolean): Set<GuardianTrustedContactKey> =
        synchronized(lock) {
            val primary = matches.first()
            val app = primary.thread.app
            require(matches.all {
                it.account == primary.account && it.thread.profile == primary.thread.profile && it.thread.app == app
            })
            val current = trustedContactsFor(app)
            val updated = (current - matches) + if (trusted) setOf(primary) else emptySet()
            require(updated.size <= MAX_RECORDS)
            if (updated != current) whatsUpTrustArchive(app).writeArchive(updated.map {
                JSONObject().put("profile", it.thread.profile).put("account", it.account)
                    .put("conversation", it.thread.conversation)
            })
            updated + trustedContactsFor(if (app == GUARDIAN_WHATSAPP) GUARDIAN_MESSENGER else GUARDIAN_WHATSAPP)
        }

    private fun whatsUpConcealArchive() = GuardianCaptureStore(context, training = false, whatsUpConceal = true)

    fun whatsUpConcealedConversations(): Map<String, Set<String>> = synchronized(lock) {
        whatsUpConcealArchive().read().associate { row ->
            val sources = row.getJSONArray("sources")
            row.getString("thread") to (0 until sources.length()).mapTo(linkedSetOf(), sources::getString)
        }
    }

    fun setWhatsUpConversationConcealed(
        thread: String, sourceIds: Set<String>, concealed: Boolean,
    ): Map<String, Set<String>> = synchronized(lock) {
        require(thread.length in 1..160 && sourceIds.isNotEmpty())
        val current = whatsUpConcealedConversations()
        val remaining = current.filterKeys { it != thread }.mapValues { (_, ids) -> ids - sourceIds }
            .filterValues { it.isNotEmpty() }
        val updated = if (concealed) remaining + (thread to (sourceIds + current[thread].orEmpty())) else remaining
        require(updated.size <= MAX_RECORDS)
        if (updated != current) {
            if (concealed) GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc")).delete()
            whatsUpConcealArchive().writeArchive(updated.map { (id, ids) ->
                JSONObject().put("thread", id).put("sources", JSONArray(ids.toList()))
            })
        }
        updated
    }

    fun searchInbox(query: String, days: Int, now: GuardianInboxClock): Set<String> = synchronized(lock) {
        retainedRows(days, now.wall).asSequence().filterNot { it.optBoolean("deleted") }.filter { row ->
            val metadata = inboxRow(row, now)
            metadata.section != GuardianInboxSection.COOLING && metadata.assessment != null &&
                row.getString("text").contains(query, ignoreCase = true)
        }.map { it.getString("id") }.toSet()
    }

    fun verifyFixture(): Boolean = synchronized(lock) {
        val receipt = GuardianCaptureStore(context, training = false, fixture = true)
        val now = System.currentTimeMillis()
        val text = "Harmless Nova Guardian diagnostic"
        val event = GuardianCaptureEvent(0L, "diagnostic", now,
            listOf(GuardianCaptureEntry(now, "fixture", text)))
        try {
            receipt.clear()
            val stored = receipt.append(event, 7, now, assess = false)
            stored.allDurable && receipt.read().singleOrNull()?.optString("text") == text
        } finally {
            receipt.clear()
        }
    }

    fun teach(text: String, assessment: GuardianAssessment, evidenceId: String? = null): Boolean = synchronized(lock) {
        require(evidenceId == null || evidenceId.isNotBlank())
        val features = guardianFeatures(text)
        if (features.isEmpty()) return@synchronized false
        val examples = GuardianCaptureStore(context, true)
        val id = fingerprint(JSONArray(features.sorted()).toString().toByteArray(Charsets.UTF_8))
        val rows = examples.read()
        val existing = rows.firstOrNull { it.getString("id") == id }
        val previous = existing?.optJSONArray("evidenceSources")
        val sources = if (previous == null) emptyList() else List(previous.length(), previous::getString)
        val updatedSources = (listOfNotNull(evidenceId) + sources).distinct().take(MAX_EXAMPLES)
        val saved = rows.filterNot { it.getString("id") == id }
        val row = JSONObject().put("id", id).put("features", JSONArray(features.sorted())).put("label", assessment.name)
        if (updatedSources.isNotEmpty()) row.put("evidenceSources", JSONArray(updatedSources))
        if (evidenceId == null || existing?.optBoolean("unlinkedApproval", previous == null) == true) {
            row.put("unlinkedApproval", true)
        }
        examples.write((listOf(row) + saved).take(MAX_EXAMPLES))
        true
    }

    fun resetLearning() = synchronized(lock) {
        val rows = read()
        if (rows.count { row ->
            if (ownerLabel(row) != null) row.put("savedForTraining", true)
            val hadHistory = row.remove("learningHistory") != null
            row.remove("ownerLabel") != null || hadHistory
        } > 0) write(rows)
        GuardianCaptureStore(context, true).clear()
        validationArchive().clear()
    }

    fun learningCount(): Int = synchronized(lock) { examples(read()).size }

    fun forgetExample(text: String, evidenceId: String? = null): Boolean = synchronized(lock) {
        val features = guardianFeatures(text)
        if (features.isEmpty()) return@synchronized false
        val id = fingerprint(JSONArray(features.sorted()).toString().toByteArray(Charsets.UTF_8))
        val archive = GuardianCaptureStore(context, true)
        val original = archive.read()
        val row = original.firstOrNull { it.getString("id") == id } ?: return@synchronized false
        val revised = if (evidenceId == null) NovaBrainSourceRemoval(true, null)
        else removeNovaBrainEvidenceSource(row, evidenceId)
        if (!revised.found) return@synchronized false
        archive.write(original.mapNotNull { if (it === row) revised.retained else it })
        true
    }

    private fun ownerLabel(row: JSONObject): GuardianAssessment? = when (row.optString("ownerLabel")) {
        GuardianAssessment.LOW_RISK.name -> GuardianAssessment.LOW_RISK
        GuardianAssessment.UPSETTING.name -> GuardianAssessment.UPSETTING
        GuardianAssessment.UNCERTAIN.name -> GuardianAssessment.UNCERTAIN
        else -> null
    }

    private fun evidenceExamples(): List<GuardianExample> = GuardianCaptureStore(context, true).read().map { row ->
        val features = row.getJSONArray("features")
        GuardianExample(List(features.length(), features::getString).toSet(),
            GuardianAssessment.valueOf(row.getString("label")))
    }

    private fun examples(rows: List<JSONObject>, evidence: List<GuardianExample> = evidenceExamples()): List<GuardianExample> {
        val conversation = rows.asSequence().filterNot { it.optBoolean("deleted") }
            .sortedByDescending { it.optLong("trainedAt", it.optLong("capturedAt")) }.mapNotNull { row ->
            val label = ownerLabel(row) ?: return@mapNotNull null
            val features = guardianFeatures(row.getString("text"))
            if (features.isEmpty()) null else GuardianExample(features, label)
        }.take(MAX_EXAMPLES).toList()
        return (evidence + conversation).distinct()
    }

    fun labelConversationMessage(id: String, label: GuardianAssessment?, days: Int, now: GuardianInboxClock): Boolean =
        synchronized(lock) {
            require(label == null || label == GuardianAssessment.LOW_RISK || label == GuardianAssessment.UPSETTING)
            val rows = retainedRows(days, now.wall)
            val row = rows.firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized false
            val state = inboxRow(row, now)
            if (state.assessment == null || state.section == GuardianInboxSection.COOLING) return@synchronized false
            recordOwnerLabel(row, label, now.wall)
            write(rows)
            true
        }

    fun assessInboxMessage(id: String, days: Int, now: GuardianInboxClock): GuardianAssessment? = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        val row = rows.firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") }
            ?: return@synchronized null
        if (inboxRow(row, now).section == GuardianInboxSection.COOLING) return@synchronized null
        val decision = guardianContentDecision(row.getString("text"), examples(rows), contextFor(row, rows), rowSensitivity(row))
        applyAssessment(row, decision, now)
        write(rows)
        decision.assessment
    }

    fun append(event: GuardianCaptureEvent, days: Int, now: Long, assess: Boolean = true,
        clock: GuardianInboxClock = GuardianInboxClock(now, 0L, -1), mayCommit: () -> Boolean = { true },
    ): GuardianCaptureResult = synchronized(lock) {
        require(event.profileSerial >= 0 && event.conversation.length in 1..512 && event.observedAt <= now)
        require(days in GuardianRetention89.choices)
        val stored = read()
        val live = stored
        val existing = live.associateBy { it.getString("id") }
        val candidates = event.entries.filter {
            it.time in 0..event.observedAt && it.sender.length in 1..512 &&
                it.sender.isNotBlank() && it.text.length in 1..2048 && it.text.isNotBlank()
        }
        val partial = candidates.size != event.entries.size
        val examples by lazy { runCatching { examples(live) }.getOrDefault(emptyList()) }
        val incoming = LinkedHashMap<String, JSONObject>()
        for (entry in candidates.sortedBy { it.time }) {
            val id = identity(event, entry)
            val row = JSONObject().put("id", id).put("profile", event.profileSerial)
                .put("conversation", event.conversation).put("sender", entry.sender)
                .put("app", event.app).put("sensitivity", event.sensitivity.name).put("holdUncertain", event.holdUncertain)
                .put("messageAt", entry.time).put("capturedAt", event.observedAt).put("text", entry.text)
            row.put("partialCapture", partial)
            // Bounded on-device purpose classification happens on capture; no provider call,
            // no extra text copy. A duplicate capture cannot replace its existing result.
            if (id !in existing && id !in incoming) row.put("practicalIntentV1", CompanionLocalIntentPolicy.analyse(entry.text))
            event.captureAccount?.let { row.put("captureAccount", it) }
            event.whatsUpIdentity?.let {
                row.put("whatsUpIdentity", JSONObject().put("group", it.group)
                    .put("direct", JSONArray(it.directAliases)).put("groupName", it.groupName))
            }
            row.put("patterns", JSONArray(recogniseNovaBrainPatterns(entry.text).map { it.name }))
            guardianSenderDisplayName(entry.displayName)?.let { row.put("displayName", it) }
            if (assess && id !in existing && id !in incoming && examples.isNotEmpty()) {
                val decision = guardianContentDecision(entry.text, examples, contextFor(row, live + incoming.values), event.sensitivity)
                applyAssessment(row, decision, clock)
            }
            incoming.putIfAbsent(id, row)
        }
        val retained = (existing + incoming.filterKeys { it !in existing }).values
            .sortedByDescending { it.getLong("messageAt") }
        val ids = retained.mapTo(HashSet()) { it.getString("id") }
        val addedIds = incoming.keys.filterTo(linkedSetOf()) { it in ids && it !in existing }
        val added = addedIds.size
        // Duplicate-only notification refreshes are already durable; no new
        // capacity or ciphertext is needed. New captures serialize exactly once
        // per admissible candidate, reusing the bounded bytes for encryption.
        if (added > 0) {
            var prepared = if (retained.size <= MAX_CAPTURE_RECORDS) prepareBounded(retained) else null
            if (prepared == null && retained.size <= MAX_CAPTURE_RECORDS) {
                addedIds.forEach { incoming[it]?.remove("practicalIntentV1") }
                prepared = prepareBounded(retained)
            }
            if (prepared == null && event.whatsUpIdentity != null && retained.size <= MAX_CAPTURE_RECORDS) {
                addedIds.forEach { incoming[it]?.remove("whatsUpIdentity") }
                prepared = prepareBounded(retained)
            }
            val admitted = prepared ?: return@synchronized GuardianCaptureResult(0, stored.count { !it.optBoolean("deleted") }, true, false)
            try {
                if (!mayCommit()) return@synchronized GuardianCaptureResult(0, stored.count { !it.optBoolean("deleted") }, true, false)
                if (alias == KEY_ALIAS) preserveRecovery()
                writePreparedArchive(admitted)
                signalArchiveWrite()
            } finally { admitted.fill(0) }
        } else if (!mayCommit()) {
            return@synchronized GuardianCaptureResult(0, stored.count { !it.optBoolean("deleted") }, true, false)
        }
        val readable = retained.filterNot { it.optBoolean("deleted") }.mapTo(HashSet()) { it.getString("id") }
        GuardianCaptureResult(added, readable.size, partial,
            incoming.isNotEmpty() && !partial && incoming.keys.all { it in readable }, addedIds)
    }

    fun assessCaptured(event: GuardianCaptureEvent, days: Int, now: GuardianInboxClock,
        automaticIds: Set<String> = emptySet(), classifyWithoutExamples: Boolean = false,
    ): Boolean = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        // A separate learning file can fail verification while the capture archive is healthy.
        val evidence = runCatching { evidenceExamples() }
        val learned = examples(rows, evidence.getOrDefault(emptyList()))
        if (learned.isEmpty() && !classifyWithoutExamples) return@synchronized false
        // Android can bundle older messages in a single notification update. Preserve and
        // classify all of them locally, but only the unambiguous newest fresh excerpt can queue.
        val newestAt = event.entries.maxOfOrNull { it.time }
        val automaticId = event.entries.singleOrNull { it.time == newestAt }
            ?.takeIf { GuardianAutomaticCloudPolicy.validWindow(it.time, now.wall) }
            ?.let { identity(event, it) }
            ?.takeIf { it in automaticIds }
        val consent = if (automaticId == null || evidence.isFailure) null else runCatching { currentCloudConsent()?.second }.getOrNull()
        var pending = if (consent == null) 0 else rows.count { pendingCloud(it, consent, now.wall) != null }
        var queued = false
        val ids = event.entries.mapTo(HashSet()) { identity(event, it) }
        var changed = false
        for (row in rows) {
            val id = row.getString("id")
            if (id !in ids || row.optBoolean("deleted")) continue
            val text = row.getString("text")
            if (row.has("assessment")) {
                // Reassess only unresolved captures on a notification Android currently supplies.
                if (row.optString("assessment") != GuardianAssessment.UNCERTAIN.name ||
                    row.optString("review").isNotEmpty() || ownerLabel(row) != null ||
                    row.optBoolean("holdReviewed")) continue
                val cues = recogniseNovaBrainPatterns(text)
                if (NovaBrainPattern.HOSTILE_COMMAND !in cues && NovaBrainPattern.INSULT !in cues) continue
                row.put("patterns", JSONArray(cues.map { it.name }))
            } else if (inboxRow(row, now).section == GuardianInboxSection.COOLING) continue
            val decision = guardianContentDecision(text, learned, contextFor(row, rows), rowSensitivity(row))
            applyAssessment(row, decision, now)
            if (row.getString("id") == automaticId && decision.assessment == GuardianAssessment.UNCERTAIN && consent != null &&
                rowConversation(row) in consent.scopes && !row.optBoolean("partialCapture")) {
                val eligible = pending < GuardianAutomaticCloudPolicy.MAX_PENDING && automaticExcerpt(row) != null
                row.put("cloud", JSONObject().put("state", if (eligible) GuardianCloudState.QUEUED.name else GuardianCloudState.LOCAL_ONLY.name)
                    .put("request", UUID.randomUUID().toString()).put("consent", consent.revision)
                    .put("created", now.wall).put("attempts", 0).put("next", now.wall))
                if (eligible) { pending++; queued = true }
            }
            changed = true
        }
        if (changed) write(rows)
        queued
    }

    fun notificationRows(event: GuardianCaptureEvent, days: Int, now: GuardianInboxClock): List<GuardianInboxRow> =
        synchronized(lock) {
            val ids = event.entries.mapTo(HashSet()) { identity(event, it) }
            retainedRows(days, now.wall).filter { it.getString("id") in ids && !it.optBoolean("deleted") }
                .map { inboxRow(it, now, days) }
        }

    /** Automation is only a What's Up display pause, after an exact newly durable local capture.
     * No archive mutation or existing Guardian hold change. */
    internal fun considerWhatsUpPause(event: GuardianCaptureEvent, addedIds: Set<String>, days: Int,
        mayCommit: () -> Boolean) = synchronized(lock) {
        if (addedIds.isEmpty() || event.app != GUARDIAN_WHATSAPP || event.captureAccount != "MAIN_WHATSAPP" ||
            event.requiresContactConsent || GuardianWhatsUpPause.current(context)?.active != false || !mayCommit()) return@synchronized
        val now = guardianInboxClock(context)
        val fresh = notificationRows(event, days, now).filter { it.id in addedIds }
        for (row in fresh) {
            if (GuardianWhatsUpPause.activate(context, row, mayCommit)) break
        }
    }

    fun captureDiagnostics(now: GuardianInboxClock): GuardianCaptureDiagnostics = synchronized(lock) {
        val rows = read().filterNot { it.optBoolean("deleted") }
        val latest = rows.maxByOrNull { it.getLong("capturedAt") }
        val state = latest?.let { inboxRow(it, now) }
        GuardianCaptureDiagnostics(
            state?.arrivedAt,
            state?.let { row ->
                val disposition = when {
                    row.section == GuardianInboxSection.COOLING -> "Held for review"
                    row.assessment == null -> "Awaiting local assessment"
                    else -> "No active content hold"
                }
                listOfNotNull(disposition, row.assessment?.label, row.assessmentReason?.label).joinToString(" · ")
            },
            rows.mapNotNull { row ->
                row.optJSONObject("cloud")?.takeIf { it.optString("state") == GuardianCloudState.COMPLETE.name }
                    ?.optLong("completed")?.takeIf { it > 0 }
            }.maxOrNull(),
        )
    }

    fun summary(days: Int, now: Long): Int = synchronized(lock) { retainedRows(days, now).count { !it.optBoolean("deleted") } }

    fun inboxCounts(days: Int, now: GuardianInboxClock): GuardianInboxCounts = synchronized(lock) {
        val rows = inboxRows(days, now)
        val sections = rows.groupingBy { it.section }.eachCount()
        val nextChange = rows.flatMap { row ->
            listOfNotNull(row.remainingMillis.takeIf { it > 0L },
                GuardianRetention89.archiveAfter(days, row.arrivedAt, now.wall)
                    ?.takeIf { it > 0L && row.section != GuardianInboxSection.HISTORY && !row.savedForTraining })
        }.minOrNull()
        GuardianInboxCounts(
            sections[GuardianInboxSection.PENDING] ?: 0, sections[GuardianInboxSection.READY] ?: 0,
            sections[GuardianInboxSection.COOLING] ?: 0, sections[GuardianInboxSection.PROTECTED] ?: 0,
            sections[GuardianInboxSection.HISTORY] ?: 0,
            nextChange,
        )
    }

    fun inboxRows(days: Int, now: GuardianInboxClock): List<GuardianInboxRow> = synchronized(lock) {
        retainedRows(days, now.wall).filterNot { it.optBoolean("deleted") }.map { inboxRow(it, now, days) }
    }

    fun whatsUpRows(days: Int, now: GuardianInboxClock): List<GuardianInboxRow> = synchronized(lock) {
        projectWhatsUpRows(retainedRows(days, now.wall), days, now)
    }

    /** Authenticate the exact encrypted inputs, not just modification times. A
     * pending AtomicFile recovery, active pause, or missing source fails closed. */
    private fun whatsUpSourceStamp(days: Int): String? = runCatching {
        if (alias != KEY_ALIAS || !destination.isFile || GuardianWhatsUpPause.current(context) != null)
            return@runCatching null
        val digest = MessageDigest.getInstance("SHA-256")
        fun part(value: String) {
            val bytes = value.encodeToByteArray()
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        part("whats-up-source-v2")
        part(context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString())
        part(days.toString())
        part(GuardianNotificationListener.hasAccess(context).toString())
        part(android.provider.Telephony.Sms.getDefaultSmsPackage(context).orEmpty())
        // Bind scope and provider settings without persisting values or credentials.
        for (name in listOf("nova_guardian_capture", "nova_assistant_provider")) {
            part(name)
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.toSortedMap().forEach { (k, v) ->
                part(k); part(if (v is Set<*>) v.map { it.toString() }.sorted().joinToString("\u0000") else v.toString())
            }
        }
        val files = listOf(destination, deletionJournal, whatsUpConcealArchive().destination) +
            (0..2).map { File(recoveryDirectory, "capture-$it.enc") }
        val buffer = ByteArray(64 * 1024)
        for (file in files) {
            if (File(file.path + ".bak").exists() || File(file.path + ".new").exists()) return@runCatching null
            part(file.name)
            if (!file.exists()) { part("absent"); continue }
            if (!file.isFile || file.length() > MAX_BYTES) return@runCatching null
            val length = file.length()
            part(length.toString())
            file.inputStream().use { input ->
                var total = 0L
                var n = input.read(buffer)
                while (n > 0) {
                    total += n
                    if (total > length) return@runCatching null
                    digest.update(buffer, 0, n)
                    n = input.read(buffer)
                }
                if (total != length) return@runCatching null
            }
        }
        java.util.HexFormat.of().formatHex(digest.digest())
    }.getOrNull()

    private fun whatsUpDisplayStamp(source: String, showSenders: Boolean): String =
        fingerprint("$source:senders=$showSenders".encodeToByteArray())

    private fun whatsUpIndexStamp(days: Int, showSenders: Boolean): String? =
        whatsUpSourceStamp(days)?.let { whatsUpDisplayStamp(it, showSenders) }

    fun readWhatsUpIndex(days: Int, showSenders: Boolean, allowed: () -> Boolean): List<GuardianWhatsUpIndexRow>? =
        synchronized(lock) {
            if (!allowed()) return@synchronized null
            val stamp = whatsUpIndexStamp(days, showSenders) ?: return@synchronized null
            runCatching {
                GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc"))
                    .read(key(false), stamp, allowed)?.takeIf {
                        allowed() && stamp == whatsUpIndexStamp(days, showSenders)
                    }
            }.getOrNull()
        }

    /** Build the initial list and encrypted projection from one authoritative read.
     * The index never returns thread authority, analysis text, or a message body. */
    fun whatsUpInitialSnapshot(days: Int, now: GuardianInboxClock, showSenders: Boolean,
        memo: uk.co.traynor.privategallery.launcher.WhatsUpConversationMemo? = null,
        readSession: GuardianWhatsUpReadSession? = null,
        onMetadataReady: ((List<GuardianInboxRow>, List<WhatsUpConversationEntry>) -> Unit)? = null,
        allowed: () -> Boolean): Pair<List<GuardianInboxRow>, List<WhatsUpConversationEntry>> = synchronized(lock) {
        check(allowed())
        val sourceBefore = whatsUpSourceStamp(days)
        val storedRows = retainedRows(days, now.wall)
        val currentRows = projectWhatsUpRows(storedRows, days, now)
        val pause = GuardianWhatsUpPause.current(context)
        val visibleRows = currentRows.filterNot { pause?.blocks(it) == true }
        val entries = memo?.update(visibleRows, showSenders, emptySet(), emptyMap())
            ?: uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(visibleRows, showSenders)
        val conceal = whatsUpConcealedConversations()
        check(allowed() && pause == GuardianWhatsUpPause.current(context))
        // The authenticated caller may paint metadata before secondary page
        // generation. Never publish message bodies or cached authorization.
        val verifiedSource = if (pause == null && sourceBefore != null)
            whatsUpSourceStamp(days)?.takeIf { it == sourceBefore } else null
        check(allowed() && pause == GuardianWhatsUpPause.current(context))
        onMetadataReady?.invoke(currentRows, entries)
        if (verifiedSource != null) runCatching {
            val stamp = whatsUpDisplayStamp(verifiedSource, showSenders)
            val index = GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc"))
            val summaries = entries.filterNot { it.isConcealed(conceal) }.map { entry ->
                GuardianWhatsUpIndexRow(entry.newestId, entry.title, entry.captureAccount ?: "other",
                    entry.messageAt, entry.unreadCount, entry.count, entry.stableId, entry.arrivedAt)
            }
            if (index.read(key(false), stamp, allowed) == null)
                index.write(key(false), stamp, summaries) {
                    allowed() && GuardianWhatsUpPause.current(context) == null && whatsUpConcealedConversations() == conceal
                }
            Unit
        }
        check(allowed() && pause == GuardianWhatsUpPause.current(context))
        if (readSession != null && verifiedSource != null) {
            readSession.replace(whatsUpDisplayStamp(verifiedSource, false), storedRows, entries) {
                allowed() && GuardianWhatsUpPause.current(context) == null
            }
        }
        check(allowed() && pause == GuardianWhatsUpPause.current(context))
        currentRows to entries
    }

    private fun whatsUpSessionSelection(session: GuardianWhatsUpReadSession?, ids: Set<String>,
        days: Int, allowed: () -> Boolean): GuardianWhatsUpReadSession.Selection? {
        if (session == null || !allowed()) return null
        val source = whatsUpIndexStamp(days, false) ?: return null
        val result = session.select(source, ids, allowed) ?: return null
        return result.takeIf { allowed() && source == whatsUpIndexStamp(days, false) }
    }

    private fun projectWhatsUpRows(storedRows: List<JSONObject>, days: Int, now: GuardianInboxClock): List<GuardianInboxRow> =
        storedRows.filterNot { it.optBoolean("deleted") }.map { stored ->
            val row = inboxRow(stored, now, days)
            val identity = stored.optJSONObject("whatsUpIdentity")?.let {
                val group = it.opt("group") as? Boolean ?: return@let null
                val direct = it.optJSONArray("direct")
                val aliases = (0 until (direct?.length() ?: 0)).mapNotNull { index ->
                    direct?.optString(index)?.takeIf(String::guardianStablePersonId)
                }.toSet()
                GuardianWhatsUpIdentity(group, aliases, guardianSenderDisplayName(it.optString("groupName")))
            }
            val conversation = row.conversation
            val repost = if (conversation?.app == GUARDIAN_WHATSAPP &&
                (conversation.conversation.guardianStablePersonId() || conversation.conversation.startsWith("shortcut:") ||
                    (conversation.conversation.startsWith("notification:") && identity?.group == false &&
                        identity.directAliases.isNotEmpty()))) {
                val fields = JSONArray().put(row.time).put(stored.getString("sender")).put(stored.getString("text"))
                fingerprint(fields.toString().toByteArray(Charsets.UTF_8))
            } else null
            row.copy(whatsUpIdentity = identity, whatsUpRepost = repost,
                whatsUpRead = stored.optBoolean("whatsUpRead"), whatsUpHeld = stored.has("hold"))
        }

    /**
     * Foreground owner-requested, local-only review of a bounded captured history batch.
     * Results are retained in the existing encrypted archive; raw body text never leaves this store.
     * Rebuild grouping and concealment under the archive lock rather than trusting UI metadata.
     */
    fun reviewLocalHistoryBatch(ids: Set<String>, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): LocalHistoryReviewBatch? =
        reviewLocalHistoryBatch(ids, days, now, stillAuthorized, ownerExpanded = false)

    fun reviewLocalHistoryBatch(
        ids: Set<String>, days: Int, now: GuardianInboxClock, stillAuthorized: () -> Boolean,
        ownerExpanded: Boolean,
    ): LocalHistoryReviewBatch? = synchronized(lock) {
        if (ids.isEmpty() || ids.size > 32 || !stillAuthorized()) return@synchronized null
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        fun currentScope() = stillAuthorized() && GuardianCapture.retention(context) == days &&
            GuardianWhatsUpPause.current(context) == pause && whatsUpConcealedConversations() == concealed
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
            whatsUpRows(days, now), showSenders = false)
        val eligible = entries.filterNot { entry ->
            entry.stableId in concealed || concealed.values.any { sources -> sources.any(entry.sourceIds::contains) } ||
                entry.messages.any { pause?.blocks(it) == true }
        }.flatMap { entry -> entry.messages.filter { if (ownerExpanded) eligibleOwnerLocalHistoryReview(it) else eligibleLocalHistoryReview(it) } }.associateBy { it.id }
        val retained = retainedRows(days, now.wall)
        val ownerExamples by lazy { examples(retained) }
        var saved = 0
        var reused = 0
        for (stored in retained) {
            if (!currentScope()) return@synchronized null
            val id = stored.getString("id")
            if (id !in ids || id !in eligible || stored.optBoolean("deleted") || (!ownerExpanded && stored.has("hold"))) continue
            if (decodeLocalHistoryV2(stored) != null) {
                reused++
                continue
            }
            val body = stored.getString("text")
            val decision = guardianContentDecision(body, ownerExamples, contextFor(stored, retained), rowSensitivity(stored))
            val (assessment, reason) = decision
            val labels = if (assessment == GuardianAssessment.UPSETTING && reason == GuardianAssessmentReason.CONCERNING_CUE)
                recogniseNovaBrainPatterns(body) else emptySet()
            stored.put("localHistoryReviewV2", JSONObject().put("assessment", assessment.name)
                .put("patterns", JSONArray(labels.map { it.name })))
            saved++
        }
        if (saved + reused > ids.size) return@synchronized null
        // Capacity refusal leaves the whole batch uncommitted, not partly counted as complete.
        if (saved > 0 && (!fits(retained) || !writeAdaptiveGuarded(retained, ::currentScope))) return@synchronized null
        if (!currentScope()) return@synchronized null
        LocalHistoryReviewBatch(saved, reused, ids.size - saved - reused)
    }

    // Receipts are encrypted separately from message retention, so deleting or expiring
    // a message cannot restore budget or make an uncertain dispatch eligible for retry.
    private fun messageAnalysisArchive() = GuardianCaptureStore(context, training = false, analysisLedger = true)

    private fun decodeAnalysisLedger(): AutomaticMessageAnalysisLedger {
        val rows = read()
        if (rows.isEmpty()) return AutomaticMessageAnalysisLedger()
        val version = rows[0].getInt("version")
        require(version == 1 || version == 2 && rows.size == 1)
        fun strings(array: JSONArray): Set<String> {
            val values = List(array.length(), array::getString)
            require(values.distinct().size == values.size)
            return values.toSet()
        }
        // Pre-context grants authorised individual captures only. Discard the authority
        // on read, including after a restart, but still verify and retain every receipt.
        // Only the explicit grant path can create a new scope in an inactive ledger.
        val scope = rows[0].optJSONObject("scope")?.let { value ->
            AutomaticMessageAnalysisScope(
                value.getString("id"), AssistantProvider.valueOf(value.getString("provider")),
                value.getString("selectionRevision"), value.getString("connectionRevision"),
                value.getLong("expiresAtMillis"), strings(value.getJSONArray("conversationIds")),
                value.getInt("maxRequests"), value.getLong("maxReservationMicroUsd"),
                value.optBoolean("allConversations", false),
                value.opt("unflaggedLowContextConsentScopeV1") == value.getString("id"))
                .takeIf { value.opt("contextConsentScopeV1") == it.id }
        }
        val receiptRows = if (version == 1) rows.drop(1) else
            GuardianAnalysisReceiptPaging.pages(rows[0]).flatMap { readAnalysisReceiptPage(it) }
        val receipts = receiptRows.map { value ->
            AutomaticMessageReceipt(value.getString("scopeId"), strings(value.getJSONArray("sourceKeys")),
                value.getString("requestId"), value.getLong("reservedMicroUsd"), value.getBoolean("completed"))
        }
        return AutomaticMessageAnalysisLedger(scope, receipts)
    }

    private fun analysisReceiptDirectory() = File(context.noBackupFilesDir, "nova-message-analysis-receipt-pages-v2")

    private fun pageAad(file: String) = aad + (":receipt-page:" + file).toByteArray(Charsets.UTF_8)

    private fun readAnalysisReceiptCipher(page: GuardianAnalysisReceiptPaging.Page): ByteArray {
        check(analysisLedger)
        val file = File(analysisReceiptDirectory(), page.file)
        require(file.isFile && !java.nio.file.Files.isSymbolicLink(file.toPath())) { "Nova receipt page missing" }
        return AtomicFile(file).openRead().use { it.readNBytes(MAX_BYTES + 1) }.also {
            require(it.size <= MAX_BYTES && GuardianAnalysisReceiptPaging.digest(it) == page.cipherSha256) {
                "Nova receipt page differs from authenticated header"
            }
        }
    }

    private fun readAnalysisReceiptPage(page: GuardianAnalysisReceiptPaging.Page): List<JSONObject> =
        GuardianAnalysisReceiptPaging.verifiedRows(page, readAnalysisReceiptCipher(page)) {
            decode(it, pageAad(page.file))
        }

    /** Receipt pages are never overwritten in place. Publish a new encrypted header only
     * after all referenced pages are durable. A failed or interrupted update leaves the
     * previous header and every previously published receipt intact. */
    private fun writeAnalysisLedgerGuarded(rows: List<JSONObject>, mayCommit: () -> Boolean): Boolean {
        check(analysisLedger && rows.isNotEmpty())
        if (!mayCommit()) return false
        val old = read()
        val previous = old.firstOrNull()?.takeIf { it.getInt("version") == 2 }?.let {
            require(old.size == 1)
            GuardianAnalysisReceiptPaging.pages(it)
        }.orEmpty()
        // Verify referenced ciphertext rather than trusting an on-disk filename or cached index.
        previous.forEach { readAnalysisReceiptCipher(it) }
        val directory = analysisReceiptDirectory()
        val pages = GuardianAnalysisReceiptPaging.plan(rows.drop(1), previous) { chunk, digest ->
            check(mayCommit())
            check(directory.isDirectory || directory.mkdirs()) { "Nova receipt storage unavailable" }
            require(!java.nio.file.Files.isSymbolicLink(directory.toPath()))
            val name = UUID.randomUUID().toString() + ".enc"
            val file = File(directory, name)
            require(!file.exists())
            val cipher = encode(chunk, pageAad(name))
            writeBlob(AtomicFile(file), cipher)
            val page = GuardianAnalysisReceiptPaging.Page(name, chunk.size, digest, GuardianAnalysisReceiptPaging.digest(cipher))
            readAnalysisReceiptPage(page)
            page
        }
        val header = rows.first().put("version", 2)
            .put("receiptPagesV2", JSONArray(pages.map { it.json() }))
        if (!writeAdaptiveGuarded(listOf(header), mayCommit)) return false
        // Publication was read back successfully. Superseded or orphan pages are now
        // unreachable, and may be removed without dropping a single published receipt.
        val live = pages.mapTo(hashSetOf()) { it.file }
        directory.listFiles()?.forEach { file ->
            if (file.name.endsWith(".enc") && file.name !in live) runCatching { file.delete() }
        }
        return true
    }

    private fun analysisGrantWall(): Long = read().firstOrNull()?.optLong("grantedWall", 0L) ?: 0L

    private fun analysisGrantManualRevision(): String = read().firstOrNull()?.optString("grantedManualRevision").orEmpty()
    private fun manualRevision(choice: AssistantProviderChoice): String = choice.manualAccess.revision() ?: "default"

    private fun deferredIncomingMessages(): List<DeferredIncomingMessage> {
        val header = read().firstOrNull() ?: return emptyList()
        val pending = header.optJSONArray("deferredIncomingV1") ?: return emptyList()
        return List(pending.length()) { index ->
            val row = pending.getJSONObject(index)
            DeferredIncomingMessage(row.getString("conversationId"), row.getString("captureId"),
                row.getInt("retentionDays"))
        }.also { rows -> require(rows.map { it.captureId }.distinct().size == rows.size) }
    }

    private fun encodeAnalysisLedger(value: AutomaticMessageAnalysisLedger, grantedWall: Long = analysisGrantWall(),
        grantedManualRevision: String = analysisGrantManualRevision(),
        deferred: List<DeferredIncomingMessage> = deferredIncomingMessages()): List<JSONObject> {
        val scope = value.scope?.let {
            JSONObject().put("id", it.id).put("provider", it.provider.name)
                .put("selectionRevision", it.selectionRevision).put("connectionRevision", it.connectionRevision)
                .put("expiresAtMillis", it.expiresAtMillis).put("conversationIds", JSONArray(it.conversationIds.sorted()))
                .put("maxRequests", it.maxRequests).put("maxReservationMicroUsd", it.maxReservationMicroUsd)
                .put("allConversations", it.allConversations)
                .put("contextConsentScopeV1", it.id)
                .apply { if (it.includeUnflaggedLowContext) put("unflaggedLowContextConsentScopeV1", it.id) }
        }
        return listOf(JSONObject().put("version", 1).put("scope", scope ?: JSONObject.NULL)
            .put("grantedWall", if (scope != null) grantedWall else 0L)
            .put("grantedManualRevision", if (scope != null) grantedManualRevision else "")
            .put("deferredIncomingV1", JSONArray(if (scope == null) emptyList<JSONObject>() else deferred.map {
                JSONObject().put("conversationId", it.conversationId).put("captureId", it.captureId)
                    .put("retentionDays", it.retentionDays)
            }))) + value.receipts.map {
            JSONObject().put("scopeId", it.scopeId).put("sourceKeys", JSONArray(it.sourceKeys.sorted()))
                .put("requestId", it.requestId).put("reservedMicroUsd", it.reservedMicroUsd)
                .put("completed", it.completed)
        }
    }

    /** Queue progress metadata uses a distinct local encrypted archive. It never changes claims or spending. */
    fun readOwnerHistoryJournal(stillAuthorized: () -> Boolean): OwnerHistoryJournal? = synchronized(lock) {
        if (!stillAuthorized()) return@synchronized null
        val archive = GuardianCaptureStore(context, training = false, historyJournal = true)
        archive.read().singleOrNull()?.let { OwnerHistoryJournal.decode(it) }?.takeIf { stillAuthorized() }
    }

    fun writeOwnerHistoryJournal(journal: OwnerHistoryJournal?, stillAuthorized: () -> Boolean): Boolean = synchronized(lock) {
        if (!stillAuthorized()) return@synchronized false
        val archive = GuardianCaptureStore(context, training = false, historyJournal = true)
        val rows = listOfNotNull(journal?.encode())
        val blob = archive.encode(rows)
        if (blob.size > MAX_BYTES) return@synchronized false
        guardianGuardedAtomicWrite(archive.atomic, blob, stillAuthorized) &&
            archive.readBlob()?.contentEquals(blob) == true
    }

    /** The encrypted, owner-approved authority is independent of capture or provider selection. */
    fun readMessageAnalysisScope(): AutomaticMessageAnalysisScope? = synchronized(lock) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return@synchronized null
        messageAnalysisArchive().decodeAnalysisLedger().scope
    }

    fun isMessageAnalysisScopeCurrent(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        now: Long): Boolean = synchronized(lock) {
        if (!scope.allowsProvider(choice, now)) return@synchronized false
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        ledger.scope == scope && archive.analysisGrantManualRevision() == manualRevision(choice) &&
            (scope.persistentBudgetOnly || ledger.receipts.filter { it.scopeId == scope.id }.let { used ->
                used.size < scope.maxRequests && used.sumOf { it.reservedMicroUsd } < scope.maxReservationMicroUsd
            })
    }

    /** Explicit owner grant. Record grant time for future-only notification admission. */
    fun grantMessageAnalysisScope(scope: AutomaticMessageAnalysisScope, now: Long,
        stillAuthorized: () -> Boolean): Boolean = synchronized(lock) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION || !stillAuthorized()) return@synchronized false
        val choice = AssistantProviderSelection(context).choice()
        if (!scope.allowsProvider(choice, now)) return@synchronized false
        val archive = messageAnalysisArchive()
        val next = archive.decodeAnalysisLedger().grant(scope, now) ?: return@synchronized false
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(next, now, manualRevision(choice), deferred = emptyList())) {
            stillAuthorized() && AssistantProviderSelection(context).choice() == choice
        }.also { if (it) GuardianWhatsUpPause.disarmAiReview() }
    }

    fun revokeMessageAnalysisScope(): Boolean = synchronized(lock) {
        val archive = messageAnalysisArchive()
        val next = archive.decodeAnalysisLedger().revoke()
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(next, deferred = emptyList())) { true }
            .also { if (it) GuardianWhatsUpPause.disarmAiReview() }
    }

    /** Aggregate review can include a completed protected result, not any protected body.
     * Explicit holds, missing provenance, cooling and current source checks remain hard exclusions. */
    private fun eligibleStoredMessageEvidence(row: GuardianInboxRow, stored: JSONObject, aggregateOnly: Boolean): Boolean {
        if (stored.optBoolean("deleted") || stored.has("hold")) return false
        return eligibleMessageAdvisoryDisplay(row) || (aggregateOnly && eligibleProtectedHistorySource(row) &&
            (stored.optJSONObject("messageAnalysisV1")?.optBoolean("ownerHistoryProtected") == true ||
                stored.optJSONObject("cloud")?.optString("state") == GuardianCloudState.COMPLETE.name))
    }

    /** Exact identity, current provider and strictly decoded result; a completed receipt alone
     * cannot attest that readable result data survived restore or retention. */
    private fun verifiedMessageAdvisory(candidate: GuardianInboxRow, stored: JSONObject,
        receipt: AutomaticMessageReceipt?, choice: AssistantProviderChoice): ScopedMessageAdvisory? {
        val keys = setOf(candidate.id) + listOfNotNull(candidate.whatsUpRepost)
        if (receipt == null || !receipt.completed || receipt.sourceKeys != keys) return null
        val saved = stored.optJSONObject("messageAnalysisV1")
        val restored = stored.optJSONObject("portableMessageAnalysisV1")
        if (!stored.has("messageAnalysisV1") && restored != null) {
            if (restored.optString("requestId") != receipt.requestId) return null
            val portable = runCatching { PortableNovaMessageMemory.advisory(restored, receipt) }.getOrNull()
                ?.takeIf { it.captureId == candidate.id && it.provider == choice.provider } ?: return null
            return ScopedMessageAdvisory(portable.lesson, portable.intents, restored = true)
        }
        if (saved == null || saved.optString("requestId") != receipt.requestId ||
            saved.optString("provider") != choice.provider.name || saved.optString("selectionRevision") != choice.selectionRevision ||
            saved.optString("connectionRevision") != choice.connectionRevision || saved.optString("scopeId") != receipt.scopeId) return null
        return runCatching {
            val tags = saved.getJSONArray("intents")
            require(tags.length() <= AutomaticMessageAnalysisPolicy.intents.size)
            val intents = List(tags.length()) { tags.getString(it) }
            require(intents.distinct().size == intents.size && intents.all { it in AutomaticMessageAnalysisPolicy.intents })
            ScopedMessageAdvisory(CloudLesson.fromStored(saved.getJSONObject("lesson")), intents.toSet())
        }.getOrNull()
    }

    /** Repair the durable two-file commit only when the original encrypted response exists
     * and its provider, exact source keys, scope and request match the still-spent receipt.
     * Unknown/failed requests without a valid saved result remain unconfirmed indefinitely.
     * A portable/restored advisory cannot certify an unfinished local request. */
    private fun verifiedUnsettledMessageAdvisory(candidate: GuardianInboxRow, stored: JSONObject,
        receipt: AutomaticMessageReceipt?, choice: AssistantProviderChoice): ScopedMessageAdvisory? {
        if (receipt == null || receipt.completed) return null
        val saved = stored.optJSONObject("messageAnalysisV1") ?: return null
        if ((saved.opt("at") as? Number)?.toLong()?.let { it > 0L } != true) return null
        return verifiedMessageAdvisory(candidate, stored, receipt.copy(completed = true), choice)
    }

    /** No transport and no change to consent, reservations, or deduplication identities.
     * This only finalizes authenticated local results which passed the exact-source checks. */
    private fun finalizeDurableMessageResults(archive: GuardianCaptureStore, ledger: AutomaticMessageAnalysisLedger,
        verifiedRequests: Set<String>, stillAuthorized: () -> Boolean): Boolean {
        if (verifiedRequests.isEmpty()) return stillAuthorized()
        if (!stillAuthorized() || archive.decodeAnalysisLedger() != ledger ||
            !ledger.receipts.filterNot { it.completed }.mapTo(hashSetOf()) { it.requestId }
                .containsAll(verifiedRequests)) return false
        val next = ledger.copy(receipts = ledger.receipts.map { receipt ->
            if (receipt.requestId in verifiedRequests) receipt.copy(completed = true) else receipt
        })
        return runCatching {
            archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(next), stillAuthorized)
        }.getOrDefault(false)
    }

    /** One authenticated archive scan. No body or provider request is returned to the UI.
     * Count actual raw retained IDs, including duplicate records, not only displayed rows. */
    fun historyReviewPlan(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        selectedConversations: Set<String>, allSelected: Boolean, ownerHistoryProtected: Boolean,
        days: Int, now: GuardianInboxClock, stillAuthorized: () -> Boolean): HistoryReviewPlan? = synchronized(lock) {
        if (!stillAuthorized() || !GuardianMessageAnalysisScheduler.allowed(context) ||
            !isMessageAnalysisScopeCurrent(scope, choice, now.wall)) return@synchronized null
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        val receiptsByKey = ledger.receipts.flatMap { receipt -> receipt.sourceKeys.map { it to receipt } }.toMap()
        val raw = retainedRows(days, now.wall).filterNot { it.optBoolean("deleted") }.associateBy { it.getString("id") }
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        val contacts = monitoredContacts()
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
        val result = linkedMapOf<String, HistoryCaptureStatus>()
        val recoverableRequests = linkedMapOf<String, String>() // capture ID -> claim UUID, never shown to UI
        for (entry in entries) {
            if (!stillAuthorized()) return@synchronized null
            if (!allSelected && entry.stableId !in selectedConversations) continue
            val hidden = entry.stableId in concealed || concealed.values.any { ids -> ids.any(entry.sourceIds::contains) }
            val paused = entry.messages.any { pause?.blocks(it) == true }
            val represented = entry.messages.mapTo(hashSetOf()) { it.id }
            val common = when {
                hidden -> HistoryCaptureStatus.CONCEALED
                paused -> HistoryCaptureStatus.PAUSED
                !scope.allows(choice, entry.stableId, now.wall) -> HistoryCaptureStatus.OUTSIDE_SCOPE
                else -> null
            }
            for (id in entry.sourceIds - represented) result[id] = common ?: HistoryCaptureStatus.DUPLICATE
            for (row in entry.messages) {
                val stored = raw[row.id]
                val receipt = receiptsByKey[row.id] ?: row.whatsUpRepost?.let(receiptsByKey::get)
                val legacy = stored?.optJSONObject("cloud")?.optString("state")
                result[row.id] = common ?: when {
                    stored == null -> HistoryCaptureStatus.UNAVAILABLE
                    receipt != null -> when {
                        !receipt.completed -> {
                            if (eligibleStoredMessageEvidence(row, stored, aggregateOnly = true) &&
                                GuardianCapture.automaticReminderSourceAllowed(context, row, contacts) &&
                                AutomaticMessageAnalysisPolicy.eligible(stored.getString("text")) &&
                                verifiedUnsettledMessageAdvisory(row, stored, receipt, choice) != null) {
                                recoverableRequests[row.id] = receipt.requestId
                                HistoryCaptureStatus.SAVED
                            } else HistoryCaptureStatus.CLAIMED
                        }
                        eligibleStoredMessageEvidence(row, stored, aggregateOnly = true) &&
                            GuardianCapture.automaticReminderSourceAllowed(context, row, contacts) &&
                            AutomaticMessageAnalysisPolicy.eligible(stored.getString("text")) &&
                            verifiedMessageAdvisory(row, stored, receipt, choice) != null -> HistoryCaptureStatus.SAVED
                        else -> HistoryCaptureStatus.COMPLETED_UNAVAILABLE
                    }
                    legacy in setOf(GuardianCloudState.QUEUED.name, GuardianCloudState.SENDING.name,
                        GuardianCloudState.COMPLETE.name, GuardianCloudState.UNKNOWN.name) -> HistoryCaptureStatus.LEGACY_CLOUD
                    // Orphaned saved results remain non-resubmittable even without a matching receipt.
                    stored.has("messageAnalysisV1") || stored.has("portableMessageAnalysisV1") -> HistoryCaptureStatus.COMPLETED_UNAVAILABLE
                    row.whatsUpHeld || stored.has("hold") || row.remainingMillis > 0L ||
                        row.section == GuardianInboxSection.COOLING -> HistoryCaptureStatus.HELD
                    row.captureAccount == null -> HistoryCaptureStatus.UNKNOWN_ACCOUNT
                    row.partialCapture != false -> HistoryCaptureStatus.PARTIAL
                    !GuardianCapture.automaticReminderSourceAllowed(context, row, contacts) -> HistoryCaptureStatus.SOURCE_NOT_ALLOWED
                    !AutomaticMessageAnalysisPolicy.eligible(stored.getString("text")) -> HistoryCaptureStatus.SENSITIVE
                    !eligibleLocalHistoryReview(row) && !ownerHistoryProtected -> HistoryCaptureStatus.PROTECTED
                    else -> HistoryCaptureStatus.READY
                }
            }
        }
        // Every retained undeleted capture has an inventory outcome in the all-history view,
        // including any row that cannot currently be represented in an authorised thread.
        if (allSelected) for (id in raw.keys) result.putIfAbsent(id, HistoryCaptureStatus.UNAVAILABLE)
        fun current() = stillAuthorized() && GuardianWhatsUpPause.current(context) == pause &&
            whatsUpConcealedConversations() == concealed && isMessageAnalysisScopeCurrent(scope, choice, now.wall)
        if (!finalizeDurableMessageResults(archive, ledger, recoverableRequests.values.toSet(), ::current)) {
            recoverableRequests.keys.forEach { result[it] = HistoryCaptureStatus.CLAIMED }
        }
        HistoryReviewPlan(result).takeIf { current() }
    }

    /** Called only while holding the archive lock, not during network I/O. */
    private fun messageAnalysisSource(conversationId: String, captureId: String, days: Int,
        now: GuardianInboxClock, deferredAdmission: Boolean = false, ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = true, includeUnflaggedLowContext: Boolean = false): Pair<JSONObject, Set<String>>? {
        if (!(if (deferredAdmission) GuardianMessageAnalysisScheduler.mayDefer(context)
                else GuardianMessageAnalysisScheduler.allowed(context))) return null
        val pause = GuardianWhatsUpPause.current(context)
        val concealed = whatsUpConcealedConversations()
        val entry = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
            whatsUpRows(days, now), showSenders = false).singleOrNull { it.stableId == conversationId }
            ?: return null
        if (entry.stableId in concealed || concealed.values.any { sources -> sources.any(entry.sourceIds::contains) } ||
            entry.messages.any { pause?.blocks(it) == true }) return null
        val row = entry.messages.singleOrNull { it.id == captureId &&
            eligibleScopedMessageSource(it, automaticFutureOnly, includeUnflaggedLowContext, ownerHistoryProtected) }
            ?: return null
        if (!GuardianCapture.automaticReminderSourceAllowed(context, row, monitoredContacts())) return null
        val stored = retainedRows(days, now.wall).singleOrNull {
            it.getString("id") == captureId && !it.optBoolean("deleted") && !it.has("hold") }
            ?: return null
        if (!AutomaticMessageAnalysisPolicy.eligible(stored.getString("text")) ||
            stored.has("messageAnalysisV1") || stored.has("portableMessageAnalysisV1")) return null
        // Never send a capture already queued, submitted or analysed by the legacy cloud lane.
        if (stored.optJSONObject("cloud")?.optString("state") in setOf(
                GuardianCloudState.QUEUED.name, GuardianCloudState.SENDING.name,
                GuardianCloudState.COMPLETE.name, GuardianCloudState.UNKNOWN.name)) return null
        return stored to (setOf(row.id) + listOfNotNull(row.whatsUpRepost))
    }

    /** Persist exact future captures while the device is locked; this is local metadata only.
     * A separate current unlocked authority is mandatory when subsequently taking work.
     * The encrypted ledger (not a recoverable history row) owns the queue and grant ID. */
    fun deferIncomingMessageAnalysis(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        ids: Set<String>, days: Int, now: GuardianInboxClock, stillCurrent: () -> Boolean): Boolean = synchronized(lock) {
        if (ids.isEmpty() || ids.size > 32 || !stillCurrent() ||
            !GuardianMessageAnalysisScheduler.mayDefer(context) ||
            !isMessageAnalysisScopeCurrent(scope, choice, now.wall)) return@synchronized false
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        val grant = archive.analysisGrantWall()
        val pause = GuardianWhatsUpPause.current(context)
        val previous = archive.deferredIncomingMessages()
        val capacity = if (scope.persistentBudgetOnly) Int.MAX_VALUE else
            (scope.maxRequests - ledger.receipts.count { it.scopeId == scope.id }).coerceAtLeast(0)
        if (previous.size >= capacity || grant <= 0L) return@synchronized false
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
        val additions = entries.filter { scope.allows(choice, it.stableId, now.wall) }.flatMap { entry ->
            entry.messages.filter { row -> row.id in ids && incomingMessageWithinGrant(grant, row.arrivedAt, row.time) }
                .mapNotNull { row ->
                    if (!stillCurrent()) return@mapNotNull null
                    val (_, keys) = messageAnalysisSource(entry.stableId, row.id, days, now,
                        deferredAdmission = true, includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@mapNotNull null
                    if (ledger.receipts.any { receipt -> receipt.sourceKeys.any(keys::contains) }) return@mapNotNull null
                    DeferredIncomingMessage(entry.stableId, row.id, days)
                }
        }
        val next = extendDeferredIncomingMessages(previous, additions, capacity)
        if (next == previous) return@synchronized false
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(ledger, deferred = next)) {
            stillCurrent() && GuardianMessageAnalysisScheduler.mayDefer(context) &&
                AssistantProviderSelection(context).choice() == choice && GuardianWhatsUpPause.current(context) == pause
        }
    }

    /** Peek at the next exact opportunity. A transient gateway failure before a durable claim
     * leaves the work pending; the durable receipt, not the queue, prevents paid retries.
     * Current scope, privacy, retention and dedup are rechecked, stale entries are retired. */
    fun takeDeferredIncomingMessageAnalysis(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        days: Int, now: GuardianInboxClock, stillAuthorized: () -> Boolean): ScopedMessageCandidate? = synchronized(lock) {
        if (!stillAuthorized() || !GuardianMessageAnalysisScheduler.allowed(context) ||
            !isMessageAnalysisScopeCurrent(scope, choice, now.wall)) return@synchronized null
        val archive = messageAnalysisArchive()
        val pending = archive.deferredIncomingMessages()
        if (pending.isEmpty()) return@synchronized null
        val ledger = archive.decodeAnalysisLedger()
        val pause = GuardianWhatsUpPause.current(context)
        var candidate: ScopedMessageCandidate? = null
        var examined = 0
        for (item in pending) {
            if (!stillAuthorized()) return@synchronized null
            examined++
            if (item.retentionDays != days) continue
            val exact = messageAnalysisCandidates(scope, choice, setOf(item.captureId), days, now,
                stillAuthorized, incomingOnly = true).singleOrNull() ?: continue
            if (exact.conversationId != item.conversationId) continue
            candidate = exact
            break
        }
        val discarded = if (candidate == null) examined else examined - 1
        if (discarded > 0 && !archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(ledger, deferred = pending.drop(discarded))) {
                stillAuthorized() && GuardianWhatsUpPause.current(context) == pause
            }) return@synchronized null
        candidate.takeIf { stillAuthorized() }
    }

    /** Retire an exact completed/uncertain dispatch opportunity. Its durable receipt remains. */
    fun retireDeferredIncomingMessageAnalysis(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        candidate: ScopedMessageCandidate, stillAuthorized: () -> Boolean): Boolean = synchronized(lock) {
        if (!stillAuthorized()) return@synchronized false
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        if (ledger.scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice) ||
            ledger.receipts.none { candidate.captureId in it.sourceKeys }) return@synchronized false
        val pending = archive.deferredIncomingMessages()
        val next = pending.filterNot { it.captureId == candidate.captureId && it.conversationId == candidate.conversationId }
        if (next == pending) return@synchronized true
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(ledger, deferred = next), stillAuthorized)
    }

    /** The dispatcher may lose the exact source after it was peeked (read/delete, hold,
     * scope changes). Retire only after current source admission independently confirms
     * the stale candidate is no longer eligible, otherwise stop rather than spin/send. */
    fun discardDeferredIncomingIfIneligible(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        candidate: ScopedMessageCandidate, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): Boolean = synchronized(lock) {
        if (!stillAuthorized() || !GuardianMessageAnalysisScheduler.allowed(context) ||
            !isMessageAnalysisScopeCurrent(scope, choice, now.wall)) return@synchronized false
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        val pending = archive.deferredIncomingMessages()
        val pause = GuardianWhatsUpPause.current(context)
        val concealed = whatsUpConcealedConversations()
        if (pending.none { it.captureId == candidate.captureId && it.conversationId == candidate.conversationId }) return@synchronized false
        val admitted = messageAnalysisCandidates(scope, choice, setOf(candidate.captureId), days, now,
            stillAuthorized, incomingOnly = true)
        if (!stillAuthorized() || admitted.any { it.conversationId == candidate.conversationId }) return@synchronized false
        val next = pending.filterNot { it.captureId == candidate.captureId && it.conversationId == candidate.conversationId }
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(ledger, deferred = next)) {
            stillAuthorized() && GuardianWhatsUpPause.current(context) == pause &&
                whatsUpConcealedConversations() == concealed && isMessageAnalysisScopeCurrent(scope, choice, now.wall)
        }
    }

    /** Admit exact source IDs only, and never use a captured notification as implicit history approval.
     * The body stays in encrypted storage until the dispatcher separately revalidates it. */
    fun messageAnalysisCandidates(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        ids: Set<String>, days: Int, now: GuardianInboxClock, stillAuthorized: () -> Boolean,
        incomingOnly: Boolean = false, ownerHistoryProtected: Boolean = false): List<ScopedMessageCandidate> = synchronized(lock) {
        if (ids.isEmpty() || ids.size > 32 || !stillAuthorized() ||
            uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return@synchronized emptyList()
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        if (ledger.scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice))
            return@synchronized emptyList()
        if (!scope.persistentBudgetOnly) {
            val spent = ledger.receipts.filter { it.scopeId == scope.id }
            if (spent.size >= scope.maxRequests || spent.sumOf { it.reservedMicroUsd } >= scope.maxReservationMicroUsd)
                return@synchronized emptyList()
        }
        val grantedWall = archive.analysisGrantWall()
        if (incomingOnly && grantedWall <= 0L) return@synchronized emptyList()
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
        val candidates = entries.filter { scope.allows(choice, it.stableId, now.wall) }.flatMap { entry ->
            entry.messages.filter { row ->
                row.id in ids && (!incomingOnly || incomingMessageWithinGrant(grantedWall, row.arrivedAt, row.time))
            }.mapNotNull { row ->
                if (!stillAuthorized()) return@mapNotNull null
                val (_, keys) = messageAnalysisSource(entry.stableId, row.id, days, now,
                    ownerHistoryProtected = ownerHistoryProtected && !incomingOnly, automaticFutureOnly = incomingOnly,
                    includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@mapNotNull null
                if (ledger.receipts.any { receipt -> receipt.sourceKeys.any(keys::contains) }) return@mapNotNull null
                ScopedMessageCandidate(entry.stableId, row.id)
            }
        }
        candidates.takeIf { stillAuthorized() }.orEmpty()
    }

    /** Bulk local-only source intersection for authenticated Primary backup. Mirrors existing
     * source protection checks without requiring a configured cloud connection or submitting text.
     * No raw capture is ever exported or created from the portable section. */
    private data class PortableMemorySource(val keys: Set<String>, val row: GuardianInboxRow)

    private fun portableMemorySources(rows: List<JSONObject>, days: Int, now: GuardianInboxClock):
        Map<String, PortableMemorySource> {
        val stored = rows.filter { !it.optBoolean("deleted") && !it.has("hold") }
            .associateBy { it.getString("id") }
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        val contacts = monitoredContacts()
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
        return buildMap {
            for (entry in entries) {
                if (entry.stableId in concealed || concealed.values.any { sources -> sources.any(entry.sourceIds::contains) } ||
                    entry.messages.any { pause?.blocks(it) == true }) continue
                for (candidate in entry.messages) {
                    val row = stored[candidate.id] ?: continue
                    if (!eligibleLocalHistoryReview(candidate) ||
                        !GuardianCapture.automaticReminderSourceAllowed(context, candidate, contacts) ||
                        !AutomaticMessageAnalysisPolicy.eligible(row.getString("text")) ||
                        row.optJSONObject("cloud")?.optString("state") in setOf(GuardianCloudState.QUEUED.name,
                            GuardianCloudState.SENDING.name, GuardianCloudState.COMPLETE.name, GuardianCloudState.UNKNOWN.name)) continue
                    put(candidate.id, PortableMemorySource(setOf(candidate.id) + listOfNotNull(candidate.whatsUpRepost), candidate))
                }
            }
        }
    }

    /** A separately selected Primary backup includes saved eligible advisories and immutable
     * dedup receipts only. Live consent, connection revisions and deferred work never leave. */
    internal fun backupNovaMessageMemory(days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): ByteArray = synchronized(lock) {
        check(stillAuthorized())
        val ledger = messageAnalysisArchive().decodeAnalysisLedger()
        val receipts = ledger.receipts.associateBy { it.requestId }
        val pause = GuardianWhatsUpPause.current(context)
        val concealed = whatsUpConcealedConversations()
        val rows = retainedRows(days, now.wall)
        val sources = portableMemorySources(rows, days, now)
        val advisories = rows.mapNotNull { row ->
            check(stillAuthorized())
            val id = row.getString("id")
            val keys = sources[id]?.keys ?: return@mapNotNull null
            val live = row.optJSONObject("messageAnalysisV1")
            val restored = row.optJSONObject("portableMessageAnalysisV1")
            fun extract(saved: JSONObject?, portable: Boolean): PortableNovaAdvisory? = runCatching {
                checkNotNull(saved)
                val receipt = checkNotNull(receipts[saved.getString("requestId")])
                require(receipt.completed && receipt.sourceKeys == keys)
                if (portable) PortableNovaMessageMemory.advisory(saved, receipt)
                else {
                    require(saved.getString("scopeId") == receipt.scopeId)
                    val tags = saved.getJSONArray("intents")
                    require(tags.length() <= AutomaticMessageAnalysisPolicy.intents.size)
                    val intents = List(tags.length()) { tags.getString(it) }
                    require(intents.distinct().size == intents.size)
                    PortableNovaAdvisory(id, receipt, AssistantProvider.valueOf(saved.getString("provider")),
                        CloudLesson.fromStored(saved.getJSONObject("lesson")), intents.toSet())
                }
            }.getOrNull()?.takeIf { it.captureId == id }
            extract(live, false) ?: extract(restored, true)
        }
        fun mayExport(): Boolean {
            if (!stillAuthorized() || GuardianCapture.retention(context) != days ||
                GuardianWhatsUpPause.current(context) != pause || whatsUpConcealedConversations() != concealed) return false
            val currentContacts = monitoredContacts()
            return advisories.all {
                sources[it.captureId]?.let { source ->
                    GuardianCapture.automaticReminderSourceAllowed(context, source.row, currentContacts)
                } == true
            }
        }
        check(mayExport())
        PortableNovaMessageMemory(ledger.receipts, advisories).encode().also {
            if (!mayExport()) { it.fill(0); error("Nova memory backup interrupted") }
        }
    }

    /** Restore exact matching eligible captures only; never create/resurrect message rows.
     * Existing dedup history is preserved, and a restore revokes live scopes and queues.
     * Publish dedup receipts first so an interruption cannot reopen a previously paid source. */
    internal fun restoreNovaMessageMemory(memory: PortableNovaMessageMemory, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): NovaMemoryRestoreResult = synchronized(lock) {
        check(stillAuthorized())
        val archive = messageAnalysisArchive()
        val current = archive.decodeAnalysisLedger()
        val merged = memory.mergedReceipts(current.receipts)
        val next = AutomaticMessageAnalysisLedger(receipts = merged)
        val ledgerRows = archive.encodeAnalysisLedger(next, grantedWall = 0L, grantedManualRevision = "", deferred = emptyList())
        val rows = retainedRows(days, now.wall)
        val pause = GuardianWhatsUpPause.current(context)
        val concealed = whatsUpConcealedConversations()
        val sources = portableMemorySources(rows, days, now)
        val byId = rows.associateBy { it.getString("id") }
        val receipts = merged.associateBy { it.requestId }
        var attached = 0
        var changed = false
        val attachedSources = mutableListOf<GuardianInboxRow>()
        for (advisory in memory.advisories) {
            check(stillAuthorized())
            val source = sources[advisory.captureId] ?: continue
            if (source.keys != advisory.receipt.sourceKeys || receipts[advisory.receipt.requestId] != advisory.receipt) continue
            val row = byId[advisory.captureId] ?: continue
            // Existing local or previously restored analyses are not replaced.
            if (row.has("messageAnalysisV1") || row.has("portableMessageAnalysisV1")) continue
            row.put("portableMessageAnalysisV1", PortableNovaMessageMemory.advisoryJson(advisory))
            attached++
            attachedSources += source.row
            changed = true
        }
        fun mayCommit(): Boolean {
            if (!stillAuthorized() || GuardianCapture.retention(context) != days ||
                GuardianWhatsUpPause.current(context) != pause || whatsUpConcealedConversations() != concealed) return false
            val currentContacts = monitoredContacts()
            return attachedSources.all { GuardianCapture.automaticReminderSourceAllowed(context, it, currentContacts) }
        }
        require(!changed || fits(rows)) { "Nova message archive exceeds local capacity" }
        check(archive.writeAnalysisLedgerGuarded(ledgerRows, ::mayCommit))
        if (changed) check(writeAdaptiveGuarded(rows, ::mayCommit))
        check(stillAuthorized())
        NovaMemoryRestoreResult(merged.size - current.receipts.size, attached, memory.advisories.size - attached)
    }

    /** Only an authenticated, visible thread may ask for advisory metadata using its exact IDs.
     * Revocation/expiry stops future sends, not previously verified advisories. Recheck source,
     * completed receipt and exact current provider revisions without returning a body. */
    fun messageAnalysisAdvisories(ids: Set<String>, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): Map<String, ScopedMessageAdvisory> =
        messageAnalysisAdvisories(ids, days, now, stillAuthorized, aggregateOnly = false).orEmpty()

    private fun messageAnalysisAdvisories(ids: Set<String>, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean, aggregateOnly: Boolean, includeLegacy: Boolean = true,
        projection: Pair<List<WhatsUpConversationEntry>, List<JSONObject>>? = null): Map<String, ScopedMessageAdvisory>? = synchronized(lock) {
        if (ids.isEmpty() || ids.size > (if (aggregateOnly) MAX_CAPTURE_RECORDS else 256) || !stillAuthorized() ||
            !GuardianMessageAnalysisScheduler.allowed(context)) return@synchronized null
        val (_, choice) = GuardianMessageAnalysisScheduler.currentConnection(context) ?: return@synchronized null
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        val storedRows = projection?.second ?: retainedRows(days, now.wall)
        val entries = projection?.first ?: uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
            projectWhatsUpRows(storedRows, days, now), false)
        val advisories = linkedMapOf<String, ScopedMessageAdvisory>()
        val recoverableRequests = linkedMapOf<String, String>()
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        val contacts = monitoredContacts()
        val storedById = storedRows.filterNot { it.optBoolean("deleted") || it.has("hold") }
            .associateBy { it.getString("id") }
        val receipts = ledger.receipts.associateBy { it.requestId }
        for (entry in entries) {
            if (entry.stableId in concealed || concealed.values.any { sources -> sources.any(entry.sourceIds::contains) } ||
                entry.messages.any { pause?.blocks(it) == true }) continue
            for (candidate in entry.messages.filter { it.id in ids }) {
                if (!stillAuthorized()) return@synchronized null
                val stored = storedById[candidate.id] ?: continue
                if (!eligibleStoredMessageEvidence(candidate, stored, aggregateOnly)) continue
                if (!GuardianCapture.automaticReminderSourceAllowed(context, candidate, contacts) ||
                    !AutomaticMessageAnalysisPolicy.eligible(stored.getString("text"))) continue
                val legacy = stored.optJSONObject("cloud")
                if (legacy?.optString("state") in setOf(GuardianCloudState.QUEUED.name, GuardianCloudState.SENDING.name,
                        GuardianCloudState.COMPLETE.name, GuardianCloudState.UNKNOWN.name)) {
                    if (includeLegacy && aggregateOnly && legacy?.optString("state") == GuardianCloudState.COMPLETE.name) {
                        runCatching { CloudLesson.fromStored(legacy.getJSONObject("lesson")) }.getOrNull()?.let {
                            advisories[candidate.id] = ScopedMessageAdvisory(it, emptySet())
                        }
                    }
                    continue
                }
                val request = (stored.optJSONObject("messageAnalysisV1") ?: stored.optJSONObject("portableMessageAnalysisV1"))
                    ?.optString("requestId") ?: continue
                val receipt = receipts[request]
                val result = verifiedMessageAdvisory(candidate, stored, receipt, choice) ?:
                    verifiedUnsettledMessageAdvisory(candidate, stored, receipt, choice)?.also {
                        recoverableRequests[candidate.id] = checkNotNull(receipt).requestId
                    } ?: continue
                advisories[candidate.id] = result
            }
        }
        fun current() = stillAuthorized() && GuardianMessageAnalysisScheduler.allowed(context) &&
            GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice &&
            GuardianWhatsUpPause.current(context) == pause && whatsUpConcealedConversations() == concealed &&
            GuardianCapture.retention(context) == days
        if (!finalizeDurableMessageResults(archive, ledger, recoverableRequests.values.toSet(), ::current)) {
            recoverableRequests.keys.forEach(advisories::remove)
        }
        advisories.takeIf { current() }
    }

    /** Aggregate-only projection. No summary or individual protected tag leaves the archive. */
    fun conversationMessageEvidence(ids: Set<String>, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean): Map<String, ConversationMessageEvidence>? =
        messageAnalysisAdvisories(ids, days, now, stillAuthorized, aggregateOnly = true)
            ?.mapValues { (_, advisory) -> advisory.conversationEvidence() }
            ?.takeIf { stillAuthorized() }

    fun messageAnalysisBody(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        conversationId: String, captureId: String, requestId: String, days: Int,
        now: GuardianInboxClock, stillAuthorized: () -> Boolean, ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = !ownerHistoryProtected): String? = synchronized(lock) {
        if (!stillAuthorized() || !scope.allows(choice, conversationId, now.wall)) return@synchronized null
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        if (ledger.scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice)) return@synchronized null
        val (stored, keys) = messageAnalysisSource(conversationId, captureId, days, now, ownerHistoryProtected = ownerHistoryProtected,
            automaticFutureOnly = automaticFutureOnly, includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@synchronized null
        if (automaticFutureOnly && !incomingMessageWithinGrant(archive.analysisGrantWall(), stored.getLong("capturedAt"),
                stored.getLong("messageAt"))) return@synchronized null
        val overlapping = ledger.receipts.filter { it.requestId == requestId || it.sourceKeys.any(keys::contains) }
        if (overlapping.isNotEmpty() && !overlapping.singleOrNull().let {
                it != null && it.scopeId == scope.id && it.requestId == requestId && it.sourceKeys == keys && !it.completed
            }) return@synchronized null
        stored.getString("text").takeIf { stillAuthorized() }
    }

    /** Short, earlier messages from the exact same authorised conversation, not another account.
     * Null means the target or consent is no longer valid; empty means no eligible context exists.
     * Every prior message is separately screened through the current capture/privacy source gate. */
    fun messageAnalysisContext(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        conversationId: String, captureId: String, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean, ownerHistoryProtected: Boolean = false, automaticFutureOnly: Boolean = true): List<String>? = synchronized(lock) {
        if (!stillAuthorized() || !scope.allows(choice, conversationId, now.wall)) return@synchronized null
        val archive = messageAnalysisArchive()
        if (archive.decodeAnalysisLedger().scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice)) return@synchronized null
        val (target, _) = messageAnalysisSource(conversationId, captureId, days, now,
            ownerHistoryProtected = ownerHistoryProtected, automaticFutureOnly = automaticFutureOnly,
            includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@synchronized null
        val time = target.getLong("messageAt")
        val grantWall = archive.analysisGrantWall()
        if (automaticFutureOnly && !incomingMessageWithinGrant(grantWall, target.getLong("capturedAt"), time)) return@synchronized null
        val entry = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
            .singleOrNull { it.stableId == conversationId } ?: return@synchronized null
        val storedById = retainedRows(days, now.wall).associateBy { it.getString("id") }
        val contacts = monitoredContacts()
        val priorMessages = entry.messages.asSequence()
            .filter { it.id != captureId && it.time < time && it.time >= time - 1_800_000L &&
                (!automaticFutureOnly || incomingMessageWithinGrant(grantWall, it.arrivedAt, it.time)) &&
                eligibleAutomaticMessageSource(it, automaticFutureOnly && scope.includeUnflaggedLowContext) &&
                GuardianCapture.automaticReminderSourceAllowed(context, it, contacts) }
            .sortedByDescending { it.time }
            .mapNotNull { prior ->
                val row = storedById[prior.id] ?: return@mapNotNull null
                if (row.optBoolean("deleted") || row.has("hold")) return@mapNotNull null
                row.getString("text").takeIf(AutomaticMessageAnalysisPolicy::eligible)
            }.take(3).toList().asReversed()
        priorMessages.takeIf { stillAuthorized() && archive.decodeAnalysisLedger().scope == scope && archive.analysisGrantManualRevision() == manualRevision(choice) }
    }

    /** Persist a no-retry receipt before the transport can write any message bytes. */
    fun reserveMessageAnalysis(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        conversationId: String, captureId: String, message: String, requestId: String,
        amount: Long, days: Int, now: GuardianInboxClock, stillAuthorized: () -> Boolean, ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = !ownerHistoryProtected): Boolean =
        synchronized(lock) {
            if (!stillAuthorized()) return@synchronized false
            val pause = GuardianWhatsUpPause.current(context)
            val (stored, keys) = messageAnalysisSource(conversationId, captureId, days, now, ownerHistoryProtected = ownerHistoryProtected,
            automaticFutureOnly = automaticFutureOnly, includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@synchronized false
            if (stored.getString("text") != message) return@synchronized false
            val archive = messageAnalysisArchive()
            if (archive.analysisGrantManualRevision() != manualRevision(choice) || automaticFutureOnly &&
                !incomingMessageWithinGrant(archive.analysisGrantWall(), stored.getLong("capturedAt"),
                    stored.getLong("messageAt"))) return@synchronized false
            val next = archive.decodeAnalysisLedger().claim(scope, choice, conversationId, keys,
                requestId, amount, now.wall) ?: return@synchronized false
            // The authenticated provider response is bounded by the client at 32 KiB. Allow
            // twice that plus local metadata before making a paid claim; never knowingly
            // dispatch work whose result cannot fit the existing encrypted archive.
            if ((readBlob()?.size ?: 0) > MAX_BYTES - 67_584) return@synchronized false
            archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(next)) {
                stillAuthorized() && GuardianWhatsUpPause.current(context) == pause
            }
        }

    /** Save the verified result as a separate advisory, never an owner label or safety override.
     * Receipt completion follows durable result storage; a crash between them cannot reopen spend. */
    fun completeMessageAnalysis(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        conversationId: String, captureId: String, message: String, requestId: String,
        reply: AutomaticMessageAnalysisReply, days: Int, now: GuardianInboxClock,
        stillAuthorized: () -> Boolean, ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = !ownerHistoryProtected): Boolean = synchronized(lock) {
        if (!stillAuthorized() || !scope.allows(choice, conversationId, now.wall)) return@synchronized false
        val pause = GuardianWhatsUpPause.current(context)
        val (stored, keys) = messageAnalysisSource(conversationId, captureId, days, now, ownerHistoryProtected = ownerHistoryProtected,
            automaticFutureOnly = automaticFutureOnly, includeUnflaggedLowContext = scope.includeUnflaggedLowContext) ?: return@synchronized false
        if (stored.getString("text") != message) return@synchronized false
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        if (automaticFutureOnly && !incomingMessageWithinGrant(archive.analysisGrantWall(), stored.getLong("capturedAt"),
                stored.getLong("messageAt"))) return@synchronized false
        if (ledger.scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice) || ledger.receipts.none {
                it.scopeId == scope.id && it.requestId == requestId && it.sourceKeys == keys && !it.completed
            }) return@synchronized false
        val next = ledger.complete(scope, requestId) ?: return@synchronized false
        val rows = retainedRows(days, now.wall)
        val row = rows.singleOrNull { it.getString("id") == captureId && !it.optBoolean("deleted") } ?: return@synchronized false
        row.put("messageAnalysisV1", JSONObject().put("scopeId", scope.id).put("requestId", requestId)
            .put("provider", scope.provider.name).put("selectionRevision", scope.selectionRevision)
            .put("connectionRevision", scope.connectionRevision).put("at", now.wall)
            .put("ownerHistoryProtected", ownerHistoryProtected)
            .put("automaticFutureV112", automaticFutureOnly)
            .put("lesson", reply.lesson.json()).put("intents", JSONArray(reply.intents.sorted())))
        fun mayCommit() = stillAuthorized() && GuardianWhatsUpPause.current(context) == pause
        if (!fits(rows) || !writeAdaptiveGuarded(rows, ::mayCommit)) return@synchronized false
        archive.writeAnalysisLedgerGuarded(archive.encodeAnalysisLedger(next), ::mayCommit)
    }

    /** Reclassify unresolved captures on-device while preserving any prior protection decision. */
    fun reassessWhatsUpHistory(ids: Set<String>, days: Int, now: GuardianInboxClock): Int = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        val ownerExamples by lazy { examples(rows) }
        var updated = 0
        for (stored in rows) {
            if (stored.getString("id") !in ids || stored.optBoolean("deleted") || stored.has("hold")) continue
            val row = inboxRow(stored, now, days)
            if (row.remainingMillis > 0 || row.ownerLabel != null ||
                row.originalAssessment == GuardianAssessment.UPSETTING || row.patterns.orEmpty().isNotEmpty() ||
                row.assessment != null && (row.assessment != GuardianAssessment.UNCERTAIN ||
                    row.assessmentReason != null)) continue
            val decision = guardianContentDecision(
                stored.getString("text"), ownerExamples, contextFor(stored, rows), rowSensitivity(stored),
            )
            applyAssessment(stored, decision, now)
            updated++
        }
        if (updated > 0) write(rows)
        updated
    }

    /** Authenticated list only. Do not reuse this projection for notifications,
     * badges, Companion, training or AI input. Read bodies and evidence under one archive lock. */
    fun whatsUpListPreviews(entries: List<WhatsUpConversationEntry>, days: Int, now: GuardianInboxClock,
        readSession: GuardianWhatsUpReadSession? = null,
        allowed: () -> Boolean): Map<String, WhatsUpListPreview> = synchronized(lock) {
        if (!allowed()) return@synchronized emptyMap()
        val concealment = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        // Select exact records from a verified reader session, or regroup one full
        // authoritative decrypt on a miss. The ledger still validates receipts independently.
        val selected = whatsUpSessionSelection(readSession, entries.mapTo(hashSetOf()) { it.newestId }, days, allowed)
        if (!allowed()) return@synchronized emptyMap()
        val storedRows = selected?.rows ?: retainedRows(days, now.wall)
        val projected = projectWhatsUpRows(storedRows, days, now)
        // Group membership came from the authenticated store snapshot, not UI
        // input. Recompute time-dependent safety fields on the exact selected
        // records; no stale cooldown / retention / cloud state is reused.
        val currentEntries = if (selected == null) {
            uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(projected, false)
        } else {
            val fresh = projected.associateBy { it.id }
            selected.entries.filter { it.newestId in fresh }.map { entry ->
                entry.copy(messages = entry.messages.map { fresh[it.id] ?: it })
            }
        }
        val requested = entries.associateBy { it.stableId }
        val eligible = currentEntries.filter { entry ->
            requested[entry.stableId]?.newestId == entry.newestId &&
                entry.stableId !in concealment && concealment.values.none { ids -> ids.any(entry.sourceIds::contains) } &&
                entry.messages.none { pause?.blocks(it) == true }
        }
        val ids = eligible.mapTo(hashSetOf()) { it.newestId }
        val evidence = messageAnalysisAdvisories(ids, days, now, allowed, aggregateOnly = true,
            includeLegacy = false, projection = currentEntries to storedRows).orEmpty()
        val stored = storedRows.associateBy { it.getString("id") }
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        val choice = AssistantProviderSelection(context).choice()
        val scope = ledger.scope
        val output = buildMap {
            for (entry in eligible) {
                if (!allowed()) break
                val row = entry.messages.last()
                val record = stored[row.id] ?: continue
                if (record.optBoolean("deleted") || record.has("hold") || row.whatsUpHeld) continue
                val fallback = row.listPreviewFallback()
                if (fallback in setOf(WhatsUpPreviewState.PROTECTED, WhatsUpPreviewState.COOLING)) continue
                val result = evidence[row.id]?.concern()
                val neutral = result == ConversationEvidenceKind.NEUTRAL || result == ConversationEvidenceKind.EMPATHETIC
                val scoped = scope != null && scope.allows(choice, entry.stableId, now.wall) &&
                    archive.analysisGrantManualRevision() == manualRevision(choice) &&
                    incomingMessageWithinGrant(archive.analysisGrantWall(), row.arrivedAt, row.time)
                val hasSaved = record.has("messageAnalysisV1") || record.has("portableMessageAnalysisV1")
                val claimed = ledger.receipts.any { receipt -> row.id in receipt.sourceKeys ||
                    row.whatsUpRepost?.let(receipt.sourceKeys::contains) == true }
                val preview = when {
                    result == ConversationEvidenceKind.HARMFUL -> WhatsUpListPreview(WhatsUpPreviewState.HARMFUL)
                    result == ConversationEvidenceKind.CAUTION -> WhatsUpListPreview(WhatsUpPreviewState.CAUTION)
                    result == ConversationEvidenceKind.INCONCLUSIVE || result == ConversationEvidenceKind.UNASSESSED ->
                        WhatsUpListPreview(WhatsUpPreviewState.UNASSESSED)
                    neutral && row.mayShowVerifiedListPreview() -> WhatsUpListPreview(WhatsUpPreviewState.BODY,
                        record.getString("text").take(120).trimEnd(Char::isHighSurrogate), verifiedNeutral = true)
                    hasSaved || claimed -> WhatsUpListPreview(WhatsUpPreviewState.UNASSESSED)
                    scoped -> WhatsUpListPreview(if (GuardianMessageAnalysisScheduler.allowed(context) &&
                        GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice &&
                        eligibleAutomaticMessageSource(row, scope?.includeUnflaggedLowContext == true) &&
                        GuardianCapture.automaticReminderSourceAllowed(context, row, monitoredContacts()) &&
                        AutomaticMessageAnalysisPolicy.eligible(record.getString("text")) &&
                        record.optJSONObject("cloud")?.optString("state") !in setOf(
                            GuardianCloudState.QUEUED.name, GuardianCloudState.SENDING.name,
                            GuardianCloudState.COMPLETE.name, GuardianCloudState.UNKNOWN.name))
                        WhatsUpPreviewState.ANALYSING else WhatsUpPreviewState.UNASSESSED)
                    row.mayShowWhatsUpBody() -> WhatsUpListPreview(WhatsUpPreviewState.BODY,
                        record.getString("text").take(120).trimEnd(Char::isHighSurrogate))
                    else -> WhatsUpListPreview(fallback)
                }
                put(row.id, preview)
            }
        }
        output.takeIf { allowed() && whatsUpConcealedConversations() == concealment &&
            GuardianWhatsUpPause.current(context) == pause && GuardianCapture.retention(context) == days &&
            AssistantProviderSelection(context).choice() == choice &&
            (evidence.isEmpty() || GuardianMessageAnalysisScheduler.allowed(context) &&
                GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice) }.orEmpty()
    }

    /** Automatic display requires a current low-risk decision. Explicit review has its own flow. */
    fun whatsUpSafeBodies(ids: Set<String>, days: Int, now: GuardianInboxClock, maxLength: Int = 2048): Map<String, String> =
        whatsUpThreadBodies(ids, days, now, emptySet(), maxLength)

    fun whatsUpThreadBodies(
        ids: Set<String>, days: Int, now: GuardianInboxClock, opened: Set<String>, maxLength: Int = 2048,
        readSession: GuardianWhatsUpReadSession? = null, allowed: () -> Boolean = { true },
    ): Map<String, String> = synchronized(lock) {
            require(maxLength in 1..2048)
            if (ids.isEmpty() || !allowed()) return@synchronized emptyMap()
            val selected = whatsUpSessionSelection(readSession, ids, days, allowed)
            if (!allowed()) return@synchronized emptyMap()
            val records = selected?.rows ?: retainedRows(days, now.wall)
            buildMap {
                for (stored in records) {
                    if (!allowed()) break
                    val id = stored.getString("id")
                    if (id !in ids || stored.optBoolean("deleted") || stored.has("hold")) continue
                    val current = inboxRow(stored, now, days)
                    if (current.mayShowWhatsUpBody() || (id in opened && current.mayOpenInWhatsUpThread())) {
                        put(id, stored.getString("text").take(maxLength).trimEnd(Char::isHighSurrogate))
                    }
                }
            }.takeIf { allowed() }.orEmpty()
        }

    /** Read markers are private to What's Up and do not acknowledge Guardian or source notifications. */
    fun markWhatsUpRead(ids: Set<String>, days: Int, now: GuardianInboxClock): Boolean = synchronized(lock) {
        if (ids.isEmpty()) return@synchronized true
        val rows = retainedRows(days, now.wall)
        val unread = rows.filter { it.getString("id") in ids && !it.optBoolean("deleted") && !it.optBoolean("whatsUpRead") }
        if (unread.isNotEmpty()) {
            unread.forEach { it.put("whatsUpRead", true) }
            // The caller retains its in-session read state if this bounded archive is full.
            val prepared = prepareBounded(rows) ?: return@synchronized false
            try { writePreparedArchive(prepared) } finally { prepared.fill(0) }
            if (alias == KEY_ALIAS) archiveRevision.value += 1
        }
        true
    }

    /** Local owner feedback is not a Guardian label, cloud assessment, or permission change. */
    fun saveInsightFeedback(conversationId: String, id: String, feedback: NovaInsightFeedback,
        days: Int, stillAuthorized: () -> Boolean): Boolean = synchronized(lock) {
        val now = guardianInboxClock(context)
        val rows = retainedRows(days, now.wall)
        val stored = rows.singleOrNull { it.optString("id") == id && !it.optBoolean("deleted") && !it.has("hold") }
            ?: return@synchronized false
        val entry = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
            .singleOrNull { it.stableId == conversationId } ?: return@synchronized false
        val source = entry.messages.singleOrNull { it.id == id } ?: return@synchronized false
        if (!eligibleMessageAdvisoryDisplay(source)) return@synchronized false
        fun current(): Boolean {
            val concealed = whatsUpConcealedConversations()
            val paused = GuardianWhatsUpPause.current(context)
            return stillAuthorized() && GuardianCapture.retention(context) == days &&
                GuardianNotificationListener.hasConnectedAccess(context) &&
                conversationId !in concealed && concealed.values.none { ids -> ids.any(entry.sourceIds::contains) } &&
                entry.messages.none { paused?.blocks(it) == true } &&
                GuardianCapture.automaticReminderSourceAllowed(context, source, monitoredContacts())
        }
        if (!current()) return@synchronized false
        stored.put("novaInsightFeedbackV1", feedback.name)
        fits(rows) && writeAdaptiveGuarded(rows, ::current)
    }

    /** The decision and preview body must come from the same current archive read. */
    fun automaticAlertPreview(
        selected: GuardianInboxRow, days: Int, now: GuardianInboxClock, mode: GuardianPresentationMode,
        trustedRoutine: Boolean = false,
    ): String? = synchronized(lock) {
        val conversation = selected.conversation?.takeIf { it.app == GUARDIAN_WHATSAPP } ?: return@synchronized null
        val rows = retainedRows(days, now.wall)
        val stored = rows.firstOrNull { it.getString("id") == selected.id && !it.optBoolean("deleted") }
            ?: return@synchronized null
        val current = inboxRow(stored, now, days)
        if (current.conversation != conversation || current.captureAccount != selected.captureAccount) return@synchronized null
        val eligible = current.section == GuardianInboxSection.READY && current.mayShowWhatsUpBody() && !stored.has("hold")
        val kind = current.noticeKind()
        if (!eligible || kind != GuardianNoticeKind.LOW) return@synchronized null
        val routine = (mode == GuardianPresentationMode.GUARDIAN || trustedRoutine) &&
            current.assessmentReason == GuardianAssessmentReason.ROUTINE
        if (!routine) {
            val validation = readKnowledgeValidation(NovaBrainValidationScope.CONVERSATION, rows)
            if (!guardianAlertMayPreview(optedIn = true, eligible = eligible, kind = kind, validation = validation)) {
                return@synchronized null
            }
        }
        stored.getString("text")
    }

    fun revealInboxMessage(id: String, days: Int, now: GuardianInboxClock): String? = synchronized(lock) {
        val row = retainedRows(days, now.wall).firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized null
        if (inboxRow(row, now).section == GuardianInboxSection.COOLING) null else row.getString("text")
    }

    fun prepareInboxReview(id: String, days: Int, now: GuardianInboxClock): Pair<GuardianInboxRow, String>? = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        val stored = rows.firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized null
        val initial = inboxRow(stored, now)
        if (initial.section == GuardianInboxSection.COOLING) return@synchronized null
        if (initial.assessment == null) {
            val decision = guardianContentDecision(stored.getString("text"), examples(rows), contextFor(stored, rows), rowSensitivity(stored))
            applyAssessment(stored, decision, now)
            write(rows)
        }
        val revised = inboxRow(stored, now)
        if (revised.section == GuardianInboxSection.COOLING) return@synchronized null
        if (!stored.optBoolean("explicitlyReviewed")) {
            stored.put("explicitlyReviewed", true)
            write(rows)
        }
        revised.copy(reviewed = true) to stored.getString("text")
    }

    fun eligibleEvidenceMessage(id: String, days: Int, now: GuardianInboxClock): String? = synchronized(lock) {
        val row = retainedRows(days, now.wall).firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") }
            ?: return@synchronized null
        val metadata = inboxRow(row, now)
        if (metadata.section == GuardianInboxSection.COOLING || metadata.assessment == null) null else row.getString("text")
    }

    /** Metadata-only shortlist for a separately authenticated owner-selected notification review.
     * Reconstruct the exact current conversation grouping before testing concealment; do not
     * admit a newly arrived row merely because its ID was not in a previous concealed set. */
    private fun companionNotificationCandidates(
        days: Int, now: GuardianInboxClock, allowed: () -> Boolean,
        projection: Pair<List<WhatsUpConversationEntry>, List<JSONObject>>? = null,
        target: CompanionMessageTarget? = null,
        exactReceipt: String? = null,
    ): List<Pair<GuardianInboxRow, JSONObject>> {
        if (!allowed()) return emptyList()
        val rows = projection?.second ?: retainedRows(days, now.wall).filterNot { it.optBoolean("deleted") }
        // Reuse the same tombstone-aware capture read for metadata and raw
        // candidate validation, rather than decrypting the archive twice.
        val storedById = rows.associateBy { it.getString("id") }
        val concealed = whatsUpConcealedConversations()
        val threads = projection?.first ?: uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
            projectWhatsUpRows(rows, days, now), false)
        val pause = GuardianWhatsUpPause.current(context)
        // A named lookup must identify exactly one retained grouping, including
        // blocked/concealed groups when resolving ambiguity. No count or name leaves the store.
        val selectedThreads = companionContextTargetThreads(threads, target)
        // Resolve ambiguity on the entire original selector first, then narrow
        // an explicit continuation to its exact receipt before the recency cap.
        // Duplicate receipt identities fail closed across the complete retained grouping.
        if (exactReceipt != null && (rows.count { it.optString("id") == exactReceipt } != 1 ||
            selectedThreads.sumOf { entry -> entry.messages.count { it.id == exactReceipt } } != 1)) return emptyList()
        val eligibleRows = selectedThreads.filterNot { entry ->
            entry.stableId in concealed || concealed.values.any { ids -> ids.any(entry.sourceIds::contains) } ||
                entry.messages.any { pause?.blocks(it) == true }
        }.flatMap { it.messages }.filter { exactReceipt == null || it.id == exactReceipt }
        val monitored = monitoredContacts()
        return eligibleRows.mapNotNull { row ->
            val stored = storedById[row.id] ?: return@mapNotNull null
            if (allowed() && !stored.has("hold") &&
                (target?.unreadOnly() != true || (!row.reviewed && !row.whatsUpRead)) &&
                (row.companionReminderEligible() || eligibleMessageAdvisoryDisplay(row)) &&
                GuardianCapture.automaticReminderSourceAllowed(context, row, monitored)) row to stored else null
        }.sortedWith { left, right -> guardianCompanionRecencyOrder.compare(left.first, right.first) }
            .take(30).takeIf { allowed() &&
            GuardianWhatsUpPause.current(context) == pause && whatsUpConcealedConversations() == concealed }.orEmpty()
    }

    /** No protected or unverified capture text leaves the store. The caller supplies
     * its own live, independently granted visibility authority. */
    private fun companionPreviewBody(row: GuardianInboxRow, stored: JSONObject, days: Int,
        now: GuardianInboxClock, maxLength: Int, allowed: () -> Boolean): String? {
        if (!allowed() || !row.mayShowWhatsUpBody() || row.partialCapture != false ||
            companionIncomingAnalysis(row.id, days, now, allowed = allowed) != CompanionIncomingAnalysis.LOWER)
            return null
        if (!allowed()) return null
        return companionSanitizedBody(stored.getString("text").take(maxLength), allowed)
    }

    private fun companionSanitizedBody(text: String, allowed: () -> Boolean): String? =
        text.trimEnd(Char::isHighSurrogate)
            .filterNot { it.isISOControl() && it != '\n' || Character.getType(it) == Character.FORMAT.toInt() }
            .takeIf { it.isNotBlank() && allowed() }

    /** Explicit question: newest eligible captured message, not a replacement for a protected message. */
    fun companionLatestSafeMessage(days: Int, now: GuardianInboxClock, allowed: () -> Boolean): String? =
        synchronized(lock) {
            val (row, stored) = companionNotificationCandidates(days, now, allowed).firstOrNull()
                ?: return@synchronized null
            companionPreviewBody(row, stored, days, now, 512, allowed)?.let {
                "Latest eligible captured message (preview):\n$it"
            }
        }

    /** Newest unread eligible capture only; never substitute an already-read item or expose unverified text. */
    fun companionLatestSafeUnreadMessage(days: Int, now: GuardianInboxClock, allowed: () -> Boolean): String? =
        synchronized(lock) {
            val (row, stored) = companionNotificationCandidates(days, now, allowed,
                target = CompanionMessageTarget.latestUnread()).firstOrNull() ?: return@synchronized null
            companionPreviewBody(row, stored, days, now, 512, allowed)?.let {
                "Newest eligible unread captured message (preview):\n$it"
            }
        }

    /** Separate, bounded context candidate for a locally displayed, exact cloud review.
     * Calling this does not grant any provider or network authority. No sender or receipt ID is returned.
     * Do not silently substitute another message or truncate an oversized captured body. */
    internal fun companionLatestMessageContext(days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage? =
        companionLatestMessageContext(days, now, allowed, null)

    internal fun companionLatestMessageContext(days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean, exactReceipt: String?): uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage? = synchronized(lock) {
        val (row, stored) = companionNotificationCandidates(days, now, allowed, exactReceipt = exactReceipt).firstOrNull()
            ?: return@synchronized null
        val source = row.captureAccount ?: return@synchronized null
        if (stored.getString("text").length > 1024) return@synchronized null
        companionPreviewBody(row, stored, days, now, 1024, allowed)?.let { body ->
            uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage(row.id, source, body).takeIf { allowed() }
        }
    }

    /** Locally reviewed context for the same selected latest capture. This is not
     * permission for transport. No global history shortcut: each included body
     * must be an exact, currently permitted source with verified lower concern.
     * A missing, protected or over-budget message is never silently substituted
     * for the anchor. Completeness describes the current retained thread only. */
    internal fun companionLatestConversationContext(days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage? =
        companionLatestConversationContext(days, now, allowed, null, true)

    internal fun companionLatestConversationContext(days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean, selection: CompanionMessageTarget?,
        includeHistory: Boolean, exactReceipt: String? = null): uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage? = synchronized(lock) {
        if (!allowed() || GuardianCapture.retention(context) != days) return@synchronized null
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        val contacts = monitoredContacts()
        val generation = GuardianCapture.messageAnalysisCaptureGeneration()
        val visibility = companionVisibilityChanges.value
        val connection = GuardianMessageAnalysisScheduler.currentConnection(context)?.second ?: return@synchronized null
        fun current() = allowed() && GuardianCapture.retention(context) == days &&
            GuardianCapture.messageAnalysisCaptureGeneration() == generation &&
            companionVisibilityChanges.value == visibility && GuardianWhatsUpPause.current(context) == pause &&
            GuardianMessageAnalysisScheduler.allowed(context) && AssistantProviderSelection(context).choice() == connection

        val rows = retainedRows(days, now.wall).filterNot { it.optBoolean("deleted") }
        val entries = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
            projectWhatsUpRows(rows, days, now), false)
        val projection = entries to rows
        val (target, _) = companionNotificationCandidates(days, now, ::current, projection, selection, exactReceipt).firstOrNull()
            ?: return@synchronized null
        val source = target.captureAccount ?: return@synchronized null
        val key = target.conversation ?: return@synchronized null
        val entry = entries.singleOrNull { it.messages.any { row -> row.id == target.id } }
            ?.takeIf { it.captureAccount == source && !it.isConcealed(concealed) &&
                it.messages.none { row -> pause?.blocks(row) == true } } ?: return@synchronized null
        // Targeted queries cannot use isolated/grouped aliases or a thread that mixes
        // account/identity keys. Fail closed rather than choosing a different title or source.
        if (selection != null && (entry.key.isolatedId != null ||
                !selection.matchesSource(source) || companionContextTargetThreads(listOf(entry), selection).isEmpty() ||
                entry.messages.any { it.captureAccount != source || it.conversation != key }))
            return@synchronized null
        val anchorIndex = entry.messages.indexOfFirst { it.id == target.id }
        if (anchorIndex < 0 || !current()) return@synchronized null
        // Only earlier captures in this exact conversation/account. Ambiguous or
        // accountless aliases cannot add history merely by being grouped in the UI.
        val window = entry.messages.take(anchorIndex + 1).takeLast(
            if (includeHistory) CompanionMessageContextPayload.MAX_CONVERSATION_MESSAGES else 1)
        val storedById = rows.associateBy { it.getString("id") }
        val eligible = window.filter { row ->
            val stored = storedById[row.id]
            row.captureAccount == source && row.conversation == key && row.mayShowWhatsUpBody() &&
                row.partialCapture == false && stored != null && !stored.has("hold") &&
                GuardianCapture.automaticReminderSourceAllowed(context, row, contacts)
        }
        val ids = eligible.mapTo(hashSetOf()) { it.id }
        if (target.id !in ids || !current()) return@synchronized null
        val verified = messageAnalysisAdvisories(ids, days, now, ::current, aggregateOnly = false,
            projection = projection) ?: return@synchronized null
        val receipts = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        for (row in window.asReversed()) {
            if (!current()) return@synchronized null
            val concern = verified[row.id]?.concern()
            val raw = storedById[row.id]?.getString("text")
            val body = if (row.id in ids && concern in setOf(ConversationEvidenceKind.NEUTRAL, ConversationEvidenceKind.EMPATHETIC) &&
                raw != null && raw.length <= 1024) companionSanitizedBody(raw, ::current) else null
            if (body == null || !CompanionMessageContextPayload.fitsConversation(listOf(body))) {
                if (row.id == target.id) return@synchronized null
                continue
            }
            if (!CompanionMessageContextPayload.fitsConversation(bodies + body)) break
            receipts.add(row.id)
            bodies.add(body)
        }
        if (receipts.firstOrNull() != target.id || bodies.isEmpty() || !current() ||
            monitoredContacts() != contacts) return@synchronized null
        val complete = entry.key.isolatedId == null && bodies.size == entry.messages.size
        uk.co.traynor.privategallery.core.companion.CompanionCapturedMessage(
            target.id, source, bodies.first(), contextReceipts = receipts.asReversed().toList(),
            conversationId = entry.stableId, contextComplete = complete, contextBodies = bodies.asReversed().toList())
            .takeIf { current() && whatsUpConcealedConversations() == concealed &&
                GuardianMessageAnalysisScheduler.currentConnection(context)?.second == connection }
    }

    /** Popup: exact current unread receipt only; never substitute a newer or older message. */
    fun companionIncomingSafePreview(id: String, days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): String? = synchronized(lock) {
        val (row, stored) = companionNotificationCandidates(days, now, allowed)
            .singleOrNull { it.first.id == id && !it.first.reviewed && !it.first.whatsUpRead }
            ?: return@synchronized null
        companionPreviewBody(row, stored, days, now, 180, allowed)
    }

    /** Exact, unread, owner-authorized volatile popup details only. Raw warning text
     * and arbitrary model summaries never leave this store for a floating card. */
    fun companionIncomingPopupDetails(id: String, expected: CompanionIncomingAnalysis, days: Int,
        now: GuardianInboxClock, normalPreviewAllowed: () -> Boolean, allowed: () -> Boolean
    ): uk.co.traynor.privategallery.core.companion.CompanionPopupDetails? = synchronized(lock) {
        val (row, stored) = companionNotificationCandidates(days, now, allowed)
            .singleOrNull { it.first.id == id && !it.first.reviewed && !it.first.whatsUpRead }
            ?: return@synchronized null
        if (expected == CompanionIncomingAnalysis.EXCLUDED && normalPreviewAllowed()) {
            // Links are excluded from paid message analysis. Expose only a local
            // intent hint; no URL or unverified message body leaves the store.
            if (!allowed() || !row.mayShowWhatsUpBody() || row.partialCapture != false ||
                uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicy.visibleLinks(stored.getString("text")).isEmpty() ||
                companionIncomingProactiveAnalysis(id, days, now) { allowed() && normalPreviewAllowed() } != expected)
                return@synchronized null
            return@synchronized uk.co.traynor.privategallery.core.companion.CompanionPopupDetails.excludedLocalLink()
                .takeIf { allowed() && normalPreviewAllowed() }
        }
        val choice = GuardianMessageAnalysisScheduler.currentConnection(context)?.second
            ?: return@synchronized null
        fun current() = allowed() && GuardianMessageAnalysisScheduler.allowed(context) &&
            GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice
        val advisory = messageAnalysisAdvisories(setOf(id), days, now, ::current)[id]
            ?: return@synchronized null
        val status = when (advisory.concern()) {
            ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL -> CompanionIncomingAnalysis.LOWER
            ConversationEvidenceKind.INCONCLUSIVE, ConversationEvidenceKind.UNASSESSED -> CompanionIncomingAnalysis.INSUFFICIENT
            ConversationEvidenceKind.HARMFUL -> CompanionIncomingAnalysis.HARMFUL
            ConversationEvidenceKind.CAUTION -> CompanionIncomingAnalysis.CAUTION
        }
        if (uk.co.traynor.privategallery.core.companion.CompanionWarningReviewPolicy.attention(status, row.insightFeedback) != expected)
            return@synchronized null
        val details = if (expected == CompanionIncomingAnalysis.LOWER && normalPreviewAllowed()) {
            if (!allowed() || !row.mayShowWhatsUpBody() || row.partialCapture != false)
                return@synchronized null
            val body = companionSanitizedBody(stored.getString("text").take(180)) { allowed() && normalPreviewAllowed() }
                ?: return@synchronized null
            // Never recognize a truncated URL as an actionable link.
            val exactLink = stored.getString("text").length <= 180 &&
                uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicy.visibleLinks(body).isNotEmpty()
            uk.co.traynor.privategallery.core.companion.CompanionPopupDetails.preview(row.senderName, body, exactLink)
        } else if (expected.warning) {
            val severity = AdaptiveSanctuaryEvidence112.severity(advisory.lesson.assessment,
                advisory.lesson.uncertainty, advisory.lesson.patterns, advisory.conversationEvidence().points)
            uk.co.traynor.privategallery.core.companion.CompanionPopupDetails.warning(expected, advisory.lesson.patterns.toSet(),
                severity == AdaptiveSanctuaryDecision112.Severity.HIGH ||
                    severity == AdaptiveSanctuaryDecision112.Severity.THREAT_LIKE)
        } else return@synchronized null
        details.takeIf { current() && GuardianCapture.retention(context) == days &&
            (expected != CompanionIncomingAnalysis.LOWER || normalPreviewAllowed()) &&
            companionNotificationCandidates(days, now, ::current).any {
                it.first.id == id && !it.first.reviewed && !it.first.whatsUpRead &&
                    it.first.insightFeedback == row.insightFeedback
            }
        }
    }


    // Separate AES-GCM/noBackupFilesDir archive. Never stores text, sender,
    // analysis, action tokens or outgoing payload. No portable export.
    private fun companionReceiptArchive() = GuardianCaptureStore(context, training = false, companionReceipts = true)
    private fun receiptIds(rows: List<JSONObject>): List<String> = rows.drop(1).map { it.getString("id") }
    private fun receiptRows(epoch: String, ids: Collection<String>): List<JSONObject> =
        listOf(JSONObject().put("epoch", epoch)) + ids.map { JSONObject().put("id", it) }

    fun retainCompanionReceipts(epoch: String, newIds: Set<String>, days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): Boolean = synchronized(lock) {
        if (!allowed() || newIds.isEmpty()) return@synchronized false
        val ids = companionNotificationCandidates(days, now, allowed).map { it.first }
            .filter { it.id in newIds && !it.reviewed && !it.whatsUpRead }.map { it.id }.toSet()
        if (!allowed() || ids.isEmpty()) return@synchronized false
        val archive = companionReceiptArchive()
        val rows = archive.read()
        val prior = rows.firstOrNull()?.optString("epoch")
        val next = uk.co.traynor.privategallery.core.companion.CompanionPendingReceiptPolicy.add(
            epoch, prior, receiptIds(rows), ids)
        if (prior == epoch && next == receiptIds(rows)) return@synchronized true
        archive.writeAdaptiveGuarded(receiptRows(epoch, next), allowed)
    }

    fun projectCompanionReceipts(epoch: String, days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): List<String> = synchronized(lock) {
        if (!allowed()) return@synchronized emptyList()
        val archive = companionReceiptArchive()
        val rows = archive.read()
        if (rows.firstOrNull()?.optString("epoch") != epoch || rows.size <= 1) return@synchronized emptyList()
        val prior = receiptIds(rows)
        val eligible = companionNotificationCandidates(days, now, allowed).map { it.first }
            .filter { !it.reviewed && !it.whatsUpRead }.map { it.id }.toSet()
        if (!allowed()) return@synchronized emptyList()
        val next = uk.co.traynor.privategallery.core.companion.CompanionPendingReceiptPolicy.project(epoch,epoch,prior,eligible)
        if (next != prior && !archive.writeAdaptiveGuarded(receiptRows(epoch,next),allowed)) return@synchronized emptyList()
        next.takeIf { allowed() } ?: emptyList()
    }

    fun acknowledgeCompanionReceipt(epoch: String, exactId: String, allowed: () -> Boolean): Boolean = synchronized(lock) {
        if (!allowed()) return@synchronized false
        val archive = companionReceiptArchive()
        val rows = archive.read()
        if (rows.firstOrNull()?.optString("epoch") != epoch) return@synchronized allowed()
        val prior = receiptIds(rows)
        val next = uk.co.traynor.privategallery.core.companion.CompanionPendingReceiptPolicy.acknowledge(prior,exactId)
        if (prior == next) return@synchronized allowed()
        archive.writeAdaptiveGuarded(receiptRows(epoch,next), allowed)
    }

    fun companionNotificationReviewRows(days: Int, now: GuardianInboxClock, allowed: () -> Boolean): List<GuardianInboxRow> =
        synchronized(lock) { companionNotificationCandidates(days, now, allowed).map { it.first } }

    /** Read-only, exact selected-source projection. No capture text, sender, receipt ID,
     * scope ID or provider credential leaves this store; the floating UI never invents
     * a concern from a missing or not-yet-verified result. */
    fun companionIncomingAnalysis(
        id: String, days: Int, now: GuardianInboxClock, incomingUnreadOnly: Boolean = false,
        allowed: () -> Boolean,
    ): CompanionIncomingAnalysis? =
        companionIncomingAnalysis(id, days, now, incomingUnreadOnly, false, allowed)

    /** Feedback changes only the exact proactive attention projection. Raw advisory
     * summaries read through companionIncomingAnalysis remain unchanged. */
    fun companionIncomingProactiveAnalysis(id: String, days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean): CompanionIncomingAnalysis? =
        companionIncomingAnalysis(id, days, now, true, true, allowed)

    private fun companionIncomingAnalysis(
        id: String, days: Int, now: GuardianInboxClock, incomingUnreadOnly: Boolean,
        suppressDisputedAttention: Boolean, allowed: () -> Boolean,
    ): CompanionIncomingAnalysis? = synchronized(lock) {
        if (!allowed()) return@synchronized null
        fun matches(row: GuardianInboxRow) = row.id == id &&
            (!incomingUnreadOnly || (!row.reviewed && !row.whatsUpRead))
        val (row, stored) = companionNotificationCandidates(days, now, allowed)
            .singleOrNull { matches(it.first) } ?: return@synchronized null
        val result = runCatching {
            val advisory = messageAnalysisAdvisories(setOf(id), days, now, allowed)[id]
            if (advisory != null) {
                when (advisory.concern()) {
                    ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL -> CompanionIncomingAnalysis.LOWER
                    ConversationEvidenceKind.INCONCLUSIVE, ConversationEvidenceKind.UNASSESSED -> CompanionIncomingAnalysis.INSUFFICIENT
                    ConversationEvidenceKind.HARMFUL -> CompanionIncomingAnalysis.HARMFUL
                    ConversationEvidenceKind.CAUTION -> CompanionIncomingAnalysis.CAUTION
                }.let { status ->
                    if (suppressDisputedAttention)
                        uk.co.traynor.privategallery.core.companion.CompanionWarningReviewPolicy.attention(status, row.insightFeedback)
                    else status
                }
            } else {
                val archive = messageAnalysisArchive()
                val ledger = archive.decodeAnalysisLedger()
                val choice = AssistantProviderSelection(context).choice()
                val keys = setOf(row.id) + listOfNotNull(row.whatsUpRepost)
                val claimed = ledger.receipts.any { receipt -> receipt.sourceKeys.any(keys::contains) }
                val savedButUnverified = stored.has("messageAnalysisV1") || stored.has("portableMessageAnalysisV1")
                val entry = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
                    .singleOrNull { thread -> thread.messages.any { it.id == id } }
                val grant = ledger.scope
                val scopeIncludesSource = entry != null && grant != null &&
                    grant.allows(choice, entry.stableId, now.wall) &&
                    archive.analysisGrantManualRevision() == manualRevision(choice) &&
                    incomingMessageWithinGrant(archive.analysisGrantWall(), row.arrivedAt, row.time)
                val schedulerAllowed = GuardianMessageAnalysisScheduler.allowed(context)
                val eligible = scopeIncludesSource && entry != null &&
                    (!schedulerAllowed || messageAnalysisSource(entry.stableId, id, days, now,
                        includeUnflaggedLowContext = grant?.includeUnflaggedLowContext == true) != null)
                CompanionIncomingAnalysis.unsaved(
                    eligible,
                    eligible && schedulerAllowed && GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice,
                    entry != null && archive.deferredIncomingMessages().any {
                        it.captureId == id && it.conversationId == entry.stableId && it.retentionDays == days
                    },
                    claimed,
                    savedButUnverified,
                )
            }
        }.getOrDefault(CompanionIncomingAnalysis.UNAVAILABLE)
        result.takeIf {
            allowed() && GuardianCapture.retention(context) == days &&
                companionNotificationCandidates(days, now, allowed).any { matches(it.first) }
        }
    }

    /** Exact warning admission for a manually confirmed short launcher-only cooldown.
     * The source is rechecked under the same capture lock as analysis/feedback. No body,
     * cloud request, hold, DND, pinning or background Guardian state is changed. */
    internal fun startCompanionReviewedCooldown(id: String, days: Int,
        expected: uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview,
        minutes: Int, mayCommit: () -> Boolean): Boolean = synchronized(lock) {
        if (minutes != 5 && minutes != 15) return@synchronized false
        fun authorized() = runCatching {
            mayCommit() && GuardianCapture.retention(context) == days &&
                uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.allowed(context)
        }.getOrDefault(false)
        fun exactWarning(): Boolean = authorized() && companionIncomingProactiveAnalysis(id, days,
            guardianInboxClock(context), allowed = ::authorized)?.warning == true
        if (!exactWarning()) return@synchronized false
        uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
            .startCompanionCooldownReviewed(expected, minutes, ::exactWarning)
    }

    /** Owner-confirmed protection is independent of cloud analysis consent. Bind to the
     * exact current automatic analysis scope; arming neither adds sources nor calls AI. */
    internal fun armAiVerifiedSanctuary(settings: GuardianAdaptiveSettings,
        review: uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview,
        mayReview: () -> Boolean): Boolean = synchronized(lock) {
        if (!mayReview() || !GuardianMessageAnalysisScheduler.allowed(context)) return@synchronized false
        val choice = GuardianMessageAnalysisScheduler.currentConnection(context)?.second ?: return@synchronized false
        val scope = readMessageAnalysisScope() ?: return@synchronized false
        fun authorized() = mayReview() && GuardianMessageAnalysisScheduler.allowed(context) &&
            GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice &&
            isMessageAnalysisScopeCurrent(scope, choice, System.currentTimeMillis())
        authorized() && GuardianWhatsUpPause.armAiReviewed(context, settings, review, scope, choice, ::authorized)
    }

    /** Invoked only by the existing automatic worker after its exact durable saved result
     * and deferred-work retirement. No history scan triggers a session, no request is sent.
     * A prior eligible result must be in the same exact conversation and already saved by
     * this new automatic lane after both owner approvals; restored/manual results never count. */
    internal fun considerAiVerifiedSanctuary(scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        candidate: ScopedMessageCandidate, days: Int, stillAuthorized: () -> Boolean) = synchronized(lock) {
        val approved = GuardianWhatsUpPause.aiSnapshot(context, scope, choice) ?: return@synchronized
        val now = guardianInboxClock(context)
        fun authorized() = stillAuthorized() && GuardianWhatsUpPause.aiSnapshot(context, scope, choice) == approved &&
            scope.allows(choice, candidate.conversationId, System.currentTimeMillis()) &&
            GuardianCapture.retention(context) == days &&
            GuardianMessageAnalysisScheduler.currentConnection(context)?.second == choice &&
            readMessageAnalysisScope() == scope
        if (!authorized()) return@synchronized
        val candidates = companionNotificationCandidates(days, now, ::authorized)
        val target = candidates.singleOrNull { it.first.id == candidate.captureId }?.first ?: return@synchronized
        val entry = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(whatsUpRows(days, now), false)
            .singleOrNull { it.stableId == candidate.conversationId && it.messages.any { row -> row.id == target.id } }
            ?: return@synchronized
        val entryIds = entry.messages.mapTo(hashSetOf()) { it.id }
        val archive = messageAnalysisArchive()
        val ledger = archive.decodeAnalysisLedger()
        if (ledger.scope != scope || archive.analysisGrantManualRevision() != manualRevision(choice)) return@synchronized
        val receipts = ledger.receipts.associateBy { it.requestId }
        fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val conversationDigest = digest(candidate.conversationId)
        val evidenceById = linkedMapOf<String, AdaptiveSanctuaryDecision112.Evidence>()
        for ((row, stored) in candidates) {
            if (row.id !in entryIds || row.conversation != target.conversation || row.reviewed || row.whatsUpRead ||
                row.ownerLabel != null || row.insightFeedback == NovaInsightFeedback.FRIENDLY_BANTER ||
                row.insightFeedback == NovaInsightFeedback.INCORRECT || row.whatsUpHeld ||
                !AdaptiveGuardianAutomationConsent.isVerifiedMainRow(approved.profile, row.conversation?.app,
                    row.captureAccount, row.conversation?.profile ?: -1L) ||
                !eligibleAutomaticMessageSource(row, scope.includeUnflaggedLowContext) ||
                row.time < maxOf(approved.armedWall, archive.analysisGrantWall()) || row.arrivedAt < row.time ||
                row.arrivedAt > now.wall || now.wall - row.time > AdaptiveSanctuaryDecision112.FRESHNESS)
                continue
            val saved = stored.optJSONObject("messageAnalysisV1") ?: continue
            if (!saved.optBoolean("automaticFutureV112") || saved.optBoolean("ownerHistoryProtected") ||
                saved.optLong("at", -1L) !in row.arrivedAt..now.wall) continue
            val receipt = receipts[saved.optString("requestId")]?.takeIf { it.completed && it.scopeId == scope.id }
                ?: continue
            val advisory = verifiedMessageAdvisory(row, stored, receipt, choice) ?: continue
            if (advisory.restored || !AutomaticMessageAnalysisPolicy.eligible(stored.getString("text"))) continue
            val severity = AdaptiveSanctuaryEvidence112.severity(advisory.lesson.assessment,
                advisory.lesson.uncertainty, advisory.lesson.patterns, advisory.conversationEvidence().points)
            if (severity == AdaptiveSanctuaryDecision112.Severity.LOWER ||
                severity == AdaptiveSanctuaryDecision112.Severity.UNCERTAIN) continue
            val age = now.wall - row.arrivedAt
            val elapsed = SystemClock.elapsedRealtime()
            if (age > elapsed || elapsed - age < approved.armedElapsed()) continue
            evidenceById[row.id] = AdaptiveSanctuaryDecision112.Evidence(digest(receipt.requestId),
                conversationDigest, severity, elapsed - age, true, true, false)
        }
        val event = evidenceById[target.id] ?: return@synchronized
        if (!authorized()) return@synchronized
        GuardianWhatsUpPause.activateAiReviewed(context, approved, scope, choice, event,
            evidenceById.values.toList(), ::authorized)
    }

    /** A source-free, non-attention reminder hint. A verified low-concern AI intent
     * and current preview/reminder eligibility are both required. No private text
     * or identifier is returned to the floating surface. Review and save still
     * require their independent authenticated action checks. */
    fun companionIncomingReminderAvailable(
        id: String, days: Int, now: GuardianInboxClock, allowed: () -> Boolean,
    ): Boolean = synchronized(lock) {
        if (!allowed()) return@synchronized false
        fun eligible(row: GuardianInboxRow) = row.id == id && !row.reviewed && !row.whatsUpRead &&
            row.companionReminderEligible()
        val (row, _) = companionNotificationCandidates(days, now, allowed)
            .singleOrNull { eligible(it.first) } ?: return@synchronized false
        val advisory = messageAnalysisAdvisories(setOf(id), days, now, allowed)[id]
            ?: return@synchronized false
        val assessment = when (advisory.concern()) {
            ConversationEvidenceKind.EMPATHETIC, ConversationEvidenceKind.NEUTRAL -> CompanionIncomingAnalysis.LOWER
            ConversationEvidenceKind.INCONCLUSIVE, ConversationEvidenceKind.UNASSESSED -> CompanionIncomingAnalysis.INSUFFICIENT
            ConversationEvidenceKind.HARMFUL -> CompanionIncomingAnalysis.HARMFUL
            ConversationEvidenceKind.CAUTION -> CompanionIncomingAnalysis.CAUTION
        }
        CompanionPracticalOfferPolicy.canOffer(assessment, eligible(row), advisory.intents) &&
            allowed() && GuardianCapture.retention(context) == days &&
            companionNotificationCandidates(days, now, allowed).any { eligible(it.first) }
    }

    fun companionNotificationReviewSuggestion(
        id: String, days: Int, now: GuardianInboxClock, allowed: () -> Boolean,
    ): CompanionMessageReminderPolicy.Suggestion? = synchronized(lock) {
        val (row, stored) = companionNotificationCandidates(days, now, allowed).singleOrNull { it.first.id == id }
            ?: return@synchronized null
        if (!allowed() || !row.companionReminderEligible()) return@synchronized null
        CompanionMessageReminderPolicy.suggestSelectedNotification(true, true, true, true, false) {
            if (allowed()) stored.getString("text") else null
        }.orElse(null)?.takeIf { allowed() }
    }

    /** Resolve exact provenance from a single current retained projection. Merged read
     * badges never substitute for the capture's own persisted read marker. */
    private fun companionReminderSource(
        id: String, threadStableId: String?, days: Int, now: GuardianInboxClock,
        allowed: () -> Boolean,
    ): Pair<GuardianInboxRow, JSONObject>? {
        if (!allowed()) return null
        val rows = retainedRows(days, now.wall)
        val stored = rows.singleOrNull { it.optString("id") == id && !it.optBoolean("deleted") }
            ?: return null
        val projected = projectWhatsUpRows(rows, days, now)
        val row = projected.singleOrNull { it.id == id } ?: return null
        if (stored.has("hold") || !row.companionReminderEligible()) return null
        val threads = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(projected, false)
        val thread = threads.singleOrNull { id in it.sourceIds } ?: return null
        if (threadStableId != null && (thread.stableId != threadStableId ||
            threads.count { it.stableId == threadStableId } != 1 ||
            thread.messages.count { it.id == id } != 1)) return null
        val concealed = whatsUpConcealedConversations()
        val pause = GuardianWhatsUpPause.current(context)
        if (thread.isConcealed(concealed) ||
            thread.messages.any { pause?.blocks(it) == true }) return null
        return (row to stored).takeIf { allowed() &&
            whatsUpConcealedConversations() == concealed && GuardianWhatsUpPause.current(context) == pause }
    }

    /** Read-only current per-source eligibility for an already displayed automatic offer.
     * No new message body is returned or analysed, and no capture or state mutation is performed. */
    fun automaticCompanionReminderSourceCurrent(
        id: String, threadStableId: String, days: Int, now: GuardianInboxClock, allowed: () -> Boolean,
    ): Boolean = synchronized(lock) {
        val (row, _) = companionReminderSource(id, threadStableId, days, now, allowed)
            ?: return@synchronized false
        row.whatsUpRead && allowed() &&
            GuardianCapture.automaticReminderSourceAllowed(context, row, monitoredContacts()) && allowed()
    }

    /** Fresh metadata and exact owner-visible body must agree in a single archive read.
     * Never reclassifies, reveals, writes, or forwards a message for the companion. */
    fun companionReminderSuggestion(
        id: String, visibleBody: String, threadStableId: String?, days: Int, now: GuardianInboxClock,
        automatic: Boolean = false, allowed: () -> Boolean,
    ): CompanionMessageReminderPolicy.Suggestion? = synchronized(lock) {
        if (!allowed() || visibleBody.isBlank() || visibleBody.length > 220 || (automatic && threadStableId == null))
            return@synchronized null
        val (row, stored) = companionReminderSource(id, threadStableId, days, now, allowed)
            ?: return@synchronized null
        if (automatic && (!row.whatsUpRead || !GuardianCapture.automaticReminderSourceAllowed(context, row, monitoredContacts())))
            return@synchronized null
        if (!allowed()) return@synchronized null
        val review = CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
        val suggestion = CompanionMessageReminderPolicy.suggest(review) {
            if (allowed()) stored.getString("text").takeIf { it == visibleBody } else null
        }.orElse(null)
        suggestion.takeIf { allowed() && (!automatic || GuardianCapture.automaticReminderSourceAllowed(context, row, monitoredContacts())) }
    }

    fun reviewInboxMessage(id: String, action: GuardianInboxAction, days: Int, now: GuardianInboxClock): Boolean =
        synchronized(lock) {
            val rows = retainedRows(days, now.wall)
            val row = rows.firstOrNull { it.getString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized false
            if (inboxRow(row, now).section == GuardianInboxSection.COOLING) return@synchronized false
            when (action) {
                GuardianInboxAction.READY -> row.remove("hold").also { row.put("review", "ready").put("holdReviewed", true) }
                GuardianInboxAction.HOLD -> startHold(row, now)
                GuardianInboxAction.RESTORE -> {
                    if (inboxRow(row, now, days).section != GuardianInboxSection.HISTORY) return@synchronized false
                    row.put("review", "restored").put("holdReviewed", true).remove("hold")
                }
                GuardianInboxAction.ARCHIVE -> row.remove("hold").also { row.put("review", "archived").put("holdReviewed", true) }
                GuardianInboxAction.DELETE -> {
                    // Deleting an Inbox copy must never delete independently saved training evidence.
                    if (savedForTraining(row)) row.put("review", "archived") else tombstone(row)
                }
            }
            if (action == GuardianInboxAction.DELETE && row.optBoolean("deleted")) {
                GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc")).delete()
                recordDeletions(listOf(row))
            }
            write(rows)
            if (action == GuardianInboxAction.DELETE && row.optBoolean("deleted")) {
                scrubRecovery(setOf(id))
                readImpact(impactArchive(), now.wall)
            }
            true
        }

    /** Save only a per-message presentation choice. No raw text, teaching, hold or automation
     * preference is changed. Re-check the exact recommendation and active owner at commit. */
    fun setAdaptiveSuggestionDismissed(
        expected: AdaptiveGuardianPolicy.Recommendation, dismissed: Boolean, days: Int,
        mayCommit: () -> Boolean,
    ): Boolean = synchronized(lock) {
        val key = AdaptiveGuardianActionPolicy.presentationKey(expected) ?: return@synchronized false
        val rows = retainedRows(days, guardianInboxClock(context).wall)
        val stored = rows.firstOrNull { it.optString("id") == expected.source().messageId() &&
            !it.optBoolean("deleted") } ?: return@synchronized false
        val settings = GuardianAdaptiveSettings.read(context)
        val profile = adaptiveGuardianMainProfile(context)
        fun guard(): Boolean = runCatching {
            val now = guardianInboxClock(context)
            val live = inboxRow(stored, now, days).adaptiveRecommendation(settings, true, profile, now.wall)
            AdaptiveGuardianActionPolicy.presentationFeedbackAllowed(expected, live,
                mayCommit() && GuardianCapture.isEnabled(context) && GuardianCapture.includesMain(context) &&
                    uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context) ==
                        uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL &&
                    GuardianNotificationListener.hasConnectedAccess(context) &&
                    GuardianAdaptiveSettings.read(context) == settings && adaptiveGuardianMainProfile(context) == profile)
        }.getOrDefault(false)
        if (!guard()) return@synchronized false
        val old = stored.opt("adaptiveDismissed") as? String
        if (dismissed) {
            if (old == key) return@synchronized guard()
            stored.put("adaptiveDismissed", key)
        } else {
            // A stale restore cannot erase a dismissal of a different recommendation.
            if (old != key) return@synchronized false
            stored.remove("adaptiveDismissed")
        }
        fits(rows) && writeAdaptiveGuarded(rows, ::guard)
    }

    /** Apply a fresh, exact one-shot approval under the same lock as the encrypted archive.
     * Broader recommendations may return the authenticated controls handoff or, only after
     * distinct owner approval, pause exact verified Main display rows without changing any hold. */
    internal fun dispatchAdaptiveAction(
        permit: AdaptiveGuardianActionPolicy.Permit,
        action: AdaptiveGuardianActionPolicy.Action,
        days: Int,
        mayCommit: () -> Boolean,
    ): GuardianAdaptiveActionResult = synchronized(lock) {
        try {
            val rows = retainedRows(days, guardianInboxClock(context).wall)
            val stored = rows.firstOrNull { it.getString("id") == permit.source().messageId() && !it.optBoolean("deleted") }
            val now = guardianInboxClock(context)
            val settings = GuardianAdaptiveSettings.read(context)
            val profile = adaptiveGuardianMainProfile(context)
            val metadata = stored?.let { inboxRow(it, now, days) }
            val current = metadata?.adaptiveRecommendation(settings, true, profile, now.wall)
            fun authorized() = runCatching {
                mayCommit() && GuardianCapture.isEnabled(context) && GuardianNotificationListener.hasAccess(context) &&
                    GuardianAdaptiveSettings.read(context) == settings && adaptiveGuardianMainProfile(context) == profile
            }.getOrDefault(false)
            if (!AdaptiveGuardianActionPolicy.consume(permit, current, action, authorized(), SystemClock.elapsedRealtime()) ||
                !authorized() || metadata == null || stored == null || current == null ||
                metadata.adaptiveDismissedKey == AdaptiveGuardianActionPolicy.presentationKey(current)) {
                return@synchronized GuardianAdaptiveActionResult.REJECTED
            }
            fun stillCurrentAtCommit() = AdaptiveGuardianActionPolicy.validAtCommit(
                permit, metadata.adaptiveRecommendation(settings, true, profile, guardianInboxClock(context).wall),
                action, authorized(), SystemClock.elapsedRealtime(),
            )
            if (!stillCurrentAtCommit()) return@synchronized GuardianAdaptiveActionResult.REJECTED
            if (action == AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS) {
                return@synchronized GuardianAdaptiveActionResult.REVIEW_CONTROLS
            }
            if (action == AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS) {
                val paused = GuardianWhatsUpPause.startMainRowsReviewed(context, settings,
                    current, permit, ::stillCurrentAtCommit)
                return@synchronized if (paused) GuardianAdaptiveActionResult.MAIN_ROWS_PAUSED
                    else GuardianAdaptiveActionResult.REJECTED
            }
            if (metadata.remainingMillis > 0L || stored.has("hold"))
                return@synchronized GuardianAdaptiveActionResult.ALREADY_PROTECTED
            val minutes = AdaptiveGuardianActionPolicy.newHoldMinutes(current, stored.has("hold"), metadata.remainingMillis,
                metadata.reviewed || stored.optBoolean("holdReviewed"))
            if (minutes <= 0) return@synchronized GuardianAdaptiveActionResult.REJECTED
            val duration = minutes * 60_000L
            // Use the existing elapsed/wall/boot hold representation. Never reuse or extend a previous hold.
            stored.put("hold", JSONObject().put("wall", now.wall + duration)
                .put("elapsed", now.elapsed + duration).put("boot", now.boot))
            if (!fits(rows) || !writeAdaptiveGuarded(rows, ::stillCurrentAtCommit)) {
                return@synchronized GuardianAdaptiveActionResult.REJECTED
            }
            GuardianAdaptiveActionResult.HELD
        } finally {
            AdaptiveGuardianActionPolicy.retire(permit)
        }
    }

    fun usesConversationContext() = context.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
        .getBoolean("use_local_context", true)

    fun setConversationContext(enabled: Boolean) {
        check(context.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
            .edit().putBoolean("use_local_context", enabled).commit())
    }

    private fun applyAssessment(row: JSONObject, decision: GuardianContentDecision, now: GuardianInboxClock) {
        val (assessment, reason) = decision
        if (!row.has("patterns")) {
            row.put("patterns", JSONArray(recogniseNovaBrainPatterns(row.getString("text")).map { it.name }))
        }
        if (!row.has("originalAssessment")) {
            val previous = row.optString("assessment").takeIf { row.optInt("assessmentVersion") in 1..2 }
            row.put("originalAssessment", previous ?: assessment.name)
        }
        row.put("assessment", assessment.name).put("assessmentVersion", 2).put("assessmentReason", reason.name)
        if (!row.has("hold") && !row.optBoolean("holdReviewed") &&
            guardianPolicyHolds(assessment, row.optBoolean("holdUncertain"))) startHold(row, now)
    }

    private fun startHold(row: JSONObject, now: GuardianInboxClock) {
        row.put("hold", JSONObject().put("wall", now.wall + GUARDIAN_HOLD_MILLIS)
            .put("elapsed", now.elapsed + GUARDIAN_HOLD_MILLIS).put("boot", now.boot))
    }

    private fun rowSensitivity(row: JSONObject): GuardianSensitivity =
        GuardianSensitivity.entries.firstOrNull { it.name == row.optString("sensitivity") } ?: GuardianSensitivity.STANDARD

    private fun contextFor(row: JSONObject, rows: Collection<JSONObject>): List<String> {
        if (guardianSecondaryTransientCapture(row.optString("captureAccount"), row.optString("conversation")) ||
            !usesConversationContext()) return emptyList()
        val time = row.getLong("messageAt")
        return rows.asSequence().filter {
            !it.optBoolean("deleted") && it.getLong("profile") == row.getLong("profile") &&
                it.optString("app", GUARDIAN_WHATSAPP) == row.optString("app", GUARDIAN_WHATSAPP) &&
                it.getString("conversation") == row.getString("conversation") &&
                it.getString("sender") == row.getString("sender") && it.getLong("messageAt") in time - 1_800_000L until time
        }.sortedByDescending { it.getLong("messageAt") }.take(3).map { it.getString("text") }.toList().asReversed()
    }

    private fun retainedRows(days: Int, now: Long): List<JSONObject> {
        require(days in GuardianRetention89.choices)
        // Reading, restarting, background refresh and model evaluation never erase captures.
        return read()
    }

    private fun inboxRow(row: JSONObject, now: GuardianInboxClock, days: Int = 0): GuardianInboxRow {
        val assessment = if (row.optInt("assessmentVersion") in 1..2)
            GuardianAssessment.entries.firstOrNull { it.name == row.optString("assessment") } else null
        val review = row.optString("review")
        val reason = GuardianAssessmentReason.entries.firstOrNull { it.name == row.optString("assessmentReason") }
        val hold = row.optJSONObject("hold")?.let {
            GuardianInboxHold(it.getLong("wall"), it.getLong("elapsed"), it.getInt("boot"))
        } ?: if (assessment == GuardianAssessment.UPSETTING && !row.optBoolean("holdReviewed")) {
            GuardianInboxHold(row.getLong("capturedAt") + GUARDIAN_HOLD_MILLIS, 0L, -1)
        } else null
        val remaining = hold?.remaining(now) ?: 0L
        val archived = review == "archived" || review != "restored" && !savedForTraining(row) &&
            GuardianRetention89.archiveAfter(days, row.getLong("capturedAt"), now.wall) == 0L
        val section = guardianInboxSection(hold?.takeIf { remaining > 0 || !archived },
            review == "ready" || assessment == GuardianAssessment.LOW_RISK ||
                (reason != null && assessment == GuardianAssessment.UNCERTAIN), now, archived)
        val inbox = GuardianInboxRow(row.getString("id"), row.getLong("messageAt"),
            if (section == GuardianInboxSection.PENDING && assessment == GuardianAssessment.UNCERTAIN)
                GuardianInboxSection.PROTECTED else section, remaining, assessment,
            guardianSenderDisplayName(row.optString("displayName")), row.getLong("capturedAt"),
            rowConversation(row),
            if (remaining > 0) now.wall + remaining else null, ownerLabel(row),
            row.optJSONArray("patterns")?.let { stored ->
                (0 until stored.length()).mapNotNull { index ->
                    NovaBrainPattern.entries.firstOrNull { it.name == stored.optString(index) }
                }.toSet()
            },
            GuardianAssessment.entries.firstOrNull { it.name == row.optString("originalAssessment") } ?: assessment,
            row.optBoolean("explicitlyReviewed") || review == "ready" || review == "archived", savedForTraining(row),
            cloudState(row, now.wall), row.optString("captureAccount").takeIf(String::isNotBlank),
            if (row.has("partialCapture")) row.optBoolean("partialCapture") else null,
            row.optJSONArray("learningHistory")?.length() ?: 0,
            row.optInt("assessmentVersion").takeIf { it > 0 }, reason,
            adaptiveDismissedKey = (row.opt("adaptiveDismissed") as? String)?.takeIf { it.length <= 64 },
            localHistoryReviewSaved = decodeLocalHistoryV2(row) != null,
            localHistoryConcernPoints = uk.co.traynor.privategallery.launcher.conversationConcernPoints(
                decodeLocalHistoryV2(row)?.second.orEmpty().map { it.name }),
            localHistoryAssessment = decodeLocalHistoryV2(row)?.first,
            insightFeedback = NovaInsightFeedback.entries.firstOrNull { it.name == row.optString("novaInsightFeedbackV1") })
        // Purpose hints are independent of safety. The authenticated thread can receive
        // exactly the same unflagged, readable low-context rows it may already open.
        // Never expose hints for partial, protected or upsetting rows.
        // Legacy rows use a cheap local-only fallback; existing protection remains decisive.
        if (inbox.partialCapture != false || !inbox.mayOpenInWhatsUpThread()) return inbox
        val mask = if (row.has("practicalIntentV1")) row.optInt("practicalIntentV1", -1)
            else CompanionLocalIntentPolicy.analyse(row.getString("text"))
        return inbox.copy(practicalIntents = CompanionLocalIntentPolicy.decode(mask),
            localHistoryPatterns = decodeLocalHistoryPatterns(row).takeIf { eligibleLocalHistoryReview(inbox) })
    }

    private fun rowConversation(row: JSONObject) = GuardianConversationKey(
        row.optString("app", GUARDIAN_WHATSAPP), row.getLong("profile"), row.getString("conversation"),
    )

    private fun automaticExcerpt(row: JSONObject) = GuardianAutomaticCloudPolicy.excerpt(
        row.getString("text"), listOf(row.optString("displayName"), row.optString("sender")),
    )

    private fun currentCloudConsent(): Pair<NovaBrainConfiguration, GuardianCloudConsent>? {
        val consent = GuardianAutomaticCloudSettings(context).read() ?: return null
        if (uk.co.traynor.privategallery.core.brain.AssistantProviderSelection(context).current() !=
            uk.co.traynor.privategallery.core.brain.AssistantProvider.NOVA_BRAIN) return null
        val config = NovaBrainConnectionStore(context).read()?.takeIf { it.origin == consent.origin } ?: return null
        return config to consent
    }

    private fun cloudState(row: JSONObject, now: Long): GuardianCloudState? {
        val cloud = row.optJSONObject("cloud") ?: return null
        val state = GuardianCloudState.entries.firstOrNull { it.name == cloud.optString("state") } ?: return null
        return when {
            state == GuardianCloudState.QUEUED && !GuardianAutomaticCloudPolicy.validWindow(cloud.optLong("created"), now) ->
                GuardianCloudState.LOCAL_ONLY
            state == GuardianCloudState.SENDING -> GuardianCloudState.UNKNOWN
            else -> state
        }
    }

    fun evidenceStorageBytes() = synchronized(lock) {
        destination.length() + recoveryCopies().sumOf(File::length) + deletionJournal.length()
    }

    fun cloudAdvisory(id: String, now: GuardianInboxClock): GuardianCloudAdvisory? = synchronized(lock) {
        val row = read().firstOrNull { it.optString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized null
        if (inboxRow(row, now).section == GuardianInboxSection.COOLING) return@synchronized null
        val cloud = row.optJSONObject("cloud") ?: return@synchronized null
        val lesson = cloud.optJSONObject("lesson") ?: return@synchronized null
        GuardianCloudAdvisory(CloudLesson.fromStored(lesson), cloud.getString("model"), cloud.getLong("completed"))
    }

    fun nextAutomaticCloudWake(now: Long): Long? = synchronized(lock) {
        val (_, consent) = currentCloudConsent() ?: return@synchronized null
        read().mapNotNull { row -> pendingCloud(row, consent, now)?.getLong("next") }.minOrNull()
    }

    private fun pendingCloud(row: JSONObject, consent: GuardianCloudConsent, now: Long): JSONObject? {
        val cloud = row.optJSONObject("cloud") ?: return null
        return cloud.takeIf {
            !row.optBoolean("deleted") && !row.has("ownerLabel") &&
                row.optString("assessment") == GuardianAssessment.UNCERTAIN.name &&
                it.optString("state") == GuardianCloudState.QUEUED.name && it.optString("consent") == consent.revision &&
                rowConversation(row) in consent.scopes && it.getInt("attempts") < GuardianAutomaticCloudPolicy.MAX_ATTEMPTS &&
                GuardianAutomaticCloudPolicy.validWindow(it.getLong("created"), now)
        }
    }

    fun nextAutomaticCloud(now: Long): GuardianCloudWork? = synchronized(lock) {
        val (config, consent) = currentCloudConsent() ?: return@synchronized null
        for (row in read().asReversed()) {
            val cloud = pendingCloud(row, consent, now)?.takeIf { it.getLong("next") <= now } ?: continue
            return@synchronized GuardianCloudWork(row.getString("id"), cloud.getString("request"), consent.revision,
                cloud.getLong("created"), config)
        }
        null
    }

    fun deferAutomaticCloud(work: GuardianCloudWork, now: Long, retry: Boolean) = synchronized(lock) {
        val (_, consent) = currentCloudConsent() ?: return@synchronized
        if (consent.revision != work.revision) return@synchronized
        val rows = read()
        val row = rows.firstOrNull { it.optString("id") == work.evidenceId } ?: return@synchronized
        val cloud = pendingCloud(row, consent, now) ?: return@synchronized
        if (cloud.getString("request") != work.requestId) return@synchronized
        val attempts = cloud.getInt("attempts") + 1
        val next = now + GuardianAutomaticCloudPolicy.backoff(attempts)
        if (retry && attempts < GuardianAutomaticCloudPolicy.MAX_ATTEMPTS &&
            GuardianAutomaticCloudPolicy.validWindow(work.createdAt, next)) {
            cloud.put("attempts", attempts).put("next", next)
        } else {
            cloud.put("state", GuardianCloudState.UNAVAILABLE.name)
        }
        write(rows)
    }

    fun claimAutomaticCloud(work: GuardianCloudWork, now: Long): String? = synchronized(lock) {
        val (config, consent) = currentCloudConsent() ?: return@synchronized null
        if (config != work.configuration || consent.revision != work.revision) return@synchronized null
        val rows = read()
        val row = rows.firstOrNull { it.optString("id") == work.evidenceId } ?: return@synchronized null
        val cloud = pendingCloud(row, consent, now) ?: return@synchronized null
        if (cloud.getString("request") != work.requestId) return@synchronized null
        val excerpt = automaticExcerpt(row) ?: return@synchronized null
        // A crash after this durable claim is ambiguous. Never issue another paid POST for it.
        cloud.put("state", GuardianCloudState.SENDING.name)
        write(rows)
        excerpt
    }

    fun automaticCloudMaySend(work: GuardianCloudWork) = synchronized(lock) {
        val (config, consent) = currentCloudConsent() ?: return@synchronized false
        if (config != work.configuration || consent.revision != work.revision) return@synchronized false
        val row = read().firstOrNull { it.optString("id") == work.evidenceId && !it.optBoolean("deleted") }
            ?: return@synchronized false
        val cloud = row.optJSONObject("cloud")
        rowConversation(row) in consent.scopes && !row.has("ownerLabel") &&
            row.optString("assessment") == GuardianAssessment.UNCERTAIN.name &&
            cloud?.optString("request") == work.requestId && cloud.optString("state") == GuardianCloudState.SENDING.name
    }

    fun finishAutomaticCloud(work: GuardianCloudWork, state: GuardianCloudState, advisory: GuardianCloudAdvisory?) = synchronized(lock) {
        val rows = read()
        val row = rows.firstOrNull { it.optString("id") == work.evidenceId && !it.optBoolean("deleted") } ?: return@synchronized
        val cloud = row.optJSONObject("cloud") ?: return@synchronized
        if (cloud.getString("request") != work.requestId || cloud.getString("state") != GuardianCloudState.SENDING.name) return@synchronized
        cloud.put("state", state.name)
        if (advisory != null) cloud.put("lesson", advisory.lesson.json()).put("model", advisory.model).put("completed", advisory.at)
        if (!fits(rows)) {
            cloud.remove("lesson")
            cloud.put("state", GuardianCloudState.UNKNOWN.name)
        }
        write(rows)
    }

    private fun savedForTraining(row: JSONObject) = row.optBoolean("savedForTraining") || ownerLabel(row) != null

    private fun recordOwnerLabel(row: JSONObject, label: GuardianAssessment?, at: Long) {
        val previous = ownerLabel(row)
        if (previous == label) return
        val history = row.optJSONArray("learningHistory")
        val saved = if (history == null) emptyList() else List(history.length(), history::getJSONObject)
        val correction = JSONObject().put("at", at).put("label", label?.name ?: JSONObject.NULL)
        row.put("learningHistory", JSONArray((saved + correction).takeLast(8)))
        row.put("savedForTraining", true)
        if (label == null) row.remove("ownerLabel")
        else row.put("ownerLabel", label.name).put("trainedAt", at)
    }

    fun saveInboxForTraining(id: String, label: GuardianAssessment?, days: Int, now: GuardianInboxClock): Boolean = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        val row = rows.firstOrNull { it.optString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized false
        if (inboxRow(row, now).section == GuardianInboxSection.COOLING) return@synchronized false
        row.put("savedForTraining", true)
        if (label != null) recordOwnerLabel(row, label, now.wall)
        write(rows)
        true
    }

    fun forgetInboxTeaching(id: String, days: Int, now: GuardianInboxClock): Boolean = synchronized(lock) {
        val rows = retainedRows(days, now.wall)
        val row = rows.firstOrNull { it.optString("id") == id && !it.optBoolean("deleted") } ?: return@synchronized false
        if (inboxRow(row, now).section == GuardianInboxSection.COOLING) return@synchronized false
        val labelled = ownerLabel(row) != null
        if (labelled) recordOwnerLabel(row, null, now.wall)
        val standalone = forgetExample(row.getString("text"))
        if (labelled) write(rows)
        labelled || standalone
    }

    private fun tombstone(row: JSONObject) {
        val keep = setOf("id", "capturedAt", "messageAt")
        row.keys().asSequence().filterNot { it in keep }.toList().forEach(row::remove)
        row.put("deleted", true)
    }

    fun deleteInboxMessages(ids: Set<String>, includeTraining: Boolean, now: GuardianInboxClock): GuardianDeletion89 = synchronized(lock) {
        val rows = read()
        val erased = linkedSetOf<String>()
        var trainingPreserved = 0
        var held = 0
        for (row in rows.filter { it.optString("id") in ids && !it.optBoolean("deleted") }) {
            if (inboxRow(row, now).section == GuardianInboxSection.COOLING) { held++; continue }
            if (savedForTraining(row) && !includeTraining) {
                row.put("review", "archived")
                trainingPreserved++
            } else {
                erased += row.getString("id")
                tombstone(row)
            }
        }
        // Remove the disposable projection before an owner-approved deletion.
        if (erased.isNotEmpty()) GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc")).delete()
        // Commit independent encrypted deletion intent before AtomicFile can roll a main write back.
        recordDeletions(rows.filter { it.optBoolean("deleted") })
        write(rows)
        scrubRecovery(erased)
        if (erased.isNotEmpty()) readImpact(impactArchive(), now.wall)
        GuardianDeletion89(erased.size, trainingPreserved, held)
    }

    fun clearInboxPreservingTraining(now: GuardianInboxClock) = synchronized(lock) {
        val rows = read()
        var trainingPreserved = 0
        var held = 0
        var changed = false
        for (row in rows.filterNot { it.optBoolean("deleted") }) {
            if (inboxRow(row, now).section == GuardianInboxSection.COOLING) { held++; continue }
            if (savedForTraining(row)) trainingPreserved++
            if (row.optString("review") != "archived") {
                row.remove("hold")
                row.put("review", "archived").put("holdReviewed", true)
                changed = true
            }
        }
        if (changed) write(rows)
        GuardianDeletion89(0, trainingPreserved, held)
    }

    private val recoveryDirectory get() = File(context.noBackupFilesDir, "guardian-recovery89")
    private fun recoveryCopies() = recoveryDirectory.listFiles().orEmpty().filter { it.name.matches(Regex("capture-[0-2]\\.enc")) }

    /** Preserve raw ciphertext BEFORE AtomicFile.openRead can promote or remove a legacy backup. */
    private fun preserveRecovery() {
        val marker = File(recoveryDirectory, "checkpoint.complete")
        if (marker.exists()) return
        check(recoveryDirectory.isDirectory || recoveryDirectory.mkdirs())
        listOf(destination, File(destination.path + ".bak"), File(destination.path + ".new")).forEachIndexed { index, source ->
            if (source.isFile) {
                val copy = File(recoveryDirectory, "capture-$index.enc")
                if (!copy.exists()) {
                    val bytes = source.inputStream().use { it.readNBytes(MAX_BYTES + 1) }
                    require(bytes.size <= MAX_BYTES)
                    writeBlob(AtomicFile(copy), bytes)
                    check(copy.readBytes().contentEquals(bytes))
                }
            }
        }
        java.io.FileOutputStream(marker).use { it.write(byteArrayOf(1)); it.fd.sync() }
    }

    private fun recoveryRows(file: File): List<JSONObject> {
        val bytes = file.inputStream().use { it.readNBytes(MAX_BYTES + 1) }
        require(bytes.size <= MAX_BYTES)
        return decode(bytes)
    }

    private fun scrubRecovery(ids: Set<String>) {
        if (ids.isEmpty()) return
        for (file in recoveryCopies()) {
            // Fail visibly if an unreadable snapshot cannot be proven free of the deleted message.
            val rows = recoveryRows(file)
            rows.filter { it.optString("id") in ids }.forEach(::tombstone)
            writeBlob(AtomicFile(file), encode(rows))
        }
    }

    private val deletionJournal get() = File(recoveryDirectory, "deletions.enc")
    private fun journalRows(): List<JSONObject> {
        val target = AtomicFile(deletionJournal)
        val blob = try { target.openRead().use { it.readNBytes(MAX_BYTES + 1) } }
        catch (missing: FileNotFoundException) {
            if (deletionJournal.exists() || File(deletionJournal.path + ".bak").exists()) throw missing
            return emptyList()
        }
        require(blob.size <= MAX_BYTES)
        return decode(blob).also { rows -> check(rows.all { it.optBoolean("deleted") }) }
    }

    private fun recordDeletions(rows: List<JSONObject>) {
        if (rows.isEmpty()) return
        val records = (journalRows() + rows).associateBy { it.getString("id") }.values.toList()
        check(records.size <= MAX_CAPTURE_RECORDS && fits(records))
        writeBlob(AtomicFile(deletionJournal), encode(records))
    }

    private fun snapshotTombstones(): Set<String> = journalRows().mapTo(hashSetOf()) { it.getString("id") }.apply {
        recoveryCopies().forEach { copy -> addAll(runCatching {
            recoveryRows(copy).filter { it.optBoolean("deleted") }.map { it.getString("id") }
        }.getOrDefault(emptyList())) }
    }

    fun inspectRecovery(): GuardianRecoveryReport89 = synchronized(lock) {
        val current = read()
        val known = current.mapTo(hashSetOf()) { it.getString("id") }
        val recovered = linkedSetOf<String>()
        val deleted = snapshotTombstones()
        var unreadable = 0
        val copies = recoveryCopies()
        for (copy in copies) runCatching {
            for (row in recoveryRows(copy)) if (validCapture(row) && row.getString("id") !in known && row.getString("id") !in deleted) recovered += row.getString("id")
        }.onFailure { unreadable++ }
        GuardianRecoveryReport89(current.count { !it.optBoolean("deleted") }, copies.size, recovered.size, unreadable)
    }

    private fun validCapture(row: JSONObject): Boolean = runCatching {
        !row.optBoolean("deleted") && row.getString("id").matches(Regex("[a-f0-9]{64}")) &&
            row.getLong("capturedAt") >= 0 && row.getLong("messageAt") >= 0 &&
            row.getLong("profile") >= 0 && row.getString("conversation").length in 1..512 &&
            row.getString("sender").length in 1..512 && row.getString("text").length in 1..2048
    }.getOrDefault(false)

    fun restoreRecovery(): Int = synchronized(lock) {
        val rows = read().toMutableList()
        val known = rows.mapTo(hashSetOf()) { it.getString("id") }
        var restored = 0
        known += snapshotTombstones()
        for (copy in recoveryCopies()) {
            val candidates = runCatching { recoveryRows(copy) }.getOrNull() ?: continue
            for (row in candidates) if (validCapture(row) && row.getString("id") !in known) {
                row.put("review", "archived")
                row.optJSONObject("cloud")?.let { cloud ->
                    if (cloud.optString("state") in setOf(GuardianCloudState.QUEUED.name, GuardianCloudState.SENDING.name))
                        cloud.put("state", GuardianCloudState.LOCAL_ONLY.name)
                }
                val revised = rows + row
                check(revised.size <= MAX_CAPTURE_RECORDS && fits(revised))
                rows += row
                known += row.getString("id")
                restored++
            }
        }
        if (restored > 0) write(rows)
        restored
    }

    fun clear() = synchronized(lock) {
        if (contacts || whatsUpConceal || whatsUpTrust || messengerTrust) companionVisibilityRevision.value += 1
        if (alias == KEY_ALIAS) {
            check(!recoveryDirectory.exists() || recoveryDirectory.deleteRecursively())
            GuardianWhatsUpIndex(File(context.noBackupFilesDir, "whats-up-list-index-v1.enc")).delete()
        }
        keyStore().deleteEntry(alias)
        atomic.delete()
        check(!destination.exists())
        if (alias == KEY_ALIAS) archiveRevision.value += 1
        if (!fixture && !contacts && !phoneShield && !callHistory && !peace && !companionReceipts) knowledgeRevision.value += 1
    }

    private fun identity(event: GuardianCaptureEvent, entry: GuardianCaptureEntry): String {
        val values = JSONArray().put(event.profileSerial).put(event.conversation).put(entry.time).put(entry.sender).put(entry.text)
        if (event.app != GUARDIAN_WHATSAPP) values.put(event.app)
        val fields = values.toString().toByteArray(Charsets.UTF_8)
        return fingerprint(fields)
    }

    private fun fingerprint(fields: ByteArray): String = try {
        java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fields))
    } finally {
        fields.fill(0)
    }

    private fun read(): List<JSONObject> {
        val blob = readBlob() ?: return emptyList()
        val rows = decode(blob)
        if (alias == KEY_ALIAS) {
            val deleted = snapshotTombstones()
            val pending = rows.filter { !it.optBoolean("deleted") && it.optString("id") in deleted }
            if (pending.isNotEmpty()) {
                // Complete previously owner-approved deletion after a crash/AtomicFile rollback.
                // This is never time-based cleanup and cannot resurrect a deleted capture.
                pending.forEach(::tombstone)
                write(rows)
                scrubRecovery(deleted)
            }
        }
        return rows
    }

    private fun decode(blob: ByteArray, associatedData: ByteArray = aad): List<JSONObject> {
        require(blob.size >= 1 + IV_BYTES + TAG_BYTES && blob[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, blob, 1, IV_BYTES))
        cipher.updateAAD(associatedData)
        val plain = cipher.doFinal(blob, 1 + IV_BYTES, blob.size - 1 - IV_BYTES)
        return try {
            val rows = JSONArray(plain.toString(Charsets.UTF_8))
            require(rows.length() <= when {
                alias == KEY_ALIAS -> MAX_CAPTURE_RECORDS
                analysisLedger -> rows.length() // legacy header/receipts and current authenticated receipt pages
                else -> MAX_RECORDS
            })
            List(rows.length(), rows::getJSONObject)
        } finally {
            plain.fill(0)
        }
    }

    private fun fits(rows: List<JSONObject>) = JSONArray(rows).toString().toByteArray(Charsets.UTF_8).let {
        try { it.size + 1 + IV_BYTES + TAG_BYTES <= MAX_BYTES } finally { it.fill(0) }
    }

    private fun prepareBounded(rows: List<JSONObject>): ByteArray? {
        val plain = JSONArray(rows).toString().toByteArray(Charsets.UTF_8)
        if (plain.size + 1 + IV_BYTES + TAG_BYTES <= MAX_BYTES) return plain
        plain.fill(0)
        return null
    }

    private fun encodePlain(plain: ByteArray, associatedData: ByteArray = aad): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(associatedData)
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(plain)
    }

    private fun encode(rows: List<JSONObject>, associatedData: ByteArray = aad): ByteArray {
        val plain = JSONArray(rows).toString().toByteArray(Charsets.UTF_8)
        return try { encodePlain(plain, associatedData) } finally { plain.fill(0) }
    }

    /** Exact post-commit comparison remains mandatory, without allocating a second
     * archive-sized buffer. AtomicFile recovery behavior is unchanged. */
    private fun verifyCommittedArchive(expected: ByteArray) {
        if (alias == KEY_ALIAS) preserveRecovery()
        val buffer = ByteArray(64 * 1024)
        atomic.openRead().use { input ->
            var offset = 0
            while (offset < expected.size) {
                val count = input.read(buffer, 0, minOf(buffer.size, expected.size - offset))
                check(count > 0 && java.util.Arrays.mismatch(buffer, 0, count, expected, offset, offset + count) == -1)
                offset += count
            }
            check(input.read() == -1)
        }
    }

    private fun writePreparedArchive(plain: ByteArray) {
        val blob = encodePlain(plain)
        writeBlob(atomic, blob)
        verifyCommittedArchive(blob)
    }

    private fun signalArchiveWrite() {
        if (alias == KEY_ALIAS) archiveRevision.value += 1
        if (!fixture && !contacts && !phoneShield && !callHistory && !peace && !companionReceipts) knowledgeRevision.value += 1
    }

    /** This path alone has an owner approval that can expire while encrypting/writing. */
    private fun writeAdaptiveGuarded(rows: List<JSONObject>, mayCommit: () -> Boolean): Boolean {
        if (!mayCommit()) return false
        if (alias == KEY_ALIAS) preserveRecovery()
        if (!mayCommit()) return false
        val blob = encode(rows)
        require(blob.size <= MAX_BYTES)
        if (!guardianGuardedAtomicWrite(atomic, blob, mayCommit)) return false
        verifyCommittedArchive(blob)
        signalArchiveWrite()
        return true
    }

    private fun writeArchive(rows: List<JSONObject>) {
        val blob = encode(rows)
        // Retire context visibility before any separate eligibility archive mutation, even a failed write.
        if (contacts || whatsUpConceal || whatsUpTrust || messengerTrust) companionVisibilityRevision.value += 1
        writeBlob(atomic, blob)
        verifyCommittedArchive(blob)
    }

    private fun write(rows: List<JSONObject>) {
        if (alias == KEY_ALIAS) preserveRecovery()
        writeArchive(rows)
        signalArchiveWrite()
    }

    private fun writeBlob(target: AtomicFile, blob: ByteArray) {
        require(blob.size <= MAX_BYTES)
        val output = target.startWrite()
        try {
            output.write(blob)
            target.finishWrite(output)
        } catch (error: Exception) {
            target.failWrite(output)
            throw error
        }
    }

    private fun readBlob(): ByteArray? = try {
        if (alias == KEY_ALIAS) preserveRecovery()
        atomic.openRead().use { it.readNBytes(MAX_BYTES + 1).also { bytes -> require(bytes.size <= MAX_BYTES) } }
    } catch (missing: FileNotFoundException) {
        if (destination.exists() || File(destination.path + ".bak").exists() ||
            analysisLedger && analysisReceiptDirectory().exists() && analysisReceiptDirectory().list()?.isNotEmpty() != false) throw missing
        null
    }

    private fun key(create: Boolean): SecretKey {
        val store = keyStore()
        if (store.containsAlias(alias)) return store.getKey(alias, null) as SecretKey
        check(create && !destination.exists() && (alias != KEY_ALIAS || recoveryCopies().isEmpty() && !deletionJournal.exists()))
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    companion object {
        const val ARCHIVE_NAME = "guardian-notifications-v1.enc"
        val RETENTION_DAYS = setOf(1, 7, 30)
        private const val KEY_ALIAS = "nova-guardian-capture-v1"
        private const val VERSION: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val MAX_CAPTURE_RECORDS = 16_384
        private const val MAX_RECORDS = 256
        private const val MAX_EXAMPLES = 128
        private const val MAX_BYTES = 6 * 1024 * 1024
        private val AAD = "NovaOS Guardian capture v1".toByteArray(Charsets.UTF_8)
        private val lock = Any()
        private val archiveRevision = MutableStateFlow(0L)
        val archiveChanges = archiveRevision.asStateFlow()
        private val companionVisibilityRevision = MutableStateFlow(0L)
        internal val companionVisibilityChanges = companionVisibilityRevision.asStateFlow()
        private val knowledgeRevision = MutableStateFlow(0L)
        val knowledgeChanges = knowledgeRevision.asStateFlow()
    }
}
