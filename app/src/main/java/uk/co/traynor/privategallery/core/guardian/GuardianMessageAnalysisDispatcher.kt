package uk.co.traynor.privategallery.core.guardian

import java.util.UUID
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisClient
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.CloudFailure

internal enum class ScopedMessageDispatchOutcome { NOT_ELIGIBLE, UNAVAILABLE, UNCONFIRMED, SAVED }
internal data class ScopedMessageDispatchResult(val outcome: ScopedMessageDispatchOutcome, val explanation: String? = null, val pauseForProvider: Boolean = false)

/** Explicitly scoped, single-capture dispatcher; not a scheduler or a consent grant.
 * The caller must supply a live owner-authorisation check and current provider/configuration
 * read. The store independently requires the exact persisted consent scope and source.
 * An uncertain durable receipt remains spent, even on cancellation or process death. */
internal class GuardianMessageAnalysisDispatcher(
    private val store: GuardianCaptureStore,
    private val client: AutomaticMessageAnalysisClient = AutomaticMessageAnalysisClient(),
) {
    fun dispatch(
        scope: AutomaticMessageAnalysisScope,
        conversationId: String,
        captureId: String,
        days: Int,
        clock: () -> GuardianInboxClock,
        ownerAuthorized: () -> Boolean,
        currentConnection: () -> Pair<NovaBrainConfiguration, AssistantProviderChoice>?,
        ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = true,
    ): ScopedMessageDispatchOutcome = dispatchDetailed(scope, conversationId, captureId, days, clock, ownerAuthorized, currentConnection, ownerHistoryProtected, automaticFutureOnly).outcome


    fun dispatchDetailed(
        scope: AutomaticMessageAnalysisScope,
        conversationId: String,
        captureId: String,
        days: Int,
        clock: () -> GuardianInboxClock,
        ownerAuthorized: () -> Boolean,
        currentConnection: () -> Pair<NovaBrainConfiguration, AssistantProviderChoice>?,
        ownerHistoryProtected: Boolean = false,
        automaticFutureOnly: Boolean = true,
    ): ScopedMessageDispatchResult {
        var attemptedReservation = false
        return try {
            if (!ownerAuthorized()) return ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.NOT_ELIGIBLE)
            val (configuration, choice) = currentConnection() ?: return ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.NOT_ELIGIBLE)
            fun authorized() = ownerAuthorized() && currentConnection() == (configuration to choice)
            val requestId = UUID.randomUUID().toString()
            val message = store.messageAnalysisBody(scope, choice, conversationId, captureId,
                requestId, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly) ?: return ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.NOT_ELIGIBLE)
            val previous = store.messageAnalysisContext(scope, choice, conversationId, captureId, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly) ?: return ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.NOT_ELIGIBLE)
            fun permitted() = store.messageAnalysisBody(scope, choice, conversationId, captureId,
                requestId, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly) == message &&
                store.messageAnalysisContext(scope, choice, conversationId, captureId, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly) == previous
            val reply = client.analyze(configuration, choice, scope, conversationId, message, requestId,
                permission = ::permitted, reserve = { amount ->
                    // If the archive write itself throws, its durable outcome may be unknown.
                    attemptedReservation = true
                    val reserved = store.reserveMessageAnalysis(scope, choice, conversationId, captureId,
                        message, requestId, amount, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly)
                    attemptedReservation = reserved
                    reserved
                }, context = previous)
            if (store.completeMessageAnalysis(scope, choice, conversationId, captureId, message,
                    requestId, reply, days, clock(), ::authorized, ownerHistoryProtected, automaticFutureOnly)) ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.SAVED)
            else ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.UNCONFIRMED, "The analysis could not be saved; its reservation remains held.", true)
        } catch (error: CloudTeacherException) {
            ScopedMessageDispatchResult(if (attemptedReservation) ScopedMessageDispatchOutcome.UNCONFIRMED else ScopedMessageDispatchOutcome.UNAVAILABLE, error.failure.userMessage, error.failure !in setOf(CloudFailure.UNKNOWN_OUTCOME, CloudFailure.INVALID_RESPONSE))
        } catch (_: Exception) {
            ScopedMessageDispatchResult(if (attemptedReservation) ScopedMessageDispatchOutcome.UNCONFIRMED else ScopedMessageDispatchOutcome.UNAVAILABLE, "Analysis could not be verified. No claimed capture will be resubmitted.", true)
        }
    }
}
