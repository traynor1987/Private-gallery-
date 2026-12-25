package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.*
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
internal enum class ScopedAdvisoryConcern { LOWER, CAUTION, HIGH, UNKNOWN }

internal fun ScopedMessageAdvisory.concern(): ScopedAdvisoryConcern = when {
    // Uncertainty alone is not evidence of hostility. Keep it visually neutral.
    lesson.uncertainty == "HIGH" && patternTags().isEmpty() -> ScopedAdvisoryConcern.UNKNOWN
    lesson.assessment == "LOW_RISK" -> ScopedAdvisoryConcern.LOWER
    lesson.assessment == "UPSETTING" && patternTags().isNotEmpty() -> ScopedAdvisoryConcern.HIGH
    patternTags().isNotEmpty() -> ScopedAdvisoryConcern.CAUTION
    else -> ScopedAdvisoryConcern.UNKNOWN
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

internal fun ScopedMessageAdvisory.patternTags(): List<String> = if (lesson.assessment == "LOW_RISK") emptyList() else lesson.patterns.sorted().mapNotNull {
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

@Composable
internal fun ScopedMessageAdvisoryCard(advisory: ScopedMessageAdvisory, showSummary: Boolean = true) {
    val concern = advisory.concern()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("nova-message-advisory"),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(when (concern) {
            ScopedAdvisoryConcern.HIGH -> "Nova AI · Potentially upsetting"
            ScopedAdvisoryConcern.CAUTION -> "Nova AI · Caution"
            ScopedAdvisoryConcern.LOWER -> "Nova AI · Lower concern"
            ScopedAdvisoryConcern.UNKNOWN -> "Nova AI · Insufficient evidence"
        }, style = MaterialTheme.typography.labelMedium, color = when (concern) {
            ScopedAdvisoryConcern.HIGH -> colors.error
            ScopedAdvisoryConcern.CAUTION -> colors.tertiary
            ScopedAdvisoryConcern.LOWER -> colors.primary
            ScopedAdvisoryConcern.UNKNOWN -> colors.onSurfaceVariant
        })
        if (advisory.restored) Text("Restored saved AI analysis · no new request",
            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        val patterns = advisory.patternTags()
        if (patterns.isNotEmpty()) Text(patterns.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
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

