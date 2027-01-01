package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.novaos2.openNovaPrimaryPresentation

/** An opaque warning-only ticket, never message data or permission to start.
 * The private authenticated sheet requires a separate exact manual confirmation. */
internal fun openCompanionIncomingSanctuary(context: Context, token: String, allowed: () -> Boolean): Boolean {
    if (BuildConfig.NOVAOS_TEST_EDITION || !allowed()) return false
    val app = context.applicationContext
    return openNovaPrimaryPresentation(context) { space, close, authorized ->
        CompanionIncomingSanctuaryReview(app, space, token, authorized, close)
    }
}

private data class CooldownReview(val sourceId: String, val profile: GuardianSanctuaryReview, val days: Int, val reviewedAt: Long)

@Composable
private fun CompanionIncomingSanctuaryReview(app: Context, space: SpaceContext, token: String,
    authorized: () -> Boolean, close: () -> Unit) {
    val liveAuthorized by rememberUpdatedState(authorized)
    val liveClose by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    var retired by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<CooldownReview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("Checking the current saved warning…") }
    var minutes by remember { mutableIntStateOf(5) }
    fun current(): Boolean = !retired && runCatching {
        liveAuthorized() && space.spaceId == "primary" && companionOwnerReviewAllowed(space) &&
            CompanionIncomingSignal.allowed(app)
    }.getOrDefault(false)
    fun retire() {
        if (!retired) { retired = true; review = null; liveClose() }
    }
    fun exactWarning(id: String, days: Int): Boolean = current() &&
        GuardianCapture.retention(app) == days &&
        GuardianCaptureStore(app).companionIncomingProactiveAnalysis(id, days, guardianInboxClock(app),
            allowed = ::current)?.warning == true
    fun currentReview(value: CooldownReview) = current() &&
        SystemClock.elapsedRealtime() - value.reviewedAt in 0L until 120_000L &&
        GuardianCapture.retention(app) == value.days
    LaunchedEffect(space, token) {
        val id = CompanionIncomingSignal.claimSanctuaryReview(app, token, current())
        val days = GuardianCapture.retention(app)
        val admitted = id?.let { withContext(Dispatchers.IO) { runCatching {
            if (!exactWarning(it, days)) null else CooldownReview(it,
                SanctuaryStore.get(app).guardianSanctuaryReview(), days, SystemClock.elapsedRealtime())
        }.getOrNull() } }
        if (!current()) { retire(); return@LaunchedEffect }
        review = admitted
        if (admitted == null) notice = "This warning is no longer eligible. Nothing changed."
        while (current()) {
            delay(250)
            val value = review
            if (!busy && value != null && !currentReview(value)) {
                review = null
                notice = "Review expired. Open a fresh warning to review again."
            }
        }
        retire()
    }
    BackHandler { retire() }
    if (!current()) return
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Review Sanctuary cooldown", style = MaterialTheme.typography.titleLarge)
        Text("Authenticated Nova Space · Owner choice, not an AI action", style = MaterialTheme.typography.labelMedium)
        val value = review
        if (value == null) {
            Text(notice)
        } else {
            Text("Take a short break using the reviewed Self Care launcher profile. No message content is displayed here or sent to a provider.")
            Text("Choose duration", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = minutes == 5, enabled = !busy, onClick = { minutes = 5 }, label = { Text("5 minutes") })
                FilterChip(selected = minutes == 15, enabled = !busy, onClick = { minutes = 15 }, label = { Text("15 minutes") })
            }
            val profile = value.profile.preset
            Text("Reviewed profile", style = MaterialTheme.typography.titleSmall)
            Text("Allowed Android apps on Nova Home: " + profile.androidApps.sorted().joinToString().ifEmpty { "None" })
            Text("External app access on Nova Home: " + (if (profile.allowExternalApps) "allowed by profile" else "restricted by profile"))
            Text("Allowed Nova apps: " + profile.novaApps.sorted().joinToString().ifEmpty { "None" })
            Text("Blocked Nova apps: " + profile.blockedNovaApps.sorted().joinToString().ifEmpty { "None" })
            Text("Only Nova launcher restrictions apply. What's Up destinations pause through the existing Sanctuary policy. Android Do Not Disturb, screen pinning and background App Guardian stay off. Phone and recovery controls remain available. No message is held, revealed or marked read by starting.")
            Button(enabled = !busy && currentReview(value), modifier = Modifier.fillMaxWidth().testTag("companion-start-reviewed-sanctuary"),
                onClick = {
                    if (!busy && currentReview(value)) {
                        busy = true
                        val selected = minutes
                        scope.launch {
                            val started = withContext(Dispatchers.IO) {
                                val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                                runCatching {
                                    GuardianCaptureStore(app).startCompanionReviewedCooldown(value.sourceId, value.days,
                                        value.profile, selected) { job?.isActive == true && currentReview(value) }
                                }.getOrDefault(false)
                            }
                            busy = false
                            if (started) retire()
                            else { review = null; notice = "The warning, profile or access changed. No cooldown was started." }
                        }
                    }
                }) { Text("Start $minutes-minute Sanctuary") }
        }
        TextButton(onClick = ::retire) { Text("Cancel") }
    }
}
