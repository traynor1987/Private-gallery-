package uk.co.traynor.privategallery.launcher

import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore

/** Opt-in only from the authenticated What's Up activity. No external app/DND control. */
@Composable
internal fun GuardianWhatsUpPauseControls(snapshot: GuardianWhatsUpPause.Snapshot?, showArm: Boolean,
    canReview: () -> Boolean) {
    val context = LocalContext.current
    val settings = rememberGuardianAdaptiveSettings()
    var remainingMillis by remember(snapshot) {
        mutableLongStateOf(snapshot?.let { (it.expires - SystemClock.elapsedRealtime()).coerceAtLeast(0L) } ?: 0L)
    }
    LaunchedEffect(snapshot) {
        val current = snapshot ?: return@LaunchedEffect
        while (true) {
            remainingMillis = (current.expires - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (remainingMillis == 0L) {
                // Reconcile elapsed expiry after deep sleep; never renew from the UI.
                GuardianWhatsUpPause.current(context)
                break
            }
            delay(minOf(1_000L, remainingMillis))
        }
    }
    GuardianPauseEndedReceipt(snapshot?.active == true, canReview())
    key(settings) {
        GuardianWhatsUpPauseConsent(snapshot, showArm, settings.enabled, settings.maximumMinutes.coerceAtMost(60),
            canArm = { canReview() && GuardianWhatsUpPause.canArm(context) },
            armOnce = { restrictLaunch, quietNotices ->
                GuardianWhatsUpPause.armReviewed(context, settings, restrictLaunch, quietNotices, canReview)
            },
            revoke = { if (snapshot != null) GuardianWhatsUpPause.revokeReviewed(context, snapshot, canReview) },
            remainingMillis = snapshot?.let { remainingMillis })
        if(snapshot==null&&showArm&&settings.enabled) GuardianAutomaticSanctuaryConsent(canReview,settings)
    }
}

/** A local authenticated-view receipt only: no text, counts, identifiers or persistent state. */
@Composable
internal fun GuardianPauseEndedReceipt(active: Boolean, authorized: Boolean) {
    var previouslyActive by remember { mutableStateOf(false) }
    var showEndedNotice by remember { mutableStateOf(false) }
    LaunchedEffect(active, authorized) {
        if (!authorized) {
            previouslyActive = false
            showEndedNotice = false
        } else if (active) {
            previouslyActive = true
            showEndedNotice = false
        } else if (previouslyActive) {
            previouslyActive = false
            showEndedNotice = true
        }
    }
    if (!showEndedNotice || !authorized || active) return
    GuardianPauseEndedNotice { showEndedNotice = false }
}

@Composable
private fun GuardianPauseEndedNotice(onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text("What’s Up pause ended. Existing Guardian holds and review requirements are unchanged. Review messages only when you want to.",
            modifier = Modifier.testTag("guardian-pause-ended-notice"), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onDismiss, modifier = Modifier.testTag("guardian-pause-ended-dismiss")) { Text("Dismiss") }
    }
}

@Composable
internal fun GuardianWhatsUpPauseConsent(snapshot: GuardianWhatsUpPause.Snapshot?, showArm: Boolean,
    enabled: Boolean, maximumMinutes: Int, canArm: () -> Boolean, armOnce: (Boolean, Boolean) -> Boolean,
    revoke: () -> Unit, remainingMillis: Long? = null) {
    var confirming by remember(snapshot, showArm, enabled, maximumMinutes) { mutableStateOf(false) }
    var restrictLaunch by remember(snapshot, confirming) { mutableStateOf(false) }
    var quietNotices by remember(snapshot, confirming) { mutableStateOf(false) }
    var failed by remember(snapshot) { mutableStateOf(false) }
    if (snapshot == null && (!showArm || !enabled)) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (snapshot != null) {
            Text(if (snapshot.active) "Verified Main WhatsApp rows paused in What’s Up"
                else if(snapshot.aiVerifiedSanctuary)"AI-verified Adaptive Sanctuary armed once for up to 4 hours"
                else if(snapshot.automaticSanctuary)"One automatic Self Care Sanctuary armed for up to 4 hours"
                else "One automatic What’s Up pause armed for up to 4 hours",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("guardian-whats-up-pause-status"))
            remainingMillis?.let { millis ->
                // Round up so the status does not claim expiry prior to the actual deadline.
                val remaining = millis.coerceAtLeast(0L)
                val minutes = remaining / 60_000L + if (remaining % 60_000L == 0L) 0 else 1
                Text(if (minutes == 0L) "Expired — checking permission"
                    else if (snapshot.active) "Pause remaining · $minutes min"
                    else "Permission remaining · $minutes min",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("guardian-whats-up-pause-remaining"))
            }
            if (snapshot.restrictNovaLaunch) Text(
                if (snapshot.active) "Personal Main WhatsApp launch paused in Nova Launcher"
                else "Includes the optional Nova Launcher Main WhatsApp launch pause",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("guardian-nova-main-launch-pause-status"))
            if (snapshot.quietNovaNotices) Text(
                if (snapshot.active) "New Main WhatsApp Nova alerts use a quiet generic notice"
                else "Includes the optional quiet generic Nova alert",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("guardian-quiet-nova-notices-status"))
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
                "Android notifications, DND and existing Guardian holds are unchanged. " +
                "Permission ends after 4 hours, cancellation, a manual Sanctuary start, notification listener disconnection or process restart.",
                style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Checkbox(checked = restrictLaunch, onCheckedChange = { restrictLaunch = it },
                    modifier = Modifier.testTag("guardian-nova-main-launch-opt-in"))
                Text("Also pause opening personal Main WhatsApp from Nova Launcher only; Android's other app-launch routes remain available.",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Checkbox(checked = quietNotices, onCheckedChange = { quietNotices = it },
                    modifier = Modifier.testTag("guardian-quiet-nova-notices-opt-in"))
                Text("Also use Nova's silent notification channel for new verified Main alerts, with no sender or message text. Existing alerts are unchanged. If the quiet channel is unavailable, Guardian keeps the original alert rather than bypassing its delivery checks.",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirming = false }) { Text("Cancel") }
                TextButton(onClick = {
                    val approvedLaunch = restrictLaunch
                    val approvedQuiet = quietNotices
                    confirming = false
                    failed = !canArm() || !armOnce(approvedLaunch, approvedQuiet)
                }, modifier = Modifier.testTag("guardian-whats-up-pause-confirm")) { Text("Arm once") }
            }
        }
        if (failed) Text("Could not arm. Verify current Guardian permission.", color = MaterialTheme.colorScheme.error)
    }
}



/** Separate full-launcher scope; never silently upgrades a Main-only grant. */
@Composable private fun GuardianAutomaticSanctuaryConsent(canReview:()->Boolean,
    settings:uk.co.traynor.privategallery.core.guardian.GuardianAdaptiveSettings){
    val context=LocalContext.current
    val store=remember(context){uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)}
    var reviewed by remember(settings){mutableStateOf<uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview?>(null)}
    var failed by remember{mutableStateOf(false)}
    val enabled=canReview()&&GuardianWhatsUpPause.canArm(context)
    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        if(reviewed==null){
            TextButton(enabled=enabled,onClick={if(canReview()&&GuardianWhatsUpPause.canArm(context)){
                reviewed=store.guardianSanctuaryReview();failed=false
            }}){Text("Arm automatic Self Care Sanctuary")}
        }else{
            val policy=checkNotNull(reviewed)
            val preset=policy.preset
            val launcher=policy.launcher
            Text("On a severe new verified Main WhatsApp assessment only, start one real Self Care Sanctuary for up to ${settings.maximumMinutes.coerceAtMost(60)} minutes. This is broader than the Main-only pause. Nova Launcher restrictions and normal Sanctuary exit protection apply. No device-wide DND, app-monitor overlay or screen pinning is started.",
                style=MaterialTheme.typography.bodySmall)
            Text("Preset Android apps: "+preset.androidApps.sorted().joinToString().ifEmpty{"None"}+"; Nova apps: "+preset.novaApps.sorted().joinToString().ifEmpty{"None"}+
                "; blocked Nova apps: "+preset.blockedNovaApps.sorted().joinToString().ifEmpty{"None"}+
                "; external apps "+(if(preset.allowExternalApps)"allowed subject to Sanctuary rules" else "not allowed"),
                style=MaterialTheme.typography.bodySmall)
            Text("Explicit launcher overrides: "+launcher.appRules.toSortedMap().entries.joinToString { (id,allowed)->id+(if(allowed)" (allow)" else " (block)") }.ifEmpty{"None"},style=MaterialTheme.typography.bodySmall)
            Text("Friends selection: "+(launcher.friendsWhatsApp?:"Not selected")+"; automatic Friends enrolment: "+ (if(launcher.autoEnrolFriends)"on" else "off"),style=MaterialTheme.typography.bodySmall)
            Text("Main WhatsApp is restricted. The existing Sanctuary Phone and approved Friends rules stay in force. Permission expires after four hours or cancellation; no automatic extension.",style=MaterialTheme.typography.bodySmall)
            Text("AI-verified option: use only new, saved, decisive automatic AI results from your existing consent. One potential threat or two distinct concerning messages in the same verified Main conversation can start one launcher-only session for ${settings.maximumMinutes.coerceAtMost(30)} minutes. Uncertain, reviewed, protected and incorrectly assessed messages never qualify. No extra request, DND, pinning, or automatic renewal. This arm is cancelled when the screen locks, the provider or consent changes, or Nova restarts. Requires current cloud analysis consent.", style=MaterialTheme.typography.bodySmall)
            TextButton(enabled=enabled,onClick={
                failed=!GuardianCaptureStore(context).armAiVerifiedSanctuary(settings,policy,canReview)
                reviewed=null
            }, modifier=Modifier.testTag("guardian-adaptive-ai-verify-confirm")){Text("Arm AI-verified Adaptive Sanctuary")}
            Row{
                TextButton(onClick={reviewed=null}){Text("Cancel")}
                TextButton(enabled=enabled,onClick={
                    failed=!GuardianWhatsUpPause.armSanctuaryReviewed(context,settings,policy,canReview)
                    reviewed=null
                }){Text("Confirm automatic Sanctuary")}
            }
        }
        if(failed)Text("Permission or Sanctuary policy changed. Review again.",color=MaterialTheme.colorScheme.error)
    }
}

