package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore

/** Display-only classification. It cannot make a previously protected capture readable,
 * and no model prediction is treated as a verified safety label or owner decision. */
internal fun ScopedMessageAdvisory.concern(): ConversationEvidenceKind = conversationEvidence().kind

@Composable
internal fun conversationEvidenceColor(kind: ConversationEvidenceKind): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    return when (kind) {
        ConversationEvidenceKind.EMPATHETIC -> if (dark) Color(0xFF89EFC0) else Color(0xFF086647)
        ConversationEvidenceKind.CAUTION -> if (dark) Color(0xFFFFBB75) else Color(0xFF975000)
        ConversationEvidenceKind.HARMFUL -> if (dark) Color(0xFFFFB4AB) else Color(0xFF9B2924)
        else -> colors.onSurfaceVariant
    }
}

internal fun ScopedMessageAdvisory.intentTags(): List<String> = intents.sorted().mapNotNull {
    when (it) {
        "SHOPPING" -> "#shopping"
        "REMINDER" -> "#reminder"
        "PLANNING" -> "#planning"
        "SHARED_LINK" -> "#sharedLink"
        "QUESTION" -> "#question"
        "GREETING" -> "#greeting"
        else -> null
    }
}

internal fun ScopedMessageAdvisory.patternTags(): List<String> = lesson.patterns.sorted().mapNotNull {
    when (it) {
        "GASLIGHTING" -> "#possibleGaslighting"
        "EMOTIONAL_PRESSURE" -> "#possibleEmotionalPressure"
        "GUILT" -> "#possibleGuilt"
        "REPEATED_DEMAND" -> "#possibleRepeatedDemand"
        "BLAME_SHIFTING" -> "#possibleBlameShifting"
        "PASSIVE_AGGRESSION" -> "#possiblePassiveAggression"
        "COERCION" -> "#possibleCoercion"
        "BOUNDARY_PRESSURE" -> "#possibleBoundaryPressure"
        "THREAT" -> "#possibleThreat"
        "INSULT" -> "#possibleInsult"
        "REPEATED_CONTACT" -> "#possibleRepeatedContact"
        else -> null
    }
}

/** A bounded ephemeral cache scoped to the exact authenticated visible selection.
 * The loader independently checks current scope/consent, archive and reader authorization.
 * No result is written by presentation, no network request and no billing operation occurs. */
@Composable
internal fun rememberScopedMessageAdvisories(
    ids: Set<String>,
    sourceKey: Any?,
    enabled: Boolean,
    allowed: () -> Boolean,
    load: (suspend (Set<String>, () -> Boolean) -> Map<String, ScopedMessageAdvisory>)?,
): Map<String, ScopedMessageAdvisory> {
    val liveAllowed by rememberUpdatedState(allowed)
    val liveLoad by rememberUpdatedState(load)
    val archiveRevision by GuardianCaptureStore.archiveChanges.collectAsState()
    var results by remember(ids, sourceKey, enabled, archiveRevision) { mutableStateOf(emptyMap<String, ScopedMessageAdvisory>()) }
    LaunchedEffect(ids, sourceKey, enabled, archiveRevision, load != null) {
        if (!enabled || ids.isEmpty() || liveLoad == null) {
            results = emptyMap()
            return@LaunchedEffect
        }
        while (true) {
            if (!liveAllowed()) {
                results = emptyMap()
                delay(250)
                continue
            }
            val fresh = try {
                liveLoad?.invoke(ids) { liveAllowed() }.orEmpty().filterKeys { it in ids }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { emptyMap() }
            results = fresh.takeIf { liveAllowed() }.orEmpty()
            delay(2_500)
        }
    }
    // Do not read the effect's rememberUpdatedState callback during composition:
    // a freshly created callback can invalidate the reader on every recomposition.
    // The current render already has the exact authorization closure; the effect
    // separately uses the latest callback for any asynchronous result.
    return if (enabled && load != null && allowed()) results else emptyMap()
}

/** Aggregate-only meter reader. Independent of chat mode and scoped to a complete,
 * authenticated conversation. Null remains distinct from a verified empty result.
 * Retry a temporarily unavailable reader at most twice; an archive revision or a
 * later authenticated visit is required to start a new attempt. No model calls. */
@Composable
internal fun rememberConversationMeterEvidence(
    ids: Set<String>,
    sourceKey: Any?,
    enabled: Boolean,
    allowed: () -> Boolean,
    load: (suspend (Set<String>, () -> Boolean) -> Map<String, ConversationMessageEvidence>?)?,
): Map<String, ConversationMessageEvidence>? {
    val liveAllowed by rememberUpdatedState(allowed)
    val liveIds by rememberUpdatedState(ids)
    val liveSource by rememberUpdatedState(sourceKey)
    val liveEnabled by rememberUpdatedState(enabled)
    val liveLoad by rememberUpdatedState(load)
    val archiveRevision by GuardianCaptureStore.archiveChanges.collectAsState()
    val ledgerRevision by GuardianCaptureStore.knowledgeChanges.collectAsState()
    val revision = archiveRevision to ledgerRevision
    val liveRevision by rememberUpdatedState(revision)
    var results by remember(ids, sourceKey, enabled, revision) {
        mutableStateOf<Map<String, ConversationMessageEvidence>?>(null)
    }
    LaunchedEffect(ids, sourceKey, enabled, revision, load != null) {
        if (!enabled || ids.isEmpty() || liveLoad == null) return@LaunchedEffect
        fun current() = liveEnabled && liveAllowed() && liveIds == ids &&
            liveSource == sourceKey && liveRevision == revision
        for (attempt in 0..2) {
            if (!current()) return@LaunchedEffect
            val fresh = try {
                liveLoad?.invoke(ids, ::current)?.filterKeys { it in ids }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { null }
            if (!current()) return@LaunchedEffect
            if (fresh != null) {
                results = fresh
                return@LaunchedEffect
            }
            if (attempt < 2) delay(if (attempt == 0) 300L else 1_200L)
        }
    }
    return results.takeIf { enabled && allowed() && load != null }
}

@Composable
internal fun ScopedMessageAdvisoryCard(advisory: ScopedMessageAdvisory, showSummary: Boolean = true) {
    val concern = advisory.concern()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("nova-message-advisory"),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val evidenceColor = conversationEvidenceColor(concern)
        Text("Nova AI · ${concern.label}", Modifier.clip(RoundedCornerShape(6.dp))
            .background(evidenceColor.copy(alpha = .12f)).padding(horizontal = 5.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = evidenceColor)
        if (advisory.restored) Text("Restored saved AI analysis · no new request",
            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        val patterns = advisory.patternTags()
        if (patterns.isNotEmpty()) Text(patterns.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = evidenceColor)
        val intents = advisory.intentTags()
        if (intents.isNotEmpty()) Text(intents.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = colors.primary)
        if (showSummary) {
            Text(advisory.lesson.summary, style = MaterialTheme.typography.bodySmall)
            Text("AI prediction · may be wrong. Guardian protection is unchanged.",
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

