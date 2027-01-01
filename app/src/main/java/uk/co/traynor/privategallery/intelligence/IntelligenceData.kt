package uk.co.traynor.privategallery.intelligence

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import android.os.UserManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import uk.co.traynor.privategallery.novaos2.HealthRecordStore
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState
import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection
import uk.co.traynor.privategallery.core.guardian.GuardianNoticeKind
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.core.guardian.noticeKind
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy
import uk.co.traynor.privategallery.home2.NovaCalendarLibrary
import uk.co.traynor.privategallery.home2.NovaNote
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import uk.co.traynor.privategallery.home2.NovaTask
import uk.co.traynor.privategallery.home2.NovaTaskLibrary

internal data class IntelligenceGuardian(
    val retained: Int,
    val safe: Int,
    val held: Int,
    val pending: Int,
    val reviewable: Int,
    val newToday: Int,
    val importantToday: Int,
    val evidencePresent: Boolean,
)

/** Staged briefing reads expose the inexpensive source status before the archive
 * projection. No scrolling event or retained private data is needed to start either.
 * Owner/lifecycle admission is rechecked after each suspend boundary. */
internal suspend fun loadIntelligenceGuardianBriefing(
    allowed: () -> Boolean,
    readStatus: suspend () -> String,
    readSummary: suspend () -> IntelligenceGuardian,
    publish: (IntelligenceGuardian?, String) -> Unit,
) {
    if (!allowed()) return
    val status = try { readStatus() }
    catch (cancel: kotlin.coroutines.cancellation.CancellationException) { throw cancel }
    catch (_: Exception) { "Guardian status unavailable" }
    if (!allowed()) return
    publish(null, "$status · loading activity…")
    val result = try { Result.success(readSummary()) }
    catch (cancel: kotlin.coroutines.cancellation.CancellationException) { throw cancel }
    catch (error: Exception) { Result.failure(error) }
    if (!allowed()) return
    publish(result.getOrNull(), if (result.isSuccess) status else "Encrypted archive unavailable")
}

internal fun intelligenceDeviceReady(context: Context): Boolean =
    context.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
        context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false

internal fun intelligencePrivateAllowed(context: Context): Boolean =
    intelligenceDeviceReady(context) && runCatching {
        !SanctuaryLauncherPolicy.launcherProtectionActive(context)
    }.getOrDefault(false)

internal fun intelligenceGuardian(context: Context, today: LocalDate, zone: ZoneId): IntelligenceGuardian {
    check(intelligenceDeviceReady(context))
    val store = GuardianCaptureStore(context)
    val rows = store.inboxRows(GuardianCapture.retention(context), guardianInboxClock(context))
    return summarizeIntelligenceGuardian(rows, today, zone, store.evidenceStorageBytes() > 0)
}

internal fun summarizeIntelligenceGuardian(
    rows: List<GuardianInboxRow>, today: LocalDate, zone: ZoneId, evidencePresent: Boolean,
): IntelligenceGuardian {
    val todayRows = rows.filter { Instant.ofEpochMilli(it.arrivedAt).atZone(zone).toLocalDate() == today }
    return IntelligenceGuardian(
        retained = rows.size,
        safe = rows.count { it.noticeKind() == GuardianNoticeKind.LOW },
        held = rows.count { it.section in setOf(GuardianInboxSection.COOLING, GuardianInboxSection.PROTECTED) },
        pending = rows.count { it.section == GuardianInboxSection.PENDING && it.assessment == null },
        reviewable = rows.count { !it.reviewed && it.section in setOf(GuardianInboxSection.READY, GuardianInboxSection.PROTECTED) },
        newToday = todayRows.size,
        importantToday = todayRows.count {
            it.noticeKind() in setOf(GuardianNoticeKind.HIGH, GuardianNoticeKind.UPSETTING) ||
                it.section == GuardianInboxSection.COOLING || it.section == GuardianInboxSection.PROTECTED
        },
        evidencePresent = evidencePresent,
    )
}

internal fun latestHeldIntelligenceEvidence(context: Context): String? {
    check(intelligencePrivateAllowed(context))
    return GuardianCaptureStore(context).inboxRows(GuardianCapture.retention(context), guardianInboxClock(context))
        .filter { it.section == GuardianInboxSection.COOLING || it.section == GuardianInboxSection.PROTECTED }
        .maxByOrNull { it.arrivedAt }?.id
}

internal fun intelligenceGuardianStatus(context: Context): String = when {
    !GuardianCapture.isEnabled(context) -> "Capture is off"
    !GuardianNotificationListener.hasAccess(context) -> "Notification access is off"
    else -> "Capture enabled"
}

internal fun intelligenceConnection(context: Context): String =
    when (val record = NovaBrainConnectionStore(context).readRecord()) {
        null -> "Local Nova Brain · cloud disconnected"
        else -> when {
            record.lastAuthenticated == null -> "Cloud configured · awaiting authenticated check"
            record.lastAuthenticated.staging -> "Last authenticated on staging · local assistant"
            !record.lastAuthenticated.analysisEnabled -> "Last authenticated · cloud analysis disabled"
            else -> "Cloud configured · authentication checked on request"
        }
    }

/** Providers must supply their own explicit authorisation. No notification listener fallback. */
internal fun interface IntelligenceEmailProvider {
    fun authorisedSummary(): IntelligenceEmail?
}

internal data class IntelligenceEmail(val providerLabel: String, val importantUnread: Int)
internal val disconnectedIntelligenceEmail = IntelligenceEmailProvider { null }

internal data class IntelligenceAgenda(val tasks: List<String>, val events: List<String>, val reminders: List<String>)

internal class IntelligenceWorkspace(private val space: SpaceContext, private val foreground: () -> Boolean = { true }) {
    // The denied conversational reader must not open Tasks storage at all.
    private val tasks by lazy { NovaTaskLibrary(space) }
    private val calendar = NovaCalendarLibrary(space)
    private val notes = NovaNotesLibrary(space)

    fun permitted() = space.spaceId == "primary" && foreground() && space.current() && intelligencePrivateAllowed(space.baseContext)
    private fun verify() = check(permitted()) { "The private briefing is locked or paused by Sanctuary." }

    /** Existing authenticated owner-visible agenda card. Never dispatch this result into assistant chat. */
    fun agenda(from: LocalDate, until: LocalDate, zone: ZoneId, includeOverdue: Boolean): IntelligenceAgenda =
        readAgenda(from, until, zone, includeOverdue, ownerDirect = true)

    /** Built-in assistant Tasks read is currently restrictive for every legacy denial state.
     * Do not open the Tasks library in this route, even on missing/unknown/replayed denial. Calendar
     * is the independent existing local read. Explicit owner Task writes remain separate. */
    fun assistantAgenda(from: LocalDate, until: LocalDate, zone: ZoneId, includeOverdue: Boolean): IntelligenceAgenda =
        readAgenda(from, until, zone, includeOverdue, ownerDirect = false)

    private fun readAgenda(from: LocalDate, until: LocalDate, zone: ZoneId, includeOverdue: Boolean,
                           ownerDirect: Boolean): IntelligenceAgenda {
        verify()
        require(until.isAfter(from) && until.toEpochDay() - from.toEpochDay() <= 7)
        val openTasks = (if (ownerDirect) tasks.read().tasks else emptyList()).asSequence().filter {
            val due = it.due
            !it.completed && due != null && due < until && (includeOverdue || due >= from)
        }.sortedBy { it.due }.toList()
        val upcoming = openTasks.take(8).map { "${it.title} · ${it.due?.format(dateFormat)}" }
        val allEvents = calendar.read().events
        val upcomingOccurrences = generateSequence(from) { it.plusDays(1) }.takeWhile { it < until }
            .flatMap { day ->
                allEvents.flatMap { it.occurrencesOn(day, zone) }.sortedBy { it.start }
                    .asSequence().map { day to it }
            }.distinctBy { (_, occurrence) -> occurrence.event.id to occurrence.sourceDate }
        val occurrences = upcomingOccurrences.take(8).map { (day, occurrence) ->
            val start = occurrence.start?.atZone(zone)?.format(timeFormat) ?: "All day"
            "${occurrence.event.title} · ${day.format(dateFormat)} · $start"
        }.toList()
        val reminders = openTasks.asSequence().mapNotNull { task ->
            task.remindAt?.let { "${task.title} · ${task.due?.format(dateFormat)} · ${it.format(timeFormat)}" }
        }.take(4).toList() + upcomingOccurrences.filter { it.second.event.reminderMinutes != null }
            .take(4).map { (day, occurrence) -> "${occurrence.event.title} · ${day.format(dateFormat)}" }.toList()
        verify()
        return IntelligenceAgenda(upcoming, occurrences, reminders)
    }

    fun createTask(id: String, title: String, due: LocalDate?) {
        verify()
        require(title.isNotBlank() && title.length <= 200)
        val snapshot = tasks.read()
        if (snapshot.tasks.any { it.id == id }) return
        verify()
        checkNotNull(tasks.save(snapshot, snapshot.tasks + NovaTask(id, title, due = due)))
    }

    fun createNote(id: String, title: String, body: String) {
        verify()
        require(title.isNotBlank() && title.length <= 200 && body.length <= 2000)
        val snapshot = notes.read()
        if (snapshot.notes.any { it.id == id }) return
        verify()
        checkNotNull(notes.save(snapshot, snapshot.notes + NovaNote(id, title, body)))
    }

    /** Conversational local Find: no Tasks library reads while the scoped integration is denied.
     * Direct owner Tasks UI is unaffected; notes and calendar retain their own existing checks. */
    fun find(query: String): List<Pair<IntelligenceDestination, String>> {
        verify()
        require(query.isNotBlank())
        val notebook = notes.read()
        val matches = (notebook.notes.asSequence().filter {
            !notebook.isProtected(it) && it.title.contains(query, ignoreCase = true)
        }.take(4).map { IntelligenceDestination.NOTES to it.title } +
            calendar.read().events.asSequence().filter { it.title.contains(query, ignoreCase = true) }
                .take(4).map { IntelligenceDestination.CALENDAR to it.title }).toList()
        verify()
        return matches
    }

    fun personalGoal(): String? {
        verify()
        val goal = HealthRecordStore(space).read().goal.trim().takeIf(String::isNotEmpty)
        verify()
        return goal
    }

    /** No earnings, vehicle identifiers or third-party tracker data enter the assistant. */
    fun workSummary(): String {
        verify()
        val work = WorkingState.decode(NovaSystemConfig(space.baseContext, "working-mode").read()?.let(::JSONObject))
        val active = work.active
        val line = when {
            active == null -> "No active shift"
            active.driving -> "Driving Mode active · shift details paused"
            else -> {
                val duration = active.duration(System.currentTimeMillis(), SystemClock.elapsedRealtime())
                val elapsed = duration?.let { "${it / 3_600_000}h ${it / 60_000 % 60}m" } ?: "Duration unavailable"
                "${active.deliveryStatus.label} · $elapsed · ${active.totals.deliveries} deliveries"
            }
        }
        verify()
        return line
    }

    fun memory(): IntelligenceMemory {
        verify()
        val prefs = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)
        val raw = prefs.getString("entries", null) ?: return IntelligenceMemory(false, emptyList())
        val rows = JSONArray(raw)
        require(rows.length() <= HISTORY_LIMIT)
        val choice = runCatching { AssistantProviderSelection(space.baseContext).choice() }.getOrNull()
        val entries = List(rows.length()) {
            val row = rows.getJSONObject(it)
            ConversationMemoryCodec.decode(row, choice)
        }
        verify()
        return IntelligenceMemory(true, entries)
    }

    fun saveMemory(memory: IntelligenceMemory) {
        verify()
        val edit = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).edit()
        if (!memory.enabled) edit.remove("entries")
        else edit.putString("entries", JSONArray(memory.exchanges.takeLast(HISTORY_LIMIT).map {
            ConversationMemoryCodec.encode(it)
        }).toString())
        verify()
        check(edit.commit())
    }

    // The original single conversation stays readable until explicitly edited or removed.
    fun conversations(): List<SavedConversation> {
        verify()
        val prefs = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)
        val previous = memory()
        val recent = prefs.getString("conversations", null)?.let(::JSONArray) ?: JSONArray()
        require(recent.length() <= CHAT_LIMIT)
        val choice = runCatching { AssistantProviderSelection(space.baseContext).choice() }.getOrNull()
        val result = List(recent.length()) { index ->
            val saved = recent.getJSONObject(index)
            val rows = saved.getJSONArray("exchanges")
            require(rows.length() in 1..HISTORY_LIMIT)
            SavedConversation(UUID.fromString(saved.getString("id")).toString(), List(rows.length()) {
                val row = rows.getJSONObject(it)
                ConversationMemoryCodec.decode(row, choice)
            })
        }
        verify()
        return if (previous.enabled && previous.exchanges.isNotEmpty()) result + SavedConversation("legacy", previous.exchanges)
               else result
    }

    fun changeConversation(id: String, exchanges: List<IntelligenceExchange>?): List<SavedConversation> =
        synchronized(conversationLock) {
            verify()
            val old = conversations()
            if (id == "legacy") {
                saveMemory(IntelligenceMemory(exchanges != null, exchanges.orEmpty()))
                val edit = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).edit()
                if (exchanges != null) edit.putString(ACTIVE_CHAT, id)
                else if (space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).getString(ACTIVE_CHAT, null) == id) edit.remove(ACTIVE_CHAT)
                verify()
                check(edit.commit())
            } else {
                require(UUID.fromString(id).toString() == id)
                val rest = old.filterNot { it.id == id || it.id == "legacy" }
                val next = if (exchanges == null) rest else {
                    require(exchanges.isNotEmpty() && rest.size < CHAT_LIMIT)
                    listOf(SavedConversation(id, exchanges.takeLast(HISTORY_LIMIT))) + rest
                }
                val encoded = JSONArray(next.map { chat ->
                    JSONObject().put("id", chat.id).put("exchanges", JSONArray(chat.exchanges.map { row ->
                        ConversationMemoryCodec.encode(row)
                    }))
                }).toString()
                verify()
                val prefs = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)
                val edit = prefs.edit().putString("conversations", encoded)
                if (exchanges != null) edit.putString(ACTIVE_CHAT, id)
                else if (prefs.getString(ACTIVE_CHAT, null) == id) edit.remove(ACTIVE_CHAT)
                check(edit.commit())
            }
            conversations()
        }

    /** Resume only a conversation the owner explicitly selected to remember. */
    fun rememberedConversation(): SavedConversation? = synchronized(conversationLock) {
        verify()
        val id = space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).getString(ACTIVE_CHAT, null)
        conversations().firstOrNull { it.id == id }.also { verify() }
    }
    fun stopRememberingConversation() = synchronized(conversationLock) {
        verify()
        check(space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).edit().remove(ACTIVE_CHAT).commit())
    }
    fun appendRememberedConversation(id: String, snapshot: List<IntelligenceExchange>): List<SavedConversation>? =
        synchronized(conversationLock) {
            verify()
            if (space.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).getString(ACTIVE_CHAT, null) != id) null
            else changeConversation(id, snapshot)
        }

    companion object {
        private const val ACTIVE_CHAT = "active_chat"
        const val CHAT_LIMIT = 12
        private val conversationLock = Any()
        const val HISTORY_LIMIT = 24
        private const val MEMORY = "nova_home_intelligence_memory_v1"
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        fun newRecordId() = UUID.randomUUID().toString()
    }
}

internal data class IntelligenceMemory(val enabled: Boolean, val exchanges: List<IntelligenceExchange>)

internal data class SavedConversation(val id: String, val exchanges: List<IntelligenceExchange>)

