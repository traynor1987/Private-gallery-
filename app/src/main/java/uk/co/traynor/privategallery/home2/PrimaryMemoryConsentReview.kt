package uk.co.traynor.privategallery.home2

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import uk.co.traynor.privategallery.core.home2.SpaceContext

/**
 * Authenticated Primary-only consent information, not an activation flow.
 * No storage adapter, consent token, credential, personal record or transport is used.
 */
@Composable
internal fun PrimaryMemoryConsentReview(space: SpaceContext) {
    if (space.spaceId != "primary") return
    var live by remember(space) { mutableStateOf(space.current()) }
    var review by remember(space) { mutableStateOf(false) }
    DisposableEffect(space) {
        val main = Handler(Looper.getMainLooper())
        val retirement = space.onRetire { main.post { live = false; review = false } }
        onDispose { retirement.close() }
    }
    if (!live || !space.current()) return
    OutlinedButton(
        onClick = { if (space.current()) review = true },
        modifier = Modifier.fillMaxWidth().testTag("primary-memory-review"),
    ) { Text("Review Nova memory (unavailable)") }
    if (review && space.current()) {
        PanicHomeDialog(onDismissRequest = { review = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
            Surface(shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().testTag("primary-memory-review-dialog")) {
                Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Nova memory consent review", style = MaterialTheme.typography.titleLarge)
                    Text("Memory sync is off and unavailable. This review does not grant or store consent.")
                    Text("Eligible in a future approved flow: only individually selected preferences, tasks and conversation summaries.")
                    Text("Never included: Hidden Space, raw messages, media, health or journal records, credentials or automatic conversation history.")
                    Text("Before opt-in is available, authenticated identity, durable consent and rollback protection, a verified encrypted server connection, and review of deletion and retention must be ready.")
                    Text("Nothing is read or sent by opening or closing this review.")
                    TextButton(onClick = { review = false }, modifier = Modifier.testTag("primary-memory-review-close")) {
                        Text("Close review")
                    }
                }
            }
        }
    }
}
