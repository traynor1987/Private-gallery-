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

/** An inline second tap explicitly approves this one action. Nothing is remembered across rows or sessions. */
@Composable
internal fun GuardianAdaptiveActionUi(
    recommendation: AdaptiveGuardianPolicy.Recommendation,
    allowed: () -> Boolean,
    dispatch: suspend (AdaptiveGuardianActionPolicy.Permit, AdaptiveGuardianActionPolicy.Action) -> String?,
) {
    val coroutine = rememberCoroutineScope()
    val action = if (recommendation.scope() == AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY)
        AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE
    else AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS
    var confirming by remember(recommendation) { mutableStateOf(false) }
    var pending by remember(recommendation) { mutableStateOf(false) }
    var result by remember(recommendation) { mutableStateOf<String?>(null) }
    val label = if (action == AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE)
        "Review message cooldown" else "Review Sanctuary controls"
    if (!confirming) {
        TextButton(onClick = { if (allowed()) confirming = true }, enabled = !pending,
            modifier = Modifier.testTag("guardian-adaptive-review")) { Text(label) }
    } else {
        val explanation = if (action == AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE)
            "Allow one cooldown for only this captured message, up to ${recommendation.minutes()} minutes. Existing holds cannot be changed."
        else "Open authenticated NovaOS to review Sanctuary manually. No app is blocked and no session is started; current presets may affect other apps."
        Text(explanation, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { confirming = false }) { Text("Cancel") }
            OutlinedButton(onClick = {
                confirming = false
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
                Text(if (action == AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE)
                    "Allow once" else "Open NovaOS")
            }
        }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("guardian-adaptive-action-result")) }
}
