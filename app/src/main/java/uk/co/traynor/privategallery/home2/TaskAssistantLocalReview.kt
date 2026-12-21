package uk.co.traynor.privategallery.home2

import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore
import uk.co.traynor.privategallery.core.permissions.TaskAssistantDenialReview

/** Exact local owner-mediated integration read. The old conversational reader remains denied.
 * The independent witness stores exact scoped consent; a fresh owner-mediated read is still mandatory.
 */
internal class TaskAssistantLocalReview(
    private val space: SpaceContext,
    private val legacy: TaskAssistantDenialReview,
    private val foreground: () -> Boolean,
) : AutoCloseable {
    enum class State { LEGACY_DENY_REQUIRED, MIGRATION_REQUIRED, DENY, ASK, HOUR, ALWAYS, HOUR_EXPIRED, UNAVAILABLE }
    data class TaskSummary(val title: String, val due: String?, val completed: Boolean) {
        override fun toString() = "TaskLocalSummary(redacted)"
    }
    class Result internal constructor(internal val owner: Any, internal val epoch: Long,
                                      internal val token: NovaTaskExactReadGate.Token, internal val permissionState: State, val rows: List<TaskSummary>) {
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
                NovaTaskLocalDurableConsent.Status.HOUR_ALLOWED -> State.HOUR
                NovaTaskLocalDurableConsent.Status.ALWAYS_ALLOWED -> State.ALWAYS
                NovaTaskLocalDurableConsent.Status.HOUR_EXPIRED -> State.HOUR_EXPIRED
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
    fun revoke(explicit: Boolean, actionCurrent: () -> Boolean): Boolean {
        offMain()
        retireView()
        val prior = state()
        if (prior !in setOf(State.ASK, State.HOUR, State.ALWAYS, State.HOUR_EXPIRED)) return false
        return change(prior, false, explicit, actionCurrent)
    }

    /** A duration must be explicitly selected from verified Ask. No provider dispatch is granted. */
    fun grantDuration(mode: NovaTaskLocalDurableConsent.Mode, explicit: Boolean, actionCurrent: () -> Boolean): Boolean {
        offMain()
        retireView()
        val operationEpoch = epoch.get()
        val target = when (mode) {
            NovaTaskLocalDurableConsent.Mode.HOUR -> State.HOUR
            NovaTaskLocalDurableConsent.Mode.ALWAYS -> State.ALWAYS
            else -> return false
        }
        if (!explicit || !current() || !actionCurrent() || state() != State.ASK) return false
        return runCatching {
            val scope = binding() ?: return@runCatching false
            fun live() = epoch.get() == operationEpoch && current() && actionCurrent() && binding() == scope &&
                legacy.status() == CapabilityDenialStore.Status.RECORDED_DENY
            witness().grant(scope, mode, true, ::live) && live() && state() == target
        }.getOrDefault(false)
    }

    fun returnDurationToAsk(explicit: Boolean, actionCurrent: () -> Boolean): Boolean {
        offMain()
        retireView()
        val operationEpoch = epoch.get()
        if (!explicit || !current() || !actionCurrent() || state() !in setOf(State.HOUR, State.ALWAYS, State.HOUR_EXPIRED)) return false
        return runCatching {
            val scope = binding() ?: return@runCatching false
            fun live() = epoch.get() == operationEpoch && current() && actionCurrent() && binding() == scope &&
                legacy.status() == CapabilityDenialStore.Status.RECORDED_DENY
            witness().clearDurationToAsk(scope, true, ::live) && live() && state() == State.ASK
        }.getOrDefault(false)
    }

    /** Invoked only after the exact title is displayed and the owner clicks Allow this time.
     * The result is not an IntelligenceExchange, never enters history or a provider payload.
     */
    fun captureReadEpoch(): Long = epoch.get()

    fun readExact(title: String, explicit: Boolean, operationEpoch: Long, actionCurrent: () -> Boolean): Result? =
        read(title, explicit, operationEpoch, State.ASK, actionCurrent)

    /** Active grant removes the repeated permission prompt, not the owner/title/read action. */
    fun readGranted(title: String, explicit: Boolean, operationEpoch: Long, actionCurrent: () -> Boolean): Result? {
        offMain()
        val granted = state()
        if (granted != State.HOUR && granted != State.ALWAYS) return null
        return read(title, explicit, operationEpoch, granted, actionCurrent)
    }

    private fun read(title: String, explicit: Boolean, operationEpoch: Long, permission: State,
                     actionCurrent: () -> Boolean): Result? {
        offMain()
        fun owner() = current() && actionCurrent() && epoch.get() == operationEpoch
        if (!explicit || !owner() || state() != permission) return null
        val token = gate.issue(title, SystemClock.elapsedRealtime(), owner(), true, true) ?: return null
        if (!gate.claim(token, title, SystemClock.elapsedRealtime(), owner(), state() == permission)) return null
        return runCatching {
            fun reading() = gate.reading(token, SystemClock.elapsedRealtime(), owner(), true)
            check(reading() && state() == permission)
            check(reading())
            val matches = NovaTaskLibrary(space).read().tasks.asSequence()
                .filter { check(reading()); it.title == title }.take(4)
                .map { check(reading()); TaskSummary(it.title, it.due?.toString(), it.completed) }.toList()
            check(gate.finish(token, SystemClock.elapsedRealtime(), owner(), state() == permission))
            Result(route, operationEpoch, token, permission, matches)
        }.getOrElse { if (epoch.get() == operationEpoch) retireView(); null }
    }

    fun resultCurrent(result: Result): Boolean {
        offMain()
        fun owner() = result.owner === route && result.epoch == epoch.get() && current()
        if (!gate.displayed(result.token, SystemClock.elapsedRealtime(), owner(), true)) return false
        return gate.displayed(result.token, SystemClock.elapsedRealtime(), owner(), state() == result.permissionState)
    }

    /** Immediate in-memory retirement for hide, pause, revoke, lock and disposal. */
    fun retireView() { epoch.incrementAndGet(); gate.revoke() }
    override fun close() { attached.set(false); retireView() }
}
