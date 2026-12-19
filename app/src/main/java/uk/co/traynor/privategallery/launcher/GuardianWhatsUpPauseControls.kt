package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause

/** Opt-in only from the authenticated What's Up activity. No external app/DND control. */
@Composable
internal fun GuardianWhatsUpPauseControls(snapshot: GuardianWhatsUpPause.Snapshot?, showArm: Boolean,
    canReview: () -> Boolean) {
    val context = LocalContext.current
    val settings = rememberGuardianAdaptiveSettings()
    GuardianWhatsUpPauseConsent(snapshot, showArm, settings.enabled, settings.maximumMinutes.coerceAtMost(60),
        canArm = { canReview() && GuardianWhatsUpPause.canArm(context) },
        armOnce = { canReview() && GuardianWhatsUpPause.arm(context, true) },
        revoke = { if (canReview()) GuardianWhatsUpPause.revoke() })
}

@Composable
internal fun GuardianWhatsUpPauseConsent(snapshot: GuardianWhatsUpPause.Snapshot?, showArm: Boolean,
    enabled: Boolean, maximumMinutes: Int, canArm: () -> Boolean, armOnce: () -> Boolean, revoke: () -> Unit) {
    var confirming by remember(snapshot, showArm, enabled, maximumMinutes) { mutableStateOf(false) }
    var failed by remember(snapshot) { mutableStateOf(false) }
    if (snapshot == null && (!showArm || !enabled)) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (snapshot != null) {
            Text(if (snapshot.active) "Verified Main WhatsApp rows paused in What’s Up"
                else "One automatic What’s Up pause armed for up to 4 hours",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("guardian-whats-up-pause-status"))
            TextButton(onClick = revoke,
                modifier = Modifier.testTag("guardian-whats-up-pause-cancel")) { Text("Cancel pause / disarm") }
        } else if (!confirming) {
            TextButton(onClick = { if (canArm()) confirming = true },
                enabled = canArm(), modifier = Modifier.testTag("guardian-whats-up-pause-arm")) {
                Text("Arm one automatic What’s Up pause")
            }
        } else {
            Text("On a new high-concern Main WhatsApp message, hide verified Main rows in What’s Up once, for up to " +
                maximumMinutes + " minutes. Friends messages, original WhatsApp, " +
                "notifications, DND and existing Guardian holds are unchanged. Permission ends after 4 hours, cancellation or process restart.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirming = false }) { Text("Cancel") }
                TextButton(onClick = {
                    confirming = false
                    failed = !canArm() || !armOnce()
                }, modifier = Modifier.testTag("guardian-whats-up-pause-confirm")) { Text("Arm once") }
            }
        }
        if (failed) Text("Could not arm. Verify current Guardian permission.", color = MaterialTheme.colorScheme.error)
    }
}
