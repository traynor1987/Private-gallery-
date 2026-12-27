package uk.co.traynor.privategallery.core.companion

import android.os.SystemClock
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT
import java.util.UUID

/**
 * Process-only one-shot return channel. Never places a draft/transcript in an
 * Intent, saved instance state, preferences, notification or durable memory.
 * Issuance and every state transition retain the service's exact session gate.
 * Only the service may consume the result, after fresh origin-app admission.
 */
internal class CompanionVoiceHandoff(
    private val clock: () -> Long,
    private val createToken: () -> String,
    private val textLimit: Int = ASSISTANT_QUESTION_LIMIT,
) {
    enum class Phase { WAITING, ATTACHED, RETURNING, READY }
    data class Ticket(val token: String, val origin: String, val deadline: Long, val voiceLimit: Int) {
        override fun toString() = "VoiceTicket([redacted])"
    }
    data class Result(val draft: String) {
        override fun toString() = "VoiceResult([redacted])"
    }
    private data class Slot(
        val ticket: Ticket,
        val existingDraft: String,
        val authority: () -> Boolean,
        var phase: Phase = Phase.WAITING,
        var activity: Any? = null,
        var returnedDraft: String? = null,
    ) {
        override fun toString() = "VoiceSlot([redacted])"
    }
    private var slot: Slot? = null

    @Synchronized fun issue(origin: String, expiry: Long, existingDraft: String, authority: () -> Boolean): Ticket? {
        val now = clock()
        if (live() != null || origin.isBlank() || expiry <= now || now < 0 ||
            now > Long.MAX_VALUE - MAX_HANDOFF_MILLIS || textLimit <= 0 || existingDraft.length > textLimit ||
            !runCatching(authority).getOrDefault(false)) return null
        val original = existingDraft
        val limit = textLimit - original.length - if (original.isNotBlank()) 1 else 0
        if (limit <= 0) return null
        val ticket = Ticket(createToken(), origin, minOf(expiry, now + MAX_HANDOFF_MILLIS), limit)
        slot = Slot(ticket, original, authority)
        return ticket
    }

    @Synchronized fun attach(token: String, owner: Any): Ticket? {
        val s = live() ?: return null
        if (s.ticket.token != token || s.phase != Phase.WAITING) return null
        s.activity = owner
        s.phase = Phase.ATTACHED
        return s.ticket
    }

    @Synchronized fun activityAllowed(ticket: Ticket, owner: Any): Boolean =
        live()?.let { it.ticket === ticket && it.phase == Phase.ATTACHED && it.activity === owner } == true

    /** The Activity must still be resumed, focused and authorised when calling this. */
    @Synchronized fun finishRequested(ticket: Ticket, owner: Any, transcript: String?): Boolean {
        val s = live() ?: return false
        if (s.ticket !== ticket || s.phase != Phase.ATTACHED || s.activity !== owner) return false
        val addition = transcript?.trim()?.take(ticket.voiceLimit).orEmpty()
        s.returnedDraft = if (addition.isBlank()) s.existingDraft
            else if (s.existingDraft.isBlank()) addition else s.existingDraft + "\n" + addition
        s.phase = Phase.RETURNING
        return true
    }

    /** No return before the real Activity has stopped. Unexpected departure discards the grant. */
    @Synchronized fun activityStopped(ticket: Ticket, owner: Any) {
        val s = live() ?: return
        if (s.ticket !== ticket || s.activity !== owner) return
        if (s.phase == Phase.RETURNING) {
            s.activity = null
            s.phase = Phase.READY
        } else slot = null
    }

    @Synchronized fun phase(ticket: Ticket): Phase? =
        live()?.takeIf { it.ticket === ticket }?.phase

    @Synchronized fun take(ticket: Ticket, observedOrigin: String): Result? {
        val s = live() ?: return null
        if (s.ticket !== ticket || s.phase != Phase.READY) return null
        // Wrong-origin return permanently consumes this handoff, not its contents.
        slot = null
        if (s.ticket.origin != observedOrigin) return null
        return s.returnedDraft?.let(::Result)
    }

    @Synchronized fun invalidate(ticket: Ticket) {
        if (slot?.ticket === ticket) slot = null
    }

    private fun live(): Slot? {
        val s = slot ?: return null
        val now = clock()
        if (now < 0 || now >= s.ticket.deadline || !runCatching(s.authority).getOrDefault(false)) {
            slot = null
            return null
        }
        return s
    }

    private companion object { const val MAX_HANDOFF_MILLIS = 60_000L }
}

internal val companionOutsideVoiceHandoff = CompanionVoiceHandoff(SystemClock::elapsedRealtime, { UUID.randomUUID().toString() })
