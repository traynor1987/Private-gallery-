package uk.co.traynor.privategallery.novaos2

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.R

private enum class DiscoverPage(val label: String) {
    NEW("What’s New"), UPCOMING("Upcoming"), GUIDES("Tutorials"), HISTORY("Version history"),
    TESTS("Test Centre"), ISSUES("Known issues"),
}

private data class NovaGuide(val title: String, val steps: String, val destination: NovaSystemId)

private val novaGuides = listOf(
    NovaGuide("Preview a lock-screen style",
        "Open Lock Screen Studio. Choose a clock style and wallpaper, then preview them. Use Apply wallpaper and review the confirmation to set the Android lock-screen wallpaper.",
        NovaSystemId.LOCK),
    NovaGuide("Check privacy permissions",
        "Open Privacy Dashboard. Review the NovaOS app grants and Guardian status. Android privacy settings shows the available recent sensor activity.",
        NovaSystemId.PRIVACY),
    NovaGuide("Open Health Connect",
        "Open Nova Health & Mind, select Open Health Connect and unlock Nova Space. In Data & sources, choose a measurement and approve its read permission if prompted.",
        NovaSystemId.HEALTH),
    NovaGuide("Try Christmas Edition",
        "Open Themes Studio. Choose a Christmas palette and an optional snowfall level, preview cover or inner, then select Apply theme. Choose Off to return to the previous wallpaper.",
        NovaSystemId.THEMES),
    NovaGuide("Review updates",
        "In NovaOS Systems, open Updates. Check for a release, then download it. Once verification finishes, continue to Android and confirm installation.",
        NovaSystemId.UTILITIES),
)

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovaOwnerTestCentre(foregroundAllowed: () -> Boolean) {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { NovaSystemConfig(context, "test-centre-${BuildConfig.VERSION_CODE}") }
    val scope = rememberCoroutineScope()
    var recorded by remember(config) { mutableStateOf(OwnerAcceptanceRecord()) }
    val results = recorded.results
    var loaded by remember(config) { mutableStateOf(false) }
    var saving by remember(config) { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var pdfDestination by remember { mutableStateOf<Uri?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var choosingPdf by remember { mutableStateOf(false) }
    val choosePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        choosingPdf = false
        // Choosing a document is not consent to write. No content leaves the app here.
        pdfDestination = uri?.takeIf { it.scheme == "content" }
    }
    var category by rememberSaveable { mutableStateOf<OwnerTestCategory?>(null) }
    var statusFilter by rememberSaveable { mutableStateOf<OwnerResult?>(null) }
    var message by remember(config) { mutableStateOf<String?>(null) }
    LaunchedEffect(config) {
        try {
            recorded = withContext(Dispatchers.IO) { readOwnerAcceptanceRecord(config.read()) }
            loaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Saved test results could not be opened."
        }
    }
    fun saveRecord(updated: OwnerAcceptanceRecord) {
        if (!loaded || saving || exporting || !foregroundAllowed() || updated == recorded) return
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { config.write(ownerAcceptanceRecordJson(updated)) }
                recorded = updated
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
    fun copyReport(text: String) {
        if (!loaded || saving || exporting || !foregroundAllowed()) return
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
    }
    val canAct = loaded && !saving && !exporting && foregroundAllowed()
    fun exportPdf(destination: Uri) {
        if (!canAct || !foregroundAllowed() || destination != pdfDestination) return
        val snapshot = recorded
        pdfDestination = null
        exporting = true
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) {
                    renderOwnerEvidencePdf(BuildConfig.VERSION_CODE, BuildConfig.NOVAOS_SOURCE_BUILD,
                        BuildConfig.NOVAOS_TEST_EDITION, snapshot)
                }
                if (!foregroundAllowed()) {
                    message = "PDF export cancelled before writing."
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    // An explicit owner-confirmed one-shot document grant; no persistent URI access.
                    check(withContext(Dispatchers.Main.immediate) { foregroundAllowed() })
                    checkNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { stream ->
                        check(withContext(Dispatchers.Main.immediate) { foregroundAllowed() })
                        // Revalidate between bounded writes; already-written bytes cannot be recalled.
                        var offset = 0
                        while (offset < bytes.size) {
                            check(withContext(Dispatchers.Main.immediate) { foregroundAllowed() })
                            val count = minOf(16_384, bytes.size - offset)
                            stream.write(bytes, offset, count)
                            offset += count
                        }
                        check(withContext(Dispatchers.Main.immediate) { foregroundAllowed() })
                        stream.flush()
                    }
                }
                message = "Owner observation PDF saved."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "PDF not confirmed saved. The selected document may be empty or incomplete."
            } finally {
                exporting = false
            }
        }
    }
    LaunchedEffect(canAct) { if (!canAct) report = null }
    val matching = ownerAcceptanceChecks.filter { check ->
        (category == null || check.category == category) &&
            (statusFilter == null || (results[check.index] ?: OwnerResult.UNTESTED) == statusFilter)
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            NovaSystemSection("Owner acceptance · Build ${BuildConfig.VERSION_CODE}") {
                if (loaded) {
                    Text("${results.size} of ${ownerAcceptanceChecks.size} recorded")
                    Text(OwnerResult.entries.joinToString(" · ") { result ->
                        val count = if (result == OwnerResult.UNTESTED) ownerAcceptanceChecks.size - results.size
                            else results.values.count { it == result }
                        "${result.label} $count"
                    })
                } else if (message == null) Text("Opening saved results…")
                message?.let { Text(it) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { copyReport(ownerReportPlain(BuildConfig.VERSION_CODE, results)) },
                        enabled = canAct) { Text("Copy all results") }
                    OutlinedButton(onClick = { copyReport(ownerReportJson(BuildConfig.VERSION_CODE, results)) },
                        enabled = canAct) { Text("Copy JSON") }
                    TextButton(onClick = {
                        if (canAct && foregroundAllowed()) report = ownerNextChecksReport(BuildConfig.VERSION_CODE, recorded)
                    }, enabled = canAct) { Text("Review next checks (local)") }
                    TextButton(onClick = {
                        if (canAct && foregroundAllowed()) report = ownerReportPlain(BuildConfig.VERSION_CODE, results)
                    }, enabled = canAct) { Text("Preview diagnostic report") }
                    TextButton(onClick = {
                        if (canAct && foregroundAllowed()) report = ownerEvidenceMarkdown(
                            BuildConfig.VERSION_CODE, BuildConfig.NOVAOS_SOURCE_BUILD,
                            BuildConfig.NOVAOS_TEST_EDITION, recorded)
                    }, enabled = canAct) { Text("Preview evidence Markdown") }
                    OutlinedButton(onClick = {
                        if (canAct && foregroundAllowed() && !choosingPdf) {
                            choosingPdf = true
                            try {
                                choosePdf.launch("NovaOS-Build-${BuildConfig.VERSION_CODE}-owner-observations.pdf")
                            } catch (_: Exception) {
                                choosingPdf = false
                                message = "Document picker unavailable."
                            }
                        }
                    }, enabled = canAct && pdfDestination == null && !choosingPdf) { Text("Save evidence PDF") }
                }
            }
        }
        item {
            NovaSystemSection("Categories") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(category == null, { category = null }, label = { Text("All") })
                    OwnerTestCategory.entries.forEach { candidate ->
                        FilterChip(category == candidate, { category = candidate },
                            label = { Text(candidate.label) })
                    }
                }
                Text("Result filter", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(statusFilter == null, { statusFilter = null }, label = { Text("Any result") })
                    OwnerResult.entries.forEach { candidate ->
                        FilterChip(statusFilter == candidate, { statusFilter = candidate },
                            label = { Text(candidate.label) })
                    }
                }
                Text("${matching.size} checks shown")
            }
        }
        if (matching.isEmpty()) item { Text("No matching checks") }
        OwnerTestCategory.entries.forEach { group ->
            val checks = matching.filter { it.category == group }
            if (checks.isNotEmpty()) {
                item(key = "group-${group.name}") { Text(group.label, style = MaterialTheme.typography.titleMedium) }
                items(checks, key = { it.index }) { check ->
                    NovaSystemSection(check.title) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OwnerResult.entries.forEach { result ->
                                FilterChip(selected = (results[check.index] ?: OwnerResult.UNTESTED) == result,
                                    onClick = { saveRecord(ownerRecordResult(recorded, check.index, result)) },
                                    enabled = canAct, label = { Text(result.label) })
                            }
                        }
                        if (results[check.index]?.let { it != OwnerResult.UNTESTED } == true) {
                            Text("Observation context (optional)", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(recorded.observations[check.index] == null,
                                    onClick = { saveRecord(ownerRecordObservation(recorded, check.index, null)) },
                                    enabled = canAct, label = { Text("Not specified") })
                                OwnerObservation.entries.forEach { observation ->
                                    FilterChip(recorded.observations[check.index] == observation,
                                        onClick = { saveRecord(ownerRecordObservation(recorded, check.index, observation)) },
                                        enabled = canAct, label = { Text(observation.label) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pdfDestination?.takeIf { canAct }?.let { destination ->
        AlertDialog(onDismissRequest = { pdfDestination = null },
            title = { Text("Review PDF export") },
            text = {
                Column {
                    Text("The chosen document provider may store or sync this report outside NovaOS. Only fixed check titles, owner-recorded outcomes and optional contexts are included. This is not certification. Cancel leaves the chosen document unwritten; your provider may have already created an empty file.")
                    Spacer(Modifier.height(8.dp))
                    Text(ownerEvidenceMarkdown(BuildConfig.VERSION_CODE, BuildConfig.NOVAOS_SOURCE_BUILD,
                        BuildConfig.NOVAOS_TEST_EDITION, recorded),
                        Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { exportPdf(destination) }) { Text("Confirm write PDF") } },
            dismissButton = { TextButton(onClick = { pdfDestination = null }) { Text("Cancel") } })
    }
    report?.takeIf { canAct }?.let { text ->
        AlertDialog(onDismissRequest = { report = null },
            title = { Text("Review test report") },
            text = {
                Column {
                    Text("Copy only if you want this report on the Android clipboard. Review before sharing elsewhere.")
                    Spacer(Modifier.height(8.dp))
                    Text(text, Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = {
                TextButton(enabled = canAct, onClick = { copyReport(text) }) { Text("Copy to clipboard") }
            },
            dismissButton = { TextButton(onClick = { report = null }) { Text("Cancel") } },
        )
    }
}
