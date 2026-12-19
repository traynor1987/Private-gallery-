package uk.co.traynor.privategallery.intelligence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun IntelligenceWeather() {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var places by remember { mutableStateOf(emptyList<BriefingWeatherPlace>()) }
    var summary by remember { mutableStateOf<String?>(null) }
    var issue by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf<Job?>(null) }

    fun close() {
        request?.cancel()
        request = null
        open = false
        query = ""
        issue = null
        places = emptyList()
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                close()
                summary = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun requestWeather(onFailure: String, work: suspend () -> Unit) {
        if (request != null || lifecycle.currentState != Lifecycle.State.RESUMED) return
        issue = null
        request = scope.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                issue = onFailure
            } finally {
                // A dismissal clears this job before another request can start.
                val current = coroutineContext[Job]
                if (request == current) request = null
            }
        }
    }

    summary?.let { Text(it) }
    TextButton(onClick = { open = true }) { Text(if (summary == null) "Check weather" else "Check weather again") }
    if (open) AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Weather") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Search by town. Open-Meteo receives the town you enter and the coordinates of the result you select.")
                Text("Forecast data by Open-Meteo · CC BY 4.0", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, {
                    query = it.take(60)
                    places = emptyList()
                    issue = null
                }, Modifier.fillMaxWidth(), label = { Text("Town") }, singleLine = true, enabled = request == null)
                places.forEach { place ->
                    TextButton(enabled = request == null, onClick = {
                        requestWeather("Weather unavailable for this town.") {
                            val forecast = withContext(Dispatchers.IO) { weatherAt(place) }
                            summary = "${place.label} · ${forecast.temperatureC}°C · ${forecast.description} · Open-Meteo"
                            open = false
                            places = emptyList()
                            query = ""
                        }
                    }) { Text(place.label) }
                }
                if (request != null) Text("Checking with Open-Meteo…")
                issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = request == null && query.trim().length >= 2, onClick = {
                val town = query.trim()
                requestWeather("Town search unavailable.") {
                    places = withContext(Dispatchers.IO) { weatherPlaces(town) }
                    if (places.isEmpty()) issue = "No matching towns."
                }
            }) { Text("Search Open-Meteo") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Close") } },
    )
}
