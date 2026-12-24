package uk.co.traynor.privategallery.launcher

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.concurrent.CancellationException
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianActionPolicy
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianPolicy
import uk.co.traynor.privategallery.core.guardian.GuardianTagEvidencePolicy

/** An inline second tap explicitly approves this one action. Nothing is remembered across rows or sessions. */
@Composable
internal fun GuardianAdaptiveActionUi(
    recommendation: AdaptiveGuardianPolicy.Recommendation,
    allowed: () -> Boolean,
    dispatch: suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action) -> String?,
) = GuardianAdaptiveActionUi(recommendation, allowed, null, dispatch)

@Composable
private fun GuardianAdaptiveActionUi(
    recommendation: AdaptiveGuardianPolicy.Recommendation,
    allowed: () -> Boolean,
    onDismiss: (() -> Unit)?,
    dispatch: suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action) -> String?,
) {
    val coroutine = rememberCoroutineScope()
    val baseAction = if (recommendation.scope() == AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY)
        AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE
    else AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS
    val pauseMinutes = AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(recommendation)
    var confirmation by remember(recommendation) { mutableStateOf<AdaptiveGuardianActionPolicy.Action?>(null) }
    var pending by remember(recommendation) { mutableStateOf(false) }
    var result by remember(recommendation) { mutableStateOf<String?>(null) }
    val label = if (baseAction == AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE)
        "Review message cooldown" else "Review Sanctuary controls"
    val action = confirmation
    if (action == null) {
        TextButton(onClick = { if (allowed()) confirmation = baseAction }, enabled = !pending,
            modifier = Modifier.testTag("guardian-adaptive-review")) { Text(label) }
        if (pauseMinutes > 0) TextButton(enabled = !pending, onClick = {
            if (allowed()) confirmation = AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS
        }, modifier = Modifier.testTag("guardian-adaptive-pause-main")) { Text("Review pausing Main in What’s Up") }
        if (onDismiss != null) TextButton(enabled = !pending, onClick = { if (allowed()) onDismiss() },
            modifier = Modifier.testTag("guardian-adaptive-dismiss")) { Text("Dismiss suggestion") }
    } else {
        val explanation = when (action) {
            AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE ->
                "Allow one cooldown for only this captured message, up to ${recommendation.minutes()} minutes. Existing holds cannot be changed."
            AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS ->
                "Open authenticated NovaOS to review Sanctuary manually. No app is blocked and no session is started; current presets may affect other apps."
            AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS ->
                "Pause verified personal Main WhatsApp rows in What’s Up now for up to $pauseMinutes minutes. Friends, original WhatsApp, Android notifications, DND, and existing Guardian holds stay unchanged. Cancel from What’s Up; no automatic extension."
        }
        Text(explanation, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { confirmation = null }) { Text("Cancel") }
            OutlinedButton(onClick = {
                confirmation = null
                val permit = AdaptiveGuardianActionPolicy.approve(recommendation, action, true, allowed(),
                    SystemClock.elapsedRealtime())
                if (permit == null) {
                    result = "Approval expired. Review again."
                } else {
                    pending = true
                    coroutine.launch {
                        try {
                            result = dispatch(permit, action)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            result = "The action could not be completed. Review it again."
                        } finally {
                            // Also retire approvals when the caller disappeared or threw before dispatch.
                            AdaptiveGuardianActionPolicy.retire(permit)
                            pending = false
                        }
                    }
                }
            }, modifier = Modifier.testTag("guardian-adaptive-allow-once")) {
                Text(when (action) {
                    AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE -> "Allow once"
                    AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS -> "Open NovaOS"
                    AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS -> "Pause once now"
                })
            }
        }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("guardian-adaptive-action-result")) }
}

/** Explicit presentation feedback, optionally saved by the encrypted owner-authorized caller. It never changes assessment or protection. */
@Composable
internal fun GuardianAdaptiveRecommendationCard(
    recommendation: AdaptiveGuardianPolicy.Recommendation,
    allowed: () -> Boolean,
    priorMessageProtection: Boolean = false,
    activeMessageCooldown: Boolean = false,
    savedDismissal: Boolean = false,
    persistDismissal: (suspend (Boolean) -> Boolean)? = null,
    dispatch: (suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action) -> String?)?,
) {
    val coroutine = rememberCoroutineScope()
    val latestAllowed by rememberUpdatedState(allowed)
    val latestRecommendation by rememberUpdatedState(recommendation)
    val latestPersist by rememberUpdatedState(persistDismissal)
    var dismissed by remember(recommendation, savedDismissal) { mutableStateOf(savedDismissal) }
    var saving by remember(recommendation) { mutableStateOf(false) }
    var failed by remember(recommendation) { mutableStateOf(false) }
    fun update(value: Boolean) {
        if (!latestAllowed() || saving || latestRecommendation != recommendation) return
        val persist = latestPersist
        if (persist == null) { dismissed = value; return }
        saving = true
        failed = false
        coroutine.launch {
            try {
                if (!latestAllowed() || latestRecommendation != recommendation) return@launch
                val saved = persist(value)
                if (latestAllowed() && latestRecommendation == recommendation) {
                    if (saved) dismissed = value else failed = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (latestAllowed() && latestRecommendation == recommendation) failed = true
            } finally { saving = false }
        }
    }
    if (failed) Text("Could not save this suggestion choice. Review it again.",
        style = MaterialTheme.typography.bodySmall)
    if (dismissed) {
        Text(if (persistDismissal != null)
            "Suggestion dismissed for this message. Protection and automatic settings are unchanged."
            else "Suggestion dismissed for this view. Protection and automatic settings are unchanged.",
            style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = !saving, onClick = { update(false) },
            modifier = Modifier.testTag("guardian-adaptive-restore")) { Text("Show suggestion again") }
        return
    }
    if (recommendation.scope() == AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY &&
        (priorMessageProtection || activeMessageCooldown)) {
        Text(if (activeMessageCooldown) "This message already has a cooldown. Its timer will not be changed."
            else "This message already has a protection decision. Nova will not change it.",
            modifier = Modifier.testTag("whats-up-nova-recommendation-${recommendation.source().messageId()}"),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(enabled = !saving, onClick = { update(true) },
            modifier = Modifier.testTag("guardian-adaptive-dismiss")) { Text("Dismiss suggestion") }
        return
    }
    val scope = when (recommendation.scope()) {
        AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY -> "message cooldown"
        AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP -> "message cooldown and verified Main WhatsApp display pause"
        AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW -> "Adaptive Sanctuary review"
    }
    Text("Nova suggestion · Consider $scope for up to ${recommendation.minutes()} min. No changes applied.",
        modifier = Modifier.testTag("whats-up-nova-recommendation-${recommendation.source().messageId()}"),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (dispatch != null) {
        GuardianAdaptiveActionUi(recommendation, { allowed() && !saving }, onDismiss = { update(true) }, dispatch = dispatch)
    } else {
        TextButton(enabled = !saving, onClick = { update(true) },
            modifier = Modifier.testTag("guardian-adaptive-dismiss")) { Text("Dismiss suggestion") }
    }
}

/** Read-only evidence explanation; no text, source identifier, or confidence probability. */
@Composable
internal fun GuardianTagEvidenceUi(basis: GuardianTagEvidencePolicy.Basis) {
    var expanded by remember(basis) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("guardian-tag-evidence-toggle")) {
        Text(if (expanded) "Hide tag explanation" else "Why this tag?")
    }
    if (expanded) {
        Text(basis.description(), modifier = Modifier.testTag("guardian-tag-evidence-basis"),
            style = MaterialTheme.typography.bodySmall)
        Text("Local rule-based evidence, not a calibrated confidence score or guarantee of safety.",
            style = MaterialTheme.typography.bodySmall)
    }
}
