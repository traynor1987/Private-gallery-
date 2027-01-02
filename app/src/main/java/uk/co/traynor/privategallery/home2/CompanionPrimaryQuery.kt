package uk.co.traynor.privategallery.home2

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionLocalData
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntent
import uk.co.traynor.privategallery.core.companion.CompanionLocalQuery
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.openNovaPrimaryPresentation

/** Protected results never return to the launcher transcript or provider request.
 * The existing one-shot fresh Primary presentation continues to own authentication. */
internal fun openCompanionPrimaryQuery(context: Context, intent: CompanionLocalIntent, revision: Long,
                                       question: String = "", allowed: () -> Boolean): Boolean {
    if (BuildConfig.NOVAOS_TEST_EDITION || !allowed()) return false
    val data = CompanionLocalData(context, allowed)
    if (data.revision() != revision || data.primaryScopes(intent).none(data::enabled)) return false
    return openNovaPrimaryPresentation(context) { space, close, authorized ->
        CompanionPrimaryQueryPresentation(space, intent, revision, question, authorized, close)
    }
}

@Composable
private fun CompanionPrimaryQueryPresentation(space: SpaceContext, intent: CompanionLocalIntent,
                                               revision: Long, question: String, authorized: () -> Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val liveAuthorized by rememberUpdatedState(authorized)
    val liveClose by rememberUpdatedState(close)
    val data = remember(context) { CompanionLocalData(context) {
        liveAuthorized() && space.spaceId == "primary" && companionOwnerReviewAllowed(space)
    } }
    fun current() = runCatching {
        liveAuthorized() && space.spaceId == "primary" && companionOwnerReviewAllowed(space) &&
            data.revision() == revision && data.primaryScopes(intent).any(data::enabled)
    }.getOrDefault(false)
    val domainAi = CompanionLocalQuery.primaryDomainAiIntent(question) == intent
    val localOnly = CompanionLocalQuery.explicitLocalOnly(question)
    var results by remember { mutableStateOf<List<String>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(space, intent) {
        while (current()) delay(100)
        results = null
        liveClose()
    }
    LaunchedEffect(space, intent, reload) {
        results = null
        // Explicit analysis starts with the exact selected-provider review, not
        // an unsolicited local record projection. The existing review action
        // reads only its enabled domain, after both consent checks.
        if (domainAi) return@LaunchedEffect
        val answer = withContext(Dispatchers.IO) {
            try {
                check(current())
                readCompanionPrimaryQuery(space, intent, data, question, ::current)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { listOf("Permitted Nova Space records are unavailable.") }
        }
        if (current()) results = answer else liveClose()
    }
    if (!current()) return
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Nova Companion", style = MaterialTheme.typography.titleLarge)
        Text(if (domainAi) "Authenticated Nova Space · AI request review" else "Authenticated Nova Space · on-device review",
            style = MaterialTheme.typography.labelMedium)
        if (!domainAi) {
            if (CompanionLocalData.Access.CALENDAR in data.primaryScopes(intent) || companionDomainDayQuery(intent, question))
                Text("Local record selection date: ${companionDomainDay(intent, question)}")
            Text(if (localOnly) "Local-only request. No AI request will be prepared here."
                else "Records remain on this device unless you explicitly review and send an AI request below. AI responses and local records are not added to launcher chat memory.")
            results?.forEach { Text(it, modifier = Modifier.testTag("companion-primary-query-result")) }
                ?: Text("Reading permitted local records…")
        }
        if (!localOnly) CompanionPrimaryDomainCloud(space, intent, revision, question, data, ::current)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!domainAi) TextButton(onClick = { reload++ }) { Text("Refresh now") }
            Button(onClick = liveClose) { Text("Back to Companion") }
        }
    }
}

internal fun readCompanionPrimaryQuery(space: SpaceContext, intent: CompanionLocalIntent,
                                      data: CompanionLocalData, question: String = "", current: () -> Boolean): List<String> {
    fun admitted() = space.spaceId == "primary" && space.current() && current()
    check(admitted())
    val day = companionDomainDay(intent, question)
    val dayQuery = companionDomainDayQuery(intent, question)
    val scopes = data.primaryScopes(intent)
    return buildList {
        for (scope in scopes) {
            check(admitted())
            if (!data.enabled(scope)) {
                add("${scope.label}: access off.")
                continue
            }
            if (dayQuery && scope in setOf(CompanionLocalData.Access.NOTES, CompanionLocalData.Access.GUARDIAN)) {
                add("${scope.label}: date-specific selection unavailable. No records selected.")
                continue
            }
            val lines = runCatching {
                when (scope) {
                    CompanionLocalData.Access.CALENDAR -> {
                        val zone = ZoneId.systemDefault()
                        val events = NovaCalendarLibrary(space).read().events.flatMap { it.occurrencesOn(day, zone) }
                            .sortedBy { it.start }
                        listOf("Calendar for $day: ${events.size}") + events.take(50).map {
                            "${it.start?.atZone(zone)?.toLocalTime()?.toString() ?: "All day"} · ${it.event.title}"
                        }
                    }
                    CompanionLocalData.Access.TASKS -> {
                        val tasks = NovaTaskLibrary(space).read().tasks.filter { !it.completed && (!dayQuery || it.due == day) }
                        listOf("Incomplete tasks: ${tasks.size}") + tasks.take(50).map { it.title }
                    }
                    CompanionLocalData.Access.REMINDERS -> {
                        val tasks = NovaTaskLibrary(space).read().tasks.filter {
                            !it.completed && it.due != null && it.remindAt != null && (!dayQuery || it.due == day)
                        }
                        listOf("Configured task reminders: ${tasks.size}") + tasks.take(50).map { "${it.due} ${it.remindAt} · ${it.title}" }
                    }
                    CompanionLocalData.Access.GUARDIAN -> listOf(
                        uk.co.traynor.privategallery.core.companion.CompanionLocalQuery.guardian(data.guardianRecent()))
                    CompanionLocalData.Access.NOTES -> {
                        val library = NovaNotesLibrary(space).read()
                        val notes = library.notes.filterNot(library::isProtected)
                        listOf("Permitted notes: ${notes.size}. Protected notebooks excluded.") + notes.take(50).map { it.title }
                    }
                    else -> error("Not a Primary query")
                }
            }.getOrElse { listOf("${scope.label}: unavailable.") }
            check(admitted() && data.enabled(scope))
            addAll(lines)
        }
    }
}
