package uk.co.traynor.privategallery.core.guardian

import java.util.UUID
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisClient
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration

internal enum class ScopedMessageDispatchOutcome { NOT_ELIGIBLE, UNAVAILABLE, UNCONFIRMED, SAVED }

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
    ): ScopedMessageDispatchOutcome {
        var attemptedReservation = false
        return try {
            if (!ownerAuthorized()) return ScopedMessageDispatchOutcome.NOT_ELIGIBLE
            val (configuration, choice) = currentConnection() ?: return ScopedMessageDispatchOutcome.NOT_ELIGIBLE
            fun authorized() = ownerAuthorized() && currentConnection() == (configuration to choice)
            val requestId = UUID.randomUUID().toString()
            val message = store.messageAnalysisBody(scope, choice, conversationId, captureId,
                requestId, days, clock(), ::authorized, ownerHistoryProtected) ?: return ScopedMessageDispatchOutcome.NOT_ELIGIBLE
            fun permitted() = store.messageAnalysisBody(scope, choice, conversationId, captureId,
                requestId, days, clock(), ::authorized, ownerHistoryProtected) == message
            val reply = client.analyze(configuration, choice, scope, conversationId, message, requestId,
                permission = ::permitted, reserve = { amount ->
                    // If the archive write itself throws, its durable outcome may be unknown.
                    attemptedReservation = true
                    store.reserveMessageAnalysis(scope, choice, conversationId, captureId,
                        message, requestId, amount, days, clock(), ::authorized, ownerHistoryProtected)
                })
            if (store.completeMessageAnalysis(scope, choice, conversationId, captureId, message,
                    requestId, reply, days, clock(), ::authorized, ownerHistoryProtected)) ScopedMessageDispatchOutcome.SAVED
            else ScopedMessageDispatchOutcome.UNCONFIRMED
        } catch (_: Exception) {
            if (attemptedReservation) ScopedMessageDispatchOutcome.UNCONFIRMED
            else ScopedMessageDispatchOutcome.UNAVAILABLE
        }
    }
}
