package uk.co.traynor.privategallery.home2

import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore
import uk.co.traynor.privategallery.core.permissions.TaskAssistantDenialReview

/** Exact local owner-mediated integration read. The old conversational reader remains denied.
 * The independent witness stores Deny/Ask eligibility, never authorization to read a task.
 */
internal class TaskAssistantLocalReview(
    private val space: SpaceContext,
    private val legacy: TaskAssistantDenialReview,
    private val foreground: () -> Boolean,
) : AutoCloseable {
    enum class State { LEGACY_DENY_REQUIRED, MIGRATION_REQUIRED, DENY, ASK, UNAVAILABLE }
    data class TaskSummary(val title: String, val due: String?, val completed: Boolean) {
        override fun toString() = "TaskLocalSummary(redacted)"
    }
    class Result internal constructor(internal val owner: Any, internal val epoch: Long,
                                      internal val token: NovaTaskExactReadGate.Token, val rows: List<TaskSummary>) {
        override fun toString() = "TaskExactLocalResult(redacted)"
    }

    private val attached = AtomicBoolean(true)
    private val route = Any()
    // One Primary integration gate per app process. A second review or revoke retires prior reads.
    private companion object {
        val gate = NovaTaskExactReadGate()
        val epoch = AtomicLong(0)
    }
    private fun current() = attached.get() && space.spaceId == "primary" && space.current() &&
        runCatching(foreground).getOrDefault(false)
    private fun offMain() = check(Looper.myLooper() !== Looper.getMainLooper()) { "Task permission review must use IO" }

    private fun witness() = AndroidTaskLocalDurableConsent(space)
    private fun binding() = AndroidTaskLocalDurableConsent.resolveScope(space)

    fun state(): State {
        offMain()
        if (!current()) return State.UNAVAILABLE
        return runCatching {
            val scope = binding() ?: return@runCatching State.UNAVAILABLE
            val stored = witness().status(scope)
            val old = legacy.status()
            if (!current()) return@runCatching State.UNAVAILABLE
            if (old != CapabilityDenialStore.Status.RECORDED_DENY) {
                // Only a fresh restrictive legacy record may initialize the independent witness.
                // If an enrolled witness exists and legacy evidence is missing, do not repair.
                return@runCatching if (stored == NovaTaskLocalDurableConsent.Status.NO_SAVED_GRANT)
                    State.LEGACY_DENY_REQUIRED else State.UNAVAILABLE
            }
            when (stored) {
                NovaTaskLocalDurableConsent.Status.NO_SAVED_GRANT -> State.MIGRATION_REQUIRED
                NovaTaskLocalDurableConsent.Status.DENY -> State.DENY
                NovaTaskLocalDurableConsent.Status.ASK_ELIGIBLE -> State.ASK
                else -> State.UNAVAILABLE
            }
        }.getOrDefault(State.UNAVAILABLE)
    }

    /** Legacy state may only create a restrictive receipt. It is never converted to a grant. */
    fun recordLegacyDeny(explicit: Boolean, actionCurrent: () -> Boolean): Boolean {
        offMain()
        retireView()
        return explicit && current() && actionCurrent() && state() == State.LEGACY_DENY_REQUIRED &&
            runCatching {
                legacy.recordExplicitDeny() == CapabilityDenialStore.Status.RECORDED_DENY &&
                    current() && actionCurrent() && state() == State.MIGRATION_REQUIRED
            }.getOrDefault(false)
    }

    private fun change(expected: State, toAsk: Boolean, explicit: Boolean, actionCurrent: () -> Boolean): Boolean {
        offMain()
        retireView()
        val operationEpoch = epoch.get()
        if (!explicit || !current() || !actionCurrent() || state() != expected || epoch.get() != operationEpoch) return false
        return runCatching {
            val scope = binding() ?: return@runCatching false
            fun live() = epoch.get() == operationEpoch && current() && actionCurrent() && binding() == scope &&
                legacy.status() == CapabilityDenialStore.Status.RECORDED_DENY
            // The pure witness independently refuses fresh Ask enrollment and mismatch/replay.
            witness().decide(scope, toAsk, true, ::live) && live() &&
                state() == (if (toAsk) State.ASK else State.DENY)
        }.getOrDefault(false)
    }

    fun migrateDeny(explicit: Boolean, actionCurrent: () -> Boolean) =
        change(State.MIGRATION_REQUIRED, false, explicit, actionCurrent)
    fun resetToAsk(explicit: Boolean, actionCurrent: () -> Boolean) =
        change(State.DENY, true, explicit, actionCurrent)
    fun revoke(explicit: Boolean, actionCurrent: () -> Boolean) =
        change(State.ASK, false, explicit, actionCurrent)

    /** Invoked only after the exact title is displayed and the owner clicks Allow this time.
     * The result is not an IntelligenceExchange, never enters history or a provider payload.
     */
    fun captureReadEpoch(): Long = epoch.get()

    fun readExact(title: String, explicit: Boolean, operationEpoch: Long, actionCurrent: () -> Boolean): Result? {
        offMain()
        fun owner() = current() && actionCurrent() && epoch.get() == operationEpoch
        if (!explicit || !owner() || state() != State.ASK) return null
        val token = gate.issue(title, SystemClock.elapsedRealtime(), owner(), true, true) ?: return null
        if (!gate.claim(token, title, SystemClock.elapsedRealtime(), owner(), state() == State.ASK)) return null
        return runCatching {
            fun reading() = gate.reading(token, SystemClock.elapsedRealtime(), owner(), true)
            check(reading() && state() == State.ASK)
            check(reading())
            val matches = NovaTaskLibrary(space).read().tasks.asSequence()
                .filter { check(reading()); it.title == title }.take(4)
                .map { check(reading()); TaskSummary(it.title, it.due?.toString(), it.completed) }.toList()
            check(gate.finish(token, SystemClock.elapsedRealtime(), owner(), state() == State.ASK))
            Result(route, operationEpoch, token, matches)
        }.getOrElse { if (epoch.get() == operationEpoch) retireView(); null }
    }

    fun resultCurrent(result: Result): Boolean {
        offMain()
        fun owner() = result.owner === route && result.epoch == epoch.get() && current()
        if (!gate.displayed(result.token, SystemClock.elapsedRealtime(), owner(), true)) return false
        return gate.displayed(result.token, SystemClock.elapsedRealtime(), owner(), state() == State.ASK)
    }

    /** Immediate in-memory retirement for hide, pause, revoke, lock and disposal. */
    fun retireView() { epoch.incrementAndGet(); gate.revoke() }
    override fun close() { attached.set(false); retireView() }
}
