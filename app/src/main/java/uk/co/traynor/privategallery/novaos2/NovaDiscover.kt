package uk.co.traynor.privategallery.novaos2

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.R

private enum class DiscoverPage(val label: String) {
    NEW("What’s New"), UPCOMING("Upcoming"), GUIDES("Tutorials"), HISTORY("Version history"),
    TESTS("Test Centre"), ISSUES("Known issues"),
}

private enum class OwnerResult(val label: String) { PASS("Pass"), FAIL("Fail"), SKIP("Skip") }

private data class NovaGuide(val title: String, val steps: String, val destination: NovaSystemId)

private val novaGuides = listOf(
    NovaGuide("Preview a lock-screen style",
        "Open Lock Screen Studio. Choose a clock style and wallpaper, then preview them. Use Apply wallpaper and review the confirmation to set the Android lock-screen wallpaper.",
        NovaSystemId.LOCK),
    NovaGuide("Check privacy permissions",
        "Open Privacy Dashboard. Review the NovaOS app grants and Guardian status. Android privacy settings shows the available recent sensor activity.",
        NovaSystemId.PRIVACY),
    NovaGuide("Open Health Connect",
        "Open Nova Health & Mind, select Open Health Connect and unlock Primary. In Data & sources, choose a measurement and approve its read permission if prompted.",
        NovaSystemId.HEALTH),
    NovaGuide("Try Christmas Edition",
        "Open Themes Studio. Choose a Christmas palette and an optional snowfall level, preview cover or inner, then select Apply theme. Choose Off to return to the previous wallpaper.",
        NovaSystemId.THEMES),
    NovaGuide("Review updates",
        "In NovaOS Systems, open Updates. Check for a release, then download it. Once verification finishes, continue to Android and confirm installation.",
        NovaSystemId.UTILITIES),
)

private val physicalChecks = listOf(
    "Main WhatsApp capture",
    "Notification fingerprint unlock",
    "AI provider selector",
    "Nova Brain production connectivity",
    "Behaviour Insights",
    "Nova Lens",
    "Health Connect",
    "Storage Intelligence",
    "Swipe-down destination",
    "Home icon placement",
    "YouTube Music widget",
    "Sanctuary early exit",
    "Sanctuary restricted-app blocking",
    "Sanctuary automatic expiry",
    "Desktop activation and cover/inner insets",
    "Desktop icon movement",
    "Desktop exit and Home restoration",
    "Launcher app search",
    "Trusted-contact history",
    "Duplicate conversations",
    "Notification routing and trusted previews",
    "Default Conversations view",
    "What’s Up Nova Mode",
    "Individual message selection",
    "Screenshot protection",
    "App Usage",
    "Fold layout transition",
    "Shared Fold layout movement",
    "Driving Mode landscape",
    "Working Mode dashboard",
    "Daily briefing",
    "Intelligence Insights",
    "Private briefing tab restoration",
    "Nova Calendar",
    "Visible Android Calendar events",
    "Nova Tasks",
    "Nova Notes",
    "Nova Files",
    "Contacts",
    "Clipboard",
    "Share Hub",
    "Health & Mind",
    "Health feature inventory",
    "Themes Studio",
    "Utility resume from Recents",
    "Explicit Home launch and app reopen",
    "Android back from Calendar",
    "Internal back and scroll restoration",
    "Launcher settings appearance",
    "Independent Fold layouts",
)

private fun readOwnerResults(text: String?): Map<Int, OwnerResult> {
    if (text == null) return emptyMap()
    val json = JSONObject(text)
    return physicalChecks.indices.mapNotNull { index ->
        val result = OwnerResult.entries.firstOrNull { it.name == json.optString(index.toString()) }
        result?.let { index to it }
    }.toMap()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovaDiscover(host: NovaSystemHost) {
    var page by rememberSaveable { mutableStateOf(DiscoverPage.NEW) }
    var guideQuery by rememberSaveable { mutableStateOf("") }
    val resources = LocalContext.current.resources
    // Packaged with the release and covered by the same APK signature as application code.
    val roadmap = remember(resources) {
        runCatching {
            resources.openRawResource(R.raw.discover_roadmap).bufferedReader().use {
                DiscoverRoadmap.decode(it.readText(), DiscoverRoadmap.sourceVersion(
                    BuildConfig.VERSION_CODE, BuildConfig.NOVAOS_SOURCE_BUILD, BuildConfig.DEBUG,
                    BuildConfig.HIDDEN_PROTOTYPE, BuildConfig.APPLICATION_ID,
                ))
            }
        }.getOrNull()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiscoverPage.entries.forEach { candidate ->
                FilterChip(page == candidate, onClick = { page = candidate }, label = { Text(candidate.label) })
            }
        }
        if (page == DiscoverPage.TESTS) {
            NovaOwnerTestCentre(host.foregroundAllowed)
        } else {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) {
                    DiscoverPage.NEW -> item {
                        NovaSystemSection("NovaOS ${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}") {
                            Text("Lock Screen Studio and Privacy Dashboard are available from NovaOS Systems.")
                            Text("Themes Studio offers Christmas palettes and optional snowfall.")
                            Text("Updates provides circular download progress and an explicit handover to Android after verification.")
                            TextButton(onClick = { host.open(NovaSystemId.LOCK) }) { Text("Open Lock Screen Studio") }
                            TextButton(onClick = { host.open(NovaSystemId.THEMES) }) { Text("Open Themes Studio") }
                            TextButton(onClick = { page = DiscoverPage.ISSUES }) { Text("Review known issues") }
                        }
                    }
                    DiscoverPage.UPCOMING -> item {
                        NovaSystemSection(roadmap?.let { "Planned for Build ${it.targetBuild}" } ?: "Roadmap") {
                            if (roadmap == null) Text("Roadmap unavailable for this build.")
                            else {
                                roadmap.items.forEach { Text(it) }
                                Text("Plans can change before release.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    DiscoverPage.GUIDES -> {
                        item {
                            OutlinedTextField(guideQuery, onValueChange = { guideQuery = it.take(100) },
                                label = { Text("Search tutorials") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        val query = guideQuery.trim()
                        val matches = novaGuides.filter {
                            it.title.contains(query, ignoreCase = true) || it.steps.contains(query, ignoreCase = true)
                        }
                        if (matches.isEmpty()) item { Text("No matching tutorials") }
                        items(matches.size) { index ->
                            val guide = matches[index]
                            NovaSystemSection(guide.title) {
                                Text(guide.steps)
                                TextButton(onClick = {
                                    if (guide.destination == NovaSystemId.UTILITIES) host.openUpdates()
                                    else host.open(guide.destination)
                                }, enabled = host.foregroundAllowed()) { Text("Open feature") }
                            }
                        }
                    }
                    DiscoverPage.HISTORY -> item {
                        NovaSystemSection("Version history") {
                            Text("2.5.0 · Build 106 · Wave D: Refinement, Personalisation & Privacy")
                            Text("2.4.0 · Build 105 · Wave C: Utilities, Health, Mind & Unified Intelligence")
                            Text("2.3.0 · Build 104 · Intelligence & Premium")
                            Text("2.2.1 · Build 103 · Driving Home refinement")
                            Text("2.2.0 · Build 102 · Wave B: Driving, Desktop and Control Centre")
                        }
                    }
                    DiscoverPage.ISSUES -> item {
                        NovaSystemSection("Platform and integration limits") {
                            Text("Android and Samsung manage the secure lock screen and supported system widgets. NovaOS can apply a supported lock wallpaper.")
                            Text("Health Connect requires an approved data source and a read permission for each requested metric.")
                            Text("Carrier messaging, work profiles and arrival of third-party notifications depend on the device, provider and permissions.")
                        }
                    }
                    DiscoverPage.TESTS -> Unit
                }
            }
        }
    }
}

@Composable
private fun NovaOwnerTestCentre(foregroundAllowed: () -> Boolean) {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { NovaSystemConfig(context, "test-centre-${BuildConfig.VERSION_CODE}") }
    val scope = rememberCoroutineScope()
    var results by remember(config) { mutableStateOf<Map<Int, OwnerResult>>(emptyMap()) }
    var loaded by remember(config) { mutableStateOf(false) }
    var saving by remember(config) { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var message by remember(config) { mutableStateOf<String?>(null) }
    LaunchedEffect(config) {
        try {
            results = withContext(Dispatchers.IO) { readOwnerResults(config.read()) }
            loaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Saved test results could not be opened."
        }
    }
    fun record(index: Int, result: OwnerResult) {
        if (!loaded || saving || !foregroundAllowed()) return
        val updated = results + (index to result)
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val record = JSONObject()
                    updated.forEach { (key, value) -> record.put(key.toString(), value.name) }
                    config.write(record.toString())
                }
                results = updated
                message = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "The test result could not be saved."
            } finally {
                saving = false
            }
        }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Build ${BuildConfig.VERSION_CODE} · ${results.size} of ${physicalChecks.size} recorded")
            message?.let { Text(it) }
            if (results.isNotEmpty()) TextButton(onClick = {
                report = buildString {
                    appendLine("NovaOS Build ${BuildConfig.VERSION_CODE} · owner test results")
                    results.toSortedMap().forEach { (index, result) ->
                        appendLine("${index + 1}. ${physicalChecks[index]} · ${result.label}")
                    }
                }
            }, enabled = foregroundAllowed()) { Text("Preview diagnostic report") }
        }
        itemsIndexed(physicalChecks, key = { index, _ -> index }) { index, title ->
            NovaSystemSection(title) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OwnerResult.entries.forEach { result ->
                        FilterChip(selected = results[index] == result, onClick = { record(index, result) },
                            enabled = loaded && !saving && foregroundAllowed(), label = { Text(result.label) })
                    }
                }
            }
        }
    }
    report?.let { text ->
        AlertDialog(onDismissRequest = { report = null },
            title = { Text("Share your test results") },
            text = { Text(text, Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(enabled = foregroundAllowed(), onClick = {
                    if (!foregroundAllowed()) return@TextButton
                    val copied = runCatching {
                        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                        val clip = ClipData.newPlainText("NovaOS test results", text)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                        }
                        clipboard.setPrimaryClip(clip)
                    }.isSuccess
                    message = if (copied) "Test results copied." else "Clipboard unavailable."
                    report = null
                }) { Text("Copy report") }
            },
            dismissButton = { TextButton(onClick = { report = null }) { Text("Cancel") } },
        )
    }
}
